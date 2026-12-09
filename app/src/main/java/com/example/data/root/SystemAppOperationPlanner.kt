package com.example.data.root

import com.example.domain.fs.HyperOsPathMapper
import com.example.domain.model.AppPathMap
import com.example.domain.model.ExecutionMode
import com.example.domain.model.ManagedApp
import com.example.domain.model.OperationPlan
import com.example.domain.model.OperationType
import com.example.domain.model.TargetSystemDestination
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates audited, idempotent POSIX root shell plans for:
 * 1. Complete System App Uninstall & Purge (APK + Update + Libs + OAT/ART + CE/DE/999 User Data + Caches)
 * 2. Convert System App -> User App
 * 3. Convert User App -> System App (with automatic Android 17 privapp-permissions XML generation)
 * 4. Promote Store Update -> Factory System Version (including split APKs & native libs)
 */
object SystemAppOperationPlanner {

    private fun timestampId(): String {
        return SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    }

    fun planUninstallSystemPurge(
        app: ManagedApp,
        pathMap: AppPathMap,
        mode: ExecutionMode,
        createBackupFirst: Boolean = true
    ): OperationPlan {
        val pkg = ShellEscaper.requireValidPackageName(app.packageName)
        val qPkg = ShellEscaper.quote(pkg)
        val ts = timestampId()
        val backupDir = "${HyperOsPathMapper.BACKUP_ROOT_DIR}/${ts}_${pkg}"
        val commands = mutableListOf<String>()

        commands += "# === SysRoot Manager: Complete System App Uninstall & Purge ==="
        commands += "# Target: ${app.label} ($pkg) | Mode: ${mode.name}"
        commands += "set -u"
        commands += "am force-stop $qPkg 2>/dev/null || true"

        // 1. Optional Backup Snapshot before destructive removal
        val factoryDir = pathMap.factoryAppDir
        if (createBackupFirst && factoryDir != null) {
            val safeFactory = ShellEscaper.requireSafeDeletablePath(factoryDir)
            val qBackup = ShellEscaper.quote(backupDir)
            commands += "mkdir -p $qBackup"
            commands += "cp -a ${ShellEscaper.quote(safeFactory)} $qBackup/factory_app 2>/dev/null || true"
            commands += """
                cat << 'EOF_META' > $qBackup/meta.txt
                PACKAGE=$pkg
                LABEL=${app.label.replace('\n', ' ')}
                FACTORY_PATH=$safeFactory
                TIMESTAMP=$ts
                OPERATION=UNINSTALL_PURGE
                EOF_META
            """.trimIndent()
        }

        // 2. Uninstall store updates and per-user package registrations (including HyperOS Dual Apps 999)
        commands += "pm uninstall $qPkg 2>/dev/null || true"
        pathMap.detectedUsers.forEach { uid ->
            commands += "pm uninstall --user $uid $qPkg 2>/dev/null || true"
        }

        // 3. Remove or systemlessly whiteout the factory system partition directory
        if (factoryDir != null) {
            val safeFactory = ShellEscaper.requireSafeDeletablePath(factoryDir)
            if (mode == ExecutionMode.SYSTEMLESS_OVERLAY) {
                commands += ensureOverlayModuleCommands()
                val overlayTarget = HyperOsPathMapper.toSystemlessOverlayPath(safeFactory)
                val qOverlay = ShellEscaper.quote(overlayTarget)
                commands += "mkdir -p $qOverlay"
                commands += "touch $qOverlay/.replace"
                commands += "chmod 0755 $qOverlay"
                commands += "# Record whiteout path for KernelSU/OverlayFS fallback in post-fs-data.sh"
                commands += "echo ${ShellEscaper.quote(safeFactory)} >> ${ShellEscaper.quote("${HyperOsPathMapper.OVERLAY_MODULE_DIR}/removed_dirs.list")}"
            } else {
                val mountRoot = ShellEscaper.quote(app.partition.mountRoot)
                commands += "mount -o rw,remount $mountRoot 2>/dev/null || mount -o rw,remount / 2>/dev/null"
                commands += "rm -rf ${ShellEscaper.quote(safeFactory)}"
                commands += "mount -o ro,remount $mountRoot 2>/dev/null || true"
            }
        }

        // 4. Purge /data/app store updates, splits, .dm, .fsv_sig
        pathMap.updateAppDir?.let { updateDir ->
            val safeUpdate = ShellEscaper.requireSafeDeletablePath(updateDir)
            commands += "rm -rf ${ShellEscaper.quote(safeUpdate)}"
        }
        commands += "find /data/app -maxdepth 2 -type d -name ${ShellEscaper.quote("${pkg}-*")} -exec rm -rf {} + 2>/dev/null || true"

        // 5. Purge CE/DE user data, caches, code_cache, and external scoped media/OBB across all users (incl. HyperOS 999)
        pathMap.detectedUsers.forEach { uid ->
            val pathsToWipe = listOf(
                "/data/user/$uid/$pkg",
                "/data/user_de/$uid/$pkg",
                "/data/media/$uid/Android/data/$pkg",
                "/data/media/$uid/Android/obb/$pkg",
                "/data/media/$uid/Android/media/$pkg",
                "/data/misc/profiles/cur/$uid/$pkg"
            )
            pathsToWipe.forEach { p ->
                val safe = ShellEscaper.requireSafeDeletablePath(p)
                commands += "rm -rf ${ShellEscaper.quote(safe)}"
            }
        }
        commands += "rm -rf ${ShellEscaper.quote(ShellEscaper.requireSafeDeletablePath("/data/data/$pkg"))}"
        commands += "rm -rf ${ShellEscaper.quote(ShellEscaper.requireSafeDeletablePath("/data/misc/profiles/ref/$pkg"))}"

        // 6. Purge OAT / DEX / VDEX / ART dalvik-cache and PackageManager parse cache
        val factoryApk = pathMap.factoryApkPath
        if (factoryApk != null) {
            val mangled = HyperOsPathMapper.manglePathForDalvikCache(factoryApk)
            commands += "rm -f /data/dalvik-cache/arm64/${ShellEscaper.quote(mangled)}* /data/dalvik-cache/arm/${ShellEscaper.quote(mangled)}* 2>/dev/null || true"
        }
        commands += "rm -f /data/dalvik-cache/arm64/*${ShellEscaper.quote(pkg)}* /data/dalvik-cache/arm/*${ShellEscaper.quote(pkg)}* 2>/dev/null || true"
        commands += "rm -rf /data/system/package_cache/* 2>/dev/null || true"
        commands += "sync"
        commands += "echo '[OK] Complete purge finished for $pkg. Reboot required for system partition changes.'"

        return OperationPlan(
            type = OperationType.UNINSTALL_SYSTEM_PURGE,
            packageName = pkg,
            appLabel = app.label,
            executionMode = mode,
            summary = "Stops $pkg, backs up factory APK, removes/whiteouts system partition directory, and wipes all /data/app updates, native libs, OAT/ART profiles, CE/DE/999 user data, and caches.",
            commands = commands,
            scriptPreview = commands.joinToString("\n"),
            requiresReboot = true,
            backupPath = if (createBackupFirst) backupDir else null,
            affectedPathsCount = pathMap.entries.count { it.isRemovableOnUninstall }
        )
    }

    fun planConvertSystemToUser(
        app: ManagedApp,
        pathMap: AppPathMap,
        mode: ExecutionMode,
        createBackupFirst: Boolean = true
    ): OperationPlan {
        val pkg = ShellEscaper.requireValidPackageName(app.packageName)
        val qPkg = ShellEscaper.quote(pkg)
        val ts = timestampId()
        val stagingDir = "/data/local/tmp/sysroot_convert_${pkg}"
        val backupDir = "${HyperOsPathMapper.BACKUP_ROOT_DIR}/${ts}_${pkg}"
        val factoryDir = pathMap.factoryAppDir
        val sourceApk = app.activeSourceDir
        val commands = mutableListOf<String>()

        commands += "# === SysRoot Manager: Convert System App -> User App ==="
        commands += "# Target: ${app.label} ($pkg) | Mode: ${mode.name}"
        commands += "set -e"
        commands += "am force-stop $qPkg 2>/dev/null || true"

        // 1. Stage active APK (and splits if present)
        commands += "rm -rf ${ShellEscaper.quote(stagingDir)} && mkdir -p ${ShellEscaper.quote(stagingDir)}"
        commands += "cp ${ShellEscaper.quote(sourceApk)} ${ShellEscaper.quote("$stagingDir/base.apk")}"
        app.splitSourceDirs.forEachIndexed { idx, split ->
            commands += "cp ${ShellEscaper.quote(split)} ${ShellEscaper.quote("$stagingDir/split_$idx.apk")}"
        }
        commands += "chmod 0644 ${ShellEscaper.quote(stagingDir)}/*.apk"

        // 2. Backup factory app folder
        if (createBackupFirst && factoryDir != null) {
            val safeFactory = ShellEscaper.requireSafeDeletablePath(factoryDir)
            val qBackup = ShellEscaper.quote(backupDir)
            commands += "mkdir -p $qBackup"
            commands += "cp -a ${ShellEscaper.quote(safeFactory)} $qBackup/factory_app 2>/dev/null || true"
            commands += """
                cat << 'EOF_META' > $qBackup/meta.txt
                PACKAGE=$pkg
                LABEL=${app.label.replace('\n', ' ')}
                FACTORY_PATH=$safeFactory
                TIMESTAMP=$ts
                OPERATION=CONVERT_TO_USER
                EOF_META
            """.trimIndent()
        }

        // 3. Hide/remove factory system copy
        if (factoryDir != null) {
            val safeFactory = ShellEscaper.requireSafeDeletablePath(factoryDir)
            if (mode == ExecutionMode.SYSTEMLESS_OVERLAY) {
                commands += ensureOverlayModuleCommands()
                val overlayTarget = HyperOsPathMapper.toSystemlessOverlayPath(safeFactory)
                val qOverlay = ShellEscaper.quote(overlayTarget)
                commands += "mkdir -p $qOverlay && touch $qOverlay/.replace && chmod 0755 $qOverlay"
            } else {
                val mountRoot = ShellEscaper.quote(app.partition.mountRoot)
                commands += "mount -o rw,remount $mountRoot 2>/dev/null || mount -o rw,remount / 2>/dev/null"
                commands += "rm -rf ${ShellEscaper.quote(safeFactory)}"
                commands += "mount -o ro,remount $mountRoot 2>/dev/null || true"
            }
        }

        // 4. Install staged APK(s) as regular /data/app user package
        if (app.splitSourceDirs.isEmpty()) {
            commands += "pm install -r -d ${ShellEscaper.quote("$stagingDir/base.apk")}"
        } else {
            commands += "SESSION_ID=$(pm install-create -r -d | grep -oE '[0-9]+' | head -n 1)"
            commands += "pm install-write \"\$SESSION_ID\" base.apk ${ShellEscaper.quote("$stagingDir/base.apk")}"
            app.splitSourceDirs.indices.forEach { idx ->
                commands += "pm install-write \"\$SESSION_ID\" split_$idx.apk ${ShellEscaper.quote("$stagingDir/split_$idx.apk")}"
            }
            commands += "pm install-commit \"\$SESSION_ID\""
        }

        // 5. Clear stale system parse & dalvik cache and clean staging
        commands += "rm -rf /data/system/package_cache/* 2>/dev/null || true"
        commands += "rm -rf ${ShellEscaper.quote(stagingDir)}"
        commands += "sync"
        commands += "echo '[OK] Converted $pkg to user app. Reboot to unload original system partition entry.'"

        return OperationPlan(
            type = OperationType.CONVERT_SYSTEM_TO_USER,
            packageName = pkg,
            appLabel = app.label,
            executionMode = mode,
            summary = "Stages active APK (and splits), whiteouts/removes factory system directory, clears PackageManager cache, and reinstalls into /data/app as a standard user app.",
            commands = commands,
            scriptPreview = commands.joinToString("\n"),
            requiresReboot = true,
            backupPath = if (createBackupFirst) backupDir else null,
            affectedPathsCount = 4 + app.splitSourceDirs.size
        )
    }

    fun planConvertUserToSystem(
        app: ManagedApp,
        pathMap: AppPathMap,
        destination: TargetSystemDestination,
        mode: ExecutionMode,
        createBackupFirst: Boolean = true
    ): OperationPlan {
        val pkg = ShellEscaper.requireValidPackageName(app.packageName)
        val qPkg = ShellEscaper.quote(pkg)
        val ts = timestampId()
        val folderName = ShellEscaper.sanitizeFolderName(app.appFolderName)
        val realTargetDir = "/${destination.relativeSystemPath.removePrefix("system/").let { if (destination == TargetSystemDestination.SYSTEM_APP || destination == TargetSystemDestination.SYSTEM_PRIV_APP) "system/$it" else it }}/$folderName"
        val writeBaseDir = if (mode == ExecutionMode.SYSTEMLESS_OVERLAY) {
            "${HyperOsPathMapper.OVERLAY_MODULE_DIR}/${destination.relativeSystemPath}/$folderName"
        } else {
            realTargetDir
        }
        val backupDir = "${HyperOsPathMapper.BACKUP_ROOT_DIR}/${ts}_${pkg}"
        val commands = mutableListOf<String>()

        commands += "# === SysRoot Manager: Convert User App -> System App ==="
        commands += "# Target: ${app.label} ($pkg) -> ${destination.label}/$folderName"
        commands += "set -e"
        commands += "am force-stop $qPkg 2>/dev/null || true"

        if (createBackupFirst) {
            val qBackup = ShellEscaper.quote(backupDir)
            commands += "mkdir -p $qBackup"
            commands += "cp ${ShellEscaper.quote(app.activeSourceDir)} $qBackup/base.apk"
            commands += """
                cat << 'EOF_META' > $qBackup/meta.txt
                PACKAGE=$pkg
                LABEL=${app.label.replace('\n', ' ')}
                FACTORY_PATH=$realTargetDir
                TIMESTAMP=$ts
                OPERATION=CONVERT_TO_SYSTEM
                EOF_META
            """.trimIndent()
        }

        if (mode == ExecutionMode.SYSTEMLESS_OVERLAY) {
            commands += ensureOverlayModuleCommands()
        } else {
            commands += "mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null"
        }

        val qTarget = ShellEscaper.quote(writeBaseDir)
        commands += "mkdir -p $qTarget"
        commands += "cp ${ShellEscaper.quote(app.activeSourceDir)} ${ShellEscaper.quote("$writeBaseDir/$folderName.apk")}"
        app.splitSourceDirs.forEach { split ->
            val splitName = split.substringAfterLast('/')
            commands += "cp ${ShellEscaper.quote(split)} ${ShellEscaper.quote("$writeBaseDir/$splitName")}"
        }

        // Copy native libs if extracted
        val nativeLibDir = app.nativeLibraryDir
        if (!nativeLibDir.isNullOrBlank()) {
            commands += "if [ -d ${ShellEscaper.quote(nativeLibDir)} ] && [ \"\$(ls -A ${ShellEscaper.quote(nativeLibDir)} 2>/dev/null)\" ]; then"
            commands += "  mkdir -p ${ShellEscaper.quote("$writeBaseDir/lib/${pathMap.primaryAbi}")}"
            commands += "  cp -a ${ShellEscaper.quote(nativeLibDir)}/. ${ShellEscaper.quote("$writeBaseDir/lib/${pathMap.primaryAbi}/")}"
            commands += "fi"
        }

        // Set strict Android 17 ownership, modes, and SELinux labels
        commands += "chown -R 0:0 $qTarget"
        commands += "find $qTarget -type d -exec chmod 0755 {} +"
        commands += "find $qTarget -type f -exec chmod 0644 {} +"
        commands += "chcon -R u:object_r:system_file:s0 $qTarget 2>/dev/null || true"

        // Generate privapp-permissions allowlist XML if installing into priv-app (prevents Android 17 bootloop!)
        if (destination.isPrivileged) {
            val etcSubPath = when (destination) {
                TargetSystemDestination.PRODUCT_PRIV_APP -> "system/product/etc/permissions"
                TargetSystemDestination.SYSTEM_EXT_PRIV_APP -> "system/system_ext/etc/permissions"
                else -> "system/etc/permissions"
            }
            val permDir = if (mode == ExecutionMode.SYSTEMLESS_OVERLAY) {
                "${HyperOsPathMapper.OVERLAY_MODULE_DIR}/$etcSubPath"
            } else {
                "/${etcSubPath.removePrefix("system/").let { if (destination == TargetSystemDestination.SYSTEM_PRIV_APP) "system/$it" else it }}"
            }
            val xmlPath = "$permDir/privapp-permissions-$pkg.xml"
            val privPerms = app.requestedPermissions
                .filter { it.startsWith("android.permission.") }
                .distinct()
                .take(40)
            val xmlEntries = privPerms.joinToString("\n") { perm ->
                "        <permission name=\"$perm\" />"
            }
            commands += "mkdir -p ${ShellEscaper.quote(permDir)}"
            commands += """
                cat << 'EOF_PERM' > ${ShellEscaper.quote(xmlPath)}
                <?xml version="1.0" encoding="utf-8"?>
                <permissions>
                    <privapp-permissions package="$pkg">
                $xmlEntries
                    </privapp-permissions>
                </permissions>
                EOF_PERM
            """.trimIndent()
            commands += "chmod 0644 ${ShellEscaper.quote(xmlPath)} && chown 0:0 ${ShellEscaper.quote(xmlPath)}"
            commands += "chcon u:object_r:system_file:s0 ${ShellEscaper.quote(xmlPath)} 2>/dev/null || true"
        }

        // Clean stale package cache so newly promoted system app registers cleanly on boot
        commands += "rm -rf /data/system/package_cache/* 2>/dev/null || true"
        if (mode == ExecutionMode.DIRECT_RW_MOUNT) {
            commands += "mount -o ro,remount /system 2>/dev/null || true"
        }
        commands += "sync"
        commands += "echo '[OK] Installed $pkg into ${destination.label}/$folderName. Reboot to activate as system app.'"

        return OperationPlan(
            type = OperationType.CONVERT_USER_TO_SYSTEM,
            packageName = pkg,
            appLabel = app.label,
            executionMode = mode,
            summary = "Copies APK, splits, and native libs to ${destination.label}/$folderName with 0755/0644 & system_file SELinux labels${if (destination.isPrivileged) " plus auto-generated privapp-permissions XML" else ""}.",
            commands = commands,
            scriptPreview = commands.joinToString("\n"),
            requiresReboot = true,
            backupPath = if (createBackupFirst) backupDir else null,
            affectedPathsCount = 3 + app.splitSourceDirs.size + (if (destination.isPrivileged) 1 else 0)
        )
    }

    fun planPromoteUpdateToFactory(
        app: ManagedApp,
        pathMap: AppPathMap,
        mode: ExecutionMode,
        createBackupFirst: Boolean = true
    ): OperationPlan {
        val pkg = ShellEscaper.requireValidPackageName(app.packageName)
        val qPkg = ShellEscaper.quote(pkg)
        val ts = timestampId()
        val factoryDir = pathMap.factoryAppDir ?: "/product/priv-app/${ShellEscaper.sanitizeFolderName(app.appFolderName)}"
        val safeFactoryDir = ShellEscaper.requireSafeDeletablePath(factoryDir)
        val factoryApkName = pathMap.factoryApkPath?.substringAfterLast('/')
            ?.takeIf { it.endsWith(".apk") }
            ?: "${ShellEscaper.sanitizeFolderName(app.appFolderName)}.apk"
        val updateDir = pathMap.updateAppDir ?: app.activeSourceDir.substringBeforeLast('/')
        val safeUpdateDir = ShellEscaper.requireSafeDeletablePath(updateDir)
        val backupDir = "${HyperOsPathMapper.BACKUP_ROOT_DIR}/${ts}_${pkg}"

        val writeDir = if (mode == ExecutionMode.SYSTEMLESS_OVERLAY) {
            HyperOsPathMapper.toSystemlessOverlayPath(safeFactoryDir)
        } else {
            safeFactoryDir
        }

        val commands = mutableListOf<String>()
        commands += "# === SysRoot Manager: Promote Store Update -> Factory Version ==="
        commands += "# Target: ${app.label} ($pkg) v${app.versionName} (${app.versionCode})"
        commands += "# Source Update: $safeUpdateDir"
        commands += "# Factory Slot : $safeFactoryDir"
        commands += "set -e"
        commands += "am force-stop $qPkg 2>/dev/null || true"

        if (createBackupFirst) {
            val qBackup = ShellEscaper.quote(backupDir)
            commands += "mkdir -p $qBackup"
            commands += "cp -a ${ShellEscaper.quote(safeFactoryDir)} $qBackup/factory_app 2>/dev/null || true"
            commands += """
                cat << 'EOF_META' > $qBackup/meta.txt
                PACKAGE=$pkg
                LABEL=${app.label.replace('\n', ' ')}
                FACTORY_PATH=$safeFactoryDir
                TIMESTAMP=$ts
                OPERATION=PROMOTE_UPDATE
                EOF_META
            """.trimIndent()
        }

        if (mode == ExecutionMode.SYSTEMLESS_OVERLAY) {
            commands += ensureOverlayModuleCommands()
            commands += "rm -rf ${ShellEscaper.quote(writeDir)} && mkdir -p ${ShellEscaper.quote(writeDir)}"
            commands += "touch ${ShellEscaper.quote("$writeDir/.replace")}"
        } else {
            val mountRoot = ShellEscaper.quote(app.partition.mountRoot)
            commands += "mount -o rw,remount $mountRoot 2>/dev/null || mount -o rw,remount / 2>/dev/null"
            commands += "rm -rf ${ShellEscaper.quote("$writeDir/oat")} ${ShellEscaper.quote("$writeDir/lib")} ${ShellEscaper.quote(writeDir)}/*.apk"
            commands += "mkdir -p ${ShellEscaper.quote(writeDir)}"
        }

        // Copy updated base.apk + all split APKs into factory folder
        commands += "cp ${ShellEscaper.quote(app.activeSourceDir)} ${ShellEscaper.quote("$writeDir/$factoryApkName")}"
        app.splitSourceDirs.forEach { split ->
            val splitName = split.substringAfterLast('/')
            commands += "cp ${ShellEscaper.quote(split)} ${ShellEscaper.quote("$writeDir/$splitName")}"
        }

        // Copy updated native libraries
        val updateLibDir = "$safeUpdateDir/lib"
        commands += "if [ -d ${ShellEscaper.quote(updateLibDir)} ]; then"
        commands += "  cp -a ${ShellEscaper.quote(updateLibDir)} ${ShellEscaper.quote("$writeDir/lib")}"
        commands += "fi"

        // Fix ownership, permissions, and SELinux context
        val qWriteDir = ShellEscaper.quote(writeDir)
        commands += "chown -R 0:0 $qWriteDir"
        commands += "find $qWriteDir -type d -exec chmod 0755 {} +"
        commands += "find $qWriteDir -type f -exec chmod 0644 {} +"
        commands += "chcon -R u:object_r:system_file:s0 $qWriteDir 2>/dev/null || true"

        // Remove redundant /data/app update container & old OAT/parse caches (preserving /data/user data!)
        commands += "rm -rf ${ShellEscaper.quote(safeUpdateDir)}"
        commands += "rm -f /data/dalvik-cache/arm64/*${ShellEscaper.quote(pkg)}* /data/dalvik-cache/arm/*${ShellEscaper.quote(pkg)}* 2>/dev/null || true"
        commands += "rm -rf /data/system/package_cache/* 2>/dev/null || true"

        if (mode == ExecutionMode.DIRECT_RW_MOUNT) {
            commands += "mount -o ro,remount ${ShellEscaper.quote(app.partition.mountRoot)} 2>/dev/null || true"
        }
        commands += "sync"
        commands += "echo '[OK] Promoted update v${app.versionName} into factory slot $safeFactoryDir. User data preserved. Reboot required.'"

        return OperationPlan(
            type = OperationType.PROMOTE_UPDATE_TO_FACTORY,
            packageName = pkg,
            appLabel = app.label,
            executionMode = mode,
            summary = "Integrates Play Store/GetApps update v${app.versionName} (base + ${app.splitSourceDirs.size} splits + native libs) into $safeFactoryDir, purges redundant /data/app container & stale ART/package cache, and preserves all user data.",
            commands = commands,
            scriptPreview = commands.joinToString("\n"),
            requiresReboot = true,
            backupPath = if (createBackupFirst) backupDir else null,
            affectedPathsCount = 4 + app.splitSourceDirs.size
        )
    }

    private fun ensureOverlayModuleCommands(): List<String> {
        val modDir = ShellEscaper.quote(HyperOsPathMapper.OVERLAY_MODULE_DIR)
        return listOf(
            "mkdir -p $modDir/system",
            """
                if [ ! -f $modDir/module.prop ]; then
                  cat << 'EOF_PROP' > $modDir/module.prop
                id=sysroot_manager_overlay
                name=SysRoot Manager Systemless Overlay
                version=v1.0
                versionCode=1
                author=SysRoot Manager
                description=Systemless Android 17 / HyperOS 4 system app whiteouts, conversions, and promoted updates.
                EOF_PROP
                fi
            """.trimIndent()
        )
    }
}
