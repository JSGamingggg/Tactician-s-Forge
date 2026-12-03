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
import com.example.data.network.CDragonSetCatalogSnapshot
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
        latestPatch: PatchUpdateRecord? = null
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
        val updatedItems = applyLatestPatchDeltasToItems(
            refreshLiveItems(
                existing = existingItems,
                liveComps = liveComps,
                liveSetNumber = liveSetNumber,
                ddragonItemJson = ddragonItemJson,
                academyTiers = academyTiers,
                targetEnv = TftEnvironment.LIVE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog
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
                cdragonCatalog = cdragonCatalog
            ),
            latestPatch = latestPatch
        )
        return LiveCatalogRefreshResult(
            champions = updatedChampions,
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
        latestPatch: PatchUpdateRecord? = null
    ): LiveCatalogRefreshResult {
        if (pbeComps.isEmpty() && academyTiers == null && ninjaChampRecommendations.isEmpty() && cdragonCatalog == null && latestPatch == null) {
            return LiveCatalogRefreshResult(existingChampions, existingItems, existingAugments)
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
        val updatedItems = applyLatestPatchDeltasToItems(
            refreshLiveItems(
                existing = existingItems,
                liveComps = pbeComps,
                liveSetNumber = pbeSetNumber,
                ddragonItemJson = null,
                academyTiers = academyTiers,
                targetEnv = TftEnvironment.PBE,
                setRolledOver = setRolledOver,
                cdragonCatalog = cdragonCatalog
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
                cdragonCatalog = cdragonCatalog
            ),
            latestPatch = latestPatch
        )
        return LiveCatalogRefreshResult(
            champions = updatedChampions,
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

        // 1. Keep existing champions unless the active Set rolled over or an authoritative CDragon roster replaces them
        existing.forEach { champ ->
            val norm = normKey(champ.name)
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
        cdragonCatalog: CDragonSetCatalogSnapshot? = null
    ): List<ItemTierEntry> {
        val holdersByItem = LinkedHashMap<String, MutableList<String>>()
        liveComps.forEach { comp ->
            comp.hexPlacements.forEach { p ->
                val cleanHolder = formatChampionDisplayName(p.unitName).ifBlank { p.unitName }
                p.items.forEach { rawItem ->
                    val label = formatRiotAssetLabel(rawItem)
                    holdersByItem.getOrPut(normKey(rawItem)) { mutableListOf() }.add(cleanHolder)
                    holdersByItem.getOrPut(normKey(label)) { mutableListOf() }.add(cleanHolder)
                }
            }
        }

        val cdragonItems = cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }?.items.orEmpty()
        val cdragonItemNorms = cdragonItems.mapTo(HashSet()) { normKey(it.name) }

        val byNormName = LinkedHashMap<String, ItemTierEntry>()
        existing.forEach { item ->
            val cleanName = formatRiotAssetLabel(item.name).ifBlank { item.name }
            val norm = normKey(cleanName)
            // On Set rollover, drop retired-set emblems that don't belong to the active set
            if (setRolledOver && cleanName.contains("Emblem", ignoreCase = true) &&
                cdragonItemNorms.isNotEmpty() && !cdragonItemNorms.contains(norm) &&
                academyTiers?.itemTiersByKey?.containsKey(norm) != true
            ) {
                return@forEach
            }
            val apiTier = academyTiers?.itemTiersByKey?.get(norm)
            val newTier = apiTier ?: item.tier
            val newAvg = if (apiTier != null) tierToAvg(apiTier) else item.avgPlacement
            val newTop4 = if (apiTier != null) avgToTop4(newAvg) else item.top4Rate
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

                    // Skip obsolete Set emblems not in live TFTAcademy tierlist unless current set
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
            val norm = normKey(rec.name)
            if (norm.isBlank()) return@forEach
            val existingItem = byNormName[norm]
            if (existingItem != null) {
                // Always apply authoritative CommunityDragon description & recipe updates so live buffs/nerfs/reworks propagate automatically
                val freshDesc = rec.description.takeIf { it.isNotBlank() && !isGenericFallbackDescription(it) }
                val upgradedDesc = freshDesc ?: existingItem.statsSummary
                val upgradedComps = if (rec.components.isNotEmpty()) rec.components else existingItem.components
                if (upgradedDesc != existingItem.statsSummary || upgradedComps != existingItem.components) {
                    byNormName[norm] = existingItem.copy(statsSummary = upgradedDesc, components = upgradedComps)
                }
                return@forEach
            }
            if (!rec.isCurrentSetSpecific && academyTiers?.itemTiersByKey?.containsKey(norm) != true && rec.components.isEmpty()) {
                return@forEach
            }
            val tier = academyTiers?.itemTiersByKey?.get(norm) ?: TierRank.B
            val avg = tierToAvg(tier)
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
                top4Rate = avgToTop4(avg),
                bestHolders = holdersByItem[norm]?.distinct()?.take(4).orEmpty()
            )
        }

        // Guarantee any item listed in TFTAcademy item tierlist is represented
        academyTiers?.itemTiersByKey?.forEach { (rawOrNorm, rank) ->
            val label = formatRiotAssetLabel(rawOrNorm)
            val norm = normKey(label)
            if (norm.isBlank() || byNormName.containsKey(norm)) return@forEach
            if (rawOrNorm == norm) return@forEach // skip duplicate normalized keys; only iterate raw IDs
            val avg = tierToAvg(rank)
            val resolvedDesc = TftAssetIconResolver.resolveItemDescription(label, targetEnv)
            val category = classifyItemCategory(label, resolvedDesc.orEmpty())
            byNormName[norm] = ItemTierEntry(
                id = "${itemPrefix}_$norm",
                name = label,
                tier = rank,
                environment = targetEnv,
                category = category,
                components = TftAssetIconResolver.resolveItemComponents(label, targetEnv),
                statsSummary = resolvedDesc ?: buildDescriptiveItemFallback(label, category),
                avgPlacement = avg,
                top4Rate = avgToTop4(avg),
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
        cdragonCatalog: CDragonSetCatalogSnapshot? = null
    ): List<AugmentTierEntry> {
        val compsByAugment = LinkedHashMap<String, MutableList<String>>()
        liveComps.forEach { comp ->
            comp.augmentPriorities.forEach { aug ->
                compsByAugment.getOrPut(normKey(aug)) { mutableListOf() }.add(comp.title)
                compsByAugment.getOrPut(normKey(formatRiotAssetLabel(aug))) { mutableListOf() }.add(comp.title)
            }
        }

        val cdragonAugs = cdragonCatalog?.takeIf { it.setNumber == liveSetNumber }?.augments.orEmpty()
        val cdragonAugNorms = cdragonAugs.mapTo(HashSet()) { normKey(it.name) }

        val byNormName = LinkedHashMap<String, AugmentTierEntry>()
        existing.forEach { aug ->
            val cleanName = formatRiotAssetLabel(aug.name).ifBlank { aug.name }
            val norm = normKey(cleanName)
            if (setRolledOver && cdragonAugNorms.isNotEmpty() && !cdragonAugNorms.contains(norm) &&
                academyTiers?.augmentTiersByKey?.containsKey(norm) != true &&
                (cleanName.contains("Crest", ignoreCase = true) || cleanName.contains("Crown", ignoreCase = true) || cleanName.contains("Emblem", ignoreCase = true))
            ) {
                return@forEach
            }
            val apiTier = academyTiers?.augmentTiersByKey?.get(norm)
            val apiRank = academyTiers?.augmentRanksByKey?.get(norm)
            val newTier = apiTier ?: aug.tier
            val newAvg = if (apiTier != null) tierToAvg(apiTier) else aug.avgPlacement
            val newTop4 = if (apiTier != null) avgToTop4(newAvg) else aug.top4Rate
            val matchedComps = if (liveComps.isNotEmpty()) {
                compsByAugment[norm]?.distinct()?.take(4).orEmpty()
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

                    val tier = academyTiers?.augmentTiersByKey?.get(norm) ?: TierRank.B
                    val rank = academyTiers?.augmentRanksByKey?.get(norm) ?: when {
                        name.contains("Crown", true) || name.contains("Prismatic", true) -> AugmentTier.PRISMATIC
                        name.endsWith(" I") -> AugmentTier.SILVER
                        else -> AugmentTier.GOLD
                    }
                    val avg = tierToAvg(tier)
                    val ddDesc = sanitizeTftDescription(
                        obj.optString("desc").ifBlank { obj.optString("description") }
                    )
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
                        synergyComps = compsByAugment[norm]?.distinct()?.take(3).orEmpty()
                    )
                }
            }
        }

        // Merge any newly added active Set augments from CommunityDragon
        val augPrefix = if (targetEnv == TftEnvironment.PBE) "pbe_aug" else "live_aug"
        cdragonAugs.forEach { rec ->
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
            if (!rec.isCurrentSetSpecific && academyTiers?.augmentTiersByKey?.containsKey(norm) != true) {
                return@forEach
            }
            val tier = academyTiers?.augmentTiersByKey?.get(norm) ?: TierRank.B
            val rank = academyTiers?.augmentRanksByKey?.get(norm) ?: rec.rarity
            val avg = tierToAvg(tier)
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
                top4Rate = avgToTop4(avg),
                description = resolvedDesc,
                synergyComps = compsByAugment[norm]?.distinct()?.take(3).orEmpty()
            )
        }

        // Guarantee any augment in TFTAcademy augment tierlist is represented
        academyTiers?.augmentTiersByKey?.forEach { (rawOrNorm, rank) ->
            val label = formatRiotAssetLabel(rawOrNorm)
            val norm = normKey(label)
            if (norm.isBlank() || byNormName.containsKey(norm)) return@forEach
            if (rawOrNorm == norm) return@forEach
            val avg = tierToAvg(rank)
            val augTier = academyTiers.augmentRanksByKey[rawOrNorm] ?: AugmentTier.GOLD
            val resolvedDesc = TftAssetIconResolver.resolveAugmentDescription(label, targetEnv)
                ?: buildDescriptiveAugmentFallback(label)
            byNormName[norm] = AugmentTierEntry(
                id = "${augPrefix}_$norm",
                name = label,
                tier = rank,
                augmentTier = augTier,
                environment = targetEnv,
                category = if (label.contains("Emblem", true) || label.contains("Crest", true) || label.contains("Crown", true)) {
                    "Trait / Emblem"
                } else {
                    "Combat / Items"
                },
                avgPlacement = avg,
                top4Rate = avgToTop4(avg),
                description = resolvedDesc,
                synergyComps = compsByAugment[norm]?.distinct()?.take(3).orEmpty()
            )
        }

        return byNormName.values.sortedWith(
            compareBy<AugmentTierEntry> { it.tier.sortOrder }
                .thenBy { it.avgPlacement }
                .thenBy { it.name }
        )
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

    private fun normKey(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
}
