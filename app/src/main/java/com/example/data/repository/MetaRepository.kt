package com.example.data.repository

import android.content.Context
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.example.data.model.AugmentTier
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemCategory
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.MetaSyncResult
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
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
import java.util.Locale

object MetaCacheUpdates {
    private val _lastCacheWriteMillis = MutableStateFlow(0L)
    val lastCacheWriteMillis: StateFlow<Long> = _lastCacheWriteMillis.asStateFlow()

    fun notifyUpdated() {
        _lastCacheWriteMillis.update { prev -> maxOf(prev + 1L, System.currentTimeMillis()) }
    }
}

class MetaRepository(
    private val cacheStore: OfflineMetaCacheStore,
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

    fun getChampions(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<ChampionTierEntry> {
        val champions = when (environment) {
            TftEnvironment.LIVE -> bundle.liveChampions
            TftEnvironment.PBE -> bundle.pbeChampions
        }
        val comps = when (environment) {
            TftEnvironment.LIVE -> bundle.liveComps
            TftEnvironment.PBE -> bundle.pbeComps
        }
        if (comps.isEmpty()) return champions
        // Champion tier is derived from real comp tiers only (the same
        // model as the website): the highest tier of any comp whose
        // core board contains the champion. A champion in no comp is
        // unrated (TierRank.X) — never graded from cost or a constant.
        // Average/top-4 are left as stored (0.0 = no data).
        // Names are normalised the website's way (K'Sante -> ksante)
        // because comp boards spell a few names with punctuation the
        // catalog drops; the core board (hex) is the source of truth.
        fun normKey(raw: String): String =
            raw.lowercase(Locale.US).filter { it.isLetterOrDigit() }
        val bestTierByChampion = HashMap<String, TierRank>()
        for (comp in comps) {
            if (comp.id.startsWith("custom_")) continue
            val units = comp.hexPlacements.map { it.unitName }
                .ifEmpty { comp.coreUnits }
                .distinct()
            for (unit in units) {
                val key = normKey(unit)
                if (key.isBlank()) continue
                val current = bestTierByChampion[key]
                if (current == null || comp.tier.sortOrder < current.sortOrder) {
                    bestTierByChampion[key] = comp.tier
                }
            }
        }
        if (bestTierByChampion.isEmpty()) return champions
        return champions.map { champ ->
            val derived = bestTierByChampion[normKey(champ.name)] ?: TierRank.X
            if (derived == champ.tier) champ else champ.copy(tier = derived)
        }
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

    // Browse membership is the website catalogue exactly. The offline
    // bundle can contain extra entries unioned from refresh sources;
    // those must not change the app's item/augment counts or lists.
    // Matched entries keep the app's tier/stats; any shared entry the
    // bundle collapsed or missed is restored unrated (0.0 = no data).
    private fun sharedCatalogKey(name: String): String =
        name.lowercase(Locale.US).filter { it.isLetterOrDigit() || it == '+' }

    fun getItems(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<ItemTierEntry> {
        val existing = when (environment) {
            TftEnvironment.LIVE -> bundle.liveItems
            TftEnvironment.PBE -> bundle.pbeItems
        }
        val shared = SharedCatalogSync.cachedSharedCatalog(appContext) ?: return existing
        val existingByKey = LinkedHashMap<String, ItemTierEntry>()
        existing.forEach { item ->
            val key = sharedCatalogKey(item.name)
            val current = existingByKey[key]
            if (current == null || (current.tier == TierRank.X && item.tier != TierRank.X)) {
                existingByKey[key] = item
            }
        }
        val prefix = if (environment == TftEnvironment.PBE) "pbe_item" else "live_item"
        // "Builds into" from the shared catalogue's own recipes, so the
        // Browse rows and web item categories match the website exactly.
        val buildsIntoByKey = HashMap<String, MutableList<String>>()
        shared.items.forEach { sharedItem ->
            sharedItem.components.forEach { component ->
                buildsIntoByKey.getOrPut(sharedCatalogKey(component)) { mutableListOf() }
                    .add(sharedItem.name)
            }
        }
        return shared.items.map { sharedItem ->
            val matched = existingByKey[sharedCatalogKey(sharedItem.name)]
            val buildsInto = buildsIntoByKey[sharedCatalogKey(sharedItem.name)]
                .orEmpty().distinct().sorted()
            if (matched != null) {
                matched.copy(
                    name = sharedItem.name,
                    environment = environment,
                    components = sharedItem.components.ifEmpty { matched.components },
                    statsSummary = sharedItem.description.ifBlank { matched.statsSummary },
                    artifact = sharedItem.artifact,
                    radiant = sharedItem.radiant,
                    buildsInto = buildsInto
                )
            } else {
                ItemTierEntry(
                    id = "${prefix}_${sharedCatalogKey(sharedItem.name)}",
                    name = sharedItem.name,
                    tier = TierRank.X,
                    environment = environment,
                    category = when {
                        sharedItem.description.contains("ability power", ignoreCase = true) -> ItemCategory.AP
                        sharedItem.description.contains("attack speed", ignoreCase = true) -> ItemCategory.ATTACK_SPEED
                        sharedItem.description.contains("armor", ignoreCase = true) ||
                            sharedItem.description.contains("magic resist", ignoreCase = true) ||
                            sharedItem.description.contains("health", ignoreCase = true) -> ItemCategory.TANK
                        else -> ItemCategory.AD
                    },
                    components = sharedItem.components,
                    statsSummary = sharedItem.description,
                    avgPlacement = 0.0,
                    top4Rate = 0.0,
                    bestHolders = emptyList(),
                    artifact = sharedItem.artifact,
                    radiant = sharedItem.radiant,
                    buildsInto = buildsInto
                )
            }
        }
    }

    fun getAugments(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<AugmentTierEntry> {
        val existing = when (environment) {
            TftEnvironment.LIVE -> bundle.liveAugments
            TftEnvironment.PBE -> bundle.pbeAugments
        }
        val shared = SharedCatalogSync.cachedSharedCatalog(appContext) ?: return existing
        val existingByKey = LinkedHashMap<String, AugmentTierEntry>()
        existing.forEach { augment ->
            val key = sharedCatalogKey(augment.name)
            val current = existingByKey[key]
            if (current == null || (current.tier == TierRank.X && augment.tier != TierRank.X)) {
                existingByKey[key] = augment
            }
        }
        val prefix = if (environment == TftEnvironment.PBE) "pbe_aug" else "live_aug"
        return shared.augments.map { sharedAugment ->
            val augmentTier = when (sharedAugment.tier.lowercase(Locale.US)) {
                "silver" -> AugmentTier.SILVER
                "prismatic" -> AugmentTier.PRISMATIC
                else -> AugmentTier.GOLD
            }
            val matched = existingByKey[sharedCatalogKey(sharedAugment.name)]
            if (matched != null) {
                matched.copy(
                    name = sharedAugment.name,
                    augmentTier = augmentTier,
                    environment = environment,
                    description = sharedAugment.description.ifBlank { matched.description }
                )
            } else {
                AugmentTierEntry(
                    id = sharedAugment.id.ifBlank { "${prefix}_${sharedCatalogKey(sharedAugment.name)}" },
                    name = sharedAugment.name,
                    tier = TierRank.X,
                    augmentTier = augmentTier,
                    environment = environment,
                    category = if (
                        sharedAugment.name.contains("Emblem", ignoreCase = true) ||
                        sharedAugment.name.contains("Crest", ignoreCase = true) ||
                        sharedAugment.name.contains("Crown", ignoreCase = true)
                    ) "Trait / Emblem" else "Combat / Items",
                    avgPlacement = 0.0,
                    top4Rate = 0.0,
                    description = sharedAugment.description,
                    synergyComps = emptyList()
                )
            }
        }
    }

    fun getPatches(environment: TftEnvironment, bundle: OfflineMetaBundle = loadOfflineBundle()): List<PatchUpdateRecord> =
        when (environment) {
            TftEnvironment.LIVE -> bundle.livePatches
            TftEnvironment.PBE -> bundle.pbePatches
        }

    /**
     * Fetches LIVE team compositions exclusively from MetaTFT + TFTAcademy (Hybrid),
     * PBE team compositions exclusively from MetaTFT (Data) + Mobalytics (Guides),
     * and LIVE/PBE patch notes from Riot official pages only,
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

            // Shared source of truth (5 Dec 2026): the website's single
            // pipeline (fetch_comps.py) publishes the merged LIVE + PBE
            // catalog at https://js-tft.co.uk/data/set19_comps.json, and
            // this app reads the SAME file the website serves — so both
            // surfaces always show the same comps with the same stats.
            // Try it FIRST: on success the per-source comp scrapers below
            // are skipped this run. On any failure (offline, no newer
            // version, SHA mismatch, bad shape) fetchIfNewer returns null
            // and the app's own merger + offline cache run as before.
            val sharedResult = runCatching {
                SharedCatalogSync.fetchShared(
                    client = publicClient,
                    context = appContext,
                    livePatchVersion = prevLiveVer,
                    pbePatchVersion = prevPbeVer
                )
            }.getOrNull()
            val sharedComps = sharedResult?.comps
            // Keep the website's comps whenever we have them: UPDATED and
            // UP_TO_DATE both mean the cache already follows the website,
            // and even a FAILED check must not overwrite previously synced
            // website comps with the app merger's different tiers. The
            // scrapers are only a first-run/offline fallback for a device
            // that has never synced the shared catalog.
            val keepSharedComps = sharedResult != null &&
                (sharedResult.state != SharedCatalogSync.FetchState.FAILED ||
                    SharedCatalogSync.storedVersion(appContext) > 0)

            // Launch ALL independent scrapes concurrently:
            // LIVE comps: MetaTFT (Data) + TFTAcademy (Guides) ONLY
            // PBE comps:  MetaTFT (Data) + Mobalytics (Guides) ONLY
            // (Skipped entirely when the shared catalog arrived above.)
            val metaTftLiveDeferred = if (!keepSharedComps) async {
                runCatching {
                    metaTftScraper.fetchLiveComps(
                        livePatchVersion = prevLiveVer,
                        defaultLiveSetNumber = liveSetHint
                    )
                }.getOrNull()
            } else null
            val tftAcademyLiveDeferred = if (!keepSharedComps) async {
                runCatching {
                    tftAcademyScraper.fetchLiveTeamComps(livePatchVersion = prevLiveVer)
                }.getOrNull()
            } else null
            val metaTftPbeDeferred = if (!keepSharedComps) async {
                runCatching {
                    metaTftScraper.fetchPbeComps(
                        pbePatchVersion = prevPbeVer,
                        defaultPbeSetNumber = pbeSetHint
                    )
                }.getOrNull()
            } else null
            val mobalyticsPbeDeferred = if (!keepSharedComps) async {
                runCatching {
                    mobalyticsPbeScraper.fetchPbeComps(
                        pbePatchVersion = prevPbeVer,
                        defaultPbeSetNumber = pbeSetHint
                    )
                }.getOrNull()
            } else null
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

            val incomingLiveComps = if (sharedComps != null) {
                sharedComps.first
            } else {
                HybridMetaCompsMerger.mergeLiveHybrid(
                    metaTftLiveComps = metaTftLiveResult?.comps.orEmpty(),
                    tftAcademyLiveComps = tftAcademyLiveResult?.liveComps.orEmpty()
                )
            }
            val incomingPbeComps = if (sharedComps != null) {
                sharedComps.second
            } else {
                HybridMetaCompsMerger.mergePbeHybrid(
                    metaTftPbeComps = metaTftPbeResult?.comps.orEmpty(),
                    mobalyticsPbeComps = mobalyticsPbeResult?.pbeComps.orEmpty()
                )
            }

            val customLiveComps = currentBundle.liveComps.filter { it.id.startsWith("custom_") }
            val customPbeComps = currentBundle.pbeComps.filter { it.id.startsWith("custom_") }

            val liveCompsArrived = (sharedComps != null && sharedComps.first.isNotEmpty()) ||
                ((metaTftLiveResult?.fetchedFromNetwork == true || tftAcademyLiveResult?.fetchedFromNetwork == true) &&
                    incomingLiveComps.isNotEmpty())
            val pbeCompsArrived = (sharedComps != null && sharedComps.second.isNotEmpty()) ||
                ((metaTftPbeResult?.fetchedFromNetwork == true || mobalyticsPbeResult?.fetchedFromNetwork == true) &&
                    incomingPbeComps.isNotEmpty())

            val phase1LiveComps = TftNinjaCompsScraper.sortCompsTierSDown(
                if (liveCompsArrived) {
                    incomingLiveComps + customLiveComps
                } else {
                    currentBundle.liveComps.filter { HybridMetaCompsMerger.isAllowedLiveSource(it) }
                }
            )
            val phase1PbeComps = TftNinjaCompsScraper.sortCompsTierSDown(
                if (pbeCompsArrived) {
                    incomingPbeComps + customPbeComps
                } else {
                    currentBundle.pbeComps.filter { HybridMetaCompsMerger.isAllowedPbeSource(it) }
                }
            )

            val academyLiveSetNum = tftAcademyLiveResult?.detectedLiveSet?.let {
                Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }
            val phase1LiveSetNumber = listOfNotNull(metaTftLiveResult?.detectedSet, academyLiveSetNum).maxOrNull() ?: liveSetHint
            val phase1PbeSetNumber = listOfNotNull(metaTftPbeResult?.detectedSet, mobalyticsPbeResult?.detectedPbeSet).maxOrNull() ?: pbeSetHint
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

            // Phase 2: Complete patch notes (official Riot LIVE + -pbe pages only), CommunityDragon live/PBE set catalogs, Data Dragon icons, TFTAcademy catalog tiers, and Team Planner codes
            val riotPatchesResult = riotPatchesDeferred.await()
            val cdragonLive = cdragonLiveDeferred.await()
            val cdragonPbe = cdragonPbeDeferred.await()
            val incomingLivePatchesCombined = riotPatchesResult?.livePatchRecords.orEmpty()
                .filter { it.environment == TftEnvironment.LIVE && !it.version.contains("PBE", ignoreCase = true) }
            val incomingPbePatchesCombined = riotPatchesResult?.pbePatchRecords.orEmpty()
                .filter { it.environment == TftEnvironment.PBE }
            // LIVE flip gating (Set 19 only, same as the website): a
            // patch only becomes the LIVE label when a fetched patch
            // record actually carries a Set 19 version with no PBE
            // marker. Otherwise the previous label is kept, and if
            // there is none the label stays blank (unknown) — never a
            // hardcoded patch that mislabels the app after a flip.
            fun isLiveSet19Patch(raw: String?): Boolean {
                val v = raw?.trim().orEmpty()
                // Notes publishing early must not flip the LIVE label
                // before the scheduled go-live date (website parity).
                return v.startsWith("19.") && !v.contains("PBE", ignoreCase = true) &&
                    RiotTftPatchNotesFetcher.isLiveNow(v)
            }
            val liveVersion = listOf(
                sharedResult?.livePatch?.takeIf { isLiveSet19Patch(it) },
                incomingLivePatchesCombined.firstOrNull { isLiveSet19Patch(it.version) }?.version,
                riotPatchesResult?.livePatchVersion?.takeIf { isLiveSet19Patch(it) },
                prevLiveVer.takeIf { isLiveSet19Patch(it) }
            ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
            val pbeVersion = listOf(
                sharedResult?.pbePatch?.takeIf { it.trim().startsWith("19.") },
                incomingPbePatchesCombined.firstOrNull { it.version.trim().startsWith("19.") }?.version,
                riotPatchesResult?.pbePatchVersion?.takeIf { it.trim().startsWith("19.") },
                prevPbeVer.takeIf { it.trim().startsWith("19.") }
            ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
            var syncedFromNetwork = sharedComps != null ||
                riotPatchesResult?.fetchedFromNetwork == true ||
                metaTftLiveResult?.fetchedFromNetwork == true ||
                tftAcademyLiveResult?.fetchedFromNetwork == true ||
                metaTftPbeResult?.fetchedFromNetwork == true ||
                mobalyticsPbeResult?.fetchedFromNetwork == true ||
                cdragonLive?.fetchedFromNetwork == true ||
                cdragonPbe?.fetchedFromNetwork == true

            // Floor at the hint (>=19): a stale Set 18 catalog must never
            // regress detection below Set 19 (140 champs / Set 18 label bug).
            val detectedLiveSet = maxOf(liveSetHint, listOfNotNull(
                cdragonLive?.setNumber,
                metaTftLiveResult?.detectedSet,
                academyLiveSetNum
            ).maxOrNull() ?: liveSetHint)
            val detectedPbeSet = maxOf(pbeSetHint, listOfNotNull(
                cdragonPbe?.setNumber,
                metaTftPbeResult?.detectedSet,
                mobalyticsPbeResult?.detectedPbeSet
            ).maxOrNull() ?: pbeSetHint)

            // Guard: CommunityDragon's catalog only covers sets up to 18, so a
            // stale Set 18 catalog must never merge into the live Set 19
            // catalog (it used to leak Set 18 traits such as Lunar onto
            // Set 19 champions). Only merge a CDragon catalog whose set
            // number matches the detected set.
            val cdragonLiveForMerge = cdragonLive?.takeIf { it.setNumber == detectedLiveSet }
            val cdragonPbeForMerge = cdragonPbe?.takeIf { it.setNumber == detectedPbeSet }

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

            if (cdragonLiveForMerge != null && cdragonLiveForMerge.fetchedFromNetwork && !cdragonLiveForMerge.notModified) {
                withContext(Dispatchers.Main.immediate) {
                    TftAssetIconResolver.updateLiveSetCatalog(
                        championIcons = currentBundle.liveChampionIcons + cdragonLiveForMerge.championIcons,
                        championCosts = currentBundle.liveChampionCosts + cdragonLiveForMerge.championCosts,
                        championTraits = currentBundle.liveChampionTraits + cdragonLiveForMerge.championTraits,
                        traitIcons = currentBundle.liveTraitIcons + cdragonLiveForMerge.traitIcons,
                        itemIcons = currentBundle.liveItemIcons + cdragonLiveForMerge.itemIcons,
                        augmentIcons = currentBundle.liveAugmentIcons + cdragonLiveForMerge.augmentIcons,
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
                        championIcons = currentBundle.pbeChampionIcons + cdragonPbeForMerge.championIcons,
                        championCosts = currentBundle.pbeChampionCosts + cdragonPbeForMerge.championCosts,
                        championTraits = currentBundle.pbeChampionTraits + cdragonPbeForMerge.championTraits,
                        traitIcons = currentBundle.pbeTraitIcons + cdragonPbeForMerge.traitIcons,
                        itemIcons = currentBundle.pbeItemIcons + cdragonPbeForMerge.itemIcons,
                        augmentIcons = currentBundle.pbeAugmentIcons + cdragonPbeForMerge.augmentIcons,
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

            // Visible label: no source/feed names, ever.
            val sourceLabel = when {
                liveVersion.isBlank() && pbeVersion.isBlank() -> "Patch not checked yet"
                syncedFromNetwork -> "Live data"
                else -> "Offline cache — may be out of date"
            }

            val now = System.currentTimeMillis()
            val mergedLivePatches = mergePatchLists(
                incoming = incomingLivePatchesCombined,
                existing = currentBundle.livePatches
            )
            val mergedPbePatches = mergePatchLists(
                incoming = incomingPbePatchesCombined,
                existing = currentBundle.pbePatches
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

            val patchesFetchedFromNetwork = riotPatchesResult?.fetchedFromNetwork == true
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
            val newPbePatchDetected = riotPatchesResult?.fetchedFromNetwork == true && incomingPbePatchesCombined.isNotEmpty() && (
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
                source = "Live data",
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
        // Only Riot official patch records survive a merge; anything
        // cached from a retired source is dropped here.
        val riotExisting = existing.filter {
            it.sourceUrl.contains("leagueoflegends.com", ignoreCase = true) &&
                (it.environment == TftEnvironment.PBE) ==
                    (it.version.contains("PBE", ignoreCase = true) ||
                        it.sourceUrl.contains("-pbe", ignoreCase = true))
        }
        if (incoming.isEmpty()) {
            riotExisting.forEach { rec ->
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
        riotExisting
            .forEach { old ->
                val verKey = normVersionKey(old)
                val idKey = old.id.trim().lowercase()
                if (!byVersionKey.containsKey(verKey) && (idKey.isEmpty() || seenIds.add(idKey))) {
                    byVersionKey[verKey] = old
                }
            }
        return sortPatchesNewestFirst(byVersionKey.values.toList())
    }
}
