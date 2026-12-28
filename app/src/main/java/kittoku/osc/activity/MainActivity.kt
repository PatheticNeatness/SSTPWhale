package kittoku.osc.activity

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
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
import kittoku.osc.ui.screen.HomeScreen
import kittoku.osc.ui.screen.ProfilesScreen
import kittoku.osc.ui.screen.SettingsCategory
import kittoku.osc.ui.screen.SettingsScreen
import kittoku.osc.ui.state.rememberOscPreferenceStore
import kittoku.osc.ui.theme.OpenSstpTheme
import kittoku.osc.update.AppUpdateInfo
import kittoku.osc.update.AppUpdater
import kittoku.osc.update.GITHUB_REPO_URL
import kittoku.osc.update.UpdateCheckResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME("Home", Icons.Rounded.Shield, Icons.Outlined.Shield),
    PROFILES("Profiles", Icons.Rounded.Bookmarks, Icons.Outlined.Bookmarks),
    SETTINGS("Settings", Icons.Rounded.Tune, Icons.Outlined.Tune),
}

class MainActivity : ComponentActivity() {
    private lateinit var prefs: SharedPreferences
    private val snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)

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
                    snackbarEvents.tryEmit("Import failed: invalid profile file")
                } else {
                    importProfile(profile, prefs)
                    snackbarEvents.tryEmit("Profile imported")
                }
            } catch (_: Exception) {
                snackbarEvents.tryEmit("Import failed: unable to read file")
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
                snackbarEvents.tryEmit("Profile exported")
            } catch (_: Exception) {
                snackbarEvents.tryEmit("Export failed: unable to write file")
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
            if (uri != null) "Certificate directory updated" else "Certificate directory cleared",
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
            if (uri != null) "Log directory updated" else "Log directory cleared",
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefs = PreferenceManager.getDefaultSharedPreferences(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            OpenSstpTheme {
                MainAppContent(
                    prefs = prefs,
                    appTitle = getString(R.string.app_name),
                    snackbarEvents = snackbarEvents,
                    onToggleConnection = ::handleToggleConnection,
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

    private fun handleToggleConnection(connect: Boolean) {
        if (connect) {
            checkPreferences(prefs)?.also { errorMessage ->
                snackbarEvents.tryEmit("Invalid setting: $errorMessage")
                return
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
    snackbarEvents: MutableSharedFlow<String>,
    onToggleConnection: (Boolean) -> Unit,
    onImportProfile: () -> Unit,
    onExportProfile: () -> Unit,
    onPickCertDir: () -> Unit,
    onPickLogDir: () -> Unit,
    onOpenAppsSelector: () -> Unit,
    onOpenLogViewer: () -> Unit,
    onOpenProjectPage: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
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

    val inSettingsSubmenu = currentTab == MainTab.SETTINGS && activeSettingsCategory != null

    BackHandler(enabled = inSettingsSubmenu) {
        activeSettingsCategory = null
    }

    val homeListState = rememberLazyListState()
    val profilesListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()

    val activeListState = when (currentTab) {
        MainTab.HOME -> homeListState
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

    // Silent background update check on launch
    LaunchedEffect(Unit) {
        when (val result = AppUpdater.checkForUpdate()) {
            is UpdateCheckResult.UpdateAvailable -> {
                availableUpdate = result.info
            }
            else -> Unit
        }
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
                                contentDescription = "Back to Settings",
                            )
                        }
                    }
                },
                title = {
                    val submenu = if (inSettingsSubmenu) activeSettingsCategory else null
                    if (submenu != null) {
                        Column {
                            Text(
                                text = submenu.title,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = "Settings",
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
                            contentDescription = "Save Profile",
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options",
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            shape = MaterialTheme.shapes.large,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Save Profile") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showSaveDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Import Profile") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Download, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onImportProfile()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Export Profile") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.FileUpload, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showExportDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Reload Defaults") },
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

                    MainTab.PROFILES -> {
                        ProfilesScreen(
                            state = state,
                            onRequestSaveProfile = { showSaveDialog = true },
                            onRequestImportProfile = onImportProfile,
                            onRequestExportProfile = { showExportDialog = true },
                            onLoadProfile = { entry ->
                                if (store.loadProfile(entry)) {
                                    showMessage("Loaded \"${entry.name}\"")
                                    currentTab = MainTab.HOME
                                } else {
                                    showMessage("Invalid profile")
                                }
                            },
                            onDeleteProfile = { entry ->
                                store.deleteProfile(entry.key)
                                showMessage("Deleted \"${entry.name}\"")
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
                                            showMessage("SSTPWhale v${result.currentVersion} is up to date")
                                        }
                                        is UpdateCheckResult.Error -> {
                                            showMessage("Update check failed: ${result.message}")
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
                    MainTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        FloatingNavPillItem(
                            label = tab.label,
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

    if (showSaveDialog) {
        SaveProfileDialog(
            defaultHostname = state.hostname,
            onDismiss = { showSaveDialog = false },
            onConfirm = { inputName ->
                val savedName = store.saveProfile(inputName)
                showSaveDialog = false
                showMessage("Saved profile \"$savedName\"")
            },
        )
    }

    if (showExportDialog) {
        ConfirmActionDialog(
            title = "Export Profile",
            message = "Password will also be exported as plain text. If you don't want that, clear Password before exporting.",
            confirmLabel = "Proceed",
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
            title = "Reload Defaults",
            message = "Are you sure you want to reload all active settings back to their default values?",
            confirmLabel = "Reload",
            dismissLabel = "Cancel",
            icon = Icons.Rounded.RestartAlt,
            onDismiss = { showReloadDialog = false },
            onConfirm = {
                store.reloadDefaults()
                showReloadDialog = false
                showMessage("Defaults reloaded")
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

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
