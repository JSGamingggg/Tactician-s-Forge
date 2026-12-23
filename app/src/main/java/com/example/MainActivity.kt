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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.FavoriteCompDoc
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.ThemeMode
import com.example.data.model.TierRank
import com.example.data.model.hasRealStats
import com.example.data.repository.LocalPreferencesStore
import com.example.data.repository.MetaRepository
import com.example.notifications.PatchMonitorWorker
import com.example.notifications.TftNotificationHelper
import com.example.overlay.OverlayController
import com.example.ui.components.AppUpdateInAppBanner
import com.example.ui.components.AppUpdatePromptDialog
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.resolveCompUnitCost
import com.example.ui.screens.ChampionFace
import com.example.ui.screens.rememberNativeCatalog
import com.example.ui.screens.unlockFor
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ChampionTierListScreen
import com.example.ui.screens.MetaSnapshotsScreen
import com.example.ui.screens.NativeBuilderScreen
import com.example.ui.screens.NativeCalculatorsScreen
import com.example.ui.screens.NativeFinderScreen
import com.example.ui.screens.NativeGuidesScreen
import com.example.ui.screens.NativeDailyScreen
import com.example.ui.screens.NativeEarlyBoardsScreen
import com.example.ui.screens.NativePersonalToolsScreen
import com.example.ui.screens.NativeTierBuilderScreen
import com.example.ui.screens.PatchesScreen
import com.example.ui.screens.RiotLegalFooter
import com.example.ui.theme.BrushedGold
import com.example.ui.theme.Cost1Color
import com.example.ui.theme.Cost2Color
import com.example.ui.theme.Cost3Color
import com.example.ui.theme.Cost4Color
import com.example.ui.theme.Cost5Color
import com.example.ui.theme.Cost7Color
import com.example.ui.theme.DeepGoldOnPrimary
import com.example.ui.theme.DeepSlate
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.MistText
import com.example.ui.theme.MutedSlateText
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.OnTierAColor
import com.example.ui.theme.OnTierBColor
import com.example.ui.theme.OnTierCColor
import com.example.ui.theme.OnTierSColor
import com.example.ui.theme.OnTierXColor
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.TacticiansForgeTheme
import com.example.ui.theme.TierAColor
import com.example.ui.theme.TierBColor
import com.example.ui.theme.TierCColor
import com.example.ui.theme.TierSColor
import com.example.ui.theme.TierXColor
import com.example.ui.theme.WebBg2
import com.example.ui.theme.WebMuted2
import com.example.ui.util.DisplayRefreshRateHelper
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.UiState
import com.example.update.AppUpdateStatus

/* Overhaul navigation (22 Dec 2026, approved design): four
   destinations — Tonight / Comps / Solver / My Forge — same order as
   the website. Solver is the raised centre destination. Search is a
   persistent top-bar action, not a tab. Everything that used to be a
   tab (Browse/tier lists, Patches, About) now lives behind My Forge
   hub entries as overlay pages, so nothing became unreachable.
   Keys "home"/"meta" are kept for Tonight/Comps so saved state and
   deep links from older builds keep landing in the right place. */
enum class AppTab(
    val key: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TONIGHT("home", R.string.nav_tonight, Icons.Filled.Home, Icons.Outlined.Home),
    COMPS("meta", R.string.nav_meta, Icons.Filled.Apps, Icons.Outlined.Apps),
    SOLVER("solver", R.string.nav_solver, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    FORGE("forge", R.string.nav_forge, Icons.Filled.Info, Icons.Outlined.Info);

    companion object {
        fun fromKey(key: String?): AppTab = when (key?.lowercase()) {
            "meta", "comps" -> COMPS
            "solver", "finder" -> SOLVER
            // Former tabs now live inside My Forge.
            "forge", "tiers", "browse", "patches", "about", "alerts", "saved" -> FORGE
            else -> TONIGHT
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
    val isOverlayPanelOpen by OverlayController.isPanelOpen.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable {
        mutableStateOf(AppTab.fromKey(initialTabKey))
    }
    // In-app back stack of tab keys: edge-swipe / system back returns to
    // the page the user was on before, and only exits the app at the root
    // (empty history). Inner screens register their own BackHandlers for
    // sub-pages, which take precedence over this one.
    var tabHistory by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    // Full-page destinations that are not bottom-nav tabs, mirroring the
    // website routes reached from Home tool tiles and the floating
    // overlay: "builder", "finder", "tools", "tierlist", "search",
    // "favourites". Blank = show the current tab.
    var overlayPage by rememberSaveable { mutableStateOf("") }
    var builderCompId by rememberSaveable { mutableStateOf("") }
    val navigateToTab: (AppTab) -> Unit = { tab ->
        overlayPage = ""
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
    // Registered after the tab-history handler so back from a tool /
    // search / favourites page returns to the tab underneath first.
    BackHandler(enabled = overlayPage.isNotBlank()) {
        overlayPage = ""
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
        overlayPage = ""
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
            // Deep links to the former tabs land on their My Forge
            // overlay pages (navigateToTab cleared overlayPage first).
            when (pendingTabKey.lowercase()) {
                "patches" -> overlayPage = "patches"
                "about", "alerts" -> overlayPage = "about"
                "tiers", "browse" -> overlayPage = "browse"
                "saved" -> overlayPage = "favourites"
            }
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

    // Overlay button (v1.0.271, Jordon 23 Dec 2026 11:03: "It should
    // load a bauble initially then when i click it that menu open
    // and when i reclick it then it collapses into showing pinned/fav
    // comp"): the button is now the overlay's on/off switch. A tap
    // with the overlay off starts it as the BAUBLE — the small
    // floating handle — never the full panel (v1.0.270 opened the
    // panel straight away; he corrected that with the bauble flow).
    // The panel opens from the bauble, collapses from the bauble,
    // and a tap here while the overlay is running stops it entirely.
    val toggleOverlayAction = {
        if (!OverlayController.canDrawOverlays(context)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
            mainViewModel.showMessage("Grant 'Display over other apps' permission to launch the floating overlay.")
        } else if (isOverlayRunning) {
            OverlayController.stop(context)
            mainViewModel.showMessage("Live Match Overlay closed.")
        } else {
            OverlayController.startBauble(context)
            mainViewModel.showMessage("Live Match bauble on screen — tap it to open the comp panel, tap it again to collapse it back.")
        }
    }

    // Website is dark-only (color-scheme: dark); no theme picker.
    TacticiansForgeTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ObsidianVoid)) {
            // Website: bottom nav + floating overlay on phones (incl.
            // landscape); only wide (>=900dp) layouts drop the bottom
            // nav, where the rail takes over and the overlay floats
            // 16dp above the bottom edge.
            val useNavRail = maxWidth >= 900.dp
            val compactRailLabels = maxHeight >= 360.dp

            Scaffold(
                containerColor = ObsidianVoid,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(bottom = 62.dp, start = 16.dp, end = 16.dp)
                    ) { data ->
                        // Website .toast: dark card2 pill, teal border,
                        // centred 14px text — never the stock white bar.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(999.dp))
                                .background(SlateElevated)
                                .border(1.dp, WebTeal, RoundedCornerShape(999.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                data.visuals.message,
                                color = MistText,
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!useNavRail) {
                        BottomNavBar(
                            currentTab = currentTab,
                            overlayPage = overlayPage,
                            hasUnreadPatchUpdate = hasUnreadPatchUpdate,
                            onSelectTab = selectTab,
                            onSearch = { overlayPage = "search" },
                            onSaved = { overlayPage = "favourites" }
                        )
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
                            containerColor = WebBg2
                        ) {
                            val railColors = NavigationRailItemDefaults.colors(
                                selectedIconColor = BrushedGold,
                                selectedTextColor = BrushedGold,
                                indicatorColor = Color.Transparent,
                                unselectedIconColor = MutedSlateText,
                                unselectedTextColor = MutedSlateText
                            )
                            AppTab.entries.forEach { tab ->
                                val selected = overlayPage.isBlank() && currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectTab(tab) },
                                    colors = railColors,
                                    alwaysShowLabel = compactRailLabels,
                                    icon = {
                                        NavGlyph(
                                            tab = tab,
                                            color = if (selected) BrushedGold else MutedSlateText,
                                            showPatchDot = tab == AppTab.FORGE && hasUnreadPatchUpdate
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            fontSize = 12.5.sp,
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
                        ForgeTopBar(
                            environment = environment,
                            livePatch = liveVersionInfo?.livePatchVersion?.takeIf { it.isNotBlank() },
                            pbePatch = liveVersionInfo?.pbePatchVersion?.takeIf { it.isNotBlank() },
                            onSelectEnvironment = mainViewModel::setEnvironment,
                            onSearch = { overlayPage = "search" }
                        )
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
                            // Pill clearance (21 Dec 2026, Jordon screenshot):
                            // the floating Overlay pill (48dp, 6dp above the
                            // bottom nav / 16dp in rail mode) overlays this
                            // content, so every screen gets bottom padding
                            // of pill + gap + 8dp breathing room. Without
                            // it the last cards/buttons on Browse (and
                            // every other tab) hide underneath the pill
                            // and can never be scrolled clear or tapped.
                            val contentModifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = if (useNavRail) 72.dp else 62.dp)
                            val tabStateHolder = rememberSaveableStateHolder()
                            // Hoisted + remembered (Part B fluidity): this set was rebuilt inline
                            // on every recomposition at two call sites below.
                            val favouriteCompIds = remember(favoritesState) {
                                (favoritesState as? UiState.Success)?.data
                                    .orEmpty().map { it.compId.ifBlank { it.id } }.toSet()
                            }
                            val pinnedCompIds = remember(favoritesState) {
                                (favoritesState as? UiState.Success)?.data
                                    .orEmpty().filter { it.pinnedToOverlay }
                                    .map { it.compId.ifBlank { it.id } }.toSet()
                            }
                            if (overlayPage.isNotBlank()) {
                                // Same short fade as the tab Crossfade below, so overlay
                                // pages no longer hard-cut (Part B fluidity).
                                Crossfade(
                                    targetState = overlayPage,
                                    animationSpec = tween(durationMillis = 135),
                                    label = "overlayPageCrossfade"
                                ) { page ->
                                when (page) {
                                    "builder" -> NativeBuilderScreen(
                                        environment = environment,
                                        onSelectEnvironment = mainViewModel::setEnvironment,
                                        comps = metaComps,
                                        initialCompId = builderCompId.ifBlank { null },
                                        onBack = { overlayPage = "" },
                                        onOpenFinder = { overlayPage = "finder" },
                                        onOpenComps = { navigateToTab(AppTab.COMPS) },
                                        modifier = contentModifier
                                    )
                                    "finder" -> NativeFinderScreen(
                                        environment = environment,
                                        onSelectEnvironment = mainViewModel::setEnvironment,
                                        comps = metaComps,
                                        onBack = { overlayPage = "" },
                                        onOpenBuilder = { compId ->
                                            builderCompId = compId.orEmpty()
                                            overlayPage = "builder"
                                        },
                                        onOpenComps = { navigateToTab(AppTab.COMPS) },
                                        onOpenComp = { compId ->
                                            openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                            navigateToTab(AppTab.COMPS)
                                        },
                                        modifier = contentModifier
                                    )
                                    "tools" -> NativeCalculatorsScreen(
                                        onBack = { overlayPage = "" },
                                        backLabel = "\u2190 Home",
                                        modifier = contentModifier
                                    )
                                    // Home tier-list tile: ChampionTierListScreen
                                    // has no initial tier-mode parameter (its
                                    // showTierList state is internal to Browse),
                                    // so the overlay keeps this equivalent page
                                    // (<- Home . Champions . Comps, env toggle,
                                    // S-X + not-in-a-comp rows).
                                    "tierlist" -> ChampionTierListPage(
                                        environment = environment,
                                        onSelectEnvironment = mainViewModel::setEnvironment,
                                        champions = championTiers,
                                        comps = metaComps,
                                        liveVersionInfo = liveVersionInfo,
                                        onBack = { overlayPage = "" },
                                        onOpenChampions = { overlayPage = "browse" },
                                        onOpenComps = { navigateToTab(AppTab.COMPS) },
                                        modifier = contentModifier
                                    )
                                    "search" -> GlobalSearchPage(
                                        environment = environment,
                                        champions = championTiers,
                                        items = itemTiers,
                                        augments = augmentTiers,
                                        comps = metaComps,
                                        liveCompCount = activeEnvSnapshot.liveCompCount,
                                        pbeCompCount = activeEnvSnapshot.pbeCompCount,
                                        onBack = { overlayPage = "" },
                                        onOpenComps = { navigateToTab(AppTab.COMPS) },
                                        onOpenBrowse = { overlayPage = "browse" },
                                        onOpenBuilder = {
                                            builderCompId = ""
                                            overlayPage = "builder"
                                        },
                                        onOpenComp = { compId ->
                                            openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                            navigateToTab(AppTab.COMPS)
                                        },
                                        modifier = contentModifier
                                    )
                                    "guides" -> NativeGuidesScreen(
                                        onBack = { overlayPage = "" },
                                        onOpenNative = { page -> overlayPage = page },
                                        onOpenPatches = { overlayPage = "patches" },
                                        modifier = contentModifier
                                    )
                                    "daily" -> NativeDailyScreen(
                                        onBack = { overlayPage = "" },
                                        modifier = contentModifier
                                    )
                                    "early" -> NativeEarlyBoardsScreen(
                                        comps = metaComps,
                                        onBack = { overlayPage = "" },
                                        onOpenComp = { compId ->
                                            openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                            navigateToTab(AppTab.COMPS)
                                        },
                                        modifier = contentModifier
                                    )
                                    "tierbuilder" -> NativeTierBuilderScreen(
                                        onBack = { overlayPage = "" },
                                        modifier = contentModifier
                                    )
                                    "personal" -> NativePersonalToolsScreen(
                                        comps = metaComps,
                                        favouriteIds = favouriteCompIds,
                                        onToggleFavourite = mainViewModel::toggleFavorite,
                                        onBack = { overlayPage = "" },
                                        modifier = contentModifier
                                    )
                                    "favourites" -> FavouritesPage(
                                        favourites = (favoritesState as? UiState.Success)?.data.orEmpty(),
                                        onBack = { overlayPage = "" },
                                        onOpenComp = { favourite ->
                                            val targetEnv = TftEnvironment.fromRaw(favourite.environment)
                                            if (targetEnv != environment) {
                                                mainViewModel.setEnvironment(targetEnv)
                                            }
                                            val compId = favourite.compId.ifBlank { favourite.id }
                                            openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                            navigateToTab(AppTab.COMPS)
                                        },
                                        onClearLocalData = mainViewModel::clearLocalAppData,
                                        modifier = contentModifier
                                    )
"browse" -> {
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
                                            onOpenComps = { navigateToTab(AppTab.COMPS) },
                                            onOpenPatches = { overlayPage = "patches" },
                                            onOpenComp = { compId ->
                                                openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                                navigateToTab(AppTab.COMPS)
                                            },
                                            onGoHome = { navigateToTab(AppTab.TONIGHT) },
                                            modifier = contentModifier
                                        )
                                    }

                                    "patches" -> PatchesScreen(
                                        environment = environment,
                                        onSelectEnvironment = mainViewModel::setEnvironment,
                                        patches = patchFeed,
                                        liveVersionInfo = liveVersionInfo,
                                        isRefreshingVersions = isRefreshingVersions,
                                        onRefreshVersions = { mainViewModel.refreshPatchVersions(notifyIfUpdated = true) },
                                        modifier = contentModifier,
                                        onNavigateHome = { overlayPage = "" },
                                        // "Meta comps - PBE" link: the PBE card
                                        // only shows with PBE already selected,
                                        // so the shared environment is correct.
                                        onOpenComps = { navigateToTab(AppTab.COMPS) },
                                        championCount = championTiers.size.takeIf { it > 0 },
                                        pbeCompCount = activeEnvSnapshot.pbeCompCount.takeIf { it > 0 }
                                    )

                                    "about" -> AboutScreen(
                                        environment = environment,
                                        patches = patchFeed,
                                        preferences = preferences,
                                        // Dead params: picker removed from About UI;
                                        // signature cleanup is a PatchAlertsScreen follow-up.
                                        themeMode = ThemeMode.DARK,
                                        isOverlayRunning = isOverlayRunning,
                                        isOverlayPanelOpen = isOverlayPanelOpen,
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
                                         onOpenAppUpdateDialog = mainViewModel::openAppUpdateDialog,
                                         onUpdateAlertSettings = mainViewModel::updateAlertSettings,
                                         onSetThemeMode = {},
                                         onToggleOverlay = toggleOverlayAction,
                                         onShowMessage = mainViewModel::showMessage,
                                         onClearLocalData = mainViewModel::clearLocalAppData,
                                         modifier = contentModifier,
                                         onNavigateHome = { overlayPage = "" },
                                         onBrowseComps = { navigateToTab(AppTab.COMPS) },
                                         liveVersionInfo = liveVersionInfo
                                     )
                                    else -> Unit
                                }
                                }
                            } else {
                        Crossfade(
                            targetState = currentTab,
                            animationSpec = tween(durationMillis = 135),
                            label = "mainTabCrossfade"
                        ) { tab ->
                            tabStateHolder.SaveableStateProvider(
                                when {
                                    tab == lastResetTab -> tab.key + "-reset-" + tabResetCount
                                    tab == AppTab.COMPS -> tab.key
                                    else -> tab.key + "-" + tabVisitCount
                                }
                            ) {
                                when (tab) {
                                     AppTab.TONIGHT -> HomeScreen(
                                        championCount = championTiers.size,
                                        liveCompCount = activeEnvSnapshot.liveCompCount,
                                        pbeCompCount = activeEnvSnapshot.pbeCompCount,
                                        liveVersionInfo = liveVersionInfo,
                                        environment = environment,
                                        comps = metaComps,
                                        favouriteCompIds = favouriteCompIds,
                                        pinnedCompIds = pinnedCompIds,
                                        onTogglePin = mainViewModel::toggleOverlayPin,
                                        onOpenComp = { compId ->
                                            openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                            navigateToTab(AppTab.COMPS)
                                        },
                                        onCopyCode = mainViewModel::copyCompTeamCode,
                                        onBrowse = { navigateToTab(AppTab.FORGE) },
                                        onComps = { navigateToTab(AppTab.COMPS) },
                                        onOpenTool = { page ->
                                            when (page) {
                                                "builder" -> {
                                                    builderCompId = ""
                                                    overlayPage = page
                                                }
                                                "browse" -> overlayPage = "browse"
                                                "patches" -> overlayPage = "patches"
                                                "finder" -> navigateToTab(AppTab.SOLVER)
                                                "unlocks" -> overlayPage = "guides"
                                                else -> overlayPage = page
                                            }
                                        },
                                        modifier = contentModifier
                                    )
                                     AppTab.COMPS -> MetaSnapshotsScreen(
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
                                        onGoHome = { navigateToTab(AppTab.TONIGHT) },
                                        onOpenFinder = { overlayPage = "finder" },
                                        onOpenBuilder = {
                                            builderCompId = ""
                                            overlayPage = "builder"
                                        },
                                        champions = championTiers,
                                        items = itemTiers,
                                        modifier = contentModifier
                                    )
AppTab.SOLVER -> NativeFinderScreen(
                                        environment = environment,
                                        onSelectEnvironment = mainViewModel::setEnvironment,
                                        comps = metaComps,
                                        onBack = { navigateToTab(AppTab.TONIGHT) },
                                        onOpenBuilder = { compId ->
                                            builderCompId = compId.orEmpty()
                                            overlayPage = "builder"
                                        },
                                        onOpenComps = { navigateToTab(AppTab.COMPS) },
                                        onOpenComp = { compId ->
                                            openCompSignal = compId to ((openCompSignal?.second ?: 0) + 1)
                                            navigateToTab(AppTab.COMPS)
                                        },
                                        modifier = contentModifier
                                    )
                                    AppTab.FORGE -> MyForgeHub(
                                        savedCount = favouriteCompIds.size,
                                        hasUnreadPatchUpdate = hasUnreadPatchUpdate,
                                        onOpenPage = { page -> overlayPage = page },
                                        modifier = contentModifier
                                    )
                                    
                                 }
                             }
                         }
                            }
                            FloatingOverlayPills(
                                overlayRunning = isOverlayRunning,
                                bottomPadding = if (useNavRail) 16.dp else 6.dp,
                                onToggleOverlay = toggleOverlayAction,
                                modifier = Modifier.align(Alignment.BottomEnd)
                            )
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
             onOpenPlayStore = mainViewModel::openPlayStorePage
         )
     }
 }


// ---------------------------------------------------------------------------
// Chrome + Home + overlay destinations, rebuilt to the website spec
// (~/workspace/tft-parity/website-spec.md §1, §2, §4.1, §4.4, §4.9, §4.15).
// Colours/sizes are the website tokens; counts, set name and patch always
// come from live data, never hardcoded.
// ---------------------------------------------------------------------------

private val WebTeal = Color(0xFF2DD4BF)
private val WebOnTeal = Color(0xFF04211D)

@Composable
private fun NavGlyph(tab: AppTab, color: Color, showPatchDot: Boolean) {
    val glyph = when (tab) {
        AppTab.TONIGHT -> "\u2302"
        AppTab.COMPS -> "\u265B"
        AppTab.SOLVER -> "\u2726"
        AppTab.FORGE -> "\u2692"
    }
    Box(contentAlignment = Alignment.Center) {
        Text(
            text = glyph,
            color = color,
            fontSize = 19.sp,
            lineHeight = 21.sp
        )
        if (showPatchDot) {
            // Website new-patch dot: 8dp gold circle, superscript.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 7.dp, y = (-1).dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(BrushedGold)
            )
        }
    }
}

/** Website bottom nav: 62dp, rgba(13,21,51,.97), top line border,
 *  glyph over 12.5sp label, active gold only — no indicator pill. */
@Composable
private fun BottomNavBar(
    currentTab: AppTab,
    overlayPage: String,
    hasUnreadPatchUpdate: Boolean,
    onSelectTab: (AppTab) -> Unit,
    onSearch: () -> Unit,
    onSaved: () -> Unit
) {
    // Overhaul nav (22 Dec 2026): four destinations — Tonight /
    // Comps / Solver / My Forge — same order as the website. Solver
    // is the raised centre gold orb (it is the mid-game action).
    // Search is a persistent top-bar action, not a destination;
    // onSearch/onSaved stay in the signature for the call site but
    // are no longer nav items (Saved lives in My Forge).
    data class NavItem(val tab: AppTab, val glyph: String, val label: String)
    val items = listOf(
        NavItem(AppTab.TONIGHT, "\u2302", "Tonight"),
        NavItem(AppTab.COMPS, "\u265B", "Comps"),
        NavItem(AppTab.SOLVER, "\u2726", "Solver"),
        NavItem(AppTab.FORGE, "\u2692", "My Forge")
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(WebBg2.copy(alpha = 0.97f))
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(SlateOutline))
        Row(modifier = Modifier.fillMaxWidth().height(62.dp)) {
            items.forEach { item ->
                val selected = overlayPage.isBlank() && currentTab == item.tab
                val color = if (selected) BrushedGold else MutedSlateText
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelectTab(item.tab) }
                        .padding(top = if (item.tab == AppTab.SOLVER) 0.dp else 9.dp, bottom = 10.dp)
                        .testTag("nav_${item.tab.key}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (item.tab == AppTab.SOLVER) {
                        // Raised gold orb, per the approved mocks.
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .offset(y = (-12).dp)
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(BrushedGold)
                                .border(3.dp, ObsidianVoid, CircleShape)
                        ) {
                            Text(
                                text = item.glyph,
                                color = DeepGoldOnPrimary,
                                fontSize = 22.sp,
                                lineHeight = 24.sp
                            )
                        }
                        Text(
                            text = item.label,
                            color = BrushedGold,
                            fontSize = 12.5.sp,
                            lineHeight = 15.sp,
                            maxLines = 1,
                            modifier = Modifier.offset(y = (-8).dp)
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = item.glyph,
                                color = color,
                                fontSize = 19.sp,
                                lineHeight = 21.sp
                            )
                            if (item.tab == AppTab.FORGE && hasUnreadPatchUpdate) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 7.dp, y = (-1).dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(BrushedGold)
                                )
                            }
                        }
                        Text(
                            text = item.label,
                            color = color,
                            fontSize = 12.5.sp,
                            lineHeight = 15.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Persistent top bar (overhaul, 22 Dec 2026): new brand mark, the
 *  ONE global LIVE/PBE patch switch, and search as a persistent
 *  action on every screen. The patch state itself lives in
 *  MainViewModel (persisted via LocalPreferencesStore,
 *  "selected_environment"); this switch — like every screen — only
 *  reads and writes that single state. PBE always carries the
 *  small-samples honesty label. */
@Composable
private fun ForgeTopBar(
    environment: TftEnvironment,
    livePatch: String?,
    pbePatch: String?,
    onSelectEnvironment: (TftEnvironment) -> Unit,
    onSearch: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(WebBg2)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_forge_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(9.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Tactician's Forge",
                    color = MistText, fontSize = 16.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
                Text(
                    "TACTICIAN'S FORGE",
                    color = BrushedGold, fontSize = 9.sp, lineHeight = 11.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
            }
            // Global patch switch: LIVE / PBE segmented pill.
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(DeepSlate)
                    .border(1.dp, SlateOutline, RoundedCornerShape(999.dp))
                    .padding(3.dp)
                    .testTag("global_patch_switch")
            ) {
                listOf(TftEnvironment.LIVE, TftEnvironment.PBE).forEach { env ->
                    val patch = if (env == TftEnvironment.LIVE) livePatch else pbePatch
                    val label = env.label + if (patch != null) " $patch" else ""
                    val selected = environment == env
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                when {
                                    !selected -> Color.Transparent
                                    env == TftEnvironment.PBE -> Color(0xFFC4B5FD)
                                    else -> WebTeal
                                }
                            )
                            .clickable { onSelectEnvironment(env) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("global_patch_${env.name.lowercase()}")
                    ) {
                        Text(
                            label,
                            color = if (selected) {
                                if (env == TftEnvironment.PBE) Color(0xFF1D1440) else WebOnTeal
                            } else {
                                MutedSlateText
                            },
                            fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                        )
                    }
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DeepSlate)
                    .border(1.dp, SlateOutline, RoundedCornerShape(12.dp))
                    .clickable { onSearch() }
                    .testTag("topbar_search")
            ) {
                Text("\uD83D\uDD0D", fontSize = 16.sp)
            }
        }
        if (environment == TftEnvironment.PBE) {
            Text(
                "PBE \u2014 small samples \u2014 stats still forming",
                color = Color(0xFFC4B5FD), fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                    .testTag("global_pbe_note")
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(SlateOutline))
    }
}

/** My Forge hub (overhaul): Saved comps, Builder, Unlocks and Patch
 *  are the headline entries; every other existing screen (tier
 *  lists, calculators, daily, early boards, tier builder, personal
 *  tools, about) stays one tap away here — nothing became
 *  unreachable when the bottom nav went to four destinations. */
@Composable
private fun MyForgeHub(
    savedCount: Int,
    hasUnreadPatchUpdate: Boolean,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    WebPage(modifier = modifier) {
        PageH1("My Forge")
        PageSub("Your stuff, kept on this device only \u2014 favourites and Riot ID never leave the phone.")
        data class Entry(val page: String, val title: String, val sub: String, val badge: String? = null)
        val entries = listOf(
            Entry("favourites", "\u2605 Saved comps",
                if (savedCount > 0) "$savedCount saved \u2014 tap to open, pin or clear" else "Comps you save land here",
                if (savedCount > 0) "$savedCount" else null),
            Entry("builder", "\uD83E\uDDE9 Builder", "Build a board, copy a Team Planner code"),
            Entry("guides", "\uD83D\uDD13 Unlocks", "All 32 locked champions and their exact quests"),
            Entry("patches", "\u25A4 Patch", "Patch notes and what changed",
                if (hasUnreadPatchUpdate) "NEW" else null),
            Entry("browse", "\u25A6 Champions, items & augments", "Tier lists and browse for every unit, item and augment"),
            Entry("tierlist", "\uD83C\uDFC6 Champion tier list", "S\u2013X tiers plus not-in-a-comp rows"),
            Entry("tools", "\uD83E\uDDEE Calculators", "Gold, XP and shop odds calculators"),
            Entry("daily", "\uD83C\uDFB2 Daily game", "Six guesses, local streak \u2014 no account"),
            Entry("early", "\uD83C\uDF05 Early boards", "Strongest openers from the current comps"),
            Entry("tierbuilder", "\uD83D\uDEE0 Tier builder", "Make your own tier list"),
            Entry("personal", "\uD83D\uDC64 Personal tools", "Riot ID and favourite-comp tools, local only"),
            Entry("about", "\u24D8 About", "App info, updates and settings")
        )
        entries.forEach { entry ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF101830))
                    .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                    .clickable { onOpenPage(entry.page) }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
                    .testTag("forge_entry_${entry.page}")
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.title, color = MistText, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Text(entry.sub, color = MutedSlateText, fontSize = 12.5.sp, lineHeight = 16.sp)
                }
                if (entry.badge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(BrushedGold)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(entry.badge, color = DeepGoldOnPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Text("\u203A", color = BrushedGold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        RiotLegalFooter()
    }
}

/** Floating pill: Overlay only (app-only live-match toggle, restored
 *  13 Dec 2026). Search/Discord/Favourites pills were removed in the
 *  20 Dec 2026 declutter — Search and Saved are in the bottom nav,
 *  Discord is on About — so nothing covers content on every screen. */
@Composable
private fun FloatingOverlayPills(
    overlayRunning: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = bottomPadding),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        OverlayPill(
            containerColor = DeepSlate,
            borderColor = if (overlayRunning) BrushedGold else SlateOutline,
            onClick = onToggleOverlay,
            modifier = Modifier.widthIn(min = 120.dp)
        ) {
            OverlayGlyph(
                color = if (overlayRunning) BrushedGold else MistText,
                modifier = Modifier.size(18.dp)
            )
            PillLabel(
                "Overlay",
                if (overlayRunning) BrushedGold else MistText
            )
        }
    }
}

/** Pill label: single line, ellipsises instead of clipping the pill
 *  at large system font scales on narrow phones. */
@Composable
private fun PillLabel(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 12.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun OverlayPill(
    containerColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(21.dp),
        color = containerColor,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
        shadowElevation = 4.dp,
        modifier = modifier.height(48.dp).clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(
                5.dp,
                Alignment.CenterHorizontally
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

/** Pill icons match the website actionbar exactly (verified live
 *  js-tft.co.uk 14 Dec 2026): Search is the magnifier emoji and Favs
 *  the outline/filled star text glyph, both 16sp like the website
 *  16px actionbar font; Discord is the exact website SVG mark.
 *  Overlay is app-only, so it keeps a layered-windows glyph. */
@Composable
private fun OverlayGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val stroke = w * 0.10f
        val corner = CornerRadius(w * 0.09f, w * 0.09f)
        // Back window, peeking out top-right.
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.315f, w * 0.115f),
            size = Size(w * 0.57f, w * 0.57f),
            cornerRadius = corner,
            style = Stroke(width = stroke)
        )
        // Front window occludes the back one, then its outline.
        drawRoundRect(
            color = DeepSlate,
            topLeft = Offset(w * 0.115f, w * 0.315f),
            size = Size(w * 0.57f, w * 0.57f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.115f, w * 0.315f),
            size = Size(w * 0.57f, w * 0.57f),
            cornerRadius = corner,
            style = Stroke(width = stroke)
        )
        // Picture-in-picture block inside the front window.
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.40f, w * 0.575f),
            size = Size(w * 0.20f, w * 0.165f),
            cornerRadius = CornerRadius(w * 0.035f, w * 0.035f)
        )
    }
}

/** White Discord mark: the exact website SVG path, drawn natively. */
@Composable
private fun DiscordGlyph(modifier: Modifier = Modifier) {
    val mark = remember {
        PathParser().parsePathString(
            "M20.317 4.37a19.79 19.79 0 0 0-4.885-1.515.074.074 0 0 0-.079.037c-.21.375-.444.865-.608 1.25a18.27 18.27 0 0 0-5.487 0 12.64 12.64 0 0 0-.617-1.25.077.077 0 0 0-.079-.037A19.736 19.736 0 0 0 3.677 4.37a.07.07 0 0 0-.032.027C.533 9.046-.32 13.58.099 18.058a.082.082 0 0 0 .031.057 19.9 19.9 0 0 0 5.993 3.03.078.078 0 0 0 .084-.028c.462-.63.873-1.295 1.226-1.994a.076.076 0 0 0-.041-.106 13.107 13.107 0 0 1-1.872-.892.077.077 0 0 1-.008-.128c.126-.094.252-.192.372-.291a.074.074 0 0 1 .077-.01c3.928 1.793 8.18 1.793 12.062 0a.074.074 0 0 1 .078.01c.12.098.246.198.373.292a.077.077 0 0 1-.006.127 12.3 12.3 0 0 1-1.873.892.077.077 0 0 0-.041.107c.36.698.772 1.362 1.225 1.993a.076.076 0 0 0 .084.029 19.84 19.84 0 0 0 6.002-3.03.077.077 0 0 0 .032-.054c.5-5.177-.839-9.674-3.549-13.66a.061.061 0 0 0-.031-.029zM8.02 15.331c-1.183 0-2.157-1.086-2.157-2.419 0-1.333.956-2.412 2.157-2.412 1.211 0 2.176 1.095 2.157 2.419 0 1.333-.956 2.412-2.157 2.412zm7.975 0c-1.183 0-2.157-1.086-2.157-2.419 0-1.333.955-2.412 2.157-2.412 1.211 0 2.176 1.095 2.157 2.419 0 1.333-.946 2.412-2.157 2.412z"
        ).toPath()
    }
    Canvas(modifier = modifier) {
        withTransform({
            scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero)
        }) {
            drawPath(mark, color = Color.White)
        }
    }
}

@Composable
private fun HomeScreen(
    championCount: Int,
    liveCompCount: Int,
    pbeCompCount: Int,
    liveVersionInfo: LiveVersionInfo?,
    environment: TftEnvironment,
    comps: List<MetaComp> = emptyList(),
    favouriteCompIds: Set<String> = emptySet(),
    pinnedCompIds: Set<String> = emptySet(),
    onTogglePin: (String, Boolean) -> Unit = { _, _ -> },
    onOpenComp: (String) -> Unit = {},
    onCopyCode: (MetaComp) -> Unit = {},
    onBrowse: () -> Unit,
    onComps: () -> Unit,
    onOpenTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.background(ObsidianVoid)) {
        val wide = maxWidth >= 900.dp
        val short = maxHeight < 560.dp
        // Always scrollable (20 Dec 2026 footer-overlap parity fix):
        // the website home grows with its content and the legal
        // footer sits after the last card; a fixed-height home let
        // the footer paint over the tool cards. Same here — content
        // flows in one scroll column, footer last, never overlapping.
        val scrollHome = true
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Tonight home (overhaul, 22 Dec 2026): a decision
            // surface only — Comp of the Day hero, Play Tonight deck
            // rows, Your Forge saved strip. The old link-farm tool
            // tiles are gone; tools live in My Forge. (The in-page
            // search box stays: it opens the same global search as
            // the top-bar action.)
            HomeRebornBrand()
            HomePatchStamp(
                liveCompCount = liveCompCount,
                pbeCompCount = pbeCompCount,
                liveVersionInfo = liveVersionInfo,
                totalGames = comps.sumOf { it.games }
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DeepSlate)
                    .border(1.dp, WebTeal, RoundedCornerShape(12.dp))
                    .clickable { onOpenTool("search") }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    "\uD83D\uDD0D Search unit, item, trait, comp\u2026",
                    color = MutedSlateText, fontSize = 15.sp, maxLines = 1
                )
            }
            val cotd = remember(comps) { homeCompOfTheDay(comps) }
            if (cotd != null) {
                HomeCotdCard(
                    comp = cotd,
                    onOpen = { onOpenComp(cotd.id) },
                    onCopyCode = { onCopyCode(cotd) },
                    pinned = cotd.id in pinnedCompIds,
                    onTogglePin = { onTogglePin(cotd.id, cotd.id !in pinnedCompIds) }
                )
            }
            HomeTopCompRows(
                comps = comps,
                patchLabel = liveVersionInfo?.livePatchVersion?.takeIf { it.isNotBlank() } ?: "",
                onOpenComp = onOpenComp
            )
            HomeFavPatchRows(
                comps = comps,
                favouriteCompIds = favouriteCompIds,
                onOpenComp = onOpenComp
            )
            HomePlayTonightRows(
                cotdTitle = cotd?.title,
                liveCompCount = liveCompCount,
                onOpenTool = onOpenTool
            )
            Text(
                text = "Unofficial companion \u2014 not endorsed by Riot Games. " +
                    "No ads \u00b7 no account \u00b7 works offline once installed. " +
                    "Full legal notice on About.",
                color = WebMuted2,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
            )
            // Legal footer after the last card, inside the scroll
            // column — parity with the website .site-footer.
            RiotLegalFooter()
        }
    }
}

/* ---------- Reborn home sections (22 Dec 2026) ----------
   Native parity with the Reborn website home: patch stamp, Comp of
   the Day hero, top-comp rows, favourites patch-diff rows and Play
   Tonight rows. Same pick rule as the site (deterministic by day,
   from the S/A comps with real stats) and the same item-role rule
   (carry + frontmost tank holders). No data is invented: a section
   with nothing true to show is not rendered. */

private fun homeCompOfTheDay(comps: List<MetaComp>): MetaComp? {
    val pool = comps.filter { it.hasRealStats }
    val list = (pool.filter { it.tier == TierRank.S } +
        pool.filter { it.tier == TierRank.A }).ifEmpty { pool }
    if (list.isEmpty()) return null
    val day = System.currentTimeMillis() / 86400000L
    return list[(day % list.size).toInt()]
}

private fun homeTierColor(tier: TierRank): Color = when (tier) {
    TierRank.S -> BrushedGold
    TierRank.A -> WebTeal
    TierRank.B -> Color(0xFF60A5FA)
    TierRank.C -> Color(0xFF9AA3B2)
    TierRank.X -> Color(0xFFF472B6)
}

@Composable
private fun HomeTierBox(tier: TierRank, small: Boolean = false) {
    Box(
        modifier = Modifier
            .size(if (small) 38.dp else 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(homeTierColor(tier)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            tier.label,
            color = Color(0xFF0B0F1C),
            fontSize = if (small) 19.sp else 22.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun HomeSectionHead(text: String, color: Color) {
    // Website .rb-sec-head: 800 weight, letter-spacing .8px.
    Text(
        text,
        color = color,
        fontSize = 15.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}

@Composable
private fun HomeRebornBrand() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_tfts_helper_emblem),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "TACTICIAN'S FORGE",
                    color = MistText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp
                )
                Text(
                    "REBORN",
                    color = WebTeal, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp
                )
            }
            Text(
                "Today's game \u2014 not a menu. The best comps right now, on the first screen.",
                color = MutedSlateText, fontSize = 12.5.sp, lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun HomePatchStamp(
    liveCompCount: Int,
    pbeCompCount: Int,
    liveVersionInfo: LiveVersionInfo?,
    totalGames: Long
) {
    val livePatch = liveVersionInfo?.livePatchVersion?.takeIf { it.isNotBlank() } ?: "unknown"
    val pbePatch = liveVersionInfo?.pbePatchVersion?.takeIf { it.isNotBlank() } ?: "unknown"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF101830))
            .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            "PATCH $livePatch \u00b7 LIVE",
            color = WebTeal, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp
        )
        Text(
            "$liveCompCount live comps" +
                (if (totalGames > 0L) " \u00b7 $totalGames games" else "") +
                " \u00b7 PBE $pbePatch \u00b7 $pbeCompCount PBE comps separate",
            color = MutedSlateText, fontSize = 12.5.sp, lineHeight = 16.sp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeCotdCard(
    comp: MetaComp,
    onOpen: () -> Unit,
    onCopyCode: () -> Unit,
    pinned: Boolean = false,
    onTogglePin: () -> Unit = {}
) {
    // Padlocks on home faces (Jordon, 22 Dec 11:11): the COTD roster
    // never passed `locked`, so locked champions showed no badge here
    // while the same faces were badged on the comp page. Same unlock
    // data as everywhere else (guides unlocks, via unlockFor).
    val catalog = rememberNativeCatalog()
    val carry = comp.hexPlacements.firstOrNull { it.isCarry }
        ?: comp.hexPlacements.firstOrNull { it.unitName.equals(comp.carryName, ignoreCase = true) }
    val holders = comp.hexPlacements.filter { it.items.isNotEmpty() }
    val nonCarry = holders.filter { it !== carry }
    val frontRow = nonCarry.minOfOrNull { it.row } ?: 99
    val tanks = if (frontRow <= 1) nonCarry.filter { it.row == frontRow } else emptyList()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF101830))
            .border(2.dp, BrushedGold, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "\u2605 COMP OF THE DAY",
            color = BrushedGold, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.clickable { onOpen() }
        ) {
            HomeTierBox(comp.tier)
            Text(
                comp.title,
                color = MistText, fontSize = 23.sp, lineHeight = 27.sp,
                fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f)
            )
        }
        if (comp.hasRealStats) {
            Text(
                "Avg ${"%.2f".format(comp.avgPlacement)} \u00b7 Top4 ${"%.1f".format(comp.top4Rate)}% \u00b7 Win ${"%.1f".format(comp.winRate)}%" +
                    (if (comp.playstyle.isNotBlank()) " \u00b7 ${comp.playstyle}" else "") +
                    " \u00b7 same pick all day",
                color = Color(0xFF4ADE80), fontSize = 14.sp, fontWeight = FontWeight.SemiBold
            )
        }
        // Website COTD roster is a faces row (compRosterHtml), not a
        // text list — same ChampionFace the comp cards use, carry
        // badged, cost-colour borders.
        val rosterFaces = if (comp.hexPlacements.isNotEmpty()) {
            comp.hexPlacements.take(9).map { p ->
                Triple(
                    p.unitName, p.cost,
                    p.isCarry || p.unitName.equals(comp.carryName, ignoreCase = true)
                )
            }
        } else {
            comp.coreUnits.take(9).map { unit ->
                Triple(
                    unit, resolveCompUnitCost(unit, comp),
                    unit.equals(comp.carryName, ignoreCase = true)
                )
            }
        }
        if (rosterFaces.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                rosterFaces.forEach { (unit, cost, isCarry) ->
                    ChampionFace(
                        name = unit,
                        cost = cost,
                        environment = comp.environment,
                        size = 34.dp,
                        carry = isCarry,
                        locked = catalog?.unlockFor(unit) != null
                    )
                }
            }
        }
        if (carry != null && carry.items.isNotEmpty()) {
            // Website .rb-line: the label is gold and bold, the rest plain.
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = BrushedGold, fontWeight = FontWeight.Bold)) {
                        append("\u2694 Carry: ")
                    }
                    append("${carry.unitName} \u2014 ${carry.items.joinToString(" / ")}")
                },
                color = MistText, fontSize = 14.sp, lineHeight = 19.sp
            )
        }
        tanks.forEach { tank ->
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = BrushedGold, fontWeight = FontWeight.Bold)) {
                        append("\uD83D\uDEE1 Tank: ")
                    }
                    append("${tank.unitName} \u2014 ${tank.items.joinToString(" / ")}")
                },
                color = MistText, fontSize = 14.sp, lineHeight = 19.sp
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WebTeal)
                .clickable { onCopyCode() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                "\u29c9 COPY COMP CODE",
                color = WebOnTeal, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF101830))
                    .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                    .clickable { onOpen() },
                contentAlignment = Alignment.Center
            ) {
                Text("Open the comp", color = MistText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (pinned) BrushedGold else WebTeal)
                    .clickable { onTogglePin() }
                    .testTag("home_cotd_pin"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (pinned) "\uD83D\uDCCC Pinned" else "\uD83D\uDCCC Pin to Overlay",
                    color = if (pinned) DeepGoldOnPrimary else WebOnTeal,
                    fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun HomeTopCompRows(
    comps: List<MetaComp>,
    patchLabel: String,
    onOpenComp: (String) -> Unit
) {
    // Padlocks on home faces (Jordon, 22 Dec 11:11): same fix as the
    // COTD roster — top-comp row faces never passed `locked`.
    val catalog = rememberNativeCatalog()
    val top = comps.filter { it.hasRealStats }
        .sortedBy { it.avgPlacement }.take(4)
    if (top.isEmpty()) return
    // Website head reads "TOP COMPS — PATCH 19.2" and every row ends
    // with up to 5 champion faces (.rb-row-faces, 34px). The app rows
    // had no faces, which made them look emptier than the site's.
    HomeSectionHead(
        if (patchLabel.isNotBlank()) "TOP COMPS \u2014 PATCH $patchLabel" else "TOP COMPS",
        WebTeal
    )
    top.forEach { comp ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF101830))
                .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                .clickable { onOpenComp(comp.id) }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            HomeTierBox(comp.tier, small = true)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    comp.title,
                    color = MistText, fontSize = 15.5.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Avg ${"%.2f".format(comp.avgPlacement)} \u00b7 Top4 ${"%.1f".format(comp.top4Rate)}% \u00b7 Win ${"%.1f".format(comp.winRate)}%" +
                        (if (comp.playstyle.isNotBlank()) " \u00b7 ${comp.playstyle}" else ""),
                    color = MutedSlateText, fontSize = 12.5.sp, lineHeight = 16.sp
                )
            }
            val rowFaces = if (comp.hexPlacements.isNotEmpty()) {
                comp.hexPlacements.take(5).map { it.unitName to it.cost }
            } else {
                comp.coreUnits.take(5).map { it to resolveCompUnitCost(it, comp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                rowFaces.forEach { (unit, cost) ->
                    ChampionFace(
                        name = unit,
                        cost = cost,
                        environment = comp.environment,
                        size = 34.dp,
                        locked = catalog?.unlockFor(unit) != null
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeFavPatchRows(
    comps: List<MetaComp>,
    favouriteCompIds: Set<String>,
    onOpenComp: (String) -> Unit
) {
    val favs = comps.filter { it.id in favouriteCompIds }.take(3)
    if (favs.isEmpty()) return
    HomeSectionHead("YOUR FORGE \u2014 SAVED COMPS", Color(0xFFF472B6))
    favs.forEach { comp ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF101830))
                .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                .clickable { onOpenComp(comp.id) }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    comp.title,
                    color = MistText, fontSize = 15.5.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Tap to open \u2014 patch changes are listed inside the comp",
                    color = MutedSlateText, fontSize = 12.5.sp, lineHeight = 16.sp
                )
            }
            Text(
                "${comp.tier.label} \u00b7 avg " +
                    (if (comp.hasRealStats) "%.2f".format(comp.avgPlacement) else "\u2014"),
                color = MistText, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun HomePlayTonightRows(
    cotdTitle: String?,
    liveCompCount: Int,
    onOpenTool: (String) -> Unit
) {
    HomeSectionHead("PLAY TONIGHT", WebTeal)
    val rows = listOf(
        Triple(
            "finder",
            "\u00bb\u2002I got\u2026 what do I play?",
            "Tap what you hit \u2014 get the comp + the reason"
        ),
        Triple(
            "daily",
            "\u00bb\u2002Daily game",
            "Six guesses, local streak \u2014 no account, nothing uploaded"
        ),
        Triple(
            "guides",
            "\u00bb\u2002Beginner path + econ trainer",
            "The first TFT path a new player can actually finish"
        )
    )
    rows.forEach { (page, title, sub) ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF101830))
                .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                .clickable { onOpenTool(page) }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(title, color = MistText, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = MutedSlateText, fontSize = 12.5.sp, lineHeight = 16.sp)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF101830))
            .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            "\u00bb\u2002Offline pack ready",
            color = MistText, fontSize = 15.5.sp, fontWeight = FontWeight.Bold
        )
        Text(
            "$liveCompCount comps cached \u00b7 works with no signal" +
                (if (cotdTitle != null) " \u00b7 today: $cotdTitle" else ""),
            color = MutedSlateText, fontSize = 12.5.sp, lineHeight = 16.sp
        )
    }
}

@Composable
private fun HomeHeaderCard(
    championCount: Int,
    liveCompCount: Int,
    pbeCompCount: Int,
    liveVersionInfo: LiveVersionInfo?,
    showCountPill: Boolean
) {
    val setName = liveVersionInfo?.liveSetName?.takeIf { it.isNotBlank() }
    val patch = liveVersionInfo?.livePatchVersion?.takeIf { it.isNotBlank() }
    val subtitle = buildString {
        append("Unofficial companion for Teamfight Tactics")
        if (setName != null) append(" \u00B7 ").append(setName)
        append(" \u00B7 LIVE patch ").append(patch ?: "unknown")
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .drawBehind {
                // Website home-banner gradient: linear 160deg
                // #101A3E -> #0A1128, gold radial top-right,
                // teal radial bottom-left.
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF101A3E), ObsidianVoid),
                        start = Offset(0f, 0f),
                        end = Offset(size.width * 0.35f, size.height)
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(BrushedGold.copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(size.width * 0.88f, -size.height * 0.10f),
                        radius = size.width * 0.55f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(WebTeal.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(-size.width * 0.10f, size.height * 1.15f),
                        radius = size.width * 0.60f
                    )
                )
            }
            .border(1.dp, SlateOutline, RoundedCornerShape(20.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(listOf(BrushedGold, Color(0xFF8A5F04)))
                    )
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_tfts_helper_emblem),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Tactician's Forge",
                    color = MistText,
                    fontSize = 22.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    subtitle,
                    color = MutedSlateText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
            if (showCountPill) {
                // Gold count pill: desktop only on the website
                // (hidden <=899px), so only in wide layouts here.
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(BrushedGold)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        "$championCount champions \u00B7 $liveCompCount live comps \u00B7 $pbeCompCount PBE comps",
                        color = DeepGoldOnPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHero(
    title: String,
    subtitle: String,
    artworkUrl: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    // Exact website hero assets (assets/home/Ahri_0.jpg, Yone_0.jpg
    // 1024x604) via the same invisible data route Browse cards use,
    // so framing matches the website cover/centre crop. The
    // gradient behind keeps the hero intact offline.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(listOf(Color(0xFF101A3E), ObsidianVoid))
            )
            .border(1.dp, SlateOutline, RoundedCornerShape(20.dp))
            .clickable { onClick() }
    ) {
        if (artworkUrl.isNotBlank()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xFF0A1128).copy(alpha = 0.18f),
                        0.52f to Color(0xFF0A1128).copy(alpha = 0.42f),
                        1f to Color(0xFF060918).copy(alpha = 0.88f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp)
        ) {
            Text(
                text = title,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 22.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.5.sp,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.75f),
                        offset = Offset(0f, 2f),
                        blurRadius = 14f
                    )
                )
            )
            Text(
                text = subtitle,
                color = MistText,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun HomeToolTiles(onOpenTool: (String) -> Unit) {
    // 2x2 plain-English tiles (20 Dec 2026). Daily game, tier-list
    // builder and calculators live under Browse/More, as on the website.
    val tiles = listOf(
        Triple("\uD83E\uDDE9 Builder", "Build a board, copy a Team Planner code", "builder"),
        Triple("\u25A6 Browse", "Champions, items, augments, guides", "browse"),
        Triple("\uD83D\uDD13 Unlocks", "Every locked champion's exact quest", "unlocks"),
        Triple("\u25A4 Patch", "Patch notes and what changed", "patches")
    )
    BoxWithConstraints {
    val wideTiles = maxWidth >= 900.dp
    val columns = if (wideTiles) 4 else 2
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tiles.chunked(columns).forEach { rowTiles ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowTiles.forEach { (title, sub, page) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .then(if (wideTiles) Modifier.aspectRatio(1f) else Modifier.fillMaxHeight())
                            .clip(RoundedCornerShape(12.dp))
                            .background(DeepSlate)
                            .border(1.dp, SlateOutline, RoundedCornerShape(12.dp))
                            .clickable { onOpenTool(page) }
                            .heightIn(min = 56.dp)
                            .padding(8.dp)
                    ) {
                        Column {
                            Text(
                                title,
                                color = BrushedGold,
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                sub,
                                color = MutedSlateText,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
                repeat(columns - rowTiles.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
    }
}

// ---------------------------------------------------------------------------
// Shared website-style page pieces for the overlay destinations below.
// ---------------------------------------------------------------------------

@Composable
private fun WebPage(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .background(ObsidianVoid)
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
        content = content
    )
}

@Composable
private fun PageBack(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = WebTeal,
        fontSize = 15.sp,
        modifier = Modifier.clickable { onClick() }.padding(bottom = 6.dp)
    )
}

@Composable
private fun PageH1(text: String) {
    Text(
        text,
        color = MistText,
        fontSize = 21.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
    )
}

@Composable
private fun PageSub(text: String) {
    Text(
        text,
        color = MutedSlateText,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(bottom = 10.dp)
    )
}

@Composable
private fun PageH2(text: String) {
    Text(
        text,
        color = BrushedGold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
    )
}

@Composable
private fun EnvToggle(
    environment: TftEnvironment,
    liveVersionInfo: LiveVersionInfo?,
    onSelectEnvironment: (TftEnvironment) -> Unit
) {
    val livePatch = liveVersionInfo?.livePatchVersion?.takeIf { it.isNotBlank() }
    val pbePatch = liveVersionInfo?.pbePatchVersion?.takeIf { it.isNotBlank() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(DeepSlate)
            .border(1.dp, SlateOutline, RoundedCornerShape(999.dp))
            .padding(bottom = 0.dp)
    ) {
        listOf(
            Triple(TftEnvironment.LIVE, "LIVE" + (livePatch?.let { " \u00B7 $it" } ?: ""), BrushedGold),
            Triple(TftEnvironment.PBE, "PBE" + (pbePatch?.let { " \u00B7 $it" } ?: ""), WebTeal)
        ).forEach { (env, label, accent) ->
            val selected = environment == env
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (selected) accent else Color.Transparent)
                    .clickable { onSelectEnvironment(env) }
                    .padding(vertical = 8.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = when {
                        !selected -> MutedSlateText
                        env == TftEnvironment.LIVE -> DeepGoldOnPrimary
                        else -> WebOnTeal
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
}

private fun tierFillColor(tier: TierRank): Color = when (tier) {
    TierRank.S -> TierSColor
    TierRank.A -> TierAColor
    TierRank.B -> TierBColor
    TierRank.C -> TierCColor
    TierRank.X -> TierXColor
}

private fun tierOnColor(tier: TierRank): Color = when (tier) {
    TierRank.S -> OnTierSColor
    TierRank.A -> OnTierAColor
    TierRank.B -> OnTierBColor
    TierRank.C -> OnTierCColor
    TierRank.X -> OnTierXColor
}

private fun costColor(cost: Int): Color = when (cost) {
    2 -> Cost2Color
    3 -> Cost3Color
    4 -> Cost4Color
    5 -> Cost5Color
    7 -> Cost7Color
    else -> Cost1Color
}

/** Solid website tier pill: 999 radius, dark text, 12sp w700, 3x10. */
@Composable
private fun TierPill(tier: TierRank) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tierFillColor(tier))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            tier.name,
            color = tierOnColor(tier),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun CatalogThumb(
    name: String,
    url: String?,
    size: androidx.compose.ui.unit.Dp,
    radius: androidx.compose.ui.unit.Dp,
    borderColor: Color? = null
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(WebBg2)
            .then(
                if (borderColor != null) {
                    Modifier.border(2.dp, borderColor, RoundedCornerShape(radius))
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.take(2).uppercase(),
            color = MutedSlateText,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun CatalogRow(
    title: String,
    subtitle: String,
    thumbName: String,
    thumbUrl: String?,
    thumbBorder: Color? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DeepSlate)
            .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CatalogThumb(thumbName, thumbUrl, 46.dp, 10.dp, thumbBorder)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = MistText,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    color = MutedSlateText,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else {
            Text("\u203A", color = WebMuted2, fontSize = 18.sp)
        }
    }
}

private fun normalizeNameKey(raw: String): String =
    raw.lowercase().filter { it.isLetterOrDigit() }

// ---------------------------------------------------------------------------
// Champion tier list (website #/tierlist): S/A/B/C/X rows derived from
// the best tier of comp (current environment, core board) each champion
// appears in, plus "Not in a listed comp".
// ---------------------------------------------------------------------------

@Composable
private fun ChampionTierListPage(
    environment: TftEnvironment,
    onSelectEnvironment: (TftEnvironment) -> Unit,
    champions: List<ChampionTierEntry>,
    comps: List<MetaComp>,
    liveVersionInfo: LiveVersionInfo?,
    onBack: () -> Unit,
    onOpenChampions: () -> Unit,
    onOpenComps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tierOrder = listOf(TierRank.S, TierRank.A, TierRank.B, TierRank.C, TierRank.X)
    val bestTierByChampion = remember(comps) {
        val best = mutableMapOf<String, TierRank>()
        comps.filter { !it.id.startsWith("custom_") }.forEach { comp ->
            val names = comp.coreUnits + comp.hexPlacements.map { it.unitName }
            names.forEach { name ->
                val key = normalizeNameKey(name)
                val current = best[key]
                if (current == null || tierOrder.indexOf(comp.tier) < tierOrder.indexOf(current)) {
                    best[key] = comp.tier
                }
            }
        }
        best
    }
    val setName = (if (environment == TftEnvironment.LIVE) {
        liveVersionInfo?.liveSetName
    } else {
        liveVersionInfo?.pbeSetName
    })?.takeIf { it.isNotBlank() } ?: environment.setName

    WebPage(modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PageBack("\u2190 Home", onBack)
            Text("\u00B7", color = MutedSlateText, fontSize = 15.sp)
            PageBack("Champions", onOpenChampions)
            Text("\u00B7", color = MutedSlateText, fontSize = 15.sp)
            PageBack("Comps", onOpenComps)
        }
        PageH1("Champion tier list \u2014 ${environment.label}")
        PageSub(
            "$setName \u00B7 ${environment.label} \u00B7 ${champions.size} champions \u00B7 " +
                "ranked by the best comp tier they appear in"
        )
        EnvToggle(environment, liveVersionInfo, onSelectEnvironment)

        val grouped: List<Pair<TierRank?, List<ChampionTierEntry>>> =
            (tierOrder.map { tier ->
                tier as TierRank? to champions.filter {
                    bestTierByChampion[normalizeNameKey(it.name)] == tier
                }
            } + (null to champions.filter {
                bestTierByChampion[normalizeNameKey(it.name)] == null
            })).map { (tier, list) ->
                tier to list.sortedWith(
                    compareBy<ChampionTierEntry> { it.cost }
                        .thenBy { it.name.lowercase() }
                )
            }.filter { it.second.isNotEmpty() }

        if (champions.isEmpty()) {
            Text(
                "Champion data has not loaded yet.",
                color = MutedSlateText,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 28.dp).fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
        grouped.forEach { (tier, list) ->
            Row(
                modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tier != null) {
                    TierPill(tier)
                } else {
                    Text(
                        "Not in a listed comp",
                        color = MistText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(SlateOutline)
                )
                Text("${list.size}", color = MutedSlateText, fontSize = 13.sp)
            }
            run {
                val screenWidthDp = LocalConfiguration.current.screenWidthDp
                val columns = when {
                    screenWidthDp >= 1100 -> 8
                    screenWidthDp >= 640 -> 6
                    else -> 4
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    list.chunked(columns).forEach { rowChampions ->
                        Row(
                            modifier = Modifier.height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowChampions.forEach { champion ->
                                ChampionTile(
                                    champion = champion,
                                    environment = environment,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onClick = onOpenChampions
                                )
                            }
                            repeat(columns - rowChampions.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        Text(
            "Tiers come from the comps listed for ${environment.label}: a champion takes " +
                "the best tier of any comp whose core board they are on, so switching " +
                "LIVE/PBE can move champions. Champions in no listed comp sit at the bottom.",
            color = MutedSlateText,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 16.dp)
        )
    }
}

@Composable
private fun ChampionTile(
    champion: ChampionTierEntry,
    environment: TftEnvironment,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val catalogRevision = TftAssetIconResolver.catalogRevision
    val faceUrl = remember(champion.name, environment, catalogRevision) {
        TftAssetIconResolver.resolveSquareChampionPortraitUrl(champion.name, environment)
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(DeepSlate)
            .border(1.dp, SlateOutline, RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(WebBg2),
            contentAlignment = Alignment.Center
        ) {
            Text(
                champion.name.take(2).uppercase(),
                color = MutedSlateText,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (!faceUrl.isNullOrBlank()) {
                AsyncImage(
                    model = faceUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(costColor(champion.cost))
            )
        }
        Text(
            champion.name,
            color = MistText,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 7.dp)
        )
        Text(
            "${champion.cost} cost" +
                if (champion.traits.isNotEmpty()) {
                    " \u00B7 " + champion.traits.joinToString(" \u00B7 ")
                } else {
                    ""
                },
            color = MutedSlateText,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 1.dp, bottom = 7.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// Global search (website #/search): one box over champions, items,
// augments and comps (current environment), quick cards when empty.
// Gap vs website: champion/item/augment rows open Browse rather than a
// detail sheet in place — the sheet component lives outside this file.
// ---------------------------------------------------------------------------

@Composable
private fun GlobalSearchPage(
    environment: TftEnvironment,
    champions: List<ChampionTierEntry>,
    items: List<ItemTierEntry>,
    augments: List<AugmentTierEntry>,
    comps: List<MetaComp>,
    liveCompCount: Int,
    pbeCompCount: Int,
    onBack: () -> Unit,
    onOpenComps: () -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenBuilder: () -> Unit,
    onOpenComp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searchType by rememberSaveable { mutableStateOf("all") }
    val q = query.trim().lowercase()
    WebPage(modifier = modifier) {
        PageBack("\u2190 Home", onBack)
        PageH1("Search")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    "Search champions, items, augments, comps\u2026",
                    color = MutedSlateText,
                    fontSize = 15.sp
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = MistText,
                unfocusedTextColor = MistText,
                focusedContainerColor = DeepSlate,
                unfocusedContainerColor = DeepSlate,
                focusedBorderColor = WebTeal,
                unfocusedBorderColor = SlateOutline,
                cursorColor = WebTeal
            ),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            listOf(
                "all" to "All", "champs" to "Champions", "items" to "Items",
                "augs" to "Augments", "comps" to "Comps"
            ).forEach { (type, label) ->
                val selected = searchType == type
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) BrushedGold else DeepSlate)
                        .border(
                            1.dp,
                            if (selected) BrushedGold else SlateOutline,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { searchType = type }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (selected) DeepGoldOnPrimary else MistText,
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1
                    )
                }
            }
        }

        if (q.isEmpty()) {
            val quickCards = listOf(
                Triple(
                    "\u265B Comps",
                    "${liveCompCount + pbeCompCount} meta comps \u00B7 $liveCompCount live \u00B7 $pbeCompCount PBE",
                    onOpenComps
                ),
                Triple(
                    "\u25A6 Champions",
                    "${champions.size} champions, costs and traits",
                    onOpenBrowse
                ),
                Triple(
                    "\u25C6 Items & augments",
                    "${items.size} items \u00B7 ${augments.size} augments",
                    onOpenBrowse
                ),
                Triple(
                    "\uD83E\uDDE9 Team builder",
                    "Build a board, see traits live, copy a Team Planner code",
                    onOpenBuilder
                )
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                quickCards.forEach { (title, sub, action) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(DeepSlate)
                            .border(1.dp, SlateOutline, RoundedCornerShape(16.dp))
                            .clickable { action() }
                            .padding(14.dp)
                    ) {
                        Column {
                            Text(
                                title,
                                color = MistText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                sub,
                                color = MutedSlateText,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }
        } else {
            val matchedChampions = champions.filter {
                it.name.lowercase().contains(q) ||
                    it.traits.any { trait -> trait.lowercase().contains(q) }
            }.take(30)
            val matchedItems = items.filter {
                it.name.lowercase().contains(q) ||
                    it.statsSummary.lowercase().contains(q)
            }.take(30)
            val matchedAugments = augments.filter {
                it.name.lowercase().contains(q) ||
                    it.description.lowercase().contains(q)
            }.take(30)
            val matchedComps = comps.filter { comp ->
                !comp.id.startsWith("custom_") && (
                    comp.title.lowercase().contains(q) ||
                        comp.playstyle.lowercase().contains(q) ||
                        comp.coreUnits.any { it.lowercase().contains(q) } ||
                        comp.traits.any { it.lowercase().contains(q) }
                    )
            }.take(30)

            if (matchedChampions.isEmpty() && matchedItems.isEmpty() &&
                matchedAugments.isEmpty() && matchedComps.isEmpty()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Nothing matches \u201C$query\u201D. Try a champion, item, augment or comp name.",
                        color = MutedSlateText,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(BrushedGold)
                            .clickable { query = "" }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Clear search",
                            color = DeepGoldOnPrimary,
                            fontSize = 15.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (matchedChampions.isNotEmpty() && (searchType == "all" || searchType == "champs")) {
                PageH2("Champions")
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    matchedChampions.forEach { champion ->
                        CatalogRow(
                            title = champion.name,
                            subtitle = "${champion.cost} cost" +
                                if (champion.traits.isNotEmpty()) {
                                    " \u00B7 " + champion.traits.joinToString(" \u00B7 ")
                                } else {
                                    ""
                                },
                            thumbName = champion.name,
                            thumbUrl = TftAssetIconResolver
                                .resolveSquareChampionPortraitUrl(champion.name, environment),
                            thumbBorder = costColor(champion.cost),
                            onClick = onOpenBrowse
                        )
                    }
                }
            }
            if (matchedItems.isNotEmpty() && (searchType == "all" || searchType == "items")) {
                PageH2("Items")
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    matchedItems.forEach { item ->
                        CatalogRow(
                            title = item.name,
                            subtitle = item.statsSummary.lineSequence().firstOrNull().orEmpty(),
                            thumbName = item.name,
                            thumbUrl = TftAssetIconResolver
                                .resolveItemIconUrl(item.name, environment),
                            onClick = onOpenBrowse
                        )
                    }
                }
            }
            if (matchedAugments.isNotEmpty() && (searchType == "all" || searchType == "augs")) {
                PageH2("Augments")
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    matchedAugments.forEach { augment ->
                        CatalogRow(
                            title = augment.name,
                            subtitle = augment.description.take(70),
                            thumbName = augment.name,
                            thumbUrl = TftAssetIconResolver
                                .resolveAugmentIconUrl(augment.name, environment),
                            onClick = onOpenBrowse
                        )
                    }
                }
            }
            if (matchedComps.isNotEmpty() && (searchType == "all" || searchType == "comps")) {
                PageH2("Comps")
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    matchedComps.forEach { comp ->
                        CatalogRow(
                            title = comp.title,
                            subtitle = "${comp.playstyle} \u00B7 ${environment.label}",
                            thumbName = comp.carryName.ifBlank { comp.title },
                            thumbUrl = TftAssetIconResolver.resolveSquareChampionPortraitUrl(
                                comp.carryName, environment
                            ),
                            trailing = { TierPill(comp.tier) },
                            onClick = { onOpenComp(comp.id) }
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// My favourites (website #/favs). The app currently stores favourite
// comps only, so that is the section shown; champion/item/augment
// favourites need storage + star controls in Browse (outside this file).
// ---------------------------------------------------------------------------

@Composable
private fun FavouritesPage(
    favourites: List<FavoriteCompDoc>,
    onBack: () -> Unit,
    onOpenComp: (FavoriteCompDoc) -> Unit,
    onClearLocalData: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }
    WebPage(modifier = modifier) {
        PageBack("\u2190 Home", onBack)
        PageH1("My favourites")
        PageSub("Saved on this device only \u2014 no accounts, nothing leaves your phone.")

        if (favourites.isEmpty()) {
            Text(
                "Nothing saved yet. Tap \u2606 on any champion, item, augment or comp " +
                    "and it will show up here.",
                color = MutedSlateText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 10.dp)
            )
        } else {
            PageH2("Comps")
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                favourites.forEach { favourite ->
                    val envLabel = TftEnvironment.fromRaw(favourite.environment).label
                    CatalogRow(
                        title = favourite.title,
                        subtitle = "${favourite.tier}-tier \u00B7 ${favourite.playstyle} \u00B7 $envLabel",
                        thumbName = favourite.carryName.ifBlank { favourite.title },
                        thumbUrl = TftAssetIconResolver.resolveSquareChampionPortraitUrl(
                            favourite.carryName,
                            TftEnvironment.fromRaw(favourite.environment)
                        ),
                        onClick = { onOpenComp(favourite) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DeepSlate)
                .border(1.dp, SlateOutline, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column {
                Text(
                    "Data on this device",
                    color = MistText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Favourites, preferences and your saved Riot ID are stored only " +
                        "on this device. Clearing removes them all.",
                    color = MutedSlateText,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(DeepSlate)
                        .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                        .clickable { showClearDialog = true }
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Text(
                        "Clear data",
                        color = MistText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = WebBg2,
            titleContentColor = MistText,
            textContentColor = MistText,
            title = { Text("Clear data on this device?") },
            text = {
                Text(
                    "This removes your favourites, preferences and saved Riot ID " +
                        "from this device. It cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    onClearLocalData()
                }) {
                    Text("Clear data", color = BrushedGold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = MutedSlateText)
                }
            }
        )
    }
}
