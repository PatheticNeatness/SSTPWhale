package kittoku.osc.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kittoku.osc.BuildConfig
import kittoku.osc.R
import kittoku.osc.control.VpnTrafficTracker
import kittoku.osc.update.AppUpdateInfo
import kittoku.osc.update.AppUpdater
import kittoku.osc.update.InstallLaunchResult
import kittoku.osc.update.UpdateInstallBus
import kittoku.osc.update.UpdateInstallState
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppUpdateDialog(
    update: AppUpdateInfo,
    onDismiss: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val installState by UpdateInstallBus.state.collectAsState()
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf<Float?>(0f) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var needsInstallPermission by remember { mutableStateOf(false) }
    var canInstall by remember { mutableStateOf(AppUpdater.canInstallPackages(context)) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val isBusy = isDownloading ||
        installState is UpdateInstallState.Committing ||
        installState is UpdateInstallState.WaitingConfirmation

    DisposableEffect(Unit) {
        UpdateInstallBus.reset()
        onDispose { UpdateInstallBus.reset() }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstall = AppUpdater.canInstallPackages(context)
                if (canInstall && needsInstallPermission) {
                    needsInstallPermission = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(installState) {
        when (val st = installState) {
            is UpdateInstallState.Succeeded -> {
                onDismiss()
            }
            is UpdateInstallState.Cancelled -> {
                errorMessage = context.getString(R.string.update_cancelled)
            }
            is UpdateInstallState.Failed -> {
                errorMessage = context.getString(R.string.update_install_failed, st.message)
            }
            else -> Unit
        }
    }

    fun triggerInstall(file: File) {
        errorMessage = null
        scope.launch {
            when (AppUpdater.installApk(context, file)) {
                InstallLaunchResult.COMMITTED_SESSION -> {
                    needsInstallPermission = false
                }
                InstallLaunchResult.LAUNCHED_FALLBACK -> {
                    needsInstallPermission = false
                    onDismiss()
                }
                InstallLaunchResult.NEEDS_PERMISSION -> {
                    needsInstallPermission = true
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        shape = MaterialTheme.shapes.extraLarge,
        icon = {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.update_dialog_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} → v${update.versionName}",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    if (update.apkSizeBytes > 0L) {
                        Text(
                            text = VpnTrafficTracker.formatBytes(update.apkSizeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (update.releaseNotes.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp),
                    ) {
                        Text(
                            text = update.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val progress = downloadProgress
                        if (progress != null) {
                            LinearWavyProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = stringResource(
                                    R.string.update_downloading_pct,
                                    (progress * 100).toInt(),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = stringResource(R.string.update_downloading),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                } else if (
                    installState is UpdateInstallState.Committing ||
                    installState is UpdateInstallState.WaitingConfirmation
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = stringResource(
                                if (installState is UpdateInstallState.WaitingConfirmation) {
                                    R.string.update_waiting_confirm
                                } else {
                                    R.string.update_installing
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (needsInstallPermission) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.update_install_permission_notice),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                needsInstallPermission -> {
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            if (AppUpdater.canInstallPackages(context)) {
                                canInstall = true
                                downloadedApk?.let(::triggerInstall)
                            } else {
                                AppUpdater.openInstallPermissionSettings(context)
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                if (canInstall) R.string.update_btn_install else R.string.update_btn_open_settings,
                            ),
                        )
                    }
                }

                downloadedApk != null -> {
                    Button(
                        enabled = !isBusy,
                        onClick = { downloadedApk?.let(::triggerInstall) },
                    ) {
                        Text(stringResource(R.string.update_btn_install))
                    }
                }

                update.apkDownloadUrl != null -> {
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            isDownloading = true
                            errorMessage = null
                            downloadProgress = 0f
                            UpdateInstallBus.reset()
                            scope.launch {
                                try {
                                    val file = AppUpdater.downloadApk(
                                        context = context,
                                        downloadUrl = update.apkDownloadUrl,
                                        fileName = update.apkFileName ?: "SSTPWhale-${update.versionName}.apk",
                                        expectedBytes = update.apkSizeBytes,
                                        onProgress = { progress -> downloadProgress = progress },
                                    )
                                    downloadedApk = file
                                    isDownloading = false
                                    triggerInstall(file)
                                } catch (e: Exception) {
                                    isDownloading = false
                                    errorMessage = context.getString(
                                        R.string.update_download_failed,
                                        e.message ?: e.javaClass.simpleName,
                                    )
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (isDownloading) R.string.update_btn_downloading else R.string.update_btn_download_install,
                            ),
                        )
                    }
                }

                else -> {
                    Button(onClick = { onOpenReleasePage(update.releaseUrl) }) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInBrowser,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.update_btn_open_release))
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isBusy) {
                    TextButton(onClick = { onOpenReleasePage(update.releaseUrl) }) {
                        Text(stringResource(R.string.action_github))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_later))
                    }
                }
            }
        },
    )
}
