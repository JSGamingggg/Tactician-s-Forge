package com.example

import com.example.data.model.AugmentTier
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemCategory
import com.example.data.model.ItemTierEntry
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.network.CDragonSetCatalogSnapshot
import com.example.data.network.CommunityDragonTftCatalogFetcher
import com.example.data.network.TftNinjaCompsScraper
import com.example.data.network.TftipsPatchScraper
import com.example.data.repository.MetaCatalogSyncHelper
import com.example.data.repository.OfflineMetaBundle
import com.example.data.teamplanner.TeamPlannerCatalog
import com.example.data.teamplanner.TeamPlannerChampionEntry
import com.example.data.teamplanner.TeamPlannerSetMapping
import com.example.data.teamplanner.TftTeamPlannerCodeEncoder
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.formatChampionDisplayName
import com.example.ui.components.formatRiotAssetLabel
import com.example.ui.components.sanitizeTftDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fast host-JVM unit tests (no Android org.json or Robolectric dependencies).
 */
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun `LIVE environment defaults to Set 19 Prismatic Tour and cache version auto-migrates stale Set 18 bundles`() {
        assertEquals("Set 19: Prismatic Tour", TftEnvironment.LIVE.setName)
        assertTrue(OfflineMetaBundle.CURRENT_CACHE_VERSION >= 29)
    }

    @Test
    fun `sortCompsTierSDown orders LIVE and PBE comps strictly S down with avgPlacement and top4 tie breaks`() {
        fun comp(title: String, tier: TierRank, avg: Double, top4: Double, env: TftEnvironment) = MetaComp(
            id = "tftninja_${env.name.lowercase()}_${title.lowercase().replace(' ', '_')}",
            title = title,
            environment = env,
            tier = tier,
            playstyle = "Fast 8",
            setName = env.setName,
            patchTag = if (env == TftEnvironment.LIVE) "19.1" else "19.2-PBE",
            carryName = "Ahri",
            avgPlacement = avg,
            top4Rate = top4,
            winRate = 18.0,
            pickRate = 8.0,
            isTrending = false,
            trendDelta = "",
            traits = listOf("6 K/DA"),
            coreUnits = listOf("Ahri", "Sona"),
            hexPlacements = emptyList(),
            augmentPriorities = emptyList(),
            levelingGuide = "",
            notes = "",
            sourceUrl = if (env == TftEnvironment.LIVE) {
                TftNinjaCompsScraper.TFTNINJA_LIVE_COMPS_URL
            } else {
                TftNinjaCompsScraper.TFTNINJA_PBE_COMPS_URL
            }
        )

        val unsortedLive = listOf(
            comp("C-Tier Flex", TierRank.C, 4.60, 48.0, TftEnvironment.LIVE),
            comp("A-Tier Tempo", TierRank.A, 3.95, 58.0, TftEnvironment.LIVE),
            comp("X-Tier Gamble", TierRank.X, 4.40, 50.0, TftEnvironment.LIVE),
            comp("S-Tier Runner Up", TierRank.S, 3.78, 63.0, TftEnvironment.LIVE),
            comp("B-Tier Reroll", TierRank.B, 4.25, 53.0, TftEnvironment.LIVE),
            comp("S-Tier Best", TierRank.S, 3.62, 66.0, TftEnvironment.LIVE)
        )
        val sortedLive = TftNinjaCompsScraper.sortCompsTierSDown(unsortedLive)
        assertEquals(
            listOf(TierRank.S, TierRank.S, TierRank.A, TierRank.B, TierRank.C, TierRank.X),
            sortedLive.map { it.tier }
        )
        assertEquals("S-Tier Best", sortedLive[0].title)
        assertEquals("S-Tier Runner Up", sortedLive[1].title)

        val unsortedPbe = listOf(
            comp("PBE B-Tier", TierRank.B, 4.30, 52.0, TftEnvironment.PBE),
            comp("PBE S-Tier", TierRank.S, 3.55, 68.0, TftEnvironment.PBE),
            comp("PBE C-Tier", TierRank.C, 4.65, 46.0, TftEnvironment.PBE),
            comp("PBE A-Tier", TierRank.A, 3.92, 60.0, TftEnvironment.PBE)
        )
        val sortedPbe = TftNinjaCompsScraper.sortCompsTierSDown(unsortedPbe)
        assertEquals(
            listOf(TierRank.S, TierRank.A, TierRank.B, TierRank.C),
            sortedPbe.map { it.tier }
        )
        assertEquals("PBE S-Tier", sortedPbe[0].title)
    }

    @Test
    fun `placeholder icons are rejected and names and descriptions are cleanly formatted`() {
        assertTrue(
            TftAssetIconResolver.isPlaceholderIconUrl(
                "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/augments/choiceui/missing-t2.png"
            )
        )
        assertTrue(TftAssetIconResolver.isPlaceholderIconUrl("https://cdn.example.com/missing-t3.png"))
        assertFalse(
            TftAssetIconResolver.isPlaceholderIconUrl(
                "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/augments/choiceui/jeweledlotus2.png"
            )
        )

        assertEquals("Kai'Sa", formatChampionDisplayName("TFT19_Kaisa"))
        assertEquals("Graves", formatChampionDisplayName("TFT19_Graves"))
        assertEquals("Blue Buff", formatRiotAssetLabel("TFT_Item_BlueBuff"))
        assertEquals(
            "Gain a champion.",
            sanitizeTftDescription("Gain a champion. {Augment.Variant.RivalsAugment.AbilityTooltip}")
        )
        assertEquals(
            "Deal (AP) magic damage and stun.",
            sanitizeTftDescription("Deal %i:scaleAP% magic damage and stun. @Damage@")
        )

        // HTML entities from scraped DOM attributes (e.g. &#x27;, &#39;, &apos;, &amp;#x27;) must decode cleanly
        assertEquals("K'Sante", formatChampionDisplayName("K&#x27;Sante"))
        assertEquals("Kai'Sa", formatChampionDisplayName("Kai&#39;Sa"))
        assertEquals("Guinsoo's Rageblade", formatRiotAssetLabel("Guinsoo&#x27;s Rageblade"))
        assertEquals("Rabadon's Deathcap", formatRiotAssetLabel("Rabadon&#x27;s Deathcap"))
        assertEquals("Kraken's Fury", formatRiotAssetLabel("Kraken&#x27;s Fury"))
        assertEquals("Warmog's Armor", formatRiotAssetLabel("Warmog&#x27;s Armor"))
        assertEquals("Thief's Gloves", formatRiotAssetLabel("Thief&amp;#x27;s Gloves"))
        assertEquals("K'Sante's Shield", sanitizeTftDescription("K&#x27;Sante&#x2019;s Shield"))
    }

    @Test
    fun `copy code encoder defaults LIVE to Set 19 ignores LoL patchTag and respects explicit Set 18 or Set 20`() {
        fun sampleComp(env: TftEnvironment, setName: String = "", patchTag: String = "16.24", id: String = "comp_test") =
            MetaComp(
                id = id,
                title = "Test Comp",
                environment = env,
                tier = TierRank.S,
                playstyle = "Fast 8",
                setName = setName,
                patchTag = patchTag,
                carryName = "Sona",
                avgPlacement = 3.5,
                top4Rate = 65.0,
                winRate = 18.0,
                pickRate = 6.0,
                isTrending = true,
                trendDelta = "+0.2",
                traits = emptyList(),
                coreUnits = listOf("Sona", "Baron Nashor"),
                hexPlacements = emptyList(),
                augmentPriorities = emptyList(),
                levelingGuide = "",
                notes = ""
            )

        assertEquals(19, TftTeamPlannerCodeEncoder.extractTargetSetNumber(sampleComp(TftEnvironment.LIVE)))
        assertEquals(19, TftTeamPlannerCodeEncoder.extractTargetSetNumber(sampleComp(TftEnvironment.PBE)))
        assertEquals(
            18,
            TftTeamPlannerCodeEncoder.extractTargetSetNumber(sampleComp(TftEnvironment.LIVE, setName = "Set 18: Enchanted Wilds"))
        )
        assertEquals(
            20,
            TftTeamPlannerCodeEncoder.extractTargetSetNumber(sampleComp(TftEnvironment.PBE, setName = "Set 20: Future Expansion"))
        )
    }

    @Test
    fun `copy code encoder generates valid Set 19 LIVE v02 codes including 7-cost Unlockables and aliases with strict set isolation`() {
        fun buildMapping(setKey: String, setNum: Int, items: List<Triple<String, String, Int>>): TeamPlannerSetMapping {
            val entries = items.map { (charId, name, codeInt) ->
                TeamPlannerChampionEntry(
                    characterId = charId,
                    displayName = name,
                    plannerCodeInt = codeInt,
                    slotHex = TftTeamPlannerCodeEncoder.formatSlotHex3(codeInt)
                )
            }
            val lookup = HashMap<String, TeamPlannerChampionEntry>()
            entries.forEach { e ->
                lookup[TftTeamPlannerCodeEncoder.normalizeKey(e.characterId)] = e
                lookup[TftTeamPlannerCodeEncoder.normalizeKey(e.displayName)] = e
                val stripped = e.characterId
                    .replace(Regex("""^(?:TFTSet|TFT|DA|PT)[\s_]*\d*[\s_]*""", RegexOption.IGNORE_CASE), "")
                lookup[TftTeamPlannerCodeEncoder.normalizeKey(stripped)] = e
            }
            return TeamPlannerSetMapping(
                setKey = setKey,
                setNumber = setNum,
                usesVersion02 = true,
                entries = entries,
                lookupByNormalizedKey = lookup
            )
        }

        val set18 = buildMapping(
            setKey = "TFTSet18",
            setNum = 18,
            items = listOf(
                Triple("TFT18_Ahri", "Ahri", 0x101),
                Triple("TFT18_Gromp", "Gromp", 0x102)
            )
        )
        val set19 = buildMapping(
            setKey = "TFTSet19",
            setNum = 19,
            items = listOf(
                Triple("TFT19_Sona", "Sona", 0x41a),
                Triple("TFT19_BaronNashor", "Baron Nashor", 0x41b),
                Triple("TFT19_Smeech", "Smeech", 0x41c),
                Triple("TFT19_Rakan", "Rakan", 0x41d),
                Triple("TFT19_MonkeyKing", "Wukong", 0x41e),
                Triple("TFT19_AkaliKDA", "Akali KDA", 0x41f),
                Triple("TFT19_RenataGlasc", "Renata Glasc", 0x420),
                Triple("TFT19_KSante", "K'Sante", 0x421),
                Triple("TFT19_Graves", "Graves", 0x422),
                Triple("TFT19_Mordekaiser", "Mordekaiser", 0x423)
            )
        )
        val catalog = TeamPlannerCatalog(
            sets = mapOf("TFTSet18" to set18, "TFTSet19" to set19),
            isFromRiotCommunityDragon = true
        )

        val liveSet19Comp = MetaComp(
            id = "tftninja_live_set19_prismatic_tour",
            title = "Prismatic Tour Legends",
            environment = TftEnvironment.LIVE,
            tier = TierRank.S,
            playstyle = "Fast 9",
            setName = "Set 19: Prismatic Tour",
            patchTag = "19.1",
            carryName = "Sona",
            avgPlacement = 3.2,
            top4Rate = 71.0,
            winRate = 24.0,
            pickRate = 5.5,
            isTrending = true,
            trendDelta = "+0.4",
            traits = listOf("Unlockable", "K/DA"),
            coreUnits = listOf(
                "Sona",
                "Baron Nashor",
                "Smeech",
                "Rakan",
                "Wukong",
                "Akali KDA",
                "Renata Glasc",
                "K'Sante",
                "Graves"
            ),
            hexPlacements = emptyList(),
            augmentPriorities = emptyList(),
            levelingGuide = "",
            notes = ""
        )

        val encoded = TftTeamPlannerCodeEncoder.encodeCompWithCatalog(liveSet19Comp, catalog)
        assertTrue("Expected verified Set 19 code, got error=${encoded.errorMessage}", encoded.isSuccess)
        assertEquals("TFTSet19", encoded.setKey)
        assertTrue(encoded.skippedUnits.isEmpty())
        assertEquals(9, encoded.matchedChampions.size)
        assertEquals("0241a41b41c41d41e41f420421422000TFTSet19", encoded.code)
        assertTrue(TftTeamPlannerCodeEncoder.isValidTeamPlannerCode(encoded.code, expectedSetNumber = 19))
        assertFalse(TftTeamPlannerCodeEncoder.isValidTeamPlannerCode(encoded.code, expectedSetNumber = 18))

        // Verify exact slot match check accepts reordered units and rejects swapped unit (Mordekaiser instead of Graves)
        assertTrue(
            TftTeamPlannerCodeEncoder.doesCodeMatchCompUnits(
                code = encoded.code,
                unitCandidates = liveSet19Comp.coreUnits.reversed(),
                setMapping = set19
            )
        )
        val swappedCode = "0241a41b41c41d41e41f420421423000TFTSet19" // 423 = Mordekaiser instead of 422 = Graves
        assertFalse(
            TftTeamPlannerCodeEncoder.doesCodeMatchCompUnits(
                code = swappedCode,
                unitCandidates = liveSet19Comp.coreUnits,
                setMapping = set19
            )
        )

        // Verify normalization upgrades bare Set19 suffix -> TFTSet19 and lowercases hex
        val normalized = TftTeamPlannerCodeEncoder.normalizeCodeForTarget(
            rawCode = "0241A41B41C41D41E41F420421422000Set19",
            environment = TftEnvironment.LIVE,
            targetSetNum = 19
        )
        assertEquals("0241a41b41c41d41e41f420421422000TFTSet19", normalized)

        // Reject legacy v01 codes for modern Set 19+, allow Set 19/20 PBE None placeholder
        assertFalse(TftTeamPlannerCodeEncoder.isValidTeamPlannerCode("010102030405060708090aTFTSet19", expectedSetNumber = 19))
        assertTrue(TftTeamPlannerCodeEncoder.isValidTeamPlannerCode("0241a41b41c41d41e41f420421422000None", expectedSetNumber = 19))
        assertTrue(TftTeamPlannerCodeEncoder.isValidTeamPlannerCode("0241a41b41c41d41e41f420421422000None", expectedSetNumber = 20))
        assertFalse(TftTeamPlannerCodeEncoder.isValidTeamPlannerCode("0241a41b41c41d41e41f420421422000None", expectedSetNumber = 18))

        // Verify strict set isolation: Set 20 comp fails cleanly when catalog only has Set 18 & Set 19
        val futureSet20Comp = liveSet19Comp.copy(id = "set20_comp", setName = "Set 20: Next Era")
        val set20Res = TftTeamPlannerCodeEncoder.encodeCompWithCatalog(futureSet20Comp, catalog)
        assertFalse(set20Res.isSuccess)
    }

    @Test
    fun `patch scraper classifies numeric 19_1 Set 18 to Set 19 card as LIVE and pbe card as PBE`() {
        val sampleHtml = """
            <article>
                <a href="/patches/19.1">Patch 19.1 — Set 18 → Set 19 Changes</a>
                <time datetime="2026-12-02">Dec 2, 2026</time>
                <ul aria-label="Added"><li title="Sona"><a href="/champs/sona">Sona</a></li></ul>
            </article>
            <article>
                <a href="/patches/pbe">Set 19 → Set 20 Changes</a>
                <time datetime="2026-12-02">Dec 2, 2026</time>
                <ul aria-label="Buffs"><li title="Ahri"><a href="/champs/ahri">Ahri</a></li></ul>
            </article>
        """.trimIndent()

        val parsed = TftipsPatchScraper().parseHtmlPatchCards(sampleHtml)
        val livePatch = parsed.firstOrNull { it.environment == TftEnvironment.LIVE }
        val pbePatch = parsed.firstOrNull { it.environment == TftEnvironment.PBE }

        assertNotNull("Expected Patch 19.1 to classify as LIVE", livePatch)
        assertEquals("19.1", livePatch?.version)
        assertNotNull("Expected /patches/pbe to classify as PBE", pbePatch)
        assertEquals("20.1-PBE", pbePatch?.version)
    }

    @Test
    fun `autonomous set rollover purges retired-set units and emblems while preserving 7-cost Unlockables`() {
        val retiredSet18Champs = listOf(
            ChampionTierEntry(
                id = "live_gromp",
                name = "Gromp",
                cost = 2,
                tier = TierRank.A,
                environment = TftEnvironment.LIVE,
                traits = listOf("Riftbeast"),
                role = "Tank",
                avgPlacement = 4.1,
                top4Rate = 55.0,
                bestItems = emptyList(),
                synergyComps = emptyList(),
                abilityName = "Slam",
                abilityDescription = "Deals magic damage."
            ),
            ChampionTierEntry(
                id = "live_murkwolf",
                name = "Murkwolf",
                cost = 2,
                tier = TierRank.B,
                environment = TftEnvironment.LIVE,
                traits = listOf("Riftbeast"),
                role = "Fighter",
                avgPlacement = 4.3,
                top4Rate = 51.0,
                bestItems = emptyList(),
                synergyComps = emptyList(),
                abilityName = "Bite",
                abilityDescription = "Bites target."
            )
        )
        val retiredSet18Items = listOf(
            ItemTierEntry(
                id = "live_item_riftbeast_emblem",
                name = "Riftbeast Emblem",
                tier = TierRank.A,
                environment = TftEnvironment.LIVE,
                category = ItemCategory.FIGHTER,
                components = listOf("Spatula", "Tear of the Goddess"),
                statsSummary = "Holder gains the Riftbeast trait.",
                avgPlacement = 4.0,
                top4Rate = 58.0,
                bestHolders = emptyList()
            ),
            ItemTierEntry(
                id = "live_item_guinsoo",
                name = "Guinsoo's Rageblade",
                tier = TierRank.S,
                environment = TftEnvironment.LIVE,
                category = ItemCategory.ATTACK_SPEED,
                components = listOf("Recurve Bow", "Needlessly Large Rod"),
                statsSummary = "Attacks grant stacking Attack Speed.",
                avgPlacement = 3.9,
                top4Rate = 60.0,
                bestHolders = emptyList()
            )
        )
        val set19CDragon = CDragonSetCatalogSnapshot(
            environment = TftEnvironment.LIVE,
            setNumber = 19,
            setName = "Set 19: Prismatic Tour",
            champions = listOf(
                com.example.data.network.CDragonChampionRecord(
                    apiName = "TFT19_BaronNashor",
                    name = "Baron Nashor",
                    cost = 7,
                    traits = listOf("Void", "Unlockable"),
                    abilityName = "Acid Pool",
                    abilityDescription = "Deals massive physical damage in a line.",
                    iconUrl = "https://raw.communitydragon.org/latest/game/assets/characters/tft19_baronnashor/hud/tft19_baronnashor_square.png"
                ),
                com.example.data.network.CDragonChampionRecord(
                    apiName = "TFT19_Sona",
                    name = "Sona",
                    cost = 7,
                    traits = listOf("Mixmaster", "Unlockable"),
                    abilityName = "Prismatic Crescendo",
                    abilityDescription = "Heals allies and grants stacking attack speed.",
                    iconUrl = "https://raw.communitydragon.org/latest/game/assets/characters/tft19_sona/hud/tft19_sona_square.png"
                )
            ),
            items = listOf(
                com.example.data.network.CDragonItemRecord(
                    apiName = "TFT19_Item_KDAEmblem",
                    name = "K/DA Emblem",
                    description = "Holder gains the K/DA trait.",
                    components = listOf("Spatula", "Needlessly Large Rod"),
                    iconUrl = "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/traits/spatula/set19/kda.png",
                    isCurrentSetSpecific = true
                )
            ),
            augments = listOf(
                com.example.data.network.CDragonAugmentRecord(
                    apiName = "TFT19_Augment_PrismaticTicket",
                    name = "Prismatic Ticket",
                    description = "Each time your shop is rerolled, you have a 45% chance to gain a free reroll.",
                    rarity = AugmentTier.PRISMATIC,
                    iconUrl = "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/augments/choiceui/prismaticticket3.png",
                    isCurrentSetSpecific = true
                )
            ),
            championIcons = mapOf("Baron Nashor" to "https://raw.communitydragon.org/latest/game/assets/characters/tft19_baronnashor/hud/tft19_baronnashor_square.png"),
            championCosts = mapOf("Baron Nashor" to 7, "Sona" to 7),
            championTraits = mapOf("Baron Nashor" to listOf("Void", "Unlockable"), "Sona" to listOf("Mixmaster", "Unlockable")),
            championAbilities = mapOf(
                "Baron Nashor" to ("Acid Pool" to "Deals massive physical damage in a line."),
                "Sona" to ("Prismatic Crescendo" to "Heals allies and grants stacking attack speed.")
            ),
            traitIcons = mapOf("Mixmaster" to "https://raw.communitydragon.org/latest/game/assets/ux/traiticons/trait_icon_19_mixmaster.png"),
            traitDescriptions = mapOf("Mixmaster" to "Choose a beat to empower your team."),
            itemIcons = emptyMap(),
            itemDescriptions = mapOf("K/DA Emblem" to "Holder gains the K/DA trait."),
            itemComponents = mapOf("K/DA Emblem" to listOf("Spatula", "Needlessly Large Rod")),
            augmentIcons = emptyMap(),
            augmentDescriptions = mapOf("Prismatic Ticket" to "Each time your shop is rerolled, you have a 45% chance to gain a free reroll."),
            fetchedFromNetwork = true
        )

        val refreshed = MetaCatalogSyncHelper.refreshLiveCatalog(
            existingChampions = retiredSet18Champs,
            existingItems = retiredSet18Items,
            existingAugments = emptyList(),
            liveComps = emptyList(),
            liveSetNumber = 19,
            ddragonChampJson = null,
            ddragonItemJson = null,
            ddragonAugmentJson = null,
            academyTiers = null,
            previousSetNumber = 18,
            cdragonCatalog = set19CDragon
        )

        // Retired Set 18 champions & emblems purged; Set 19 7-cost Unlockables & core items preserved
        assertFalse(refreshed.champions.any { it.name == "Gromp" })
        assertFalse(refreshed.champions.any { it.name == "Murkwolf" })
        val baron = refreshed.champions.firstOrNull { it.name == "Baron Nashor" }
        assertNotNull(baron)
        assertEquals(7, baron?.cost)
        val sona = refreshed.champions.firstOrNull { it.name == "Sona" }
        assertNotNull(sona)
        assertEquals(7, sona?.cost)
        assertFalse(refreshed.items.any { it.name == "Riftbeast Emblem" })
        assertTrue(refreshed.items.any { it.name == "K/DA Emblem" })
        assertTrue(refreshed.items.any { it.name == "Guinsoo's Rageblade" })
        assertTrue(refreshed.augments.any { it.name == "Prismatic Ticket" })
    }

    @Test
    fun `CommunityDragon asset URL converter and LIVE icon resolver dynamically adapt to new sets`() {
        val fetcher = CommunityDragonTftCatalogFetcher()
        assertEquals(
            "https://raw.communitydragon.org/latest/game/assets/characters/tft19_sona/hud/tft19_sona_square.png",
            fetcher.toCDragonAssetUrl(
                "ASSETS/Characters/TFT19_Sona/HUD/TFT19_Sona_Square.tex",
                "latest"
            )
        )
        assertEquals(
            "https://raw.communitydragon.org/pbe/game/assets/maps/particles/tft/item_icons/standard/blue_buff.png",
            fetcher.toCDragonAssetUrl(
                "ASSETS/Maps/Particles/TFT/Item_Icons/Standard/Blue_Buff.dds",
                "pbe"
            )
        )

        TftAssetIconResolver.updateLiveSetCatalog(
            championIcons = mapOf("Baron Nashor" to "https://sunderarmor.com/characters/Skin/19/BaronNashor.png"),
            championCosts = mapOf("Baron Nashor" to 7),
            championTraits = mapOf("Baron Nashor" to listOf("Void", "Unlockable")),
            traitIcons = mapOf("Mixmaster" to "https://sunderarmor.com/traits/19/mixmaster.png"),
            itemIcons = mapOf("K/DA Emblem" to "https://sunderarmor.com/items/KDAEmblem.png"),
            augmentIcons = emptyMap(),
            traitDescriptions = mapOf("Mixmaster" to "Choose a beat mode for Sona.")
        )
        assertEquals(
            "https://sunderarmor.com/characters/Skin/19/BaronNashor.png",
            TftAssetIconResolver.resolveChampionIconUrl("Baron Nashor", TftEnvironment.LIVE)
        )
        assertEquals(7, TftAssetIconResolver.getChampionCost("Baron Nashor", TftEnvironment.LIVE))
        assertEquals(listOf("Void", "Unlockable"), TftAssetIconResolver.getChampionTraits("Baron Nashor", TftEnvironment.LIVE))
        assertEquals(
            "https://sunderarmor.com/traits/19/mixmaster.png",
            TftAssetIconResolver.resolveTraitIconUrl("Mixmaster", TftEnvironment.LIVE)
        )
        assertEquals("Choose a beat mode for Sona.", TftAssetIconResolver.resolveTraitDescription("Mixmaster"))
    }
}
