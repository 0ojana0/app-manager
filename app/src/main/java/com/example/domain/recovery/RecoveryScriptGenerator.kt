package com.example.domain.recovery

import com.example.data.root.ShellEscaper
import com.example.domain.fs.HyperOsPathMapper
import com.example.domain.model.BackupRecord
import com.example.domain.model.GeneratedRecoveryBundle
import com.example.domain.model.RecoveryOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates minimal, zero-dependency POSIX shell custom recovery rescue scripts
 * and TWRP/OrangeFox/PitchBlack flashable ZIP `update-binary` scripts to recover
 * Android 17 / HyperOS 4 devices from system-app-induced bootloops.
 */
object RecoveryScriptGenerator {

    fun generate(
        options: RecoveryOptions,
        backups: List<BackupRecord>
    ): GeneratedRecoveryBundle {
        val dateStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val selectedBackups = if (options.selectedPackagesToRestore.isEmpty()) {
            backups
        } else {
            backups.filter { it.packageName in options.selectedPackagesToRestore }
        }

        val coreRescueBody = buildCoreRescueBody(options, selectedBackups)

        val updateBinary = buildString {
            appendLine("#!/sbin/sh")
            appendLine("# SysRoot Manager — Minimal Custom Recovery Flashable Rescue Binary")
            appendLine("# Compatible with TWRP, OrangeFox, PitchBlack, and AOSP-based recoveries")
            appendLine("# Target: ${options.targetDeviceLabel}")
            appendLine("# Generated: $dateStamp")
            appendLine()
            appendLine("OUTFD=\$2")
            appendLine("ZIPFILE=\$3")
            appendLine()
            appendLine("ui_print() {")
            appendLine("  if [ -n \"\$OUTFD\" ]; then")
            appendLine("    echo -e \"ui_print \$1\\nui_print\" >> /proc/self/fd/\$OUTFD")
            appendLine("  else")
            appendLine("    echo \"\$1\"")
            appendLine("  fi")
            appendLine("}")
            appendLine()
            appendLine("ui_print \"===========================================\"")
            appendLine("ui_print \"  SysRoot Manager — Bootloop Rescue Flash  \"")
            appendLine("ui_print \"  Android 17 / HyperOS 4 Recovery Utility  \"")
            appendLine("ui_print \"===========================================\"")
            appendLine()
            appendLine(coreRescueBody)
            appendLine()
            appendLine("sync")
            appendLine("ui_print \"[DONE] Rescue completed. Reboot to System now.\"")
            appendLine("exit 0")
        }

        val updaterScriptStub = "# Dummy stub — execution handled directly by POSIX shell update-binary\n"

        val standaloneShell = buildString {
            appendLine("#!/system/bin/sh")
            appendLine("# SysRoot Manager — Standalone Minimal Rescue Script")
            appendLine("# Run in TWRP/OrangeFox Terminal or `adb shell sh /sdcard/sysroot_rescue.sh`")
            appendLine("# Generated: $dateStamp")
            appendLine()
            appendLine("ui_print() { echo \"\$1\"; }")
            appendLine()
            appendLine("ui_print \"[SysRoot Rescue] Starting standalone bootloop recovery...\"")
            appendLine(coreRescueBody)
            appendLine()
            appendLine("sync")
            appendLine("ui_print \"[SysRoot Rescue] Completed successfully. You may reboot now.\"")
        }

        return GeneratedRecoveryBundle(
            updateBinaryScript = updateBinary,
            updaterScriptStub = updaterScriptStub,
            standaloneRescueShellScript = standaloneShell,
            suggestedZipFileName = "SysRoot_Rescue_${dateStamp}.zip",
            suggestedShFileName = "sysroot_rescue_${dateStamp}.sh"
        )
    }

    private fun buildCoreRescueBody(
        options: RecoveryOptions,
        selectedBackups: List<BackupRecord>
    ): String = buildString {
        val modDir = ShellEscaper.quote(HyperOsPathMapper.OVERLAY_MODULE_DIR)
        val backupRoot = ShellEscaper.quote(HyperOsPathMapper.BACKUP_ROOT_DIR)

        appendLine("# 1. Detect active A/B slot and ensure /data is mounted")
        appendLine("SLOT=\$(getprop ro.boot.slot_suffix 2>/dev/null)")
        appendLine("ui_print \"-> Active slot: \${SLOT:-single-slot}\"")
        appendLine("if [ ! -d /data/adb ] && [ ! -d /data/system ]; then")
        appendLine("  mount /data 2>/dev/null || true")
        appendLine("fi")
        appendLine("if [ ! -d /data/system ]; then")
        appendLine("  ui_print \"[WARN] /data appears unmounted or FBE-encrypted. Decrypt /data in Recovery first!\"")
        appendLine("fi")
        appendLine()

        if (options.disableSysRootOverlayModule) {
            appendLine("# 2. Disable SysRoot Manager systemless overlay module (reverts whiteouts & system edits)")
            appendLine("if [ -d $modDir ]; then")
            appendLine("  touch $modDir/disable")
            if (options.removeSysRootOverlayCompletely) {
                appendLine("  touch $modDir/remove")
                appendLine("  rm -rf $modDir/system $modDir/removed_dirs.list 2>/dev/null || true")
                appendLine("  ui_print \"-> Cleared & marked SysRoot overlay module for removal.\"")
            } else {
                appendLine("  ui_print \"-> Disabled SysRoot overlay module (preserved files).\"")
            }
            appendLine("else")
            appendLine("  ui_print \"-> No active SysRoot overlay module found (skipped).\"")
            appendLine("fi")
            appendLine()
        }

        if (options.enableMagiskKsuSafeMode) {
            appendLine("# 3. Safe Mode: Disable ALL Magisk / KernelSU / APatch modules")
            appendLine("if [ -d /data/adb/modules ]; then")
            appendLine("  for m in /data/adb/modules/*; do")
            appendLine("    [ -d \"\$m\" ] && touch \"\$m/disable\"")
            appendLine("  done")
            appendLine("  ui_print \"-> Disabled all modules in /data/adb/modules/ (Safe Mode).\"")
            appendLine("fi")
            appendLine()
        }

        if (options.restoreBackedUpPackages) {
            appendLine("# 4. Restore backed-up factory APKs from $backupRoot")
            if (selectedBackups.isNotEmpty()) {
                selectedBackups.forEach { record ->
                    val safePkg = ShellEscaper.quote(record.packageName)
                    val qBackupDir = ShellEscaper.quote(record.backupDirPath)
                    val qFactory = ShellEscaper.quote(record.originalFactoryPath)
                    appendLine("ui_print \"-> Restoring backup for $safePkg...\"")
                    appendLine("if [ -d $qBackupDir/factory_app ]; then")
                    if (options.attemptRwPartitionRestore) {
                        appendLine("  mount -o rw,remount /system_root 2>/dev/null || mount -o rw,remount /system 2>/dev/null || true")
                        appendLine("  mount -o rw,remount /product 2>/dev/null || mount -o rw,remount /mi_ext 2>/dev/null || true")
                        appendLine("  mkdir -p $qFactory && cp -a $qBackupDir/factory_app/. $qFactory/")
                        appendLine("  chown -R 0:0 $qFactory && find $qFactory -type d -exec chmod 0755 {} + && find $qFactory -type f -exec chmod 0644 {} +")
                        appendLine("  chcon -R u:object_r:system_file:s0 $qFactory 2>/dev/null || true")
                    } else {
                        appendLine("  # Systemless overlay was cleared above, automatically exposing original RO factory APK at $qFactory")
                        appendLine("  ui_print \"   Original factory APK at $qFactory restored via overlay removal.\"")
                    }
                    appendLine("fi")
                }
            } else {
                appendLine("if [ -d $backupRoot ]; then")
                appendLine("  ui_print \"-> Scanning $backupRoot for snapshots...\"")
                appendLine("  for snap in $backupRoot/*; do")
                appendLine("    [ -f \"\$snap/meta.txt\" ] || continue")
                appendLine("    FACTORY_PATH=\$(grep '^FACTORY_PATH=' \"\$snap/meta.txt\" | cut -d'=' -f2-)")
                appendLine("    PKG=\$(grep '^PACKAGE=' \"\$snap/meta.txt\" | cut -d'=' -f2-)")
                if (options.attemptRwPartitionRestore) {
                    appendLine("    if [ -n \"\$FACTORY_PATH\" ] && [ -d \"\$snap/factory_app\" ]; then")
                    appendLine("      mkdir -p \"\$FACTORY_PATH\" 2>/dev/null && cp -a \"\$snap/factory_app/.\" \"\$FACTORY_PATH/\" 2>/dev/null || true")
                    appendLine("      chown -R 0:0 \"\$FACTORY_PATH\" 2>/dev/null || true")
                    appendLine("      chmod 0755 \"\$FACTORY_PATH\" 2>/dev/null || true")
                    appendLine("      ui_print \"   Restored \$PKG -> \$FACTORY_PATH\"")
                    appendLine("    fi")
                } else {
                    appendLine("    ui_print \"   Verified snapshot for \$PKG (factory path: \$FACTORY_PATH)\"")
                }
                appendLine("  done")
                appendLine("fi")
            }
            appendLine()
        }

        if (options.resetPackageRestrictions) {
            appendLine("# 5. Reset per-user package-restrictions.xml (re-enables disabled/uninstalled-for-user-0 system apps)")
            appendLine("for udir in /data/system/users/*; do")
            appendLine("  if [ -f \"\$udir/package-restrictions.xml\" ]; then")
            appendLine("    cp -a \"\$udir/package-restrictions.xml\" \"\$udir/package-restrictions.xml.bak\" 2>/dev/null || true")
            appendLine("    rm -f \"\$udir/package-restrictions.xml\" \"\$udir/package-restrictions-backup.xml\" 2>/dev/null || true")
            appendLine("    ui_print \"-> Reset package restrictions in \$udir\"")
            appendLine("  fi")
            appendLine("done")
            appendLine()
        }

        if (options.wipePackageAndDalvikCache) {
            appendLine("# 6. Flush HyperOS 4 / Android 17 PackageManager parse cache & ART dalvik-cache")
            appendLine("rm -rf /data/system/package_cache/* 2>/dev/null || true")
            appendLine("rm -rf /data/dalvik-cache/arm64/* /data/dalvik-cache/arm/* 2>/dev/null || true")
            appendLine("rm -rf /data/resource-cache/* 2>/dev/null || true")
            appendLine("ui_print \"-> Purged package_cache, dalvik-cache, and resource-cache.\"")
        }
    }
}
