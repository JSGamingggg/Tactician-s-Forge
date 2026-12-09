package com.example

import android.Manifest
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.TftEnvironment
import com.example.data.repository.LocalPreferencesStore
import com.example.data.repository.MetaRepository
import com.example.notifications.PatchMonitorWorker
import com.example.notifications.TftNotificationHelper
import com.example.overlay.OverlayController
import com.example.ui.components.AppUpdateInAppBanner
import com.example.ui.components.AppUpdatePromptDialog
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ChampionTierListScreen
import com.example.ui.screens.MetaSnapshotsScreen
import com.example.ui.screens.PatchesScreen
import com.example.ui.theme.TacticiansForgeTheme
import com.example.ui.util.DisplayRefreshRateHelper
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.UiState
import com.example.update.AppUpdateStatus

enum class AppTab(
    val key: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    TIERS("tiers", R.string.nav_tiers, Icons.Filled.Apps, Icons.Outlined.Apps),
    META("meta", R.string.nav_meta, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    PATCHES("patches", R.string.nav_patches, Icons.AutoMirrored.Filled.Article, Icons.AutoMirrored.Outlined.Article),
    ABOUT("about", R.string.nav_about, Icons.Filled.Info, Icons.Outlined.Info);

    companion object {
        fun fromKey(key: String?): AppTab = when (key?.lowercase()) {
            "tiers", "browse" -> TIERS
            "meta", "comps" -> META
            "patches" -> PATCHES
            "about", "alerts" -> ABOUT
            else -> HOME
        }
    }
}

class MainActivity : ComponentActivity() {
    private var openAppUpdateSignal by mutableStateOf(false)
    private var pendingTabSignal by mutableStateOf<String?>(null)
    private var pendingEnvironmentSignal by mutableStateOf<String?>(null)
    private var displayManager: DisplayManager? = null
    private val displayRefreshListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            DisplayRefreshRateHelper.applyToActivity(this@MainActivity)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DisplayRefreshRateHelper.applyToActivity(this)
        displayManager = getSystemService(DISPLAY_SERVICE) as? DisplayManager
        runCatching {
            displayManager?.registerDisplayListener(
                displayRefreshListener,
                Handler(Looper.getMainLooper())
            )
        }
        val initialTab = intent?.getStringExtra(TftNotificationHelper.EXTRA_NAV_TAB)
        val initialEnv = intent?.getStringExtra(TftNotificationHelper.EXTRA_ENVIRONMENT)
        openAppUpdateSignal = intent?.getBooleanExtra(TftNotificationHelper.EXTRA_OPEN_APP_UPDATE, false) == true
        setContent {
            AppRoot(
                initialTabKey = initialTab,
                initialEnvironmentKey = initialEnv,
                pendingTabKey = pendingTabSignal,
                pendingEnvironmentKey = pendingEnvironmentSignal,
                openAppUpdateOnLaunch = openAppUpdateSignal,
                onConsumedNavigationSignal = {
                    pendingTabSignal = null
                    pendingEnvironmentSignal = null
                },
                onConsumedAppUpdateSignal = { openAppUpdateSignal = false }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        DisplayRefreshRateHelper.applyToActivity(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            DisplayRefreshRateHelper.applyToActivity(this)
        }
    }

    override fun onDestroy() {
        runCatching { displayManager?.unregisterDisplayListener(displayRefreshListener) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(TftNotificationHelper.EXTRA_NAV_TAB)?.takeIf { it.isNotBlank() }?.let {
            pendingTabSignal = it
        }
        intent.getStringExtra(TftNotificationHelper.EXTRA_ENVIRONMENT)?.takeIf { it.isNotBlank() }?.let {
            pendingEnvironmentSignal = it
        }
        if (intent.getBooleanExtra(TftNotificationHelper.EXTRA_OPEN_APP_UPDATE, false)) {
            openAppUpdateSignal = true
        }
    }
}

@Composable
fun AppRoot(
    initialTabKey: String?,
    initialEnvironmentKey: String?,
    pendingTabKey: String? = null,
    pendingEnvironmentKey: String? = null,
    openAppUpdateOnLaunch: Boolean = false,
    onConsumedNavigationSignal: () -> Unit = {},
    onConsumedAppUpdateSignal: () -> Unit = {}
) {
    val context = LocalContext.current
    var requestedNotifPermissionOnLaunch by rememberSaveable { mutableStateOf(false) }
    val startupNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { _ ->
            PatchMonitorWorker.schedulePeriodicAndChainedBackgroundChecks(context)
        }
    )
    LaunchedEffect(Unit) {
        PatchMonitorWorker.schedulePeriodicAndChainedBackgroundChecks(context)
        if (!requestedNotifPermissionOnLaunch &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !TftNotificationHelper.hasNotificationPermission(context)
        ) {
            requestedNotifPermissionOnLaunch = true
            runCatching {
                startupNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Local-only since accounts were removed (7 Dec 2026): no sign-in,
    // no Firebase. Favourites/preferences/Riot ID live on this device.
    MainWorkspace(
        initialTabKey = initialTabKey,
        initialEnvironmentKey = initialEnvironmentKey,
        pendingTabKey = pendingTabKey,
        pendingEnvironmentKey = pendingEnvironmentKey,
        openAppUpdateOnLaunch = openAppUpdateOnLaunch,
        onConsumedNavigationSignal = onConsumedNavigationSignal,
        onConsumedAppUpdateSignal = onConsumedAppUpdateSignal
    )
}

@Composable
private fun MainWorkspace(
    initialTabKey: String?,
    initialEnvironmentKey: String?,
    pendingTabKey: String?,
    pendingEnvironmentKey: String?,
    openAppUpdateOnLaunch: Boolean,
    onConsumedNavigationSignal: () -> Unit,
    onConsumedAppUpdateSignal: () -> Unit
) {
    val context = LocalContext.current

    val mainViewModel: MainViewModel = viewModel(
        key = "main_local",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                MainViewModel(
                    metaRepository = MetaRepository(app),
                    localStore = LocalPreferencesStore(app),
                    appContext = app.applicationContext
                )
            }
        }
    )


    val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()
    val activeEnvSnapshot by mainViewModel.activeEnvSnapshot.collectAsStateWithLifecycle()
    val environment = activeEnvSnapshot.environment
    val metaComps = activeEnvSnapshot.comps
    val championTiers = activeEnvSnapshot.champions
    val traitTiers = activeEnvSnapshot.traits
    val itemTiers = activeEnvSnapshot.items
    val augmentTiers = activeEnvSnapshot.augments
    val patchFeed = activeEnvSnapshot.patches
    val offlineCacheStatus = activeEnvSnapshot.cacheStatus
    val favoritesState by mainViewModel.favoritesState.collectAsStateWithLifecycle()
    val preferences by mainViewModel.preferencesState.collectAsStateWithLifecycle()
    val liveVersionInfo by mainViewModel.liveVersionInfo.collectAsStateWithLifecycle()
    val isRefreshingVersions by mainViewModel.isRefreshingVersions.collectAsStateWithLifecycle()
    val snackbarMessage by mainViewModel.snackbarMessage.collectAsStateWithLifecycle()
    val copiedCompId by mainViewModel.copiedCompId.collectAsStateWithLifecycle()
    val appUpdateState by mainViewModel.appUpdateState.collectAsStateWithLifecycle()
    val hasUnreadPatchUpdate by mainViewModel.hasUnreadPatchUpdate.collectAsStateWithLifecycle()

    val hasPendingAppUpdate = appUpdateState.status is AppUpdateStatus.UpdateAvailable ||
        appUpdateState.status is AppUpdateStatus.Downloading ||
        appUpdateState.status is AppUpdateStatus.ReadyToInstall

    val isOverlayRunning by OverlayController.isRunning.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable {
        mutableStateOf(AppTab.fromKey(initialTabKey))
    }
    // In-app back stack of tab keys: edge-swipe / system back returns to
    // the page the user was on before, and only exits the app at the root
    // (empty history). Inner screens register their own BackHandlers for
    // sub-pages, which take precedence over this one.
    var tabHistory by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val navigateToTab: (AppTab) -> Unit = { tab ->
        if (tab != currentTab) {
            tabHistory = (tabHistory + currentTab.key).takeLast(50)
            currentTab = tab
        }
    }
    BackHandler(enabled = tabHistory.isNotEmpty()) {
        val previous = tabHistory.last()
        tabHistory = tabHistory.dropLast(1)
        currentTab = AppTab.fromKey(previous)
    }
    // Every tab except Meta (compositions) starts scrolled to the top
    // on each visit: bumping this counter gives non-Meta tabs a fresh
    // saveable-state key, so their scroll state resets.
    var tabVisitCount by remember { mutableStateOf(0) }
    var favouritesSignal by remember { mutableStateOf(0) }
    var openCompSignal by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var tabResetCount by remember { mutableStateOf(0) }
    var lastResetTab by remember { mutableStateOf<AppTab?>(null) }
    val selectTab: (AppTab) -> Unit = { tab ->
        if (tab == currentTab) {
            lastResetTab = tab
            tabResetCount++
        } else {
            navigateToTab(tab)
        }
    }
    LaunchedEffect(currentTab) { tabVisitCount++ }

    LaunchedEffect(currentTab) {
        mainViewModel.onTabSelected(currentTab.key)
    }

    LaunchedEffect(pendingTabKey, pendingEnvironmentKey) {
        if (!pendingTabKey.isNullOrBlank()) {
            navigateToTab(AppTab.fromKey(pendingTabKey))
        }
        if (!pendingEnvironmentKey.isNullOrBlank()) {
            mainViewModel.setEnvironment(TftEnvironment.fromRaw(pendingEnvironmentKey))
        }
        if (!pendingTabKey.isNullOrBlank() || !pendingEnvironmentKey.isNullOrBlank()) {
            onConsumedNavigationSignal()
        }
    }


    // Automatically check for Comp Updates on app load (in MainViewModel init) and App Updates on open/resume,
    // and ensure background monitoring is scheduled whenever the app moves to the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, mainViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mainViewModel.onAppResumed()
                Lifecycle.Event.ON_PAUSE -> mainViewModel.onAppPaused()
                Lifecycle.Event.ON_STOP -> PatchMonitorWorker.schedulePeriodicAndChainedBackgroundChecks(context)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            mainViewModel.onAppPaused()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(initialEnvironmentKey) {
        if (!initialEnvironmentKey.isNullOrBlank()) {
            mainViewModel.setEnvironment(TftEnvironment.fromRaw(initialEnvironmentKey))
        }
    }

    LaunchedEffect(openAppUpdateOnLaunch, appUpdateState.status) {
        if (openAppUpdateOnLaunch) {
            if (hasPendingAppUpdate) {
                mainViewModel.openAppUpdateDialog()
                onConsumedAppUpdateSignal()
            } else {
                mainViewModel.checkForAppUpdate(userInitiated = true)
                onConsumedAppUpdateSignal()
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            mainViewModel.consumeSnackbar()
        }
    }

    val toggleOverlayAction = {
        if (isOverlayRunning) {
            OverlayController.stop(context)
            mainViewModel.showMessage("Live Match Overlay closed.")
        } else if (!OverlayController.canDrawOverlays(context)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
            mainViewModel.showMessage("Grant 'Display over other apps' permission to launch the floating overlay.")
        } else {
            OverlayController.start(context)
            mainViewModel.showMessage("Floating Hextech Overlay active! Tap the bubble anytime.")
        }
    }

    TacticiansForgeTheme(themeMode = themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp
            val compactRailLabels = maxHeight >= 360.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            BottomActionBar(
                                isOverlayRunning = isOverlayRunning,
                                onSearch = { navigateToTab(AppTab.META) },
                                onDiscord = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.gg/umsXNkMbSe")))
                                    }
                                },
                                onFavourites = { favouritesSignal++; navigateToTab(AppTab.META) },
                                onToggleOverlay = toggleOverlayAction
                            )
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 4.dp
                            ) {
                                val navItemColors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AppTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { selectTab(tab) },
                                        colors = navItemColors,
                                        icon = {
                                            val navIcon = if (selected) tab.selectedIcon else tab.unselectedIcon
                                            val showTabBadge = (tab == AppTab.ABOUT && hasPendingAppUpdate) ||
                                                (tab == AppTab.PATCHES && hasUnreadPatchUpdate)
                                            if (showTabBadge) {
                                                BadgedBox(badge = { Badge() }) {
                                                    Icon(
                                                        imageVector = navIcon,
                                                        contentDescription = stringResource(tab.labelRes)
                                                    )
                                                }
                                            } else {
                                                Icon(
                                                    imageVector = navIcon,
                                                    contentDescription = stringResource(tab.labelRes)
                                                )
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(tab.labelRes),
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag("nav_${tab.key}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            val railColors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectTab(tab) },
                                    colors = railColors,
                                    alwaysShowLabel = compactRailLabels,
                                    icon = {
                                        val railIcon = if (selected) tab.selectedIcon else tab.unselectedIcon
                                        val showRailBadge = (tab == AppTab.ABOUT && hasPendingAppUpdate) ||
                                            (tab == AppTab.PATCHES && hasUnreadPatchUpdate)
                                        if (showRailBadge) {
                                            BadgedBox(badge = { Badge() }) {
                                                Icon(
                                                    imageVector = railIcon,
                                                    contentDescription = stringResource(tab.labelRes)
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = railIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${tab.key}")
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    ) {
                        AppUpdateInAppBanner(
                            updateState = appUpdateState,
                            onOpenDetails = mainViewModel::openAppUpdateDialog,
                            onDownloadAndInstall = mainViewModel::downloadAndInstallAppUpdate,
                            onInstallReady = mainViewModel::installReadyAppUpdate,
                            onOpenStoreUpdate = mainViewModel::openAppUpdateDestination,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            val contentModifier = Modifier.fillMaxSize()
                            val tabStateHolder = rememberSaveableStateHolder()
                        Crossfade(
                            targetState = currentTab,
                            animationSpec = tween(durationMillis = 135),
                            label = "mainTabCrossfade"
                        ) { tab ->
                            tabStateHolder.SaveableStateProvider(
                                when {
                                    tab == lastResetTab -> tab.key + "-reset-" + tabResetCount
                                    tab == AppTab.META -> tab.key
                                    else -> tab.key + "-" + tabVisitCount
                                }
                            ) {
                                when (tab) {
                                     AppTab.HOME -> HomeScreen(
                                        compCount = metaComps.size,
                                        championCount = championTiers.size,
                                        itemCount = itemTiers.size,
                                        augmentCount = augmentTiers.size,
                                        onBrowse = { navigateToTab(AppTab.TIERS) },
                                        onComps = { navigateToTab(AppTab.META) },
                                        onPatches = { navigateToTab(AppTab.PATCHES) },
                                        modifier = contentModifier
                                    )
                                     AppTab.META -> MetaSnapshotsScreen(
                                        environment = environment,
                                        onSelectEnvironment = mainViewModel::setEnvironment,
                                        comps = metaComps,
                                        favoritesState = favoritesState,
                                        liveVersionInfo = liveVersionInfo,
                                        offlineCacheStatus = offlineCacheStatus,
                                        isRefreshing = isRefreshingVersions,
                                        isCheckingAppUpdate = appUpdateState.status is AppUpdateStatus.Checking,
                                        isGuestMode = true,
                                        isOverlayRunning = isOverlayRunning,
                                        onRefreshSync = {
                                            mainViewModel.refreshPatchVersions(notifyIfUpdated = true)
                                        },
                                        onCheckAppUpdates = {
                                            mainViewModel.checkForAppUpdate(userInitiated = true)
                                        },
                                        onSignInRequested = {},
                                        onToggleOverlay = toggleOverlayAction,
                                        onToggleFavorite = mainViewModel::toggleFavorite,
                                        onTogglePin = mainViewModel::toggleOverlayPin,
                                        onCreateCustomComp = mainViewModel::saveCustomFavorite,
                                        copiedCompId = copiedCompId,
                                        onCopyCompCode = mainViewModel::copyCompTeamCode,
                                        patches = patchFeed,
                                        favouritesSignal = favouritesSignal,
                                        openCompSignal = openCompSignal,
                                        onGoHome = { navigateToTab(AppTab.HOME) },
                                        champions = championTiers,
                                        items = itemTiers,
                                        modifier = contentModifier
                                    )
                                    AppTab.TIERS -> {
                                        val currentFavorites = (favoritesState as? UiState.Success)?.data.orEmpty()
                                        val favIds = remember(currentFavorites) {
                                            currentFavorites.map { it.compId.ifBlank { it.id } }.toSet()
                                        }
                                        val pinIds = remember(currentFavorites) {
                                            currentFavorites.filter { it.pinnedToOverlay }.map { it.compId.ifBlank { it.id } }.toSet()
                                        }
                                        ChampionTierListScreen(
                                            environment = environment,
                                            onSelectEnvironment = mainViewModel::setEnvironment,
                                            champions = championTiers,
                                            traits = traitTiers,
                                            items = itemTiers,
                                            augments = augmentTiers,
                                            liveVersionInfo = liveVersionInfo,
                                            offlineCacheStatus = offlineCacheStatus,
                                            isRefreshing = isRefreshingVersions,
                                            isGuestMode = true,
                                            onRefreshSync = {
                                                mainViewModel.refreshPatchVersions(notifyIfUpdated = true)
                                            },
                                            onSignInRequested = {},
                                            patches = patchFeed,
                                            comps = metaComps,
                                            liveCompCount = activeEnvSnapshot.liveCompCount,
                                            pbeCompCount = activeEnvSnapshot.pbeCompCount,
                                            favoriteIds = favIds,
                                            pinnedIds = pinIds,
                                            onToggleFavorite = mainViewModel::toggleFavorite,
                                            onTogglePin = mainViewModel::toggleOverlayPin,
                                            copiedCompId = copiedCompId,
                                            onCopyCompCode = mainViewModel::copyCompTeamCode,
                                            onOpenComps = { navigateToTab(AppTab.META) },
                                            onOpenPatches = { navigateToTab(AppTab.PATCHES) },
                                            onOpenComp = { compId ->
                                                openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                                navigateToTab(AppTab.META)
                                            },
                                            modifier = contentModifier
                                        )
                                    }

                                    AppTab.PATCHES -> PatchesScreen(
                                        environment = environment,
                                        onSelectEnvironment = mainViewModel::setEnvironment,
                                        patches = patchFeed,
                                        liveVersionInfo = liveVersionInfo,
                                        isRefreshingVersions = isRefreshingVersions,
                                        onRefreshVersions = { mainViewModel.refreshPatchVersions(notifyIfUpdated = true) },
                                        modifier = contentModifier
                                    )

                                    AppTab.ABOUT -> AboutScreen(
                                        environment = environment,
                                        patches = patchFeed,
                                        preferences = preferences,
                                        themeMode = themeMode,
                                        isOverlayRunning = isOverlayRunning,
                                        appUpdateState = appUpdateState,
                                         onCheckAppUpdate = { mainViewModel.checkForAppUpdate(userInitiated = true) },
                                         onCheckCompUpdate = { mainViewModel.refreshPatchVersions(notifyIfUpdated = true) },
                                         isRefreshingComps = isRefreshingVersions,
                                         isCheckingAppUpdate = appUpdateState.status is AppUpdateStatus.Checking,
                                         onSaveGithubRepo = mainViewModel::saveGithubRepo,
                                         onToggleAppUpdateAlerts = mainViewModel::setAppUpdateAlertsEnabled,
                                         onDownloadAndInstallUpdate = mainViewModel::downloadAndInstallAppUpdate,
                                         onInstallReadyUpdate = mainViewModel::installReadyAppUpdate,
                                         onOpenInstallPermission = mainViewModel::openInstallPermissionSettings,
                                         onOpenPlayStoreUpdate = mainViewModel::openPlayStorePage,
                                         onOpenGitHubReleaseUpdate = mainViewModel::openGitHubReleasePage,
                                         onOpenAppUpdateDialog = mainViewModel::openAppUpdateDialog,
                                         onUpdateAlertSettings = mainViewModel::updateAlertSettings,
                                         onSetThemeMode = mainViewModel::setThemeMode,
                                         onToggleOverlay = toggleOverlayAction,
                                         onShowMessage = mainViewModel::showMessage,
                                         onClearLocalData = mainViewModel::clearLocalAppData,
                                         modifier = contentModifier
                                     )
                                 }
                             }
                         }
                         }
                     }
                 }
             }
         }

         AppUpdatePromptDialog(
             updateState = appUpdateState,
             onDismissLater = { mainViewModel.dismissAppUpdateDialog(suppressThisReleaseOnLaunch = true) },
             onDownloadAndInstall = mainViewModel::downloadAndInstallAppUpdate,
             onInstallReady = mainViewModel::installReadyAppUpdate,
             onOpenPlayStore = mainViewModel::openPlayStorePage,
             onOpenGitHubUpdate = mainViewModel::openGitHubReleasePage
         )
     }
 }


@Composable
private fun BottomActionBar(
    isOverlayRunning: Boolean,
    onSearch: () -> Unit,
    onDiscord: () -> Unit,
    onFavourites: () -> Unit,
    onToggleOverlay: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val items = listOf(
            Triple(Icons.Filled.Search, "Search", onSearch),
            Triple(Icons.Filled.Forum, "Discord", onDiscord),
            Triple(Icons.Filled.Star, "Favourites", onFavourites),
            Triple(Icons.Filled.Layers, if (isOverlayRunning) "Overlay on" else "Overlay", onToggleOverlay)
        )
        items.forEach { (icon, label, action) ->
            FilledTonalButton(
                onClick = action,
                modifier = Modifier.weight(1f).height(44.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 0.dp)
            ) {
                Icon(icon, contentDescription = label, modifier = Modifier.height(16.dp))
                Text(" $label", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun HomeScreen(
    compCount: Int,
    championCount: Int,
    itemCount: Int,
    augmentCount: Int,
    onBrowse: () -> Unit,
    onComps: () -> Unit,
    onPatches: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Website home hero
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Tactician's Forge", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Unofficial companion for Teamfight Tactics \u00b7 Set 19: Prismatic Tour \u00b7 LIVE patch 19.1", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Text("$championCount champions \u00b7 $compCount live comps", color = Color(0xFFFFC94D), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            }
        }
        HomeCard("BROWSE", "Champions · Items · Augments", "$championCount champions · $itemCount items · $augmentCount augments", "https://js-tft.co.uk/assets/home/Ahri_0.jpg", Modifier.weight(1f), onBrowse)
        HomeCard("COMPOSITIONS", "Meta comps with tiers, hex boards and level guides", "$compCount comps", "https://js-tft.co.uk/assets/home/Yone_0.jpg", Modifier.weight(1f), onComps)
        HomeCard("PATCHES", "Patch notes and balance updates", "", "https://js-tft.co.uk/assets/home/Jinx_0.jpg", Modifier.weight(0.6f), onPatches)
    }
}

@Composable
private fun HomeCard(title: String, subtitle: String, detail: String, artworkUrl: String, modifier: Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(listOf(Color(0xE60A1226), Color(0x660A1226)))
                )
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                Text(subtitle, color = Color(0xFFD6DEEE))
                if (detail.isNotBlank()) Text(detail, color = Color(0xFFFFC94D), fontWeight = FontWeight.Bold)
            }
        }
    }
}
