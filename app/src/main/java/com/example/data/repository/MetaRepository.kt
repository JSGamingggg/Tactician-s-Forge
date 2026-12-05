package com.example.data.repository

import android.content.Context
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.MetaSyncResult
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TraitTierEntry
import com.example.data.network.CommunityDragonTftCatalogFetcher
import com.example.data.network.DDragonApi
import com.example.data.network.MetaTftCatalogStatsFetcher
import com.example.data.network.MetaTftCompsScraper
import com.example.data.network.MobalyticsPbeCompsScraper
import com.example.data.network.RiotApiClientFactory
import com.example.data.network.RiotTftPatchNotesFetcher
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
    @Suppress("UNUSED_PARAMETER")
    private val tftNinjaScraper: TftNinjaCompsScraper = TftNinjaCompsScraper(),
    private val ddragonApi: DDragonApi = RiotApiClientFactory.ddragonApi,
    private val publicClient: OkHttpClient = RiotApiClientFactory.publicOkHttp,
    private val appContext: Context? = null,
    private val cdragonFetcher: CommunityDragonTftCatalogFetcher = CommunityDragonTftCatalogFetcher(publicClient),
    private val riotPatchFetcher: RiotTftPatchNotesFetcher = RiotTftPatchNotesFetcher(publicClient),
    private val metaTftScraper: MetaTftCompsScraper = MetaTftCompsScraper(),
    private val mobalyticsPbeScraper: MobalyticsPbeCompsScraper = MobalyticsPbeCompsScraper(),
    private val metaTftCatalogStatsFetcher: MetaTftCatalogStatsFetcher = MetaTftCatalogStatsFetcher()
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

    fun getTraits(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<TraitTierEntry> =
        when (environment) {
            TftEnvironment.LIVE -> bundle.liveTraits.ifEmpty {
                MetaCatalogSyncHelper.buildSeededTraitsFromChampions(
                    champions = bundle.liveChampions,
                    environment = TftEnvironment.LIVE,
                    traitDescriptions = bundle.liveTraitDescriptions
                )
            }
            TftEnvironment.PBE -> bundle.pbeTraits.ifEmpty {
                MetaCatalogSyncHelper.buildSeededTraitsFromChampions(
                    champions = bundle.pbeChampions,
                    environment = TftEnvironment.PBE,
                    traitDescriptions = bundle.pbeTraitDescriptions
                )
            }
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
     * Fetches LIVE team compositions exclusively from MetaTFT + TFTAcademy (Hybrid),
     * PBE team compositions exclusively from MetaTFT (Data) + Mobalytics (Guides),
     * and LIVE/PBE patch notes from Riot official news + tftips.app,
     * then persists updates offline automatically.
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

            // Shared source of truth: the website's single pipeline
            // (fetch_comps.py) publishes the merged LIVE + PBE catalog at
            // https://js-tft.co.uk/data/set19_comps.json, and BOTH the
            // website and this app read it so both surfaces always show the
            // exact same armies with the exact same stats.
            //
            // Critical invariant:
            // - Updated: replace liveComps & pbeComps completely (dropping
            //   any removed/old comps) and skip per-source comp scrapers.
            // - UpToDate: keep our already-synced shared comps untouched
            //   and skip per-source comp scrapers (prevents 2-minute ticks
            //   from overwriting website armies with divergent scrapes).
            // - Unavailable: fall back to the local hybrid scrapers.
            val hasSyncedSharedComps = currentBundle.liveVersionInfo.source.startsWith("Shared Catalog") &&
                currentBundle.liveComps.any { !it.id.startsWith("custom_") } &&
                currentBundle.pbeComps.any { !it.id.startsWith("custom_") }
            val sharedResult = runCatching {
                SharedCatalogSync.fetchLatest(
                    client = publicClient,
                    context = appContext,
                    livePatchVersion = prevLiveVer,
                    pbePatchVersion = prevPbeVer,
                    minSetNumber = liveSetHint,
                    forceRefetch = forceReplaceComps || !hasSyncedSharedComps
                )
            }.getOrDefault(SharedCatalogFetchResult.Unavailable)

            val sharedUpdated = sharedResult as? SharedCatalogFetchResult.Updated
            val sharedUpToDate = sharedResult is SharedCatalogFetchResult.UpToDate && hasSyncedSharedComps
            val sharedHandledComps = sharedUpdated != null || sharedUpToDate

            // Launch independent scrapes concurrently:
            // Per-source comp scrapers ONLY run when the shared catalog is unavailable.
            val metaTftLiveDeferred = if (!sharedHandledComps) async {
                runCatching {
                    metaTftScraper.fetchLiveComps(
                        livePatchVersion = prevLiveVer,
                        defaultLiveSetNumber = liveSetHint
                    )
                }.getOrNull()
            } else null
            val tftAcademyLiveDeferred = if (!sharedHandledComps) async {
                runCatching {
                    tftAcademyScraper.fetchLiveTeamComps(livePatchVersion = prevLiveVer)
                }.getOrNull()
            } else null
            val metaTftPbeDeferred = if (!sharedHandledComps) async {
                runCatching {
                    metaTftScraper.fetchPbeComps(
                        pbePatchVersion = prevPbeVer,
                        defaultPbeSetNumber = pbeSetHint
                    )
                }.getOrNull()
            } else null
            val mobalyticsPbeDeferred = if (!sharedHandledComps) async {
                runCatching {
                    mobalyticsPbeScraper.fetchPbeComps(
                        pbePatchVersion = prevPbeVer,
                        defaultPbeSetNumber = pbeSetHint
                    )
                }.getOrNull()
            } else null
            val tftipsDeferred = async { runCatching { tftipsScraper.fetchPatchesFromTftips() }.getOrNull() }
            val riotPatchesDeferred = async { runCatching { riotPatchFetcher.fetchOfficialPatchNotes() }.getOrNull() }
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
            val metaTftLiveCatalogStatsDeferred = async {
                runCatching {
                    metaTftCatalogStatsFetcher.fetchCatalogStats(TftEnvironment.LIVE)
                }.getOrNull()
            }
            val metaTftPbeCatalogStatsDeferred = async {
                runCatching {
                    metaTftCatalogStatsFetcher.fetchCatalogStats(TftEnvironment.PBE)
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

            // Phase 1: Immediately merge & publish LIVE (MetaTFT + TFTAcademy) and PBE (MetaTFT + Mobalytics)
            // — or the shared catalog when it arrived (same file the website serves).
            val metaTftLiveResult = metaTftLiveDeferred?.await()
            val tftAcademyLiveResult = tftAcademyLiveDeferred?.await()
            val metaTftPbeResult = metaTftPbeDeferred?.await()
            val mobalyticsPbeResult = mobalyticsPbeDeferred?.await()

            val incomingLiveComps = if (sharedUpdated != null) {
                sharedUpdated.payload.liveComps
            } else if (sharedUpToDate) {
                emptyList()
            } else {
                HybridMetaCompsMerger.mergeLiveHybrid(
                    metaTftLiveComps = metaTftLiveResult?.comps.orEmpty(),
                    tftAcademyLiveComps = tftAcademyLiveResult?.liveComps.orEmpty()
                )
            }
            val incomingPbeComps = if (sharedUpdated != null) {
                sharedUpdated.payload.pbeComps
            } else if (sharedUpToDate) {
                emptyList()
            } else {
                HybridMetaCompsMerger.mergePbeHybrid(
                    metaTftPbeComps = metaTftPbeResult?.comps.orEmpty(),
                    mobalyticsPbeComps = mobalyticsPbeResult?.pbeComps.orEmpty()
                )
            }

            val academyLiveSetNum = tftAcademyLiveResult?.detectedLiveSet?.let {
                Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }
            val phase1LiveSetNumber = listOfNotNull(
                liveSetHint,
                sharedUpdated?.payload?.setNumber,
                metaTftLiveResult?.detectedSet,
                academyLiveSetNum
            ).maxOrNull() ?: liveSetHint
            val phase1PbeSetNumber = listOfNotNull(
                pbeSetHint,
                phase1LiveSetNumber,
                sharedUpdated?.payload?.pbeSetNumber,
                metaTftPbeResult?.detectedSet,
                mobalyticsPbeResult?.detectedPbeSet
            ).maxOrNull() ?: pbeSetHint

            // Preserve user custom comps within the same set; when a brand-new set launches,
            // drop stale old-set comps cleanly so no old-set boards survive.
            val customLiveComps = if (phase1LiveSetNumber == liveSetHint) {
                currentBundle.liveComps.filter { it.id.startsWith("custom_") }
            } else emptyList()
            val customPbeComps = if (phase1PbeSetNumber == pbeSetHint) {
                currentBundle.pbeComps.filter { it.id.startsWith("custom_") }
            } else emptyList()

            val liveCompsArrived = (sharedUpdated != null && sharedUpdated.payload.liveComps.isNotEmpty()) ||
                ((metaTftLiveResult?.fetchedFromNetwork == true || tftAcademyLiveResult?.fetchedFromNetwork == true) &&
                    incomingLiveComps.isNotEmpty())
            val pbeCompsArrived = (sharedUpdated != null && sharedUpdated.payload.pbeComps.isNotEmpty()) ||
                ((metaTftPbeResult?.fetchedFromNetwork == true || mobalyticsPbeResult?.fetchedFromNetwork == true) &&
                    incomingPbeComps.isNotEmpty())

            val phase1LiveComps = TftNinjaCompsScraper.sortCompsTierSDown(
                if (liveCompsArrived) {
                    incomingLiveComps + customLiveComps
                } else if (sharedUpToDate) {
                    currentBundle.liveComps
                } else {
                    currentBundle.liveComps.filter { HybridMetaCompsMerger.isAllowedLiveSource(it) }
                }
            )
            val phase1PbeComps = TftNinjaCompsScraper.sortCompsTierSDown(
                if (pbeCompsArrived) {
                    incomingPbeComps + customPbeComps
                } else if (sharedUpToDate) {
                    currentBundle.pbeComps
                } else {
                    currentBundle.pbeComps.filter { HybridMetaCompsMerger.isAllowedPbeSource(it) }
                }
            )

            val sharedSetNameForLive = sharedUpdated?.payload?.setName
                ?.takeIf { it.isNotBlank() && sharedUpdated.payload.setNumber == phase1LiveSetNumber }
            val phase1LiveSetName = when {
                sharedSetNameForLive != null -> sharedSetNameForLive
                phase1LiveSetNumber == liveSetHint && currentBundle.liveVersionInfo.liveSetName.contains("Set $phase1LiveSetNumber", ignoreCase = true) ->
                    currentBundle.liveVersionInfo.liveSetName
                else -> "Set $phase1LiveSetNumber"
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

            // Phase 2: Complete patch notes (tftips + official Riot TFT news), CommunityDragon live/PBE set catalogs, Data Dragon icons, TFTAcademy catalog tiers, and Team Planner codes
            val tftipsResult = tftipsDeferred.await()
            val riotPatchesResult = riotPatchesDeferred.await()
            val cdragonLive = cdragonLiveDeferred.await()
            val cdragonPbe = cdragonPbeDeferred.await()
            val incomingLivePatchesCombined = mergeIncomingPatchSources(
                primary = tftipsResult?.livePatchRecords.orEmpty(),
                secondary = riotPatchesResult?.livePatchRecords.orEmpty()
            )
            val incomingPbePatchesCombined = tftipsResult?.pbePatchRecords.orEmpty()
            val sharedLivePatch = sharedUpdated?.payload?.livePatch
                ?.takeUnless { it.contains("PBE", ignoreCase = true) }
            val sharedPbePatch = sharedUpdated?.payload?.pbePatch
            val liveVersion = (
                listOfNotNull(
                    incomingLivePatchesCombined.firstOrNull { !it.version.contains("PBE", ignoreCase = true) }?.version,
                    tftipsResult?.livePatchVersion?.takeUnless { it.contains("PBE", ignoreCase = true) },
                    sharedLivePatch
                ).maxByOrNull { RiotTftPatchNotesFetcher.parsePatchSortKey(it) }
                    ?: prevLiveVer.takeUnless { it.contains("PBE", ignoreCase = true) }
                    ?: "19.1"
                ).trim()
            val pbeVersion = listOfNotNull(
                incomingPbePatchesCombined.firstOrNull()?.version,
                tftipsResult?.pbePatchVersion,
                sharedPbePatch
            ).maxByOrNull { RiotTftPatchNotesFetcher.parsePatchSortKey(it) }
                ?: prevPbeVer
            var syncedFromNetwork = sharedHandledComps ||
                tftipsResult?.fetchedFromNetwork == true ||
                riotPatchesResult?.fetchedFromNetwork == true ||
                metaTftLiveResult?.fetchedFromNetwork == true ||
                tftAcademyLiveResult?.fetchedFromNetwork == true ||
                metaTftPbeResult?.fetchedFromNetwork == true ||
                mobalyticsPbeResult?.fetchedFromNetwork == true ||
                cdragonLive?.fetchedFromNetwork == true ||
                cdragonPbe?.fetchedFromNetwork == true

            // Set numbers are strictly monotonic (>= current active set, floor Set 19):
            // when SharedCatalogSync returns UpToDate and per-source scrapers are skipped,
            // a stale CommunityDragon snapshot (e.g. Set 18) must NEVER downgrade Set 19+ back to Set 18.
            val detectedLiveSet = listOfNotNull(
                liveSetHint,
                sharedUpdated?.payload?.setNumber,
                cdragonLive?.setNumber,
                metaTftLiveResult?.detectedSet,
                academyLiveSetNum
            ).maxOrNull() ?: liveSetHint
            val detectedPbeSet = listOfNotNull(
                pbeSetHint,
                detectedLiveSet,
                sharedUpdated?.payload?.pbeSetNumber,
                cdragonPbe?.setNumber,
                metaTftPbeResult?.detectedSet,
                mobalyticsPbeResult?.detectedPbeSet
            ).maxOrNull() ?: pbeSetHint

            // Guard: only merge a CDragon catalog whose set number matches
            // the detected set so a stale set's champions/traits can never leak in.
            val cdragonLiveForMerge = cdragonLive?.takeIf { it.setNumber == detectedLiveSet }
            val cdragonPbeForMerge = cdragonPbe?.takeIf { it.setNumber == detectedPbeSet }

            val liveSetName = when {
                cdragonLiveForMerge != null && cdragonLiveForMerge.setName.isNotBlank() &&
                    !hasMismatchedSetNumberLabel(cdragonLiveForMerge.setName, detectedLiveSet) ->
                    cdragonLiveForMerge.setName
                sharedUpdated != null && sharedUpdated.payload.setNumber == detectedLiveSet && sharedUpdated.payload.setName.isNotBlank() ->
                    sharedUpdated.payload.setName
                detectedLiveSet == 19 -> TftEnvironment.LIVE.setName
                else -> "Set $detectedLiveSet"
            }
            val pbeSetName = when {
                cdragonPbeForMerge != null && cdragonPbeForMerge.setName.isNotBlank() &&
                    !hasMismatchedSetNumberLabel(cdragonPbeForMerge.setName, detectedPbeSet) -> {
                    val base = cdragonPbeForMerge.setName
                    if (base.contains("PBE", ignoreCase = true)) base else "$base (PBE)"
                }
                detectedPbeSet == 19 -> TftEnvironment.PBE.setName
                else -> "Set $detectedPbeSet (PBE)"
            }

            val liveSetChanged = detectedLiveSet != liveSetHint
            val pbeSetChanged = detectedPbeSet != pbeSetHint

            if (cdragonLiveForMerge != null && cdragonLiveForMerge.fetchedFromNetwork && !cdragonLiveForMerge.notModified) {
                withContext(Dispatchers.Main.immediate) {
                    TftAssetIconResolver.updateLiveSetCatalog(
                        championIcons = if (liveSetChanged) cdragonLiveForMerge.championIcons else currentBundle.liveChampionIcons + cdragonLiveForMerge.championIcons,
                        championCosts = if (liveSetChanged) cdragonLiveForMerge.championCosts else currentBundle.liveChampionCosts + cdragonLiveForMerge.championCosts,
                        championTraits = if (liveSetChanged) cdragonLiveForMerge.championTraits else currentBundle.liveChampionTraits + cdragonLiveForMerge.championTraits,
                        traitIcons = if (liveSetChanged) cdragonLiveForMerge.traitIcons else currentBundle.liveTraitIcons + cdragonLiveForMerge.traitIcons,
                        itemIcons = if (liveSetChanged) cdragonLiveForMerge.itemIcons else currentBundle.liveItemIcons + cdragonLiveForMerge.itemIcons,
                        augmentIcons = if (liveSetChanged) cdragonLiveForMerge.augmentIcons else currentBundle.liveAugmentIcons + cdragonLiveForMerge.augmentIcons,
                        championAbilities = cdragonLiveForMerge.championAbilities,
                        itemDescriptions = cdragonLiveForMerge.itemDescriptions,
                        itemComponents = cdragonLiveForMerge.itemComponents,
                        augmentDescriptions = cdragonLiveForMerge.augmentDescriptions,
                        traitDescriptions = cdragonLiveForMerge.traitDescriptions
                    )
                }
            }
            if (cdragonPbeForMerge != null && cdragonPbeForMerge.fetchedFromNetwork && !cdragonPbeForMerge.notModified) {
                withContext(Dispatchers.Main.immediate) {
                    TftAssetIconResolver.updatePbeSetCatalog(
                        championIcons = if (pbeSetChanged) cdragonPbeForMerge.championIcons else currentBundle.pbeChampionIcons + cdragonPbeForMerge.championIcons,
                        championCosts = if (pbeSetChanged) cdragonPbeForMerge.championCosts else currentBundle.pbeChampionCosts + cdragonPbeForMerge.championCosts,
                        championTraits = if (pbeSetChanged) cdragonPbeForMerge.championTraits else currentBundle.pbeChampionTraits + cdragonPbeForMerge.championTraits,
                        traitIcons = if (pbeSetChanged) cdragonPbeForMerge.traitIcons else currentBundle.pbeTraitIcons + cdragonPbeForMerge.traitIcons,
                        itemIcons = if (pbeSetChanged) cdragonPbeForMerge.itemIcons else currentBundle.pbeItemIcons + cdragonPbeForMerge.itemIcons,
                        augmentIcons = if (pbeSetChanged) cdragonPbeForMerge.augmentIcons else currentBundle.pbeAugmentIcons + cdragonPbeForMerge.augmentIcons,
                        championAbilities = cdragonPbeForMerge.championAbilities,
                        itemDescriptions = cdragonPbeForMerge.itemDescriptions,
                        itemComponents = cdragonPbeForMerge.itemComponents,
                        augmentDescriptions = cdragonPbeForMerge.augmentDescriptions,
                        traitDescriptions = cdragonPbeForMerge.traitDescriptions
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

            val tftAcademyCatalog = if (detectedLiveSet != liveSetHint) {
                runCatching {
                    tftAcademyScraper.fetchLiveItemsAndAugmentsTierlist(setNumber = detectedLiveSet)
                }.getOrNull() ?: tftAcademyCatalogDeferred.await()
            } else {
                tftAcademyCatalogDeferred.await()
            }
            val tftAcademyPbeCatalog = if (detectedPbeSet != pbeSetHint) {
                runCatching {
                    tftAcademyScraper.fetchLiveItemsAndAugmentsTierlist(setNumber = detectedPbeSet)
                }.getOrNull() ?: tftAcademyPbeCatalogDeferred.await()
            } else {
                tftAcademyPbeCatalogDeferred.await()
            }
            val metaTftLiveCatalogStats = metaTftLiveCatalogStatsDeferred.await()
            val metaTftPbeCatalogStats = metaTftPbeCatalogStatsDeferred.await()
            teamPlannerDeferred?.await()
            if (tftAcademyCatalog?.fetchedFromNetwork == true ||
                tftAcademyPbeCatalog?.fetchedFromNetwork == true ||
                metaTftLiveCatalogStats?.fetchedFromNetwork == true ||
                metaTftPbeCatalogStats?.fetchedFromNetwork == true
            ) {
                syncedFromNetwork = true
            }

            val sourceLabel = if (sharedHandledComps) {
                "Shared Catalog • Patches: Riot & tftips"
            } else if (syncedFromNetwork) {
                "LIVE: MetaTFT + TFTAcademy • PBE: MetaTFT + Mobalytics • Patches: Riot & tftips"
            } else {
                "Offline Cache (MetaTFT, TFTAcademy & Mobalytics)"
            }

            val now = System.currentTimeMillis()
            val mergedLivePatches = pruneOldSetPatches(
                patches = mergePatchLists(
                    incoming = incomingLivePatchesCombined,
                    existing = if (liveSetChanged && incomingLivePatchesCombined.isNotEmpty()) emptyList() else currentBundle.livePatches
                ),
                activeSetNumber = detectedLiveSet
            )
            val mergedPbePatches = pruneOldSetPatches(
                patches = mergePatchLists(
                    incoming = incomingPbePatchesCombined,
                    existing = if (pbeSetChanged && incomingPbePatchesCombined.isNotEmpty()) emptyList() else currentBundle.pbePatches
                ),
                activeSetNumber = detectedPbeSet
            )

            // Refresh patchTag on newly scraped comps so LIVE never shows a PBE patch tag
            val rawLiveComps = phase1LiveComps.map { comp ->
                if (!comp.id.startsWith("custom_") &&
                    (comp.patchTag.contains("PBE", ignoreCase = true) ||
                        (liveCompsArrived && comp.patchTag == prevLiveVer && liveVersion != prevLiveVer))
                ) {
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

            val liveChampRecs = HybridMetaCompsMerger.buildChampionRecommendations(
                comps = resolvedLiveComps,
                metaTftRecs = metaTftLiveResult?.championRecommendations.orEmpty()
            )
            val pbeChampRecs = HybridMetaCompsMerger.buildChampionRecommendations(
                comps = resolvedPbeComps,
                metaTftRecs = metaTftPbeResult?.championRecommendations.orEmpty()
            )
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
                        ninjaChampRecommendations = liveChampRecs,
                        previousSetNumber = liveSetHint,
                        cdragonCatalog = cdragonLiveForMerge,
                        latestPatch = mergedLivePatches.firstOrNull(),
                        existingTraits = currentBundle.liveTraits,
                        ddragonTraitJson = ddragonTraitJson,
                        metaTftCatalogStats = metaTftLiveCatalogStats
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
                        ninjaChampRecommendations = pbeChampRecs,
                        pbeSetNumber = detectedPbeSet,
                        previousPbeSetNumber = pbeSetHint,
                        cdragonCatalog = cdragonPbeForMerge,
                        latestPatch = mergedPbePatches.firstOrNull(),
                        existingTraits = currentBundle.pbeTraits,
                        metaTftCatalogStats = metaTftPbeCatalogStats
                    )
                }
            } else null
            val resolvedLiveCatalog = resolvedLiveCatalogDeferred?.await()
            val resolvedPbeCatalog = resolvedPbeCatalogDeferred?.await()
            val resolvedLiveTraits = resolvedLiveCatalog?.traits?.takeIf { it.isNotEmpty() } ?: currentBundle.liveTraits
            val resolvedPbeChampions = resolvedPbeCatalog?.champions ?: currentBundle.pbeChampions
            val resolvedPbeTraits = resolvedPbeCatalog?.traits?.takeIf { it.isNotEmpty() } ?: currentBundle.pbeTraits
            val resolvedPbeItems = resolvedPbeCatalog?.items ?: currentBundle.pbeItems
            val resolvedPbeAugments = resolvedPbeCatalog?.augments ?: currentBundle.pbeAugments
            val resolvedLiveChampIcons = if (cdragonLiveForMerge != null && cdragonLiveForMerge.championIcons.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLiveForMerge.championIcons else currentBundle.liveChampionIcons + cdragonLiveForMerge.championIcons
            } else currentBundle.liveChampionIcons
            val resolvedLiveTraitIcons = if (cdragonLiveForMerge != null && cdragonLiveForMerge.traitIcons.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLiveForMerge.traitIcons else currentBundle.liveTraitIcons + cdragonLiveForMerge.traitIcons
            } else currentBundle.liveTraitIcons
            val resolvedLiveItemIcons = if (cdragonLiveForMerge != null && cdragonLiveForMerge.itemIcons.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLiveForMerge.itemIcons else currentBundle.liveItemIcons + cdragonLiveForMerge.itemIcons
            } else currentBundle.liveItemIcons
            val resolvedLiveAugmentIcons = if (cdragonLiveForMerge != null && cdragonLiveForMerge.augmentIcons.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLiveForMerge.augmentIcons else currentBundle.liveAugmentIcons + cdragonLiveForMerge.augmentIcons
            } else currentBundle.liveAugmentIcons
            val resolvedLiveChampCosts = if (cdragonLiveForMerge != null && cdragonLiveForMerge.championCosts.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLiveForMerge.championCosts else currentBundle.liveChampionCosts + cdragonLiveForMerge.championCosts
            } else currentBundle.liveChampionCosts
            val resolvedLiveChampTraits = if (cdragonLiveForMerge != null && cdragonLiveForMerge.championTraits.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLiveForMerge.championTraits else currentBundle.liveChampionTraits + cdragonLiveForMerge.championTraits
            } else currentBundle.liveChampionTraits
            val resolvedLiveTraitDescs = if (cdragonLiveForMerge != null && cdragonLiveForMerge.traitDescriptions.isNotEmpty()) {
                if (detectedLiveSet != liveSetHint) cdragonLiveForMerge.traitDescriptions else currentBundle.liveTraitDescriptions + cdragonLiveForMerge.traitDescriptions
            } else currentBundle.liveTraitDescriptions

            val resolvedPbeChampIcons = if (cdragonPbeForMerge != null && cdragonPbeForMerge.championIcons.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbeForMerge.championIcons else currentBundle.pbeChampionIcons + cdragonPbeForMerge.championIcons
            } else currentBundle.pbeChampionIcons
            val resolvedPbeTraitIcons = if (cdragonPbeForMerge != null && cdragonPbeForMerge.traitIcons.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbeForMerge.traitIcons else currentBundle.pbeTraitIcons + cdragonPbeForMerge.traitIcons
            } else currentBundle.pbeTraitIcons
            val resolvedPbeItemIcons = if (cdragonPbeForMerge != null && cdragonPbeForMerge.itemIcons.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbeForMerge.itemIcons else currentBundle.pbeItemIcons + cdragonPbeForMerge.itemIcons
            } else currentBundle.pbeItemIcons
            val resolvedPbeAugmentIcons = if (cdragonPbeForMerge != null && cdragonPbeForMerge.augmentIcons.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbeForMerge.augmentIcons else currentBundle.pbeAugmentIcons + cdragonPbeForMerge.augmentIcons
            } else currentBundle.pbeAugmentIcons
            val resolvedPbeChampCosts = if (cdragonPbeForMerge != null && cdragonPbeForMerge.championCosts.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbeForMerge.championCosts else currentBundle.pbeChampionCosts + cdragonPbeForMerge.championCosts
            } else currentBundle.pbeChampionCosts
            val resolvedPbeChampTraits = if (cdragonPbeForMerge != null && cdragonPbeForMerge.championTraits.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbeForMerge.championTraits else currentBundle.pbeChampionTraits + cdragonPbeForMerge.championTraits
            } else currentBundle.pbeChampionTraits
            val resolvedPbeTraitDescs = if (cdragonPbeForMerge != null && cdragonPbeForMerge.traitDescriptions.isNotEmpty()) {
                if (detectedPbeSet != pbeSetHint) cdragonPbeForMerge.traitDescriptions else currentBundle.pbeTraitDescriptions + cdragonPbeForMerge.traitDescriptions
            } else currentBundle.pbeTraitDescriptions

            val newSignature = TftNinjaCompsScraper.computeCompsSignature(resolvedLiveComps, resolvedPbeComps)
            val compsUpdated = currentBundle.compsSignature.isNotBlank() &&
                newSignature != currentBundle.compsSignature &&
                (resolvedLiveComps.isNotEmpty() || resolvedPbeComps.isNotEmpty())
            val newlyAddedComps = (resolvedLiveComps + resolvedPbeComps).filter { it.id !in existingCompIds }

            val patchesFetchedFromNetwork = tftipsResult?.fetchedFromNetwork == true ||
                riotPatchesResult?.fetchedFromNetwork == true
            val prevTopLive = currentBundle.livePatches.firstOrNull()
            val incomingTopLive = mergedLivePatches.firstOrNull()
            val newLivePatchDetected = patchesFetchedFromNetwork && incomingLivePatchesCombined.isNotEmpty() && (
                !liveVersion.equals(prevLiveVer, ignoreCase = true) ||
                    (incomingTopLive != null &&
                        incomingTopLive.id != prevTopLive?.id &&
                        currentBundle.livePatches.none {
                            it.id == incomingTopLive.id || it.version.equals(incomingTopLive.version, ignoreCase = true)
                        }) ||
                    (incomingTopLive != null &&
                        prevTopLive != null &&
                        incomingTopLive.version.equals(prevTopLive.version, ignoreCase = true) &&
                        incomingTopLive.balanceChanges.size > prevTopLive.balanceChanges.size)
                )

            val prevTopPbe = currentBundle.pbePatches.firstOrNull()
            val incomingTopPbe = mergedPbePatches.firstOrNull()
            val newPbePatchDetected = tftipsResult?.fetchedFromNetwork == true && incomingPbePatchesCombined.isNotEmpty() && (
                !pbeVersion.equals(prevPbeVer, ignoreCase = true) ||
                    (incomingTopPbe != null &&
                        incomingTopPbe.id != prevTopPbe?.id &&
                        currentBundle.pbePatches.none {
                            it.id == incomingTopPbe.id || it.version.equals(incomingTopPbe.version, ignoreCase = true)
                        }) ||
                    (incomingTopPbe != null &&
                        prevTopPbe != null &&
                        incomingTopPbe.version.equals(prevTopPbe.version, ignoreCase = true) &&
                        incomingTopPbe.balanceChanges.size > prevTopPbe.balanceChanges.size)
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
                liveTraits = resolvedLiveTraits,
                liveItems = resolvedLiveCatalog?.items ?: currentBundle.liveItems,
                liveAugments = resolvedLiveCatalog?.augments ?: currentBundle.liveAugments,
                pbeChampions = resolvedPbeChampions,
                pbeTraits = resolvedPbeTraits,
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
                liveTraitDescriptions = resolvedLiveTraitDescs,
                pbeChampionIcons = resolvedPbeChampIcons,
                pbeTraitIcons = resolvedPbeTraitIcons,
                pbeItemIcons = resolvedPbeItemIcons,
                pbeAugmentIcons = resolvedPbeAugmentIcons,
                pbeChampionCosts = resolvedPbeChampCosts,
                pbeChampionTraits = resolvedPbeChampTraits,
                pbeTraitDescriptions = resolvedPbeTraitDescs
            )

            val iconsUpdated = resolvedLiveChampIcons != currentBundle.liveChampionIcons ||
                resolvedLiveTraitIcons != currentBundle.liveTraitIcons ||
                resolvedLiveItemIcons != currentBundle.liveItemIcons ||
                resolvedLiveAugmentIcons != currentBundle.liveAugmentIcons ||
                resolvedPbeChampIcons != currentBundle.pbeChampionIcons ||
                resolvedPbeTraitIcons != currentBundle.pbeTraitIcons ||
                resolvedPbeItemIcons != currentBundle.pbeItemIcons ||
                resolvedPbeAugmentIcons != currentBundle.pbeAugmentIcons ||
                ddragonVersion != currentBundle.ddragonVersion

            val descriptionsOrCatalogUpdated = iconsUpdated ||
                resolvedLiveTraitDescs != currentBundle.liveTraitDescriptions ||
                resolvedPbeTraitDescs != currentBundle.pbeTraitDescriptions ||
                resolvedLiveTraits != currentBundle.liveTraits ||
                resolvedPbeTraits != currentBundle.pbeTraits ||
                (resolvedLiveCatalog != null && (
                    resolvedLiveCatalog.champions != currentBundle.liveChampions ||
                        resolvedLiveCatalog.items != currentBundle.liveItems ||
                        resolvedLiveCatalog.augments != currentBundle.liveAugments
                    )) ||
                resolvedPbeChampions != currentBundle.pbeChampions ||
                resolvedPbeItems != currentBundle.pbeItems ||
                resolvedPbeAugments != currentBundle.pbeAugments

            val dataChanged = compsUpdated ||
                newLivePatchDetected ||
                newPbePatchDetected ||
                liveSetName != currentBundle.liveVersionInfo.liveSetName ||
                pbeSetName != currentBundle.liveVersionInfo.pbeSetName ||
                mergedLivePatches != currentBundle.livePatches ||
                mergedPbePatches != currentBundle.pbePatches ||
                resolvedLiveComps != currentBundle.liveComps ||
                resolvedPbeComps != currentBundle.pbeComps ||
                descriptionsOrCatalogUpdated ||
                !cacheStore.hasPersistedCache() ||
                (now - currentBundle.cachedAtMillis) >= 300_000L

            // Clear Coil's image caches whenever icons or patches change so updated artwork paints immediately
            // (including in-place artwork replacements at unchanged URLs when a new patch or Data Dragon version drops)
            if (syncedFromNetwork && (iconsUpdated || newLivePatchDetected || newPbePatchDetected)) {
                clearCoilImageCaches(clearDisk = newLivePatchDetected || newPbePatchDetected || ddragonVersion != currentBundle.ddragonVersion)
            }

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
                syncedFromNetwork = syncedFromNetwork,
                catalogAssetsUpdated = descriptionsOrCatalogUpdated
            )
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun clearCoilImageCaches(clearDisk: Boolean) {
        val loader = runCatching { appContext?.imageLoader }.getOrNull() ?: return
        runCatching { loader.memoryCache?.clear() }
        if (clearDisk) {
            runCatching { loader.diskCache?.clear() }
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
        if (newComp != null && HybridMetaCompsMerger.isAllowedCompForEnvironment(newComp, newComp.environment)) {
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
                source = "LIVE: MetaTFT + TFTAcademy • PBE: MetaTFT + Mobalytics • Patches: Riot & tftips",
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

    internal fun mergeIncomingPatchSources(
        primary: List<PatchUpdateRecord>,
        secondary: List<PatchUpdateRecord>
    ): List<PatchUpdateRecord> {
        if (secondary.isEmpty()) return sortPatchesNewestFirst(primary)
        if (primary.isEmpty()) return sortPatchesNewestFirst(secondary)
        val mergedByVer = LinkedHashMap<String, PatchUpdateRecord>()
        primary.forEach { rec ->
            val key = "${rec.environment.name}_${RiotTftPatchNotesFetcher.normalizePatchVersionKey(rec.version)}"
            mergedByVer[key] = rec
        }
        secondary.forEach { sec ->
            val key = "${sec.environment.name}_${RiotTftPatchNotesFetcher.normalizePatchVersionKey(sec.version)}"
            val existing = mergedByVer[key]
            if (existing == null) {
                mergedByVer[key] = sec
            } else {
                // Enrich existing patch card with official Riot highlights/changes if richer
                val mergedChanges = if (existing.balanceChanges.size >= sec.balanceChanges.size) {
                    val existingTargets = existing.balanceChanges.map { it.targetName.lowercase() }.toSet()
                    val extraFromRiot = sec.balanceChanges.filter { it.targetName.lowercase() !in existingTargets }
                    existing.balanceChanges + extraFromRiot
                } else {
                    val secTargets = sec.balanceChanges.map { it.targetName.lowercase() }.toSet()
                    val extraFromPrimary = existing.balanceChanges.filter { it.targetName.lowercase() !in secTargets }
                    sec.balanceChanges + extraFromPrimary
                }
                val mergedHighlights = (existing.highlights + sec.highlights).distinct().take(8)
                mergedByVer[key] = existing.copy(
                    releaseDate = if (existing.releaseDate.isBlank() || existing.releaseDate == "Live Release") sec.releaseDate else existing.releaseDate,
                    headline = if (existing.headline.length >= sec.headline.length) existing.headline else sec.headline,
                    highlights = mergedHighlights,
                    balanceChanges = mergedChanges,
                    sourceUrl = sec.sourceUrl.takeIf { it.contains("leagueoflegends.com", ignoreCase = true) }
                        ?: existing.sourceUrl
                )
            }
        }
        return sortPatchesNewestFirst(mergedByVer.values.toList())
    }

    internal fun sortPatchesNewestFirst(patches: List<PatchUpdateRecord>): List<PatchUpdateRecord> {
        return patches.sortedWith(
            compareByDescending<PatchUpdateRecord> { RiotTftPatchNotesFetcher.parsePatchSortKey(it.version) }
                .thenByDescending { it.balanceChanges.size }
        )
    }

    internal fun mergePatchLists(
        incoming: List<PatchUpdateRecord>,
        existing: List<PatchUpdateRecord>
    ): List<PatchUpdateRecord> {
        fun normVersionKey(rec: PatchUpdateRecord): String =
            "${rec.environment.name}_${RiotTftPatchNotesFetcher.normalizePatchVersionKey(rec.version)}"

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
            return sortPatchesNewestFirst(byVersionKey.values.toList())
        }
        incoming.forEach { rec ->
            val verKey = normVersionKey(rec)
            val idKey = rec.id.trim().lowercase()
            if (idKey.isEmpty() || seenIds.add(idKey)) {
                byVersionKey[verKey] = rec
            }
        }
        existing
            .filter {
                it.id.startsWith("tftips_") ||
                    it.id.startsWith("riot_") ||
                    it.sourceUrl.contains("tftips.app", ignoreCase = true) ||
                    it.sourceUrl.contains("leagueoflegends.com", ignoreCase = true)
            }
            .forEach { old ->
                val verKey = normVersionKey(old)
                val idKey = old.id.trim().lowercase()
                if (!byVersionKey.containsKey(verKey) && (idKey.isEmpty() || seenIds.add(idKey))) {
                    byVersionKey[verKey] = old
                }
            }
        return sortPatchesNewestFirst(byVersionKey.values.toList())
    }

    /**
     * Drops patches belonging strictly to older sets once current-set patches
     * are present (e.g., removes 19.x patches once Set 20 patches arrive).
     */
    internal fun pruneOldSetPatches(
        patches: List<PatchUpdateRecord>,
        activeSetNumber: Int
    ): List<PatchUpdateRecord> {
        if (patches.size <= 1) return patches
        val currentSetPatches = patches.filter { rec ->
            val major = Regex("""(\d+)\.\d+""").find(rec.version)?.groupValues?.getOrNull(1)?.toIntOrNull()
            major == null || major >= activeSetNumber
        }
        return if (currentSetPatches.isNotEmpty()) currentSetPatches else patches
    }

    internal fun hasMismatchedSetNumberLabel(setName: String, expectedSetNumber: Int): Boolean {
        val embedded = Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(setName)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return embedded != null && embedded != expectedSetNumber
    }
}
