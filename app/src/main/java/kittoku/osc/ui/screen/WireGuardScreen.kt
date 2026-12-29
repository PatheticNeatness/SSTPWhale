package kittoku.osc.ui.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kittoku.osc.R
import kittoku.osc.control.VpnTrafficTracker
import kittoku.osc.ui.components.ExpressiveSectionHeader
import kittoku.osc.ui.theme.MonoTechnicalStyle
import kittoku.osc.update.AppUpdateInfo
import kittoku.osc.wireguard.WgConnectionPhase
import kittoku.osc.wireguard.WgRuntimeState
import kittoku.osc.wireguard.WireGuardConfigHelper
import kittoku.osc.wireguard.WireGuardManager
import kittoku.osc.wireguard.WireGuardParsedSummary
import kittoku.osc.wireguard.WireGuardProfile
import kittoku.osc.wireguard.WireGuardProfileRepository
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WireGuardScreen(
    onToggleConnection: (WireGuardProfile, Boolean) -> Unit,
    onImportConfFile: () -> Unit,
    availableUpdate: AppUpdateInfo? = null,
    onOpenUpdateDialog: () -> Unit = {},
    onSavePastedConfig: (name: String, rawConfig: String) -> Unit,
    onUpdateProfile: (id: String, name: String, rawConfig: String) -> Unit,
    onDeleteProfile: (WireGuardProfile) -> Unit,
    onExportProfile: (WireGuardProfile) -> Unit,
    onSelectProfile: (WireGuardProfile) -> Unit,
    onShowMessage: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
) {
    val profiles by WireGuardProfileRepository.profiles.collectAsState()
    val selectedId by WireGuardProfileRepository.selectedId.collectAsState()
    val runtimeState by WireGuardManager.state.collectAsState()

    var showPasteDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<WireGuardProfile?>(null) }

    val selectedProfile = remember(profiles, selectedId, runtimeState.activeProfileId) {
        val targetId = runtimeState.activeProfileId ?: selectedId
        profiles.firstOrNull { it.id == targetId } ?: profiles.firstOrNull()
    }

    val selectedSummary = remember(selectedProfile?.configText) {
        selectedProfile?.let { WireGuardConfigHelper.summarize(it.configText) }
    }

    val disconnectBeforeEditMsg = stringResource(R.string.wg_msg_disconnect_before_edit)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (availableUpdate != null) {
            item(key = "wg_update_available_banner") {
                Surface(
                    onClick = onOpenUpdateDialog,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.home_update_available, availableUpdate.versionName),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(R.string.home_update_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        item(key = "wg_hero_card") {
            WgHeroCard(
                selectedProfile = selectedProfile,
                selectedSummary = selectedSummary,
                runtimeState = runtimeState,
                onToggle = { connect ->
                    val target = selectedProfile
                    if (target == null) {
                        onImportConfFile()
                    } else {
                        onToggleConnection(target, connect)
                    }
                },
            )
        }

        if (!runtimeState.lastError.isNullOrBlank() && runtimeState.phase == WgConnectionPhase.DISCONNECTED) {
            item(key = "wg_error_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = runtimeState.lastError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        item(key = "wg_import_card") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.wg_import_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.wg_import_card_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onImportConfFile,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.wg_btn_import_file),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = { showPasteDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.wg_btn_paste_config),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        item(key = "wg_tunnels_header") {
            ExpressiveSectionHeader(
                title = stringResource(R.string.wg_saved_tunnels_title),
                icon = Icons.Rounded.VpnKey,
                subtitle = when (val count = profiles.size) {
                    0 -> stringResource(R.string.wg_saved_empty_subtitle)
                    1 -> stringResource(R.string.wg_saved_one_subtitle)
                    else -> stringResource(R.string.wg_saved_many_subtitle, count)
                },
            )
        }

        if (profiles.isEmpty()) {
            item(key = "wg_empty_card") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(56.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.VpnKey,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.wg_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.wg_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = profiles,
                key = { _, item -> item.id },
            ) { index, profile ->
                val summary = remember(profile.configText) {
                    WireGuardConfigHelper.summarize(profile.configText)
                }
                val isSelected = selectedProfile?.id == profile.id
                val isConnected = runtimeState.phase == WgConnectionPhase.CONNECTED &&
                    runtimeState.activeProfileId == profile.id

                Column(
                    modifier = Modifier.padding(
                        bottom = if (index < profiles.lastIndex) {
                            ListItemDefaults.SegmentedGap
                        } else {
                            0.dp
                        },
                    ),
                ) {
                    SegmentedListItem(
                        onClick = { onSelectProfile(profile) },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = profiles.size,
                        ),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        ),
                        leadingContent = {
                            Surface(
                                color = when {
                                    isConnected -> MaterialTheme.colorScheme.primary
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                contentColor = when {
                                    isConnected -> MaterialTheme.colorScheme.onPrimary
                                    isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                shape = CircleShape,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isConnected) Icons.Rounded.VpnLock else Icons.Rounded.VpnKey,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        },
                        supportingContent = {
                            val subParts = buildList {
                                summary.endpoint?.let { add(it) }
                                summary.addresses.firstOrNull()?.let { add(it) }
                                if (summary.isAmneziaWg) add("AWG")
                                if (isConnected) add(stringResource(R.string.wg_badge_active))
                            }
                            Text(
                                text = subParts.joinToString(" • ").ifEmpty {
                                    summary.errorMessage ?: "WireGuard"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            IconButton(
                                onClick = {
                                    if (runtimeState.isActive && runtimeState.activeProfileId == profile.id) {
                                        onShowMessage(disconnectBeforeEditMsg)
                                    } else {
                                        editingProfile = profile
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.wg_cd_edit_tunnel),
                                )
                            }
                        },
                        content = {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        if (selectedProfile != null && selectedSummary != null && selectedSummary.isValid) {
            item(key = "wg_details_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveSectionHeader(
                        title = stringResource(R.string.wg_details_title),
                        icon = Icons.Rounded.Shield,
                        subtitle = if (runtimeState.phase == WgConnectionPhase.CONNECTED &&
                            runtimeState.activeProfileId == selectedProfile.id
                        ) {
                            stringResource(R.string.wg_details_active_sub)
                        } else {
                            stringResource(R.string.wg_details_ready_sub)
                        },
                    )
                    WgTelemetryCard(
                        summary = selectedSummary,
                        runtimeState = if (runtimeState.activeProfileId == selectedProfile.id) {
                            runtimeState
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    if (showPasteDialog) {
        WgConfigEditorDialog(
            title = stringResource(R.string.wg_dialog_paste_title),
            initialName = "",
            initialConfig = "",
            showDeleteExport = false,
            onDismiss = { showPasteDialog = false },
            onSave = { name, rawConfig ->
                onSavePastedConfig(name, rawConfig)
                showPasteDialog = false
            },
        )
    }

    editingProfile?.let { profile ->
        WgConfigEditorDialog(
            title = stringResource(R.string.wg_dialog_edit_title),
            initialName = profile.name,
            initialConfig = profile.configText,
            showDeleteExport = true,
            onDismiss = { editingProfile = null },
            onSave = { name, rawConfig ->
                onUpdateProfile(profile.id, name, rawConfig)
                editingProfile = null
            },
            onExport = {
                onExportProfile(profile)
                editingProfile = null
            },
            onDelete = {
                onDeleteProfile(profile)
                editingProfile = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WgHeroCard(
    selectedProfile: WireGuardProfile?,
    selectedSummary: WireGuardParsedSummary?,
    runtimeState: WgRuntimeState,
    onToggle: (Boolean) -> Unit,
) {
    val phase = runtimeState.phase
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()

    val containerColor by animateColorAsState(
        targetValue = when (phase) {
            WgConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.primaryContainer
            WgConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.secondaryContainer
            WgConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = effectsSpec,
        label = "wgHeroContainer",
    )

    val contentColor by animateColorAsState(
        targetValue = when (phase) {
            WgConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.onPrimaryContainer
            WgConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.onSecondaryContainer
            WgConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = effectsSpec,
        label = "wgHeroContent",
    )

    val badgeContainerColor by animateColorAsState(
        targetValue = when (phase) {
            WgConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.primary
            WgConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.tertiaryContainer
            WgConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = effectsSpec,
        label = "wgBadgeContainer",
    )

    val badgeContentColor by animateColorAsState(
        targetValue = when (phase) {
            WgConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.onPrimary
            WgConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.onTertiaryContainer
            WgConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec,
        label = "wgBadgeContent",
    )

    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    color = badgeContainerColor,
                    contentColor = badgeContentColor,
                    shape = CircleShape,
                    modifier = Modifier.size(60.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = phase,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "wgHeroBadgeIcon",
                        ) { targetPhase ->
                            when (targetPhase) {
                                WgConnectionPhase.CONNECTING -> {
                                    LoadingIndicator(
                                        modifier = Modifier.size(38.dp),
                                        color = badgeContentColor,
                                    )
                                }
                                WgConnectionPhase.CONNECTED -> {
                                    Icon(
                                        imageVector = Icons.Rounded.VpnLock,
                                        contentDescription = stringResource(R.string.home_status_connected),
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                                WgConnectionPhase.DISCONNECTED -> {
                                    Icon(
                                        imageVector = Icons.Rounded.VpnKey,
                                        contentDescription = stringResource(R.string.home_status_disconnected),
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = when (phase) {
                                WgConnectionPhase.CONNECTED -> stringResource(R.string.home_status_connected)
                                WgConnectionPhase.CONNECTING -> stringResource(R.string.home_status_connecting)
                                WgConnectionPhase.DISCONNECTED -> stringResource(R.string.home_status_disconnected)
                            },
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                    Text(
                        text = if (selectedProfile != null) {
                            val ep = selectedSummary?.endpoint
                            val proto = if (selectedSummary?.isAmneziaWg == true) {
                                stringResource(R.string.wg_badge_awg)
                            } else {
                                stringResource(R.string.wg_badge_wg)
                            }
                            if (ep != null) {
                                "${selectedProfile.name} • $ep"
                            } else {
                                "${selectedProfile.name} • $proto"
                            }
                        } else {
                            stringResource(R.string.wg_enter_config_hint)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AnimatedVisibility(
                visible = phase == WgConnectionPhase.CONNECTING,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f),
                )
            }

            AnimatedVisibility(
                visible = phase == WgConnectionPhase.CONNECTED,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    WgStatTile(
                        label = stringResource(R.string.home_download),
                        rate = "↓ ${VpnTrafficTracker.formatRate(runtimeState.rxBytesPerSec)}",
                        total = VpnTrafficTracker.formatBytes(runtimeState.totalRxBytes),
                        modifier = Modifier.weight(1f),
                    )
                    WgStatTile(
                        label = stringResource(R.string.home_upload),
                        rate = "↑ ${VpnTrafficTracker.formatRate(runtimeState.txBytesPerSec)}",
                        total = VpnTrafficTracker.formatBytes(runtimeState.totalTxBytes),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ToggleButton(
                checked = runtimeState.isActive,
                onCheckedChange = { checked -> onToggle(checked) },
                shapes = ToggleButtonDefaults.shapesFor(56.dp),
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    checkedContainerColor = MaterialTheme.colorScheme.tertiary,
                    checkedContentColor = MaterialTheme.colorScheme.onTertiary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Icon(
                    imageVector = when {
                        runtimeState.isActive -> Icons.Rounded.LinkOff
                        selectedProfile == null -> Icons.Rounded.FileOpen
                        else -> Icons.Rounded.PowerSettingsNew
                    },
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when {
                        phase == WgConnectionPhase.CONNECTED -> stringResource(R.string.wg_btn_disconnect)
                        phase == WgConnectionPhase.CONNECTING -> stringResource(R.string.home_btn_cancel)
                        selectedProfile == null -> stringResource(R.string.wg_btn_import_first)
                        else -> stringResource(R.string.wg_btn_connect)
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun WgStatTile(
    label: String,
    rate: String,
    total: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
            Text(
                text = rate,
                style = MonoTechnicalStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.home_total, total),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WgTelemetryCard(
    summary: WireGuardParsedSummary,
    runtimeState: WgRuntimeState?,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(runtimeState?.phase) {
        while (runtimeState?.phase == WgConnectionPhase.CONNECTED) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WgPill(
                    text = stringResource(
                        if (summary.isAmneziaWg) R.string.wg_badge_awg else R.string.wg_badge_wg,
                    ),
                    containerColor = if (summary.isAmneziaWg) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (summary.isAmneziaWg) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
                summary.mtu?.let { mtu ->
                    WgPill(
                        text = stringResource(R.string.home_pill_mtu, mtu),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                summary.persistentKeepalive?.let { ka ->
                    WgPill(
                        text = stringResource(R.string.wg_keepalive_pill, ka),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (runtimeState != null && runtimeState.phase == WgConnectionPhase.CONNECTED) {
                val handshakeText = if (runtimeState.latestHandshakeEpochMs <= 0L) {
                    stringResource(R.string.wg_handshake_waiting)
                } else {
                    val ageSec = ((nowMs - runtimeState.latestHandshakeEpochMs) / 1000L).coerceAtLeast(0L)
                    when {
                        ageSec < 2L -> stringResource(R.string.wg_handshake_just_now)
                        ageSec < 60L -> stringResource(R.string.wg_handshake_seconds_ago, ageSec.toInt())
                        else -> stringResource(
                            R.string.wg_handshake_minutes_ago,
                            (ageSec / 60L).toInt(),
                            (ageSec % 60L).toInt(),
                        )
                    }
                }
                WgDetailBlock(
                    icon = Icons.Rounded.Schedule,
                    label = stringResource(R.string.wg_field_handshake),
                    lines = listOf(handshakeText),
                )
            }

            val endpoint = runtimeState?.resolvedEndpoint ?: summary.endpoint
            if (!endpoint.isNullOrBlank()) {
                WgDetailBlock(
                    icon = Icons.Rounded.Dns,
                    label = stringResource(R.string.wg_field_endpoint),
                    lines = listOf(endpoint),
                )
            }

            if (summary.addresses.isNotEmpty()) {
                WgDetailBlock(
                    icon = Icons.Rounded.Language,
                    label = stringResource(R.string.wg_field_addresses),
                    lines = summary.addresses,
                )
            }

            if (summary.dnsServers.isNotEmpty()) {
                WgDetailBlock(
                    icon = Icons.Rounded.Router,
                    label = stringResource(R.string.wg_field_dns),
                    lines = summary.dnsServers,
                )
            }

            if (summary.allowedIps.isNotEmpty()) {
                WgDetailBlock(
                    icon = Icons.AutoMirrored.Rounded.AltRoute,
                    label = stringResource(R.string.wg_field_allowed_ips),
                    lines = listOf(summary.allowedIps.joinToString(", ")),
                )
            }

            if (!summary.publicKeyShort.isNullOrBlank()) {
                WgDetailBlock(
                    icon = Icons.Rounded.Key,
                    label = stringResource(R.string.wg_field_peer_key),
                    lines = listOf(summary.publicKeyShort),
                )
            }

            if (!summary.awgSummary.isNullOrBlank()) {
                WgDetailBlock(
                    icon = Icons.Rounded.Security,
                    label = stringResource(R.string.wg_field_awg_params),
                    lines = listOf(summary.awgSummary),
                )
            }
        }
    }
}

@Composable
private fun WgDetailBlock(
    icon: ImageVector,
    label: String,
    lines: List<String>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        lines.forEach { line ->
            Text(
                text = line,
                style = MonoTechnicalStyle,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun WgPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun WgConfigEditorDialog(
    title: String,
    initialName: String,
    initialConfig: String,
    showDeleteExport: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, rawConfig: String) -> Unit,
    onExport: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var configText by remember(initialConfig) { mutableStateOf(initialConfig) }

    val parsed = remember(configText) {
        if (configText.isBlank()) null else WireGuardConfigHelper.summarize(configText)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(stringResource(R.string.wg_dialog_name_label)) },
                    placeholder = { Text(stringResource(R.string.wg_dialog_name_placeholder)) },
                )

                OutlinedTextField(
                    value = configText,
                    onValueChange = { configText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 6,
                    maxLines = 10,
                    textStyle = MonoTechnicalStyle,
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(stringResource(R.string.wg_dialog_config_label)) },
                    placeholder = { Text("[Interface]\nPrivateKey = ...\nAddress = 10.0.0.2/32\n\n[Peer]\nPublicKey = ...\nEndpoint = host:51820\nAllowedIPs = 0.0.0.0/0") },
                    isError = parsed != null && !parsed.isValid,
                )

                if (parsed != null) {
                    if (parsed.isValid) {
                        val proto = stringResource(
                            if (parsed.isAmneziaWg) R.string.wg_badge_awg else R.string.wg_badge_wg,
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.wg_dialog_valid_summary,
                                    proto,
                                    parsed.endpoint ?: parsed.addresses.firstOrNull().orEmpty(),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = parsed.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }

                if (showDeleteExport) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (onDelete != null) {
                            TextButton(
                                onClick = onDelete,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.wg_dialog_delete))
                            }
                        }
                        if (onExport != null) {
                            TextButton(onClick = onExport) {
                                Icon(
                                    imageVector = Icons.Rounded.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.wg_dialog_export))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = parsed?.isValid == true,
                onClick = { onSave(name.trim().ifEmpty { parsed?.endpoint ?: "WireGuard" }, configText) },
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
