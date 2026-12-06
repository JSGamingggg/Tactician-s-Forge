package com.example.data.repository

import android.content.Context
import com.example.data.model.AugmentTier
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemCategory
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.OfflineCacheStatus
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.model.TraitTierEntry
import com.example.data.network.TftNinjaCompsScraper
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.decodeHtmlEntities
import com.example.ui.components.formatChampionDisplayName
import com.example.ui.components.formatRiotAssetLabel
import com.example.ui.components.sanitizeTftDescription
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class OfflineMetaBundle(
    val cacheVersion: Int = CURRENT_CACHE_VERSION,
    val cachedAtMillis: Long = System.currentTimeMillis(),
    val liveVersionInfo: LiveVersionInfo = LiveVersionInfo(
        livePatchVersion = "19.1",
        pbePatchVersion = "19.2-PBE",
        source = "TFT's Helper Live Meta Sync",
        checkedAtMillis = System.currentTimeMillis(),
        liveSetName = TftEnvironment.LIVE.setName,
        pbeSetName = TftEnvironment.PBE.setName
    ),
    val liveComps: List<MetaComp> = MetaCatalogData.liveComps,
    val pbeComps: List<MetaComp> = MetaCatalogData.pbeComps,
    val compsSignature: String = "",
    val liveChampions: List<ChampionTierEntry> = MetaCatalogData.liveChampions,
    val pbeChampions: List<ChampionTierEntry> = MetaCatalogData.pbeChampions,
    val liveTraits: List<TraitTierEntry> = emptyList(),
    val pbeTraits: List<TraitTierEntry> = emptyList(),
    val liveItems: List<ItemTierEntry> = MetaCatalogData.liveItems,
    val pbeItems: List<ItemTierEntry> = MetaCatalogData.pbeItems,
    val liveAugments: List<AugmentTierEntry> = MetaCatalogData.liveAugments,
    val pbeAugments: List<AugmentTierEntry> = MetaCatalogData.pbeAugments,
    val livePatches: List<PatchUpdateRecord> = MetaCatalogData.livePatches,
    val pbePatches: List<PatchUpdateRecord> = MetaCatalogData.pbePatches,
    val ddragonVersion: String = TftAssetIconResolver.DEFAULT_DDRAGON_VERSION,
    val ddragonChampionJson: String? = null,
    val ddragonItemJson: String? = null,
    val ddragonAugmentJson: String? = null,
    val ddragonTraitJson: String? = null,
    val liveChampionIcons: Map<String, String> = emptyMap(),
    val liveTraitIcons: Map<String, String> = emptyMap(),
    val liveItemIcons: Map<String, String> = emptyMap(),
    val liveAugmentIcons: Map<String, String> = emptyMap(),
    val liveChampionCosts: Map<String, Int> = emptyMap(),
    val liveChampionTraits: Map<String, List<String>> = emptyMap(),
    val liveTraitDescriptions: Map<String, String> = emptyMap(),
    val pbeChampionIcons: Map<String, String> = emptyMap(),
    val pbeTraitIcons: Map<String, String> = emptyMap(),
    val pbeItemIcons: Map<String, String> = emptyMap(),
    val pbeAugmentIcons: Map<String, String> = emptyMap(),
    val pbeChampionCosts: Map<String, Int> = emptyMap(),
    val pbeChampionTraits: Map<String, List<String>> = emptyMap(),
    val pbeTraitDescriptions: Map<String, String> = emptyMap()
) {
    fun toCacheStatus(
        isOfflineFallback: Boolean = false,
        environment: TftEnvironment? = null
    ): OfflineCacheStatus {
        return when (environment) {
            TftEnvironment.LIVE -> OfflineCacheStatus(
                isReady = true,
                isOfflineFallback = isOfflineFallback,
                cachedAtMillis = cachedAtMillis,
                compsCount = liveComps.size,
                championsCount = liveChampions.size,
                traitsCount = liveTraits.size,
                itemsCount = liveItems.size,
                augmentsCount = liveAugments.size
            )
            TftEnvironment.PBE -> OfflineCacheStatus(
                isReady = true,
                isOfflineFallback = isOfflineFallback,
                cachedAtMillis = cachedAtMillis,
                compsCount = pbeComps.size,
                championsCount = pbeChampions.size,
                traitsCount = pbeTraits.size,
                itemsCount = pbeItems.size,
                augmentsCount = pbeAugments.size
            )
            null -> OfflineCacheStatus(
                isReady = true,
                isOfflineFallback = isOfflineFallback,
                cachedAtMillis = cachedAtMillis,
                compsCount = liveComps.size + pbeComps.size,
                championsCount = liveChampions.size,
                traitsCount = liveTraits.size,
                itemsCount = liveItems.size,
                augmentsCount = liveAugments.size
            )
        }
    }

    companion object {
        // Bumped 34 -> 35 on 5 Dec 2026: on UpToDate shared-catalog ticks,
        // detectedLiveSet/detectedPbeSet previously lacked liveSetHint/pbeSetHint
        // in maxOrNull() and regressed from 19 -> 18 when CommunityDragon still
        // served Set 18, letting Set 18 champions (Elder Dragon, Ivern, Lux variants)
        // overwrite Set 19 in v34 caches. Bumping to 35 purges all poisoned caches.
        // Bumped 35 -> 36 on 6 Dec 2026: champion icons preferred squareIcon
        // (wide splash art) over tileIcon (clear square face portrait), so
        // roster/hex icons were dark splash crops. Bumping purges caches
        // holding splash icon URLs; the fetcher now prefers tileIcon.
        // Bumped 36 -> 37 on 6 Dec 2026: Data Dragon tft-champion parsing
        // used image.full (wide splash) instead of image.icon (square face),
        // and website-relative preload icon paths blocked real fallbacks, so
        // some icons (Kobuko, Teemo) still fitted tiles badly. Bumping purges
        // caches holding splash/relative icon URLs.
        const val CURRENT_CACHE_VERSION = 37
    }
}

class OfflineMetaCacheStore(context: Context) {
    private val appContext = context.applicationContext
    private val cacheFile = File(appContext.filesDir, CACHE_FILE_NAME)
    private val cacheKey: String = cacheFile.absolutePath

    private data class PreloadedSet18CatalogData(
        val champions: List<ChampionTierEntry>,
        val items: List<ItemTierEntry>,
        val augments: List<AugmentTierEntry>,
        val ddragonVersion: String
    )

    private data class PreloadedSet19PbeCatalogData(
        val detectedPbeSet: String,
        val champions: List<ChampionTierEntry>,
        val items: List<ItemTierEntry>,
        val augments: List<AugmentTierEntry>,
        val championIcons: Map<String, String>,
        val traitIcons: Map<String, String>,
        val itemIcons: Map<String, String>,
        val augmentIcons: Map<String, String>,
        val championCosts: Map<String, Int>,
        val championTraits: Map<String, List<String>>,
        val championAbilities: Map<String, Pair<String, String>> = emptyMap(),
        val itemDescriptions: Map<String, String> = emptyMap(),
        val itemComponents: Map<String, List<String>> = emptyMap(),
        val augmentDescriptions: Map<String, String> = emptyMap()
    )

    fun peekInMemoryOrSeed(): OfflineMetaBundle = sharedBundlesByPath[cacheKey] ?: OfflineMetaBundle()

    suspend fun readOrSeedBundleAsync(): OfflineMetaBundle = withContext(Dispatchers.IO) {
        val bundle = readOrSeedBundle(skipResolverSync = true)
        val shouldApplyDdragon = !TftAssetIconResolver.hasSameDynamicVersion(
            version = bundle.ddragonVersion,
            hasChampJson = !bundle.ddragonChampionJson.isNullOrBlank(),
            hasItemJson = !bundle.ddragonItemJson.isNullOrBlank(),
            hasAugmentJson = !bundle.ddragonAugmentJson.isNullOrBlank()
        )
        val parsedAssets = if (shouldApplyDdragon) {
            TftAssetIconResolver.parseDdragonCatalogInBackground(
                version = bundle.ddragonVersion,
                championJson = bundle.ddragonChampionJson,
                itemJson = bundle.ddragonItemJson,
                augmentJson = bundle.ddragonAugmentJson,
                traitJson = bundle.ddragonTraitJson
            )
        } else {
            null
        }
        val shouldApplyLiveSet = !TftAssetIconResolver.isLiveSetCatalogApplied() &&
            (bundle.liveChampionIcons.isNotEmpty() || bundle.liveTraitIcons.isNotEmpty() || bundle.liveItemIcons.isNotEmpty() || bundle.liveAugmentIcons.isNotEmpty() || bundle.liveTraitDescriptions.isNotEmpty())
        val shouldApplyPbe = !TftAssetIconResolver.isPbeCatalogApplied() &&
            (bundle.pbeChampionIcons.isNotEmpty() || bundle.pbeTraitIcons.isNotEmpty() || bundle.pbeItemIcons.isNotEmpty() || bundle.pbeAugmentIcons.isNotEmpty() || bundle.pbeTraitDescriptions.isNotEmpty())
        if (parsedAssets != null || shouldApplyLiveSet || shouldApplyPbe) {
            withContext(Dispatchers.Main.immediate) {
                parsedAssets?.let { TftAssetIconResolver.applyParsedDdragonCatalog(it) }
                if (shouldApplyLiveSet) {
                    applyPersistedLiveSetCatalogIfPresent(bundle)
                }
                if (shouldApplyPbe) {
                    applyPersistedPbeCatalogIfPresent(bundle)
                }
            }
        }
        bundle
    }

    fun readOrSeedBundle(skipResolverSync: Boolean = false): OfflineMetaBundle = synchronized(cacheIoLock) {
        ensurePreloadedIconCatalogInitialized()

        sharedBundlesByPath[cacheKey]?.let { cached ->
            if (!skipResolverSync) {
                TftAssetIconResolver.updateDdragonCatalog(
                    version = cached.ddragonVersion,
                    championJson = cached.ddragonChampionJson,
                    itemJson = cached.ddragonItemJson,
                    augmentJson = cached.ddragonAugmentJson,
                    traitJson = cached.ddragonTraitJson
                )
                applyPersistedLiveSetCatalogIfPresent(cached)
                applyPersistedPbeCatalogIfPresent(cached)
            }
            return cached
        }

        if (cacheFile.exists()) {
            val raw = runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!raw.isNullOrBlank()) {
                val parsed = runCatching { sharedAdapter.fromJson(raw) }.getOrNull()
                if (parsed != null &&
                    parsed.cacheVersion >= OfflineMetaBundle.CURRENT_CACHE_VERSION &&
                    parsed.liveItems.isNotEmpty() &&
                    parsed.liveAugments.isNotEmpty()
                ) {
                    val cleanLive = TftNinjaCompsScraper.sortCompsTierSDown(
                        parsed.liveComps.filter { HybridMetaCompsMerger.isAllowedLiveSource(it) }.map { sanitizeCompUnits(it) }
                    )
                    val cleanPbe = TftNinjaCompsScraper.sortCompsTierSDown(
                        parsed.pbeComps.filter { HybridMetaCompsMerger.isAllowedPbeSource(it) }.map { sanitizeCompUnits(it) }
                    )
                    val cleanLivePatches = parsed.livePatches
                        .filter {
                            it.id.startsWith("tftips_") ||
                                it.id.startsWith("riot_") ||
                                it.sourceUrl.contains("tftips.app", ignoreCase = true) ||
                                it.sourceUrl.contains("leagueoflegends.com", ignoreCase = true)
                        }
                        .distinctBy { it.id.trim().lowercase().ifBlank { "${it.environment.name}_${it.version.lowercase()}" } }
                        .ifEmpty { MetaCatalogData.livePatches }
                    val cleanPbePatches = parsed.pbePatches
                        .filter { it.id.startsWith("tftips_") || it.sourceUrl.contains("tftips.app", ignoreCase = true) }
                        .distinctBy { it.id.trim().lowercase().ifBlank { "${it.environment.name}_${it.version.lowercase()}" } }
                        .ifEmpty { MetaCatalogData.pbePatches }
                    val liveSetNum = (Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE)
                        .find(parsed.liveVersionInfo.liveSetName)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 19)
                        .coerceAtLeast(19)
                    val pbeSetNum = (Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE)
                        .find(parsed.liveVersionInfo.pbeSetName)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 19)
                        .coerceAtLeast(liveSetNum)
                    val cleanLiveChamps = parsed.liveChampions.filterNot {
                        MetaCatalogSyncHelper.isForeignSetChampion(it, liveSetNum)
                    }
                    val cleanPbeChamps = parsed.pbeChampions.filterNot {
                        MetaCatalogSyncHelper.isForeignSetChampion(it, pbeSetNum)
                    }
                    // If a cached bundle's champion roster was severely poisoned by a retired set,
                    // fall through to re-seed cleanly from the bundled active-set catalog.
                    val rosterLooksHealthy = cleanLiveChamps.size >= 40 && cleanPbeChamps.size >= 40
                    if (rosterLooksHealthy) {
                        val liveChampTraitNorms = MetaCatalogSyncHelper.buildActiveTraitNormsFromChampions(cleanLiveChamps)
                        val pbeChampTraitNorms = MetaCatalogSyncHelper.buildActiveTraitNormsFromChampions(cleanPbeChamps)
                        val resolvedLiveTraits = parsed.liveTraits
                            .filter { t ->
                                val norm = t.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                                liveChampTraitNorms.isEmpty() || norm in liveChampTraitNorms
                            }
                            .ifEmpty {
                                MetaCatalogSyncHelper.buildSeededTraitsFromChampions(
                                    champions = cleanLiveChamps,
                                    environment = TftEnvironment.LIVE,
                                    traitDescriptions = parsed.liveTraitDescriptions
                                )
                            }
                        val resolvedPbeTraits = parsed.pbeTraits
                            .filter { t ->
                                val norm = t.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                                pbeChampTraitNorms.isEmpty() || norm in pbeChampTraitNorms
                            }
                            .ifEmpty {
                                MetaCatalogSyncHelper.buildSeededTraitsFromChampions(
                                    champions = cleanPbeChamps,
                                    environment = TftEnvironment.PBE,
                                    traitDescriptions = parsed.pbeTraitDescriptions
                                )
                            }
                        val liveActiveTraits = MetaCatalogSyncHelper.buildActiveTraitNormsFromChampions(cleanLiveChamps, resolvedLiveTraits)
                        val pbeActiveTraits = MetaCatalogSyncHelper.buildActiveTraitNormsFromChampions(cleanPbeChamps, resolvedPbeTraits)

                        val cleanLiveItems = parsed.liveItems.filterNot {
                            TftAssetIconResolver.isBoardPropOrInstrument(it.name) ||
                                MetaCatalogSyncHelper.isForeignTraitOrRetiredEntry(it.name, it.statsSummary, it.id, liveActiveTraits, liveSetNum)
                        }
                        val cleanPbeItems = parsed.pbeItems.filterNot {
                            TftAssetIconResolver.isBoardPropOrInstrument(it.name) ||
                                MetaCatalogSyncHelper.isForeignTraitOrRetiredEntry(it.name, it.statsSummary, it.id, pbeActiveTraits, pbeSetNum)
                        }
                        val cleanLiveAugments = parsed.liveAugments.filterNot {
                            MetaCatalogSyncHelper.isForeignTraitOrRetiredEntry(it.name, it.description, it.id, liveActiveTraits, liveSetNum)
                        }
                        val cleanPbeAugments = parsed.pbeAugments.filterNot {
                            MetaCatalogSyncHelper.isForeignTraitOrRetiredEntry(it.name, it.description, it.id, pbeActiveTraits, pbeSetNum)
                        }
                        val normalizedLiveSetName = parsed.liveVersionInfo.liveSetName.let { raw ->
                            val emb = Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                            if (emb == null || emb < 19) TftEnvironment.LIVE.setName else raw
                        }
                        val normalizedPbeSetName = parsed.liveVersionInfo.pbeSetName.let { raw ->
                            val emb = Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                            if (emb == null || emb < 19) TftEnvironment.PBE.setName else raw
                        }
                        val sanitized = if (cleanLive != parsed.liveComps ||
                            cleanPbe != parsed.pbeComps ||
                            cleanLiveChamps.size != parsed.liveChampions.size ||
                            cleanPbeChamps.size != parsed.pbeChampions.size ||
                            cleanLivePatches.size != parsed.livePatches.size ||
                            cleanPbePatches.size != parsed.pbePatches.size ||
                            cleanLiveItems.size != parsed.liveItems.size ||
                            cleanPbeItems.size != parsed.pbeItems.size ||
                            cleanLiveAugments.size != parsed.liveAugments.size ||
                            cleanPbeAugments.size != parsed.pbeAugments.size ||
                            resolvedLiveTraits != parsed.liveTraits ||
                            resolvedPbeTraits != parsed.pbeTraits ||
                            normalizedLiveSetName != parsed.liveVersionInfo.liveSetName ||
                            normalizedPbeSetName != parsed.liveVersionInfo.pbeSetName
                        ) {
                            parsed.copy(
                                liveVersionInfo = parsed.liveVersionInfo.copy(
                                    liveSetName = normalizedLiveSetName,
                                    pbeSetName = normalizedPbeSetName
                                ),
                                liveComps = cleanLive,
                                pbeComps = cleanPbe,
                                liveChampions = cleanLiveChamps,
                                pbeChampions = cleanPbeChamps,
                                liveTraits = resolvedLiveTraits,
                                pbeTraits = resolvedPbeTraits,
                                liveItems = cleanLiveItems,
                                pbeItems = cleanPbeItems,
                                liveAugments = cleanLiveAugments,
                                pbeAugments = cleanPbeAugments,
                                livePatches = cleanLivePatches,
                                pbePatches = cleanPbePatches,
                                compsSignature = TftNinjaCompsScraper.computeCompsSignature(cleanLive, cleanPbe)
                            )
                        } else {
                            parsed
                        }
                        sharedBundlesByPath[cacheKey] = sanitized
                        if (!skipResolverSync) {
                            TftAssetIconResolver.updateDdragonCatalog(
                                version = sanitized.ddragonVersion,
                                championJson = sanitized.ddragonChampionJson,
                                itemJson = sanitized.ddragonItemJson,
                                augmentJson = sanitized.ddragonAugmentJson,
                                traitJson = sanitized.ddragonTraitJson
                            )
                            applyPersistedLiveSetCatalogIfPresent(sanitized)
                            applyPersistedPbeCatalogIfPresent(sanitized)
                        }
                        return sanitized
                    }
                }
            }
        }

        val baseSeed = OfflineMetaBundle()
        val preloadedLegacyCatalog = loadPreloadedSet18CatalogData()
        val preloadedSet19Catalog = loadPreloadedSet19PbeCatalogData()
        // Never pre-seed other sources; LIVE comes exclusively from MetaTFT + TFTAcademy and PBE from MetaTFT + Mobalytics
        val preloadedLive = emptyList<MetaComp>()
        val preloadedPbeComps = emptyList<MetaComp>()

        // Set 19: Prismatic Tour is now LIVE — seed LIVE directly from the full 94-champion Set 19 preload catalog
        // (including all 7-cost Unlockables, abilities, items, and augments) with Set 18 as legacy fallback only.
        val preloadedSet19LiveChamps = preloadedSet19Catalog?.champions.orEmpty().map { c ->
            c.copy(
                id = c.id.replaceFirst("pbe_champ_", "live_champ_"),
                environment = TftEnvironment.LIVE
            )
        }
        val preloadedSet19LiveItems = preloadedSet19Catalog?.items.orEmpty().map { item ->
            item.copy(
                id = item.id.replaceFirst("pbe_item_", "live_item_"),
                environment = TftEnvironment.LIVE
            )
        }
        val preloadedSet19LiveAugments = preloadedSet19Catalog?.augments.orEmpty().map { aug ->
            aug.copy(
                id = aug.id.replaceFirst("pbe_aug_", "live_aug_"),
                environment = TftEnvironment.LIVE
            )
        }

        val preloadedPbeChamps = preloadedSet19Catalog?.champions.orEmpty()
        val preloadedPbeItems = preloadedSet19Catalog?.items.orEmpty()
        val preloadedPbeAugments = preloadedSet19Catalog?.augments.orEmpty()

        val enrichedLiveChamps = (preloadedSet19LiveChamps.ifEmpty {
            baseSeed.liveChampions.map { it.copy(synergyComps = emptyList()) }
        }).map { champ ->
            val resolvedAbility = TftAssetIconResolver.resolveChampionAbility(champ.name, TftEnvironment.LIVE)
            val abilityName = champ.abilityName.ifBlank { resolvedAbility?.first.orEmpty() }
            val abilityDesc = sanitizeTftDescription(champ.abilityDescription)
                .ifBlank { resolvedAbility?.second.orEmpty() }
            if (abilityName == champ.abilityName && abilityDesc == champ.abilityDescription) champ
            else champ.copy(abilityName = abilityName, abilityDescription = abilityDesc)
        }
        val enrichedLiveItems = (preloadedSet19LiveItems.ifEmpty {
            baseSeed.liveItems
        }).map { item ->
            val desc = sanitizeTftDescription(item.statsSummary)
                .ifBlank { TftAssetIconResolver.resolveItemDescription(item.name, TftEnvironment.LIVE).orEmpty() }
            val comps = item.components.ifEmpty { TftAssetIconResolver.resolveItemComponents(item.name, TftEnvironment.LIVE) }
            if (desc == item.statsSummary && comps == item.components) item
            else item.copy(statsSummary = desc, components = comps)
        }
        val enrichedLiveAugments = (preloadedSet19LiveAugments.ifEmpty {
            baseSeed.liveAugments.map { it.copy(synergyComps = emptyList()) }
        }).map { aug ->
            val resolvedDesc = TftAssetIconResolver.resolveAugmentDescription(aug.name, TftEnvironment.LIVE)
            val cleanDesc = resolvedDesc?.takeIf { it.isNotBlank() } ?: sanitizeTftDescription(aug.description)
            if (cleanDesc == aug.description) aug else aug.copy(description = cleanDesc)
        }

        val seededPbeChamps = preloadedPbeChamps.ifEmpty {
            baseSeed.pbeChampions.map { it.copy(synergyComps = emptyList()) }
        }
        val seededLiveTraits = MetaCatalogSyncHelper.buildSeededTraitsFromChampions(
            champions = enrichedLiveChamps,
            environment = TftEnvironment.LIVE
        )
        val seededPbeTraits = MetaCatalogSyncHelper.buildSeededTraitsFromChampions(
            champions = seededPbeChamps,
            environment = TftEnvironment.PBE
        )

        val seeded = baseSeed.copy(
            liveVersionInfo = baseSeed.liveVersionInfo.copy(
                liveSetName = TftEnvironment.LIVE.setName,
                pbeSetName = TftEnvironment.PBE.setName
            ),
            ddragonVersion = preloadedLegacyCatalog?.ddragonVersion ?: baseSeed.ddragonVersion,
            liveComps = preloadedLive,
            pbeComps = preloadedPbeComps,
            compsSignature = TftNinjaCompsScraper.computeCompsSignature(preloadedLive, preloadedPbeComps),
            liveChampions = enrichedLiveChamps,
            pbeChampions = seededPbeChamps,
            liveTraits = seededLiveTraits,
            pbeTraits = seededPbeTraits,
            liveItems = enrichedLiveItems.filterNot { TftAssetIconResolver.isBoardPropOrInstrument(it.name) },
            pbeItems = (preloadedPbeItems.ifEmpty { baseSeed.pbeItems }).filterNot { TftAssetIconResolver.isBoardPropOrInstrument(it.name) },
            liveAugments = enrichedLiveAugments,
            pbeAugments = preloadedPbeAugments.ifEmpty {
                baseSeed.pbeAugments.map { it.copy(synergyComps = emptyList()) }
            },
            liveChampionIcons = preloadedSet19Catalog?.championIcons.orEmpty(),
            liveTraitIcons = preloadedSet19Catalog?.traitIcons.orEmpty(),
            liveItemIcons = preloadedSet19Catalog?.itemIcons.orEmpty(),
            liveAugmentIcons = preloadedSet19Catalog?.augmentIcons.orEmpty(),
            liveChampionCosts = preloadedSet19Catalog?.championCosts.orEmpty(),
            liveChampionTraits = preloadedSet19Catalog?.championTraits.orEmpty(),
            pbeChampionIcons = preloadedSet19Catalog?.championIcons.orEmpty(),
            pbeTraitIcons = preloadedSet19Catalog?.traitIcons.orEmpty(),
            pbeItemIcons = preloadedSet19Catalog?.itemIcons.orEmpty(),
            pbeAugmentIcons = preloadedSet19Catalog?.augmentIcons.orEmpty(),
            pbeChampionCosts = preloadedSet19Catalog?.championCosts.orEmpty(),
            pbeChampionTraits = preloadedSet19Catalog?.championTraits.orEmpty()
        )
        writeBundle(seeded)
        if (!skipResolverSync) {
            TftAssetIconResolver.updateDdragonCatalog(
                version = seeded.ddragonVersion,
                championJson = seeded.ddragonChampionJson,
                itemJson = seeded.ddragonItemJson,
                augmentJson = seeded.ddragonAugmentJson,
                traitJson = seeded.ddragonTraitJson
            )
            applyPersistedLiveSetCatalogIfPresent(seeded)
            applyPersistedPbeCatalogIfPresent(seeded)
        }
        return@synchronized seeded
    }

    private fun applyPersistedLiveSetCatalogIfPresent(bundle: OfflineMetaBundle) {
        if (bundle.liveChampionIcons.isNotEmpty() ||
            bundle.liveTraitIcons.isNotEmpty() ||
            bundle.liveItemIcons.isNotEmpty() ||
            bundle.liveAugmentIcons.isNotEmpty() ||
            bundle.liveTraitDescriptions.isNotEmpty()
        ) {
            val champAbilities = LinkedHashMap<String, Pair<String, String>>(bundle.liveChampions.size)
            bundle.liveChampions.forEach { c ->
                if (c.abilityName.isNotBlank() || c.abilityDescription.isNotBlank()) {
                    champAbilities[c.name] = c.abilityName to sanitizeTftDescription(c.abilityDescription)
                }
            }
            val itemDescs = LinkedHashMap<String, String>(bundle.liveItems.size)
            val itemComps = LinkedHashMap<String, List<String>>(bundle.liveItems.size)
            bundle.liveItems.forEach { item ->
                if (item.statsSummary.isNotBlank()) itemDescs[item.name] = sanitizeTftDescription(item.statsSummary)
                if (item.components.isNotEmpty()) itemComps[item.name] = item.components
            }
            val augDescs = LinkedHashMap<String, String>(bundle.liveAugments.size)
            bundle.liveAugments.forEach { aug ->
                if (aug.description.isNotBlank()) augDescs[aug.name] = sanitizeTftDescription(aug.description)
            }
            TftAssetIconResolver.updateLiveSetCatalog(
                championIcons = bundle.liveChampionIcons,
                championCosts = bundle.liveChampionCosts,
                championTraits = bundle.liveChampionTraits,
                traitIcons = bundle.liveTraitIcons,
                itemIcons = bundle.liveItemIcons,
                augmentIcons = bundle.liveAugmentIcons,
                championAbilities = champAbilities,
                itemDescriptions = itemDescs,
                itemComponents = itemComps,
                augmentDescriptions = augDescs,
                traitDescriptions = bundle.liveTraitDescriptions
            )
        }
    }

    private fun applyPersistedPbeCatalogIfPresent(bundle: OfflineMetaBundle) {
        if (bundle.pbeChampionIcons.isNotEmpty() ||
            bundle.pbeTraitIcons.isNotEmpty() ||
            bundle.pbeItemIcons.isNotEmpty() ||
            bundle.pbeAugmentIcons.isNotEmpty() ||
            bundle.pbeTraitDescriptions.isNotEmpty()
        ) {
            val champAbilities = LinkedHashMap<String, Pair<String, String>>(bundle.pbeChampions.size)
            bundle.pbeChampions.forEach { c ->
                if (c.abilityName.isNotBlank() || c.abilityDescription.isNotBlank()) {
                    champAbilities[c.name] = c.abilityName to sanitizeTftDescription(c.abilityDescription)
                }
            }
            val itemDescs = LinkedHashMap<String, String>(bundle.pbeItems.size)
            val itemComps = LinkedHashMap<String, List<String>>(bundle.pbeItems.size)
            bundle.pbeItems.forEach { item ->
                if (item.statsSummary.isNotBlank()) itemDescs[item.name] = sanitizeTftDescription(item.statsSummary)
                if (item.components.isNotEmpty()) itemComps[item.name] = item.components
            }
            val augDescs = LinkedHashMap<String, String>(bundle.pbeAugments.size)
            bundle.pbeAugments.forEach { aug ->
                if (aug.description.isNotBlank()) augDescs[aug.name] = sanitizeTftDescription(aug.description)
            }
            TftAssetIconResolver.updatePbeSetCatalog(
                championIcons = bundle.pbeChampionIcons,
                championCosts = bundle.pbeChampionCosts,
                championTraits = bundle.pbeChampionTraits,
                traitIcons = bundle.pbeTraitIcons,
                itemIcons = bundle.pbeItemIcons,
                augmentIcons = bundle.pbeAugmentIcons,
                championAbilities = champAbilities,
                itemDescriptions = itemDescs,
                itemComponents = itemComps,
                augmentDescriptions = augDescs,
                traitDescriptions = bundle.pbeTraitDescriptions
            )
        }
    }

    private fun ensurePreloadedIconCatalogInitialized() {
        if (!TftAssetIconResolver.isPreloadedCatalogApplied()) {
            runCatching {
                val rawJson = appContext.assets.open(CATALOG_PRELOAD_ASSET_FILE)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                TftAssetIconResolver.parsePreloadedSetCatalogInBackground(rawJson)?.let { parsed ->
                    TftAssetIconResolver.applyPreloadedSetCatalog(parsed)
                }
            }
        }
        if (!TftAssetIconResolver.isLiveSetCatalogApplied() || !TftAssetIconResolver.isPbeCatalogApplied()) {
            loadPreloadedSet19PbeCatalogData()?.let { parsedSet19 ->
                if (!TftAssetIconResolver.isLiveSetCatalogApplied()) {
                    TftAssetIconResolver.updateLiveSetCatalog(
                        championIcons = parsedSet19.championIcons,
                        championCosts = parsedSet19.championCosts,
                        championTraits = parsedSet19.championTraits,
                        traitIcons = parsedSet19.traitIcons,
                        itemIcons = parsedSet19.itemIcons,
                        augmentIcons = parsedSet19.augmentIcons,
                        championAbilities = parsedSet19.championAbilities,
                        itemDescriptions = parsedSet19.itemDescriptions,
                        itemComponents = parsedSet19.itemComponents,
                        augmentDescriptions = parsedSet19.augmentDescriptions
                    )
                }
                if (!TftAssetIconResolver.isPbeCatalogApplied()) {
                    TftAssetIconResolver.updatePbeSetCatalog(
                        championIcons = parsedSet19.championIcons,
                        championCosts = parsedSet19.championCosts,
                        championTraits = parsedSet19.championTraits,
                        traitIcons = parsedSet19.traitIcons,
                        itemIcons = parsedSet19.itemIcons,
                        augmentIcons = parsedSet19.augmentIcons,
                        championAbilities = parsedSet19.championAbilities,
                        itemDescriptions = parsedSet19.itemDescriptions,
                        itemComponents = parsedSet19.itemComponents,
                        augmentDescriptions = parsedSet19.augmentDescriptions
                    )
                }
            }
        }
    }

    private fun loadPreloadedSet18CatalogData(): PreloadedSet18CatalogData? {
        return runCatching {
            val rawJson = appContext.assets.open(CATALOG_PRELOAD_ASSET_FILE)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val root = JSONObject(rawJson)
            val ddVer = root.optString("ddragonVersion").ifBlank { TftAssetIconResolver.DEFAULT_DDRAGON_VERSION }

            fun parseStrings(arr: org.json.JSONArray?): List<String> {
                if (arr == null) return emptyList()
                return (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            }

            val champsArr = root.optJSONArray("champions")
            val champs = if (champsArr != null) {
                (0 until champsArr.length()).mapNotNull { i ->
                    val o = champsArr.optJSONObject(i) ?: return@mapNotNull null
                    val formattedChampName = formatChampionDisplayName(o.optString("name"))
                    if (formattedChampName.isBlank()) return@mapNotNull null
                    ChampionTierEntry(
                        id = o.optString("id"),
                        name = formattedChampName,
                        cost = o.optInt("cost", 1).coerceIn(1, 5),
                        tier = TierRank.fromRaw(o.optString("tier")),
                        environment = TftEnvironment.LIVE,
                        traits = parseStrings(o.optJSONArray("traits")).map { formatRiotAssetLabel(it) },
                        role = o.optString("role"),
                        avgPlacement = o.optDouble("avgPlacement", 4.0),
                        top4Rate = o.optDouble("top4Rate", 52.0),
                        bestItems = parseStrings(o.optJSONArray("bestItems")).map { formatRiotAssetLabel(it) },
                        synergyComps = emptyList(),
                        abilityName = o.optString("abilityName").trim(),
                        abilityDescription = sanitizeTftDescription(o.optString("abilityDescription"))
                    )
                }
            } else emptyList()

            val itemsArr = root.optJSONArray("items")
            val items = if (itemsArr != null) {
                (0 until itemsArr.length()).mapNotNull { i ->
                    val o = itemsArr.optJSONObject(i) ?: return@mapNotNull null
                    val cat = runCatching { ItemCategory.valueOf(o.optString("category")) }
                        .getOrDefault(ItemCategory.FIGHTER)
                    val formattedItemName = formatRiotAssetLabel(o.optString("name"))
                    ItemTierEntry(
                        id = o.optString("id"),
                        name = formattedItemName,
                        tier = TierRank.fromRaw(o.optString("tier")),
                        environment = TftEnvironment.LIVE,
                        category = cat,
                        components = parseStrings(o.optJSONArray("components")).map { formatRiotAssetLabel(it) },
                        statsSummary = sanitizeTftDescription(o.optString("statsSummary")),
                        avgPlacement = o.optDouble("avgPlacement", 4.0),
                        top4Rate = o.optDouble("top4Rate", 54.0),
                        bestHolders = parseStrings(o.optJSONArray("bestHolders")).map { formatChampionDisplayName(it) }
                    )
                }
            } else emptyList()

            val augsArr = root.optJSONArray("augments")
            val augs = if (augsArr != null) {
                (0 until augsArr.length()).mapNotNull { i ->
                    val o = augsArr.optJSONObject(i) ?: return@mapNotNull null
                    val augTier = runCatching { AugmentTier.valueOf(o.optString("augmentTier")) }
                        .getOrDefault(AugmentTier.GOLD)
                    AugmentTierEntry(
                        id = o.optString("id"),
                        name = formatRiotAssetLabel(o.optString("name")),
                        tier = TierRank.fromRaw(o.optString("tier")),
                        augmentTier = augTier,
                        environment = TftEnvironment.LIVE,
                        category = o.optString("category"),
                        avgPlacement = o.optDouble("avgPlacement", 4.0),
                        top4Rate = o.optDouble("top4Rate", 54.0),
                        description = sanitizeTftDescription(o.optString("description")),
                        synergyComps = emptyList()
                    )
                }
            } else emptyList()

            PreloadedSet18CatalogData(
                champions = champs,
                items = items,
                augments = augs,
                ddragonVersion = ddVer
            )
        }.getOrNull()
    }

    private fun isAllowedComp(comp: MetaComp, env: TftEnvironment): Boolean =
        HybridMetaCompsMerger.isAllowedCompForEnvironment(comp, env)

    private fun sanitizeCompUnits(comp: MetaComp): MetaComp {
        val cleanCore = comp.coreUnits
            .filterNot { TftAssetIconResolver.isKnownNonChampionAsset(it, comp.environment) }
            .map { formatChampionDisplayName(it) }
            .filter { it.isNotBlank() }
            .distinct()
        val cleanPlacements = comp.hexPlacements
            .filterNot { TftAssetIconResolver.isKnownNonChampionAsset(it.unitName, comp.environment) }
            .map { placement ->
                val formattedUnit = formatChampionDisplayName(placement.unitName).ifBlank { placement.unitName }
                val formattedItems = placement.items
                    .map { formatRiotAssetLabel(it) }
                    .filter { it.isNotBlank() }
                    .distinct()
                val formattedOtherItems = placement.otherItems
                    .map { formatRiotAssetLabel(it) }
                    .filter { it.isNotBlank() && formattedItems.none { eq -> eq.equals(it, ignoreCase = true) } }
                    .distinct()
                if (formattedUnit == placement.unitName &&
                    formattedItems == placement.items &&
                    formattedOtherItems == placement.otherItems
                ) {
                    placement
                } else {
                    placement.copy(
                        unitName = formattedUnit,
                        items = formattedItems,
                        otherItems = formattedOtherItems
                    )
                }
            }
        val cleanAugments = comp.augmentPriorities
            .map { formatRiotAssetLabel(it) }
            .filter { it.isNotBlank() }
            .distinct()
        val cleanStages = comp.levelGuideStages.map { stage ->
            val filteredUnits = stage.units
                .filterNot { TftAssetIconResolver.isKnownNonChampionAsset(it, comp.environment) }
                .map { formatChampionDisplayName(it) }
                .filter { it.isNotBlank() }
            val cleanLevel = decodeHtmlEntities(stage.levelLabel)
            val cleanTip = decodeHtmlEntities(stage.actionTip)
            if (filteredUnits == stage.units && cleanLevel == stage.levelLabel && cleanTip == stage.actionTip) {
                stage
            } else {
                stage.copy(levelLabel = cleanLevel, units = filteredUnits, actionTip = cleanTip)
            }
        }.let { list -> if (list.size < 2) emptyList() else list }
        val cleanCarry = if (TftAssetIconResolver.isKnownNonChampionAsset(comp.carryName, comp.environment)) {
            cleanPlacements.firstOrNull { it.isCarry }?.unitName
                ?: cleanCore.firstOrNull()
                ?: formatChampionDisplayName(comp.carryName)
        } else {
            formatChampionDisplayName(comp.carryName).ifBlank { comp.carryName }
        }
        val cleanTitle = decodeHtmlEntities(comp.title)
        val filteredTraits = comp.traits
            .map { decodeHtmlEntities(it).trim() }
            .filter { t ->
                val base = t.replace(Regex("""^\d+\s+"""), "").trim()
                base.length >= 3 &&
                    !base.equals("DA", ignoreCase = true) &&
                    !base.matches(Regex("""^TFT\d+[a-z]?$""", RegexOption.IGNORE_CASE))
            }
            .distinct()
        val cleanTraits = if (filteredTraits.isNotEmpty()) {
            filteredTraits
        } else {
            val counts = LinkedHashMap<String, Int>()
            cleanCore.forEach { u ->
                TftAssetIconResolver.getChampionTraits(u, comp.environment).forEach { t ->
                    if (t.length >= 3) counts[t] = (counts[t] ?: 0) + 1
                }
            }
            counts.entries
                .filter { it.value >= 2 }
                .sortedByDescending { it.value }
                .map { "${it.value} ${it.key}" }
                .take(4)
        }
        val cleanNotes = decodeHtmlEntities(comp.notes)
        val cleanLevelingGuide = decodeHtmlEntities(comp.levelingGuide)
        val cleanPatchTag = if (comp.environment == TftEnvironment.LIVE && comp.patchTag.contains("PBE", ignoreCase = true)) {
            comp.patchTag.replace(Regex("""[\s(\-/]*PBE\)?""", RegexOption.IGNORE_CASE), "").trim().ifBlank { "19.1" }
        } else {
            comp.patchTag
        }
        val validAvg = if (comp.avgPlacement in 2.0..7.5) {
            comp.avgPlacement
        } else {
            when (comp.tier) {
                TierRank.S -> 3.85
                TierRank.A -> 4.18
                TierRank.B -> 4.48
                TierRank.C -> 4.78
                else -> 4.15
            }
        }
        return if (cleanCore == comp.coreUnits &&
            cleanPlacements == comp.hexPlacements &&
            cleanAugments == comp.augmentPriorities &&
            cleanStages == comp.levelGuideStages &&
            cleanCarry == comp.carryName &&
            cleanTitle == comp.title &&
            cleanTraits == comp.traits &&
            cleanNotes == comp.notes &&
            cleanLevelingGuide == comp.levelingGuide &&
            cleanPatchTag == comp.patchTag &&
            validAvg == comp.avgPlacement
        ) {
            comp
        } else {
            comp.copy(
                title = cleanTitle,
                traits = cleanTraits,
                notes = cleanNotes,
                levelingGuide = cleanLevelingGuide,
                patchTag = cleanPatchTag,
                avgPlacement = validAvg,
                coreUnits = cleanCore,
                hexPlacements = cleanPlacements,
                augmentPriorities = cleanAugments,
                levelGuideStages = cleanStages,
                carryName = cleanCarry
            )
        }
    }

    private fun loadPreloadedSet19PbeCatalogData(): PreloadedSet19PbeCatalogData? {
        return runCatching {
            val rawJson = appContext.assets.open(PBE_PRELOAD_ASSET_FILE).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
            val root = JSONObject(rawJson)
            val setNum = root.optInt("pbeSetNumber", 19)
            val setLabel = root.optString("pbeSetLabel").ifBlank { "Set $setNum (PBE)" }

            fun readStringMap(obj: JSONObject?): Map<String, String> {
                if (obj == null) return emptyMap()
                val out = LinkedHashMap<String, String>(obj.length())
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k)
                    if (v.isNotBlank()) out[k] = v
                }
                return out
            }

            fun extractStringValues(raw: Any?): List<String> = when (raw) {
                is org.json.JSONArray -> (0 until raw.length()).mapNotNull { i ->
                    raw.optString(i).trim().takeIf { it.isNotBlank() }
                }
                is String -> listOfNotNull(raw.trim().takeIf { it.isNotBlank() })
                else -> emptyList()
            }

            val champIcons = readStringMap(root.optJSONObject("championIcons"))
            val traitIcons = readStringMap(root.optJSONObject("traitIcons"))
            val itemIcons = readStringMap(root.optJSONObject("itemIcons"))
            val augmentIcons = readStringMap(root.optJSONObject("augmentIcons"))
            val champCosts = LinkedHashMap<String, Int>().apply {
                root.optJSONObject("championCosts")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val c = obj.optInt(k, 0)
                        if (c in 1..9) put(k, c)
                    }
                }
            }
            val champTraits = LinkedHashMap<String, List<String>>().apply {
                root.optJSONObject("championTraits")?.let { obj ->
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val list = extractStringValues(obj.optJSONArray(k))
                        if (list.isNotEmpty()) put(k, list)
                    }
                }
            }

            val detailsObj = root.optJSONObject("championDetails")
            val pbeChampAbilities = LinkedHashMap<String, Pair<String, String>>()
            val champEntries = LinkedHashSet<String>().apply {
                addAll(champCosts.keys)
                addAll(champIcons.keys)
            }.mapNotNull { name ->
                val rawName = name.trim()
                val cleanName = formatChampionDisplayName(rawName)
                if (cleanName.isBlank()) return@mapNotNull null
                val cost = (champCosts[rawName] ?: champCosts[cleanName] ?: 3).coerceIn(1, 7)
                val traits = (champTraits[rawName] ?: champTraits[cleanName]).orEmpty().map { formatRiotAssetLabel(it) }
                val detail = detailsObj?.optJSONObject(rawName) ?: detailsObj?.optJSONObject(cleanName)
                val tierNum = detail?.optInt("tier", 3) ?: 3
                val bestItems = extractStringValues(detail?.opt("items"))
                    .map { formatRiotAssetLabel(it) }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(3)
                val abilityName = detail?.optString("abilityName").orEmpty().trim()
                val abilityDesc = sanitizeTftDescription(detail?.optString("abilityDescription").orEmpty().trim())
                if (abilityName.isNotBlank() || abilityDesc.isNotBlank()) {
                    pbeChampAbilities[cleanName] = abilityName to abilityDesc
                }
                val tier = when {
                    tierNum <= 1 -> TierRank.S
                    tierNum == 2 || cost >= 5 -> TierRank.A
                    cost == 4 -> TierRank.B
                    else -> TierRank.C
                }
                val avg = when {
                    cost >= 7 -> 3.72
                    cost >= 5 -> 3.95
                    cost == 4 -> 4.18
                    else -> 4.42
                }
                val top4 = kotlin.math.round((100.0 - (avg - 1.5) * 18.0).coerceIn(44.0, 74.0) * 10.0) / 10.0
                val slug = cleanName.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_')
                ChampionTierEntry(
                    id = "pbe_champ_$slug",
                    name = cleanName,
                    cost = cost,
                    tier = tier,
                    environment = TftEnvironment.PBE,
                    traits = traits,
                    role = when {
                        cost >= 7 -> "7-Cost Unlockable"
                        cost >= 5 -> "5-Cost Flex"
                        traits.isNotEmpty() -> "${traits.first()} Unit"
                        else -> "Synergy Unit"
                    },
                    avgPlacement = avg,
                    top4Rate = top4,
                    bestItems = bestItems,
                    synergyComps = emptyList(),
                    abilityName = abilityName,
                    abilityDescription = abilityDesc
                )
            }.sortedWith(
                compareBy<ChampionTierEntry> { it.tier.sortOrder }
                    .thenBy { it.avgPlacement }
                    .thenByDescending { it.cost }
                    .thenBy { it.name }
            )

            val itemEntries = mutableListOf<ItemTierEntry>()
            val seenItemNames = LinkedHashSet<String>()
            val pbeItemDescriptions = LinkedHashMap<String, String>()
            val pbeItemComponents = LinkedHashMap<String, List<String>>()
            val itemsArr = root.optJSONArray("items")
            if (itemsArr != null) {
                for (i in 0 until itemsArr.length()) {
                    val obj = itemsArr.optJSONObject(i) ?: continue
                    val setArr = obj.optJSONArray("set")
                    if (setArr != null && setArr.length() > 0) {
                        var hasSet = false
                        for (sIdx in 0 until setArr.length()) {
                            if (setArr.optInt(sIdx, -1) == setNum) {
                                hasSet = true
                                break
                            }
                        }
                        if (!hasSet) continue
                    }
                    val name = formatRiotAssetLabel(obj.optString("name").trim())
                    if (name.isBlank() || !seenItemNames.add(name.lowercase(Locale.US))) continue
                    val combine = extractStringValues(obj.opt("combine")).map { formatRiotAssetLabel(it) }
                    val bonusLines = extractStringValues(obj.opt("bonus"))
                        .map { sanitizeTftDescription(it) }
                        .filter { it.isNotBlank() && it != "-" && it != "—" }
                    val statsArr = obj.optJSONArray("stats")
                    val statTokens = if (statsArr != null) {
                        (0 until statsArr.length()).mapNotNull { sIdx ->
                            val st = statsArr.optJSONObject(sIdx) ?: return@mapNotNull null
                            val rawStatName = st.optString("name").trim().uppercase(Locale.US)
                            val sName = when (rawStatName) {
                                "AR" -> "Armor"
                                "MR" -> "Magic Resist"
                                "HP" -> "Health"
                                "AS" -> "Attack Speed"
                                "DA" -> "Damage Amp"
                                "DR" -> "Durability"
                                "OV" -> "Omnivamp"
                                "CRIT" -> "Crit Chance"
                                "MANA" -> "Mana"
                                else -> rawStatName
                            }
                            val sVal = st.optString("value").trim()
                            if (sName.isNotBlank() && sVal.isNotBlank()) "+$sVal $sName" else null
                        }
                    } else emptyList()
                    val statsSummary = buildList {
                        if (statTokens.isNotEmpty()) add(statTokens.joinToString(", "))
                        bonusLines.forEach { add(it) }
                    }.joinToString(" • ").ifBlank {
                        TftAssetIconResolver.resolveItemDescription(name, TftEnvironment.PBE)
                            ?: "Grants bonus combat stats and passive utility."
                    }
                    pbeItemDescriptions[name] = statsSummary
                    if (combine.isNotEmpty()) pbeItemComponents[name] = combine
                    val tierNum = obj.optInt("tier", 3)
                    val tier = when {
                        tierNum <= 1 -> TierRank.S
                        tierNum == 2 -> TierRank.A
                        tierNum == 3 -> TierRank.B
                        else -> TierRank.C
                    }
                    val avg = when (tier) {
                        TierRank.S -> 3.52
                        TierRank.A -> 3.84
                        TierRank.B -> 4.18
                        TierRank.C -> 4.46
                        TierRank.X -> 4.30
                    }
                    val top4 = kotlin.math.round((100.0 - (avg - 1.5) * 18.0) * 10.0) / 10.0
                    val slug = name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_')
                    val cat = MetaCatalogSyncHelper.classifyItemCategory(name, statsSummary)
                    itemEntries.add(
                        ItemTierEntry(
                            id = "pbe_item_$slug",
                            name = name,
                            tier = tier,
                            environment = TftEnvironment.PBE,
                            category = cat,
                            components = combine,
                            statsSummary = statsSummary,
                            avgPlacement = avg,
                            top4Rate = top4,
                            bestHolders = emptyList()
                        )
                    )
                }
            }

            val preloadedActiveTraitNorms = HashSet<String>().apply {
                addAll(MetaCatalogSyncHelper.buildActiveTraitNormsFromChampions(champEntries))
                traitIcons.keys.forEach { t ->
                    val n = t.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                    if (n.length >= 2) add(n)
                }
            }

            val augEntries = mutableListOf<AugmentTierEntry>()
            val seenAugNames = LinkedHashSet<String>()
            val pbeAugDescriptions = LinkedHashMap<String, String>()
            val augsArr = root.optJSONArray("augments")
            if (augsArr != null) {
                for (i in 0 until augsArr.length()) {
                    val obj = augsArr.optJSONObject(i) ?: continue
                    val rawAugId = obj.optString("id").trim()
                    val name = formatRiotAssetLabel(obj.optString("name").trim())
                    if (name.isBlank()) continue
                    val desc = sanitizeTftDescription(obj.optString("bonus").trim()).ifBlank {
                        TftAssetIconResolver.resolveAugmentDescription(name, TftEnvironment.PBE)
                            ?: "Grants a special combat or economy bonus for your team."
                    }
                    if (MetaCatalogSyncHelper.isForeignTraitOrRetiredEntry(
                            name = name,
                            description = desc,
                            rawId = rawAugId,
                            activeTraitNorms = preloadedActiveTraitNorms,
                            activeSetNumber = setNum
                        )
                    ) {
                        continue
                    }
                    if (!seenAugNames.add(name.lowercase(Locale.US))) continue
                    val augTier = AugmentTier.fromRaw(obj.optString("tier"))
                    pbeAugDescriptions[name] = desc
                    val tierListNum = obj.optInt("tierlist", 3)
                    val tier = when {
                        tierListNum <= 1 -> TierRank.S
                        tierListNum == 2 -> TierRank.A
                        tierListNum == 3 -> TierRank.B
                        else -> TierRank.C
                    }
                    val avg = when (tier) {
                        TierRank.S -> 3.48
                        TierRank.A -> 3.84
                        TierRank.B -> 4.18
                        TierRank.C -> 4.48
                        TierRank.X -> 4.32
                    }
                    val top4 = kotlin.math.round((100.0 - (avg - 1.5) * 18.0) * 10.0) / 10.0
                    val cat = when {
                        name.contains("Crown", true) || name.contains("Crest", true) || name.contains("Emblem", true) ||
                            desc.contains("Emblem", true) -> "Trait / Emblem"
                        desc.contains("gold", true) || desc.contains("XP", false) || desc.contains("reroll", true) -> "Economy / XP"
                        else -> "Combat / Items"
                    }
                    val slug = (obj.optString("id").ifBlank { name })
                        .lowercase(Locale.US)
                        .replace(Regex("[^a-z0-9]+"), "_")
                        .trim('_')
                    augEntries.add(
                        AugmentTierEntry(
                            id = "pbe_aug_$slug",
                            name = name,
                            tier = tier,
                            augmentTier = augTier,
                            environment = TftEnvironment.PBE,
                            category = cat,
                            avgPlacement = avg,
                            top4Rate = top4,
                            description = desc,
                            synergyComps = emptyList()
                        )
                    )
                }
            }

            TftAssetIconResolver.updatePbeSetCatalog(
                championIcons = champIcons,
                championCosts = champCosts,
                championTraits = champTraits,
                traitIcons = traitIcons,
                itemIcons = itemIcons,
                augmentIcons = augmentIcons,
                championAbilities = pbeChampAbilities,
                itemDescriptions = pbeItemDescriptions,
                itemComponents = pbeItemComponents,
                augmentDescriptions = pbeAugDescriptions
            )

            PreloadedSet19PbeCatalogData(
                detectedPbeSet = setLabel,
                champions = champEntries,
                items = itemEntries.sortedWith(compareBy<ItemTierEntry> { it.tier.sortOrder }.thenBy { it.avgPlacement }.thenBy { it.name }),
                augments = augEntries.sortedWith(compareBy<AugmentTierEntry> { it.tier.sortOrder }.thenBy { it.avgPlacement }.thenBy { it.name }),
                championIcons = champIcons,
                traitIcons = traitIcons,
                itemIcons = itemIcons,
                augmentIcons = augmentIcons,
                championCosts = champCosts,
                championTraits = champTraits,
                championAbilities = pbeChampAbilities,
                itemDescriptions = pbeItemDescriptions,
                itemComponents = pbeItemComponents,
                augmentDescriptions = pbeAugDescriptions
            )
        }.getOrNull()
    }

    fun writeBundle(bundle: OfflineMetaBundle): Boolean = synchronized(cacheIoLock) {
        val cleanLive = TftNinjaCompsScraper.sortCompsTierSDown(
            bundle.liveComps.filter { HybridMetaCompsMerger.isAllowedLiveSource(it) }.map { sanitizeCompUnits(it) }
        )
        val cleanPbe = TftNinjaCompsScraper.sortCompsTierSDown(
            bundle.pbeComps.filter { HybridMetaCompsMerger.isAllowedPbeSource(it) }.map { sanitizeCompUnits(it) }
        )
        val cleanLivePatches = bundle.livePatches
            .distinctBy { it.id.trim().lowercase().ifBlank { "${it.environment.name}_${it.version.lowercase()}" } }
        val cleanPbePatches = bundle.pbePatches
            .distinctBy { it.id.trim().lowercase().ifBlank { "${it.environment.name}_${it.version.lowercase()}" } }
        val normalized = bundle.copy(
            cacheVersion = OfflineMetaBundle.CURRENT_CACHE_VERSION,
            liveComps = cleanLive,
            pbeComps = cleanPbe,
            livePatches = cleanLivePatches,
            pbePatches = cleanPbePatches,
            compsSignature = bundle.compsSignature.ifBlank {
                TftNinjaCompsScraper.computeCompsSignature(cleanLive, cleanPbe)
            }
        )
        sharedBundlesByPath[cacheKey] = normalized
        var tmpFile: File? = null
        return@synchronized runCatching {
            val parent = cacheFile.parentFile ?: appContext.filesDir
            if (!parent.exists()) {
                parent.mkdirs()
            }
            tmpFile = File.createTempFile("tft_meta_cache_", ".tmp", parent)
            tmpFile!!.writeText(sharedAdapter.toJson(normalized), Charsets.UTF_8)
            if (cacheFile.exists()) {
                cacheFile.delete()
            }
            val renamed = tmpFile!!.renameTo(cacheFile)
            if (!renamed) {
                tmpFile!!.copyTo(cacheFile, overwrite = true)
                tmpFile!!.delete()
            }
            cacheFile.exists() && cacheFile.length() > 0L
        }.onFailure {
            runCatching { tmpFile?.delete() }
        }.getOrDefault(false)
    }

    fun hasPersistedCache(): Boolean = synchronized(cacheIoLock) {
        cacheFile.exists() && cacheFile.length() > 0L
    }

    companion object {
        private val cacheIoLock = Any()
        private val sharedBundlesByPath = ConcurrentHashMap<String, OfflineMetaBundle>()
        private val sharedMoshi: Moshi by lazy {
            Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
        }
        private val sharedAdapter by lazy {
            sharedMoshi.adapter(OfflineMetaBundle::class.java)
        }
        private const val CACHE_FILE_NAME = "tft_offline_meta_cache_v2.json"
        private const val PRELOAD_ASSET_FILE = "tftacademy_preload.json"
        private const val PBE_PRELOAD_ASSET_FILE = "set19_pbe_catalog_preload.json"
        private const val CATALOG_PRELOAD_ASSET_FILE = "set18_catalog_preload.json"
    }
}
