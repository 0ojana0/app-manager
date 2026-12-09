package com.example.domain.recovery

import com.example.domain.model.GeneratedRecoveryBundle
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Packages the generated minimal recovery rescue script into a real, standard TWRP / OrangeFox
 * flashable ZIP archive (`META-INF/com/google/android/update-binary` + `updater-script` + standalone `.sh`).
 */
object RecoveryZipExporter {

    fun writeFlashableZip(bundle: GeneratedRecoveryBundle, outputStream: OutputStream) {
        ZipOutputStream(outputStream).use { zos ->
            addTextEntry(
                zos = zos,
                entryName = "META-INF/com/google/android/update-binary",
                content = bundle.updateBinaryScript
            )
            addTextEntry(
                zos = zos,
                entryName = "META-INF/com/google/android/updater-script",
                content = bundle.updaterScriptStub
            )
            addTextEntry(
                zos = zos,
                entryName = "sysroot_rescue.sh",
                content = bundle.standaloneRescueShellScript
            )
            addTextEntry(
                zos = zos,
                entryName = "README_RECOVERY.txt",
                content = """
                    SysRoot Manager — Minimal Custom Recovery Rescue Package
                    ========================================================
                    1. Boot into TWRP, OrangeFox, or PitchBlack Custom Recovery.
                    2. Decrypt /data if prompted with your lockscreen PIN/pattern.
                    3. Flash this ZIP via Install (or `adb sideload ${bundle.suggestedZipFileName}`).
                    4. Alternatively, extract and run `sh sysroot_rescue.sh` in Recovery Terminal.
                    5. Reboot to System.
                """.trimIndent() + "\n"
            )
        }
    }

    private fun addTextEntry(zos: ZipOutputStream, entryName: String, content: String) {
        val normalizedLf = content.replace("\r\n", "\n")
        val entry = ZipEntry(entryName)
        zos.putNextEntry(entry)
        zos.write(normalizedLf.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }
}
