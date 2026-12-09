package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppPartition
import com.example.domain.model.ExecutionMode
import com.example.domain.model.PathPresence
import com.example.domain.model.RootEnvironment
import com.example.domain.model.SafetyRiskTier
import com.example.ui.theme.LocalSysRootColors
import com.example.ui.theme.MonoBadgeStyle
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes < 0L) return "—"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

@Composable
fun AppIconBox(
    drawable: Drawable?,
    contentDescription: String,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val imageBitmap = remember(drawable) {
        drawable?.let { d ->
            runCatching {
                val bmp = if (d is BitmapDrawable && d.bitmap != null) {
                    d.bitmap
                } else {
                    val w = d.intrinsicWidth.coerceIn(48, 144)
                    val h = d.intrinsicHeight.coerceIn(48, 144)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
                        val canvas = Canvas(bitmap)
                        d.setBounds(0, 0, canvas.width, canvas.height)
                        d.draw(canvas)
                    }
                }
                bmp.asImageBitmap()
            }.getOrNull()
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, LocalSysRootColors.current.hairlineBorder, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                modifier = Modifier
                    .size(size - 6.dp)
                    .clip(RoundedCornerShape(9.dp))
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Android,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

@Composable
fun RiskBadge(
    tier: SafetyRiskTier,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val sem = LocalSysRootColors.current
    val fg = sem.riskForeground(tier)
    val bg = sem.riskContainer(tier)
    val icon = when (tier) {
        SafetyRiskTier.CRITICAL_BOOTLOOP -> Icons.Filled.GppBad
        SafetyRiskTier.HIGH_SYSTEM_INSTABILITY -> Icons.Filled.Warning
        SafetyRiskTier.MODERATE_FEATURE_LOSS -> Icons.Filled.GppMaybe
        SafetyRiskTier.SAFE_BLOATWARE -> Icons.Filled.GppGood
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tier.label,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (compact) tier.shortLabel else tier.label,
                style = MonoBadgeStyle,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PartitionBadge(
    partition: AppPartition,
    modifier: Modifier = Modifier
) {
    val sem = LocalSysRootColors.current
    val (bg, fg) = when {
        partition.isHyperOsSpecific -> sem.accentCyanBg to sem.accentCyan
        partition.isPrivileged -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f) to MaterialTheme.colorScheme.tertiary
        partition.isSystemPartition -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) to MaterialTheme.colorScheme.primary
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Text(
            text = "/${partition.label}",
            style = MonoBadgeStyle,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
fun PresenceChip(
    presence: PathPresence,
    sizeBytes: Long,
    modifier: Modifier = Modifier
) {
    val sem = LocalSysRootColors.current
    val (fg, bg) = when (presence) {
        PathPresence.EXISTS_FILE, PathPresence.EXISTS_DIR -> sem.riskSafe to sem.riskSafeBg
        PathPresence.EXISTS_SYMLINK -> sem.accentCyan to sem.accentCyanBg
        PathPresence.EXPECTED_ABSENT -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
        PathPresence.ROOT_REQUIRED -> sem.riskModerate to sem.riskModerateBg
    }
    val text = if (sizeBytes > 0L) "${presence.label} • ${formatBytes(sizeBytes)}" else presence.label

    Surface(
        color = bg,
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(0.8.dp, fg.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MonoBadgeStyle,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
fun RootTelemetryCard(
    rootEnv: RootEnvironment,
    executionMode: ExecutionMode,
    promotableCount: Int,
    systemCount: Int,
    onRefresh: () -> Unit,
    onToggleExecutionMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalSysRootColors.current
    val statusColor = if (rootEnv.isRootAvailable) sem.riskSafe else sem.riskModerate
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.surface,
            if (rootEnv.isRootAvailable) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                sem.riskModerateBg.copy(alpha = 0.55f)
            }
        )
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(gradient)
            .testTag("root_telemetry_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (!rootEnv.isChecked) {
                            stringResource(R.string.root_status_checking)
                        } else if (rootEnv.isRootAvailable) {
                            "${stringResource(R.string.root_status_granted)} • ${rootEnv.rootManager}"
                        } else {
                            stringResource(R.string.root_status_denied)
                        },
                        style = MonoBadgeStyle.copy(fontWeight = FontWeight.Bold),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = rootEnv.osDisplay,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_root_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Compact Telemetry Metrics Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryPill(
                    label = "SELINUX",
                    value = rootEnv.selinuxMode,
                    modifier = Modifier.weight(1f)
                )
                TelemetryPill(
                    label = "SYSTEM",
                    value = "$systemCount apps",
                    modifier = Modifier.weight(1f)
                )
                TelemetryPill(
                    label = "PROMOTABLE",
                    value = "$promotableCount upd",
                    highlight = promotableCount > 0,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Mode Switcher Bar
            Surface(
                onClick = onToggleExecutionMode,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, sem.hairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toggle_execution_mode_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (executionMode == ExecutionMode.SYSTEMLESS_OVERLAY) {
                                Icons.Filled.Shield
                            } else {
                                Icons.Filled.Security
                            },
                            contentDescription = executionMode.label,
                            tint = if (executionMode == ExecutionMode.SYSTEMLESS_OVERLAY) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                sem.riskModerate
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Column {
                            Text(
                                text = "Write Engine: ${executionMode.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (rootEnv.hasErofsPartitions) {
                                    "EROFS read-only super detected • Tap to switch mode"
                                } else {
                                    "Tap to switch between Systemless Overlay and Direct RW"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryPill(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val sem = LocalSysRootColors.current
    Surface(
        color = if (highlight) sem.accentCyanBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            0.8.dp,
            if (highlight) sem.accentCyan.copy(alpha = 0.5f) else sem.hairlineBorder
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MonoBadgeStyle,
                color = if (highlight) sem.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
