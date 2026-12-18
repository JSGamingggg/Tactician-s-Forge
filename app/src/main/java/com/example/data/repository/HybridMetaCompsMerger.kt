package com.example.data.repository

import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.hasRealStats
import com.example.data.model.TierRank
import com.example.data.network.TftNinjaChampionRecommendation
import com.example.data.network.TftNinjaCompsScraper
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Strictly enforces and merges the active hybrid composition pipelines:
 * - LIVE: MetaTFT (real-time match stats/clusters) + TFTAcademy (Challenger curated guides) ONLY
 * - PBE:  MetaTFT (PBE match data/clusters) + Mobalytics (curated PBE guides) ONLY
 *
 * No other composition sources are allowed to enter LIVE or PBE.
 */
object HybridMetaCompsMerger {

    fun isAllowedLiveSource(comp: MetaComp): Boolean {
        if (comp.id.startsWith("custom_")) return true
        return comp.sourceUrl.contains("metatft.com", ignoreCase = true) ||
            comp.sourceUrl.contains("tftacademy.com", ignoreCase = true)
    }

    fun isAllowedPbeSource(comp: MetaComp): Boolean {
        if (comp.id.startsWith("custom_")) return true
        return comp.sourceUrl.contains("metatft.com", ignoreCase = true) ||
            comp.sourceUrl.contains("mobalytics.gg", ignoreCase = true)
    }

    fun isAllowedCompForEnvironment(comp: MetaComp, environment: TftEnvironment): Boolean =
        when (environment) {
            TftEnvironment.LIVE -> isAllowedLiveSource(comp)
            TftEnvironment.PBE -> isAllowedPbeSource(comp)
        }

    /**
     * Merges LIVE MetaTFT stats clusters with TFTAcademy curated guides.
     * - Matched comps keep TFTAcademy's curated positioning, leveling stages, notes, and Team Planner code
     *   while upgrading placement/top4/win/pick metrics from MetaTFT's real-time match data.
     * - High-performing MetaTFT-only clusters without a TFTAcademy guide are also included so brand-new
     *   patch/hotfix comps appear automatically before manual guides are written.
     */
    fun mergeLiveHybrid(
        metaTftLiveComps: List<MetaComp>,
        tftAcademyLiveComps: List<MetaComp>
    ): List<MetaComp> {
        val allowedMetaTft = metaTftLiveComps
            .filter { it.sourceUrl.contains("metatft.com", ignoreCase = true) }
            .map { it.copy(environment = TftEnvironment.LIVE) }
        val allowedAcademy = tftAcademyLiveComps
            .filter { it.sourceUrl.contains("tftacademy.com", ignoreCase = true) }
            .map { it.copy(environment = TftEnvironment.LIVE) }

        return mergeDataAndGuides(
            dataComps = allowedMetaTft,
            guideComps = allowedAcademy,
            hybridBadge = "Live data + guide",
            guideOnlyBadge = "Guide",
            dataOnlyBadge = "Live data"
        )
    }

    /**
     * Merges PBE MetaTFT match data clusters with Mobalytics curated PBE guides.
     * - Matched comps pair Mobalytics' curated PBE guide structure (positioning, leveling, tips)
     *   with MetaTFT's live PBE lobby statistics (avg placement, top 4%, win%, pick%).
     * - Unmatched MetaTFT PBE clusters and Mobalytics PBE guides are both retained so PBE stays
     *   populated from Day 1 of every PBE patch or new set cycle.
     */
    fun mergePbeHybrid(
        metaTftPbeComps: List<MetaComp>,
        mobalyticsPbeComps: List<MetaComp>
    ): List<MetaComp> {
        val allowedMetaTft = metaTftPbeComps
            .filter { it.sourceUrl.contains("metatft.com", ignoreCase = true) }
            .map { it.copy(environment = TftEnvironment.PBE) }
        val allowedMobalytics = mobalyticsPbeComps
            .filter { it.sourceUrl.contains("mobalytics.gg", ignoreCase = true) }
            .map { it.copy(environment = TftEnvironment.PBE) }

        return mergeDataAndGuides(
            dataComps = allowedMetaTft,
            guideComps = allowedMobalytics,
            hybridBadge = "Live data + guide",
            guideOnlyBadge = "Guide",
            dataOnlyBadge = "Live data"
        )
    }

    /**
     * Builds champion item/comp recommendations from the merged LIVE or PBE hybrid comps
     * plus optional MetaTFT direct recommendations so the Tiers tab stays 100% synced.
     */
    fun buildChampionRecommendations(
        comps: List<MetaComp>,
        metaTftRecs: Map<String, TftNinjaChampionRecommendation> = emptyMap()
    ): Map<String, TftNinjaChampionRecommendation> {
        val itemsByChamp = LinkedHashMap<String, MutableMap<String, Int>>()
        val compsByChamp = LinkedHashMap<String, MutableList<String>>()
        val avgByChamp = LinkedHashMap<String, MutableList<Double>>()
        val top4ByChamp = LinkedHashMap<String, MutableList<Double>>()
        val displayByKey = LinkedHashMap<String, String>()

        metaTftRecs.forEach { (key, rec) ->
            val norm = norm(key)
            displayByKey[norm] = rec.championName
            val itemMap = itemsByChamp.getOrPut(norm) { LinkedHashMap() }
            rec.recommendedItems.forEachIndexed { idx, item ->
                itemMap[item] = (itemMap[item] ?: 0) + (5 - idx).coerceAtLeast(1) * 2
            }
            compsByChamp.getOrPut(norm) { mutableListOf() }.addAll(rec.recommendedCompTitles)
            rec.avgPlacement?.let { avgByChamp.getOrPut(norm) { mutableListOf() }.add(it) }
            rec.top4Rate?.let { top4ByChamp.getOrPut(norm) { mutableListOf() }.add(it) }
        }

        comps.forEach { comp ->
            comp.hexPlacements.forEach { placement ->
                val key = norm(placement.unitName)
                if (key.isBlank()) return@forEach
                displayByKey.putIfAbsent(key, placement.unitName)
                compsByChamp.getOrPut(key) { mutableListOf() }.add(comp.title)
                // Stats-forming comps carry 0.0 placeholders; averaging
                // them in would invent champion stats.
                if (comp.hasRealStats) {
                    avgByChamp.getOrPut(key) { mutableListOf() }.add(comp.avgPlacement)
                    top4ByChamp.getOrPut(key) { mutableListOf() }.add(comp.top4Rate)
                }
                val itemMap = itemsByChamp.getOrPut(key) { LinkedHashMap() }
                placement.items.forEachIndexed { idx, item ->
                    itemMap[item] = (itemMap[item] ?: 0) + (4 - idx).coerceAtLeast(1) * 2
                }
            }
        }

        val out = LinkedHashMap<String, TftNinjaChampionRecommendation>()
        displayByKey.forEach { (key, displayName) ->
            val topItems = itemsByChamp[key].orEmpty()
                .entries.sortedByDescending { it.value }.map { it.key }.take(5)
            val titles = compsByChamp[key].orEmpty().distinct().take(5)
            val avg = avgByChamp[key]?.takeIf { it.isNotEmpty() }?.average()
                ?.let { (it * 100.0).roundToInt() / 100.0 }
            val top4 = top4ByChamp[key]?.takeIf { it.isNotEmpty() }?.average()
                ?.let { (it * 10.0).roundToInt() / 10.0 }
            val tier = avg?.let {
                when {
                    it <= 4.15 -> TierRank.S
                    it <= 4.42 -> TierRank.A
                    it <= 4.68 -> TierRank.B
                    else -> TierRank.C
                }
            }
            out[key] = TftNinjaChampionRecommendation(
                championName = displayName,
                recommendedItems = topItems,
                recommendedCompTitles = titles,
                avgPlacement = avg,
                top4Rate = top4,
                tier = tier
            )
        }
        return out
    }

    private fun mergeDataAndGuides(
        dataComps: List<MetaComp>,
        guideComps: List<MetaComp>,
        hybridBadge: String,
        guideOnlyBadge: String,
        dataOnlyBadge: String
    ): List<MetaComp> {
        if (dataComps.isEmpty() && guideComps.isEmpty()) return emptyList()
        if (guideComps.isEmpty()) {
            return TftNinjaCompsScraper.sortCompsTierSDown(
                dataComps.map { it.copy(trendDelta = dataOnlyBadge) }
            )
        }
        if (dataComps.isEmpty()) {
            return TftNinjaCompsScraper.sortCompsTierSDown(
                guideComps.map { it.copy(trendDelta = guideOnlyBadge) }
            )
        }

        val matchedDataIndices = HashSet<Int>()
        val merged = mutableListOf<MetaComp>()

        for (guide in guideComps) {
            val bestIdx = findBestMatchingDataCompIndex(guide, dataComps, matchedDataIndices)
            if (bestIdx != null) {
                matchedDataIndices.add(bestIdx)
                val data = dataComps[bestIdx]
                merged.add(combineGuideWithStats(guide, data, hybridBadge))
            } else {
                merged.add(guide.copy(trendDelta = guide.trendDelta.ifBlank { guideOnlyBadge }))
            }
        }

        dataComps.forEachIndexed { idx, data ->
            if (idx !in matchedDataIndices) {
                merged.add(data.copy(trendDelta = dataOnlyBadge))
            }
        }

        return TftNinjaCompsScraper.sortCompsTierSDown(
            merged.distinctBy { it.id }
        )
    }

    private fun findBestMatchingDataCompIndex(
        guide: MetaComp,
        dataComps: List<MetaComp>,
        usedIndices: Set<Int>
    ): Int? {
        val guideUnits = unitSet(guide)
        val guideTitle = norm(guide.title)
        val guideCarry = norm(guide.carryName)

        var bestIdx: Int? = null
        var bestScore = 0.0

        dataComps.forEachIndexed { idx, data ->
            if (idx in usedIndices) return@forEachIndexed
            val dataUnits = unitSet(data)
            val dataTitle = norm(data.title)
            val dataCarry = norm(data.carryName)

            val intersection = guideUnits.intersect(dataUnits).size
            val union = guideUnits.union(dataUnits).size.coerceAtLeast(1)
            val jaccard = intersection.toDouble() / union.toDouble()
            val carryMatches = guideCarry.isNotBlank() && guideCarry == dataCarry
            val titleMatches = guideTitle.isNotBlank() && dataTitle.isNotBlank() &&
                (guideTitle == dataTitle || guideTitle.contains(dataTitle) || dataTitle.contains(guideTitle))

            val score = jaccard +
                (if (carryMatches) 0.18 else 0.0) +
                (if (titleMatches) 0.30 else 0.0)

            val qualifies = (intersection >= 4 && jaccard >= 0.45) ||
                (carryMatches && intersection >= 3 && jaccard >= 0.35) ||
                (titleMatches && intersection >= 2)

            if (qualifies && score > bestScore) {
                bestScore = score
                bestIdx = idx
            }
        }
        return bestIdx
    }

    private fun combineGuideWithStats(
        guide: MetaComp,
        data: MetaComp,
        hybridBadge: String
    ): MetaComp {
        // Fill missing per-unit items on guide placements from MetaTFT's real item builds
        val dataItemsByUnit = data.hexPlacements
            .filter { it.items.isNotEmpty() }
            .associate { norm(it.unitName) to it.items }

        val enrichedPlacements = if (guide.hexPlacements.isNotEmpty()) {
            guide.hexPlacements.map { p ->
                if (p.items.isEmpty()) {
                    val dataItems = dataItemsByUnit[norm(p.unitName)].orEmpty()
                    if (dataItems.isNotEmpty()) p.copy(items = dataItems) else p
                } else {
                    p
                }
            }
        } else {
            data.hexPlacements
        }

        val combinedAugments = (guide.augmentPriorities + data.augmentPriorities).distinct().take(6)
        val combinedTraits = guide.traits.ifEmpty { data.traits }
        val combinedStages = guide.levelGuideStages.ifEmpty { data.levelGuideStages }
        val reconciledTier = reconcileTier(guide.tier, data.tier)

        val statsSummary = "Stats: Avg ${"%.2f".format(Locale.US, data.avgPlacement)} • Top 4 ${"%.1f".format(Locale.US, data.top4Rate)}% • Win ${"%.1f".format(Locale.US, data.winRate)}%"
        val mergedNotes = when {
            guide.notes.isBlank() -> statsSummary
            guide.notes.contains("Stats: Avg", ignoreCase = true) -> guide.notes
            else -> "${guide.notes.trim()} • $statsSummary"
        }

        return guide.copy(
            tier = reconciledTier,
            avgPlacement = data.avgPlacement,
            top4Rate = data.top4Rate,
            winRate = data.winRate,
            pickRate = data.pickRate,
            trendDelta = hybridBadge,
            isTrending = guide.isTrending || data.isTrending || reconciledTier == TierRank.S,
            traits = combinedTraits,
            hexPlacements = enrichedPlacements,
            augmentPriorities = combinedAugments,
            levelGuideStages = combinedStages,
            earlyUnits = guide.earlyUnits.ifEmpty { data.earlyUnits },
            earlyItemHolder = guide.earlyItemHolder.ifBlank { data.earlyItemHolder },
            levelUpUnits = guide.levelUpUnits.ifEmpty { data.levelUpUnits },
            teamPlannerCode = guide.teamPlannerCode.ifBlank { data.teamPlannerCode },
            notes = mergedNotes,
            // Ranked stats (incl. games/trend) come from the data comp;
            // a guide matched to real stats is no longer stats-forming.
            games = data.games,
            trend = data.trend ?: guide.trend,
            statsForming = data.statsForming && guide.statsForming,
            metaTitle = guide.metaTitle.ifBlank { data.metaTitle },
            difficulty = guide.difficulty.ifBlank { data.difficulty },
            updatedAtMillis = maxOf(guide.updatedAtMillis, data.updatedAtMillis)
        )
    }

    private fun reconcileTier(guideTier: TierRank, dataTier: TierRank): TierRank {
        // X is an unrated guide, not a tier below C: averaging it with
        // real stats invented an X-TIER pill on a comp with games
        // (avg 4.73, 1,719 games, 18 Dec 2026). Stats win.
        if (guideTier == TierRank.X) return dataTier
        if (dataTier == TierRank.X) return guideTier
        val avgOrder = ((guideTier.sortOrder + dataTier.sortOrder) / 2.0).roundToInt()
        return TierRank.entries.minByOrNull { kotlin.math.abs(it.sortOrder - avgOrder) } ?: guideTier
    }

    private fun unitSet(comp: MetaComp): Set<String> {
        val names = if (comp.coreUnits.isNotEmpty()) comp.coreUnits else comp.hexPlacements.map { it.unitName }
        return names.map(::norm).filter { it.isNotBlank() }.toSet()
    }

    private fun norm(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
}
