package com.example.data.repository

import com.example.data.model.AugmentTier
import com.example.data.model.AugmentTierEntry
import com.example.data.model.BalanceChangeEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemCategory
import com.example.data.model.ItemTierEntry
import com.example.data.model.MetaComp
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.model.TraitTierEntry
import com.example.data.network.CDragonSetCatalogSnapshot
import com.example.data.network.MetaTftCatalogStatsSnapshot
import com.example.data.network.TftAcademyCatalogTiers
import com.example.data.network.TftNinjaChampionRecommendation
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.formatChampionDisplayName
import com.example.ui.components.formatRiotAssetLabel
import com.example.ui.components.sanitizeTftDescription
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Keeps LIVE & PBE Set Champions, Items, and Augments synchronized with the latest
 * Riot CommunityDragon + Data Dragon catalogs, TFTAcademy live tierlists, and active compositions.
 */
object MetaCatalogSyncHelper {

    data class LiveCatalogRefreshResult(
        val champions: List<ChampionTierEntry>,
        val traits: List<TraitTierEntry> = emptyList(),
        val items: List<ItemTierEntry>,
        val augments: List<AugmentTierEntry>
    )

    fun refreshLiveCatalog(
        existingChampions: List<ChampionTierEntry>,
        existingItems: List<ItemTierEntry>,
        existingAugments: List<AugmentTierEntry>,
        liveComps: List<MetaComp>,
        liveSetNumber: Int,
        ddragonChampJson: String?,
        ddragonItemJson: String?,
        ddragonAugmentJson: String?,
        academyTiers: TftAcademyCatalogTiers?,
        ninjaChampRecommendations: Map<String, TftNinjaChampionRecommendation> = emptyMap(),
        previousSetNumber: Int? = null,
        cdragonCatalog: CDragonSetCatalogSnapshot? = null,
        latestPatch: PatchUpdateRecord? = null,
        existingTraits: List<TraitTierEntry> = emptyList(),
        ddragonTraitJson: String? = null,
        metaTftCatalogStats: MetaTftCatalogStatsSnapshot? = null
    ): LiveCatalogRefreshResult {
        val setRolledOver = previousSetNumber != null && previousSetNumber != liveSetNumber
        val updatedChampions = applyLatestPatchDeltasToChampions(
            refreshLiveChampions(
                existing = existingChampions,
                liveComps = liveComps,
                liveSetNumber = liveSetNumber,
                ddragonChampJson = ddragonChampJson,
                targetEnv = TftEnvironment.LIVE,
                ninjaChampRecommendations = ninjaChampRecommendations,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog
            ),
            latestPatch = latestPatch
        )
        val updatedTraits = applyLatestPatchDeltasToTraits(
            refreshLiveTraits(
                existing = existingTraits,
                champions = updatedChampions,
                liveComps = liveComps,
                liveSetNumber = liveSetNumber,
                ddragonTraitJson = ddragonTraitJson,
                targetEnv = TftEnvironment.LIVE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog,
                metaTftCatalogStats = metaTftCatalogStats
            ),
            latestPatch = latestPatch
        )
        val activeTraitNorms = buildActiveTraitNorms(updatedTraits, updatedChampions, cdragonCatalog, liveSetNumber)
        val updatedItems = applyLatestPatchDeltasToItems(
            refreshLiveItems(
                existing = existingItems,
                liveComps = liveComps,
                liveSetNumber = liveSetNumber,
                ddragonItemJson = ddragonItemJson,
                academyTiers = academyTiers,
                targetEnv = TftEnvironment.LIVE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog,
                metaTftCatalogStats = metaTftCatalogStats,
                activeTraitNorms = activeTraitNorms
            ),
            latestPatch = latestPatch
        )
        val updatedAugments = applyLatestPatchDeltasToAugments(
            refreshLiveAugments(
                existing = existingAugments,
                liveComps = liveComps,
                liveSetNumber = liveSetNumber,
                ddragonAugmentJson = ddragonAugmentJson,
                academyTiers = academyTiers,
                targetEnv = TftEnvironment.LIVE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog,
                metaTftCatalogStats = metaTftCatalogStats,
                activeTraitNorms = activeTraitNorms
            ),
            latestPatch = latestPatch
        )
        return LiveCatalogRefreshResult(
            champions = updatedChampions,
            traits = updatedTraits,
            items = updatedItems,
            augments = updatedAugments
        )
    }

    fun refreshPbeCatalog(
        existingChampions: List<ChampionTierEntry>,
        existingItems: List<ItemTierEntry>,
        existingAugments: List<AugmentTierEntry>,
        pbeComps: List<MetaComp>,
        academyTiers: TftAcademyCatalogTiers?,
        ninjaChampRecommendations: Map<String, TftNinjaChampionRecommendation> = emptyMap(),
        pbeSetNumber: Int = 19,
        previousPbeSetNumber: Int? = null,
        cdragonCatalog: CDragonSetCatalogSnapshot? = null,
        latestPatch: PatchUpdateRecord? = null,
        existingTraits: List<TraitTierEntry> = emptyList(),
        metaTftCatalogStats: MetaTftCatalogStatsSnapshot? = null
    ): LiveCatalogRefreshResult {
        if (pbeComps.isEmpty() && academyTiers == null && ninjaChampRecommendations.isEmpty() &&
            cdragonCatalog == null && latestPatch == null && metaTftCatalogStats?.fetchedFromNetwork != true
        ) {
            return LiveCatalogRefreshResult(
                champions = existingChampions,
                traits = existingTraits,
                items = existingItems,
                augments = existingAugments
            )
        }
        val setRolledOver = previousPbeSetNumber != null && previousPbeSetNumber != pbeSetNumber
        val updatedChampions = applyLatestPatchDeltasToChampions(
            refreshLiveChampions(
                existing = existingChampions,
                liveComps = pbeComps,
                liveSetNumber = pbeSetNumber,
                ddragonChampJson = null,
                targetEnv = TftEnvironment.PBE,
                ninjaChampRecommendations = ninjaChampRecommendations,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog
            ),
            latestPatch = latestPatch
        )
        val updatedTraits = applyLatestPatchDeltasToTraits(
            refreshLiveTraits(
                existing = existingTraits,
                champions = updatedChampions,
                liveComps = pbeComps,
                liveSetNumber = pbeSetNumber,
                ddragonTraitJson = null,
                targetEnv = TftEnvironment.PBE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog,
                metaTftCatalogStats = metaTftCatalogStats
            ),
            latestPatch = latestPatch
        )
        val activeTraitNorms = buildActiveTraitNorms(updatedTraits, updatedChampions, cdragonCatalog, pbeSetNumber)
        val updatedItems = applyLatestPatchDeltasToItems(
            refreshLiveItems(
                existing = existingItems,
                liveComps = pbeComps,
                liveSetNumber = pbeSetNumber,
                ddragonItemJson = null,
                academyTiers = academyTiers,
                targetEnv = TftEnvironment.PBE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog,
                metaTftCatalogStats = metaTftCatalogStats,
                activeTraitNorms = activeTraitNorms
            ),
            latestPatch = latestPatch
        )
        val updatedAugments = applyLatestPatchDeltasToAugments(
            refreshLiveAugments(
                existing = existingAugments,
                liveComps = pbeComps,
                liveSetNumber = pbeSetNumber,
                ddragonAugmentJson = null,
                academyTiers = academyTiers,
                targetEnv = TftEnvironment.PBE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog,
                metaTftCatalogStats = metaTftCatalogStats,
                activeTraitNorms = activeTraitNorms
            ),
            latestPatch = latestPatch
        )
        return LiveCatalogRefreshResult(
            champions = updatedChampions,
            traits = updatedTraits,
            items = updatedItems,
            augments = updatedAugments
        )
    }

    private fun refreshLiveChampions(
        existing: List<ChampionTierEntry>,
        liveComps: List<MetaComp>,
        liveSetNumber: Int,
        ddragonChampJson: String?,
        targetEnv: TftEnvironment = TftEnvironment.LIVE,
        ninjaChampRecommendations: Map<String, TftNinjaChampionRecommendation> = emptyMap(),
        setRolledOver: Boolean = false,
        cdragonCatalog: CDragonSetCatalogSnapshot? = null
    ): List<ChampionTierEntry> {
        val compsByUnit = LinkedHashMap<String, MutableList<MetaComp>>()
        val itemFreqByUnit = LinkedHashMap<String, MutableMap<String, Int>>()
        val costByUnit = LinkedHashMap<String, Int>()
        val displayNameByUnit = LinkedHashMap<String, String>()

        val normalizedNinjaRecs = LinkedHashMap<String, TftNinjaChampionRecommendation>()
        ninjaChampRecommendations.forEach { (rawKey, rec) ->
            val cleanName = formatChampionDisplayName(rec.championName.ifBlank { rawKey })
            val norm = normKey(cleanName)
            if (norm.isNotBlank()) {
                normalizedNinjaRecs[norm] = rec
                displayNameByUnit.putIfAbsent(norm, cleanName)
            }
        }

        liveComps.forEach { comp ->
            comp.coreUnits.forEach { unit ->
                val cleanUnit = formatChampionDisplayName(unit)
                val norm = normKey(cleanUnit)
                if (norm.isNotBlank()) {
                    displayNameByUnit.putIfAbsent(norm, cleanUnit)
                    compsByUnit.getOrPut(norm) { mutableListOf() }.add(comp)
                }
            }
            comp.hexPlacements.forEach { p ->
                val cleanUnit = formatChampionDisplayName(p.unitName)
                val norm = normKey(cleanUnit)
                if (norm.isNotBlank()) {
                    displayNameByUnit.putIfAbsent(norm, cleanUnit)
                    if (p.cost in 1..7) costByUnit.putIfAbsent(norm, p.cost)
                    if (compsByUnit[norm]?.none { it.id == comp.id } != false) {
                        compsByUnit.getOrPut(norm) { mutableListOf() }.add(comp)
                    }
                    val counts = itemFreqByUnit.getOrPut(norm) { LinkedHashMap() }
                    val weight = if (p.isCarry) 2 else 1
                    p.items.forEach { rawItem ->
                        val label = formatRiotAssetLabel(rawItem).ifBlank { rawItem.trim() }
                        if (label.isNotBlank()) counts[label] = (counts[label] ?: 0) + weight
                    }
                }
            }
        }

        val hasSyncedNinjaComps = liveComps.isNotEmpty() || normalizedNinjaRecs.isNotEmpty()

        fun resolveNinjaItemsFor(norm: String, fallback: List<String>): List<String> {
            val merged = LinkedHashMap<String, Int>()
            // 1. Direct tft.ninja champion/unit page item recommendations
            normalizedNinjaRecs[norm]?.recommendedItems.orEmpty().forEachIndexed { idx, rawItem ->
                val label = formatRiotAssetLabel(rawItem).ifBlank { rawItem.trim() }
                if (label.isNotBlank()) {
                    val weight = (12 - idx).coerceAtLeast(3)
                    merged[label] = (merged[label] ?: 0) + weight
                }
            }
            // 2. Per-unit items from tft.ninja meta comps
            itemFreqByUnit[norm]?.forEach { (label, freq) ->
                merged[label] = (merged[label] ?: 0) + freq * 3
            }
            val ranked = merged.entries
                .sortedByDescending { it.value }
                .map { it.key }
                .distinct()
                .take(6)
            return if (ranked.isNotEmpty()) ranked else fallback
        }

        fun resolveNinjaCompTitlesFor(norm: String): List<String> {
            val fromComps = compsByUnit[norm].orEmpty()
                .sortedWith(compareBy<MetaComp> { it.tier.sortOrder }.thenBy { it.avgPlacement })
                .map { it.title }
            val fromSite = normalizedNinjaRecs[norm]?.recommendedCompTitles.orEmpty()
            return (fromComps + fromSite).distinct().take(6)
        }

        val byNormName = LinkedHashMap<String, ChampionTierEntry>()
        val existingByNorm = existing.associateBy { normKey(it.name) }
        val cdragonChamps = cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }?.champions.orEmpty()
        val hasAuthoritativeSetReplacement = cdragonChamps.size >= 30
        val shouldPurgeRetiredChamps = setRolledOver || hasAuthoritativeSetReplacement
        val activeSetNorms = if (shouldPurgeRetiredChamps) {
            HashSet<String>().apply {
                cdragonChamps.forEach { add(normKey(it.name)) }
                displayNameByUnit.keys.forEach { add(it) }
            }
        } else {
            emptySet()
        }

        // Compute authoritative trait norms from CDragon (when matching liveSetNumber) so
        // retired-set champions (e.g., Set 18 Riftbeast/Greenfather/Blackthorn/Blossom/Avatar)
        // are ALWAYS pruned even if a previous cache was poisoned, while future sets that
        // legitimately re-use any trait name are never blocked.
        val cdragonActiveTraitNorms = HashSet<String>().apply {
            cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }?.let { snap ->
                snap.traits.forEach { t -> normKey(cleanTraitDisplayName(t.name)).takeIf { it.length >= 2 }?.let(::add) }
                snap.champions.forEach { c -> c.traits.forEach { t -> normKey(cleanTraitDisplayName(t)).takeIf { it.length >= 2 }?.let(::add) } }
            }
        }

        // 1. Keep existing champions unless they belong to a foreign/retired set, the Set rolled over, or an authoritative CDragon roster replaces them
        existing.forEach { champ ->
            val norm = normKey(champ.name)
            if (isForeignSetChampion(champ, liveSetNumber, cdragonActiveTraitNorms) && !displayNameByUnit.containsKey(norm)) {
                return@forEach
            }
            if (shouldPurgeRetiredChamps && activeSetNorms.isNotEmpty() && !activeSetNorms.contains(norm)) {
                return@forEach
            }
            val matchedComps = compsByUnit[norm].orEmpty()
            val ninjaRec = normalizedNinjaRecs[norm]
            val carryCount = matchedComps.count { normKey(it.carryName) == norm }
            val topItems = resolveNinjaItemsFor(norm, fallback = champ.bestItems)

            val updatedTier = ninjaRec?.tier ?: when {
                carryCount > 0 && matchedComps.any { it.tier == TierRank.S } -> TierRank.S
                carryCount > 0 -> TierRank.S
                matchedComps.isNotEmpty() -> matchedComps.minBy { it.tier.sortOrder }.tier
                else -> champ.tier
            }
            val updatedAvg = ninjaRec?.avgPlacement ?: if (matchedComps.isNotEmpty()) {
                val base = matchedComps.map { it.avgPlacement }.average() - if (carryCount > 0) 0.12 else 0.0
                (base.coerceIn(3.15, 4.75) * 100.0).roundToInt() / 100.0
            } else {
                champ.avgPlacement
            }
            val updatedTop4 = ninjaRec?.top4Rate ?: if (matchedComps.isNotEmpty()) {
                ((100.0 - (updatedAvg - 1.5) * 18.0).coerceIn(44.0, 74.0) * 10.0).roundToInt() / 10.0
            } else {
                champ.top4Rate
            }

            // Strictly replace synergyComps with tft.ninja comps so non-tft.ninja comp titles never leak in
            val resolvedSynergies = if (hasSyncedNinjaComps) {
                resolveNinjaCompTitlesFor(norm)
            } else {
                emptyList()
            }

            val cleanChampName = formatChampionDisplayName(champ.name).ifBlank { champ.name }
            val resolvedAbility = TftAssetIconResolver.resolveChampionAbility(cleanChampName, targetEnv)
            val resolvedAbilityName = champ.abilityName.trim().ifBlank { resolvedAbility?.first.orEmpty() }
            val resolvedAbilityDesc = sanitizeTftDescription(champ.abilityDescription)
                .ifBlank { resolvedAbility?.second.orEmpty() }
            byNormName[norm] = champ.copy(
                name = cleanChampName,
                tier = updatedTier,
                avgPlacement = updatedAvg,
                top4Rate = updatedTop4,
                traits = champ.traits.map { formatRiotAssetLabel(it) }.filter { it.isNotBlank() },
                bestItems = topItems.map { formatRiotAssetLabel(it) }.filter { it.isNotBlank() }.distinct(),
                synergyComps = resolvedSynergies,
                abilityName = resolvedAbilityName,
                abilityDescription = resolvedAbilityDesc
            )
        }

        // Ensure every champion referenced in tft.ninja comps or champion recommendations exists in catalog
        val envPrefix = if (targetEnv == TftEnvironment.PBE) "pbe" else "live"
        displayNameByUnit.forEach { (norm, rawDisplayName) ->
            if (byNormName.containsKey(norm)) return@forEach
            val displayName = formatChampionDisplayName(rawDisplayName).ifBlank { rawDisplayName }
            val matchedComps = compsByUnit[norm].orEmpty()
            val ninjaRec = normalizedNinjaRecs[norm]
            val cost = costByUnit[norm]
                ?: TftAssetIconResolver.getChampionCost(displayName, targetEnv)
                ?: 3
            val traits = TftAssetIconResolver.getChampionTraits(displayName, targetEnv).map { formatRiotAssetLabel(it) }
            val isCarry = matchedComps.any { normKey(it.carryName) == norm }
            val tier = ninjaRec?.tier ?: when {
                isCarry -> TierRank.S
                matchedComps.isNotEmpty() -> matchedComps.minBy { it.tier.sortOrder }.tier
                cost >= 4 -> TierRank.A
                else -> TierRank.B
            }
            val avg = ninjaRec?.avgPlacement ?: if (matchedComps.isNotEmpty()) {
                (matchedComps.map { it.avgPlacement }.average().coerceIn(3.15, 4.75) * 100.0).roundToInt() / 100.0
            } else {
                if (cost >= 4) 3.92 else 4.22
            }
            val top4 = ninjaRec?.top4Rate ?: avgToTop4(avg)
            val resolvedAbility = TftAssetIconResolver.resolveChampionAbility(displayName, targetEnv)
            byNormName[norm] = ChampionTierEntry(
                id = "${envPrefix}_$norm",
                name = displayName,
                cost = cost.coerceIn(1, 7),
                tier = tier,
                environment = targetEnv,
                traits = traits,
                role = when {
                    cost >= 7 -> "7-Cost Unlockable"
                    isCarry -> "Carry"
                    cost >= 4 -> "Flex Carry"
                    else -> "Core Unit"
                },
                avgPlacement = avg,
                top4Rate = top4,
                bestItems = resolveNinjaItemsFor(norm, fallback = emptyList()),
                synergyComps = resolveNinjaCompTitlesFor(norm),
                abilityName = resolvedAbility?.first.orEmpty(),
                abilityDescription = resolvedAbility?.second.orEmpty()
            )
        }

        // Merge authoritative live/PBE Set champions from CommunityDragon (captures new sets, unlockables, hotfix abilities/traits)
        cdragonChamps.forEach { rec ->
            val name = formatChampionDisplayName(rec.name).ifBlank { rec.name }
            val norm = normKey(name)
            if (norm.isBlank()) return@forEach
            val matchedComps = compsByUnit[norm].orEmpty()
            val ninjaRec = normalizedNinjaRecs[norm]
            val existingEntry = byNormName[norm] ?: existingByNorm[norm]
            val cost = rec.cost.coerceIn(1, 7)
            val traits = rec.traits.ifEmpty { existingEntry?.traits.orEmpty() }
            val abilityName = rec.abilityName.ifBlank { existingEntry?.abilityName.orEmpty() }
            val abilityDesc = rec.abilityDescription.ifBlank { existingEntry?.abilityDescription.orEmpty() }
            if (existingEntry != null && byNormName.containsKey(norm)) {
                byNormName[norm] = existingEntry.copy(
                    cost = cost,
                    traits = traits,
                    abilityName = abilityName,
                    abilityDescription = abilityDesc
                )
            } else {
                val isCarry = matchedComps.any { normKey(it.carryName) == norm }
                val tier = ninjaRec?.tier ?: existingEntry?.tier ?: when {
                    isCarry -> TierRank.S
                    matchedComps.isNotEmpty() -> matchedComps.minBy { it.tier.sortOrder }.tier
                    cost >= 5 -> TierRank.A
                    else -> TierRank.B
                }
                val avg = ninjaRec?.avgPlacement ?: existingEntry?.avgPlacement ?: when {
                    matchedComps.isNotEmpty() -> (matchedComps.map { it.avgPlacement }.average().coerceIn(3.15, 4.75) * 100.0).roundToInt() / 100.0
                    cost >= 7 -> 3.72
                    cost >= 5 -> 3.92
                    cost == 4 -> 4.08
                    else -> 4.24
                }
                val top4 = ninjaRec?.top4Rate ?: avgToTop4(avg)
                byNormName[norm] = ChampionTierEntry(
                    id = "${envPrefix}_$norm",
                    name = name,
                    cost = cost,
                    tier = tier,
                    environment = targetEnv,
                    traits = traits,
                    role = when {
                        cost >= 7 -> "7-Cost Unlockable"
                        isCarry -> "Carry"
                        cost >= 5 -> "5-Cost Flex"
                        traits.isNotEmpty() -> "${traits.first()} Unit"
                        else -> "Trait Unit"
                    },
                    avgPlacement = avg,
                    top4Rate = top4,
                    bestItems = resolveNinjaItemsFor(norm, fallback = existingEntry?.bestItems.orEmpty()),
                    synergyComps = resolveNinjaCompTitlesFor(norm),
                    abilityName = abilityName,
                    abilityDescription = abilityDesc
                )
            }
        }

        // Merge any newly added active-set champions from Data Dragon
        if (!ddragonChampJson.isNullOrBlank()) {
            val setToken = "TFT${liveSetNumber}_"
            runCatching {
                val data = JSONObject(ddragonChampJson).optJSONObject("data") ?: return@runCatching
                val keys = data.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = data.optJSONObject(key) ?: continue
                    val id = obj.optString("id", key)
                    val fullImg = obj.optJSONObject("image")?.optString("full").orEmpty()
                    if (!id.startsWith(setToken, ignoreCase = true) && !fullImg.contains("TFT_Set$liveSetNumber", ignoreCase = true)) {
                        continue
                    }
                    val rawName = obj.optString("name").trim()
                    val name = formatChampionDisplayName(rawName)
                    if (name.isBlank() || name.contains("null", ignoreCase = true)) continue
                    val norm = normKey(name)
                    if (byNormName.containsKey(norm)) continue
                    val cost = obj.optInt("tier", obj.optInt("cost", 3)).coerceIn(1, 7)
                    val traits = TftAssetIconResolver.getChampionTraits(name, targetEnv).map { formatRiotAssetLabel(it) }
                    val matchedComps = compsByUnit[norm].orEmpty()
                    val resolvedAbility = TftAssetIconResolver.resolveChampionAbility(name, targetEnv)
                    byNormName[norm] = ChampionTierEntry(
                        id = "${envPrefix}_$norm",
                        name = name,
                        cost = cost,
                        tier = if (matchedComps.isNotEmpty()) matchedComps.minBy { it.tier.sortOrder }.tier else if (cost >= 4) TierRank.A else TierRank.B,
                        environment = targetEnv,
                        traits = traits,
                        role = if (cost >= 7) "7-Cost Unlockable" else if (cost >= 4) "Carry" else "Trait Unit",
                        avgPlacement = if (cost >= 4) 3.92 else 4.22,
                        top4Rate = if (cost >= 4) 56.4 else 51.0,
                        bestItems = resolveNinjaItemsFor(norm, fallback = emptyList()),
                        synergyComps = resolveNinjaCompTitlesFor(norm),
                        abilityName = resolvedAbility?.first.orEmpty(),
                        abilityDescription = resolvedAbility?.second.orEmpty()
                    )
                }
            }
        }

        return byNormName.values.sortedWith(
            compareBy<ChampionTierEntry> { it.tier.sortOrder }
                .thenBy { it.avgPlacement }
                .thenByDescending { it.cost }
                .thenBy { it.name }
        )
    }

    private fun refreshLiveItems(
        existing: List<ItemTierEntry>,
        liveComps: List<MetaComp>,
        liveSetNumber: Int,
        ddragonItemJson: String?,
        academyTiers: TftAcademyCatalogTiers?,
        targetEnv: TftEnvironment = TftEnvironment.LIVE,
        setRolledOver: Boolean = false,
        cdragonCatalog: CDragonSetCatalogSnapshot? = null,
        metaTftCatalogStats: MetaTftCatalogStatsSnapshot? = null,
        activeTraitNorms: Set<String> = emptySet()
    ): List<ItemTierEntry> {
        val holdersByItem = LinkedHashMap<String, MutableList<String>>()
        val compStatsByItem = LinkedHashMap<String, MutableList<MetaComp>>()
        liveComps.forEach { comp ->
            comp.hexPlacements.forEach { p ->
                val cleanHolder = formatChampionDisplayName(p.unitName).ifBlank { p.unitName }
                p.items.forEach { rawItem ->
                    val label = formatRiotAssetLabel(rawItem)
                    if (TftAssetIconResolver.isBoardPropOrInstrument(label)) return@forEach
                    val normRaw = normKey(rawItem)
                    val normLabel = normKey(label)
                    if (normRaw.isNotBlank()) {
                        holdersByItem.getOrPut(normRaw) { mutableListOf() }.add(cleanHolder)
                        compStatsByItem.getOrPut(normRaw) { mutableListOf() }.add(comp)
                    }
                    if (normLabel.isNotBlank() && normLabel != normRaw) {
                        holdersByItem.getOrPut(normLabel) { mutableListOf() }.add(cleanHolder)
                        compStatsByItem.getOrPut(normLabel) { mutableListOf() }.add(comp)
                    }
                }
            }
        }

        val cdragonItems = cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }?.items.orEmpty()
        val cdragonItemNorms = cdragonItems.mapTo(HashSet()) { normKey(it.name) }
        val metaItemStats = metaTftCatalogStats?.itemsByNormKey.orEmpty()
        val academyItemNorms = academyTiers?.itemTiersByKey?.keys.orEmpty()
        val hasAuthoritativeItemCatalog = metaItemStats.size >= 15 ||
            academyItemNorms.size >= 15 ||
            cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }?.hasAuthoritativeSetItemList == true ||
            cdragonItems.size >= 30
        val authoritativeItemNorms = if (hasAuthoritativeItemCatalog) {
            HashSet<String>().apply {
                addAll(cdragonItemNorms)
                addAll(metaItemStats.keys)
                addAll(academyItemNorms)
                addAll(compStatsByItem.keys)
            }
        } else {
            emptySet()
        }

        fun resolveItemRanking(norm: String, fallbackTier: TierRank, fallbackAvg: Double, fallbackTop4: Double): Triple<TierRank, Double, Double> {
            val mt = metaItemStats[norm]
            val apiTier = academyTiers?.itemTiersByKey?.get(norm)
            val matchedComps = compStatsByItem[norm].orEmpty().distinctBy { it.id }
            return when {
                mt != null -> Triple(apiTier ?: mt.tier, mt.avgPlacement, mt.top4Rate)
                apiTier != null -> {
                    val avg = if (matchedComps.isNotEmpty()) {
                        ((matchedComps.map { it.avgPlacement }.average() * 0.4 + tierToAvg(apiTier) * 0.6) * 100.0).roundToInt() / 100.0
                    } else tierToAvg(apiTier)
                    Triple(apiTier, avg, avgToTop4(avg))
                }
                matchedComps.isNotEmpty() -> {
                    val avg = (matchedComps.map { it.avgPlacement }.average().coerceIn(3.35, 4.75) * 100.0).roundToInt() / 100.0
                    val tier = when {
                        avg <= 3.85 || matchedComps.count { it.tier == TierRank.S } >= 2 -> TierRank.S
                        avg <= 4.18 -> TierRank.A
                        avg <= 4.48 -> TierRank.B
                        else -> TierRank.C
                    }
                    Triple(tier, avg, avgToTop4(avg))
                }
                else -> Triple(fallbackTier, fallbackAvg, fallbackTop4)
            }
        }

        val byNormName = LinkedHashMap<String, ItemTierEntry>()
        existing.forEach { item ->
            val cleanName = formatRiotAssetLabel(item.name).ifBlank { item.name }
            if (TftAssetIconResolver.isBoardPropOrInstrument(cleanName)) return@forEach
            val norm = normKey(cleanName)
            if (norm.isBlank()) return@forEach
            // Always purge foreign-set IDs and emblems referencing traits not in the active set
            if (isForeignTraitOrRetiredEntry(cleanName, item.statsSummary, item.id, activeTraitNorms, liveSetNumber)) {
                return@forEach
            }
            // Drop retired-set emblems on rollover even if activeTraitNorms is small
            if (setRolledOver && cleanName.contains("Emblem", ignoreCase = true) &&
                cdragonItemNorms.isNotEmpty() && !cdragonItemNorms.contains(norm) &&
                academyTiers?.itemTiersByKey?.containsKey(norm) != true &&
                !metaItemStats.containsKey(norm)
            ) {
                return@forEach
            }
            // Whenever authoritative current-set item data is synced, automatically prune stale items not in the current set
            if (hasAuthoritativeItemCatalog && authoritativeItemNorms.isNotEmpty() && !authoritativeItemNorms.contains(norm)) {
                return@forEach
            }
            val (newTier, newAvg, newTop4) = resolveItemRanking(norm, item.tier, item.avgPlacement, item.top4Rate)
            val holders = holdersByItem[norm]?.distinct()?.take(4).orEmpty()
                .ifEmpty { item.bestHolders.map { formatChampionDisplayName(it) }.filter { it.isNotBlank() } }
            val cleanedSummary = sanitizeTftDescription(item.statsSummary)
            val resolvedSummary = if (cleanedSummary.isBlank() || isGenericFallbackDescription(cleanedSummary)) {
                TftAssetIconResolver.resolveItemDescription(cleanName, targetEnv)
                    ?: buildDescriptiveItemFallback(cleanName, item.category)
            } else {
                cleanedSummary
            }
            val resolvedComponents = item.components
                .map { formatRiotAssetLabel(it) }
                .filter { it.isNotBlank() }
                .ifEmpty { TftAssetIconResolver.resolveItemComponents(cleanName, targetEnv) }
            byNormName[norm] = item.copy(
                name = cleanName,
                tier = newTier,
                avgPlacement = newAvg,
                top4Rate = newTop4,
                components = resolvedComponents,
                statsSummary = resolvedSummary,
                bestHolders = holders
            )
        }

        // Merge any new active Set items from Data Dragon or TFTAcademy
        if (!ddragonItemJson.isNullOrBlank()) {
            val setPrefix = "TFT${liveSetNumber}_Item_"
            runCatching {
                val data = JSONObject(ddragonItemJson).optJSONObject("data") ?: return@runCatching
                val keys = data.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!key.startsWith(setPrefix, ignoreCase = true) && !key.startsWith("TFT_Item_", ignoreCase = true)) {
                        continue
                    }
                    if (key.contains("Consumable", true) || key.contains("Debug", true) ||
                        key.contains("Tutorial", true) || key.contains("Corrupted", true)
                    ) {
                        continue
                    }
                    val obj = data.optJSONObject(key) ?: continue
                    val rawName = obj.optString("name").trim()
                    val name = formatRiotAssetLabel(rawName)
                    if (name.isBlank() || name.contains("null", true)) continue
                    val norm = normKey(name)
                    if (byNormName.containsKey(norm)) continue

                    // Skip obsolete Set emblems or foreign-trait items
                    val ddDescPreview = sanitizeTftDescription(obj.optString("desc").ifBlank { obj.optString("description") })
                    if (isForeignTraitOrRetiredEntry(name, ddDescPreview, key, activeTraitNorms, liveSetNumber)) {
                        continue
                    }
                    if (name.contains("Emblem", true) &&
                        !key.startsWith(setPrefix, true) &&
                        academyTiers?.itemTiersByKey?.containsKey(norm) != true
                    ) {
                        continue
                    }

                    val tier = academyTiers?.itemTiersByKey?.get(norm) ?: TierRank.B
                    val avg = tierToAvg(tier)
                    val ddDesc = sanitizeTftDescription(
                        obj.optString("desc").ifBlank { obj.optString("description") }
                    )
                    val category = classifyItemCategory(name, ddDesc)
                    val resolvedSummary = ddDesc.takeIf { it.isNotBlank() && !isGenericFallbackDescription(it) }
                        ?: TftAssetIconResolver.resolveItemDescription(name, TftEnvironment.LIVE)
                        ?: buildDescriptiveItemFallback(name, category)
                    byNormName[norm] = ItemTierEntry(
                        id = "live_item_$norm",
                        name = name,
                        tier = tier,
                        environment = TftEnvironment.LIVE,
                        category = category,
                        components = TftAssetIconResolver.resolveItemComponents(name, TftEnvironment.LIVE),
                        statsSummary = resolvedSummary,
                        avgPlacement = avg,
                        top4Rate = avgToTop4(avg),
                        bestHolders = holdersByItem[norm]?.distinct()?.take(4).orEmpty()
                    )
                }
            }
        }

        // Merge any new active Set items from CommunityDragon (new emblems, set items, artifacts)
        val itemPrefix = if (targetEnv == TftEnvironment.PBE) "pbe_item" else "live_item"
        cdragonItems.forEach { rec ->
            if (TftAssetIconResolver.isBoardPropOrInstrument(rec.name) ||
                TftAssetIconResolver.isBoardPropOrInstrument(rec.apiName)
            ) return@forEach
            if (isForeignTraitOrRetiredEntry(rec.name, rec.description, rec.apiName, activeTraitNorms, liveSetNumber)) {
                return@forEach
            }
            val norm = normKey(rec.name)
            if (norm.isBlank()) return@forEach
            val existingItem = byNormName[norm]
            if (existingItem != null) {
                // Always apply authoritative CommunityDragon description, recipe & category updates so live buffs/nerfs/reworks propagate automatically
                val freshDesc = rec.description.takeIf { it.isNotBlank() && !isGenericFallbackDescription(it) }
                val upgradedDesc = freshDesc ?: existingItem.statsSummary
                val upgradedComps = if (rec.components.isNotEmpty()) rec.components else existingItem.components
                val upgradedCategory = classifyItemCategory(rec.name, upgradedDesc)
                if (upgradedDesc != existingItem.statsSummary ||
                    upgradedComps != existingItem.components ||
                    upgradedCategory != existingItem.category
                ) {
                    byNormName[norm] = existingItem.copy(
                        statsSummary = upgradedDesc,
                        components = upgradedComps,
                        category = upgradedCategory
                    )
                }
                return@forEach
            }
            if (!rec.isCurrentSetSpecific &&
                academyTiers?.itemTiersByKey?.containsKey(norm) != true &&
                !metaItemStats.containsKey(norm) &&
                rec.components.isEmpty()
            ) {
                return@forEach
            }
            val (tier, avg, top4) = resolveItemRanking(norm, TierRank.B, tierToAvg(TierRank.B), avgToTop4(tierToAvg(TierRank.B)))
            val category = classifyItemCategory(rec.name, rec.description)
            val summary = rec.description.takeIf { it.isNotBlank() && !isGenericFallbackDescription(it) }
                ?: TftAssetIconResolver.resolveItemDescription(rec.name, targetEnv)
                ?: buildDescriptiveItemFallback(rec.name, category)
            byNormName[norm] = ItemTierEntry(
                id = "${itemPrefix}_$norm",
                name = rec.name,
                tier = tier,
                environment = targetEnv,
                category = category,
                components = rec.components.ifEmpty { TftAssetIconResolver.resolveItemComponents(rec.name, targetEnv) },
                statsSummary = summary,
                avgPlacement = avg,
                top4Rate = top4,
                bestHolders = holdersByItem[norm]?.distinct()?.take(4).orEmpty()
            )
        }

        // Guarantee any item listed in TFTAcademy item tierlist is represented
        academyTiers?.itemTiersByKey?.forEach { (rawOrNorm, rank) ->
            val label = formatRiotAssetLabel(rawOrNorm)
            if (TftAssetIconResolver.isBoardPropOrInstrument(label)) return@forEach
            val norm = normKey(label)
            if (norm.isBlank() || byNormName.containsKey(norm)) return@forEach
            if (rawOrNorm == norm) return@forEach // skip duplicate normalized keys; only iterate raw IDs
            val resolvedDesc = TftAssetIconResolver.resolveItemDescription(label, targetEnv)
            if (isForeignTraitOrRetiredEntry(label, resolvedDesc.orEmpty(), rawOrNorm, activeTraitNorms, liveSetNumber)) {
                return@forEach
            }
            val (tier, avg, top4) = resolveItemRanking(norm, rank, tierToAvg(rank), avgToTop4(tierToAvg(rank)))
            val category = classifyItemCategory(label, resolvedDesc.orEmpty())
            byNormName[norm] = ItemTierEntry(
                id = "${itemPrefix}_$norm",
                name = label,
                tier = tier,
                environment = targetEnv,
                category = category,
                components = TftAssetIconResolver.resolveItemComponents(label, targetEnv),
                statsSummary = resolvedDesc ?: buildDescriptiveItemFallback(label, category),
                avgPlacement = avg,
                top4Rate = top4,
                bestHolders = holdersByItem[norm]?.distinct()?.take(4).orEmpty()
            )
        }

        return byNormName.values.sortedWith(
            compareBy<ItemTierEntry> { it.tier.sortOrder }
                .thenBy { it.avgPlacement }
                .thenBy { it.name }
        )
    }

    private fun refreshLiveAugments(
        existing: List<AugmentTierEntry>,
        liveComps: List<MetaComp>,
        liveSetNumber: Int,
        ddragonAugmentJson: String?,
        academyTiers: TftAcademyCatalogTiers?,
        targetEnv: TftEnvironment = TftEnvironment.LIVE,
        setRolledOver: Boolean = false,
        cdragonCatalog: CDragonSetCatalogSnapshot? = null,
        metaTftCatalogStats: MetaTftCatalogStatsSnapshot? = null,
        activeTraitNorms: Set<String> = emptySet()
    ): List<AugmentTierEntry> {
        val compsByAugment = LinkedHashMap<String, MutableList<MetaComp>>()
        liveComps.forEach { comp ->
            comp.augmentPriorities.forEach { aug ->
                val n1 = normKey(aug)
                val n2 = normKey(formatRiotAssetLabel(aug))
                if (n1.isNotBlank()) compsByAugment.getOrPut(n1) { mutableListOf() }.add(comp)
                if (n2.isNotBlank() && n2 != n1) compsByAugment.getOrPut(n2) { mutableListOf() }.add(comp)
            }
        }

        val activeCDragon = cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }
        val cdragonAugs = activeCDragon?.augments.orEmpty()
        val cdragonAugNorms = cdragonAugs.mapTo(HashSet()) { normKey(it.name) }
        val metaAugStats = metaTftCatalogStats?.augmentsByNormKey.orEmpty()
        val academyAugNorms = academyTiers?.augmentTiersByKey?.keys.orEmpty()
        val hasAuthoritativeAugCatalog = metaAugStats.size >= 25 ||
            academyAugNorms.size >= 25 ||
            activeCDragon?.hasAuthoritativeSetAugmentList == true
        val authoritativeAugNorms = if (hasAuthoritativeAugCatalog || setRolledOver) {
            HashSet<String>().apply {
                addAll(metaAugStats.keys)
                addAll(academyAugNorms)
                addAll(compsByAugment.keys)
                if (activeCDragon?.hasAuthoritativeSetAugmentList == true) {
                    addAll(cdragonAugNorms)
                } else {
                    cdragonAugs.forEach { rec ->
                        if (rec.isCurrentSetSpecific || (setRolledOver && metaAugStats.isEmpty() && academyAugNorms.isEmpty())) {
                            add(normKey(rec.name))
                        }
                    }
                }
            }
        } else {
            emptySet()
        }

        fun resolveAugmentRanking(norm: String, fallbackTier: TierRank, fallbackAvg: Double, fallbackTop4: Double): Triple<TierRank, Double, Double> {
            val mt = metaAugStats[norm]
            val apiTier = academyTiers?.augmentTiersByKey?.get(norm)
            val matchedComps = compsByAugment[norm].orEmpty().distinctBy { it.id }
            return when {
                mt != null -> Triple(apiTier ?: mt.tier, mt.avgPlacement, mt.top4Rate)
                apiTier != null -> {
                    val avg = if (matchedComps.isNotEmpty()) {
                        ((matchedComps.map { it.avgPlacement }.average() * 0.35 + tierToAvg(apiTier) * 0.65) * 100.0).roundToInt() / 100.0
                    } else tierToAvg(apiTier)
                    Triple(apiTier, avg, avgToTop4(avg))
                }
                matchedComps.isNotEmpty() -> {
                    val avg = (matchedComps.map { it.avgPlacement }.average().coerceIn(3.35, 4.75) * 100.0).roundToInt() / 100.0
                    val tier = when {
                        avg <= 3.85 || matchedComps.count { it.tier == TierRank.S } >= 2 -> TierRank.S
                        avg <= 4.18 -> TierRank.A
                        avg <= 4.48 -> TierRank.B
                        else -> TierRank.C
                    }
                    Triple(tier, avg, avgToTop4(avg))
                }
                else -> Triple(fallbackTier, fallbackAvg, fallbackTop4)
            }
        }

        val byNormName = LinkedHashMap<String, AugmentTierEntry>()
        existing.forEach { aug ->
            val cleanName = formatRiotAssetLabel(aug.name).ifBlank { aug.name }
            val norm = normKey(cleanName)
            if (norm.isBlank()) return@forEach
            // Always drop augments from retired sets (e.g. Set 18's Consuming Flora, DA_18_*, Elderwood Crest, etc.)
            if (isForeignTraitOrRetiredEntry(cleanName, aug.description, aug.id, activeTraitNorms, liveSetNumber)) {
                return@forEach
            }
            // Whenever authoritative current-set augment data is synced OR the set rolled over, prune retired augments
            if ((hasAuthoritativeAugCatalog || setRolledOver) &&
                authoritativeAugNorms.isNotEmpty() &&
                !authoritativeAugNorms.contains(norm)
            ) {
                return@forEach
            }
            val (newTier, newAvg, newTop4) = resolveAugmentRanking(norm, aug.tier, aug.avgPlacement, aug.top4Rate)
            val apiRank = academyTiers?.augmentRanksByKey?.get(norm)
            val matchedComps = if (liveComps.isNotEmpty()) {
                compsByAugment[norm].orEmpty().distinctBy { it.id }.map { it.title }.take(4)
            } else {
                emptyList()
            }
            val resolverDesc = TftAssetIconResolver.resolveAugmentDescription(cleanName, targetEnv)
            val cleanedExistingDesc = sanitizeTftDescription(aug.description)
            val finalDesc = when {
                !resolverDesc.isNullOrBlank() && !isGenericFallbackDescription(resolverDesc) -> resolverDesc
                cleanedExistingDesc.isNotBlank() && !isGenericFallbackDescription(cleanedExistingDesc) -> cleanedExistingDesc
                else -> buildDescriptiveAugmentFallback(cleanName)
            }
            byNormName[norm] = aug.copy(
                name = cleanName,
                tier = newTier,
                augmentTier = apiRank ?: aug.augmentTier,
                avgPlacement = newAvg,
                top4Rate = newTop4,
                description = finalDesc,
                synergyComps = matchedComps
            )
        }

        // Merge any new active Set augments from Data Dragon
        if (!ddragonAugmentJson.isNullOrBlank()) {
            val setToken = "DA_${liveSetNumber}_"
            val setAugToken = "TFT${liveSetNumber}_Augment_"
            runCatching {
                val data = JSONObject(ddragonAugmentJson).optJSONObject("data") ?: return@runCatching
                val keys = data.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = data.optJSONObject(key) ?: continue
                    val fullImg = obj.optJSONObject("image")?.optString("full").orEmpty()
                    if (fullImg.startsWith("Missing-", ignoreCase = true)) continue
                    val rawName = obj.optString("name").trim()
                    val name = formatRiotAssetLabel(rawName)
                    if (name.isBlank() || name.contains("null", true)) continue
                    val norm = normKey(name)
                    if (byNormName.containsKey(norm)) continue

                    val isCurrentSet = key.startsWith(setToken, true) ||
                        key.startsWith(setAugToken, true) ||
                        academyTiers?.augmentTiersByKey?.containsKey(norm) == true
                    if (!isCurrentSet) continue
                    val ddDesc = sanitizeTftDescription(
                        obj.optString("desc").ifBlank { obj.optString("description") }
                    )
                    if (isForeignTraitOrRetiredEntry(name, ddDesc, key, activeTraitNorms, liveSetNumber)) continue

                    val tier = academyTiers?.augmentTiersByKey?.get(norm) ?: TierRank.B
                    val rank = academyTiers?.augmentRanksByKey?.get(norm) ?: when {
                        name.contains("Crown", true) || name.contains("Prismatic", true) -> AugmentTier.PRISMATIC
                        name.endsWith(" I") -> AugmentTier.SILVER
                        else -> AugmentTier.GOLD
                    }
                    val avg = tierToAvg(tier)
                    val resolvedDesc = TftAssetIconResolver.resolveAugmentDescription(name, TftEnvironment.LIVE)
                        ?: ddDesc.takeIf { it.isNotBlank() && !isGenericFallbackDescription(it) }
                        ?: buildDescriptiveAugmentFallback(name)
                    byNormName[norm] = AugmentTierEntry(
                        id = "live_aug_$norm",
                        name = name,
                        tier = tier,
                        augmentTier = rank,
                        environment = TftEnvironment.LIVE,
                        category = if (name.contains("Emblem", true) || name.contains("Crest", true) || name.contains("Crown", true)) {
                            "Trait / Emblem"
                        } else {
                            "Combat / Items"
                        },
                        avgPlacement = avg,
                        top4Rate = avgToTop4(avg),
                        description = resolvedDesc,
                        synergyComps = compsByAugment[norm].orEmpty().distinctBy { it.id }.map { it.title }.take(3)
                    )
                }
            }
        }

        // Merge any newly added active Set augments from CommunityDragon
        val augPrefix = if (targetEnv == TftEnvironment.PBE) "pbe_aug" else "live_aug"
        cdragonAugs.forEach { rec ->
            if (isForeignTraitOrRetiredEntry(rec.name, rec.description, rec.apiName, activeTraitNorms, liveSetNumber)) {
                return@forEach
            }
            val norm = normKey(rec.name)
            if (norm.isBlank()) return@forEach
            val existingAug = byNormName[norm]
            if (existingAug != null) {
                // Always apply authoritative CommunityDragon description & rarity updates on patch/hotfix syncs
                val freshDesc = rec.description.takeIf { it.isNotBlank() && !isGenericFallbackDescription(it) }
                    ?: existingAug.description
                val freshRank = academyTiers?.augmentRanksByKey?.get(norm) ?: rec.rarity
                if (freshDesc != existingAug.description || freshRank != existingAug.augmentTier) {
                    byNormName[norm] = existingAug.copy(description = freshDesc, augmentTier = freshRank)
                }
                return@forEach
            }
            if (!rec.isCurrentSetSpecific &&
                activeCDragon?.hasAuthoritativeSetAugmentList != true &&
                academyTiers?.augmentTiersByKey?.containsKey(norm) != true &&
                !metaAugStats.containsKey(norm)
            ) {
                return@forEach
            }
            val (tier, avg, top4) = resolveAugmentRanking(norm, TierRank.B, tierToAvg(TierRank.B), avgToTop4(tierToAvg(TierRank.B)))
            val rank = academyTiers?.augmentRanksByKey?.get(norm) ?: rec.rarity
            val resolvedDesc = rec.description.takeIf { it.isNotBlank() && !isGenericFallbackDescription(it) }
                ?: TftAssetIconResolver.resolveAugmentDescription(rec.name, targetEnv)
                ?: buildDescriptiveAugmentFallback(rec.name)
            byNormName[norm] = AugmentTierEntry(
                id = "${augPrefix}_$norm",
                name = rec.name,
                tier = tier,
                augmentTier = rank,
                environment = targetEnv,
                category = when {
                    rec.name.contains("Emblem", true) || rec.name.contains("Crest", true) || rec.name.contains("Crown", true) -> "Trait / Emblem"
                    resolvedDesc.contains("gold", true) || resolvedDesc.contains("XP", false) || resolvedDesc.contains("reroll", true) -> "Economy / XP"
                    else -> "Combat / Items"
                },
                avgPlacement = avg,
                top4Rate = top4,
                description = resolvedDesc,
                synergyComps = compsByAugment[norm].orEmpty().distinctBy { it.id }.map { it.title }.take(3)
            )
        }

        // Guarantee any augment in TFTAcademy augment tierlist is represented
        academyTiers?.augmentTiersByKey?.forEach { (rawOrNorm, rank) ->
            val label = formatRiotAssetLabel(rawOrNorm)
            val norm = normKey(label)
            if (norm.isBlank() || byNormName.containsKey(norm)) return@forEach
            if (rawOrNorm == norm) return@forEach
            val resolvedDesc = TftAssetIconResolver.resolveAugmentDescription(label, targetEnv)
                ?: buildDescriptiveAugmentFallback(label)
            if (isForeignTraitOrRetiredEntry(label, resolvedDesc, rawOrNorm, activeTraitNorms, liveSetNumber)) {
                return@forEach
            }
            val (tier, avg, top4) = resolveAugmentRanking(norm, rank, tierToAvg(rank), avgToTop4(tierToAvg(rank)))
            val augTier = academyTiers.augmentRanksByKey[rawOrNorm] ?: AugmentTier.GOLD
            byNormName[norm] = AugmentTierEntry(
                id = "${augPrefix}_$norm",
                name = label,
                tier = tier,
                augmentTier = augTier,
                environment = targetEnv,
                category = if (label.contains("Emblem", true) || label.contains("Crest", true) || label.contains("Crown", true)) {
                    "Trait / Emblem"
                } else {
                    "Combat / Items"
                },
                avgPlacement = avg,
                top4Rate = top4,
                description = resolvedDesc,
                synergyComps = compsByAugment[norm].orEmpty().distinctBy { it.id }.map { it.title }.take(3)
            )
        }

        return byNormName.values.sortedWith(
            compareBy<AugmentTierEntry> { it.tier.sortOrder }
                .thenBy { it.avgPlacement }
                .thenBy { it.name }
        )
    }

    internal fun refreshLiveTraits(
        existing: List<TraitTierEntry>,
        champions: List<ChampionTierEntry>,
        liveComps: List<MetaComp>,
        liveSetNumber: Int,
        ddragonTraitJson: String?,
        targetEnv: TftEnvironment = TftEnvironment.LIVE,
        setRolledOver: Boolean = false,
        cdragonCatalog: CDragonSetCatalogSnapshot? = null,
        metaTftCatalogStats: MetaTftCatalogStatsSnapshot? = null
    ): List<TraitTierEntry> {
        val envPrefix = if (targetEnv == TftEnvironment.PBE) "pbe_trait" else "live_trait"
        val champsByTrait = LinkedHashMap<String, MutableList<ChampionTierEntry>>()
        val displayByTrait = LinkedHashMap<String, String>()
        champions.forEach { champ ->
            champ.traits.forEach { rawTrait ->
                val clean = cleanTraitDisplayName(rawTrait)
                val norm = normKey(clean)
                if (norm.length >= 2) {
                    displayByTrait.putIfAbsent(norm, clean)
                    champsByTrait.getOrPut(norm) { mutableListOf() }.add(champ)
                }
            }
        }

        val compsByTrait = LinkedHashMap<String, MutableList<MetaComp>>()
        liveComps.forEach { comp ->
            comp.traits.forEach { rawTrait ->
                val clean = cleanTraitDisplayName(rawTrait)
                val norm = normKey(clean)
                if (norm.length >= 2) {
                    displayByTrait.putIfAbsent(norm, clean)
                    compsByTrait.getOrPut(norm) { mutableListOf() }.add(comp)
                }
            }
        }

        val cdragonTraits = cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }?.traits.orEmpty()
        val cdragonByNorm = LinkedHashMap<String, com.example.data.network.CDragonTraitRecord>()
        cdragonTraits.forEach { rec ->
            val clean = cleanTraitDisplayName(rec.name)
            val norm = normKey(clean)
            if (norm.length >= 2) {
                cdragonByNorm[norm] = rec.copy(name = clean)
                displayByTrait.putIfAbsent(norm, clean)
            }
        }

        // Parse Data Dragon trait names/descriptions if available
        val ddragonDescs = LinkedHashMap<String, String>()
        if (!ddragonTraitJson.isNullOrBlank()) {
            val setToken = "TFT${liveSetNumber}_"
            runCatching {
                val data = JSONObject(ddragonTraitJson).optJSONObject("data") ?: return@runCatching
                val keys = data.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!key.startsWith(setToken, ignoreCase = true) && !key.startsWith("DA_", ignoreCase = true)) continue
                    val obj = data.optJSONObject(key) ?: continue
                    val clean = cleanTraitDisplayName(obj.optString("name").ifBlank { key })
                    val norm = normKey(clean)
                    if (norm.length >= 2) {
                        displayByTrait.putIfAbsent(norm, clean)
                        val desc = sanitizeTftDescription(obj.optString("desc").ifBlank { obj.optString("description") })
                        if (desc.isNotBlank()) ddragonDescs[norm] = desc
                    }
                }
            }
        }

        val metaTraitStats = metaTftCatalogStats?.traitsByNormKey.orEmpty()
        val existingByNorm = existing.associateBy { normKey(cleanTraitDisplayName(it.name)) }
        val hasAuthoritativeReplacement = cdragonByNorm.size >= 10 || champsByTrait.size >= 10
        val activeNorms = LinkedHashSet<String>().apply {
            cdragonByNorm.keys.forEach { add(it) }
            champsByTrait.keys.forEach { add(it) }
            if (!hasAuthoritativeReplacement) {
                compsByTrait.keys.forEach { add(it) }
                if (!setRolledOver) {
                    existingByNorm.keys.forEach { if (it.length >= 2) add(it) }
                }
            }
        }

        val out = mutableListOf<TraitTierEntry>()
        activeNorms.forEach { norm ->
            val cdragonRec = cdragonByNorm[norm]
            val prev = existingByNorm[norm]
            val displayName = cdragonRec?.name
                ?: displayByTrait[norm]
                ?: prev?.name?.let { cleanTraitDisplayName(it) }
                ?: return@forEach
            if (displayName.length <= 2 || displayName.equals("DA", ignoreCase = true)) return@forEach

            val traitChamps = champsByTrait[norm].orEmpty()
                .distinctBy { normKey(it.name) }
                .sortedWith(compareBy<ChampionTierEntry> { it.cost }.thenBy { it.name })
            val champNames = traitChamps.map { it.name }.ifEmpty { prev?.champions.orEmpty() }

            val matchedComps = compsByTrait[norm].orEmpty()
                .distinctBy { it.id }
                .sortedWith(compareBy<MetaComp> { it.tier.sortOrder }.thenBy { it.avgPlacement })
            val compTitles = if (liveComps.isNotEmpty()) {
                matchedComps.map { it.title }.take(4)
            } else {
                prev?.synergyComps.orEmpty()
            }

            val mt = metaTraitStats[norm]
            val (tier, avg, top4) = when {
                mt != null -> Triple(mt.tier, mt.avgPlacement, mt.top4Rate)
                matchedComps.isNotEmpty() -> {
                    val compAvg = (matchedComps.map { it.avgPlacement }.average().coerceIn(3.30, 4.75) * 100.0).roundToInt() / 100.0
                    val compTier = when {
                        compAvg <= 3.88 || matchedComps.count { it.tier == TierRank.S } >= 2 -> TierRank.S
                        compAvg <= 4.20 || matchedComps.any { it.tier == TierRank.S } -> TierRank.A
                        compAvg <= 4.50 -> TierRank.B
                        else -> TierRank.C
                    }
                    Triple(compTier, compAvg, avgToTop4(compAvg))
                }
                traitChamps.isNotEmpty() -> {
                    val champAvg = (traitChamps.map { it.avgPlacement }.average().coerceIn(3.55, 4.70) * 100.0).roundToInt() / 100.0
                    val champTier = when {
                        champAvg <= 3.90 -> TierRank.S
                        champAvg <= 4.18 -> TierRank.A
                        champAvg <= 4.42 -> TierRank.B
                        else -> TierRank.C
                    }
                    Triple(champTier, champAvg, avgToTop4(champAvg))
                }
                prev != null -> Triple(prev.tier, prev.avgPlacement, prev.top4Rate)
                else -> Triple(TierRank.B, 4.25, 51.0)
            }

            val breakpoints = cdragonRec?.breakpoints?.takeIf { it.isNotEmpty() }
                ?: prev?.breakpoints?.takeIf { it.isNotEmpty() }
                ?: inferTraitBreakpoints(champNames.size)

            val freshDesc = cdragonRec?.description?.takeIf { it.isNotBlank() }
                ?: TftAssetIconResolver.resolveTraitDescription(displayName, targetEnv)?.takeIf { it.isNotBlank() }
                ?: ddragonDescs[norm]?.takeIf { it.isNotBlank() }
                ?: prev?.description?.takeIf { it.isNotBlank() }
                ?: if (breakpoints.isNotEmpty()) {
                    "Activate ${breakpoints.joinToString(" / ")} $displayName units to unlock synergy bonuses."
                } else {
                    "Unique synergy bonus shared by $displayName champions."
                }

            out.add(
                TraitTierEntry(
                    id = "${envPrefix}_$norm",
                    name = displayName,
                    tier = tier,
                    environment = targetEnv,
                    breakpoints = breakpoints,
                    description = freshDesc,
                    champions = champNames,
                    synergyComps = compTitles,
                    avgPlacement = avg,
                    top4Rate = top4,
                    patchDelta = prev?.patchDelta,
                    patchNote = prev?.patchNote.orEmpty()
                )
            )
        }

        return out.sortedWith(
            compareBy<TraitTierEntry> { it.tier.sortOrder }
                .thenBy { it.avgPlacement }
                .thenByDescending { it.champions.size }
                .thenBy { it.name }
        )
    }

    fun buildSeededTraitsFromChampions(
        champions: List<ChampionTierEntry>,
        environment: TftEnvironment,
        traitDescriptions: Map<String, String> = emptyMap()
    ): List<TraitTierEntry> {
        val descByNorm = LinkedHashMap<String, String>()
        traitDescriptions.forEach { (k, v) ->
            val norm = normKey(cleanTraitDisplayName(k))
            if (norm.isNotBlank() && v.isNotBlank()) descByNorm[norm] = sanitizeTftDescription(v)
        }
        val base = refreshLiveTraits(
            existing = emptyList(),
            champions = champions,
            liveComps = emptyList(),
            liveSetNumber = 19,
            ddragonTraitJson = null,
            targetEnv = environment
        )
        return base.map { entry ->
            val norm = normKey(entry.name)
            val d = descByNorm[norm]
            if (!d.isNullOrBlank()) entry.copy(description = d) else entry
        }
    }

    private fun cleanTraitDisplayName(raw: String): String {
        val noLeadingCount = raw.trim().replace(Regex("""^\d+\s+"""), "").trim()
        val noPrefix = noLeadingCount
            .replace(Regex("""^(?:TFT\d+_|Set\d+_|DA_|Trait_)+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""_\d+$"""), "")
        return formatRiotAssetLabel(noPrefix).ifBlank { noPrefix }
    }

    private fun inferTraitBreakpoints(championCount: Int): List<Int> = when {
        championCount <= 1 -> listOf(1)
        championCount == 2 -> listOf(2)
        championCount == 3 -> listOf(2, 3)
        championCount in 4..5 -> listOf(2, 4)
        championCount in 6..7 -> listOf(2, 4, 6)
        else -> listOf(3, 5, 7)
    }

    fun classifyItemCategory(name: String, desc: String = ""): ItemCategory {
        val n = name.lowercase(Locale.US)
        val d = desc.lowercase(Locale.US)
        return when {
            n.contains("guinsoo") || n.contains("nashor") || n.contains("red buff") ||
                n.contains("kraken") || n.contains("statikk") || n.contains("recurve") ||
                n.contains("flicker") || n.contains("rapid firecannon") || n.contains("wit's end") -> ItemCategory.ATTACK_SPEED
            n.contains("warmog") || n.contains("gargoyle") || n.contains("bramble") ||
                n.contains("dragon's claw") || n.contains("sunfire") || n.contains("spirit visage") ||
                n.contains("steadfast") || n.contains("protector's vow") || n.contains("evenshroud") ||
                n.contains("adaptive helm") || n.contains("quicksilver") || n.contains("vest") ||
                n.contains("cloak") || n.contains("belt") || n.contains("hullcrusher") ||
                n.contains("mogul") || n.contains("lightshield") || n.contains("eternal pact") -> ItemCategory.TANK
            n.contains("blue buff") || n.contains("shojin") || n.contains("jeweled") ||
                n.contains("rabadon") || n.contains("archangel") || n.contains("morello") ||
                n.contains("ionic") || n.contains("crownguard") || n.contains("hextech") ||
                n.contains("void staff") || n.contains("rod") || n.contains("tear") ||
                n.contains("zhonya") || n.contains("lich bane") || n.contains("blighting") ||
                n.contains("dawncore") || n.contains("luden") -> ItemCategory.AP
            n.contains("infinity edge") || n.contains("last whisper") || n.contains("giant slayer") ||
                n.contains("deathblade") || n.contains("striker") || n.contains("guardbreaker") ||
                n.contains("runaan") || n.contains("b.f. sword") || n.contains("collector") ||
                n.contains("prowler") || n.contains("fishbones") -> ItemCategory.AD
            n.contains("bloodthirster") || n.contains("titan") || n.contains("sterak") ||
                n.contains("hand of justice") || n.contains("edge of night") ||
                n.contains("death's defiance") || n.contains("tactician") -> ItemCategory.FIGHTER
            d.contains("ability power") || d.contains("mana") -> ItemCategory.AP
            d.contains("attack speed") -> ItemCategory.ATTACK_SPEED
            d.contains("armor") || d.contains("magic resist") || d.contains("health") -> ItemCategory.TANK
            d.contains("attack damage") || d.contains("crit") -> ItemCategory.AD
            else -> ItemCategory.FIGHTER
        }
    }

    private fun tierToAvg(tier: TierRank): Double = when (tier) {
        TierRank.S -> 3.52
        TierRank.A -> 3.84
        TierRank.B -> 4.18
        TierRank.C -> 4.46
        TierRank.X -> 4.30
    }

    private fun avgToTop4(avg: Double): Double =
        ((100.0 - (avg - 1.5) * 18.0).coerceIn(44.0, 74.0) * 10.0).roundToInt() / 10.0

    private fun isGenericFallbackDescription(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return true
        return REGEX_GENERIC_DESC.containsMatchIn(trimmed)
    }

    private fun buildDescriptiveItemFallback(name: String, category: ItemCategory): String {
        if (name.endsWith(" Emblem", ignoreCase = true)) {
            val trait = name.removeSuffix(" Emblem").removeSuffix(" emblem").trim()
            if (trait.isNotBlank()) return "Wearer gains the $trait trait."
        }
        return when (category) {
            ItemCategory.AD -> "Boosts Attack Damage and physical carry scaling."
            ItemCategory.AP -> "Boosts Ability Power and spell-casting damage."
            ItemCategory.ATTACK_SPEED -> "Increases Attack Speed for faster attacks and mana generation."
            ItemCategory.TANK -> "Increases frontline durability with defensive stats."
            ItemCategory.FIGHTER -> "Grants hybrid offensive and survivability stats for frontline fighters."
        }
    }

    private fun buildDescriptiveAugmentFallback(name: String): String {
        return when {
            name.endsWith(" Crown", ignoreCase = true) -> {
                val trait = name.removeSuffix(" Crown").removeSuffix(" crown").trim()
                "Gain a $trait Emblem, a high-synergy item, and a $trait champion."
            }
            name.endsWith(" Crest", ignoreCase = true) -> {
                val trait = name.removeSuffix(" Crest").removeSuffix(" crest").trim()
                "Gain a $trait Emblem and a $trait champion."
            }
            else -> "Grants a team-wide tactical combat or economy bonus."
        }
    }

    private val REGEX_GENERIC_DESC = Regex(
        """—\s*(?:Set\s*\d+\s*)?(?:live\s+|PBE\s+)?(?:item|augment)\.$""",
        RegexOption.IGNORE_CASE
    )

    private fun buildPatchNoteLine(patchVersion: String, change: BalanceChangeEntry): String {
        val diff = when {
            change.previousValue.isNotBlank() && change.newValue.isNotBlank() ->
                "${change.previousValue} → ${change.newValue}"
            change.newValue.isNotBlank() -> change.newValue
            else -> ""
        }
        val summary = change.summary.replace(Regex("\\s+"), " ").trim()
        val body = when {
            summary.isNotBlank() && diff.isNotBlank() && !summary.contains(diff, ignoreCase = true) ->
                "$summary ($diff)"
            summary.isNotBlank() -> summary
            diff.isNotBlank() -> diff
            else -> "${change.deltaType.label} in Patch $patchVersion"
        }
        return "$patchVersion: $body"
    }

    internal fun applyLatestPatchDeltasToChampions(
        champions: List<ChampionTierEntry>,
        latestPatch: PatchUpdateRecord?
    ): List<ChampionTierEntry> {
        val changes = latestPatch?.balanceChanges.orEmpty()
        if (latestPatch == null || changes.isEmpty()) return champions
        val champChanges = LinkedHashMap<String, BalanceChangeEntry>()
        changes.forEach { bc ->
            if (bc.category.contains("Champion", ignoreCase = true) ||
                bc.category.contains("Unit", ignoreCase = true) ||
                bc.category.contains("Patch Note", ignoreCase = true)
            ) {
                val key = normKey(formatChampionDisplayName(bc.targetName).ifBlank { bc.targetName })
                if (key.isNotBlank()) champChanges.putIfAbsent(key, bc)
            }
        }
        if (champChanges.isEmpty()) return champions
        return champions.map { champ ->
            val key = normKey(champ.name)
            val matched = champChanges[key]
            if (matched != null) {
                champ.copy(
                    patchDelta = matched.deltaType,
                    patchNote = buildPatchNoteLine(latestPatch.version, matched)
                )
            } else if (champ.patchDelta != null || champ.patchNote.isNotBlank()) {
                champ.copy(patchDelta = null, patchNote = "")
            } else {
                champ
            }
        }
    }

    internal fun applyLatestPatchDeltasToItems(
        items: List<ItemTierEntry>,
        latestPatch: PatchUpdateRecord?
    ): List<ItemTierEntry> {
        val changes = latestPatch?.balanceChanges.orEmpty()
        if (latestPatch == null || changes.isEmpty()) return items
        val itemChanges = LinkedHashMap<String, BalanceChangeEntry>()
        changes.forEach { bc ->
            if (bc.category.contains("Item", ignoreCase = true) ||
                bc.category.contains("Patch Note", ignoreCase = true)
            ) {
                val key = normKey(formatRiotAssetLabel(bc.targetName).ifBlank { bc.targetName })
                if (key.isNotBlank()) itemChanges.putIfAbsent(key, bc)
            }
        }
        if (itemChanges.isEmpty()) return items
        return items.map { item ->
            val key = normKey(item.name)
            val matched = itemChanges[key]
            if (matched != null) {
                item.copy(
                    patchDelta = matched.deltaType,
                    patchNote = buildPatchNoteLine(latestPatch.version, matched)
                )
            } else if (item.patchDelta != null || item.patchNote.isNotBlank()) {
                item.copy(patchDelta = null, patchNote = "")
            } else {
                item
            }
        }
    }

    internal fun applyLatestPatchDeltasToAugments(
        augments: List<AugmentTierEntry>,
        latestPatch: PatchUpdateRecord?
    ): List<AugmentTierEntry> {
        val changes = latestPatch?.balanceChanges.orEmpty()
        if (latestPatch == null || changes.isEmpty()) return augments
        val augChanges = LinkedHashMap<String, BalanceChangeEntry>()
        changes.forEach { bc ->
            if (bc.category.contains("Augment", ignoreCase = true) ||
                bc.category.contains("Patch Note", ignoreCase = true)
            ) {
                val key = normKey(formatRiotAssetLabel(bc.targetName).ifBlank { bc.targetName })
                if (key.isNotBlank()) augChanges.putIfAbsent(key, bc)
            }
        }
        if (augChanges.isEmpty()) return augments
        return augments.map { aug ->
            val key = normKey(aug.name)
            val matched = augChanges[key]
            if (matched != null) {
                aug.copy(
                    patchDelta = matched.deltaType,
                    patchNote = buildPatchNoteLine(latestPatch.version, matched)
                )
            } else if (aug.patchDelta != null || aug.patchNote.isNotBlank()) {
                aug.copy(patchDelta = null, patchNote = "")
            } else {
                aug
            }
        }
    }

    internal fun applyLatestPatchDeltasToTraits(
        traits: List<TraitTierEntry>,
        latestPatch: PatchUpdateRecord?
    ): List<TraitTierEntry> {
        val changes = latestPatch?.balanceChanges.orEmpty()
        if (latestPatch == null || changes.isEmpty()) return traits
        val traitChanges = LinkedHashMap<String, BalanceChangeEntry>()
        changes.forEach { bc ->
            if (bc.category.contains("Trait", ignoreCase = true) ||
                bc.category.contains("Synergy", ignoreCase = true) ||
                bc.category.contains("Patch Note", ignoreCase = true)
            ) {
                val key = normKey(cleanTraitDisplayName(bc.targetName))
                if (key.isNotBlank()) traitChanges.putIfAbsent(key, bc)
            }
        }
        if (traitChanges.isEmpty()) return traits
        return traits.map { trait ->
            val key = normKey(trait.name)
            val matched = traitChanges[key]
            if (matched != null) {
                trait.copy(
                    patchDelta = matched.deltaType,
                    patchNote = buildPatchNoteLine(latestPatch.version, matched)
                )
            } else if (trait.patchDelta != null || trait.patchNote.isNotBlank()) {
                trait.copy(patchDelta = null, patchNote = "")
            } else {
                trait
            }
        }
    }

    private fun buildActiveTraitNorms(
        traits: List<TraitTierEntry>,
        champions: List<ChampionTierEntry>,
        cdragonCatalog: CDragonSetCatalogSnapshot?,
        activeSetNumber: Int
    ): Set<String> {
        val out = HashSet<String>()
        traits.forEach { t ->
            val n = normKey(cleanTraitDisplayName(t.name))
            if (n.length >= 2) out.add(n)
        }
        champions.forEach { c ->
            c.traits.forEach { raw ->
                val n = normKey(cleanTraitDisplayName(raw))
                if (n.length >= 2) out.add(n)
            }
        }
        cdragonCatalog?.takeIf { it.setNumber == activeSetNumber }?.traits?.forEach { t ->
            val n = normKey(cleanTraitDisplayName(t.name))
            if (n.length >= 2) out.add(n)
        }
        return out
    }

    internal fun buildActiveTraitNormsFromChampions(
        champions: List<ChampionTierEntry>,
        traits: List<TraitTierEntry> = emptyList()
    ): Set<String> = buildActiveTraitNorms(traits, champions, null, 0)

    internal fun isForeignSetId(rawId: String, activeSetNumber: Int): Boolean {
        if (rawId.isBlank() || activeSetNumber !in 1..99) return false
        // Allow Riot's shared evergreen artifact/radiant/support item prefixes
        val isEvergreenSharedItem = !rawId.contains("Augment", ignoreCase = true) &&
            !rawId.contains("Emblem", ignoreCase = true) && (
                rawId.startsWith("TFT4_Item_Ornn", ignoreCase = true) ||
                    rawId.startsWith("TFT5_Item_", ignoreCase = true) ||
                    rawId.startsWith("TFT9_Item_Ornn", ignoreCase = true) ||
                    rawId.startsWith("TFT9_Item_Support", ignoreCase = true) ||
                    rawId.startsWith("TFT9_Item_Crown", ignoreCase = true)
                )
        if (isEvergreenSharedItem) return false
        val match = FOREIGN_SET_ID_REGEX.find(rawId) ?: return false
        val setNum = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return false
        return setNum in 1..99 && setNum != activeSetNumber
    }

    /**
     * Returns true when [champ] clearly belongs to a retired/foreign TFT set
     * (e.g., Set 18's `Elder Dragon`, `Ivern`, `Lux (Blackthorn)`, `Lux (Blossom)`
     * with retired traits like `Riftbeast`, `Apex Predator`, `Greenfather`, `Blackthorn`,
     * `Blossom`, `Avatar`, etc.). Any trait present in [authoritativeTraitNorms] for the
     * active set is exempt, so future sets reusing a trait name are never blocked.
     */
    internal fun isForeignSetChampion(
        champ: ChampionTierEntry,
        activeSetNumber: Int,
        authoritativeTraitNorms: Set<String> = emptySet()
    ): Boolean {
        if (isForeignSetId(champ.id, activeSetNumber)) return true
        if (activeSetNumber < 19) return false

        // Multi-form Set 18 Avatar Lux variants (e.g. "Lux (Blackthorn)", "Lux (Blossom)")
        val variantTrait = PAREN_VARIANT_REGEX.find(champ.name.trim())?.groupValues?.getOrNull(1)?.let { normKey(it) }
        if (!variantTrait.isNullOrBlank() &&
            variantTrait in RETIRED_SET_TRAIT_NORMS &&
            variantTrait !in authoritativeTraitNorms
        ) {
            return true
        }

        if (champ.traits.isEmpty()) return false
        val champTraitNorms = champ.traits.map { normKey(cleanTraitDisplayName(it)) }.filter { it.length >= 2 }
        if (champTraitNorms.isEmpty()) return false
        // If ALL of the champion's traits are retired-set-exclusive traits not present in the active set, drop it.
        return champTraitNorms.all { traitNorm ->
            traitNorm in RETIRED_SET_TRAIT_NORMS && traitNorm !in authoritativeTraitNorms
        }
    }

    internal fun isForeignTraitOrRetiredEntry(
        name: String,
        description: String,
        rawId: String,
        activeTraitNorms: Set<String>,
        activeSetNumber: Int
    ): Boolean {
        if (isForeignSetId(rawId, activeSetNumber)) return true
        if (activeTraitNorms.size < 6) return false

        val trimmedName = name.trim()
        // 1. `<Trait> Emblem / Crest / Crown / Heart / Soul` must reference an active trait in this Set
        val suffixMatch = TRAIT_SUFFIX_NAME_REGEX.find(trimmedName)
        if (suffixMatch != null) {
            val candidateTrait = suffixMatch.groupValues[1].trim()
            val candidateLow = candidateTrait.lowercase(Locale.US)
            if (candidateTrait.length >= 3 &&
                candidateLow !in NON_TRAIT_PREFIX_WORDS &&
                !activeTraitNorms.contains(normKey(candidateTrait))
            ) {
                return true
            }
        }

        // 2. API IDs like `DA_BlackthornTraitAugment` or `pbe_aug_da_blackthorntraitaugment`
        val apiTraitMatch = API_TRAIT_AUG_ID_REGEX.find(rawId)
        if (apiTraitMatch != null) {
            val apiTrait = apiTraitMatch.groupValues[1].trim()
            if (apiTrait.length >= 3 && !activeTraitNorms.contains(normKey(apiTrait))) {
                return true
            }
        }

        // 3. Description mentioning `Gain a(n) <Trait> Emblem`
        val descEmblemMatch = DESC_EMBLEM_TRAIT_REGEX.find(description)
        if (descEmblemMatch != null) {
            val candidateTrait = descEmblemMatch.groupValues[1].trim()
            val candidateLow = candidateTrait.lowercase(Locale.US)
            if (candidateTrait.length >= 3 &&
                candidateLow !in NON_TRAIT_PREFIX_WORDS &&
                !activeTraitNorms.contains(normKey(candidateTrait))
            ) {
                return true
            }
        }

        // 4. Retired-set-exclusive traits/mechanics (checked dynamically against activeTraitNorms so future returning traits are never blocked)
        val combinedLower = "$trimmedName $description".lowercase(Locale.US)
        val rawIdLower = rawId.lowercase(Locale.US)
        for ((token, traitNorm) in RETIRED_SET_TOKENS) {
            if (activeTraitNorms.contains(traitNorm)) continue
            if (token.matchesIn(combinedLower) || rawIdLower.contains(traitNorm)) {
                return true
            }
        }
        return false
    }

    private fun String.matchesIn(haystackLower: String): Boolean {
        val idx = haystackLower.indexOf(this)
        if (idx < 0) return false
        val beforeOk = idx == 0 || !haystackLower[idx - 1].isLetterOrDigit()
        val afterIdx = idx + this.length
        val afterOk = afterIdx >= haystackLower.length || !haystackLower[afterIdx].isLetterOrDigit()
        return beforeOk && afterOk
    }

    private val FOREIGN_SET_ID_REGEX = Regex(
        """(?:^|_)(?:da(?:[a-z]{2,8})?|tft|tftset|tft_set|set)_?(\d{1,2})(?:_|[a-z])""",
        RegexOption.IGNORE_CASE
    )
    private val PAREN_VARIANT_REGEX = Regex("""\(([A-Za-z\s]+)\)$""")
    private val TRAIT_SUFFIX_NAME_REGEX = Regex(
        """^([A-Za-z0-9'&/\-\s]+?)\s+(?:Emblem|Crest|Crown|Heart|Soul)$""",
        RegexOption.IGNORE_CASE
    )
    private val API_TRAIT_AUG_ID_REGEX = Regex(
        """(?:^|_)(?:da_|tft_)?([a-z]+)traitaugment""",
        RegexOption.IGNORE_CASE
    )
    private val DESC_EMBLEM_TRAIT_REGEX = Regex(
        """\bGain\s+an?\s+([A-Z][A-Za-z0-9'&/\-]+(?:\s+[A-Z][A-Za-z0-9'&/\-]+)?)\s+Emblem\b"""
    )
    private val NON_TRAIT_PREFIX_WORDS = setOf(
        "tactician's", "tacticians", "cursed", "radiant", "random", "class",
        "trait", "elusive", "golden", "silver", "prismatic", "spatula",
        "frying pan", "item", "support", "artifact", "void", "the", "a", "an",
        "heart of"
    )
    private val RETIRED_SET_TOKENS: List<Pair<String, String>> = listOf(
        "flora fatalis" to "florafatalis",
        "blackthorn" to "blackthorn",
        "elderwood" to "elderwood",
        "blossom" to "blossom",
        "riftbeast" to "riftbeast",
        "apex predator" to "apexpredator",
        "emerald aspect" to "emeraldaspect",
        "avatar" to "avatar",
        "sprykin" to "sprykin",
        "coven" to "coven",
        "inferno" to "inferno",
        "fae" to "fae",
        "primal" to "primal",
        "solar" to "solar",
        "lunar" to "lunar",
        "wisp" to "wisp",
        "pebbles" to "pebbles",
        "cinderling" to "cinderling",
        "scuttlecrab" to "scuttlecrab",
        "murkwolf" to "murkwolf",
        "brambleback" to "brambleback",
        "gromp" to "gromp",
        "stonebark" to "stonebark",
        "lifeblossom" to "lifeblossom",
        "thornmaiden" to "thornmaiden",
        "greenfather" to "greenfather",
        "old growth" to "oldgrowth",
        "bounty seeker" to "bountyseeker",
        "nightshade" to "nightshade",
        "ascendant" to "ascendant",
        "grove" to "grove"
    )
    private val RETIRED_SET_TRAIT_NORMS: Set<String> = RETIRED_SET_TOKENS.mapTo(HashSet()) { it.second }

    private fun normKey(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
}
