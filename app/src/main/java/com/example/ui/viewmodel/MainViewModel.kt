package com.example.ui.viewmodel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.FavoriteCompDoc
import com.example.data.model.HexUnitPlacement
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.OfflineCacheStatus
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.ThemeMode
import com.example.data.model.TierRank
import com.example.data.model.TraitTierEntry
import com.example.data.model.UserPreferencesDoc
import com.example.data.repository.FirestoreUserRepository
import com.example.data.repository.LinkedRiotAccount
import com.example.data.repository.LocalPreferencesStore
import com.example.data.repository.MetaCacheUpdates
import com.example.data.repository.MetaRepository
import com.example.data.repository.OfflineMetaBundle
import com.example.data.repository.SharedCatalogSync
import com.example.notifications.MetaUpdateNotifier
import com.example.ui.components.TftAssetIconResolver
import com.example.notifications.PatchMonitorWorker
import com.example.prefetch.MetaPrefetchScheduler
import com.example.prefetch.PrefetchScope
import com.example.prefetch.PrefetchTelemetryStore
import com.example.data.teamplanner.TftTeamPlannerCodeEncoder
import com.example.update.AppUpdateCoordinator
import com.example.update.AppUpdateUiState
import com.example.update.GitHubReleaseInfo
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.messaging.messaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class EnvironmentSnapshot(
    val environment: TftEnvironment,
    val comps: List<MetaComp>,
    val champions: List<ChampionTierEntry>,
    val traits: List<TraitTierEntry> = emptyList(),
    val items: List<ItemTierEntry>,
    val augments: List<AugmentTierEntry>,
    val patches: List<PatchUpdateRecord>,
    val cacheStatus: OfflineCacheStatus
)

data class WebGuideLink(
    val title: String,
    val url: String
)

// Routes verified against the website router (js-tft.co.uk hash routes).
private val WEB_GUIDE_LINKS = listOf(
    WebGuideLink("Beginner guide", "https://js-tft.co.uk/#/beginner"),
    WebGuideLink("Unlocks guide", "https://js-tft.co.uk/#/unlocks"),
    WebGuideLink("Prismatic Quests", "https://js-tft.co.uk/#/quests"),
    WebGuideLink("Collab explainer", "https://js-tft.co.uk/#/collab"),
    WebGuideLink("Roll calculator & item builder", "https://js-tft.co.uk/#/tools"),
    WebGuideLink("Patch diffs & movers", "https://js-tft.co.uk/#/patches"),
    WebGuideLink("All guides", "https://js-tft.co.uk/#/guides")
)

class MainViewModel(
    private val currentUserId: String?, // null = Guest Mode (local-only, 0 Firestore queries)
    private val metaRepository: MetaRepository,
    private val localStore: LocalPreferencesStore,
    private val firestoreRepo: FirestoreUserRepository,
    autoSyncOnInit: Boolean = true,
    private val autoCheckAppUpdateOnInit: Boolean = true,
    private val appContext: Context? = null
) : ViewModel() {

    internal val autoSyncCompsOnInitEnabled: Boolean = autoSyncOnInit
    internal val autoCheckAppUpdateOnInitEnabled: Boolean = autoCheckAppUpdateOnInit

    private var activeSyncJob: Job? = null
    private var foregroundLiveSyncJob: Job? = null
    private var sharedCatalogJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var envPersistJob: Job? = null
    private var hasUserExplicitlySelectedEnv = false
    private val prefetchedEnvsInSession = mutableSetOf<TftEnvironment>()

    private val initialBundle = metaRepository.peekOfflineBundle()

    private val _selectedEnvironment = MutableStateFlow(TftEnvironment.LIVE)
    val selectedEnvironment: StateFlow<TftEnvironment> = _selectedEnvironment.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.DARK)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _metaBundle = MutableStateFlow(initialBundle)

    private val _liveVersionInfo = MutableStateFlow<LiveVersionInfo?>(initialBundle.liveVersionInfo)
    val liveVersionInfo: StateFlow<LiveVersionInfo?> = _liveVersionInfo.asStateFlow()

    private val _isOfflineFallback = MutableStateFlow(false)
    val offlineCacheStatus: StateFlow<OfflineCacheStatus> =
        combine(
            _selectedEnvironment,
            _metaBundle,
            _isOfflineFallback,
            PrefetchTelemetryStore.status
        ) { env, bundle, offlineFallback, prefetchStatus ->
            bundle.toCacheStatus(isOfflineFallback = offlineFallback, environment = env).copy(
                prefetchedAssetsCount = prefetchStatus.totalReadyCount,
                totalPrefetchAssets = prefetchStatus.totalPlannedCount,
                isPrefetchingAssets = prefetchStatus.isRunning
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = initialBundle.toCacheStatus(environment = TftEnvironment.LIVE)
        )

    private val _isRefreshingVersions = MutableStateFlow(false)
    val isRefreshingVersions: StateFlow<Boolean> = _isRefreshingVersions.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _copiedCompId = MutableStateFlow<String?>(null)
    val copiedCompId: StateFlow<String?> = _copiedCompId.asStateFlow()
    private var copiedCompClearJob: Job? = null

    private val _hasSessionPatchDelta = MutableStateFlow(false)
    private var activeTabKey: String = "meta"

    val appUpdateState: StateFlow<AppUpdateUiState> = AppUpdateCoordinator.uiState

    val preferencesState: StateFlow<UserPreferencesDoc> =
        if (currentUserId.isNullOrBlank()) {
            localStore.preferencesFlow
                .onEach { prefs ->
                    _themeMode.value = ThemeMode.fromRaw(prefs.themeMode)
                    if (!hasUserExplicitlySelectedEnv) {
                        val persistedEnv = TftEnvironment.fromRaw(prefs.selectedEnvironment)
                        if (_selectedEnvironment.value != persistedEnv) {
                            _selectedEnvironment.value = persistedEnv
                            refreshActiveEnvSnapshot()
                        }
                    }
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UserPreferencesDoc()
                )
        } else {
            combine(
                localStore.preferencesFlow,
                firestoreRepo.observePreferences(currentUserId)
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        Log.w(TAG, "Error observing preferences", firestoreError ?: error)
                        emit(null)
                    }
            ) { local, cloud ->
                cloud ?: local
            }
                .onEach { prefs ->
                    _themeMode.value = ThemeMode.fromRaw(prefs.themeMode)
                    if (!hasUserExplicitlySelectedEnv) {
                        val persistedEnv = TftEnvironment.fromRaw(prefs.selectedEnvironment)
                        if (_selectedEnvironment.value != persistedEnv) {
                            _selectedEnvironment.value = persistedEnv
                            refreshActiveEnvSnapshot()
                        }
                    }
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UserPreferencesDoc()
                )
        }

    val favoritesState: StateFlow<UiState<List<FavoriteCompDoc>>> =
        if (currentUserId.isNullOrBlank()) {
            combine(localStore.localFavoritesFlow, _metaBundle) { list, bundle ->
                val reconciled = reconcileFavoritesWithBundle(list, bundle)
                localStore.publishOverlayPinnedComps(reconciled)
                UiState.Success(reconciled) as UiState<List<FavoriteCompDoc>>
            }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        } else {
            combine(firestoreRepo.observeFavorites(currentUserId), _metaBundle) { list, bundle ->
                val reconciled = reconcileFavoritesWithBundle(list, bundle)
                localStore.publishOverlayPinnedComps(reconciled)
                UiState.Success(reconciled) as UiState<List<FavoriteCompDoc>>
            }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing favourites", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to load cloud favourites"))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        }

    /**
     * Linked Riot ID (website profile parity): read from Firebase
     * linkedAccount, saved/displayed only — no Riot API key in the app.
     * Null in guest mode or when nothing is linked.
     */
    val linkedAccountState: StateFlow<LinkedRiotAccount?> =
        if (currentUserId.isNullOrBlank()) {
            MutableStateFlow<LinkedRiotAccount?>(null).asStateFlow()
        } else {
            firestoreRepo.observeLinkedAccount(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing linked account", firestoreError ?: error)
                    emit(null)
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = null
                )
        }

    fun saveLinkedRiotAccount(gameName: String, tagLine: String, region: String) {
        if (currentUserId.isNullOrBlank()) {
            _snackbarMessage.value = "Sign in to link your Riot ID."
            return
        }
        viewModelScope.launch {
            firestoreRepo.saveLinkedAccount(gameName, tagLine, region)
                .onSuccess { _snackbarMessage.value = "Riot ID linked." }
                .onFailure {
                    _snackbarMessage.value = it.localizedMessage ?: "Could not link Riot ID."
                }
        }
    }

    fun removeLinkedRiotAccount() {
        if (currentUserId.isNullOrBlank()) return
        viewModelScope.launch {
            firestoreRepo.removeLinkedAccount()
                .onSuccess { _snackbarMessage.value = "Linked Riot ID removed." }
                .onFailure {
                    _snackbarMessage.value = it.localizedMessage ?: "Could not remove linked Riot ID."
                }
        }
    }

    /** Web guides and tools on js-tft.co.uk, linked out from the app. */
    val webGuideLinks: List<WebGuideLink> = WEB_GUIDE_LINKS

    fun openWebGuide(link: WebGuideLink) {
        val ctx = appContext ?: run {
            _snackbarMessage.value = "Browser unavailable."
            return
        }
        val opened = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened) {
            _snackbarMessage.value = "Unable to open ${link.title} in browser."
        }
    }

    val hasUnreadPatchUpdate: StateFlow<Boolean> = combine(
        _metaBundle,
        preferencesState,
        _hasSessionPatchDelta
    ) { bundle, prefs, sessionDelta ->
        val latestLive = bundle.livePatches.firstOrNull()?.version
            ?.ifBlank { bundle.liveVersionInfo.livePatchVersion }
            ?: bundle.liveVersionInfo.livePatchVersion
        val latestPbe = bundle.pbePatches.firstOrNull()?.version
            ?.ifBlank { bundle.liveVersionInfo.pbePatchVersion }
            ?: bundle.liveVersionInfo.pbePatchVersion
        val liveUnread = latestLive.isNotBlank() &&
            prefs.lastSeenLivePatch.isNotBlank() &&
            !latestLive.equals(prefs.lastSeenLivePatch, ignoreCase = true)
        val pbeUnread = latestPbe.isNotBlank() &&
            prefs.lastSeenPbePatch.isNotBlank() &&
            !latestPbe.equals(prefs.lastSeenPbePatch, ignoreCase = true)
        sessionDelta || liveUnread || pbeUnread
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = false
    )

    val metaComps: StateFlow<List<MetaComp>> = combine(_selectedEnvironment, _metaBundle) { env, bundle ->
        metaRepository.getComps(env, bundle)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = metaRepository.getComps(TftEnvironment.LIVE, initialBundle)
    )

    val championTiers: StateFlow<List<ChampionTierEntry>> = combine(_selectedEnvironment, _metaBundle) { env, bundle ->
        metaRepository.getChampions(env, bundle)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = metaRepository.getChampions(TftEnvironment.LIVE, initialBundle)
    )

    val traitTiers: StateFlow<List<TraitTierEntry>> = combine(_selectedEnvironment, _metaBundle) { env, bundle ->
        metaRepository.getTraits(env, bundle)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = metaRepository.getTraits(TftEnvironment.LIVE, initialBundle)
    )

    val itemTiers: StateFlow<List<ItemTierEntry>> = combine(_selectedEnvironment, _metaBundle) { env, bundle ->
        metaRepository.getItems(env, bundle)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = metaRepository.getItems(TftEnvironment.LIVE, initialBundle)
    )

    val augmentTiers: StateFlow<List<AugmentTierEntry>> = combine(_selectedEnvironment, _metaBundle) { env, bundle ->
        metaRepository.getAugments(env, bundle)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = metaRepository.getAugments(TftEnvironment.LIVE, initialBundle)
    )

    val patchFeed: StateFlow<List<PatchUpdateRecord>> = combine(_selectedEnvironment, _metaBundle) { env, bundle ->
        metaRepository.getPatches(env, bundle)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = metaRepository.getPatches(TftEnvironment.LIVE, initialBundle)
    )

    private fun buildEnvironmentSnapshot(
        env: TftEnvironment = _selectedEnvironment.value,
        bundle: OfflineMetaBundle = _metaBundle.value,
        offlineFallback: Boolean = _isOfflineFallback.value
    ): EnvironmentSnapshot {
        return EnvironmentSnapshot(
            environment = env,
            comps = metaRepository.getComps(env, bundle),
            champions = metaRepository.getChampions(env, bundle),
            traits = metaRepository.getTraits(env, bundle),
            items = metaRepository.getItems(env, bundle),
            augments = metaRepository.getAugments(env, bundle),
            patches = metaRepository.getPatches(env, bundle),
            cacheStatus = bundle.toCacheStatus(isOfflineFallback = offlineFallback, environment = env)
        )
    }

    private fun refreshActiveEnvSnapshot() {
        val next = buildEnvironmentSnapshot()
        if (_activeEnvSnapshot.value != next) {
            _activeEnvSnapshot.value = next
        }
    }

    private val _activeEnvSnapshot = MutableStateFlow(
        buildEnvironmentSnapshot(
            env = TftEnvironment.LIVE,
            bundle = initialBundle,
            offlineFallback = false
        )
    )
    val activeEnvSnapshot: StateFlow<EnvironmentSnapshot> = _activeEnvSnapshot.asStateFlow()

    init {
        viewModelScope.launch {
            combine(_metaBundle, _isOfflineFallback) { bundle, offlineFallback ->
                bundle to offlineFallback
            }.collect { (bundle, offlineFallback) ->
                val next = buildEnvironmentSnapshot(
                    env = _selectedEnvironment.value,
                    bundle = bundle,
                    offlineFallback = offlineFallback
                )
                if (_activeEnvSnapshot.value != next) {
                    _activeEnvSnapshot.value = next
                }
            }
        }
        observeBackgroundCacheUpdates()
        startSharedCatalogListener()
        viewModelScope.launch {
            val loaded = metaRepository.loadOfflineBundleAsync()
            if (_metaBundle.value === initialBundle && loaded != initialBundle) {
                _metaBundle.value = loaded
                _liveVersionInfo.value = loaded.liveVersionInfo
                refreshActiveEnvSnapshot()
            }
            appContext?.let { AppUpdateCoordinator.refreshSettingsSnapshot(it) }
            if (autoSyncOnInit) {
                refreshPatchVersions(
                    notifyIfUpdated = true,
                    onlyNotifyOnChanges = true,
                    triggerPushAlerts = false,
                    forceReplaceComps = true
                )
            }
        }
        if (autoCheckAppUpdateOnInit && appContext != null) {
            checkForAppUpdate(userInitiated = false, dispatchOsNotification = false)
        }
        if (!currentUserId.isNullOrBlank()) {
            migrateLocalFavoritesToCloudIfPresent()
        }
    }

    fun onAppResumed() {
        val ctx = appContext
        if (ctx != null) {
            viewModelScope.launch {
                AppUpdateCoordinator.onResumeHandlePendingInstall(ctx)
            }
        }
        // Auto-check for App Updates when opening/returning to the app (throttled in coordinator);
        // Comp/Catalog Updates auto-check on launch, on resume after 90s, and continuously every 2m while open.
        if (autoCheckAppUpdateOnInit && ctx != null) {
            checkForAppUpdate(userInitiated = false, dispatchOsNotification = false)
        }
        if (autoSyncCompsOnInitEnabled) {
            if (activeSyncJob?.isActive != true) {
                val lastChecked = _liveVersionInfo.value?.checkedAtMillis ?: 0L
                if (System.currentTimeMillis() - lastChecked >= RESUME_COMP_REFRESH_INTERVAL_MS) {
                    refreshPatchVersions(
                        notifyIfUpdated = true,
                        onlyNotifyOnChanges = true,
                        triggerPushAlerts = false,
                        forceReplaceComps = true
                    )
                }
            }
            startForegroundLiveAutoSyncLoop()
            startSharedCatalogListener()
            registerConnectivityRecoveryCallback()
        }
    }

    fun onAppPaused() {
        foregroundLiveSyncJob?.cancel()
        foregroundLiveSyncJob = null
        sharedCatalogJob?.cancel()
        sharedCatalogJob = null
        unregisterConnectivityRecoveryCallback()
    }

    override fun onCleared() {
        onAppPaused()
        super.onCleared()
    }

    private fun registerConnectivityRecoveryCallback() {
        val ctx = appContext ?: return
        if (networkCallback != null) return
        val cm = runCatching {
            ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull() ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                triggerAutoSyncOnConnectivityRegained()
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                if (hasInternet) {
                    triggerAutoSyncOnConnectivityRegained()
                }
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        }
    }

    private fun unregisterConnectivityRecoveryCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        val ctx = appContext ?: return
        runCatching {
            val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(cb)
        }
    }

    private fun triggerAutoSyncOnConnectivityRegained() {
        if (!autoSyncCompsOnInitEnabled || activeSyncJob?.isActive == true) return
        val lastChecked = _liveVersionInfo.value?.checkedAtMillis ?: 0L
        val isStaleOrOffline = _isOfflineFallback.value ||
            (System.currentTimeMillis() - lastChecked >= CONNECTIVITY_RECOVERY_MIN_INTERVAL_MS)
        if (isStaleOrOffline) {
            refreshPatchVersions(
                notifyIfUpdated = true,
                onlyNotifyOnChanges = true,
                triggerPushAlerts = false,
                forceReplaceComps = true
            )
            if (autoCheckAppUpdateOnInit && appContext != null) {
                checkForAppUpdate(userInitiated = false, dispatchOsNotification = false)
            }
        }
    }

    private fun startForegroundLiveAutoSyncLoop() {
        if (foregroundLiveSyncJob?.isActive == true) return
        foregroundLiveSyncJob = viewModelScope.launch {
            var consecutiveOfflineCycles = 0
            while (true) {
                val delayMs = if (consecutiveOfflineCycles > 0) {
                    (FOREGROUND_LIVE_SYNC_INTERVAL_MS * (consecutiveOfflineCycles + 1))
                        .coerceAtMost(FOREGROUND_MAX_BACKOFF_MS)
                } else {
                    FOREGROUND_LIVE_SYNC_INTERVAL_MS
                }
                delay(delayMs)
                if (activeSyncJob?.isActive != true) {
                    refreshPatchVersions(
                        notifyIfUpdated = true,
                        onlyNotifyOnChanges = true,
                        triggerPushAlerts = false,
                        forceReplaceComps = true
                    )
                    activeSyncJob?.join()
                    consecutiveOfflineCycles = if (_isOfflineFallback.value) {
                        (consecutiveOfflineCycles + 1).coerceAtMost(4)
                    } else {
                        0
                    }
                    if (!_isOfflineFallback.value && autoCheckAppUpdateOnInit && appContext != null) {
                        checkForAppUpdate(userInitiated = false, dispatchOsNotification = false)
                    }
                }
            }
        }
    }

    /**
     * Shared-catalog live listener (5 Dec 2026): when the website pipeline
     * publishes a new comps/catalog version to Firestore
     * sharedCatalog/set19, refresh immediately instead of waiting for the
     * 2-minute foreground loop or the 15-minute PatchMonitorWorker. The
     * refresh itself downloads the shared file (same file the website
     * serves) via MetaRepository, so the app and the website always show
     * the same comps. If the listener errors or the document is absent
     * (rules not yet published), the Flow completes and the 2-minute loop
     * + worker stay as the fallback; the listener restarts on resume.
     * No sign-in needed — the document is public-read.
     */
    private fun startSharedCatalogListener() {
        val ctx = appContext ?: return
        if (!autoSyncCompsOnInitEnabled) return
        if (sharedCatalogJob?.isActive == true) return
        sharedCatalogJob = viewModelScope.launch {
            firestoreRepo.observeSharedCatalogVersion()
                .distinctUntilChanged()
                .collect { version ->
                    if (version != null && SharedCatalogSync.isNewerVersion(ctx, version)) {
                        refreshPatchVersions(
                            notifyIfUpdated = true,
                            onlyNotifyOnChanges = true,
                            triggerPushAlerts = false,
                            forceReplaceComps = true
                        )
                    }
                }
        }
    }

    /**
     * Automatically executes the respective maintenance/sync duties whenever the user
     * lands on or switches to any bottom navigation tab (`meta`, `tiers`, `patches`, `about`).
     */
    fun onTabSelected(tabKey: String) {
        activeTabKey = tabKey.lowercase()
        val ctx = appContext
        val lastChecked = _liveVersionInfo.value?.checkedAtMillis ?: 0L
        val isDataStale = _isOfflineFallback.value ||
            (System.currentTimeMillis() - lastChecked >= TAB_SWITCH_STALE_INTERVAL_MS)

        when (activeTabKey) {
            "meta", "tiers" -> {
                if (autoSyncCompsOnInitEnabled && isDataStale && activeSyncJob?.isActive != true) {
                    refreshPatchVersions(
                        notifyIfUpdated = true,
                        onlyNotifyOnChanges = true,
                        triggerPushAlerts = false,
                        forceReplaceComps = true
                    )
                }
            }
            "patches" -> {
                markCurrentPatchesAsRead()
                if (autoSyncCompsOnInitEnabled && isDataStale && activeSyncJob?.isActive != true) {
                    refreshPatchVersions(
                        notifyIfUpdated = true,
                        onlyNotifyOnChanges = true,
                        triggerPushAlerts = false,
                        forceReplaceComps = true
                    )
                }
            }
            "about" -> {
                if (ctx != null) {
                    viewModelScope.launch {
                        AppUpdateCoordinator.refreshSettingsSnapshot(ctx)
                        syncNotificationTopicsAndMonitoring(
                            prefs = preferencesState.value,
                            appUpdateAlertsEnabled = AppUpdateCoordinator.uiState.value.appUpdateAlertsEnabled
                        )
                    }
                    if (autoCheckAppUpdateOnInit) {
                        checkForAppUpdate(userInitiated = false, dispatchOsNotification = false)
                    }
                }
            }
        }
    }

    fun markCurrentPatchesAsRead() {
        _hasSessionPatchDelta.value = false
        val bundle = _metaBundle.value
        val latestLive = bundle.livePatches.firstOrNull()?.version
            ?.ifBlank { bundle.liveVersionInfo.livePatchVersion }
            ?: bundle.liveVersionInfo.livePatchVersion
        val latestPbe = bundle.pbePatches.firstOrNull()?.version
            ?.ifBlank { bundle.liveVersionInfo.pbePatchVersion }
            ?: bundle.liveVersionInfo.pbePatchVersion
        if (latestLive.isBlank() && latestPbe.isBlank()) return
        viewModelScope.launch {
            localStore.updatePreferences(
                lastSeenLivePatch = latestLive.takeIf { it.isNotBlank() },
                lastSeenPbePatch = latestPbe.takeIf { it.isNotBlank() }
            )
            if (!currentUserId.isNullOrBlank()) {
                val p = preferencesState.value
                firestoreRepo.upsertPreferences(
                    themeMode = ThemeMode.fromRaw(p.themeMode),
                    selectedEnvironment = TftEnvironment.fromRaw(p.selectedEnvironment),
                    patchAlertsEnabled = p.patchAlertsEnabled,
                    pbeAlertsEnabled = p.pbeAlertsEnabled,
                    balanceAlertsEnabled = p.balanceAlertsEnabled,
                    trendingAlertsEnabled = p.trendingAlertsEnabled,
                    lastSeenLivePatch = latestLive.ifBlank { p.lastSeenLivePatch },
                    lastSeenPbePatch = latestPbe.ifBlank { p.lastSeenPbePatch }
                )
            }
        }
    }

    private fun reconcileFavoritesWithBundle(
        favorites: List<FavoriteCompDoc>,
        bundle: OfflineMetaBundle
    ): List<FavoriteCompDoc> {
        if (favorites.isEmpty()) return favorites
        val liveById = bundle.liveComps.associateBy { it.id }
        val pbeById = bundle.pbeComps.associateBy { it.id }
        val liveByTitle = bundle.liveComps.associateBy { it.title.lowercase() }
        val pbeByTitle = bundle.pbeComps.associateBy { it.title.lowercase() }
        return favorites.map { fav ->
            val lookupId = fav.compId.ifBlank { fav.id }
            if (lookupId.startsWith("custom_")) return@map fav
            val isPbe = fav.environment.equals(TftEnvironment.PBE.name, ignoreCase = true)
            val matched = if (isPbe) {
                pbeById[lookupId] ?: pbeByTitle[fav.title.lowercase()]
            } else {
                liveById[lookupId] ?: liveByTitle[fav.title.lowercase()]
            } ?: return@map fav
            fav.copy(
                title = matched.title,
                tier = matched.tier.name,
                playstyle = matched.playstyle,
                carryName = matched.carryName,
                coreUnits = matched.coreUnits,
                hexPositions = matched.hexPlacements.map { it.encode() },
                notes = matched.notes.takeIf { it.isNotBlank() } ?: fav.notes
            )
        }
    }

    private fun syncNotificationTopicsAndMonitoring(
        prefs: UserPreferencesDoc,
        appUpdateAlertsEnabled: Boolean? = null
    ) {
        val ctx = appContext ?: return
        runCatching {
            PatchMonitorWorker.schedulePeriodicAndChainedBackgroundChecks(ctx)
        }
        runCatching {
            if (FirebaseApp.getApps(ctx).isNotEmpty()) {
                val messaging = Firebase.messaging
                if (prefs.patchAlertsEnabled || prefs.pbeAlertsEnabled || prefs.balanceAlertsEnabled) {
                    messaging.subscribeToTopic("tft_patches")
                } else {
                    messaging.unsubscribeFromTopic("tft_patches")
                }
                if (prefs.trendingAlertsEnabled) {
                    messaging.subscribeToTopic("tft_trending_comps")
                } else {
                    messaging.unsubscribeFromTopic("tft_trending_comps")
                }
                if (appUpdateAlertsEnabled != null) {
                    if (appUpdateAlertsEnabled) {
                        messaging.subscribeToTopic("tft_app_updates")
                    } else {
                        messaging.unsubscribeFromTopic("tft_app_updates")
                    }
                }
            }
        }
    }

    fun checkForAppUpdate(
        userInitiated: Boolean = true,
        dispatchOsNotification: Boolean = false
    ) {
        val ctx = appContext ?: return
        viewModelScope.launch {
            val outcome = AppUpdateCoordinator.checkForUpdates(
                context = ctx,
                userInitiated = userInitiated,
                showInAppModalOnLaunch = true,
                dispatchOsNotification = dispatchOsNotification
            )
            if (outcome.updateAvailable && outcome.release != null && (userInitiated || outcome.inAppNotificationTriggered)) {
                _snackbarMessage.value = "App update available: ${outcome.release.displayVersionLabel} — tap Update to install in-app."
            } else if (!outcome.updateAvailable && userInitiated) {
                val repo = AppUpdateCoordinator.uiState.value.configuredRepo
                if (repo != null && AppUpdateCoordinator.uiState.value.status !is com.example.update.AppUpdateStatus.Error) {
                    _snackbarMessage.value = "Tactician's Forge is up to date."
                }
            }
        }
    }

    fun saveGithubRepo(rawInput: String) {
        val ctx = appContext ?: return
        viewModelScope.launch {
            val saved = AppUpdateCoordinator.saveGithubRepoSlug(ctx, rawInput)
            if (saved == null) {
                _snackbarMessage.value = "Enter a valid GitHub repo like owner/repo or https://github.com/owner/repo"
            } else {
                _snackbarMessage.value = "Saved update source: github.com/$saved"
                checkForAppUpdate(userInitiated = true)
            }
        }
    }

    fun setAppUpdateAlertsEnabled(enabled: Boolean) {
        val ctx = appContext ?: return
        viewModelScope.launch {
            AppUpdateCoordinator.setAppUpdateAlertsEnabled(ctx, enabled)
            syncNotificationTopicsAndMonitoring(
                prefs = preferencesState.value,
                appUpdateAlertsEnabled = enabled
            )
        }
    }

    fun downloadAndInstallAppUpdate(release: GitHubReleaseInfo) {
        val ctx = appContext ?: return
        viewModelScope.launch {
            val started = AppUpdateCoordinator.downloadAndInstallRelease(ctx, release)
            val status = AppUpdateCoordinator.uiState.value.status
            if (!started && status is com.example.update.AppUpdateStatus.Error) {
                _snackbarMessage.value = status.message
            } else if (status is com.example.update.AppUpdateStatus.ReadyToInstall && status.needsInstallPermission) {
                _snackbarMessage.value = "Allow 'Install unknown apps' for Tactician's Forge, then return to finish installing."
            }
        }
    }

    fun installReadyAppUpdate() {
        val ctx = appContext ?: return
        val ready = AppUpdateCoordinator.uiState.value.status as? com.example.update.AppUpdateStatus.ReadyToInstall
            ?: return
        viewModelScope.launch {
            val ok = AppUpdateCoordinator.launchApkInstaller(ctx, ready.apkFilePath, ready.release)
            if (!ok) {
                val err = (AppUpdateCoordinator.uiState.value.status as? com.example.update.AppUpdateStatus.Error)?.message
                if (!err.isNullOrBlank()) {
                    _snackbarMessage.value = err
                }
            }
        }
    }

    fun openInstallPermissionSettings() {
        val ctx = appContext ?: return
        val opened = AppUpdateCoordinator.openInstallPermissionSettings(ctx)
        if (!opened) {
            _snackbarMessage.value = "Unable to open Android install permission settings."
        }
    }

    fun openAppUpdateDestination(release: GitHubReleaseInfo? = null) {
        val ctx = appContext ?: return
        val opened = AppUpdateCoordinator.openStoreOrReleaseUpdate(ctx, release)
        if (!opened) {
            _snackbarMessage.value = "Unable to open Google Play or browser for this update."
        }
    }

    fun openGitHubReleasePage(release: GitHubReleaseInfo? = null) {
        val ctx = appContext ?: return
        val opened = AppUpdateCoordinator.openGitHubReleaseUpdate(ctx, release)
        if (!opened) {
            _snackbarMessage.value = "Unable to open GitHub Releases in browser."
        }
    }

    fun openPlayStorePage() {
        val ctx = appContext ?: return
        val opened = AppUpdateCoordinator.openPlayStoreUpdate(ctx)
        if (!opened) {
            _snackbarMessage.value = "Unable to open Google Play Store."
        }
    }

    fun clearLocalAppData() {
        viewModelScope.launch {
            localStore.clearAllLocalData()
            _themeMode.value = ThemeMode.DARK
            _snackbarMessage.value = "Cleared local preferences, favourites and overlay settings."
        }
    }

    fun deleteCloudAccountAndData(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = firestoreRepo.deleteAllUserDataAndAccount()
            if (result.isSuccess) {
                localStore.clearAllLocalData()
                _themeMode.value = ThemeMode.DARK
                _snackbarMessage.value = "Account, cloud favourites and linked Riot ID permanently deleted."
                onDeleted()
            } else {
                _snackbarMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Could not delete account. Please sign in again and retry."
            }
        }
    }

    fun openAppUpdateDialog() {
        AppUpdateCoordinator.openPromptModalIfAvailable()
    }

    fun dismissAppUpdateDialog(suppressThisReleaseOnLaunch: Boolean = true) {
        val ctx = appContext ?: return
        viewModelScope.launch {
            AppUpdateCoordinator.dismissPromptModal(ctx, suppressThisReleaseOnLaunch)
        }
    }

    private fun observeBackgroundCacheUpdates() {
        viewModelScope.launch {
            MetaCacheUpdates.lastCacheWriteMillis.collect { ts ->
                if (ts > 0L) {
                    val fresh = metaRepository.peekOfflineBundle()
                    if (fresh !== _metaBundle.value && (fresh.liveComps.isNotEmpty() || fresh.pbeComps.isNotEmpty())) {
                        _metaBundle.value = fresh
                        _liveVersionInfo.value = fresh.liveVersionInfo
                        _isOfflineFallback.value = false
                        refreshActiveEnvSnapshot()
                    } else if (fresh.liveComps.isEmpty() && fresh.pbeComps.isEmpty()) {
                        val loaded = metaRepository.loadOfflineBundleAsync()
                        _metaBundle.value = loaded
                        _liveVersionInfo.value = loaded.liveVersionInfo
                        _isOfflineFallback.value = false
                        refreshActiveEnvSnapshot()
                    }
                }
            }
        }
    }

    private fun migrateLocalFavoritesToCloudIfPresent() {
        viewModelScope.launch {
            val localFavs = runCatching { localStore.localFavoritesFlow.first() }.getOrNull().orEmpty()
            if (localFavs.isEmpty()) return@launch
            localFavs.forEach { doc ->
                val result = firestoreRepo.saveFavoriteComp(doc.toMetaComp(), doc.pinnedToOverlay)
                if (result.isSuccess) {
                    localStore.removeLocalFavorite(doc.compId)
                }
            }
        }
    }

    fun refreshPatchVersions(
        notifyIfUpdated: Boolean = false,
        onlyNotifyOnChanges: Boolean = false,
        triggerPushAlerts: Boolean = false,
        forceReplaceComps: Boolean = notifyIfUpdated && !onlyNotifyOnChanges
    ) {
        if (activeSyncJob?.isActive == true) return
        activeSyncJob = viewModelScope.launch {
            try {
                _isRefreshingVersions.value = true
                val sync = metaRepository.refreshAndPersistMeta(forceReplaceComps = forceReplaceComps)
                val freshBundle = metaRepository.loadOfflineBundleAsync()
                _metaBundle.value = freshBundle
                _liveVersionInfo.value = sync.versionInfo
                _isOfflineFallback.value = sync.cacheStatus.isOfflineFallback
                refreshActiveEnvSnapshot()

                if (triggerPushAlerts && appContext != null) {
                    MetaUpdateNotifier.dispatchNotifications(
                        context = appContext,
                        syncResult = sync,
                        bundle = freshBundle
                    )
                } else if (appContext != null && sync.syncedFromNetwork) {
                    MetaUpdateNotifier.markCurrentSnapshotAsSeen(
                        bundle = freshBundle,
                        prefsStore = localStore
                    )
                }

                if (appContext != null && sync.syncedFromNetwork) {
                    val patchChanged = sync.newLivePatchDetected || sync.newPbePatchDetected
                    val hasDelta = patchChanged ||
                        sync.compsUpdatedDetected ||
                        sync.newlyAddedComps.isNotEmpty() ||
                        sync.catalogAssetsUpdated
                    viewModelScope.launch(Dispatchers.IO) {
                        MetaPrefetchScheduler.enqueuePrefetch(
                            context = appContext,
                            scope = if (patchChanged) PrefetchScope.ALL else if (hasDelta) PrefetchScope.DELTA_SYNC else PrefetchScope.ALL,
                            refreshSnapshot = false,
                            replaceExisting = hasDelta
                        )
                    }
                }

                if (sync.newLivePatchDetected || sync.newPbePatchDetected) {
                    if (activeTabKey == "patches") {
                        markCurrentPatchesAsRead()
                    } else {
                        _hasSessionPatchDelta.value = true
                    }
                }

                if (notifyIfUpdated) {
                    val updates = buildList {
                        if (sync.newLivePatchDetected && sync.versionInfo.livePatchVersion.isNotBlank()) {
                            add("LIVE ${sync.versionInfo.livePatchVersion}")
                        }
                        if (sync.newPbePatchDetected && sync.versionInfo.pbePatchVersion.isNotBlank()) {
                            add("PBE ${sync.versionInfo.pbePatchVersion}")
                        }
                        if (sync.newlyAddedComps.isNotEmpty()) {
                            add("${sync.newlyAddedComps.size} new comp(s)")
                        } else if (sync.compsUpdatedDetected) {
                            add("Comps updated")
                        }
                    }
                    if (updates.isNotEmpty()) {
                        _snackbarMessage.value = "Updated LIVE & PBE meta: ${updates.joinToString(", ")}"
                    } else if (!onlyNotifyOnChanges) {
                        _snackbarMessage.value = if (sync.syncedFromNetwork) {
                            "Replaced LIVE (${freshBundle.liveComps.size}) & PBE (${freshBundle.pbeComps.size}) comps from Tier S down."
                        } else {
                            "Offline mode — using persistent device cache."
                        }
                    }
                }
            } finally {
                _isRefreshingVersions.value = false
            }
        }
    }

    fun setEnvironment(env: TftEnvironment) {
        hasUserExplicitlySelectedEnv = true
        if (_selectedEnvironment.value == env) return
        _selectedEnvironment.value = env
        refreshActiveEnvSnapshot()
        val prefetchContext = appContext?.takeIf { prefetchedEnvsInSession.add(env) }
        envPersistJob?.cancel()
        envPersistJob = viewModelScope.launch(Dispatchers.IO) {
            if (prefetchContext != null) {
                MetaPrefetchScheduler.enqueuePrefetch(
                    context = prefetchContext,
                    scope = if (env == TftEnvironment.PBE) PrefetchScope.PBE else PrefetchScope.LIVE,
                    refreshSnapshot = false,
                    warmMemoryCount = 24,
                    replaceExisting = false
                )
            }
            localStore.updatePreferences(environment = env)
            if (!currentUserId.isNullOrBlank()) {
                val p = preferencesState.value
                firestoreRepo.upsertPreferences(
                    themeMode = ThemeMode.fromRaw(p.themeMode),
                    selectedEnvironment = env,
                    patchAlertsEnabled = p.patchAlertsEnabled,
                    pbeAlertsEnabled = p.pbeAlertsEnabled,
                    balanceAlertsEnabled = p.balanceAlertsEnabled,
                    trendingAlertsEnabled = p.trendingAlertsEnabled,
                    lastSeenLivePatch = p.lastSeenLivePatch,
                    lastSeenPbePatch = p.lastSeenPbePatch
                )
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        viewModelScope.launch {
            localStore.updatePreferences(themeMode = mode)
            if (!currentUserId.isNullOrBlank()) {
                val p = preferencesState.value
                firestoreRepo.upsertPreferences(
                    themeMode = mode,
                    selectedEnvironment = TftEnvironment.fromRaw(p.selectedEnvironment),
                    patchAlertsEnabled = p.patchAlertsEnabled,
                    pbeAlertsEnabled = p.pbeAlertsEnabled,
                    balanceAlertsEnabled = p.balanceAlertsEnabled,
                    trendingAlertsEnabled = p.trendingAlertsEnabled,
                    lastSeenLivePatch = p.lastSeenLivePatch,
                    lastSeenPbePatch = p.lastSeenPbePatch
                )
            }
        }
    }

    fun updateAlertSettings(
        patchAlertsEnabled: Boolean? = null,
        pbeAlertsEnabled: Boolean? = null,
        balanceAlertsEnabled: Boolean? = null,
        trendingAlertsEnabled: Boolean? = null
    ) {
        viewModelScope.launch {
            localStore.updatePreferences(
                patchAlertsEnabled = patchAlertsEnabled,
                pbeAlertsEnabled = pbeAlertsEnabled,
                balanceAlertsEnabled = balanceAlertsEnabled,
                trendingAlertsEnabled = trendingAlertsEnabled
            )
            val updatedPrefs = preferencesState.value.copy(
                patchAlertsEnabled = patchAlertsEnabled ?: preferencesState.value.patchAlertsEnabled,
                pbeAlertsEnabled = pbeAlertsEnabled ?: preferencesState.value.pbeAlertsEnabled,
                balanceAlertsEnabled = balanceAlertsEnabled ?: preferencesState.value.balanceAlertsEnabled,
                trendingAlertsEnabled = trendingAlertsEnabled ?: preferencesState.value.trendingAlertsEnabled
            )
            syncNotificationTopicsAndMonitoring(updatedPrefs)
            if (!currentUserId.isNullOrBlank()) {
                val p = updatedPrefs
                val result = firestoreRepo.upsertPreferences(
                    themeMode = ThemeMode.fromRaw(p.themeMode),
                    selectedEnvironment = TftEnvironment.fromRaw(p.selectedEnvironment),
                    patchAlertsEnabled = p.patchAlertsEnabled,
                    pbeAlertsEnabled = p.pbeAlertsEnabled,
                    balanceAlertsEnabled = p.balanceAlertsEnabled,
                    trendingAlertsEnabled = p.trendingAlertsEnabled,
                    lastSeenLivePatch = p.lastSeenLivePatch,
                    lastSeenPbePatch = p.lastSeenPbePatch
                )
                if (result.isFailure) {
                    _snackbarMessage.value = "Saved locally; cloud sync error: ${result.exceptionOrNull()?.localizedMessage}"
                }
            }
        }
    }

    fun toggleFavorite(comp: MetaComp) {
        val currentFavs = (favoritesState.value as? UiState.Success)?.data.orEmpty()
        val isAlreadyFav = currentFavs.any { it.compId == comp.id || it.id == comp.id }

        viewModelScope.launch {
            if (currentUserId.isNullOrBlank()) {
                if (isAlreadyFav) {
                    localStore.removeLocalFavorite(comp.id)
                    _snackbarMessage.value = "Removed '${comp.title}' from favourites"
                } else {
                    localStore.saveLocalFavorite(
                        FavoriteCompDoc(
                            id = comp.id,
                            userId = "local",
                            compId = comp.id,
                            environment = comp.environment.name,
                            title = comp.title,
                            tier = comp.tier.name,
                            playstyle = comp.playstyle,
                            carryName = comp.carryName,
                            coreUnits = comp.coreUnits,
                            hexPositions = comp.hexPlacements.map { it.encode() },
                            pinnedToOverlay = true,
                            notes = comp.notes.takeIf { it.isNotBlank() }
                        )
                    )
                    _snackbarMessage.value = "Saved '${comp.title}' & pinned to Live Overlay"
                }
            } else {
                val result = if (isAlreadyFav) {
                    firestoreRepo.removeFavorite(comp.id)
                } else {
                    firestoreRepo.saveFavoriteComp(comp, pinnedToOverlay = true)
                }
                result.onSuccess {
                    _snackbarMessage.value = if (isAlreadyFav) {
                        "Removed '${comp.title}' from cloud favourites"
                    } else {
                        "Synced '${comp.title}' & pinned to Live Overlay"
                    }
                }.onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to update favourites"
                }
            }
        }
    }

    fun toggleOverlayPin(compId: String, pinned: Boolean) {
        viewModelScope.launch {
            if (currentUserId.isNullOrBlank()) {
                localStore.setLocalFavoritePinned(compId, pinned)
            } else {
                firestoreRepo.toggleOverlayPin(compId, pinned).onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to update overlay pin"
                }
            }
        }
    }

    fun saveCustomFavorite(
        title: String,
        environment: TftEnvironment,
        tier: TierRank,
        playstyle: String,
        carryName: String,
        unitsCsv: String,
        notes: String
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            _snackbarMessage.value = "Composition name cannot be empty."
            return
        }
        val unitList = unitsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(10)
            .ifEmpty { listOf(carryName.trim().ifBlank { "Carry" }) }

        // Real unit costs from the catalog; 0 = cost not known for
        // that name. Never a flat invented cost for every unit.
        val catalogChampions = when (environment) {
            TftEnvironment.LIVE -> _metaBundle.value.liveChampions
            TftEnvironment.PBE -> _metaBundle.value.pbeChampions
        }
        val placements = unitList.mapIndexed { idx, name ->
            val row = if (idx < unitList.size / 2) 0 else 3
            val col = (idx * 2) % 7
            val realCost = catalogChampions.firstOrNull { it.name.equals(name, ignoreCase = true) }?.cost
                ?: TftAssetIconResolver.getChampionCost(name, environment)
                ?: 0
            HexUnitPlacement(
                unitName = name,
                row = row,
                col = col,
                cost = realCost,
                isCarry = name.equals(carryName.trim(), ignoreCase = true)
            )
        }

        val customComp = MetaComp(
            id = "custom_${environment.name.lowercase()}_${System.currentTimeMillis()}",
            environment = environment,
            title = cleanTitle,
            tier = tier,
            playstyle = playstyle.trim().ifBlank { "Flex" },
            // Honest no-stats state: a custom comp has no games
            // behind it, so no average/top-4/win/pick figures are
            // invented for it (0.0 = no data).
            avgPlacement = 0.0,
            top4Rate = 0.0,
            winRate = 0.0,
            pickRate = 0.0,
            trendDelta = "Custom comp — no stats yet",
            isTrending = false,
            patchTag = if (environment == TftEnvironment.PBE) {
                _liveVersionInfo.value?.pbePatchVersion.orEmpty()
            } else {
                _liveVersionInfo.value?.livePatchVersion.orEmpty()
            },
            carryName = carryName.trim().ifBlank { unitList.first() },
            traits = emptyList(),
            coreUnits = unitList,
            hexPlacements = placements,
            augmentPriorities = emptyList(),
            levelingGuide = notes.trim(),
            notes = listOf(
                "Custom comp — no stats yet.",
                notes.trim()
            ).filter { it.isNotBlank() }.joinToString("\n")
        )

        viewModelScope.launch {
            val resolvedCode = appContext?.let { ctx ->
                runCatching {
                    TftTeamPlannerCodeEncoder.resolveTeamCode(ctx, customComp)
                }.getOrNull()?.takeIf { it.isSuccess }?.code.orEmpty()
            }.orEmpty()
            val enrichedCustomComp = if (resolvedCode.isNotBlank()) {
                customComp.copy(teamPlannerCode = resolvedCode)
            } else {
                customComp
            }
            if (currentUserId.isNullOrBlank()) {
                localStore.saveLocalFavorite(
                    FavoriteCompDoc(
                        id = enrichedCustomComp.id,
                        userId = "local",
                        compId = enrichedCustomComp.id,
                        environment = enrichedCustomComp.environment.name,
                        title = enrichedCustomComp.title,
                        tier = enrichedCustomComp.tier.name,
                        playstyle = enrichedCustomComp.playstyle,
                        carryName = enrichedCustomComp.carryName,
                        coreUnits = enrichedCustomComp.coreUnits,
                        hexPositions = enrichedCustomComp.hexPlacements.map { it.encode() },
                        pinnedToOverlay = true,
                        notes = enrichedCustomComp.notes.takeIf { it.isNotBlank() }
                    )
                )
                _snackbarMessage.value = "Created & pinned '${enrichedCustomComp.title}'"
            } else {
                firestoreRepo.saveFavoriteComp(enrichedCustomComp, pinnedToOverlay = true)
                    .onSuccess { _snackbarMessage.value = "Synced & pinned '${enrichedCustomComp.title}'" }
                    .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to save composition" }
            }
        }
    }

    fun copyCompTeamCode(comp: MetaComp) {
        val ctx = appContext ?: run {
            _snackbarMessage.value = "Clipboard unavailable"
            return
        }
        copiedCompClearJob?.cancel()
        if (comp.teamPlannerCode.isBlank()) {
            _snackbarMessage.value = "Preparing ${comp.environment.label} Team Planner code for ${comp.title}…"
        }
        viewModelScope.launch {
            val result = TftTeamPlannerCodeEncoder.resolveTeamCode(ctx, comp)
            if (result.isSuccess) {
                val copiedOk = withContext(Dispatchers.Main.immediate) {
                    runCatching {
                        val clipboard = ctx.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            ?: return@runCatching false
                        clipboard.setPrimaryClip(ClipData.newPlainText("TFT Team Planner Code", result.code))
                        true
                    }.getOrDefault(false)
                }
                if (copiedOk) {
                    _copiedCompId.value = comp.id
                    val skippedSuffix = if (result.skippedUnits.isNotEmpty()) {
                        " • Skipped: ${result.skippedUnits.joinToString(", ")}"
                    } else {
                        ""
                    }
                    _snackbarMessage.value =
                        "Copied ${comp.environment.label} (${result.setKey}) code • ${result.matchedChampions.size} units$skippedSuffix • Paste in TFT"
                    copiedCompClearJob?.cancel()
                    copiedCompClearJob = viewModelScope.launch {
                        delay(3000L)
                        if (_copiedCompId.value == comp.id) {
                            _copiedCompId.value = null
                        }
                    }
                } else {
                    _copiedCompId.value = null
                    _snackbarMessage.value = "Could not write ${comp.environment.label} code to clipboard"
                }
            } else {
                _copiedCompId.value = null
                _snackbarMessage.value =
                    result.errorMessage ?: "Could not load Riot ${result.setKey} IDs — check connection"
            }
        }
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val TAB_SWITCH_STALE_INTERVAL_MS = 60_000L
        const val CONNECTIVITY_RECOVERY_MIN_INTERVAL_MS = 60_000L
        const val RESUME_COMP_REFRESH_INTERVAL_MS = 90_000L
        const val FOREGROUND_LIVE_SYNC_INTERVAL_MS = 120_000L
        const val FOREGROUND_MAX_BACKOFF_MS = 10L * 60L * 1000L
    }
}
