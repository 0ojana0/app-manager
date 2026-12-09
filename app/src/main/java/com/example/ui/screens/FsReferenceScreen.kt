package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.domain.fs.BlueprintPathItem
import com.example.domain.fs.HyperOsFsBlueprint
import com.example.domain.model.PartitionMountInfo
import com.example.ui.theme.LocalSysRootColors
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoCodeStyle

@Composable
fun FsReferenceScreen(
    mountInfos: List<PartitionMountInfo>,
    onCopyPath: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalSysRootColors.current
    var query by remember { mutableStateOf("") }

    val filteredSections = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            HyperOsFsBlueprint.sections
        } else {
            HyperOsFsBlueprint.sections.mapNotNull { section ->
                val matching = section.items.filter { item ->
                    item.pattern.lowercase().contains(q) ||
                        item.notes.lowercase().contains(q) ||
                        item.selinuxLabel.lowercase().contains(q) ||
                        section.category.title.lowercase().contains(q)
                }
                if (matching.isNotEmpty()) section.copy(items = matching) else null
            }
        }
    }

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
            item(key = "blueprint_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Android 17 (HyperOS 4) Path Architecture",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Complete filesystem topology for prebuilt APKs, store updates, native .so libs, OAT/ART profiles, CE/DE/999 user data, caches, and systemless overlays.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live Device Partition Mounts Inspector
            if (mountInfos.isNotEmpty()) {
                item(key = "live_mounts") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, sem.hairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_partition_mounts_card")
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
                                    imageVector = Icons.Filled.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Live Device Partition Mounts (/proc/mounts)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            mountInfos.forEach { mount ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = mount.mountPoint,
                                        style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(5.dp)
                                        ) {
                                            Text(
                                                text = mount.fsType.uppercase(),
                                                style = MonoBadgeStyle,
                                                color = sem.accentCyan,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Surface(
                                            color = if (mount.isReadOnly) sem.riskModerateBg else sem.riskSafeBg,
                                            shape = RoundedCornerShape(5.dp)
                                        ) {
                                            Text(
                                                text = if (mount.isReadOnly) "RO" else "RW",
                                                style = MonoBadgeStyle,
                                                color = if (mount.isReadOnly) sem.riskModerate else sem.riskSafe,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "blueprint_search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter paths (e.g. mi_ext, 999, oat, package_cache)…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = sem.hairlineBorder,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("blueprint_search_input")
                )
            }

            filteredSections.forEach { section ->
                item(key = "sec_${section.category.name}") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderSpecial,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = section.category.title,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = section.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                items(section.items, key = { it.pattern }) { item ->
                    BlueprintPathCard(
                        item = item,
                        onCopy = { onCopyPath(item.pattern) }
                    )
                }
            }

            item(key = "fs_ref_bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun BlueprintPathCard(
    item: BlueprintPathItem,
    onCopy: () -> Unit
) {
    val sem = LocalSysRootColors.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (item.hyperOs4Specific) sem.accentCyan.copy(alpha = 0.5f) else sem.hairlineBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCopy)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            text = item.partitionType,
                            style = MonoBadgeStyle,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (item.hyperOs4Specific) {
                        Surface(
                            color = sem.accentCyanBg,
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = "HYPEROS 4",
                                style = MonoBadgeStyle,
                                color = sem.accentCyan,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy path pattern",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }

            Surface(
                color = sem.codeSurface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = item.pattern,
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                )
            }

            Text(
                text = item.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "SELinux: ${item.selinuxLabel}",
                style = MonoBadgeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
