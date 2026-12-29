package kittoku.osc.activity

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.preference.PreferenceManager
import kittoku.osc.BuildConfig
import kittoku.osc.R
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.preference.accessor.getStringPrefValue
import kittoku.osc.preference.accessor.setURIPrefValue
import kittoku.osc.preference.checkPreferences
import kittoku.osc.preference.deserializeProfile
import kittoku.osc.preference.importProfile
import kittoku.osc.preference.serializeProfile
import kittoku.osc.service.ACTION_VPN_CONNECT
import kittoku.osc.service.ACTION_VPN_DISCONNECT
import kittoku.osc.service.SstpVpnService
import kittoku.osc.ui.components.AppUpdateDialog
import kittoku.osc.ui.components.ConfirmActionDialog
import kittoku.osc.ui.components.SaveProfileDialog
import kittoku.osc.ui.locale.AppLanguage
import kittoku.osc.ui.locale.AppLanguageManager
import kittoku.osc.ui.screen.HomeScreen
import kittoku.osc.ui.screen.ProfilesScreen
import kittoku.osc.ui.screen.SettingsCategory
import kittoku.osc.ui.screen.SettingsScreen
import kittoku.osc.ui.screen.WireGuardScreen
import kittoku.osc.ui.state.rememberOscPreferenceStore
import kittoku.osc.ui.theme.OpenSstpTheme
import kittoku.osc.update.AppUpdateInfo
import kittoku.osc.update.AppUpdater
import kittoku.osc.update.GITHUB_REPO_URL
import kittoku.osc.update.UpdateCheckResult
import kittoku.osc.wireguard.WireGuardConfigHelper
import kittoku.osc.wireguard.WireGuardManager
import kittoku.osc.wireguard.WireGuardProfile
import kittoku.osc.wireguard.WireGuardProfileRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream

private enum class MainTab(
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(R.string.nav_sstp, Icons.Rounded.Shield, Icons.Outlined.Shield),
    WIREGUARD(R.string.nav_wireguard, Icons.Rounded.VpnKey, Icons.Outlined.VpnKey),
    PROFILES(R.string.nav_profiles, Icons.Rounded.Bookmarks, Icons.Outlined.Bookmarks),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Tune, Icons.Outlined.Tune),
}

class MainActivity : AppCompatActivity() {
    private lateinit var prefs: SharedPreferences
    private val snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private var pendingWgProfileToConnect: WireGuardProfile? = null
    private var pendingWgProfileToExport: WireGuardProfile? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* optional notification permission */ }

    private val vpnPrepareLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnService(ACTION_VPN_CONNECT)
        }
    }

    private val wgVpnPrepareLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val pending = pendingWgProfileToConnect
        pendingWgProfileToConnect = null
        if (result.resultCode == Activity.RESULT_OK && pending != null) {
            WireGuardManager.connect(this, pending)
        }
    }

    private val wgImportConfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.also { importWireGuardConfUri(it) }
    }

    private val wgExportConfLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val profile = pendingWgProfileToExport
        pendingWgProfileToExport = null
        if (uri != null && profile != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    BufferedOutputStream(stream).use { buffered ->
                        buffered.write(profile.configText.toByteArray(Charsets.UTF_8))
                    }
                }
                snackbarEvents.tryEmit(getString(R.string.wg_msg_exported))
            } catch (_: Exception) {
                snackbarEvents.tryEmit(getString(R.string.wg_msg_export_failed))
            }
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.also {
            try {
                val profile = contentResolver.openInputStream(it)?.use { stream ->
                    BufferedInputStream(stream).reader(Charsets.UTF_8).use { reader ->
                        deserializeProfile(reader.readText())
                    }
                }

                if (profile == null) {
                    snackbarEvents.tryEmit(getString(R.string.msg_import_failed_invalid))
                } else {
                    importProfile(profile, prefs)
                    snackbarEvents.tryEmit(getString(R.string.msg_profile_imported))
                }
            } catch (_: Exception) {
                snackbarEvents.tryEmit(getString(R.string.msg_import_failed_read))
            }
        }
    }

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        uri?.also {
            try {
                contentResolver.openOutputStream(it)?.use { stream ->
                    BufferedOutputStream(stream).use { buffered ->
                        buffered.write(serializeProfile(prefs).toByteArray(Charsets.UTF_8))
                    }
                }
                snackbarEvents.tryEmit(getString(R.string.msg_profile_exported))
            } catch (_: Exception) {
                snackbarEvents.tryEmit(getString(R.string.msg_export_failed_write))
            }
        }
    }

    private val certDirLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.also {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        it,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
        } else {
            null
        }
        setURIPrefValue(uri, OscPrefKey.SSL_CERT_DIR, prefs)
        snackbarEvents.tryEmit(
            getString(if (uri != null) R.string.msg_cert_dir_updated else R.string.msg_cert_dir_cleared),
        )
    }

    private val logDirLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.also {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        it,
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
        } else {
            null
        }
        setURIPrefValue(uri, OscPrefKey.LOG_DIR, prefs)
        snackbarEvents.tryEmit(
            getString(if (uri != null) R.string.msg_log_dir_updated else R.string.msg_log_dir_cleared),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = PreferenceManager.getDefaultSharedPreferences(this)
        AppLanguageManager.syncRestoredPreferenceIfNeeded(prefs)
        WireGuardProfileRepository.ensureLoaded(prefs)

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val currentLanguage = AppLanguageManager.currentLanguage(this)

        setContent {
            OpenSstpTheme {
                MainAppContent(
                    prefs = prefs,
                    appTitle = getString(R.string.app_name),
                    currentLanguage = currentLanguage,
                    onSelectLanguage = { lang ->
                        AppLanguageManager.setLanguage(lang, prefs)
                    },
                    snackbarEvents = snackbarEvents,
                    onToggleConnection = ::handleToggleConnection,
                    onToggleWireGuard = ::handleToggleWireGuard,
                    onImportWireGuardConf = {
                        wgImportConfLauncher.launch(arrayOf("*/*"))
                    },
                    onExportWireGuardConf = { profile ->
                        pendingWgProfileToExport = profile
                        val safeBase = profile.name
                            .trim()
                            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                            .trim('_')
                            .ifBlank { "wireguard" }
                        wgExportConfLauncher.launch("$safeBase.conf")
                    },
                    onImportProfile = { importLauncher.launch(arrayOf("application/json")) },
                    onExportProfile = {
                        val safeBase = getStringPrefValue(OscPrefKey.HOME_HOSTNAME, prefs)
                            .trim()
                            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                            .trim('_')
                            .ifBlank { "sstp_profile" }
                        exportLauncher.launch("$safeBase.json")
                    },
                    onPickCertDir = {
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).also {
                            it.flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                            certDirLauncher.launch(it)
                        }
                    },
                    onPickLogDir = {
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).also {
                            it.flags = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            logDirLauncher.launch(it)
                        }
                    },
                    onOpenAppsSelector = {
                        Intent(this, BlankActivity::class.java).also {
                            it.putExtra(EXTRA_KEY_TYPE, BLANK_ACTIVITY_TYPE_APPS)
                            startActivity(it)
                        }
                    },
                    onOpenLogViewer = {
                        Intent(this, BlankActivity::class.java).also {
                            it.putExtra(EXTRA_KEY_TYPE, BLANK_ACTIVITY_TYPE_LOG_VIEWER)
                            startActivity(it)
                        }
                    },
                    onOpenProjectPage = {
                        openExternalUrl(GITHUB_REPO_URL)
                    },
                    onOpenExternalUrl = ::openExternalUrl,
                )
            }
        }
    }

    private fun openExternalUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
        }
    }

    private fun importWireGuardConfUri(uri: Uri) {
        try {
            val rawText = contentResolver.openInputStream(uri)?.use { stream ->
                BufferedInputStream(stream).reader(Charsets.UTF_8).use { reader ->
                    reader.readText()
                }
            }
            if (rawText.isNullOrBlank()) {
                snackbarEvents.tryEmit(getString(R.string.wg_msg_import_failed, "empty file"))
                return
            }
            val displayName = resolveDisplayName(uri)
            val profileName = WireGuardConfigHelper.deriveProfileNameFromFileName(displayName)
            val saved = WireGuardProfileRepository.addProfile(profileName, rawText, prefs)
            snackbarEvents.tryEmit(getString(R.string.wg_msg_imported, saved.name))
        } catch (e: Exception) {
            snackbarEvents.tryEmit(
                getString(R.string.wg_msg_import_failed, e.message ?: e.javaClass.simpleName),
            )
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private fun handleToggleWireGuard(profile: WireGuardProfile, connect: Boolean) {
        if (connect) {
            VpnService.prepare(this)?.also { prepareIntent ->
                pendingWgProfileToConnect = profile
                wgVpnPrepareLauncher.launch(prepareIntent)
            } ?: WireGuardManager.connect(this, profile)
        } else {
            WireGuardManager.disconnect(this)
        }
    }

    private fun handleToggleConnection(connect: Boolean) {
        if (connect) {
            checkPreferences(prefs, this)?.also { errorMessage ->
                snackbarEvents.tryEmit(getString(R.string.msg_invalid_setting, errorMessage))
                return
            }

            if (WireGuardManager.state.value.isActive) {
                WireGuardManager.disconnect(this)
            }

            VpnService.prepare(this)?.also { prepareIntent ->
                vpnPrepareLauncher.launch(prepareIntent)
            } ?: startVpnService(ACTION_VPN_CONNECT)
        } else {
            startVpnService(ACTION_VPN_DISCONNECT)
        }
    }

    private fun startVpnService(action: String) {
        val intent = Intent(this, SstpVpnService::class.java).setAction(action)
        if (action == ACTION_VPN_CONNECT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainAppContent(
    prefs: SharedPreferences,
    appTitle: String,
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    snackbarEvents: MutableSharedFlow<String>,
    onToggleConnection: (Boolean) -> Unit,
    onToggleWireGuard: (WireGuardProfile, Boolean) -> Unit,
    onImportWireGuardConf: () -> Unit,
    onExportWireGuardConf: (WireGuardProfile) -> Unit,
    onImportProfile: () -> Unit,
    onExportProfile: () -> Unit,
    onPickCertDir: () -> Unit,
    onPickLogDir: () -> Unit,
    onOpenAppsSelector: () -> Unit,
    onOpenLogViewer: () -> Unit,
    onOpenProjectPage: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val context = LocalContext.current
    val store = rememberOscPreferenceStore(prefs)
    val state = store.uiState
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var activeSettingsCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showReloadDialog by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var autoPromptedVersion by rememberSaveable { mutableStateOf<String?>(null) }
    var lastAutoCheckElapsedMs by rememberSaveable { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val inSettingsSubmenu = currentTab == MainTab.SETTINGS && activeSettingsCategory != null

    BackHandler(enabled = inSettingsSubmenu) {
        activeSettingsCategory = null
    }

    val homeListState = rememberLazyListState()
    val wireGuardListState = rememberLazyListState()
    val profilesListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()

    val activeListState = when (currentTab) {
        MainTab.HOME -> homeListState
        MainTab.WIREGUARD -> wireGuardListState
        MainTab.PROFILES -> profilesListState
        MainTab.SETTINGS -> settingsListState
    }

    val isScrolling = activeListState.isScrollInProgress
    var isFloatingBarVisible by remember { mutableStateOf(true) }

    LaunchedEffect(currentTab, inSettingsSubmenu, isScrolling) {
        if (inSettingsSubmenu || isScrolling) {
            isFloatingBarVisible = false
        } else {
            delay(180L)
            isFloatingBarVisible = true
        }
    }

    // Automatic update check on app launch and foreground resume (throttled after a successful check)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                val now = SystemClock.elapsedRealtime()
                val shouldCheck = lastAutoCheckElapsedMs == 0L ||
                    (now - lastAutoCheckElapsedMs) >= 30L * 60L * 1000L
                if (shouldCheck && !isCheckingUpdate) {
                    isCheckingUpdate = true
                    coroutineScope.launch {
                        try {
                            when (val result = AppUpdater.checkForUpdate()) {
                                is UpdateCheckResult.UpdateAvailable -> {
                                    lastAutoCheckElapsedMs = SystemClock.elapsedRealtime()
                                    availableUpdate = result.info
                                    if (autoPromptedVersion != result.info.versionName) {
                                        autoPromptedVersion = result.info.versionName
                                        showUpdateDialog = true
                                    }
                                }
                                is UpdateCheckResult.UpToDate -> {
                                    lastAutoCheckElapsedMs = SystemClock.elapsedRealtime()
                                    availableUpdate = null
                                }
                                is UpdateCheckResult.Error -> Unit
                            }
                        } finally {
                            isCheckingUpdate = false
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    LaunchedEffect(snackbarEvents) {
        snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun showMessage(message: String) {
        coroutineScope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 84.dp),
            )
        },
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (inSettingsSubmenu) {
                        IconButton(onClick = { activeSettingsCategory = null }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_to_settings),
                            )
                        }
                    }
                },
                title = {
                    val submenu = if (inSettingsSubmenu) activeSettingsCategory else null
                    if (submenu != null) {
                        Column {
                            Text(
                                text = stringResource(submenu.titleRes),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = stringResource(R.string.nav_settings),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = appTitle,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSaveDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdd,
                            contentDescription = stringResource(R.string.menu_save_profile),
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            shape = MaterialTheme.shapes.large,
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_save_profile)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showSaveDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_import_profile)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Download, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onImportProfile()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_export_profile)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.FileUpload, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showExportDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_reload_defaults)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showReloadDialog = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "mainTabContent",
            ) { tab ->
                when (tab) {
                    MainTab.HOME -> {
                        HomeScreen(
                            state = state,
                            onToggleConnection = onToggleConnection,
                            onUpdateString = { key, value -> store.setString(key, value) },
                            availableUpdate = availableUpdate,
                            onOpenUpdateDialog = { showUpdateDialog = true },
                            onOpenLogViewer = onOpenLogViewer,
                            onShowMessage = ::showMessage,
                            contentPadding = innerPadding,
                            listState = homeListState,
                        )
                    }

                    MainTab.WIREGUARD -> {
                        WireGuardScreen(
                            onToggleConnection = onToggleWireGuard,
                            onImportConfFile = onImportWireGuardConf,
                            availableUpdate = availableUpdate,
                            onOpenUpdateDialog = { showUpdateDialog = true },
                            onSavePastedConfig = { name, rawConfig ->
                                try {
                                    val saved = WireGuardProfileRepository.addProfile(name, rawConfig, prefs)
                                    showMessage(context.getString(R.string.wg_msg_imported, saved.name))
                                } catch (e: Exception) {
                                    showMessage(
                                        context.getString(
                                            R.string.wg_msg_import_failed,
                                            e.message ?: e.javaClass.simpleName,
                                        ),
                                    )
                                }
                            },
                            onUpdateProfile = { id, name, rawConfig ->
                                try {
                                    val updated = WireGuardProfileRepository.updateProfile(id, name, rawConfig, prefs)
                                    showMessage(context.getString(R.string.wg_msg_updated, updated.name))
                                } catch (e: Exception) {
                                    showMessage(
                                        context.getString(
                                            R.string.wg_msg_import_failed,
                                            e.message ?: e.javaClass.simpleName,
                                        ),
                                    )
                                }
                            },
                            onDeleteProfile = { profile ->
                                WireGuardProfileRepository.deleteProfile(profile.id, prefs)
                                showMessage(context.getString(R.string.wg_msg_deleted, profile.name))
                            },
                            onExportProfile = onExportWireGuardConf,
                            onSelectProfile = { profile ->
                                WireGuardProfileRepository.selectProfile(profile.id, prefs)
                            },
                            onShowMessage = ::showMessage,
                            contentPadding = innerPadding,
                            listState = wireGuardListState,
                        )
                    }

                    MainTab.PROFILES -> {
                        ProfilesScreen(
                            state = state,
                            onRequestSaveProfile = { showSaveDialog = true },
                            onRequestImportProfile = onImportProfile,
                            onRequestExportProfile = { showExportDialog = true },
                            onLoadProfile = { entry ->
                                if (store.loadProfile(entry)) {
                                    showMessage(context.getString(R.string.msg_loaded_profile, entry.name))
                                    currentTab = MainTab.HOME
                                } else {
                                    showMessage(context.getString(R.string.msg_invalid_profile))
                                }
                            },
                            onDeleteProfile = { entry ->
                                store.deleteProfile(entry.key)
                                showMessage(context.getString(R.string.msg_deleted_profile, entry.name))
                            },
                            contentPadding = innerPadding,
                            listState = profilesListState,
                        )
                    }

                    MainTab.SETTINGS -> {
                        SettingsScreen(
                            state = state,
                            activeCategory = activeSettingsCategory,
                            onSelectCategory = { activeSettingsCategory = it },
                            currentLanguage = currentLanguage,
                            onSelectLanguage = onSelectLanguage,
                            onUpdateBoolean = { key, value -> store.setBoolean(key, value) },
                            onUpdateInt = { key, value -> store.setInt(key, value) },
                            onUpdateString = { key, value -> store.setString(key, value) },
                            onUpdateStringSet = { key, value -> store.setStringSet(key, value) },
                            onPickCertDir = onPickCertDir,
                            onPickLogDir = onPickLogDir,
                            onOpenLogViewer = onOpenLogViewer,
                            onOpenAppsSelector = onOpenAppsSelector,
                            availableUpdate = availableUpdate,
                            isCheckingUpdate = isCheckingUpdate,
                            onCheckForUpdates = {
                                if (isCheckingUpdate) return@SettingsScreen
                                isCheckingUpdate = true
                                coroutineScope.launch {
                                    when (val result = AppUpdater.checkForUpdate()) {
                                        is UpdateCheckResult.UpdateAvailable -> {
                                            availableUpdate = result.info
                                            showUpdateDialog = true
                                        }
                                        is UpdateCheckResult.UpToDate -> {
                                            availableUpdate = null
                                            showMessage(
                                                context.getString(R.string.msg_up_to_date, result.currentVersion),
                                            )
                                        }
                                        is UpdateCheckResult.Error -> {
                                            showMessage(
                                                context.getString(R.string.msg_update_check_failed, result.message),
                                            )
                                        }
                                    }
                                    isCheckingUpdate = false
                                }
                            },
                            onOpenProjectPage = onOpenProjectPage,
                            onRequestReloadDefaults = { showReloadDialog = true },
                            contentPadding = innerPadding,
                            listState = settingsListState,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isFloatingBarVisible,
                enter = slideInVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>(),
                    initialOffsetY = { fullHeight -> fullHeight + 64 },
                ) + fadeIn(
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                ),
                exit = slideOutVertically(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>(),
                    targetOffsetY = { fullHeight -> fullHeight + 64 },
                ) + fadeOut(
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = FloatingToolbarDefaults.ScreenOffset),
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
                    expandedShadowElevation = 6.dp,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            FloatingNavPillItem(
                                label = stringResource(tab.labelRes),
                                icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                selected = selected,
                                onClick = {
                                    if (tab != MainTab.SETTINGS || currentTab == MainTab.SETTINGS) {
                                        activeSettingsCategory = null
                                    }
                                    currentTab = tab
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SaveProfileDialog(
            defaultHostname = state.hostname,
            onDismiss = { showSaveDialog = false },
            onConfirm = { inputName ->
                val savedName = store.saveProfile(inputName)
                showSaveDialog = false
                showMessage(context.getString(R.string.msg_saved_profile, savedName))
            },
        )
    }

    if (showExportDialog) {
        ConfirmActionDialog(
            title = stringResource(R.string.dialog_export_title),
            message = stringResource(R.string.dialog_export_message),
            confirmLabel = stringResource(R.string.action_proceed),
            icon = Icons.Rounded.WarningAmber,
            onDismiss = { showExportDialog = false },
            onConfirm = {
                showExportDialog = false
                onExportProfile()
            },
        )
    }

    if (showReloadDialog) {
        ConfirmActionDialog(
            title = stringResource(R.string.dialog_reload_title),
            message = stringResource(R.string.dialog_reload_message),
            confirmLabel = stringResource(R.string.action_reload),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Rounded.RestartAlt,
            onDismiss = { showReloadDialog = false },
            onConfirm = {
                store.reloadDefaults()
                showReloadDialog = false
                showMessage(context.getString(R.string.msg_defaults_reloaded))
            },
        )
    }

    if (showUpdateDialog) {
        availableUpdate?.let { updateInfo ->
            AppUpdateDialog(
                update = updateInfo,
                onDismiss = { showUpdateDialog = false },
                onOpenReleasePage = { url ->
                    showUpdateDialog = false
                    onOpenExternalUrl(url)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingNavPillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = effectsSpec,
        label = "navPillContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec,
        label = "navPillContent",
    )
    val horizontalPadding by animateDpAsState(
        targetValue = if (selected) 18.dp else 13.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "navPillPadding",
    )

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .height(44.dp)
            .defaultMinSize(minWidth = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(22.dp),
            )
            AnimatedVisibility(
                visible = selected,
                enter = expandHorizontally(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    expandFrom = Alignment.Start,
                ) + fadeIn(
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                ),
                exit = shrinkHorizontally(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    shrinkTowards = Alignment.Start,
                ) + fadeOut(
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
