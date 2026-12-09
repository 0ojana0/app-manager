package com.example.data.root

import android.os.Build
import com.example.domain.fs.HyperOsPathMapper
import com.example.domain.model.BackupRecord
import com.example.domain.model.PartitionMountInfo
import com.example.domain.model.PathPresence
import com.example.domain.model.RootEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class ShellCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

/**
 * Executes real Android `su` root shell probes, filesystem stat queries, partition mount inspection,
 * and privileged maintenance scripts on Dispatchers.IO.
 */
class RootShellExecutor {

    private val knownSuCandidates = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/vendor/bin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/debug_ramdisk/su"
    )

    suspend fun probeRootEnvironment(): RootEnvironment = withContext(Dispatchers.IO) {
        val detectedSuPath = knownSuCandidates.firstOrNull { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }

        val idResult = runSuCommand("id", timeoutSeconds = 5)
        val isRoot = idResult.isSuccess && idResult.stdout.contains("uid=0")

        val mountInfos = parseMounts(isRoot)
        val hasErofs = mountInfos.any {
            it.fsType.equals("erofs", ignoreCase = true) ||
                (it.mountPoint in setOf("/system", "/product", "/system_ext", "/mi_ext") && it.isReadOnly)
        }

        if (!isRoot) {
            val slot = runUnprivilegedProp("ro.boot.slot_suffix")
            val miuiVersion = runUnprivilegedProp("ro.mi.os.version.name")
                .ifBlank { runUnprivilegedProp("ro.build.version.incremental") }
            val osLabel = buildString {
                append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                if (miuiVersion.isNotBlank()) append(" • $miuiVersion")
            }
            return@withContext RootEnvironment(
                isChecked = true,
                isRootAvailable = false,
                rootManager = if (detectedSuPath != null) "su binary found (denied)" else "Not Rooted",
                suPath = detectedSuPath,
                uid = "app (unprivileged)",
                selinuxMode = "Restricted",
                androidVersion = Build.VERSION.RELEASE ?: "Unknown",
                sdkInt = Build.VERSION.SDK_INT,
                osDisplay = osLabel,
                activeSlot = slot,
                hasErofsPartitions = hasErofs,
                overlayModuleInstalled = false,
                mountInfos = mountInfos,
                diagnosticNote = idResult.stderr.ifBlank {
                    "su binary not granted or unavailable. Live inspection, safety dependency checks, and recovery script export remain active."
                }
            )
        }

        val probeScript = """
            echo "SU_BIN=$(command -v su 2>/dev/null || echo /system/bin/su)"
            echo "SELINUX=$(getenforce 2>/dev/null || echo Unknown)"
            echo "SLOT=$(getprop ro.boot.slot_suffix 2>/dev/null)"
            echo "HYPEROS=$(getprop ro.mi.os.version.name 2>/dev/null)"
            if command -v magisk >/dev/null 2>&1; then
                echo "ROOTMGR=Magisk $(magisk -v 2>/dev/null)"
            elif [ -x /data/adb/ksud ]; then
                echo "ROOTMGR=KernelSU $(/data/adb/ksud -V 2>/dev/null)"
            elif [ -x /data/adb/apd ]; then
                echo "ROOTMGR=APatch"
            else
                echo "ROOTMGR=Generic su"
            fi
            if [ -d ${ShellEscaper.quote(HyperOsPathMapper.OVERLAY_MODULE_DIR)} ]; then
                echo "OVERLAY=1"
            else
                echo "OVERLAY=0"
            fi
        """.trimIndent()

        val probe = runSuCommand(probeScript, timeoutSeconds = 8)
        val kv = parseKeyValueOutput(probe.stdout)
        val hyperOsName = kv["HYPEROS"].orEmpty()
        val osLabel = buildString {
            append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            if (hyperOsName.isNotBlank()) append(" • HyperOS $hyperOsName")
        }

        RootEnvironment(
            isChecked = true,
            isRootAvailable = true,
            rootManager = kv["ROOTMGR"]?.ifBlank { "Root (su)" } ?: "Root (su)",
            suPath = kv["SU_BIN"]?.ifBlank { detectedSuPath } ?: detectedSuPath,
            uid = "uid=0(root)",
            selinuxMode = kv["SELINUX"]?.ifBlank { "Enforcing" } ?: "Enforcing",
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            osDisplay = osLabel,
            activeSlot = kv["SLOT"].orEmpty(),
            hasErofsPartitions = hasErofs,
            overlayModuleInstalled = kv["OVERLAY"] == "1",
            mountInfos = mountInfos,
            diagnosticNote = "Full root shell verified."
        )
    }

    suspend fun runSuCommand(script: String, timeoutSeconds: Long = 45): ShellCommandResult =
        withContext(Dispatchers.IO) {
            try {
                val process = ProcessBuilder("su", "-c", "sh")
                    .redirectErrorStream(false)
                    .start()

                process.outputStream.bufferedWriter().use { writer ->
                    writer.write(script)
                    writer.newLine()
                    writer.write("exit")
                    writer.newLine()
                    writer.flush()
                }

                val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    return@withContext ShellCommandResult(
                        exitCode = -124,
                        stdout = "",
                        stderr = "Root shell command timed out after ${timeoutSeconds}s"
                    )
                }

                val stdout = process.inputStream.bufferedReader().use { it.readText() }.trim()
                val stderr = process.errorStream.bufferedReader().use { it.readText() }.trim()
                ShellCommandResult(
                    exitCode = process.exitValue(),
                    stdout = stdout,
                    stderr = stderr
                )
            } catch (e: Exception) {
                ShellCommandResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = e.message ?: "Failed to spawn su process"
                )
            }
        }

    /**
     * Queries live existence & byte size for a batch of paths using a single root shell call.
     */
    suspend fun statPathsAsRoot(paths: List<String>): Map<String, Pair<PathPresence, Long>> =
        withContext(Dispatchers.IO) {
            if (paths.isEmpty()) return@withContext emptyMap()
            val script = buildString {
                paths.forEach { p ->
                    val q = ShellEscaper.quote(p)
                    appendLine("if [ -L $q ]; then")
                    appendLine("  echo \"L|0|$p\"")
                    appendLine("elif [ -d $q ]; then")
                    appendLine("  SZ=$(du -sk $q 2>/dev/null | cut -f1)")
                    appendLine("  echo \"D|\${SZ:-0}|$p\"")
                    appendLine("elif [ -f $q ]; then")
                    appendLine("  SZ=$(stat -c %s $q 2>/dev/null || wc -c < $q 2>/dev/null)")
                    appendLine("  echo \"F|\${SZ:-0}|$p\"")
                    appendLine("else")
                    appendLine("  echo \"A|-1|$p\"")
                    appendLine("fi")
                }
            }
            val result = runSuCommand(script, timeoutSeconds = 20)
            if (!result.isSuccess) return@withContext emptyMap()

            val map = LinkedHashMap<String, Pair<PathPresence, Long>>()
            result.stdout.lines().forEach { line ->
                val parts = line.split('|', limit = 3)
                if (parts.size == 3) {
                    val code = parts[0]
                    val rawSize = parts[1].trim().toLongOrNull() ?: -1L
                    val path = parts[2]
                    val entry = when (code) {
                        "L" -> PathPresence.EXISTS_SYMLINK to 0L
                        "D" -> PathPresence.EXISTS_DIR to (if (rawSize >= 0) rawSize * 1024L else -1L)
                        "F" -> PathPresence.EXISTS_FILE to rawSize
                        else -> PathPresence.EXPECTED_ABSENT to -1L
                    }
                    map[path] = entry
                }
            }
            map
        }

    /**
     * Queries all active Android user profiles (including HyperOS Dual Apps user 999) via root.
     */
    suspend fun detectAndroidUsersAsRoot(): List<Int> = withContext(Dispatchers.IO) {
        val result = runSuCommand("ls /data/user 2>/dev/null", timeoutSeconds = 6)
        if (!result.isSuccess) return@withContext listOf(0, 999)
        val users = result.stdout
            .split(Regex("\\s+"))
            .mapNotNull { it.trim().toIntOrNull() }
            .distinct()
            .sorted()
        if (users.isEmpty()) listOf(0, 999) else users
    }

    /**
     * Extracts hidden factory codePath for an updated system app via `dumpsys package <pkg>`.
     */
    suspend fun resolveHiddenFactoryPathAsRoot(packageName: String): String? =
        withContext(Dispatchers.IO) {
            if (!ShellEscaper.isValidPackageName(packageName)) return@withContext null
            val cmd = "dumpsys package ${ShellEscaper.quote(packageName)} 2>/dev/null | grep -A 15 -i 'Hidden system packages:'"
            val result = runSuCommand(cmd, timeoutSeconds = 10)
            if (!result.isSuccess) return@withContext null
            HyperOsPathMapper.extractHiddenFactoryCodePath(result.stdout)
        }

    /**
     * Reads existing SysRoot backup records from `/data/adb/sysroot_backups/`.
     */
    suspend fun listBackupRecordsAsRoot(): List<BackupRecord> = withContext(Dispatchers.IO) {
        val cmd = """
            if [ -d ${ShellEscaper.quote(HyperOsPathMapper.BACKUP_ROOT_DIR)} ]; then
              for d in ${ShellEscaper.quote(HyperOsPathMapper.BACKUP_ROOT_DIR)}/*; do
                if [ -f "${'$'}d/meta.txt" ]; then
                  echo "---BEGIN---"
                  echo "BACKUP_DIR=${'$'}d"
                  cat "${'$'}d/meta.txt"
                  echo "---END---"
                fi
              done
            fi
        """.trimIndent()
        val result = runSuCommand(cmd, timeoutSeconds = 10)
        if (!result.isSuccess || result.stdout.isBlank()) return@withContext emptyList()

        val records = mutableListOf<BackupRecord>()
        var current = mutableMapOf<String, String>()
        result.stdout.lines().forEach { line ->
            when (line.trim()) {
                "---BEGIN---" -> current = mutableMapOf()
                "---END---" -> {
                    val pkg = current["PACKAGE"].orEmpty()
                    val dir = current["BACKUP_DIR"].orEmpty()
                    if (pkg.isNotBlank() && dir.isNotBlank()) {
                        records.add(
                            BackupRecord(
                                id = dir.substringAfterLast('/'),
                                packageName = pkg,
                                appLabel = current["LABEL"] ?: pkg,
                                originalFactoryPath = current["FACTORY_PATH"].orEmpty(),
                                backupDirPath = dir,
                                timestampLabel = current["TIMESTAMP"].orEmpty(),
                                operationTag = current["OPERATION"] ?: "BACKUP"
                            )
                        )
                    }
                }
                else -> {
                    val idx = line.indexOf('=')
                    if (idx > 0) {
                        current[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                    }
                }
            }
        }
        records.sortedByDescending { it.id }
    }

    private suspend fun parseMounts(isRoot: Boolean): List<PartitionMountInfo> {
        val raw = if (isRoot) {
            runSuCommand("cat /proc/mounts 2>/dev/null", timeoutSeconds = 5).stdout
        } else {
            runCatching { File("/proc/mounts").readText() }.getOrDefault("")
        }
        if (raw.isBlank()) return emptyList()

        val interestingRoots = setOf(
            "/", "/system", "/system_ext", "/product", "/vendor", "/odm", "/mi_ext", "/cust", "/data"
        )
        val result = LinkedHashMap<String, PartitionMountInfo>()
        raw.lines().forEach { line ->
            val tokens = line.split(' ')
            if (tokens.size >= 4) {
                val device = tokens[0]
                val mountPoint = tokens[1]
                val fsType = tokens[2]
                val options = tokens[3].split(',')
                if (mountPoint in interestingRoots && !result.containsKey(mountPoint)) {
                    result[mountPoint] = PartitionMountInfo(
                        mountPoint = mountPoint,
                        fsType = fsType,
                        isReadOnly = "ro" in options && "rw" !in options,
                        blockDevice = device
                    )
                }
            }
        }
        return result.values.toList()
    }

    private fun runUnprivilegedProp(propName: String): String {
        return try {
            val process = ProcessBuilder("getprop", propName).start()
            val finished = process.waitFor(2, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                ""
            } else {
                process.inputStream.bufferedReader().use { it.readText() }.trim()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseKeyValueOutput(output: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        output.lines().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        return map
    }
}
