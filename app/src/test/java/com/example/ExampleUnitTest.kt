package com.example

import com.example.data.model.AugmentTier
import com.example.data.model.AugmentTierEntry
import com.example.data.model.BalanceChangeEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.DeltaType
import com.example.data.model.ItemCategory
import com.example.data.model.ItemTierEntry
import com.example.data.model.HexUnitPlacement
import com.example.data.model.MetaComp
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.network.CDragonSetCatalogSnapshot
import com.example.data.network.CommunityDragonTftCatalogFetcher
import com.example.data.network.TftNinjaCompsScraper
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
import com.example.ui.screens.ShareCard
import com.example.ui.screens.discordShareText
import com.example.ui.screens.conditionalLogicLines
import com.example.ui.screens.pivotComps
import com.example.overlay.OverlayBubbleTapAction
import com.example.overlay.OverlayPeekPresentation
import com.example.overlay.overlayPeekContent
import com.example.overlay.overlayPeekLockLine
import com.example.overlay.overlayStageLockLine
import com.example.overlay.peekPillLabel
import com.example.overlay.resolveAutoHideDelayMs
import com.example.overlay.OverlayBaubleGestureController
import com.example.overlay.OverlayWindowBounds
import com.example.overlay.resolveBaubleTapAction
import com.example.overlay.resolveOverlayTouchPolicy
import com.example.data.model.FavoriteCompDoc
import com.example.overlay.nextPeekCycleCompId
import com.example.overlay.peekBrowseNavLabel
import com.example.overlay.resolveCycledPeekComp
import com.example.overlay.resolvePeekAutoAdvanceDue
import com.example.overlay.resolvePeekBrowseComps
import com.example.overlay.resolvePeekComp
import com.example.overlay.resolvePeekCycleComps
import com.example.overlay.resolvePeekCycleLocked
import com.example.overlay.resolvePeekPresentation
import com.example.overlay.resolvePeekWidthDp
import com.example.overlay.resolvePinnedPeekComp
import com.example.overlay.OverlayPinSession
import com.example.overlay.resolvePeekAvatarLayout
import com.example.overlay.resolveSessionPinnedPeekComp
import com.example.overlay.PinGateAction
import com.example.overlay.resolvePinGateAction
import com.example.overlay.PEEK_AVATAR_BASE_SIZE_DP
import com.example.overlay.PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP
import com.example.overlay.PEEK_AVATAR_SPACING_DP
import com.example.overlay.PEEK_CARD_HEADER_HEIGHT_DP
import com.example.overlay.PEEK_CARD_MAX_HEIGHT_FRACTION
import com.example.overlay.PEEK_CARD_ROW_SPACING_DP
import com.example.overlay.PEEK_CARD_VERTICAL_PADDING_DP
import com.example.overlay.PEEK_QUEST_ROW_HEIGHT_DP
import com.example.overlay.estimatePeekBodyHeightDp
import com.example.overlay.isPeekRowReachable
import com.example.overlay.resolvePeekBodyMaxHeightDp
import com.example.overlay.resolvePeekCardMaxHeightDp
import com.example.overlay.resolvePeekMaxScrollOffsetPx
import com.example.overlay.resolvePeekScrollOffsetPx
import com.example.overlay.stepPeekCompId
import com.example.overlay.PEEK_AUTO_CYCLE_INTERVAL_MS
import com.example.overlay.PEEK_CYCLE_PAUSE_AFTER_INTERACT_MS
import com.example.ui.screens.UnlockInfo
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
    fun `offline bundle starts with unknown patch, never a hardcoded one`() {
        val bundle = OfflineMetaBundle()
        assertEquals("", bundle.liveVersionInfo.livePatchVersion)
        assertEquals("", bundle.liveVersionInfo.pbePatchVersion)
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

    @Test
    fun `wide splash champion art never leads square icon candidates`() {
        val splash = "https://raw.communitydragon.org/latest/game/assets/characters/tft19_ahri/hud/tft19_ahri_splash_centered_0.png"
        TftAssetIconResolver.updateLiveSetCatalog(
            championIcons = mapOf("Ahri" to splash),
            championCosts = mapOf("Ahri" to 4),
            championTraits = mapOf("Ahri" to listOf("K/DA", "Choreographer")),
            traitIcons = emptyMap()
        )
        assertTrue(TftAssetIconResolver.isWideSplashIconUrl(splash))
        val square = TftAssetIconResolver.resolveSquareChampionPortraitUrl("Ahri", TftEnvironment.LIVE)
        assertFalse(TftAssetIconResolver.isWideSplashIconUrl(square))
        val fallbacks = TftAssetIconResolver.resolveChampionIconFallbackUrls("Ahri", TftEnvironment.LIVE)
        assertTrue(fallbacks.isNotEmpty())
        assertFalse(TftAssetIconResolver.isWideSplashIconUrl(fallbacks.first()))
        assertEquals(splash, fallbacks.last())
    }

    @Test
    fun `Kobuko and Teemo resolve to square Data Dragon face icons not splash or relative paths`() {
        // Bundled preload catalog carries website-relative icon paths the app
        // cannot load; they must not block the real square-icon fallback.
        TftAssetIconResolver.updateLiveSetCatalog(
            championIcons = mapOf(
                "Kobuko" to "assets/champions/Kobuko.png",
                "Teemo" to "assets/champions/Teemo.png"
            ),
            championCosts = mapOf("Kobuko" to 1, "Teemo" to 5),
            championTraits = mapOf(
                "Kobuko" to listOf("Hyperpop", "Frontman"),
                "Teemo" to listOf("Hyperpop", "Hype Man")
            ),
            traitIcons = emptyMap()
        )
        // Data Dragon tft-champion.json: image.full is wide splash art,
        // image.icon is the clear 128x128 square face icon.
        TftAssetIconResolver.updateDdragonCatalog(
            version = TftAssetIconResolver.DEFAULT_DDRAGON_VERSION,
            championJson = """
                {"data":{
                  "DA_Kobuko19":{"id":"DA_Kobuko19","name":"Kobuko","image":{"full":"DA_Kobuko19_Splash.png","icon":"DA_Kobuko19.png","group":"tft-champion"}},
                  "DA_Teemo19":{"id":"DA_Teemo19","name":"Teemo","image":{"full":"DA_Teemo19_Splash.png","icon":"DA_Teemo19.png","group":"tft-champion"}}
                }}
            """.trimIndent()
        )
        val kobukoSquare = "https://ddragon.leagueoflegends.com/cdn/" +
            "${TftAssetIconResolver.DEFAULT_DDRAGON_VERSION}/img/tft-champion/DA_Kobuko19.png"
        val teemoSquare = "https://ddragon.leagueoflegends.com/cdn/" +
            "${TftAssetIconResolver.DEFAULT_DDRAGON_VERSION}/img/tft-champion/DA_Teemo19.png"
        assertEquals(
            kobukoSquare,
            TftAssetIconResolver.resolveSquareChampionPortraitUrl("Kobuko", TftEnvironment.LIVE)
        )
        assertEquals(
            teemoSquare,
            TftAssetIconResolver.resolveSquareChampionPortraitUrl("Teemo", TftEnvironment.LIVE)
        )
        listOf("Kobuko" to kobukoSquare, "Teemo" to teemoSquare).forEach { (name, square) ->
            val fallbacks = TftAssetIconResolver.resolveChampionIconFallbackUrls(name, TftEnvironment.LIVE)
            assertTrue(fallbacks.isNotEmpty())
            assertEquals(square, fallbacks.first())
            assertFalse(TftAssetIconResolver.isWideSplashIconUrl(fallbacks.first()))
            assertTrue(fallbacks.none { it.startsWith("assets/") })
            assertTrue(fallbacks.all { it.startsWith("https://") })
        }
        assertFalse(TftAssetIconResolver.isUsableCatalogIconUrl("assets/champions/Kobuko.png"))
        assertTrue(TftAssetIconResolver.isUsableCatalogIconUrl(kobukoSquare))
    }

    @Test
    fun `live patch hotfixes automatically overwrite stale item augment champion and trait descriptions and icons`() {
        val staleChamps = listOf(
            ChampionTierEntry(
                id = "live_sona",
                name = "Sona",
                cost = 7,
                tier = TierRank.S,
                environment = TftEnvironment.LIVE,
                traits = listOf("Mixmaster", "Unlockable"),
                role = "7-Cost Unlockable",
                avgPlacement = 3.4,
                top4Rate = 68.0,
                bestItems = emptyList(),
                synergyComps = emptyList(),
                abilityName = "Old Crescendo",
                abilityDescription = "Old damage 100/200/300."
            )
        )
        val staleItems = listOf(
            ItemTierEntry(
                id = "live_item_guinsoo",
                name = "Guinsoo's Rageblade",
                tier = TierRank.S,
                environment = TftEnvironment.LIVE,
                category = ItemCategory.ATTACK_SPEED,
                components = listOf("Recurve Bow", "Needlessly Large Rod"),
                statsSummary = "Old: Grants 5% stacking Attack Speed per attack.",
                avgPlacement = 3.9,
                top4Rate = 60.0,
                bestHolders = emptyList()
            )
        )
        val staleAugments = listOf(
            com.example.data.model.AugmentTierEntry(
                id = "live_aug_prismatic_ticket",
                name = "Prismatic Ticket",
                tier = TierRank.S,
                augmentTier = AugmentTier.GOLD,
                environment = TftEnvironment.LIVE,
                category = "Economy",
                avgPlacement = 3.8,
                top4Rate = 61.0,
                description = "Old: 40% chance to gain a free reroll.",
                synergyComps = emptyList()
            )
        )

        val hotfixCDragon = CDragonSetCatalogSnapshot(
            environment = TftEnvironment.LIVE,
            setNumber = 19,
            setName = "Set 19: Prismatic Tour",
            champions = listOf(
                com.example.data.network.CDragonChampionRecord(
                    apiName = "TFT19_Sona",
                    name = "Sona",
                    cost = 7,
                    traits = listOf("Mixmaster", "Unlockable"),
                    abilityName = "Prismatic Crescendo",
                    abilityDescription = "Updated: Deals 250/400/2000 magic damage and grants 35% Attack Speed.",
                    iconUrl = "https://raw.communitydragon.org/latest/game/assets/characters/tft19_sona/hud/tft19_sona_v2.png"
                )
            ),
            items = listOf(
                com.example.data.network.CDragonItemRecord(
                    apiName = "TFT_Item_GuinsoosRageblade",
                    name = "Guinsoo's Rageblade",
                    description = "Updated: Attacks grant 6% stacking Attack Speed for the rest of combat.",
                    components = listOf("Recurve Bow", "Needlessly Large Rod"),
                    iconUrl = "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/standard/guinsoos_v2.png",
                    isCurrentSetSpecific = false
                )
            ),
            augments = listOf(
                com.example.data.network.CDragonAugmentRecord(
                    apiName = "TFT19_Augment_PrismaticTicket",
                    name = "Prismatic Ticket",
                    description = "Updated: 45% chance to gain a free shop reroll.",
                    rarity = AugmentTier.PRISMATIC,
                    iconUrl = "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/augments/choiceui/prismaticticket_v2.png",
                    isCurrentSetSpecific = true
                )
            ),
            championIcons = mapOf("Sona" to "https://raw.communitydragon.org/latest/game/assets/characters/tft19_sona/hud/tft19_sona_v2.png"),
            championCosts = mapOf("Sona" to 7),
            championTraits = mapOf("Sona" to listOf("Mixmaster", "Unlockable")),
            championAbilities = mapOf("Sona" to ("Prismatic Crescendo" to "Updated: Deals 250/400/2000 magic damage and grants 35% Attack Speed.")),
            traitIcons = emptyMap(),
            traitDescriptions = mapOf("Mixmaster" to "Updated LIVE: Sona switches between Kinetic, Concussive, and Ethereal forms."),
            itemIcons = mapOf("Guinsoo's Rageblade" to "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/standard/guinsoos_v2.png"),
            itemDescriptions = mapOf("Guinsoo's Rageblade" to "Updated: Attacks grant 6% stacking Attack Speed for the rest of combat."),
            itemComponents = mapOf("Guinsoo's Rageblade" to listOf("Recurve Bow", "Needlessly Large Rod")),
            augmentIcons = mapOf("Prismatic Ticket" to "https://raw.communitydragon.org/latest/game/assets/maps/particles/tft/item_icons/augments/choiceui/prismaticticket_v2.png"),
            augmentDescriptions = mapOf("Prismatic Ticket" to "Updated: 45% chance to gain a free shop reroll."),
            fetchedFromNetwork = true
        )

        val refreshed = MetaCatalogSyncHelper.refreshLiveCatalog(
            existingChampions = staleChamps,
            existingItems = staleItems,
            existingAugments = staleAugments,
            liveComps = emptyList(),
            liveSetNumber = 19,
            ddragonChampJson = null,
            ddragonItemJson = null,
            ddragonAugmentJson = null,
            academyTiers = null,
            previousSetNumber = 19,
            cdragonCatalog = hotfixCDragon
        )

        assertEquals(
            "Updated: Deals 250/400/2000 magic damage and grants 35% Attack Speed.",
            refreshed.champions.first { it.name == "Sona" }.abilityDescription
        )
        assertEquals(
            "Updated: Attacks grant 6% stacking Attack Speed for the rest of combat.",
            refreshed.items.first { it.name == "Guinsoo's Rageblade" }.statsSummary
        )
        val updatedAug = refreshed.augments.first { it.name == "Prismatic Ticket" }
        assertEquals("Updated: 45% chance to gain a free shop reroll.", updatedAug.description)
        assertEquals(AugmentTier.PRISMATIC, updatedAug.augmentTier)

        // Description-only updates on LIVE & PBE must apply and increment catalogRevision
        val revBefore = TftAssetIconResolver.catalogRevision
        TftAssetIconResolver.updateLiveSetCatalog(
            championIcons = emptyMap(),
            championCosts = emptyMap(),
            championTraits = emptyMap(),
            traitIcons = emptyMap(),
            traitDescriptions = mapOf("Mixmaster" to "Updated LIVE: Sona switches between Kinetic, Concussive, and Ethereal forms.")
        )
        TftAssetIconResolver.updatePbeSetCatalog(
            championIcons = emptyMap(),
            championCosts = emptyMap(),
            championTraits = emptyMap(),
            traitIcons = emptyMap(),
            traitDescriptions = mapOf("Mixmaster" to "Updated PBE: Sona gains +15% Mana generation.")
        )
        assertTrue(TftAssetIconResolver.catalogRevision > revBefore)
        assertEquals(
            "Updated LIVE: Sona switches between Kinetic, Concussive, and Ethereal forms.",
            TftAssetIconResolver.resolveTraitDescription("Mixmaster", TftEnvironment.LIVE)
        )
        assertEquals(
            "Updated PBE: Sona gains +15% Mana generation.",
            TftAssetIconResolver.resolveTraitDescription("Mixmaster", TftEnvironment.PBE)
        )
    }

    @Test
    fun riotOfficialPatchNotesFetcherParsesLinksArticlesAndSortsNewestFirst() {
        val fetcher = com.example.data.network.RiotTftPatchNotesFetcher()

        // Newest-first patch sort key ordering (including b-patches and major jumps)
        assertTrue(
            com.example.data.network.RiotTftPatchNotesFetcher.parsePatchSortKey("19.2") >
                com.example.data.network.RiotTftPatchNotesFetcher.parsePatchSortKey("19.1b")
        )
        assertTrue(
            com.example.data.network.RiotTftPatchNotesFetcher.parsePatchSortKey("19.1b") >
                com.example.data.network.RiotTftPatchNotesFetcher.parsePatchSortKey("19.1")
        )
        assertTrue(
            com.example.data.network.RiotTftPatchNotesFetcher.parsePatchSortKey("19.1") >
                com.example.data.network.RiotTftPatchNotesFetcher.parsePatchSortKey("18.7")
        )

        val mockIndexHtml = """
            <a href="/en-us/news/game-updates/teamfight-tactics-patch-19-1-notes/">Patch 19.1 (2026-11-18)</a>
            <a href="/en-us/news/game-updates/teamfight-tactics-patch-19-2-notes/">Patch 19.2 (2026-12-03)</a>
            <a href="/en-us/news/game-updates/teamfight-tactics-patch-19-1b-notes/">Patch 19.1b (2026-11-24)</a>
        """.trimIndent()

        val links = fetcher.parsePatchArticleLinks(mockIndexHtml)
        assertEquals(listOf("19.2", "19.1b", "19.1"), links.map { it.version })
        assertEquals("2026-12-03", links.first().releaseDate)
    }

    @Test
    fun metaCatalogSyncHelperAppliesLatestPatchDeltasAndClearsStaleNotes() {
        val existingChamps = listOf(
            ChampionTierEntry(
                id = "live_sona",
                environment = TftEnvironment.LIVE,
                name = "Sona",
                cost = 5,
                traits = listOf("Mixmaster"),
                tier = TierRank.S,
                role = "AP Carry",
                top4Rate = 55.0,
                avgPlacement = 3.8,
                bestItems = emptyList(),
                synergyComps = emptyList(),
                abilityName = "Crescendo",
                abilityDescription = "Deals magic damage.",
                patchDelta = DeltaType.NERF,
                patchNote = "Old 19.1 nerf"
            ),
            ChampionTierEntry(
                id = "live_garen",
                environment = TftEnvironment.LIVE,
                name = "Garen",
                cost = 4,
                traits = listOf("Defender"),
                tier = TierRank.A,
                role = "Frontline",
                top4Rate = 51.0,
                avgPlacement = 4.2,
                bestItems = emptyList(),
                synergyComps = emptyList(),
                abilityName = "Judgment",
                abilityDescription = "Spins to deal damage.",
                patchDelta = DeltaType.BUFF,
                patchNote = "Stale 18.7 buff"
            )
        )
        val existingItems = listOf(
            ItemTierEntry(
                id = "live_rageblade",
                environment = TftEnvironment.LIVE,
                name = "Guinsoo's Rageblade",
                category = ItemCategory.ATTACK_SPEED,
                tier = TierRank.S,
                components = listOf("Recurve Bow", "Needlessly Large Rod"),
                statsSummary = "Stacks attack speed.",
                bestHolders = listOf("Sona"),
                avgPlacement = 4.1,
                top4Rate = 54.0,
                patchDelta = DeltaType.BUFF,
                patchNote = "Old 18.7 note"
            )
        )
        val existingAugments = listOf(
            AugmentTierEntry(
                id = "live_prismatic_ticket",
                environment = TftEnvironment.LIVE,
                name = "Prismatic Ticket",
                augmentTier = AugmentTier.PRISMATIC,
                tier = TierRank.S,
                category = "Econ",
                description = "Chance for free shop rerolls.",
                synergyComps = emptyList(),
                avgPlacement = 4.0,
                top4Rate = 58.0,
                patchDelta = null,
                patchNote = ""
            )
        )

        val latestPatch = PatchUpdateRecord(
            id = "riot_live_192",
            environment = TftEnvironment.LIVE,
            version = "19.2",
            title = "TFT Patch 19.2 Notes",
            releaseDate = "2026-12-03",
            isMajorPatch = true,
            headline = "Patch 19.2 balance pass",
            highlights = listOf("Champions", "Items", "Augments"),
            balanceChanges = listOf(
                BalanceChangeEntry(
                    id = "bc1",
                    targetName = "Sona",
                    category = "Champion",
                    deltaType = DeltaType.BUFF,
                    summary = "Ability damage increased",
                    previousValue = "240",
                    newValue = "270"
                ),
                BalanceChangeEntry(
                    id = "bc2",
                    targetName = "Guinsoo's Rageblade",
                    category = "Item",
                    deltaType = DeltaType.NERF,
                    summary = "Attack speed per stack reduced",
                    previousValue = "6%",
                    newValue = "5%"
                ),
                BalanceChangeEntry(
                    id = "bc3",
                    targetName = "Prismatic Ticket",
                    category = "Augment",
                    deltaType = DeltaType.BUFF,
                    summary = "Free reroll proc chance raised",
                    previousValue = "45%",
                    newValue = "50%"
                )
            ),
            trendingCompIds = emptyList(),
            sourceUrl = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/teamfight-tactics-patch-19-2-notes/"
        )

        val refreshed = MetaCatalogSyncHelper.refreshLiveCatalog(
            existingChampions = existingChamps,
            existingItems = existingItems,
            existingAugments = existingAugments,
            liveComps = emptyList(),
            liveSetNumber = 19,
            ddragonChampJson = null,
            ddragonItemJson = null,
            ddragonAugmentJson = null,
            academyTiers = null,
            previousSetNumber = 19,
            cdragonCatalog = null,
            latestPatch = latestPatch
        )

        val sona = refreshed.champions.first { it.name == "Sona" }
        assertEquals(DeltaType.BUFF, sona.patchDelta)
        assertTrue(sona.patchNote.contains("19.2:"))
        assertTrue(sona.patchNote.contains("240 → 270"))

        // Garen was NOT touched in Patch 19.2, so stale 18.7 patchDelta/patchNote must be cleared
        val garen = refreshed.champions.first { it.name == "Garen" }
        assertEquals(null, garen.patchDelta)
        assertEquals("", garen.patchNote)

        val rageblade = refreshed.items.first { it.name == "Guinsoo's Rageblade" }
        assertEquals(DeltaType.NERF, rageblade.patchDelta)
        assertTrue(rageblade.patchNote.contains("19.2:"))

        val ticket = refreshed.augments.first { it.name == "Prismatic Ticket" }
        assertEquals(DeltaType.BUFF, ticket.patchDelta)
        assertTrue(ticket.patchNote.contains("19.2:"))
    }

    @Test
    fun hybridMetaCompsMergerStrictlyEnforcesOnlyApprovedSourcesForLiveAndPbe() {
        fun sampleComp(
            id: String,
            env: TftEnvironment,
            title: String,
            tier: TierRank,
            avg: Double,
            top4: Double,
            units: List<String>,
            sourceUrl: String,
            teamCode: String = ""
        ) = MetaComp(
            id = id,
            environment = env,
            title = title,
            tier = tier,
            playstyle = "Fast 8",
            avgPlacement = avg,
            top4Rate = top4,
            winRate = 16.0,
            pickRate = 1.8,
            trendDelta = "",
            isTrending = tier == TierRank.S,
            patchTag = if (env == TftEnvironment.LIVE) "19.1" else "19.2-PBE",
            carryName = units.first(),
            traits = listOf("Mixmaster"),
            coreUnits = units,
            hexPlacements = units.mapIndexed { i, u ->
                com.example.data.model.HexUnitPlacement(
                    unitName = u,
                    row = if (i == 0) 3 else 0,
                    col = i % 7,
                    cost = 4,
                    items = if (i == 0 && sourceUrl.contains("metatft")) listOf("Guinsoo's Rageblade") else emptyList(),
                    isCarry = i == 0
                )
            },
            augmentPriorities = listOf("Prismatic Ticket"),
            levelingGuide = "Fast 8",
            notes = "Guide note",
            sourceUrl = sourceUrl,
            teamPlannerCode = teamCode
        )

        val liveUnits = listOf("Sona", "Garen", "Lux", "Ahri", "Jinx", "Vi")
        val academyLive = sampleComp(
            id = "tftacademy_live_sona",
            env = TftEnvironment.LIVE,
            title = "Mixmaster Sona",
            tier = TierRank.S,
            avg = 4.25,
            top4 = 52.0,
            units = liveUnits,
            sourceUrl = "https://tftacademy.com/tierlist/comps/mixmaster-sona",
            teamCode = "02001002003004005006000000000000TFTSet19"
        )
        val metaTftLiveMatched = sampleComp(
            id = "metatft_live_cluster1",
            env = TftEnvironment.LIVE,
            title = "Sona Mixmaster",
            tier = TierRank.S,
            avg = 3.92,
            top4 = 58.4,
            units = liveUnits,
            sourceUrl = "https://www.metatft.com/comps"
        )
        val metaTftLiveRising = sampleComp(
            id = "metatft_live_cluster2",
            env = TftEnvironment.LIVE,
            title = "Vayne Reroll",
            tier = TierRank.A,
            avg = 4.21,
            top4 = 54.1,
            units = listOf("Vayne", "Jarvan IV", "Poppy", "Fiora", "Shen", "Zed"),
            sourceUrl = "https://www.metatft.com/comps"
        )
        val unauthorizedNinja = sampleComp(
            id = "tftninja_live_blocked",
            env = TftEnvironment.LIVE,
            title = "Blocked Ninja Comp",
            tier = TierRank.S,
            avg = 3.5,
            top4 = 65.0,
            units = listOf("Kaisa", "Aatrox", "Swain", "Nautilus"),
            sourceUrl = "https://tft.ninja/comps"
        )
        val unauthorizedMobalyticsInLive = sampleComp(
            id = "mobalytics_live_blocked",
            env = TftEnvironment.LIVE,
            title = "Blocked Mobalytics Live",
            tier = TierRank.S,
            avg = 3.6,
            top4 = 64.0,
            units = listOf("Ezreal", "Taric", "Leona", "Braum"),
            sourceUrl = "https://mobalytics.gg/tft/team-comps"
        )

        val mergedLive = com.example.data.repository.HybridMetaCompsMerger.mergeLiveHybrid(
            metaTftLiveComps = listOf(metaTftLiveMatched, metaTftLiveRising, unauthorizedNinja),
            tftAcademyLiveComps = listOf(academyLive, unauthorizedMobalyticsInLive)
        )
        assertEquals(2, mergedLive.size)
        val hybridSona = mergedLive.first { it.title == "Mixmaster Sona" }
        // Keeps TFTAcademy team code + upgrades real-time stats & missing items from MetaTFT
        assertEquals("02001002003004005006000000000000TFTSet19", hybridSona.teamPlannerCode)
        assertEquals(3.92, hybridSona.avgPlacement, 0.001)
        assertEquals(58.4, hybridSona.top4Rate, 0.001)
        assertEquals("Live data + guide", hybridSona.trendDelta)
        assertTrue(hybridSona.hexPlacements.first { it.unitName == "Sona" }.items.contains("Guinsoo's Rageblade"))
        assertTrue(mergedLive.any { it.title == "Vayne Reroll" })
        assertTrue(mergedLive.none { it.sourceUrl.contains("tft.ninja") || it.sourceUrl.contains("mobalytics.gg") })

        // PBE: MetaTFT (Data) + Mobalytics (Guides) ONLY — must block tft.ninja & tftacademy.com
        val mobalyticsPbe = sampleComp(
            id = "mobalytics_pbe_sona",
            env = TftEnvironment.PBE,
            title = "PBE Sona Flex",
            tier = TierRank.A,
            avg = 4.35,
            top4 = 51.0,
            units = liveUnits,
            sourceUrl = "https://mobalytics.gg/tft/pbe/team-comps/sona-flex"
        )
        val metaTftPbe = sampleComp(
            id = "metatft_pbe_cluster1",
            env = TftEnvironment.PBE,
            title = "Sona Flex",
            tier = TierRank.S,
            avg = 3.88,
            top4 = 60.2,
            units = liveUnits,
            sourceUrl = "https://www.metatft.com/pbe-comps"
        )
        val blockedAcademyInPbe = sampleComp(
            id = "tftacademy_pbe_blocked",
            env = TftEnvironment.PBE,
            title = "Blocked Academy PBE",
            tier = TierRank.S,
            avg = 3.4,
            top4 = 66.0,
            units = listOf("Akali", "Kennen", "Shen", "Zed"),
            sourceUrl = "https://tftacademy.com/tierlist/comps/set19"
        )

        val mergedPbe = com.example.data.repository.HybridMetaCompsMerger.mergePbeHybrid(
            metaTftPbeComps = listOf(metaTftPbe, unauthorizedNinja),
            mobalyticsPbeComps = listOf(mobalyticsPbe, blockedAcademyInPbe)
        )
        assertEquals(1, mergedPbe.size)
        val hybridPbe = mergedPbe.first()
        assertEquals("PBE Sona Flex", hybridPbe.title)
        assertEquals(3.88, hybridPbe.avgPlacement, 0.001)
        assertEquals(60.2, hybridPbe.top4Rate, 0.001)
        assertEquals("Live data + guide", hybridPbe.trendDelta)
        assertTrue(mergedPbe.none { it.sourceUrl.contains("tft.ninja") || it.sourceUrl.contains("tftacademy.com") })
    }

    @Test
    fun set19PlaceableInstrumentsAreFilteredAndHexBoardMoveSwapMirrorWork() {
        // Beach Pop placeable instruments & non-champion board props must be excluded from champion rosters
        assertTrue(TftAssetIconResolver.isKnownNonChampionAsset("Maracas", TftEnvironment.LIVE))
        assertTrue(TftAssetIconResolver.isKnownNonChampionAsset("Ukulele", TftEnvironment.LIVE))
        assertTrue(TftAssetIconResolver.isKnownNonChampionAsset("TFT19_Prop_Ukulele", TftEnvironment.PBE))
        assertTrue(TftAssetIconResolver.isKnownNonChampionAsset("Target Dummy", TftEnvironment.LIVE))

        val baseComp = MetaComp(
            id = "metatft_live_beach_pop",
            environment = TftEnvironment.LIVE,
            title = "Beach Pop Renekton",
            tier = TierRank.S,
            playstyle = "Fast 8",
            avgPlacement = 4.02,
            top4Rate = 57.5,
            winRate = 16.0,
            pickRate = 2.4,
            trendDelta = "MetaTFT + TFTAcademy",
            isTrending = true,
            patchTag = "19.1",
            carryName = "Ashe",
            traits = listOf("5 Beach Pop", "2 Vanguard"),
            coreUnits = listOf("Renekton", "Ashe", "Maracas", "Ukulele"),
            hexPlacements = listOf(
                com.example.data.model.HexUnitPlacement("Renekton", row = 0, col = 2, cost = 4, isCarry = false),
                com.example.data.model.HexUnitPlacement("Ashe", row = 3, col = 0, cost = 5, isCarry = true),
                com.example.data.model.HexUnitPlacement("Ukulele", row = 3, col = 1, cost = 1, isCarry = false)
            ),
            augmentPriorities = emptyList(),
            levelingGuide = "Fast 8",
            notes = "",
            sourceUrl = "https://www.metatft.com/comps"
        )

        val normalized = com.example.ui.components.normalizeBoardPlacements(baseComp)
        assertEquals(listOf("Renekton", "Ashe"), normalized.map { it.unitName })

        // Mirror flips col -> 6 - col
        val mirrored = com.example.ui.components.mirrorHexPlacements(normalized)
        assertEquals(4, mirrored.first { it.unitName == "Renekton" }.col)
        assertEquals(6, mirrored.first { it.unitName == "Ashe" }.col)

        // Move Ashe from (3,0) to empty hex (3,6)
        val moved = com.example.ui.components.moveOrSwapHexUnit(normalized, fromCoord = 3 to 0, toCoord = 3 to 6)
        assertEquals(3 to 6, moved.first { it.unitName == "Ashe" }.let { it.row to it.col })

        // Swap Renekton (0,2) and Ashe (3,0)
        val swapped = com.example.ui.components.moveOrSwapHexUnit(normalized, fromCoord = 0 to 2, toCoord = 3 to 0)
        assertEquals(3 to 0, swapped.first { it.unitName == "Renekton" }.let { it.row to it.col })
        assertEquals(0 to 2, swapped.first { it.unitName == "Ashe" }.let { it.row to it.col })
    }

    @Test
    fun strictCurrentSetIsolationPurgesConsumingFloraAndOldSetEntriesOnRegularSync() {
        val activeSet19Champs = listOf(
            ChampionTierEntry("live_sona", "Sona", 7, TierRank.S, TftEnvironment.LIVE, listOf("Composer", "Prodigy"), "Carry", 3.5, 65.0, emptyList(), emptyList()),
            ChampionTierEntry("live_ahri", "Ahri", 4, TierRank.S, TftEnvironment.LIVE, listOf("KDA", "Arcanist"), "Carry", 3.7, 61.0, emptyList(), emptyList()),
            ChampionTierEntry("live_ashe", "Ashe", 4, TierRank.S, TftEnvironment.LIVE, listOf("Beach Pop", "Swiftstriker"), "Carry", 3.8, 59.0, emptyList(), emptyList()),
            ChampionTierEntry("live_renekton", "Renekton", 4, TierRank.A, TftEnvironment.LIVE, listOf("Beach Pop", "Juggernaut"), "Tank", 3.9, 57.0, emptyList(), emptyList()),
            ChampionTierEntry("live_jinx", "Jinx", 4, TierRank.A, TftEnvironment.LIVE, listOf("Ionic Spark", "Trickshot"), "Carry", 4.0, 55.0, emptyList(), emptyList()),
            ChampionTierEntry("live_taric", "Taric", 4, TierRank.A, TftEnvironment.LIVE, listOf("Disco", "Bodyguard"), "Tank", 4.0, 54.0, emptyList(), emptyList()),
            ChampionTierEntry("live_akali", "Akali", 4, TierRank.A, TftEnvironment.LIVE, listOf("True Damage", "Slayer"), "Fighter", 4.1, 53.0, emptyList(), emptyList())
        )
        val staleOldTraits = listOf(
            com.example.data.model.TraitTierEntry("live_trait_florafatalis", "Flora Fatalis", TierRank.S, TftEnvironment.LIVE, listOf(2, 4), "Old Set 18 trait", emptyList(), emptyList(), 3.9, 58.0),
            com.example.data.model.TraitTierEntry("live_trait_elderwood", "Elderwood", TierRank.A, TftEnvironment.LIVE, listOf(3, 5), "Old Set 18 trait", emptyList(), emptyList(), 4.1, 54.0)
        )
        val mixedItems = listOf(
            ItemTierEntry("live_item_guinsoo", "Guinsoo's Rageblade", TierRank.S, TftEnvironment.LIVE, ItemCategory.ATTACK_SPEED, emptyList(), "+15% AS", 3.8, 59.0, emptyList()),
            ItemTierEntry("live_item_kda_emblem", "KDA Emblem", TierRank.A, TftEnvironment.LIVE, ItemCategory.AP, emptyList(), "Holder gains the KDA trait.", 3.9, 57.0, emptyList()),
            ItemTierEntry("live_item_elderwood_emblem", "Elderwood Emblem", TierRank.A, TftEnvironment.LIVE, ItemCategory.TANK, emptyList(), "Holder gains the Elderwood trait.", 4.0, 56.0, emptyList()),
            ItemTierEntry("live_item_da_18_emblem", "Riftbeast Emblem", TierRank.B, TftEnvironment.LIVE, ItemCategory.FIGHTER, emptyList(), "Holder gains the Riftbeast trait.", 4.2, 52.0, emptyList())
        )
        val mixedAugments = listOf(
            AugmentTierEntry("live_aug_da_18_florafatalisaugment", "Consuming Flora", TierRank.S, AugmentTier.GOLD, TftEnvironment.LIVE, "Trait / Emblem", 3.8, 60.0, "Gain a Flora Fatalis emblem.", emptyList()),
            AugmentTierEntry("live_aug_da_blackthorntraitaugment", "Item Extraction", TierRank.A, AugmentTier.GOLD, TftEnvironment.LIVE, "Combat / Items", 4.0, 56.0, "The first 3 times you sacrifice a champion in the Blackthorn hex, gain a component.", emptyList()),
            AugmentTierEntry("live_aug_blossom_crown", "Blossom Crown", TierRank.S, AugmentTier.PRISMATIC, TftEnvironment.LIVE, "Trait / Emblem", 3.7, 62.0, "Gain a Blossom Emblem and a Shen.", emptyList()),
            AugmentTierEntry("live_aug_prismatic_ticket", "Prismatic Ticket", TierRank.S, AugmentTier.PRISMATIC, TftEnvironment.LIVE, "Economy / XP", 3.6, 64.0, "Each time your shop is rerolled, 45% chance for a free reroll.", emptyList()),
            AugmentTierEntry("live_aug_kda_crest", "KDA Crest", TierRank.A, AugmentTier.GOLD, TftEnvironment.LIVE, "Trait / Emblem", 3.9, 58.0, "Gain a KDA Emblem and an Ahri.", emptyList())
        )

        // Same-set sync (previousSetNumber == 19, liveSetNumber == 19) MUST still automatically purge all Set 18 entries!
        val refreshed = MetaCatalogSyncHelper.refreshLiveCatalog(
            existingChampions = activeSet19Champs,
            existingItems = mixedItems,
            existingAugments = mixedAugments,
            liveComps = emptyList(),
            liveSetNumber = 19,
            ddragonChampJson = null,
            ddragonItemJson = null,
            ddragonAugmentJson = null,
            academyTiers = null,
            previousSetNumber = 19,
            existingTraits = staleOldTraits
        )

        // Retired Set 18 traits, emblems, and augments purged automatically
        assertFalse(refreshed.traits.any { it.name == "Flora Fatalis" || it.name == "Elderwood" })
        assertTrue(refreshed.traits.any { it.name == "Beach Pop" })
        assertTrue(refreshed.traits.any { it.name == "KDA" })

        assertFalse(refreshed.items.any { it.name == "Elderwood Emblem" || it.name == "Riftbeast Emblem" })
        assertTrue(refreshed.items.any { it.name == "Guinsoo's Rageblade" })
        assertTrue(refreshed.items.any { it.name == "KDA Emblem" })

        assertFalse(refreshed.augments.any { it.name == "Consuming Flora" })
        assertFalse(refreshed.augments.any { it.name == "Item Extraction" })
        assertFalse(refreshed.augments.any { it.name == "Blossom Crown" })
        assertTrue(refreshed.augments.any { it.name == "Prismatic Ticket" })
        assertTrue(refreshed.augments.any { it.name == "KDA Crest" })
    }

    @Test
    fun `levelling progression shows explicit keep add remove per level`() {
        fun placement(name: String, cost: Int, stars: Int = 2, carry: Boolean = false) =
            com.example.data.model.HexUnitPlacement(
                unitName = name, row = 0, col = 0, cost = cost,
                isCarry = carry, stars = stars
            )
        val asheLulu = MetaComp(
            id = "ashe_lulu", environment = TftEnvironment.LIVE, title = "Ashe Lulu",
            tier = TierRank.S, playstyle = "2-Cost Reroll", avgPlacement = 4.05,
            top4Rate = 60.4, winRate = 11.3, pickRate = 1.86, trendDelta = "",
            isTrending = false, patchTag = "19.1", carryName = "Ashe",
            traits = listOf("3 Beach Pop", "2 Arcanist"),
            coreUnits = listOf("Annie", "Ziggs", "Ashe", "Lulu", "Taric", "Syndra"),
            hexPlacements = listOf(
                placement("Annie", 2, stars = 3), placement("Ziggs", 1),
                placement("Ashe", 2, stars = 3, carry = true),
                placement("Lulu", 2, stars = 3), placement("Taric", 1),
                placement("Syndra", 3)
            ),
            augmentPriorities = emptyList(), levelingGuide = "", notes = "",
            earlyUnits = listOf("Ashe", "Ziggs", "Kobuko", "Renekton"),
            earlyItemHolder = "Ziggs",
            levelUpUnits = listOf("Yorick", "Zac", "Taliyah")
        )
        val steps = com.example.ui.components.resolveCompLevelProgression(asheLulu)
        assertEquals(listOf(4, 5, 6, 7, 8, 9), steps.map { it.level })
        // Lulu unlocks at level 5 and joins then, not before.
        assertFalse(steps[0].board.contains("Lulu"))
        assertEquals(listOf("Lulu"), steps[1].add)
        assertEquals(listOf("Ashe", "Ziggs", "Kobuko", "Renekton"), steps[1].keep)
        // Reroll level 6: swap the temporary opener units out.
        assertEquals(setOf("Annie", "Taric", "Syndra"), steps[2].add.toSet())
        assertEquals(setOf("Kobuko", "Renekton"), steps[2].remove.toSet())
        assertEquals(setOf("Ashe", "Ziggs", "Lulu"), steps[2].keep.toSet())
        // Level-up units cap the board one level at a time.
        assertEquals(listOf("Yorick"), steps[3].add)
        assertEquals(listOf("Zac"), steps[4].add)
        assertEquals(listOf("Taliyah"), steps[5].add)
        // Invariants for every step.
        var prev = emptyList<String>()
        steps.forEach { step ->
            assertTrue("board fits level", step.board.size <= step.level)
            assertEquals(step.board.toSet(), (step.keep + step.add).toSet())
            assertTrue(step.keep.intersect(step.add.toSet()).isEmpty())
            assertTrue(prev.containsAll(step.remove))
            assertEquals(prev.filter { it in step.board }.toSet(), step.keep.toSet())
            prev = step.board
        }
        assertTrue(
            steps.last().board.containsAll(
                listOf("Annie", "Ziggs", "Ashe", "Lulu", "Taric", "Syndra")
            )
        )

        // Smeech (level 9) and Sona (level 10) never appear early.
        val capComp = asheLulu.copy(
            id = "cap", title = "Cap", playstyle = "Fast 9", carryName = "Sona",
            hexPlacements = listOf(
                placement("Galio", 3), placement("Swain", 3), placement("Garen", 4),
                placement("Mel", 4), placement("Leona", 4), placement("Dr. Mundo", 5),
                placement("Smeech", 7), placement("Rakan", 7),
                placement("Sona", 7, carry = true), placement("K'Sante", 3)
            ),
            earlyUnits = listOf("Kobuko", "Ziggs", "Zoe", "Renekton"),
            earlyItemHolder = "", levelUpUnits = emptyList()
        )
        val capSteps = com.example.ui.components.resolveCompLevelProgression(capComp)
        capSteps.forEach { step ->
            if (step.level < 9) assertFalse(step.board.contains("Smeech"))
            if (step.level < 10) assertFalse(step.board.contains("Sona"))
            assertTrue(step.board.size <= step.level)
        }
        assertEquals(10, capSteps.last().level)
        assertTrue(capSteps.last().board.containsAll(listOf("Smeech", "Sona")))
    }

    @Test
    fun `hex board layout metrics guarantee clear item icon size and non-overlapping row spacing`() {
        // Invariants after the 12 Dec 2026 Ashe/Lulu overlap: a full 3-item
        // tray must fit inside its own hex pitch (hexWidth + gap) with a
        // visible gap to the neighbouring tray, the tray + name pill must
        // fit in the row clearance below the portrait, and the bottom row
        // must fit inside the board height — at phone and overlay widths.
        fun assertBoardInvariants(m: com.example.ui.components.HexBoardLayoutMetrics, label: String) {
            val pitch = m.hexWidthDp + m.gapDp
            assertTrue(
                "$label 3-item tray (${m.itemTrayWidthDp}dp) must not exceed hex pitch (${pitch}dp)",
                m.itemTrayWidthDp <= pitch
            )
            assertTrue(
                "$label adjacent 3-item trays must keep a visible gap",
                pitch - m.itemTrayWidthDp >= 3f
            )
            assertTrue(
                "$label overlay must be at most hexWidth + 4dp",
                m.overlayWidthDp <= m.hexWidthDp + 4f
            )
            // Tray top = hexHeight + 1, tray height = icon + 2, 2dp gap,
            // then the name pill; 2dp spare before the next row.
            val badgeBottom = 1f + (m.itemIconSizeDp + 2f) + 2f + m.namePillHeightDp
            assertTrue(
                "$label tray + name must fit in row clearance",
                badgeBottom + 2f <= m.badgeClearanceDp + 0.01f
            )
            assertTrue(
                "$label row step is hex height + clearance",
                kotlin.math.abs(m.rowStepYDp - (m.hexHeightDp + m.badgeClearanceDp)) < 0.01f
            )
            val bottomRowNameBottom = m.rowStepYDp * 3f + m.hexHeightDp + badgeBottom
            assertTrue(
                "$label bottom row name pill must fit inside board height",
                bottomRowNameBottom <= m.totalBoardHeightDp
            )
        }

        val phoneFull = com.example.ui.components.computeHexBoardLayoutMetrics(maxWidthDp = 340f, compact = false)
        assertBoardInvariants(phoneFull, "Phone 340dp")
        assertTrue("Phone item icons stay readable (>= 11dp)", phoneFull.itemIconSizeDp >= 11f)
        assertTrue("Phone badge clearance stays tight (<= 32dp)", phoneFull.badgeClearanceDp <= 32f)

        val overlayCompact = com.example.ui.components.computeHexBoardLayoutMetrics(maxWidthDp = 280f, compact = true)
        assertBoardInvariants(overlayCompact, "Compact overlay 280dp")
        assertTrue("Compact item icons stay readable (>= 9dp)", overlayCompact.itemIconSizeDp >= 9f)
        assertTrue("Compact badge clearance stays tight (<= 30dp)", overlayCompact.badgeClearanceDp <= 30f)
    }

    @Test
    fun set18ChampionsArePurgedFromSet19CatalogAndStaleCdragonSet18IsIgnored() {
        val set19Champs = listOf(
            ChampionTierEntry("live_champ_sona", "Sona", 7, TierRank.S, TftEnvironment.LIVE, listOf("Composer", "Prodigy"), "7-Cost Unlockable", 3.5, 65.0, emptyList(), emptyList()),
            ChampionTierEntry("live_champ_ahri", "Ahri", 4, TierRank.S, TftEnvironment.LIVE, listOf("KDA", "Arcanist"), "KDA Unit", 3.7, 61.0, emptyList(), emptyList()),
            ChampionTierEntry("live_champ_lux", "Lux", 3, TierRank.A, TftEnvironment.LIVE, listOf("Disco", "Arcanist"), "Disco Unit", 4.1, 54.0, emptyList(), emptyList())
        )
        val poisonedSet18Champs = listOf(
            ChampionTierEntry("live_elderdragon", "Elder Dragon", 5, TierRank.A, TftEnvironment.LIVE, listOf("Apex Predator", "Riftbeast"), "5-Cost Flex", 3.92, 56.4, emptyList(), emptyList()),
            ChampionTierEntry("live_ivern", "Ivern", 5, TierRank.A, TftEnvironment.LIVE, listOf("Greenfather"), "5-Cost Flex", 3.92, 56.4, emptyList(), emptyList()),
            ChampionTierEntry("live_luxblackthorn", "Lux (Blackthorn)", 5, TierRank.A, TftEnvironment.LIVE, listOf("Blackthorn", "Avatar"), "5-Cost Flex", 3.92, 56.4, emptyList(), emptyList()),
            ChampionTierEntry("live_luxblossom", "Lux (Blossom)", 5, TierRank.A, TftEnvironment.LIVE, listOf("Blossom", "Avatar"), "5-Cost Flex", 3.92, 56.4, emptyList(), emptyList()),
            ChampionTierEntry("live_da18elderdragon", "Elder Dragon", 5, TierRank.A, TftEnvironment.LIVE, listOf("Apex Predator", "Riftbeast"), "Carry", 3.85, 57.7, emptyList(), emptyList())
        )
        val staleSet18CDragon = com.example.data.network.CDragonSetCatalogSnapshot(
            environment = TftEnvironment.LIVE,
            setNumber = 18,
            setName = "Set 18",
            champions = listOf(
                com.example.data.network.CDragonChampionRecord("DA_18_ElderDragon", "Elder Dragon", 5, listOf("Apex Predator", "Riftbeast"), "Heat Without Equal", "Burn", ""),
                com.example.data.network.CDragonChampionRecord("DA_18_Ivern", "Ivern", 5, listOf("Greenfather"), "Triggerseed", "Shield", ""),
                com.example.data.network.CDragonChampionRecord("DA_Lux18_Blackthorn", "Lux (Blackthorn)", 5, listOf("Blackthorn", "Avatar"), "Final Spark", "Mana", "")
            ),
            traits = emptyList(),
            items = emptyList(),
            augments = emptyList(),
            championIcons = emptyMap(),
            championCosts = emptyMap(),
            championTraits = emptyMap(),
            championAbilities = emptyMap(),
            traitIcons = emptyMap(),
            traitDescriptions = emptyMap(),
            itemIcons = emptyMap(),
            itemDescriptions = emptyMap(),
            itemComponents = emptyMap(),
            augmentIcons = emptyMap(),
            augmentDescriptions = emptyMap(),
            fetchedFromNetwork = true
        )

        val refreshed = MetaCatalogSyncHelper.refreshLiveCatalog(
            existingChampions = set19Champs + poisonedSet18Champs,
            existingItems = emptyList(),
            existingAugments = emptyList(),
            liveComps = emptyList(),
            liveSetNumber = 19,
            ddragonChampJson = null,
            ddragonItemJson = null,
            ddragonAugmentJson = null,
            academyTiers = null,
            previousSetNumber = 19,
            cdragonCatalog = staleSet18CDragon
        )

        val names = refreshed.champions.map { it.name }.toSet()
        assertFalse("Elder Dragon must be purged", "Elder Dragon" in names)
        assertFalse("Ivern must be purged", "Ivern" in names)
        assertFalse("Lux (Blackthorn) must be purged", "Lux (Blackthorn)" in names)
        assertFalse("Lux (Blossom) must be purged", "Lux (Blossom)" in names)
        assertTrue("Set 19 Sona must remain", "Sona" in names)
        assertTrue("Set 19 Ahri must remain", "Ahri" in names)
        assertTrue("Set 19 Lux must remain", "Lux" in names)
        assertEquals(40, OfflineMetaBundle.CURRENT_CACHE_VERSION)
    }

    @Test
    fun `discord share text carries board code and link`() {
        val text = discordShareText(ShareCard(
            title = "Ahri Alune", sub = "S-tier · 4-Cost Fast 8",
            units = listOf("Ahri (Spear of Shojin)", "Alune"),
            traits = listOf("6 K/DA"), code = "02001TFTSet19",
            url = "https://js-tft.co.uk/#/comp/x"))
        assertTrue(text.contains("**Ahri Alune**"))
        assertTrue(text.contains("Team Planner code: `02001TFTSet19`"))
        assertTrue(text.contains("https://js-tft.co.uk/#/comp/x"))
    }

    @Test
    fun `pivot comps share carry or most of the board, same environment only`() {
        fun comp(id: String, carry: String, core: List<String>, env: TftEnvironment) = MetaComp(
            id = id, environment = env, title = id, tier = TierRank.A,
            playstyle = "Fast 8", avgPlacement = 4.2, top4Rate = 55.0,
            winRate = 15.0, pickRate = 2.0, trendDelta = "", isTrending = false,
            patchTag = "19.1", carryName = carry, traits = emptyList(),
            coreUnits = core, hexPlacements = emptyList(),
            augmentPriorities = emptyList(), levelingGuide = "", notes = "")
        val base = comp("base", "Ahri", listOf("Ahri", "Alune", "Garen", "Sona", "Lux"),
            TftEnvironment.LIVE)
        val sameCarry = comp("same", "Ahri", listOf("Ahri"), TftEnvironment.LIVE)
        val shared = comp("shared", "Lux", listOf("Alune", "Garen", "Sona", "Lux"),
            TftEnvironment.LIVE)
        val unrelated = comp("far", "Jinx", listOf("Jinx"), TftEnvironment.LIVE)
        val pbeTwin = comp("pbe", "Ahri", base.coreUnits, TftEnvironment.PBE)
        val pivots = pivotComps(base, listOf(base, sameCarry, shared, unrelated, pbeTwin))
        assertEquals(listOf("shared", "same"), pivots.map { it.id })
    }

    @Test
    fun `ghost mode is click-through faded panel with tappable bubble escape`() {
        val ghost = resolveOverlayTouchPolicy(isOpen = true, ghostMode = true, overlayOpacity = 0.96f)
        assertFalse(ghost.drawerTouchable)
        assertTrue(ghost.bubbleTouchable)
        assertTrue(ghost.drawerAlpha <= 0.55f)
        val normal = resolveOverlayTouchPolicy(isOpen = true, ghostMode = false, overlayOpacity = 0.96f)
        assertTrue(normal.drawerTouchable)
        assertEquals(0.96f, normal.drawerAlpha, 0.001f)
        assertEquals(20_000L, resolveAutoHideDelayMs(ghostMode = true, autoHide = false))
        assertEquals(45_000L, resolveAutoHideDelayMs(ghostMode = false, autoHide = true))
        assertEquals(null, resolveAutoHideDelayMs(ghostMode = false, autoHide = false))
        assertTrue(resolvePeekWidthDp(800, 360) > resolvePeekWidthDp(360, 800))
    }

    @Test
    fun `peek comp prefers selected and carries board plus carry items`() {
        fun comp(id: String) = MetaComp(
            id = id, environment = TftEnvironment.LIVE, title = id, tier = TierRank.S,
            playstyle = "Fast 8", avgPlacement = 4.0, top4Rate = 60.0, winRate = 15.0,
            pickRate = 3.0, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = listOf("3 Beach Pop"), coreUnits = listOf("Taric", "Ashe"),
            hexPlacements = listOf(
                HexUnitPlacement("Ashe", 3, 0, 2, listOf("Deathblade"), isCarry = true),
                HexUnitPlacement("Taric", 0, 2, 1)
            ),
            augmentPriorities = listOf("Trade Sector"), levelingGuide = "", notes = "",
            earlyUnits = listOf("Annie", "Ashe"), earlyItemHolder = "Annie")
        val a = comp("a"); val b = comp("b")
        assertEquals("b", resolvePeekComp(listOf(a, b), emptyList(), "b")?.id)
        assertEquals(null, resolvePeekComp(listOf(a, b), emptyList(), null)?.id)
        val peek = overlayPeekContent(a)
        assertEquals(listOf("Taric", "Ashe"), peek.boardUnits)
        assertEquals("⚔ Ashe: Deathblade", peek.carryLine)
        assertEquals(null, peek.tankLine)
    }

    @Test
    fun `peek prefill carries tank items and stage line`() {
        val comp = MetaComp(
            id = "ashe-lulu", environment = TftEnvironment.LIVE, title = "Ashe Lulu",
            tier = TierRank.S, playstyle = "2-Cost Reroll", avgPlacement = 4.01,
            top4Rate = 60.9, winRate = 11.8, pickRate = 3.52, trendDelta = "",
            isTrending = false, patchTag = "19.2", carryName = "Ashe",
            traits = listOf("3 Beach Pop"), coreUnits = listOf("Taric", "Annie", "Ashe", "Lulu"),
            hexPlacements = listOf(
                HexUnitPlacement("Taric", 0, 2, 1, listOf("Gargoyle Stoneplate", "Spirit Visage", "Warmog's Armor")),
                HexUnitPlacement("Annie", 0, 3, 2, listOf("Gargoyle Stoneplate", "Crownguard")),
                HexUnitPlacement("Ashe", 3, 0, 2, listOf("Deathblade", "Last Whisper", "Infinity Edge"), isCarry = true),
                HexUnitPlacement("Lulu", 3, 1, 2, listOf("Spear of Shojin"))
            ),
            augmentPriorities = listOf("Trade Sector"), levelingGuide = "", notes = "",
            levelGuideStages = listOf(
                com.example.data.model.LevelTransitionStage(
                    levelLabel = "Level 4–5 • Early", stageTiming = "Stage 2-1 → 2-6",
                    units = listOf("Annie", "Ashe", "Lulu"), actionTip = ""
                )
            ),
            earlyUnits = listOf("Annie", "Ashe"), earlyItemHolder = "Annie")
        val peek = overlayPeekContent(comp)
        assertEquals("⚔ Ashe: Deathblade, Last Whisper, Infinity Edge", peek.carryLine)
        assertTrue(peek.tankLine!!.contains("Taric: Gargoyle Stoneplate"))
        assertTrue(peek.tankLine!!.contains("Annie: Gargoyle Stoneplate, Crownguard"))
        assertFalse(peek.tankLine!!.contains("Lulu"))
        assertTrue(peek.stageLine!!.startsWith("NOW · Level 4–5"))
        val roles = com.example.ui.screens.itemRoleLines(comp)
        assertEquals(listOf("⚔ Carry items", "🛡 Tank & frontline items", "✦ Other item holders"), roles.map { it.label })
        assertEquals(listOf("Taric", "Annie"), roles[1].holders.map { it.first })
        assertEquals(listOf("Lulu"), roles[2].holders.map { it.first })
    }

    @Test
    fun `peek level now line comes from the comp guide`() {
        // Competitor item 9: "Level now?" line built from the pinned
        // comp's first guide stage — label, timing and the stage's
        // own action tip; nothing invented when the guide is absent.
        fun compWithStage(tip: String) = MetaComp(
            id = "x", environment = TftEnvironment.LIVE, title = "X", tier = TierRank.S,
            playstyle = "Fast 8", avgPlacement = 4.0, top4Rate = 60.0, winRate = 15.0,
            pickRate = 3.0, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = emptyList(), coreUnits = listOf("Ashe"),
            hexPlacements = emptyList(), augmentPriorities = emptyList(),
            levelingGuide = "", notes = "",
            levelGuideStages = listOf(
                com.example.data.model.LevelTransitionStage(
                    levelLabel = "Level 4–5 • Early", stageTiming = "Stage 2-1 → 2-6",
                    units = listOf("Ashe"), actionTip = tip
                )
            ),
            earlyUnits = emptyList(), earlyItemHolder = "")
        assertEquals(
            "LEVEL NOW · Level 4–5 • Early @ Stage 2-1 → 2-6 — Push levels on streak",
            overlayPeekContent(compWithStage("Push levels on streak")).levelNowLine
        )
        assertEquals(
            "LEVEL NOW · Level 4–5 • Early @ Stage 2-1 → 2-6",
            overlayPeekContent(compWithStage("")).levelNowLine
        )
        val noGuide = compWithStage("").copy(levelGuideStages = emptyList())
        assertEquals(null, overlayPeekContent(noGuide).levelNowLine)
    }

    @Test
    fun `peek saved comps cycle order advance and fallback`() {
        // Competitor item 12: cycle list = selected first, then
        // pinned favourites, then other favourites (deduped); the
        // cycled pick wins while valid and falls back to the head
        // when stale; advancing wraps and needs 2+ entries.
        fun comp(id: String) = MetaComp(
            id = id, environment = TftEnvironment.LIVE, title = id, tier = TierRank.S,
            playstyle = "Fast 8", avgPlacement = 4.0, top4Rate = 60.0, winRate = 15.0,
            pickRate = 3.0, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = emptyList(), coreUnits = listOf("Ashe"),
            hexPlacements = emptyList(), augmentPriorities = emptyList(),
            levelingGuide = "", notes = "", earlyUnits = emptyList(), earlyItemHolder = "")
        val a = comp("a"); val b = comp("b"); val c = comp("c")
        val favs = listOf(
            FavoriteCompDoc(id = "fav-b", compId = "b", pinnedToOverlay = false),
            FavoriteCompDoc(id = "fav-c", compId = "c", pinnedToOverlay = true),
            FavoriteCompDoc(id = "fav-a", compId = "a", pinnedToOverlay = true)
        )
        val cycle = resolvePeekCycleComps(listOf(a, b, c), favs, selectedCompId = null)
        assertEquals(listOf("c", "a", "b"), cycle.map { it.id })
        val cycleSel = resolvePeekCycleComps(listOf(a, b, c), favs, selectedCompId = "b")
        assertEquals(listOf("b", "c", "a"), cycleSel.map { it.id })
        // Head of the cycle == resolvePeekComp's answer.
        assertEquals(resolvePeekComp(listOf(a, b, c), favs, null)?.id, cycle.first().id)
        // Cycled pick honoured; stale pick falls back to the head.
        assertEquals("a", resolveCycledPeekComp(cycle, "a")?.id)
        assertEquals("c", resolveCycledPeekComp(cycle, "gone")?.id)
        assertEquals("c", resolveCycledPeekComp(cycle, null)?.id)
        // Advance walks the list and wraps; <2 entries -> no cycling.
        assertEquals("a", nextPeekCycleCompId(cycle, "c"))
        assertEquals("b", nextPeekCycleCompId(cycle, "a"))
        assertEquals("c", nextPeekCycleCompId(cycle, "b"))
        assertEquals(null, nextPeekCycleCompId(listOf(a), "a"))
        assertEquals(null, nextPeekCycleCompId(emptyList(), null))
    }

    @Test
    fun `dynamic peek browse order lock steppers and auto-advance rules`() {
        // Dynamic peek (Jordon 22 Dec 2026 16:37, "soo static / it
        // auto chooses a army / I have to manually click open to see
        // armys"): browse candidates = saved comps first (item-12
        // order), then the env's comps by tier S-first; the cycle
        // locks while he has selected a comp or pinned a favourite;
        // steppers wrap both ways; auto-advance only when unlocked,
        // visible, untouched for the pause window and due.
        fun comp(id: String, tier: TierRank, env: TftEnvironment = TftEnvironment.LIVE) = MetaComp(
            id = id, environment = env, title = id, tier = tier,
            playstyle = "Fast 8", avgPlacement = 4.0, top4Rate = 60.0, winRate = 15.0,
            pickRate = 3.0, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = emptyList(), coreUnits = listOf("Ashe"),
            hexPlacements = emptyList(), augmentPriorities = emptyList(),
            levelingGuide = "", notes = "", earlyUnits = emptyList(), earlyItemHolder = "")
        val s1 = comp("s1", TierRank.S)
        val s2 = comp("s2", TierRank.S)
        val a1 = comp("a1", TierRank.A)
        val b1 = comp("b1", TierRank.B)
        val pbe1 = comp("pbe1", TierRank.S, TftEnvironment.PBE)
        val all = listOf(b1, a1, s2, pbe1, s1) // deliberately unscrambled input
        val favS2 = listOf(FavoriteCompDoc(id = "fav-s2", compId = "s2", pinnedToOverlay = false))

        // Order: saved first, then tier S before A before B; the
        // other env never leaks into the list.
        val browse = resolvePeekBrowseComps(all, favS2, selectedCompId = null, environment = TftEnvironment.LIVE)
        assertEquals(listOf("s2", "s1", "a1", "b1"), browse.map { it.id })
        // No favourites at all: the peek still has armies to show —
        // pure tier order for the env (stable within a tier).
        val browseNoFavs = resolvePeekBrowseComps(all, emptyList(), selectedCompId = null, environment = TftEnvironment.LIVE)
        assertEquals(listOf("s2", "s1", "a1", "b1"), browseNoFavs.map { it.id })
        assertEquals(listOf("pbe1"), resolvePeekBrowseComps(all, emptyList(), null, TftEnvironment.PBE).map { it.id })

        // Lock: a live selection locks; a pinned favourite locks; a
        // merely-saved favourite does NOT lock; stale ids never lock.
        assertTrue(resolvePeekCycleLocked(all, emptyList(), selectedCompId = "s1"))
        assertFalse(resolvePeekCycleLocked(all, emptyList(), selectedCompId = "gone"))
        assertFalse(resolvePeekCycleLocked(all, emptyList(), selectedCompId = null))
        assertTrue(
            resolvePeekCycleLocked(
                all,
                listOf(FavoriteCompDoc(id = "fav-a1", compId = "a1", pinnedToOverlay = true)),
                selectedCompId = null
            )
        )
        assertFalse(resolvePeekCycleLocked(all, favS2, selectedCompId = null))
        assertFalse(
            resolvePeekCycleLocked(
                all,
                listOf(FavoriteCompDoc(id = "fav-x", compId = "gone", pinnedToOverlay = true)),
                selectedCompId = null
            )
        )

        // Steppers wrap at both ends; stale current steps from head;
        // <2 candidates -> no step.
        assertEquals("s1", stepPeekCompId(browse, "s2", 1))
        assertEquals("s2", stepPeekCompId(browse, "s1", -1))
        assertEquals("b1", stepPeekCompId(browse, "s2", -1))
        assertEquals("s2", stepPeekCompId(browse, "b1", 1))
        assertEquals("s1", stepPeekCompId(browse, "gone", 1))
        assertEquals(null, stepPeekCompId(listOf(s1), "s1", 1))
        assertEquals(null, stepPeekCompId(browse, "s2", 0))

        // Nav label only while browsing with 2+ candidates.
        assertEquals("1 of 4", peekBrowseNavLabel(browse, "s2", locked = false))
        assertEquals("4 of 4", peekBrowseNavLabel(browse, "b1", locked = false))
        assertEquals(null, peekBrowseNavLabel(browse, "s2", locked = true))
        assertEquals(null, peekBrowseNavLabel(listOf(s1), "s1", locked = false))
        assertEquals(null, peekBrowseNavLabel(browse, "gone", locked = false))

        // Auto-advance: due only when unlocked, 2+ candidates,
        // drawer closed, not dragging, card expanded, no quest open,
        // interaction pause served and the ~6s interval elapsed.
        fun due(
            locked: Boolean = false,
            count: Int = 4,
            drawer: Boolean = false,
            dragging: Boolean = false,
            minimised: Boolean = false,
            quest: Boolean = false,
            sinceInteract: Long = PEEK_CYCLE_PAUSE_AFTER_INTERACT_MS,
            sinceAdvance: Long = PEEK_AUTO_CYCLE_INTERVAL_MS
        ) = resolvePeekAutoAdvanceDue(
            locked = locked, candidateCount = count, isDrawerOpen = drawer,
            isDragging = dragging, peekMinimised = minimised, questOpen = quest,
            millisSinceInteraction = sinceInteract, millisSinceAdvance = sinceAdvance
        )
        assertTrue(due())
        assertFalse(due(locked = true))
        assertFalse(due(count = 1))
        assertFalse(due(drawer = true))
        assertFalse(due(dragging = true))
        assertFalse(due(minimised = true))
        assertFalse(due(quest = true))
        assertFalse(due(sinceInteract = PEEK_CYCLE_PAUSE_AFTER_INTERACT_MS - 1))
        assertFalse(due(sinceAdvance = PEEK_AUTO_CYCLE_INTERVAL_MS - 1))
        assertEquals(6_000L, PEEK_AUTO_CYCLE_INTERVAL_MS)
        assertEquals(15_000L, PEEK_CYCLE_PAUSE_AFTER_INTERACT_MS)
    }

    @Test
    fun `pin gate peek shows only the pinned comp`() {
        // Pin gate (Jordon 22 Dec 2026 20:00, phone test of
        // v1.0.265): "that should only appear after choosing a
        // composition" — the overlay shows NOTHING until a comp is
        // pinned to it, then exactly that one comp. No pin -> null
        // (overlay completely hidden); a merely-saved favourite is
        // not a pin; a stale pin resolves to nothing.
        fun comp(id: String) = MetaComp(
            id = id, environment = TftEnvironment.LIVE, title = id, tier = TierRank.S,
            playstyle = "Fast 8", avgPlacement = 4.0, top4Rate = 60.0, winRate = 15.0,
            pickRate = 3.0, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = emptyList(), coreUnits = listOf("Ashe"),
            hexPlacements = emptyList(), augmentPriorities = emptyList(),
            levelingGuide = "", notes = "", earlyUnits = emptyList(), earlyItemHolder = "")
        val all = listOf(comp("s1"), comp("s2"), comp("a1"))
        fun fav(id: String, compId: String, pinned: Boolean) =
            FavoriteCompDoc(id = id, compId = compId, pinnedToOverlay = pinned)

        // Nothing pinned at all -> nothing shows.
        assertEquals(null, resolvePinnedPeekComp(all, emptyList())?.id)
        // Saved but NOT pinned -> still nothing.
        assertEquals(null, resolvePinnedPeekComp(all, listOf(fav("fav-s2", "s2", pinned = false)))?.id)
        // The pinned comp shows — and only that comp, even with an
        // unpinned favourite ahead of it in the list.
        assertEquals(
            "a1",
            resolvePinnedPeekComp(
                all,
                listOf(fav("fav-s2", "s2", pinned = false), fav("fav-a1", "a1", pinned = true))
            )?.id
        )
        // Several pins: the first pinned favourite in order wins.
        assertEquals(
            "s2",
            resolvePinnedPeekComp(
                all,
                listOf(fav("fav-s2", "s2", pinned = true), fav("fav-a1", "a1", pinned = true))
            )?.id
        )
        // A pin whose comp no longer exists resolves to nothing.
        assertEquals(null, resolvePinnedPeekComp(all, listOf(fav("fav-x", "gone", pinned = true)))?.id)
        // Blank compId falls back to the favourite's own id (the
        // convention every other peek resolver uses).
        assertEquals("s1", resolvePinnedPeekComp(all, listOf(fav("s1", "", pinned = true)))?.id)
    }

    @Test
    fun `session pin is the only pin the overlay obeys`() {
        // Session pin (Jordon 23 Dec 2026 00:54, phone test of
        // v1.0.268): "im locked to it auto pinning a army". The pin
        // the gate obeys is the in-memory session pin only — a
        // persisted pinnedToOverlay flag (left over from an earlier
        // session, or set implicitly by the old save paths) must
        // never show or resurrect the card.
        fun comp(id: String) = MetaComp(
            id = id, environment = TftEnvironment.LIVE, title = id, tier = TierRank.S,
            playstyle = "Fast 8", avgPlacement = 4.0, top4Rate = 60.0, winRate = 15.0,
            pickRate = 3.0, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = emptyList(), coreUnits = listOf("Ashe"),
            hexPlacements = emptyList(), augmentPriorities = emptyList(),
            levelingGuide = "", notes = "", earlyUnits = emptyList(), earlyItemHolder = "")
        val all = listOf(comp("s1"), comp("s2"), comp("a1"))

        // No session pin -> nothing, whatever any stored flag says.
        assertEquals(null, resolveSessionPinnedPeekComp(all, null)?.id)
        assertEquals(null, resolveSessionPinnedPeekComp(all, "")?.id)
        assertEquals(null, resolveSessionPinnedPeekComp(all, "   ")?.id)
        // The session pin resolves to exactly that comp.
        assertEquals("a1", resolveSessionPinnedPeekComp(all, "a1")?.id)
        assertEquals("s2", resolveSessionPinnedPeekComp(all, "s2")?.id)
        // A session pin whose comp no longer exists -> nothing.
        assertEquals(null, resolveSessionPinnedPeekComp(all, "gone")?.id)
        assertEquals(null, resolveSessionPinnedPeekComp(emptyList(), "s1")?.id)
    }

    @Test
    fun `overlay pin session starts empty and changes only on explicit pin or unpin`() {
        // The holder is process memory only: it starts null (fresh
        // launch = nothing pinned), pin/unpin are the only writes,
        // and an unpin naming another comp never drops the pin.
        OverlayPinSession.clear()
        assertEquals(null, OverlayPinSession.pinnedCompId.value)
        OverlayPinSession.pin("s1")
        assertEquals("s1", OverlayPinSession.pinnedCompId.value)
        OverlayPinSession.unpin("other")
        assertEquals("s1", OverlayPinSession.pinnedCompId.value)
        OverlayPinSession.unpin("s1")
        assertEquals(null, OverlayPinSession.pinnedCompId.value)
        // Blank pins are ignored; a later pin replaces the old one.
        OverlayPinSession.pin("")
        assertEquals(null, OverlayPinSession.pinnedCompId.value)
        OverlayPinSession.pin("a1")
        OverlayPinSession.pin("s2")
        assertEquals("s2", OverlayPinSession.pinnedCompId.value)
        OverlayPinSession.clear()
        assertEquals(null, OverlayPinSession.pinnedCompId.value)
    }

    @Test
    fun `pin gate keeps his panel and never strands the bauble he opened`() {
        // Bauble flow (Jordon 23 Dec 2026 11:03, phone test of
        // v1.0.270): "It should load a bauble initially then when i
        // click it that menu open and when i reclick it then it
        // collapses into showing pinned/fav comp." The gate decision:
        // a pin always wins the bubble window (the peek shows exactly
        // that comp); with no pin, a panel HE opened (flag set AND
        // drawer open) is kept standing so he can browse/pick/pin
        // from it (the v1.0.270 exemption, unchanged); with no pin
        // and no panel, an overlay HE started from the app still
        // shows the bare bauble — it is the control surface, and no
        // gate sync may hide it while the service is user-opened;
        // a service he never opened (e.g. a sticky restart) still
        // hides everything, exactly like the v1.0.267 gate.
        // Pinned: bubble shows, everything else irrelevant.
        assertEquals(
            PinGateAction.SHOW_BUBBLE,
            resolvePinGateAction(hasPinnedComp = true, overlayOpenedByUser = false, panelOpenedByUser = false, isDrawerOpen = false)
        )
        assertEquals(
            PinGateAction.SHOW_BUBBLE,
            resolvePinGateAction(hasPinnedComp = true, overlayOpenedByUser = true, panelOpenedByUser = true, isDrawerOpen = true)
        )
        // No pin + his panel open: keep the panel (v1.0.270).
        assertEquals(
            PinGateAction.KEEP_USER_PANEL,
            resolvePinGateAction(hasPinnedComp = false, overlayOpenedByUser = true, panelOpenedByUser = true, isDrawerOpen = true)
        )
        assertEquals(
            PinGateAction.KEEP_USER_PANEL,
            resolvePinGateAction(hasPinnedComp = false, overlayOpenedByUser = false, panelOpenedByUser = true, isDrawerOpen = true)
        )
        // No pin + panel closed + he started the overlay: the
        // INITIAL BAUBLE state — the bauble stands alone. (In
        // v1.0.270 the stale-flag case below resolved HIDE_ALL; the
        // bauble flow is exactly the change that supersedes it: the
        // panel flag is cleared on close, the user-opened flag is
        // not, and the bauble must survive.)
        assertEquals(
            PinGateAction.SHOW_BAUBLE,
            resolvePinGateAction(hasPinnedComp = false, overlayOpenedByUser = true, panelOpenedByUser = true, isDrawerOpen = false)
        )
        assertEquals(
            PinGateAction.SHOW_BAUBLE,
            resolvePinGateAction(hasPinnedComp = false, overlayOpenedByUser = true, panelOpenedByUser = false, isDrawerOpen = false)
        )
        // No pin, nothing opened by him: the original gate.
        assertEquals(
            PinGateAction.HIDE_ALL,
            resolvePinGateAction(hasPinnedComp = false, overlayOpenedByUser = false, panelOpenedByUser = false, isDrawerOpen = false)
        )
        // A stale panel flag with a closed drawer and no user-opened
        // overlay must never raise or keep anything by itself.
        assertEquals(
            PinGateAction.HIDE_ALL,
            resolvePinGateAction(hasPinnedComp = false, overlayOpenedByUser = false, panelOpenedByUser = true, isDrawerOpen = false)
        )
        // An expanded drawer he did NOT open (e.g. a leftover
        // ghost/drawer state) still collapses with no pin and no
        // user-opened overlay.
        assertEquals(
            PinGateAction.HIDE_ALL,
            resolvePinGateAction(hasPinnedComp = false, overlayOpenedByUser = false, panelOpenedByUser = false, isDrawerOpen = true)
        )
    }

    @Test
    fun `peek avatar layout always fits inside the card`() {
        // Cropped icons (Jordon 23 Dec 2026 00:54): the fixed
        // 30.dp row needed 327.dp for 10 avatars while the upright
        // card's inner width is ~300.dp, so the last icons were cut
        // at the edge. The derived layout must fit EVERY row inside
        // the inner width at any realistic card width and count.
        // Wide card: full-size avatars, one row.
        resolvePeekAvatarLayout(400, 10).let {
            assertEquals(PEEK_AVATAR_BASE_SIZE_DP, it.sizeDp)
            assertEquals(10, it.perRow)
        }
        // The bug case: 300.dp inner width, 10 avatars shrink to
        // 27.dp and still share one row (297.dp <= 300.dp).
        resolvePeekAvatarLayout(300, 10).let {
            assertEquals(27, it.sizeDp)
            assertEquals(10, it.perRow)
        }
        // Fewer avatars keep the full 30.dp.
        resolvePeekAvatarLayout(300, 8).let {
            assertEquals(PEEK_AVATAR_BASE_SIZE_DP, it.sizeDp)
            assertEquals(8, it.perRow)
        }
        // Very narrow: wrap at the minimum size instead of
        // shrinking to nothing (7 per row at 22.dp = 172.dp <= 180).
        resolvePeekAvatarLayout(180, 10).let {
            assertEquals(PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP, it.sizeDp)
            assertEquals(7, it.perRow)
        }
        // Fit property: for every realistic width/count, chunking
        // by perRow keeps each row's total width within the card.
        for (inner in listOf(180, 220, 260, 300, 340, 400)) {
            for (count in 1..10) {
                val layout = resolvePeekAvatarLayout(inner, count)
                assertTrue(layout.sizeDp in PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP..PEEK_AVATAR_BASE_SIZE_DP)
                assertTrue(layout.perRow in 1..count)
                var remaining = count
                while (remaining > 0) {
                    val inRow = minOf(layout.perRow, remaining)
                    val rowWidth = inRow * layout.sizeDp + (inRow - 1) * PEEK_AVATAR_SPACING_DP
                    assertTrue(
                        "inner=$inner count=$count size=${layout.sizeDp} perRow=${layout.perRow} rowWidth=$rowWidth",
                        rowWidth <= inner
                    )
                    remaining -= inRow
                }
            }
        }
        // No placements -> no rows (the card hides the row anyway).
        assertEquals(0, resolvePeekAvatarLayout(300, 0).perRow)
    }

    @Test
    fun `peek card height is capped and every quest row stays reachable however many champs are locked`() {
        // Full-screen panel (Jordon 23 Dec 2026 13:11, phone-testing
        // v1.0.272 in game): "Cant view the unlock quests as the text
        // is pushing the pill too far down" / "Its using entire
        // screen". The expanded peek card sized itself to its
        // content, so the Ashe Lulu guide grew it to the whole
        // landscape display and the quest rows landed on the bottom
        // edge. His follow-up the same day: "What if there's more
        // than 2 champs unlockable in a comp?" — so this test runs
        // the lock count from today's 2 up to 10: every unit of a
        // full board unlockable, the largest case the card can
        // render from one comp (the board the card draws is capped
        // at 10 placements; the set's unlock pool is the 32 names
        // in set19_guides.json).
        //
        // The cap: never the entire screen, never past the agreed
        // fraction, in either orientation.
        for (screen in listOf(320, 360, 393, 480, 800, 960)) {
            val cap = resolvePeekCardMaxHeightDp(screen)
            assertTrue("cap $cap must stay below the full screen $screen", cap < screen)
            assertTrue(
                "cap $cap exceeds the fraction of $screen",
                cap <= (screen * PEEK_CARD_MAX_HEIGHT_FRACTION).toInt() + 1
            )
            assertEquals(
                cap - PEEK_CARD_HEADER_HEIGHT_DP - PEEK_CARD_VERTICAL_PADDING_DP,
                resolvePeekBodyMaxHeightDp(screen)
            )
        }
        // A full 10-unit board still fits ONE avatar row at both
        // card widths, so the model below uses one avatar row.
        assertEquals(10, resolvePeekAvatarLayout(400, 10).perRow)
        assertEquals(10, resolvePeekAvatarLayout(300, 10).perRow)

        // The Ashe Lulu body profile: NOW line, the long level-now
        // paragraph (9 wrapped lines in the wide landscape card,
        // 12 in the upright one), one avatar row, carry/tank/lock
        // one-liners and the stepper row — plus N quest rows.
        for ((screen, guideLines) in listOf(360 to 9, 800 to 12)) {
            val bodyMax = resolvePeekBodyMaxHeightDp(screen)
            val headerContent = estimatePeekBodyHeightDp(
                stageLineCount = 1, guideTextLines = guideLines,
                avatarRowCount = 1, infoLineCount = 3,
                questRowCount = 0, hasStepperRow = false
            )
            for (questRows in listOf(2, 3, 4, 5, 6, 10)) {
                val content = estimatePeekBodyHeightDp(
                    stageLineCount = 1, guideTextLines = guideLines,
                    avatarRowCount = 1, infoLineCount = 3,
                    questRowCount = questRows, hasStepperRow = true
                )
                // The rendered card is the header + padding + the
                // body CLIPPED at the body cap: it can never pass
                // the card cap however long the guide or however
                // many quest rows the comp carries.
                val cardHeight = PEEK_CARD_VERTICAL_PADDING_DP +
                    PEEK_CARD_HEADER_HEIGHT_DP + minOf(content, bodyMax)
                assertTrue(
                    "screen=$screen quests=$questRows card $cardHeight exceeds cap",
                    cardHeight <= resolvePeekCardMaxHeightDp(screen)
                )
                // Every quest row can be scrolled fully into the
                // viewport: row i sits right under the header
                // content, one row height + spacing per step.
                val maxScroll = resolvePeekMaxScrollOffsetPx(content, bodyMax)
                for (i in 0 until questRows) {
                    val top = headerContent + PEEK_CARD_ROW_SPACING_DP +
                        i * (PEEK_QUEST_ROW_HEIGHT_DP + PEEK_CARD_ROW_SPACING_DP)
                    val bottom = top + PEEK_QUEST_ROW_HEIGHT_DP
                    assertTrue(
                        "screen=$screen quests=$questRows row $i [$top,$bottom] " +
                            "unreachable (viewport $bodyMax, maxScroll $maxScroll)",
                        isPeekRowReachable(top, bottom, bodyMax, maxScroll)
                    )
                }
                // The stepper row under the last quest row is
                // reachable too (it carries the browse chips).
                val stepperTop = headerContent + PEEK_CARD_ROW_SPACING_DP +
                    questRows * (PEEK_QUEST_ROW_HEIGHT_DP + PEEK_CARD_ROW_SPACING_DP)
                assertTrue(
                    isPeekRowReachable(stepperTop, stepperTop + 24, bodyMax, maxScroll)
                )
            }
        }
        // The reported bug itself, in the model: uncapped, the
        // 2-quest Ashe Lulu card needs ~339.dp of the 360.dp
        // landscape display — the entire screen in practice. The
        // body alone overflows the capped viewport, so scrolling
        // is genuinely required and the offset math must clamp.
        val bugContent = estimatePeekBodyHeightDp(
            stageLineCount = 1, guideTextLines = 9, avatarRowCount = 1,
            infoLineCount = 3, questRowCount = 2, hasStepperRow = true
        )
        assertTrue(
            bugContent + PEEK_CARD_HEADER_HEIGHT_DP + PEEK_CARD_VERTICAL_PADDING_DP >
                resolvePeekCardMaxHeightDp(360)
        )
        val bugMaxScroll = resolvePeekMaxScrollOffsetPx(bugContent, resolvePeekBodyMaxHeightDp(360))
        assertTrue(bugMaxScroll > 0)
        // Scroll offsets: finger up (negative delta) scrolls down
        // the content; both ends clamp; content that fits cannot
        // scroll at all.
        assertEquals(50, resolvePeekScrollOffsetPx(0, -50, bugMaxScroll))
        assertEquals(bugMaxScroll, resolvePeekScrollOffsetPx(0, -100000, bugMaxScroll))
        assertEquals(0, resolvePeekScrollOffsetPx(10, 50, bugMaxScroll))
        assertEquals(0, resolvePeekMaxScrollOffsetPx(120, resolvePeekBodyMaxHeightDp(360)))
        // A row taller than the viewport could never be fully
        // shown — the reachability check must say so, not lie.
        assertFalse(isPeekRowReachable(0, 500, 244, 300))
    }

    @Test
    fun `peek body drag scrolls the card instead of moving the window`() {
        // The bubble window's root owns every touch (children
        // never see them), so the v1.0.273 body scroll is driven
        // by the gesture controller itself: a drag starting inside
        // the card's scroll viewport — while content is left to
        // scroll — feeds scroll deltas and the window stays put;
        // a plain tap inside the viewport still routes as a tap;
        // a drag starting anywhere else still moves the window.
        var originX = 40
        var originY = 120
        var taps = 0
        var scrollTotal = 0
        var scrollCalls = 0
        val bounds = OverlayWindowBounds(widthPx = 1080, heightPx = 2400, density = 3f)
        val controller = OverlayBaubleGestureController(
            touchSlopPx = 24,
            marginPx = 18,
            currentOriginProvider = { originX to originY },
            viewSizeProvider = { 700 to 900 },
            boundsProvider = { bounds },
            onPressedChanged = {},
            onDraggingChanged = {},
            onPositionUpdated = { x, y ->
                originX = x
                originY = y
            },
            onTap = { taps++ },
            scrollRegionProvider = { intArrayOf(100, 100, 700, 800) },
            scrollMaxOffsetProvider = { 300 },
            onScrollBy = { delta ->
                scrollCalls++
                scrollTotal += delta
            }
        )
        // Tap inside the viewport, no travel: still a tap (quest
        // rows route through exactly this path), no scroll.
        assertTrue(controller.onTouchEvent(0, 300f, 400f, 200f, 300f))
        assertTrue(controller.onTouchEvent(1, 300f, 400f, 200f, 300f))
        assertEquals(1, taps)
        assertEquals(0, scrollCalls)
        // Drag up inside the viewport: per-move deltas feed the
        // scroll (finger up = negative), the window does NOT move
        // and the release fires no tap.
        assertTrue(controller.onTouchEvent(0, 300f, 400f, 200f, 300f))
        assertTrue(controller.onTouchEvent(2, 300f, 340f, 200f, 240f))
        assertTrue(controller.onTouchEvent(2, 300f, 300f, 200f, 200f))
        assertTrue(controller.onTouchEvent(1, 300f, 300f, 200f, 200f))
        assertEquals(1, taps)
        assertEquals(40 to 120, originX to originY)
        assertEquals(-100, scrollTotal)
        assertTrue(scrollCalls >= 1)
        // Drag starting OUTSIDE the viewport (on the bauble):
        // the window drags exactly as before, no scroll feeds.
        assertTrue(controller.onTouchEvent(0, 150f, 150f, 50f, 50f))
        assertTrue(controller.onTouchEvent(2, 450f, 450f, 50f, 50f))
        assertTrue(controller.onTouchEvent(1, 450f, 450f, 50f, 50f))
        assertEquals(1, taps)
        assertEquals(-100, scrollTotal)
        assertTrue(originX != 40 || originY != 120)
        // Nothing left to scroll (content fits): even a drag that
        // starts inside the region belongs to the window again.
        var origin2X = 40
        var origin2Y = 120
        var taps2 = 0
        var scroll2 = 0
        val fittingController = OverlayBaubleGestureController(
            touchSlopPx = 24,
            marginPx = 18,
            currentOriginProvider = { origin2X to origin2Y },
            viewSizeProvider = { 700 to 900 },
            boundsProvider = { bounds },
            onPressedChanged = {},
            onDraggingChanged = {},
            onPositionUpdated = { x, y ->
                origin2X = x
                origin2Y = y
            },
            onTap = { taps2++ },
            scrollRegionProvider = { intArrayOf(100, 100, 700, 800) },
            scrollMaxOffsetProvider = { 0 },
            onScrollBy = { scroll2 += it }
        )
        assertTrue(fittingController.onTouchEvent(0, 300f, 400f, 200f, 300f))
        assertTrue(fittingController.onTouchEvent(2, 500f, 600f, 200f, 300f))
        assertTrue(fittingController.onTouchEvent(1, 500f, 600f, 200f, 300f))
        assertEquals(0, taps2)
        assertEquals(0, scroll2)
        assertTrue(origin2X != 40 || origin2Y != 120)
    }

    @Test
    fun `peek minimise presentation pill label and tap routing`() {
        // Minimise (Jordon 22 Dec 2026): no peek -> hidden; peek +
        // not minimised -> expanded card; peek + minimised -> pill.
        assertEquals(OverlayPeekPresentation.HIDDEN, resolvePeekPresentation(hasPeek = false, minimised = false))
        assertEquals(OverlayPeekPresentation.HIDDEN, resolvePeekPresentation(hasPeek = false, minimised = true))
        assertEquals(OverlayPeekPresentation.EXPANDED, resolvePeekPresentation(hasPeek = true, minimised = false))
        assertEquals(OverlayPeekPresentation.MINIMISED, resolvePeekPresentation(hasPeek = true, minimised = true))
        // Pill label: short titles pass through, long ones are capped.
        assertEquals("Ashe Lulu", peekPillLabel("Ashe Lulu"))
        assertEquals(18, peekPillLabel("A Very Long Comp Title Here").length)
        assertTrue(peekPillLabel("A Very Long Comp Title Here").endsWith("…"))
        // Tap routing (bauble flow, Jordon 23 Dec 2026 11:03): the
        // bauble tap runs the panel cycle alone — panel closed ->
        // open it; panel open -> collapse it. It no longer toggles
        // pill <-> peek (that was the 22 Dec 11:45 routing, which
        // his bauble-flow words supersede): minimising is the card's
        // own minus control, and the pill re-expands from a tap on
        // the pill itself (the service's "expand_peek" region), so
        // neither depends on this resolver any more.
        assertEquals(
            OverlayBubbleTapAction.OPEN_PANEL,
            resolveBaubleTapAction(isDrawerOpen = false)
        )
        assertEquals(
            OverlayBubbleTapAction.COLLAPSE_DRAWER,
            resolveBaubleTapAction(isDrawerOpen = true)
        )
    }

    @Test
    fun `bauble taps cycle bauble panel pinned view and collapse never invents a comp`() {
        // The full bauble cycle (Jordon 23 Dec 2026 11:03): bauble ->
        // (tap) panel -> (tap) collapsed pinned view -> (tap) panel
        // -> ... The panel state strictly alternates with each tap,
        // from either starting state, forever. What a collapse LANDS
        // ON is decided by the session pin alone (the peek
        // presentation): pinned -> the pinned comp's card (or its
        // minimised pill); unpinned -> HIDDEN, i.e. the bare bauble —
        // a collapse can never invent a comp or resurrect a
        // favourite.
        for (startOpen in listOf(false, true)) {
            var drawerOpen = startOpen
            repeat(12) {
                val wasOpen = drawerOpen
                val action = resolveBaubleTapAction(isDrawerOpen = drawerOpen)
                assertEquals(
                    if (wasOpen) OverlayBubbleTapAction.COLLAPSE_DRAWER
                    else OverlayBubbleTapAction.OPEN_PANEL,
                    action
                )
                drawerOpen = when (action) {
                    OverlayBubbleTapAction.OPEN_PANEL -> true
                    OverlayBubbleTapAction.COLLAPSE_DRAWER -> false
                }
                assertEquals(!wasOpen, drawerOpen)
            }
            // Even number of taps returns to the starting state.
            assertEquals(startOpen, drawerOpen)
        }
        // Collapse landing, pinned: card when not minimised, pill
        // when minimised — the pinned comp and only the pinned comp.
        assertEquals(
            OverlayPeekPresentation.EXPANDED,
            resolvePeekPresentation(hasPeek = true, minimised = false)
        )
        assertEquals(
            OverlayPeekPresentation.MINIMISED,
            resolvePeekPresentation(hasPeek = true, minimised = true)
        )
        // Collapse landing, unpinned: nothing but the bauble,
        // whatever the persisted minimise flag says.
        assertEquals(
            OverlayPeekPresentation.HIDDEN,
            resolvePeekPresentation(hasPeek = false, minimised = false)
        )
        assertEquals(
            OverlayPeekPresentation.HIDDEN,
            resolvePeekPresentation(hasPeek = false, minimised = true)
        )
    }

    @Test
    fun `pin set then collapse shows the pinned comp from every entry point`() {
        // PIN-COLLAPSE FIX (Jordon 23 Dec 2026 11:29, phone test of
        // v1.0.271): "Working nicely only thing is what i pin does
        // not show when bauble is collapsed." Two engine defects
        // caused it, and this test pins down the corrected contract
        // for EVERY way a pin can be set:
        //  (1) the panel had no pin action at all — a card tap only
        //      selected and the star only saved, so a comp chosen in
        //      the panel never reached the session pin. The panel's
        //      explicit pin toggle (resolveSessionPinToggle) now
        //      writes the same OverlayPinSession the app writes.
        //  (2) the bubble composition read the pin from the
        //      OverlayPinSession StateFlow, which Compose cannot
        //      observe, and the pin gate's only lever was window
        //      visibility (already VISIBLE in the bauble flow) — a
        //      pin set while the bauble sat collapsed changed no
        //      observed state and the peek never drew. The service
        //      now mirrors the pin into a Compose snapshot state the
        //      compositions read, and every collapse path re-syncs
        //      the gate against the live pin.
        // What is testable off-device is the decision chain every
        // entry point converges on: session pin -> pinned peek ->
        // gate outcome -> bauble-tap collapse -> collapse landing.
        fun comp(id: String) = MetaComp(
            id = id, environment = TftEnvironment.LIVE, title = id, tier = TierRank.S,
            playstyle = "Fast 8", avgPlacement = 4.0, top4Rate = 60.0, winRate = 15.0,
            pickRate = 3.0, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = emptyList(), coreUnits = listOf("Ashe"),
            hexPlacements = emptyList(), augmentPriorities = emptyList(),
            levelingGuide = "", notes = "", earlyUnits = emptyList(), earlyItemHolder = "")
        val all = listOf(comp("s1"), comp("s2"), comp("a1"))
        fun peekId(): String? =
            resolveSessionPinnedPeekComp(all, OverlayPinSession.pinnedCompId.value)?.id
        fun gate(isDrawerOpen: Boolean) = resolvePinGateAction(
            hasPinnedComp = peekId() != null,
            overlayOpenedByUser = true,
            panelOpenedByUser = isDrawerOpen,
            isDrawerOpen = isDrawerOpen
        )
        fun collapseLanding(minimised: Boolean): OverlayPeekPresentation {
            // A bauble tap on the open panel collapses it; the
            // landing is the peek presentation of the pinned comp.
            assertEquals(
                OverlayBubbleTapAction.COLLAPSE_DRAWER,
                resolveBaubleTapAction(isDrawerOpen = true)
            )
            return resolvePeekPresentation(hasPeek = peekId() != null, minimised = minimised)
        }

        OverlayPinSession.clear()

        // Entry point 1 — the app's Pin to Overlay, tapped while
        // the bauble sits collapsed on the home screen (his exact
        // screenshot: bare bauble, pin invisible). The pin write is
        // the whole entry point (MainViewModel.toggleOverlayPin
        // calls exactly this); afterwards the gate must be in the
        // pinned state and a collapse must land on the pinned card.
        OverlayPinSession.pin("a1")
        assertEquals("a1", peekId())
        assertEquals(PinGateAction.SHOW_BUBBLE, gate(isDrawerOpen = false))
        assertEquals(OverlayPeekPresentation.EXPANDED, collapseLanding(minimised = false))
        assertEquals(OverlayPeekPresentation.MINIMISED, collapseLanding(minimised = true))

        // Unpin from the app while collapsed: the peek goes away
        // and a collapse lands on the bare bauble again — the gate
        // keeps his bauble (SHOW_BAUBLE), never strands it.
        OverlayPinSession.unpin("a1")
        assertEquals(null, peekId())
        assertEquals(PinGateAction.SHOW_BAUBLE, gate(isDrawerOpen = false))
        assertEquals(OverlayPeekPresentation.HIDDEN, collapseLanding(minimised = false))

        // Entry point 2 — the panel's new pin toggle (card and
        // detail pane share it). Tapping pin on an unpinned comp
        // pins it; the toggle decision is the only writer.
        assertTrue(resolveSessionPinToggle(OverlayPinSession.pinnedCompId.value, "s2"))
        OverlayPinSession.pin("s2")
        assertEquals("s2", peekId())
        assertEquals(PinGateAction.SHOW_BUBBLE, gate(isDrawerOpen = false))
        assertEquals(OverlayPeekPresentation.EXPANDED, collapseLanding(minimised = false))
        // Tapping the toggle on the pinned comp itself unpins it.
        assertTrue(!resolveSessionPinToggle(OverlayPinSession.pinnedCompId.value, "s2"))
        OverlayPinSession.unpin("s2")
        assertEquals(null, peekId())
        assertEquals(OverlayPeekPresentation.HIDDEN, collapseLanding(minimised = false))
        // Toggling a DIFFERENT comp replaces the pin, never stacks.
        assertTrue(resolveSessionPinToggle(OverlayPinSession.pinnedCompId.value, "s1"))
        OverlayPinSession.pin("s1")
        assertTrue(resolveSessionPinToggle(OverlayPinSession.pinnedCompId.value, "a1"))
        OverlayPinSession.pin("a1")
        assertEquals("a1", peekId())
        OverlayPinSession.clear()

        // Entry point 3 — pin set WHILE THE PANEL IS OPEN (he pins
        // from the app, or from the panel toggle itself, mid-
        // browse): the pin wins the gate even with the drawer up,
        // and the collapse that follows lands on the pinned comp.
        OverlayPinSession.pin("s1")
        assertEquals(PinGateAction.SHOW_BUBBLE, gate(isDrawerOpen = true))
        assertEquals(OverlayPeekPresentation.EXPANDED, collapseLanding(minimised = false))
        assertEquals("s1", peekId())

        // A fresh process knows nothing: no pin, no peek, and with
        // no user-opened overlay the original gate hides everything.
        OverlayPinSession.clear()
        assertEquals(null, peekId())
        assertEquals(
            PinGateAction.HIDE_ALL,
            resolvePinGateAction(
                hasPinnedComp = false,
                overlayOpenedByUser = false,
                panelOpenedByUser = false,
                isDrawerOpen = false
            )
        )
    }

    @Test
    fun `bauble gesture separates drags from taps and keeps the drag position`() {
        // The bauble must be clickable AND movable (Jordon 23 Dec
        // 2026 11:03: "theres no bauble to click or move?"), and a
        // drag must never fire the tap that opens/collapses the
        // panel. Feed the real gesture controller raw event streams:
        // a press-release with no travel is a tap; a press, a long
        // move and a release is a drag — position updates flow, no
        // tap fires, and the dropped position is where the window
        // stays (the service persists it in savedBubblePosPx for the
        // session).
        var originX = 40
        var originY = 120
        var taps = 0
        var draggingNow = false
        var lastDragPos: Pair<Int, Int>? = null
        val bounds = OverlayWindowBounds(widthPx = 1080, heightPx = 2400, density = 3f)
        val controller = OverlayBaubleGestureController(
            touchSlopPx = 24,
            marginPx = 18,
            currentOriginProvider = { originX to originY },
            viewSizeProvider = { 174 to 174 },
            boundsProvider = { bounds },
            onPressedChanged = {},
            onDraggingChanged = { draggingNow = it },
            onPositionUpdated = { x, y ->
                originX = x
                originY = y
                lastDragPos = x to y
            },
            onTap = { taps++ }
        )
        // Plain tap: DOWN then UP at the same point.
        assertTrue(controller.onTouchEvent(0, 100f, 220f, 30f, 30f))
        assertTrue(controller.onTouchEvent(1, 100f, 220f, 30f, 30f))
        assertEquals(1, taps)
        assertEquals(40 to 120, originX to originY)
        // Wiggle inside the touch slop: still a tap, no drag.
        assertTrue(controller.onTouchEvent(0, 100f, 220f, 30f, 30f))
        assertTrue(controller.onTouchEvent(2, 112f, 228f, 42f, 38f))
        assertFalse(draggingNow)
        assertTrue(controller.onTouchEvent(1, 112f, 228f, 42f, 38f))
        assertEquals(2, taps)
        assertEquals(40 to 120, originX to originY)
        // Real drag: DOWN, MOVE far past the slop, UP. The window
        // follows the finger and NO tap fires on release.
        assertTrue(controller.onTouchEvent(0, 100f, 220f, 30f, 30f))
        assertTrue(controller.onTouchEvent(2, 400f, 520f, 30f, 30f))
        assertTrue(draggingNow)
        assertEquals(340 to 420, originX to originY)
        assertTrue(controller.onTouchEvent(1, 400f, 520f, 30f, 30f))
        assertEquals(2, taps)
        assertEquals(340 to 420, lastDragPos)
        // The dropped position is the origin the next gesture
        // starts from — the bauble stays where he left it.
        assertTrue(controller.onTouchEvent(0, 400f, 520f, 30f, 30f))
        assertTrue(controller.onTouchEvent(1, 400f, 520f, 30f, 30f))
        assertEquals(3, taps)
        assertEquals(340 to 420, originX to originY)
        // A drag past the screen edge clamps inside the safe area
        // instead of stranding the bauble off screen.
        assertTrue(controller.onTouchEvent(0, 400f, 520f, 30f, 30f))
        assertTrue(controller.onTouchEvent(2, 5000f, 520f, 30f, 30f))
        assertTrue(controller.onTouchEvent(1, 5000f, 520f, 30f, 30f))
        assertEquals(3, taps)
        assertTrue(originX + 174 <= 1080 - 18)
    }

    @Test
    fun `drawer opens only via the peek card explicit expand control`() {
        // The card's expand chip is live only while it is actually
        // on screen: the expanded peek card. Never from the
        // minimised pill, never while the drawer is already open.
        // (Since the bauble flow, v1.0.271, the bauble tap opens the
        // panel too — that path is resolveBaubleTapAction's, tested
        // above; this resolver governs the card chip alone.)
        assertTrue(
            com.example.overlay.resolvePeekExpandControlAction(
                isDrawerOpen = false, hasPeekComp = true, peekMinimised = false
            )
        )
        assertFalse(
            com.example.overlay.resolvePeekExpandControlAction(
                isDrawerOpen = false, hasPeekComp = true, peekMinimised = true
            )
        )
        assertFalse(
            com.example.overlay.resolvePeekExpandControlAction(
                isDrawerOpen = true, hasPeekComp = true, peekMinimised = false
            )
        )
        assertFalse(
            com.example.overlay.resolvePeekExpandControlAction(
                isDrawerOpen = true, hasPeekComp = false, peekMinimised = false
            )
        )
    }

    @Test
    fun `no peek comp the bauble itself is the working open control`() {
        // Dead-tap regression, second form (Jordon 22 Dec 15:06
        // "overlay wont open", then 23 Dec 11:03 "theres no bauble
        // to click or move?"): with nothing pinned there is no peek
        // card and no Open chip, so the open control has to be the
        // bauble itself. Under the bauble flow a bauble tap with the
        // panel closed opens it — no comp required — and the gate
        // shows the bare bauble for him to tap (SHOW_BAUBLE) instead
        // of hiding the window the control lives in.
        assertEquals(
            OverlayBubbleTapAction.OPEN_PANEL,
            resolveBaubleTapAction(isDrawerOpen = false)
        )
        assertEquals(
            PinGateAction.SHOW_BAUBLE,
            resolvePinGateAction(
                hasPinnedComp = false,
                overlayOpenedByUser = true,
                panelOpenedByUser = false,
                isDrawerOpen = false
            )
        )
        // The card chip's resolver is untouched by the flow change:
        // it still answers for the card's own states, and the
        // no-comp branch it used to carry for the removed Open pill
        // is simply unreachable now.
        assertTrue(
            com.example.overlay.resolvePeekExpandControlAction(
                isDrawerOpen = false, hasPeekComp = true, peekMinimised = false
            )
        )
        assertFalse(
            com.example.overlay.resolvePeekExpandControlAction(
                isDrawerOpen = false, hasPeekComp = true, peekMinimised = true
            )
        )
    }

    @Test
    fun `peek and stage coach lock lines use real unlock data`() {
        val comp = MetaComp(
            id = "ashe-lulu", environment = TftEnvironment.LIVE, title = "Ashe Lulu",
            tier = TierRank.S, playstyle = "2-Cost Reroll", avgPlacement = 4.01,
            top4Rate = 60.9, winRate = 11.8, pickRate = 3.52, trendDelta = "",
            isTrending = false, patchTag = "19.2", carryName = "Ashe",
            traits = listOf("3 Beach Pop"), coreUnits = listOf("Taric", "Annie", "Ashe", "Lulu"),
            hexPlacements = listOf(
                HexUnitPlacement("Taric", 0, 2, 1, listOf("Gargoyle Stoneplate")),
                HexUnitPlacement("Ashe", 3, 0, 2, listOf("Deathblade"), isCarry = true),
                HexUnitPlacement("Lulu", 3, 1, 2)
            ),
            augmentPriorities = listOf("Trade Sector"), levelingGuide = "", notes = "",
            levelGuideStages = listOf(
                com.example.data.model.LevelTransitionStage(
                    levelLabel = "Level 4–5 • Early", stageTiming = "Stage 2-1 → 2-6",
                    units = listOf("Annie", "Ashe", "Lulu"), actionTip = ""
                )
            ),
            earlyUnits = listOf("Annie", "Ashe"), earlyItemHolder = "Annie")
        val asheLocked = listOf(UnlockInfo("Ashe", "Field a Beach Pop champion with 2 items.", null))
        val taricLocked = listOf(UnlockInfo("Taric", "Some other quest.", 5))
        // No locks -> no lines at all.
        assertEquals(null, overlayPeekLockLine(comp, emptyList()))
        assertEquals(null, overlayStageLockLine(comp, emptyList()))
        // Ashe is in the first stage plan and locked: both lines name
        // the opener (Annie, the early item holder) as the holder.
        assertEquals(
            "🔓 Ashe locked — hold items on Annie until it unlocks",
            overlayPeekLockLine(comp, asheLocked)
        )
        assertEquals(
            "🔓 Level 4–5 • Early: Ashe is locked — hold its items on Annie until it unlocks.",
            overlayStageLockLine(comp, asheLocked)
        )
        // Taric is locked but not in the stage plan: the peek falls
        // back to naming locked units, and the stage coach stays silent.
        assertEquals("🔓 Locked: Taric", overlayPeekLockLine(comp, taricLocked))
        assertEquals(null, overlayStageLockLine(comp, taricLocked))
    }

    @Test
    fun `conditional logic covers emblem artifact opener augment without win rates`() {
        val comp = MetaComp(
            id = "c", environment = TftEnvironment.LIVE, title = "Ashe Lulu", tier = TierRank.S,
            playstyle = "2-Cost Reroll", avgPlacement = 4.01, top4Rate = 60.9, winRate = 11.8,
            pickRate = 3.52, trendDelta = "", isTrending = false, patchTag = "19.2",
            carryName = "Ashe", traits = listOf("3 Beach Pop", "2 Arcanist"),
            coreUnits = listOf("Taric", "Ashe"),
            hexPlacements = listOf(
                HexUnitPlacement("Taric", 0, 2, 1, listOf("Fishbones")),
                HexUnitPlacement("Ashe", 3, 0, 2, listOf("Deathblade", "Last Whisper"), isCarry = true)
            ),
            augmentPriorities = listOf("Trade Sector", "Prismatic Ticket"),
            levelingGuide = "", notes = "",
            earlyUnits = listOf("Annie", "Ashe"), earlyItemHolder = "Annie")
        val lines = conditionalLogicLines(
            comp = comp,
            unitTraits = { name -> if (name == "Ashe") listOf("Beach Pop") else listOf("Juggernaut") },
            isArtifact = { it == "Fishbones" }
        )
        val text = lines.joinToString("\n") { it.first + ": " + it.second }
        assertTrue(text.contains("If you get a Beach Pop emblem: Put it on Taric"))
        assertTrue(text.contains("from 3 to 4"))
        assertTrue(text.contains("If an artifact choice offers Fishbones"))
        assertTrue(text.contains("If your opener is Annie, Ashe"))
        assertTrue(text.contains("hold Deathblade and Last Whisper on Annie"))
        assertTrue(text.contains("If offered Trade Sector, Prismatic Ticket"))
        assertTrue(text.contains("No augment win-rates"))
        assertFalse(text.contains("win rate of"))
    }
}
