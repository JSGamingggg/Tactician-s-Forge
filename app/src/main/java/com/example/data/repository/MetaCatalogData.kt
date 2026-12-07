package com.example.data.repository

import com.example.data.model.AugmentTier
import com.example.data.model.AugmentTierEntry
import com.example.data.model.BalanceChangeEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.DeltaType
import com.example.data.model.ItemCategory
import com.example.data.model.ItemTierEntry
import com.example.data.model.MetaComp
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank

object MetaCatalogData {

    /**
     * All legacy pre-seeded compositions have been removed.
     * Team compositions are fetched exclusively from https://tft.ninja/comps (LIVE)
     * and https://tft.ninja/comps?e=pbe (PBE).
     */
    val liveComps: List<MetaComp> = emptyList()

    val pbeComps: List<MetaComp> = emptyList()

    val liveChampions: List<ChampionTierEntry> = listOf(
        ChampionTierEntry("live_sona", "Sona", 7, TierRank.S, TftEnvironment.LIVE, listOf("Composer", "Prodigy"), "7-Cost Carry", 3.42, 66.8, listOf("Guinsoo's Rageblade", "Spear of Shojin", "Archangel's Staff"), emptyList()),
        ChampionTierEntry("live_ahri", "Ahri", 4, TierRank.S, TftEnvironment.LIVE, listOf("KDA", "Arcanist"), "AP Carry", 3.55, 64.2, listOf("Blue Buff", "Jeweled Gauntlet", "Nashor's Tooth"), emptyList()),
        ChampionTierEntry("live_jinx", "Jinx", 4, TierRank.S, TftEnvironment.LIVE, listOf("Ionic Spark", "Trickshot"), "AD Carry", 3.58, 63.4, listOf("Guinsoo's Rageblade", "Infinity Edge", "Last Whisper"), emptyList()),
        ChampionTierEntry("live_ashe", "Ashe", 4, TierRank.S, TftEnvironment.LIVE, listOf("Beach Pop", "Swiftstriker"), "AD Carry", 3.64, 62.1, listOf("Guinsoo's Rageblade", "Infinity Edge", "Last Whisper"), emptyList()),
        ChampionTierEntry("live_renekton", "Renekton", 4, TierRank.A, TftEnvironment.LIVE, listOf("Beach Pop", "Juggernaut"), "Main Tank", 3.82, 58.6, listOf("Warmog's Armor", "Gargoyle Stoneplate", "Dragon's Claw"), emptyList()),
        ChampionTierEntry("live_jhin", "Jhin", 4, TierRank.A, TftEnvironment.LIVE, listOf("Classical", "Trickshot"), "AD Carry", 3.88, 57.6, listOf("Infinity Edge", "Last Whisper", "Giant Slayer"), emptyList()),
        ChampionTierEntry("live_akali", "Akali", 4, TierRank.A, TftEnvironment.LIVE, listOf("True Damage", "Slayer"), "Melee Carry", 3.95, 55.9, listOf("Bloodthirster", "Titan's Resolve", "Hand of Justice"), emptyList()),
        ChampionTierEntry("live_taric", "Taric", 4, TierRank.A, TftEnvironment.LIVE, listOf("Disco", "Bodyguard"), "Frontline Tank", 3.98, 55.4, listOf("Warmog's Armor", "Bramble Vest", "Dragon's Claw"), emptyList())
    )

    val pbeChampions: List<ChampionTierEntry> = listOf(
        ChampionTierEntry("pbe_sona", "Sona", 7, TierRank.S, TftEnvironment.PBE, listOf("Composer", "Prodigy"), "7-Cost Carry", 3.40, 67.2, listOf("Guinsoo's Rageblade", "Spear of Shojin", "Archangel's Staff"), emptyList()),
        ChampionTierEntry("pbe_ahri", "Ahri", 4, TierRank.S, TftEnvironment.PBE, listOf("KDA", "Arcanist"), "AP Carry", 3.52, 64.8, listOf("Blue Buff", "Jeweled Gauntlet", "Nashor's Tooth"), emptyList()),
        ChampionTierEntry("pbe_jinx", "Jinx", 4, TierRank.S, TftEnvironment.PBE, listOf("Ionic Spark", "Trickshot"), "AD Carry", 3.56, 63.9, listOf("Guinsoo's Rageblade", "Infinity Edge", "Last Whisper"), emptyList()),
        ChampionTierEntry("pbe_ashe", "Ashe", 4, TierRank.S, TftEnvironment.PBE, listOf("Beach Pop", "Swiftstriker"), "AD Carry", 3.62, 62.4, listOf("Guinsoo's Rageblade", "Infinity Edge", "Last Whisper"), emptyList()),
        ChampionTierEntry("pbe_renekton", "Renekton", 4, TierRank.A, TftEnvironment.PBE, listOf("Beach Pop", "Juggernaut"), "Main Tank", 3.80, 58.9, listOf("Warmog's Armor", "Gargoyle Stoneplate", "Dragon's Claw"), emptyList()),
        ChampionTierEntry("pbe_jhin", "Jhin", 4, TierRank.A, TftEnvironment.PBE, listOf("Classical", "Trickshot"), "AD Carry", 3.86, 57.9, listOf("Infinity Edge", "Last Whisper", "Giant Slayer"), emptyList()),
        ChampionTierEntry("pbe_akali", "Akali", 4, TierRank.A, TftEnvironment.PBE, listOf("True Damage", "Slayer"), "Melee Carry", 3.92, 56.2, listOf("Bloodthirster", "Titan's Resolve", "Hand of Justice"), emptyList()),
        ChampionTierEntry("pbe_taric", "Taric", 4, TierRank.A, TftEnvironment.PBE, listOf("Disco", "Bodyguard"), "Frontline Tank", 3.96, 55.8, listOf("Warmog's Armor", "Bramble Vest", "Dragon's Claw"), emptyList())
    )

    // Patch seeds: Riot official pages only, summary + link (the full
    // notes text is Riot's writing and is not reproduced). Live data
    // replaces these on the first successful refresh.
    val livePatches: List<PatchUpdateRecord> = listOf(
        PatchUpdateRecord(
            id = "riot_live_191",
            environment = TftEnvironment.LIVE,
            version = "19.1",
            title = "Teamfight Tactics patch 19.1",
            releaseDate = "2026-12-01",
            isMajorPatch = true,
            headline = "Official patch 19.1 notes are published — read the full notes on Riot's site.",
            highlights = emptyList(),
            balanceChanges = emptyList(),
            trendingCompIds = emptyList(),
            sourceUrl = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-1/"
        )
    )

    val pbePatches: List<PatchUpdateRecord> = listOf(
        PatchUpdateRecord(
            id = "riot_pbe_192",
            environment = TftEnvironment.PBE,
            version = "19.2-PBE",
            title = "Teamfight Tactics patch 19.2 (PBE)",
            releaseDate = "",
            isMajorPatch = true,
            headline = "Official patch 19.2 notes aren't published yet — they will appear on Riot's site when they land.",
            highlights = emptyList(),
            balanceChanges = emptyList(),
            trendingCompIds = emptyList(),
            sourceUrl = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-2-pbe/"
        )
    )

    val liveItems: List<ItemTierEntry> = listOf(
        ItemTierEntry(
            id = "live_item_blue_buff",
            name = "Blue Buff",
            tier = TierRank.S,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.AP,
            components = listOf("Tear of the Goddess", "Tear of the Goddess"),
            statsSummary = "+20 Mana, +20 AP, -10 Max Mana & +8% Dmg on Takedown",
            avgPlacement = 3.54,
            top4Rate = 63.8,
            bestHolders = listOf("Ahri", "Kog'Maw", "Syndra"),
            patchDelta = DeltaType.BUFF,
            patchNote = "18.7: Takedown bonus damage window extended to 8s"
        ),
        ItemTierEntry(
            id = "live_item_jeweled_gauntlet",
            name = "Jeweled Gauntlet",
            tier = TierRank.S,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.AP,
            components = listOf("Needlessly Large Rod", "Sparring Gloves"),
            statsSummary = "+35 AP, +35% Crit Chance, Ability Can Crit",
            avgPlacement = 3.59,
            top4Rate = 62.5,
            bestHolders = listOf("Ahri", "Veigar", "Gwen")
        ),
        ItemTierEntry(
            id = "live_item_warmogs",
            name = "Warmog's Armor",
            tier = TierRank.S,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.TANK,
            components = listOf("Giant's Belt", "Giant's Belt"),
            statsSummary = "+600 Bonus HP, +12% Max Health",
            avgPlacement = 3.62,
            top4Rate = 61.9,
            bestHolders = listOf("Ornn", "Shen", "Amumu")
        ),
        ItemTierEntry(
            id = "live_item_infinity_edge",
            name = "Infinity Edge",
            tier = TierRank.S,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.AD,
            components = listOf("B.F. Sword", "Sparring Gloves"),
            statsSummary = "+35% AD, +35% Crit Chance, Ability Can Crit",
            avgPlacement = 3.66,
            top4Rate = 61.1,
            bestHolders = listOf("Jhin", "Tristana", "Corki")
        ),
        ItemTierEntry(
            id = "live_item_guinsoos",
            name = "Guinsoo's Rageblade",
            tier = TierRank.A,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.ATTACK_SPEED,
            components = listOf("Recurve Bow", "Needlessly Large Rod"),
            statsSummary = "+10 AP, +15% AS, +5% Stacking AS per attack",
            avgPlacement = 3.81,
            top4Rate = 58.4,
            bestHolders = listOf("Tristana", "Zilean", "Kog'Maw", "Bard")
        ),
        ItemTierEntry(
            id = "live_item_shojin",
            name = "Spear of Shojin",
            tier = TierRank.A,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.AP,
            components = listOf("B.F. Sword", "Tear of the Goddess"),
            statsSummary = "+20% AD, +20 AP, +15 Mana, +5 Mana per attack",
            avgPlacement = 3.84,
            top4Rate = 57.9,
            bestHolders = listOf("Zilean", "Veigar", "Syndra")
        ),
        ItemTierEntry(
            id = "live_item_gargoyle",
            name = "Gargoyle Stoneplate",
            tier = TierRank.A,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.TANK,
            components = listOf("Chain Vest", "Negatron Cloak"),
            statsSummary = "+30 Armor, +30 MR, +10 Armor/MR per targeting enemy",
            avgPlacement = 3.86,
            top4Rate = 57.5,
            bestHolders = listOf("Ornn", "Neeko", "Shen")
        ),
        ItemTierEntry(
            id = "live_item_nashors",
            name = "Nashor's Tooth",
            tier = TierRank.A,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.ATTACK_SPEED,
            components = listOf("Recurve Bow", "Giant's Belt"),
            statsSummary = "+150 HP, +15% AS, +40% AS for 5s after cast",
            avgPlacement = 3.89,
            top4Rate = 56.8,
            bestHolders = listOf("Ahri", "Kog'Maw")
        ),
        ItemTierEntry(
            id = "live_item_last_whisper",
            name = "Last Whisper",
            tier = TierRank.A,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.AD,
            components = listOf("Recurve Bow", "Sparring Gloves"),
            statsSummary = "+20% AS, +20% Crit, 30% Sunder on physical dmg",
            avgPlacement = 3.91,
            top4Rate = 56.2,
            bestHolders = listOf("Jhin", "Tristana", "Ashe")
        ),
        ItemTierEntry(
            id = "live_item_bloodthirster",
            name = "Bloodthirster",
            tier = TierRank.B,
            environment = TftEnvironment.LIVE,
            category = ItemCategory.FIGHTER,
            components = listOf("B.F. Sword", "Negatron Cloak"),
            statsSummary = "+20% Omnivamp, +25% Max HP Shield below 40% HP",
            avgPlacement = 4.08,
            top4Rate = 53.1,
            bestHolders = listOf("Briar", "Aatrox", "Kayn")
        )
    )

    val pbeItems: List<ItemTierEntry> = listOf(
        ItemTierEntry(
            id = "pbe_item_shojin",
            name = "Spear of Shojin",
            tier = TierRank.S,
            environment = TftEnvironment.PBE,
            category = ItemCategory.AP,
            components = listOf("B.F. Sword", "Tear of the Goddess"),
            statsSummary = "+20% AD, +25 AP, +15 Mana, +5 Mana per attack",
            avgPlacement = 3.29,
            top4Rate = 68.7,
            bestHolders = listOf("Xerath", "Ziggs", "Zilean"),
            patchDelta = DeltaType.BUFF,
            patchNote = "19.1-PBE: Bonus AP raised 20 -> 25"
        ),
        ItemTierEntry(
            id = "pbe_item_jeweled_gauntlet",
            name = "Jeweled Gauntlet",
            tier = TierRank.S,
            environment = TftEnvironment.PBE,
            category = ItemCategory.AP,
            components = listOf("Needlessly Large Rod", "Sparring Gloves"),
            statsSummary = "+35 AP, +35% Crit Chance, Ability Can Crit",
            avgPlacement = 3.41,
            top4Rate = 65.4,
            bestHolders = listOf("Xerath", "Akali")
        ),
        ItemTierEntry(
            id = "pbe_item_edge_of_night",
            name = "Edge of Night",
            tier = TierRank.S,
            environment = TftEnvironment.PBE,
            category = ItemCategory.FIGHTER,
            components = listOf("B.F. Sword", "Chain Vest"),
            statsSummary = "+10% AD, +20 Armor, Stealth & Aggro Drop at 60% HP",
            avgPlacement = 3.52,
            top4Rate = 63.9,
            bestHolders = listOf("Akali", "Kayn"),
            patchDelta = DeltaType.BUFF,
            patchNote = "19.1-PBE: Grants +15% Attack Speed on stealth exit"
        ),
        ItemTierEntry(
            id = "pbe_item_hoj",
            name = "Hand of Justice",
            tier = TierRank.A,
            environment = TftEnvironment.PBE,
            category = ItemCategory.FIGHTER,
            components = listOf("Tear of the Goddess", "Sparring Gloves"),
            statsSummary = "+15% AD/AP & +15% Omnivamp (doubled dynamically)",
            avgPlacement = 3.68,
            top4Rate = 60.4,
            bestHolders = listOf("Akali", "Kayn", "Diana")
        ),
        ItemTierEntry(
            id = "pbe_item_protectors_vow",
            name = "Protector's Vow",
            tier = TierRank.A,
            environment = TftEnvironment.PBE,
            category = ItemCategory.TANK,
            components = listOf("Chain Vest", "Tear of the Goddess"),
            statsSummary = "+30 Starting Mana, 25% Max HP Shield + 20 Armor/MR at 40% HP",
            avgPlacement = 3.74,
            top4Rate = 59.1,
            bestHolders = listOf("Ornn", "Shen")
        ),
        ItemTierEntry(
            id = "pbe_item_red_buff",
            name = "Red Buff",
            tier = TierRank.B,
            environment = TftEnvironment.PBE,
            category = ItemCategory.ATTACK_SPEED,
            components = listOf("Recurve Bow", "Recurve Bow"),
            statsSummary = "+40% AS, +6% Bonus Dmg, 1% Burn & 33% Wound",
            avgPlacement = 4.11,
            top4Rate = 52.3,
            bestHolders = listOf("Jhin", "Ashe", "Tristana"),
            patchDelta = DeltaType.NERF,
            patchNote = "19.1-PBE: Attack Speed 45% -> 40%"
        )
    )

    val liveAugments: List<AugmentTierEntry> = listOf(
        AugmentTierEntry(
            id = "live_aug_prismatic_ticket",
            name = "Prismatic Ticket",
            tier = TierRank.S,
            augmentTier = AugmentTier.PRISMATIC,
            environment = TftEnvironment.LIVE,
            category = "Economy / XP",
            avgPlacement = 3.45,
            top4Rate = 65.2,
            description = "Each time your shop is rerolled, you have a 45% chance to gain a free reroll.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "live_aug_jeweled_lotus_2",
            name = "Jeweled Lotus II",
            tier = TierRank.S,
            augmentTier = AugmentTier.GOLD,
            environment = TftEnvironment.LIVE,
            category = "Combat / Items",
            avgPlacement = 3.55,
            top4Rate = 63.1,
            description = "Your team gains +35% Crit Chance and abilities can critically strike.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "live_aug_level_up",
            name = "Level Up!",
            tier = TierRank.A,
            augmentTier = AugmentTier.PRISMATIC,
            environment = TftEnvironment.LIVE,
            category = "Economy / XP",
            avgPlacement = 3.74,
            top4Rate = 59.6,
            description = "When you buy XP, gain an additional +2 XP. Gain 12 XP immediately.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "live_aug_band_of_thieves",
            name = "Band of Thieves",
            tier = TierRank.A,
            augmentTier = AugmentTier.GOLD,
            environment = TftEnvironment.LIVE,
            category = "Combat / Items",
            avgPlacement = 3.82,
            top4Rate = 58.1,
            description = "Gain 1 Thief's Gloves.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "live_aug_patient_study",
            name = "Patient Study",
            tier = TierRank.A,
            augmentTier = AugmentTier.GOLD,
            environment = TftEnvironment.LIVE,
            category = "Economy / XP",
            avgPlacement = 3.88,
            top4Rate = 57.0,
            description = "After player combat, gain 2 XP if you won or 3 XP if you lost.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "live_aug_tiny_titans",
            name = "Tiny Titans",
            tier = TierRank.B,
            augmentTier = AugmentTier.SILVER,
            environment = TftEnvironment.LIVE,
            category = "Combat / Items",
            avgPlacement = 4.15,
            top4Rate = 51.8,
            description = "Heal 30 Tactician Health, grow larger, and increase max Health to 130.",
            synergyComps = emptyList()
        )
    )

    val pbeAugments: List<AugmentTierEntry> = listOf(
        AugmentTierEntry(
            id = "pbe_aug_prismatic_ticket",
            name = "Prismatic Ticket",
            tier = TierRank.S,
            augmentTier = AugmentTier.PRISMATIC,
            environment = TftEnvironment.PBE,
            category = "Economy / XP",
            avgPlacement = 3.44,
            top4Rate = 65.4,
            description = "Each time your shop is rerolled, you have a 45% chance to gain a free reroll.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "pbe_aug_jeweled_lotus_2",
            name = "Jeweled Lotus II",
            tier = TierRank.S,
            augmentTier = AugmentTier.GOLD,
            environment = TftEnvironment.PBE,
            category = "Combat / Items",
            avgPlacement = 3.56,
            top4Rate = 63.0,
            description = "Your team gains +35% Crit Chance and abilities can critically strike.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "pbe_aug_level_up",
            name = "Level Up!",
            tier = TierRank.A,
            augmentTier = AugmentTier.PRISMATIC,
            environment = TftEnvironment.PBE,
            category = "Economy / XP",
            avgPlacement = 3.74,
            top4Rate = 59.6,
            description = "When you buy XP, gain an additional +2 XP. Gain 12 XP immediately.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "pbe_aug_starry_night",
            name = "Starry Night",
            tier = TierRank.A,
            augmentTier = AugmentTier.GOLD,
            environment = TftEnvironment.PBE,
            category = "Economy / XP",
            avgPlacement = 3.78,
            top4Rate = 58.9,
            description = "1-cost and 2-cost champions in your shop have a high chance to appear as 2-star.",
            synergyComps = emptyList()
        ),
        AugmentTierEntry(
            id = "pbe_aug_patient_study",
            name = "Patient Study",
            tier = TierRank.A,
            augmentTier = AugmentTier.GOLD,
            environment = TftEnvironment.PBE,
            category = "Economy / XP",
            avgPlacement = 3.85,
            top4Rate = 57.7,
            description = "After player combat, gain 2 XP if you won or 3 XP if you lost.",
            synergyComps = emptyList()
        )
    )
}
