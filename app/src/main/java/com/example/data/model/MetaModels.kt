package com.example.data.model

data class HexUnitPlacement(
    val unitName: String,
    val row: Int, // 0 (frontline) .. 3 (backline)
    val col: Int, // 0 .. 6
    val cost: Int,
    val items: List<String> = emptyList(),
    val otherItems: List<String> = emptyList(),
    val isCarry: Boolean = false,
    val stars: Int = 2
) {
    fun encode(): String = "$unitName@$row,$col@${items.joinToString(",")}"

    companion object {
        fun decode(raw: String): HexUnitPlacement? {
            val parts = raw.split("@")
            if (parts.size < 2) return null
            val coords = parts[1].split(",")
            if (coords.size != 2) return null
            val r = coords[0].toIntOrNull() ?: return null
            val c = coords[1].toIntOrNull() ?: return null
            val items = if (parts.size >= 3 && parts[2].isNotBlank()) {
                parts[2].split(",").map { it.trim() }.filter { it.isNotEmpty() }
            } else emptyList()
            return HexUnitPlacement(
                unitName = parts[0],
                row = r.coerceIn(0, 3),
                col = c.coerceIn(0, 6),
                cost = 4,
                items = items,
                isCarry = items.isNotEmpty()
            )
        }
    }
}

data class LevelProgressionStep(
    val level: Int,
    val levelLabel: String,
    val stageTiming: String,
    val board: List<String> = emptyList(),
    val keep: List<String> = emptyList(),
    val add: List<String> = emptyList(),
    val remove: List<String> = emptyList(),
    val actionTip: String = ""
)

data class LevelTransitionStage(
    val levelLabel: String,
    val stageTiming: String,
    val units: List<String> = emptyList(),
    val actionTip: String = ""
)

data class MetaComp(
    val id: String,
    val environment: TftEnvironment,
    val title: String,
    val tier: TierRank,
    val playstyle: String,
    val avgPlacement: Double,
    val top4Rate: Double,
    val winRate: Double,
    val pickRate: Double,
    val trendDelta: String,
    val isTrending: Boolean,
    val patchTag: String,
    val carryName: String,
    val traits: List<String>,
    val coreUnits: List<String>,
    val hexPlacements: List<HexUnitPlacement>,
    val augmentPriorities: List<String>,
    val levelingGuide: String,
    val notes: String,
    val setName: String = environment.setName,
    val sourceUrl: String = "https://www.metatft.com/comps",
    val teamPlannerCode: String = "",
    val levelGuideStages: List<LevelTransitionStage> = emptyList(),
    val earlyUnits: List<String> = emptyList(),
    val earlyItemHolder: String = "",
    val levelUpUnits: List<String> = emptyList(),
    // Website parity fields (set19_comps.json). Defaults mean "unknown":
    // games 0 / trend null / updatedAtMillis 0 are never shown as numbers.
    val games: Long = 0L,
    val trend: Double? = null,
    val statsForming: Boolean = false,
    val metaTitle: String = "",
    val difficulty: String = "",
    val updatedAtMillis: Long = 0L
)

/**
 * Same rule as the website's hasRealStats(): a comp only carries ranked
 * stats when real games back it. Guide-only / custom comps are
 * "stats forming" and must never render avg 0.00-style placeholders.
 */
val MetaComp.hasRealStats: Boolean
    get() = !statsForming && games > 0L && avgPlacement > 0.0

data class ChampionTierEntry(
    val id: String,
    val name: String,
    val cost: Int,
    val tier: TierRank,
    val environment: TftEnvironment,
    val traits: List<String>,
    val role: String,
    val avgPlacement: Double,
    val top4Rate: Double,
    val bestItems: List<String>,
    val synergyComps: List<String>,
    val patchDelta: DeltaType? = null,
    val patchNote: String = "",
    val abilityName: String = "",
    val abilityDescription: String = ""
)

data class BalanceChangeEntry(
    val id: String,
    val targetName: String,
    val category: String, // Champion, Trait, Augment, System
    val deltaType: DeltaType,
    val summary: String,
    val previousValue: String,
    val newValue: String
)

data class PatchUpdateRecord(
    val id: String,
    val environment: TftEnvironment,
    val version: String,
    val title: String,
    val releaseDate: String,
    val isMajorPatch: Boolean,
    val headline: String,
    val highlights: List<String>,
    val balanceChanges: List<BalanceChangeEntry>,
    val trendingCompIds: List<String>,
    val sourceUrl: String = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/"
)

data class LiveVersionInfo(
    val livePatchVersion: String,
    val pbePatchVersion: String,
    val source: String,
    val checkedAtMillis: Long,
    val liveSetName: String = TftEnvironment.LIVE.setName,
    val pbeSetName: String = TftEnvironment.PBE.setName
)

data class ItemTierEntry(
    val id: String,
    val name: String,
    val tier: TierRank,
    val environment: TftEnvironment,
    val category: ItemCategory,
    val components: List<String>,
    val statsSummary: String,
    val avgPlacement: Double,
    val top4Rate: Double,
    val bestHolders: List<String>,
    val patchDelta: DeltaType? = null,
    val patchNote: String = "",
    // Website catalogue flags, needed for the web item categories
    // (Radiant / Artifact) and the "builds into n" row sub-line.
    val artifact: Boolean = false,
    val radiant: Boolean = false,
    val buildsInto: List<String> = emptyList()
)

data class AugmentTierEntry(
    val id: String,
    val name: String,
    val tier: TierRank,
    val augmentTier: AugmentTier,
    val environment: TftEnvironment,
    val category: String,
    val avgPlacement: Double,
    val top4Rate: Double,
    val description: String,
    val synergyComps: List<String>,
    val patchDelta: DeltaType? = null,
    val patchNote: String = ""
)

data class TraitTierEntry(
    val id: String,
    val name: String,
    val tier: TierRank,
    val environment: TftEnvironment,
    val breakpoints: List<Int> = emptyList(),
    val description: String = "",
    val champions: List<String> = emptyList(),
    val synergyComps: List<String> = emptyList(),
    // 0.0 = unknown. The old 4.25 / 51.0 defaults were invented numbers
    // dressed as stats; the website never shows trait avg/top-4.
    val avgPlacement: Double = 0.0,
    val top4Rate: Double = 0.0,
    val patchDelta: DeltaType? = null,
    val patchNote: String = ""
)

data class OfflineCacheStatus(
    val isReady: Boolean = false,
    val isOfflineFallback: Boolean = false,
    val cachedAtMillis: Long = 0L,
    val compsCount: Int = 0,
    val championsCount: Int = 0,
    val traitsCount: Int = 0,
    val itemsCount: Int = 0,
    val augmentsCount: Int = 0,
    val prefetchedAssetsCount: Int = 0,
    val totalPrefetchAssets: Int = 0,
    val isPrefetchingAssets: Boolean = false
)

data class MetaSyncResult(
    val versionInfo: LiveVersionInfo,
    val cacheStatus: OfflineCacheStatus,
    val newLivePatchDetected: Boolean = false,
    val newPbePatchDetected: Boolean = false,
    val newlyAddedComps: List<MetaComp> = emptyList(),
    val compsUpdatedDetected: Boolean = false,
    val syncedFromNetwork: Boolean = false,
    val catalogAssetsUpdated: Boolean = false
)

