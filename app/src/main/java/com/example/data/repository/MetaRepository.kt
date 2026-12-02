package com.example.data.repository

import android.content.Context
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.MetaSyncResult
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.network.CommunityDragonTftCatalogFetcher
import com.example.data.network.DDragonApi
import com.example.data.network.RiotApiClientFactory
import com.example.data.network.TftAcademyCompsScraper
import com.example.data.network.TftNinjaCompsScraper
import com.example.data.network.TftipsPatchScraper
import com.example.data.teamplanner.TftTeamPlannerCodeEncoder
import com.example.ui.components.TftAssetIconResolver
import okhttp3.OkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

object MetaCacheUpdates {
    private val _lastCacheWriteMillis = MutableStateFlow(0L)
    val lastCacheWriteMillis: StateFlow<Long> = _lastCacheWriteMillis.asStateFlow()

    fun notifyUpdated() {
        _lastCacheWriteMillis.update { prev -> maxOf(prev + 1L, System.currentTimeMillis()) }
    }
}

class MetaRepository(
    private val cacheStore: OfflineMetaCacheStore,
    private val tftipsScraper: TftipsPatchScraper = TftipsPatchScraper(),
    private val tftAcademyScraper: TftAcademyCompsScraper = TftAcademyCompsScraper(),
    private val tftNinjaScraper: TftNinjaCompsScraper = TftNinjaCompsScraper(),
    private val ddragonApi: DDragonApi = RiotApiClientFactory.ddragonApi,
    private val publicClient: OkHttpClient = RiotApiClientFactory.publicOkHttp,
    private val appContext: Context? = null,
    private val cdragonFetcher: CommunityDragonTftCatalogFetcher = CommunityDragonTftCatalogFetcher(publicClient)
) {
    constructor(context: Context) : this(
        cacheStore = OfflineMetaCacheStore(context.applicationContext),
        appContext = context.applicationContext
    )

    fun peekOfflineBundle(): OfflineMetaBundle = cacheStore.peekInMemoryOrSeed()

    suspend fun loadOfflineBundleAsync(): OfflineMetaBundle = cacheStore.readOrSeedBundleAsync()

    fun loadOfflineBundle(): OfflineMetaBundle = cacheStore.readOrSeedBundle()

    fun getComps(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<MetaComp> {
        val list = when (environment) {
            TftEnvironment.LIVE -> bundle.liveComps
            TftEnvironment.PBE -> bundle.pbeComps
        }
        return if (isSortedTierSDown(list)) list else TftNinjaCompsScraper.sortCompsTierSDown(list)
    }

    private fun isSortedTierSDown(comps: List<MetaComp>): Boolean {
        if (comps.size <= 1) return true
        for (i in 1 until comps.size) {
            val prev = comps[i - 1]
            val curr = comps[i]
            val tierCmp = prev.tier.sortOrder.compareTo(curr.tier.sortOrder)
            if (tierCmp > 0) return false
            if (tierCmp == 0) {
                val avgCmp = prev.avgPlacement.compareTo(curr.avgPlacement)
                if (avgCmp > 0) return false
                if (avgCmp == 0) {
                    val top4Cmp = curr.top4Rate.compareTo(prev.top4Rate)
                    if (top4Cmp > 0) return false
                    if (top4Cmp == 0 && prev.title.compareTo(curr.title) > 0) return false
                }
            }
        }
        return true
    }

    fun getChampions(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<ChampionTierEntry> =
        when (environment) {
            TftEnvironment.LIVE -> bundle.liveChampions
            TftEnvironment.PBE -> bundle.pbeChampions
        }

    fun getItems(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<ItemTierEntry> =
        when (environment) {
            TftEnvironment.LIVE -> bundle.liveItems
            TftEnvironment.PBE -> bundle.pbeItems
        }

    fun getAugments(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<AugmentTierEntry> =
        when (environment) {
            TftEnvironment.LIVE -> bundle.liveAugments
            TftEnvironment.PBE -> bundle.pbeAugments
        }

    fun getPatches(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<PatchUpdateRecord> =
        when (environment) {
            TftEnvironment.LIVE -> bundle.livePatches
            TftEnvironment.PBE -> bundle.pbePatches
        }

    /**
     * Fetches LIVE & PBE patch updates from https://tftips.app/en/patches,
     * LIVE team compositions exclusively from https://tft.ninja/comps, and
     * PBE team compositions exclusively from https://tft.ninja/comps?e=pbe,
     * then persists updates offline.
     */
    suspend fun refreshAndPersistMeta(forceReplaceComps: Boolean = false): MetaSyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val currentBundle = cacheStore.readOrSeedBundle(skipResolverSync = true)
            val prevLiveVer = currentBundle.liveVersionInfo.livePatchVersion
            val prevPbeVer = currentBundle.liveVersionInfo.pbePatchVersion
            val existingCompIds = (currentBundle.liveComps + currentBundle.pbeComps).map { it.id }.toSet()

            val liveSetHint = Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(currentBundle.liveVersionInfo.liveSetName)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.coerceAtLeast(19)
                ?: 19
            val pbeSetHint = Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(currentBundle.liveVersionInfo.pbeSetName)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.coerceAtLeast(19)
                ?: 19

            // Launch ALL independent scrapes concurrently immediately — never block tft.ninja on tftips/ddragon/cdragon
            val tftNinjaLiveDeferred = async {
                runCatching {
                    tftNinjaScraper.fetchLiveTeamComps(
                        livePatchVersion = prevLiveVer,
                        defaultLiveSetNumber = liveSetHint
                    )
                }.getOrNull()
            }
            val tftNinjaPbeDeferred = async {
                runCatching {
                    tftNinjaScraper.fetchPbeTeamComps(
                        pbePatchVersion = prevPbeVer,
                        defaultPbeSetNumber = pbeSetHint
                    )
                }.getOrNull()
            }
            val tftipsDeferred = async { runCatching { tftipsScraper.fetchPatchesFromTftips() }.getOrNull() }
            val ddragonDeferred = async {
                runCatching { ddragonApi.getVersions() }.getOrNull()
            }
            val cdragonLiveDeferred = async {
                runCatching { cdragonFetcher.fetchSetCatalog(TftEnvironment.LIVE) }.getOrNull()
            }
            val cdragonPbeDeferred = async {
                runCatching { cdragonFetcher.fetchSetCatalog(TftEnvironment.PBE) }.getOrNull()
            }
            val tftAcademyCatalogDeferred = async {
                runCatching {
                    tftAcademyScraper.fetchLiveItemsAndAugmentsTierlist(setNumber = liveSetHint)
                }.getOrNull()
            }
            val tftAcademyPbeCatalogDeferred = async {
                runCatching {
                    tftAcademyScraper.fetchLiveItemsAndAugmentsTierlist(setNumber = pbeSetHint)
                }.getOrNull()
            }
            val teamPlannerDeferred = appContext?.let { ctx ->
                async {
                    runCatching {
                        TftTeamPlannerCodeEncoder.refreshMappingsFromNetwork(
                            context = ctx,
                            client = publicClient,
                            liveSetNumber = liveSetHint,
                            pbeSetNumber = pbeSetHint
                        )
                    }.getOrNull()
                }
            }

            // Phase 1: Immediately replace cached LIVE & PBE compositions from Tier S down as soon as tft.ninja responds
            val tftNinjaLiveResult = tftNinjaLiveDeferred.await()
            val tftNinjaPbeResult = tftNinjaPbeDeferred.await()

            val incomingLiveComps = TftNinjaCompsScraper.sortCompsTierSDown(
                tftNinjaLiveResult?.comps.orEmpty()
                    .filter { it.sourceUrl.contains("tft.ninja", ignoreCase = true) }
            )
            val incomingPbeComps = TftNinjaCompsScraper.sortCompsTierSDown(
                tftNinjaPbeResult?.comps.orEmpty()
                    .filter { it.sourceUrl.contains("tft.ninja", ignoreCase = true) }
            )

            val customLiveComps = currentBundle.liveComps.filter { it.id.startsWith("custom_") }
            val customPbeComps = currentBundle.pbeComps.filter { it.id.startsWith("custom_") }

            val liveCompsArrived = tftNinjaLiveResult?.fetchedFromNetwork == true && incomingLiveComps.isNotEmpty()
            val pbeCompsArrived = tftNinjaPbeResult?.fetchedFromNetwork == true && incomingPbeComps.isNotEmpty()

            val phase1LiveComps = TftNinjaCompsScraper.sortCompsTierSDown(
                if (liveCompsArrived) {
                    incomingLiveComps + customLiveComps
                } else {
                    currentBundle.liveComps.filter {
                        it.sourceUrl.contains("tft.ninja", ignoreCase = true) || it.id.startsWith("custom_")
                    }
                }
            )
            val phase1PbeComps = TftNinjaCompsScraper.sortCompsTierSDown(
                if (pbeCompsArrived) {
                    incomingPbeComps + customPbeComps
                } else {
                    currentBundle.pbeComps.filter {
                        it.sourceUrl.contains("tft.ninja", ignoreCase = true) || it.id.startsWith("custom_")
                    }
                }
            )

            val phase1LiveSetNumber = tftNinjaLiveResult?.detectedSet ?: liveSetHint
            val phase1PbeSetNumber = tftNinjaPbeResult?.detectedSet ?: pbeSetHint
            val phase1LiveSetName = if (phase1LiveSetNumber == liveSetHint && currentBundle.liveVersionInfo.liveSetName.contains("Set $phase1LiveSetNumber", ignoreCase = true)) {
                currentBundle.liveVersionInfo.liveSetName
            } else {
                "Set $phase1LiveSetNumber"
            }
            val phase1PbeSetName = if (phase1PbeSetNumber == pbeSetHint && currentBundle.liveVersionInfo.pbeSetName.contains("Set $phase1PbeSetNumber", ignoreCase = true)) {
                currentBundle.liveVersionInfo.pbeSetName
            } else {
                "Set $phase1PbeSetNumber (PBE)"
            }

            if (liveCompsArrived || pbeCompsArrived) {
                val instantNow = System.currentTimeMillis()
                val instantBundle = currentBundle.copy(
                    cachedAtMillis = instantNow,
                    liveVersionInfo = currentBundle.liveVersionInfo.copy(
                        liveSetName = phase1LiveSetName,
                        pbeSetName = phase1PbeSetName,
                        checkedAtMillis = instantNow
                    ),
                    liveComps = phase1LiveComps,
                    pbeComps = phase1PbeComps,
                    compsSignature = TftNinjaCompsScraper.computeCompsSignature(phase1LiveComps, phase1PbeComps)
                )
                cacheStore.writeBundle(instantBundle)
                MetaCacheUpdates.notifyUpdated()
            }

            // Phase 2: Complete patch notes, CommunityDragon live/PBE set catalogs, Data Dragon icons, TFTAcademy catalog tiers, and Team Planner codes
            val tftipsResult = tftipsDeferred.await()
            val cdragonLive = cdragonLiveDeferred.await()
            val cdragonPbe = cdragonPbeDeferred.await()
            val liveVersion = tftipsResult?.livePatchVersion ?: prevLiveVer
            val pbeVersion = tftipsResult?.pbePatchVersion ?: prevPbeVer
            var syncedFromNetwork = tftipsResult?.fetchedFromNetwork == true ||
                tftNinjaLiveResult?.fetchedFromNetwork == true ||
                tftNinjaPbeResult?.fetchedFromNetwork == true ||
                cdragonLive?.fetchedFromNetwork == true ||
                cdragonPbe?.fetchedFromNetwork == true

            val detectedLiveSet = listOfNotNull(
                cdragonLive?.setNumber,
                tftNinjaLiveResult?.detectedSet
            ).maxOrNull() ?: liveSetHint
            val detectedPbeSet = listOfNotNull(
                cdragonPbe?.setNumber,
                tftNinjaPbeResult?.detectedSet
            ).maxOrNull() ?: pbeSetHint

            val liveSetName = when {
                cdragonLive != null && cdragonLive.setNumber == detectedLiveSet && cdragonLive.setName.isNotBlank() ->
                    cdragonLive.setName
                detectedLiveSet == 19 -> TftEnvironment.LIVE.setName
                else -> "Set $detectedLiveSet"
            }
            val pbeSetName = when {
                cdragonPbe != null && cdragonPbe.setNumber == detectedPbeSet && cdragonPbe.setName.isNotBlank() -> {
                    val base = cdragonPbe.setName
                    if (base.contains("PBE", ignoreCase = true)) base else "$base (PBE)"
                }
                detectedPbeSet == 19 -> TftEnvironment.PBE.setName
                else -> "Set $detectedPbeSet (PBE)"
            }

            if (cdragonLive != null && cdragonLive.fetchedFromNetwork && !cdragonLive.notModified) {
                withContext(Dispatchers.Main.immediate) {
                    TftAssetIconResolver.updateLiveSetCatalog(
                        championIcons = currentBundle.liveChampionIcons + cdragonLive.championIcons,
                        championCosts = currentBundle.liveChampionCosts + cdragonLive.championCosts,
                        championTraits = currentBundle.liveChampionTraits + cdragonLive.championTraits,
                        traitIcons = currentBundle.liveTraitIcons + cdragonLive.traitIcons,
                        itemIcons = currentBundle.liveItemIcons + cdragonLive.itemIcons,
                        augmentIcons = currentBundle.liveAugmentIcons + cdragonLive.augmentIcons,
                        championAbilities = cdragonLive.championAbilities,
                        itemDescriptions = cdragonLive.itemDescriptions,
                        itemComponents = cdragonLive.itemComponents,
                        augmentDescriptions = cdragonLive.augmentDescriptions,
                        traitDescriptions = cdragonLive.traitDescriptions
                    )
                }
            }
            if (cdragonPbe != null && cdragonPbe.fetchedFromNetwork && !cdragonPbe.notModified) {
                withContext(Dispatchers.Main.immediate) {
                    TftAssetIconResolver.updatePbeSetCatalog(
                        championIcons = currentBundle.pbeChampionIcons + cdragonPbe.championIcons,
                        championCosts = currentBundle.pbeChampionCosts + cdragonPbe.championCosts,
                        championTraits = currentBundle.pbeChampionTraits + cdragonPbe.championTraits,
                        traitIcons = currentBundle.pbeTraitIcons + cdragonPbe.traitIcons,
                        itemIcons = currentBundle.pbeItemIcons + cdragonPbe.itemIcons,
                        augmentIcons = currentBundle.pbeAugmentIcons + cdragonPbe.augmentIcons,
                        championAbilities = cdragonPbe.championAbilities,
                        itemDescriptions = cdragonPbe.itemDescriptions,
                        itemComponents = cdragonPbe.itemComponents,
                        augmentDescriptions = cdragonPbe.augmentDescriptions
                    )
                }
            }

            var ddragonVersion = currentBundle.ddragonVersion
            var ddragonChampJson = currentBundle.ddragonChampionJson
            var ddragonItemJson = currentBundle.ddragonItemJson
            var ddragonAugmentJson = currentBundle.ddragonAugmentJson
            var ddragonTraitJson = currentBundle.ddragonTraitJson

            try {
                val ddragonResp = ddragonDeferred.await()
                if (ddragonResp != null && ddragonResp.isSuccessful) {
                    val latestDdragon = ddragonResp.body()?.firstOrNull()
                    if (!latestDdragon.isNullOrBlank()) {
                        syncedFromNetwork = true
                        val versionChanged = latestDdragon != ddragonVersion
                        ddragonVersion = latestDdragon
                        val ddChampDeferred = if (versionChanged || ddragonChampJson.isNullOrBlank()) {
                            async {
                                runCatching {
                                    ddragonApi.getTftChampionsJson(latestDdragon).body()?.string()
                                }.getOrNull()
                            }
                        } else null
                        val ddItemDeferred = if (versionChanged || ddragonItemJson.isNullOrBlank()) {
                            async {
                                runCatching {
                                    ddragonApi.getTftItemsJson(latestDdragon).body()?.string()
                                }.getOrNull()
                            }
                        } else null
                        val ddAugDeferred = if (versionChanged || ddragonAugmentJson.isNullOrBlank()) {
                            async {
                                runCatching {
                                    ddragonApi.getTftAugmentsJson(latestDdragon).body()?.string()
                                }.getOrNull()
                            }
                        } else null
                        val ddTraitDeferred = if (versionChanged || ddragonTraitJson.isNullOrBlank()) {
                            async {
                                runCatching {
                                    ddragonApi.getTftTraitsJson(latestDdragon).body()?.string()
                                }.getOrNull()
                            }
                        } else null
                        ddChampDeferred?.await()?.let { ddragonChampJson = it }
                        ddItemDeferred?.await()?.let { ddragonItemJson = it }
                        ddAugDeferred?.await()?.let { ddragonAugmentJson = it }
                        ddTraitDeferred?.await()?.let { ddragonTraitJson = it }
                        val parsedCatalog = TftAssetIconResolver.parseDdragonCatalogInBackground(
                            version = ddragonVersion,
                            championJson = ddragonChampJson,
                            itemJson = ddragonItemJson,
                            augmentJson = ddragonAugmentJson,
                            traitJson = ddragonTraitJson
                        )
                        withContext(Dispatchers.Main.immediate) {
                            TftAssetIconResolver.applyParsedDdragonCatalog(parsedCatalog)
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep offline cache silently
            }

            val tftAcademyCatalog = tftAcademyCatalogDeferred.await()
            val tftAcademyPbeCatalog = tftAcademyPbeCatalogDeferred.await()
            teamPlannerDeferred?.await()
            if (tftAcademyCatalog?.fetchedFromNetwork == true ||
                tftAcademyPbeCatalog?.fetchedFromNetwork == true
            ) {
                syncedFromNetwork = true
            }

            val sourceLabel = if (syncedFromNetwork) {
                "Patches: tftips.app/en/patches • LIVE: tft.ninja/comps • PBE: tft.ninja/comps?e=pbe"
            } else {
                "Offline Cache (tftips.app & tft.ninja)"
            }

            val now = System.currentTimeMillis()
            val mergedLivePatches = mergePatchLists(
                incoming = tftipsResult?.livePatchRecords.orEmpty(),
                existing = currentBundle.livePatches
            )
            val mergedPbePatches = mergePatchLists(
                incoming = tftipsResult?.pbePatchRecords.orEmpty(),
                existing = currentBundle.pbePatches
            )

            // Refresh patchTag on newly scraped comps if tftips reported a newer live/PBE patch version
            val rawLiveComps = phase1LiveComps.map { comp ->
                if (!comp.id.startsWith("custom_") && liveCompsArrived && comp.patchTag == prevLiveVer && liveVersion != prevLiveVer) {
                    comp.copy(patchTag = liveVersion)
                } else {
                    comp
                }
            }
            val rawPbeComps = phase1PbeComps.map { comp ->
                if (!comp.id.startsWith("custom_") && pbeCompsArrived && comp.patchTag == prevPbeVer && pbeVersion != prevPbeVer) {
                    comp.copy(patchTag = pbeVersion)
                } else {
                    comp
                }
            }
            // Automatically attach verified v02 Riot Team Planner copy codes to LIVE & PBE in parallel
            val resolvedLiveCompsDeferred = async {
                TftNinjaCompsScraper.sortCompsTierSDown(
                    appContext?.let { ctx ->
                        runCatching {
                            TftTeamPlannerCodeEncoder.enrichCompsWithTeamCodes(
                                context = ctx,
                                comps = rawLiveComps,
                                environment = TftEnvironment.LIVE,
                                client = publicClient
                            )
                        }.getOrNull()
                    } ?: rawLiveComps
                )
            }
            val resolvedPbeCompsDeferred = async {
                TftNinjaCompsScraper.sortCompsTierSDown(
                    appContext?.let { ctx ->
                        runCatching {
                            TftTeamPlannerCodeEncoder.enrichCompsWithTeamCodes(
                                context = ctx,
                                comps = rawPbeComps,
                                environment = TftEnvironment.PBE,
                                client = publicClient
                            )
                        }.getOrNull()
                    } ?: rawPbeComps
                )
            }
            val resolvedLiveComps = resolvedLiveCompsDeferred.await()
            val resolvedPbeComps = resolvedPbeCompsDeferred.await()

            val resolvedLiveCatalogDeferred = if (syncedFromNetwork) {
                async {
                    MetaCatalogSyncHelper.refreshLiveCatalog(
                        existingChampions = currentBundle.liveChampions,
                        existingItems = currentBundle.liveItems,
                        existingAugments = currentBundle.liveAugments,
                        liveComps = resolvedLiveComps,
                        liveSetNumber = detectedLiveSet,
                        ddragonChampJson = ddragonChampJson,
                        ddragonItemJson = ddragonItemJson,
                        ddragonAugmentJson = ddragonAugmentJson,
                        academyTiers = tftAcademyCatalog,
                        ninjaChampRecommendations = tftNinjaLiveResult?.championRecommendations.orEmpty(),
                        previousSetNumber = liveSetHint,
                        cdragonCatalog = cdragonLive
                    )
                }
            } else null
            val resolvedPbeCatalogDeferred = if (syncedFromNetwork) {
                async {
                    MetaCatalogSyncHelper.refreshPbeCatalog(
                        existingChampions = currentBundle.pbeChampions,
                        existingItems = currentBundle.pbeItems,
                        existingAugments = currentBundle.pbeAugments,
                        pbeComps = resolvedPbeComps,
                        academyTiers = tftAcademyPbeCatalog,
                        ninjaChampRecommendations = tftNinjaPbeResult?.championRecommendations.orEmpty(),
                        pbeSetNumber = detectedPbeSet,
                        previousPbeSetNumber = pbeSetHint,
                        cdragonCatalog = cdragonPbe
                    )
                }
            } else null
            val resolvedLiveCatalog = resolvedLiveCatalogDeferred?.await()
            val resolvedPbeCatalog = resolvedPbeCatalogDeferred?.await()
            val resolvedPbeChampions = resolvedPbeCatalog?.champions ?: currentBundle.pbeChampions
            val resolvedPbeItems = resolvedPbeCatalog?.items ?: currentBundle.pbeItems
            val resolvedPbeAugments = resolvedPbeCatalog?.augments ?: currentBundle.pbeAugments
            val resolvedLiveChampIcons = if (cdragonLive != null && cdragonLive.championIcons.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLive.championIcons else currentBundle.liveChampionIcons + cdragonLive.championIcons
            } else currentBundle.liveChampionIcons
            val resolvedLiveTraitIcons = if (cdragonLive != null && cdragonLive.traitIcons.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLive.traitIcons else currentBundle.liveTraitIcons + cdragonLive.traitIcons
            } else currentBundle.liveTraitIcons
            val resolvedLiveItemIcons = if (cdragonLive != null && cdragonLive.itemIcons.isNotEmpty()) {
                currentBundle.liveItemIcons + cdragonLive.itemIcons
            } else currentBundle.liveItemIcons
            val resolvedLiveAugmentIcons = if (cdragonLive != null && cdragonLive.augmentIcons.isNotEmpty()) {
                currentBundle.liveAugmentIcons + cdragonLive.augmentIcons
            } else currentBundle.liveAugmentIcons
            val resolvedLiveChampCosts = if (cdragonLive != null && cdragonLive.championCosts.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLive.championCosts else currentBundle.liveChampionCosts + cdragonLive.championCosts
            } else currentBundle.liveChampionCosts
            val resolvedLiveChampTraits = if (cdragonLive != null && cdragonLive.championTraits.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLive.championTraits else currentBundle.liveChampionTraits + cdragonLive.championTraits
            } else currentBundle.liveChampionTraits

            val resolvedPbeChampIcons = if (cdragonPbe != null && cdragonPbe.championIcons.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbe.championIcons else currentBundle.pbeChampionIcons + cdragonPbe.championIcons
            } else currentBundle.pbeChampionIcons
            val resolvedPbeTraitIcons = if (cdragonPbe != null && cdragonPbe.traitIcons.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbe.traitIcons else currentBundle.pbeTraitIcons + cdragonPbe.traitIcons
            } else currentBundle.pbeTraitIcons
            val resolvedPbeItemIcons = if (cdragonPbe != null && cdragonPbe.itemIcons.isNotEmpty()) {
                currentBundle.pbeItemIcons + cdragonPbe.itemIcons
            } else currentBundle.pbeItemIcons
            val resolvedPbeAugmentIcons = if (cdragonPbe != null && cdragonPbe.augmentIcons.isNotEmpty()) {
                currentBundle.pbeAugmentIcons + cdragonPbe.augmentIcons
            } else currentBundle.pbeAugmentIcons
            val resolvedPbeChampCosts = if (cdragonPbe != null && cdragonPbe.championCosts.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbe.championCosts else currentBundle.pbeChampionCosts + cdragonPbe.championCosts
            } else currentBundle.pbeChampionCosts
            val resolvedPbeChampTraits = if (cdragonPbe != null && cdragonPbe.championTraits.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbe.championTraits else currentBundle.pbeChampionTraits + cdragonPbe.championTraits
            } else currentBundle.pbeChampionTraits

            val newSignature = TftNinjaCompsScraper.computeCompsSignature(resolvedLiveComps, resolvedPbeComps)
            val compsUpdated = currentBundle.compsSignature.isNotBlank() &&
                newSignature != currentBundle.compsSignature &&
                (resolvedLiveComps.isNotEmpty() || resolvedPbeComps.isNotEmpty())
            val newlyAddedComps = (resolvedLiveComps + resolvedPbeComps).filter { it.id !in existingCompIds }

            val prevTopLive = currentBundle.livePatches.firstOrNull()
            val incomingTopLive = tftipsResult?.livePatchRecords?.firstOrNull()
            val newLivePatchDetected = tftipsResult?.fetchedFromNetwork == true && (
                !liveVersion.equals(prevLiveVer, ignoreCase = true) ||
                    (incomingTopLive != null &&
                        incomingTopLive.id != prevTopLive?.id &&
                        currentBundle.livePatches.none {
                            it.id == incomingTopLive.id || it.version.equals(incomingTopLive.version, ignoreCase = true)
                        })
                )

            val prevTopPbe = currentBundle.pbePatches.firstOrNull()
            val incomingTopPbe = tftipsResult?.pbePatchRecords?.firstOrNull()
            val newPbePatchDetected = tftipsResult?.fetchedFromNetwork == true && (
                !pbeVersion.equals(prevPbeVer, ignoreCase = true) ||
                    (incomingTopPbe != null &&
                        incomingTopPbe.id != prevTopPbe?.id &&
                        currentBundle.pbePatches.none {
                            it.id == incomingTopPbe.id || it.version.equals(incomingTopPbe.version, ignoreCase = true)
                        })
                )

            val updatedVersionInfo = LiveVersionInfo(
                livePatchVersion = liveVersion,
                pbePatchVersion = pbeVersion,
                source = sourceLabel,
                checkedAtMillis = if (syncedFromNetwork) now else currentBundle.liveVersionInfo.checkedAtMillis,
                liveSetName = liveSetName,
                pbeSetName = pbeSetName
            )

            val updatedBundle = currentBundle.copy(
                cachedAtMillis = if (syncedFromNetwork) now else currentBundle.cachedAtMillis,
                liveVersionInfo = updatedVersionInfo,
                liveComps = resolvedLiveComps,
                pbeComps = resolvedPbeComps,
                liveChampions = resolvedLiveCatalog?.champions ?: currentBundle.liveChampions,
                liveItems = resolvedLiveCatalog?.items ?: currentBundle.liveItems,
                liveAugments = resolvedLiveCatalog?.augments ?: currentBundle.liveAugments,
                pbeChampions = resolvedPbeChampions,
                pbeItems = resolvedPbeItems,
                pbeAugments = resolvedPbeAugments,
                compsSignature = newSignature,
                livePatches = mergedLivePatches,
                pbePatches = mergedPbePatches,
                ddragonVersion = ddragonVersion,
                ddragonChampionJson = ddragonChampJson,
                ddragonItemJson = ddragonItemJson,
                ddragonAugmentJson = ddragonAugmentJson,
                ddragonTraitJson = ddragonTraitJson,
                liveChampionIcons = resolvedLiveChampIcons,
                liveTraitIcons = resolvedLiveTraitIcons,
                liveItemIcons = resolvedLiveItemIcons,
                liveAugmentIcons = resolvedLiveAugmentIcons,
                liveChampionCosts = resolvedLiveChampCosts,
                liveChampionTraits = resolvedLiveChampTraits,
                pbeChampionIcons = resolvedPbeChampIcons,
                pbeTraitIcons = resolvedPbeTraitIcons,
                pbeItemIcons = resolvedPbeItemIcons,
                pbeAugmentIcons = resolvedPbeAugmentIcons,
                pbeChampionCosts = resolvedPbeChampCosts,
                pbeChampionTraits = resolvedPbeChampTraits
            )

            val dataChanged = compsUpdated ||
                newLivePatchDetected ||
                newPbePatchDetected ||
                liveSetName != currentBundle.liveVersionInfo.liveSetName ||
                pbeSetName != currentBundle.liveVersionInfo.pbeSetName ||
                mergedLivePatches != currentBundle.livePatches ||
                mergedPbePatches != currentBundle.pbePatches ||
                ddragonVersion != currentBundle.ddragonVersion ||
                resolvedLiveComps != currentBundle.liveComps ||
                resolvedPbeComps != currentBundle.pbeComps ||
                (resolvedLiveCatalog != null && (
                    resolvedLiveCatalog.champions != currentBundle.liveChampions ||
                        resolvedLiveCatalog.items != currentBundle.liveItems ||
                        resolvedLiveCatalog.augments != currentBundle.liveAugments
                    )) ||
                resolvedPbeChampions != currentBundle.pbeChampions ||
                resolvedPbeItems != currentBundle.pbeItems ||
                resolvedPbeAugments != currentBundle.pbeAugments ||
                !cacheStore.hasPersistedCache() ||
                (now - currentBundle.cachedAtMillis) >= 300_000L

            if (syncedFromNetwork && (dataChanged || forceReplaceComps)) {
                cacheStore.writeBundle(updatedBundle)
                MetaCacheUpdates.notifyUpdated()
            }

            MetaSyncResult(
                versionInfo = updatedVersionInfo,
                cacheStatus = updatedBundle.toCacheStatus(isOfflineFallback = !syncedFromNetwork),
                newLivePatchDetected = newLivePatchDetected,
                newPbePatchDetected = newPbePatchDetected,
                newlyAddedComps = newlyAddedComps,
                compsUpdatedDetected = compsUpdated,
                syncedFromNetwork = syncedFromNetwork
            )
        }
    }

    private companion object {
        val syncMutex = Mutex()
    }

    fun persistIncomingUpdate(
        patchRecord: PatchUpdateRecord? = null,
        newComp: MetaComp? = null
    ) {
        val current = cacheStore.readOrSeedBundle()
        var updatedLivePatches = current.livePatches
        var updatedPbePatches = current.pbePatches
        var updatedLiveComps = current.liveComps
        var updatedPbeComps = current.pbeComps
        var liveVer = current.liveVersionInfo.livePatchVersion
        var pbeVer = current.liveVersionInfo.pbePatchVersion

        if (patchRecord != null) {
            if (patchRecord.environment == TftEnvironment.LIVE) {
                updatedLivePatches = mergePatchLists(listOf(patchRecord), updatedLivePatches)
                liveVer = patchRecord.version
            } else {
                updatedPbePatches = mergePatchLists(listOf(patchRecord), updatedPbePatches)
                pbeVer = patchRecord.version
            }
        }
        if (newComp != null) {
            if (newComp.environment == TftEnvironment.LIVE) {
                updatedLiveComps = TftNinjaCompsScraper.sortCompsTierSDown((listOf(newComp) + updatedLiveComps).distinctBy { it.id })
            } else {
                updatedPbeComps = TftNinjaCompsScraper.sortCompsTierSDown((listOf(newComp) + updatedPbeComps).distinctBy { it.id })
            }
        }

        val now = System.currentTimeMillis()
        val updated = current.copy(
            cachedAtMillis = now,
            liveVersionInfo = current.liveVersionInfo.copy(
                livePatchVersion = liveVer,
                pbePatchVersion = pbeVer,
                source = "Patches: tftips.app/en/patches • LIVE: tft.ninja/comps • PBE: tft.ninja/comps?e=pbe",
                checkedAtMillis = now
            ),
            liveComps = updatedLiveComps,
            pbeComps = updatedPbeComps,
            compsSignature = TftNinjaCompsScraper.computeCompsSignature(updatedLiveComps, updatedPbeComps),
            livePatches = updatedLivePatches,
            pbePatches = updatedPbePatches
        )
        cacheStore.writeBundle(updated)
        MetaCacheUpdates.notifyUpdated()
    }

    private fun mergePatchLists(
        incoming: List<PatchUpdateRecord>,
        existing: List<PatchUpdateRecord>
    ): List<PatchUpdateRecord> {
        fun normVersionKey(rec: PatchUpdateRecord): String =
            "${rec.environment.name}_${rec.version.lowercase().replace(Regex("[^a-z0-9]"), "")}"

        val byVersionKey = LinkedHashMap<String, PatchUpdateRecord>()
        val seenIds = HashSet<String>()
        if (incoming.isEmpty()) {
            existing.forEach { rec ->
                val verKey = normVersionKey(rec)
                val idKey = rec.id.trim().lowercase()
                if (!byVersionKey.containsKey(verKey) && (idKey.isEmpty() || seenIds.add(idKey))) {
                    byVersionKey[verKey] = rec
                }
            }
            return byVersionKey.values.toList()
        }
        incoming.forEach { rec ->
            val verKey = normVersionKey(rec)
            val idKey = rec.id.trim().lowercase()
            if (idKey.isEmpty() || seenIds.add(idKey)) {
                byVersionKey[verKey] = rec
            }
        }
        existing
            .filter { it.id.startsWith("tftips_") || it.sourceUrl.contains("tftips.app", ignoreCase = true) }
            .forEach { old ->
                val verKey = normVersionKey(old)
                val idKey = old.id.trim().lowercase()
                if (!byVersionKey.containsKey(verKey) && (idKey.isEmpty() || seenIds.add(idKey))) {
                    byVersionKey[verKey] = old
                }
            }
        return byVersionKey.values.toList()
    }
}
