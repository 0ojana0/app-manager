package com.example.ui.screens

import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppPathMap
import com.example.domain.model.FsPathCategory
import com.example.domain.model.FsPathEntry
import com.example.domain.model.ManagedApp
import com.example.domain.model.SafetyReport
import com.example.domain.model.TargetSystemDestination
import com.example.ui.components.AppIconBox
import com.example.ui.components.PartitionBadge
import com.example.ui.components.PresenceChip
import com.example.ui.components.RiskBadge
import com.example.ui.components.SelectSystemDestinationDialog
import com.example.ui.components.formatBytes
import com.example.ui.theme.LocalSysRootColors
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    app: ManagedApp,
    pathMap: AppPathMap?,
    safetyReport: SafetyReport,
    isInspectingPaths: Boolean,
    createBackupBeforeOps: Boolean,
    drawable: Drawable?,
    onBack: () -> Unit,
    onToggleBackupBeforeOps: (Boolean) -> Unit,
    onUninstallPurge: () -> Unit,
    onConvertToUser: () -> Unit,
    onConvertToSystem: (TargetSystemDestination) -> Unit,
    onPromoteUpdate: () -> Unit,
    onOpenRescueGenerator: () -> Unit,
    onCopyPath: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val sem = LocalSysRootColors.current
    var selectedCategory by remember { mutableStateOf<FsPathCategory?>(null) }
    var showSystemDestPicker by remember { mutableStateOf(false) }

    if (showSystemDestPicker) {
        SelectSystemDestinationDialog(
            appLabel = app.label,
            onSelect = { dest ->
                showSystemDestPicker = false
                onConvertToSystem(dest)
            },
            onDismiss = { showSystemDestPicker = false }
        )
    }

    val displayedEntries = remember(pathMap, selectedCategory) {
        val all = pathMap?.entries.orEmpty()
        if (selectedCategory == null) all else all.filter { it.category == selectedCategory }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = app.packageName,
                            style = MonoBadgeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. App Identity & Metadata Card
                item(key = "identity_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, sem.hairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppIconBox(
                                    drawable = drawable,
                                    contentDescription = "${app.label} icon",
                                    size = 54.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        PartitionBadge(partition = app.partition)
                                        RiskBadge(tier = safetyReport.riskTier, compact = true)
                                        if (app.isUpdatedSystemApp) {
                                            Surface(
                                                color = sem.accentCyanBg,
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(1.dp, sem.accentCyan.copy(alpha = 0.5f))
                                            ) {
                                                Text(
                                                    text = "UPDATED SYSTEM",
                                                    style = MonoBadgeStyle,
                                                    color = sem.accentCyan,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "v${app.versionName} (${app.versionCode}) • targetSdk ${app.targetSdk} • UID ${app.uid}",
                                        style = MonoBadgeStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!app.installerPackage.isNullOrBlank()) {
                                        Text(
                                            text = "Installer: ${app.installerPackage}",
                                            style = MonoCodeStyle,
                                            color = sem.accentCyan
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Safety Dependency Checker Card
                item(key = "safety_card") {
                    val accent = sem.riskForeground(safetyReport.riskTier)
                    val bg = sem.riskContainer(safetyReport.riskTier)
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("safety_dependency_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Shield,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.safety_checker_title),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                Text(
                                    text = "RISK ${safetyReport.riskScore}/100",
                                    style = MonoBadgeStyle.copy(fontWeight = FontWeight.Bold),
                                    color = accent
                                )
                            }

                            LinearProgressIndicator(
                                progress = { safetyReport.riskScore / 100f },
                                color = accent,
                                trackColor = bg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )

                            Surface(
                                color = bg,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = safetyReport.riskTier.recommendation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            if (safetyReport.warnings.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    safetyReport.warnings.forEach { warning ->
                                        val wColor = sem.riskForeground(warning.severity)
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "▸",
                                                color = wColor,
                                                style = MonoBadgeStyle
                                            )
                                            Column {
                                                Text(
                                                    text = warning.title,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = wColor
                                                )
                                                Text(
                                                    text = warning.detail,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (safetyReport.sharedUidPeers.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Shared UID Peers (${safetyReport.sharedUidPeers.size})",
                                        style = MonoBadgeStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        safetyReport.sharedUidPeers.take(6).forEach { peer ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = peer,
                                                    style = MonoCodeStyle,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (safetyReport.dependentPackages.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Reverse Dependents (${safetyReport.dependentPackages.size})",
                                        style = MonoBadgeStyle,
                                        color = accent
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        safetyReport.dependentPackages.take(6).forEach { dep ->
                                            Surface(
                                                color = bg,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = dep,
                                                    style = MonoCodeStyle,
                                                    color = accent,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (safetyReport.isHardGated) {
                                OutlinedButton(
                                    onClick = onOpenRescueGenerator,
                                    border = BorderStroke(1.dp, accent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("detail_open_rescue_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Healing,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Generate Bootloop Rescue Script First", color = accent)
                                }
                            }
                        }
                    }
                }

                // 3. Root Operations Deck
                item(key = "operations_deck") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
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
                                Text(
                                    text = "Root Operations",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Auto-Backup",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Switch(
                                        checked = createBackupBeforeOps,
                                        onCheckedChange = onToggleBackupBeforeOps,
                                        modifier = Modifier.testTag("auto_backup_switch")
                                    )
                                }
                            }

                            // Promote Update to Factory (Primary highlighted button when available)
                            if (app.canPromoteUpdate) {
                                Button(
                                    onClick = onPromoteUpdate,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = sem.accentCyan,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("promote_update_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SystemUpdateAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.action_promote_update))
                                }
                            }

                            // Convert System <-> User
                            OutlinedButton(
                                onClick = {
                                    if (app.isSystemApp) onConvertToUser() else showSystemDestPicker = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("convert_app_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SwapHoriz,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (app.isSystemApp) {
                                        stringResource(R.string.action_convert_to_user)
                                    } else {
                                        stringResource(R.string.action_convert_to_system)
                                    }
                                )
                            }

                            // Complete System Uninstall & Purge All Files
                            Button(
                                onClick = onUninstallPurge,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = sem.riskCriticalBg,
                                    contentColor = sem.riskCritical
                                ),
                                border = BorderStroke(1.dp, sem.riskCritical.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("uninstall_purge_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteForever,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.action_uninstall_purge))
                            }
                        }
                    }
                }

                // 4. Complete Android 17 (HyperOS 4) Filesystem Path Map
                item(key = "fs_map_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.fs_map_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${pathMap?.entries?.size ?: 0} paths",
                                style = MonoBadgeStyle,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isInspectingPaths) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (pathMap != null) {
                            Text(
                                text = "ABI: ${pathMap.primaryAbi} • Users scanned: ${pathMap.detectedUsers.joinToString(", ") { if (it == 999) "999 (Dual)" else "$it" }}" +
                                    if (pathMap.totalMeasuredBytes > 0) " • Measured: ${formatBytes(pathMap.totalMeasuredBytes)}" else "",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Category Filter Pills
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedCategory == null,
                                    onClick = { selectedCategory = null },
                                    label = { Text("All (${pathMap?.entries?.size ?: 0})") }
                                )
                            }
                            items(FsPathCategory.entries, key = { it.name }) { cat ->
                                val count = pathMap?.entries?.count { it.category == cat } ?: 0
                                if (count > 0) {
                                    FilterChip(
                                        selected = selectedCategory == cat,
                                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                                        label = { Text("${cat.shortTag} ($count)") }
                                    )
                                }
                            }
                        }
                    }
                }

                items(displayedEntries, key = { it.path }) { entry ->
                    FsPathEntryCard(
                        entry = entry,
                        onCopy = { onCopyPath(entry.path) }
                    )
                }

                item(key = "detail_bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun FsPathEntryCard(
    entry: FsPathEntry,
    onCopy: () -> Unit
) {
    val sem = LocalSysRootColors.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, sem.hairlineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCopy)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            text = entry.category.shortTag,
                            style = MonoBadgeStyle,
                            color = sem.accentCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    PresenceChip(presence = entry.presence, sizeBytes = entry.sizeBytes)
                    if (entry.isPartitionReadOnly) {
                        Surface(
                            color = sem.riskModerateBg,
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = "RO",
                                style = MonoBadgeStyle,
                                color = sem.riskModerate,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }

            Surface(
                color = sem.codeSurface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = entry.path,
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }

            Text(
                text = entry.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!entry.selinuxContext.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LinearScale,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "SELinux: ${entry.selinuxContext}",
                        style = MonoBadgeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
