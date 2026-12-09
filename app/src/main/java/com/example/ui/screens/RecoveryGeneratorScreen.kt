package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.BackupRecord
import com.example.domain.model.GeneratedRecoveryBundle
import com.example.domain.model.OperationExecutionResult
import com.example.domain.model.RecoveryOptions
import com.example.ui.theme.LocalSysRootColors
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoCodeStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecoveryGeneratorScreen(
    options: RecoveryOptions,
    bundle: GeneratedRecoveryBundle,
    backups: List<BackupRecord>,
    executionLogs: List<OperationExecutionResult>,
    onUpdateOptions: ((RecoveryOptions) -> RecoveryOptions) -> Unit,
    onToggleBackupPackage: (String) -> Unit,
    onExportFlashableZip: () -> Unit,
    onExportStandaloneSh: () -> Unit,
    onCopyScript: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalSysRootColors.current
    var previewTab by remember { mutableIntStateOf(0) } // 0 = update-binary (ZIP), 1 = sysroot_rescue.sh
    val activeScript = if (previewTab == 0) bundle.updateBinaryScript else bundle.standaloneRescueShellScript

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "rescue_header") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Healing,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Custom Recovery Bootloop Rescue",
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                        Text(
                            text = "Generates a minimal POSIX-shell flashable ZIP (META-INF/com/google/android/update-binary) for TWRP, OrangeFox, and PitchBlack recovery. Keep a copy on /sdcard or USB-OTG before modifying system apps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onExportFlashableZip,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("export_recovery_zip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Archive,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_export_zip))
                            }
                            OutlinedButton(
                                onClick = onExportStandaloneSh,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, sem.accentCyan),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("export_recovery_sh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    tint = sem.accentCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(".sh", color = sem.accentCyan)
                            }
                        }
                    }
                }
            }

            // Recovery Action Toggles
            item(key = "rescue_options") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, sem.hairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Recovery Actions",
                            style = MaterialTheme.typography.titleMedium
                        )

                        RecoveryToggleRow(
                            title = "Disable SysRoot Overlay Module",
                            subtitle = "Creates disable/remove flags in /data/adb/modules/sysroot_manager_overlay to instantly revert all systemless whiteouts & edits.",
                            checked = options.disableSysRootOverlayModule,
                            onCheckedChange = { checked ->
                                onUpdateOptions { it.copy(disableSysRootOverlayModule = checked) }
                            },
                            testTag = "toggle_disable_overlay"
                        )

                        RecoveryToggleRow(
                            title = "Wipe Package & Dalvik Cache",
                            subtitle = "Flushes /data/system/package_cache/*, /data/dalvik-cache/*, and /data/resource-cache/* (fixes HyperOS 4 ART parse bootloops).",
                            checked = options.wipePackageAndDalvikCache,
                            onCheckedChange = { checked ->
                                onUpdateOptions { it.copy(wipePackageAndDalvikCache = checked) }
                            },
                            testTag = "toggle_wipe_cache"
                        )

                        RecoveryToggleRow(
                            title = "Restore SysRoot Backups",
                            subtitle = "Restores snapshots saved in /data/adb/sysroot_backups/ before destructive actions.",
                            checked = options.restoreBackedUpPackages,
                            onCheckedChange = { checked ->
                                onUpdateOptions { it.copy(restoreBackedUpPackages = checked) }
                            },
                            testTag = "toggle_restore_backups"
                        )

                        RecoveryToggleRow(
                            title = "Magisk / KernelSU Safe Mode",
                            subtitle = "Disables ALL modules in /data/adb/modules/* to guarantee boot if another module conflicts.",
                            checked = options.enableMagiskKsuSafeMode,
                            onCheckedChange = { checked ->
                                onUpdateOptions { it.copy(enableMagiskKsuSafeMode = checked) }
                            },
                            testTag = "toggle_magisk_safemode"
                        )

                        RecoveryToggleRow(
                            title = "Reset package-restrictions.xml",
                            subtitle = "Re-enables any system packages disabled via pm uninstall --user 0.",
                            checked = options.resetPackageRestrictions,
                            onCheckedChange = { checked ->
                                onUpdateOptions { it.copy(resetPackageRestrictions = checked) }
                            },
                            testTag = "toggle_reset_restrictions"
                        )

                        RecoveryToggleRow(
                            title = "Direct RW Partition Restore",
                            subtitle = "Enable only if you used Direct RW Mount mode on an unlocked RW super partition.",
                            checked = options.attemptRwPartitionRestore,
                            onCheckedChange = { checked ->
                                onUpdateOptions { it.copy(attemptRwPartitionRestore = checked) }
                            },
                            testTag = "toggle_rw_restore"
                        )
                    }
                }
            }

            // Detected Backups Selection
            if (backups.isNotEmpty()) {
                item(key = "backup_snapshots_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, sem.hairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Detected Snapshots (/data/adb/sysroot_backups)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            backups.forEach { backup ->
                                val selected = options.selectedPackagesToRestore.isEmpty() ||
                                    backup.packageName in options.selectedPackagesToRestore
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = selected,
                                        onCheckedChange = { onToggleBackupPackage(backup.packageName) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${backup.appLabel} (${backup.packageName})",
                                            style = MonoBadgeStyle.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "${backup.originalFactoryPath} • ${backup.timestampLabel}",
                                            style = MonoCodeStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Script Preview
            item(key = "script_preview_card") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, sem.hairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Code,
                                    contentDescription = null,
                                    tint = sem.accentCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Generated Recovery Script",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            OutlinedButton(
                                onClick = { onCopyScript(activeScript) },
                                modifier = Modifier.testTag("copy_recovery_script_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_copy_script))
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = previewTab == 0,
                                onClick = { previewTab = 0 },
                                label = { Text("META-INF/update-binary") },
                                modifier = Modifier.testTag("tab_update_binary")
                            )
                            FilterChip(
                                selected = previewTab == 1,
                                onClick = { previewTab = 1 },
                                label = { Text("sysroot_rescue.sh") },
                                modifier = Modifier.testTag("tab_standalone_sh")
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 340.dp)
                                .background(sem.codeSurface, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .testTag("recovery_script_preview_box")
                        ) {
                            Text(
                                text = activeScript,
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Session Root Audit Log
            if (executionLogs.isNotEmpty()) {
                item(key = "audit_log_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Session Execution Audit Log (${executionLogs.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                items(executionLogs, key = { it.timestampMs }) { log ->
                    val timeStr = remember(log.timestampMs) {
                        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(log.timestampMs))
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (log.success) sem.riskSafe.copy(alpha = 0.45f) else sem.riskCritical.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (log.success) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                    contentDescription = null,
                                    tint = if (log.success) sem.riskSafe else sem.riskCritical,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "$timeStr • ${log.operationType.title}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            Text(
                                text = "${log.packageName} (exit ${log.exitCode})",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val snippet = (log.stdout.ifBlank { log.stderr }).take(220)
                            if (snippet.isNotBlank()) {
                                Text(
                                    text = snippet,
                                    style = MonoCodeStyle,
                                    color = if (log.success) MaterialTheme.colorScheme.primary else sem.riskCritical
                                )
                            }
                        }
                    }
                }
            }

            item(key = "rescue_bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun RecoveryToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
