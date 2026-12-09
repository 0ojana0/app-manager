package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.OperationExecutionResult
import com.example.domain.model.OperationPlan
import com.example.domain.model.OperationType
import com.example.domain.model.SafetyReport
import com.example.domain.model.SafetyRiskTier
import com.example.domain.model.TargetSystemDestination
import com.example.ui.theme.LocalSysRootColors
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoCodeStyle

/**
 * Safety-gated dry-run confirmation dialog for root operations.
 * Blocks accidental removal of CRITICAL_BOOTLOOP system packages by requiring explicit confirmation
 * and package name verification, and allows generating a recovery zip first.
 */
@Composable
fun OperationConfirmationDialog(
    plan: OperationPlan,
    safetyReport: SafetyReport?,
    isRootAvailable: Boolean,
    onConfirmExecute: () -> Unit,
    onCopyScript: (String) -> Unit,
    onOpenRecoveryGenerator: () -> Unit,
    onDismiss: () -> Unit
) {
    val sem = LocalSysRootColors.current
    val isDestructiveCritical = plan.type == OperationType.UNINSTALL_SYSTEM_PURGE &&
        safetyReport?.riskTier == SafetyRiskTier.CRITICAL_BOOTLOOP
    val isHighRiskRemoval = plan.type == OperationType.UNINSTALL_SYSTEM_PURGE &&
        safetyReport?.riskTier == SafetyRiskTier.HIGH_SYSTEM_INSTABILITY

    var acknowledgedRisk by remember(plan) { mutableStateOf(false) }
    var typedPackageConfirm by remember(plan) { mutableStateOf("") }
    var showFullScript by remember(plan) { mutableStateOf(false) }

    val canExecute = isRootAvailable && when {
        isDestructiveCritical -> acknowledgedRisk && typedPackageConfirm.trim() == plan.packageName
        isHighRiskRemoval -> acknowledgedRisk
        else -> true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isDestructiveCritical) Icons.Filled.Dangerous else Icons.Filled.Terminal,
                    contentDescription = null,
                    tint = if (isDestructiveCritical) sem.riskCritical else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = plan.type.title,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${plan.appLabel} (${plan.packageName})",
                    style = MonoBadgeStyle.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = plan.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Safety Dependency Gate Banner
                if (safetyReport != null && (isDestructiveCritical || isHighRiskRemoval)) {
                    val accent = sem.riskForeground(safetyReport.riskTier)
                    val bg = sem.riskContainer(safetyReport.riskTier)
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("critical_safety_warning_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = safetyReport.riskTier.label,
                                    style = MonoBadgeStyle.copy(fontWeight = FontWeight.Bold),
                                    color = accent
                                )
                            }
                            Text(
                                text = safetyReport.riskTier.recommendation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            safetyReport.warnings.take(3).forEach { w ->
                                Text(
                                    text = "• ${w.title}: ${w.detail}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (safetyReport.dependentPackages.isNotEmpty()) {
                                Text(
                                    text = "Dependent packages: ${safetyReport.dependentPackages.take(4).joinToString(", ")}",
                                    style = MonoCodeStyle,
                                    color = accent
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenRecoveryGenerator()
                                },
                                border = BorderStroke(1.dp, accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("generate_rescue_before_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Healing,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Generate Custom Recovery Rescue ZIP First", color = accent)
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = acknowledgedRisk,
                            onCheckedChange = { acknowledgedRisk = it },
                            modifier = Modifier.testTag("acknowledge_bootloop_checkbox")
                        )
                        Text(
                            text = "I have a Custom Recovery rescue ZIP ready and accept the bootloop risk.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (isDestructiveCritical) {
                        OutlinedTextField(
                            value = typedPackageConfirm,
                            onValueChange = { typedPackageConfirm = it },
                            label = { Text("Type exact package name to unlock") },
                            placeholder = { Text(plan.packageName, style = MonoCodeStyle) },
                            singleLine = true,
                            textStyle = MonoCodeStyle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_package_name_input")
                        )
                    }
                }

                if (!isRootAvailable) {
                    Surface(
                        color = sem.riskModerateBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, sem.riskModerate.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Root access (su) is not granted on this device. You can inspect or copy the exact shell plan below for ADB/root execution.",
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.riskModerate,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Expandable Dry-Run Shell Script Preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showFullScript = !showFullScript },
                        modifier = Modifier.testTag("toggle_script_preview_button")
                    ) {
                        Text(if (showFullScript) "Hide Shell Plan" else "Inspect Shell Plan (${plan.commands.size} steps)")
                    }
                    TextButton(
                        onClick = { onCopyScript(plan.scriptPreview) },
                        modifier = Modifier.testTag("copy_plan_script_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy")
                    }
                }

                if (showFullScript) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .background(sem.codeSurface, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = plan.scriptPreview,
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmExecute,
                enabled = canExecute,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructiveCritical) sem.riskCritical else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("confirm_execute_operation_button")
            ) {
                Text(if (isRootAvailable) "Execute as Root" else "Root Required")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_operation_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Dialog allowing user to choose target partition when converting a User App -> System App.
 */
@Composable
fun SelectSystemDestinationDialog(
    appLabel: String,
    onSelect: (TargetSystemDestination) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(TargetSystemDestination.PRODUCT_PRIV_APP) }
    val sem = LocalSysRootColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Convert $appLabel to System",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Select target Android 17 / HyperOS 4 partition. priv-app targets automatically generate a privapp-permissions XML allowlist to prevent bootloops.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                TargetSystemDestination.entries.forEach { dest ->
                    Surface(
                        onClick = { selected = dest },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected == dest) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected == dest) MaterialTheme.colorScheme.primary else sem.hairlineBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dest_option_${dest.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected == dest,
                                onClick = { selected = dest }
                            )
                            Column {
                                Text(
                                    text = dest.label,
                                    style = MonoBadgeStyle.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (dest.isPrivileged) "Privileged + auto XML allowlist" else "Standard system app",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelect(selected) },
                modifier = Modifier.testTag("confirm_system_dest_button")
            ) {
                Text("Review Shell Plan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Displays stdout, stderr, exit code, and reboot advisory after executing a root operation.
 */
@Composable
fun ExecutionResultDialog(
    result: OperationExecutionResult,
    onDismiss: () -> Unit
) {
    val sem = LocalSysRootColors.current
    val accent = if (result.success) sem.riskSafe else sem.riskCritical

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (result.success) Icons.Filled.CheckCircle else Icons.Filled.Error,
                    contentDescription = null,
                    tint = accent
                )
                Text(
                    text = if (result.success) "Operation Completed" else "Operation Failed (Exit ${result.exitCode})",
                    style = MaterialTheme.typography.titleMedium,
                    color = accent
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${result.operationType.title}\n${result.packageName}",
                    style = MonoBadgeStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (result.backupCreatedAt != null) {
                    Text(
                        text = "Backup saved: ${result.backupCreatedAt}",
                        style = MonoCodeStyle,
                        color = sem.accentCyan
                    )
                }
                if (result.requiresReboot) {
                    Surface(
                        color = sem.riskModerateBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, sem.riskModerate.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Reboot recommended so Magisk/KernelSU overlay mounts and PackageManager re-index cleanly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.riskModerate,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                HorizontalDivider(color = sem.hairlineBorder)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .background(sem.codeSurface, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    val output = buildString {
                        if (result.stdout.isNotBlank()) {
                            appendLine("STDOUT:")
                            appendLine(result.stdout)
                        }
                        if (result.stderr.isNotBlank()) {
                            appendLine("STDERR:")
                            appendLine(result.stderr)
                        }
                        if (result.stdout.isBlank() && result.stderr.isBlank()) {
                            append("(no shell output)")
                        }
                    }
                    Text(
                        text = output,
                        style = MonoCodeStyle,
                        color = if (result.success) MaterialTheme.colorScheme.primary else sem.riskCritical
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_execution_result_button")
            ) {
                Text("Done")
            }
        }
    )
}
