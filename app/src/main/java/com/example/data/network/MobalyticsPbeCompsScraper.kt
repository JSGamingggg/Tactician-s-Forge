package com.example.data.network

import com.example.data.model.HexUnitPlacement
import com.example.data.model.LevelTransitionStage
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.formatChampionDisplayName
import com.example.ui.components.formatRiotAssetLabel
import okhttp3.CacheControl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class MobalyticsCompsFetchResult(
    val pbeComps: List<MetaComp>,
    val detectedPbeSet: Int? = null,
    val fetchedFromNetwork: Boolean = false
)

/**
 * Dedicated scraper for Mobalytics PBE TFT composition guides:
 * - https://mobalytics.gg/tft/pbe/team-comps
 * - https://mobalytics.gg/tft/pbe
 * - https://mobalytics.gg/tft/pbe-comps
 *
 * Extracts curated PBE comp guides from Apollo SSR hydration (`window.__APOLLO_STATE__`),
 * `__PRELOADED_STATE__`, Next.js `__NEXT_DATA__`, inline JSON payloads, and HTML comp cards.
 * Strictly tagged for PBE (`TftEnvironment.PBE`, `mobalytics.gg`) and never mixes into LIVE.
 */
class MobalyticsPbeCompsScraper(
    private val urlFetcher: (String) -> String? = { url -> defaultFetchUrl(url) }
) {
    fun fetchPbeComps(
        pbePatchVersion: String = "19.2-PBE",
        defaultPbeSetNumber: Int = 19
    ): MobalyticsCompsFetchResult {
        for (url in PBE_GUIDE_URLS) {
            val html = runCatching { urlFetcher(url) }.getOrNull() ?: continue
            val parsed = parseMobalyticsPbeDocument(
                html = html,
                pageUrl = url,
                pbePatchVersion = pbePatchVersion,
                defaultPbeSetNumber = defaultPbeSetNumber
            )
            if (parsed.pbeComps.isNotEmpty()) {
                return parsed
            }
        }
        return MobalyticsCompsFetchResult(
            pbeComps = emptyList(),
            detectedPbeSet = null,
            fetchedFromNetwork = false
        )
    }

    internal fun parseMobalyticsPbeDocument(
        html: String,
        pageUrl: String = MOBALYTICS_PBE_COMPS_URL,
        pbePatchVersion: String = "19.2-PBE",
        defaultPbeSetNumber: Int = 19
    ): MobalyticsCompsFetchResult {
        val detectedSet = detectSetNumber(html) ?: defaultPbeSetNumber
        val setLabel = if (detectedSet == 19) TftEnvironment.PBE.setName else "Set $detectedSet (PBE)"

        val comps = mutableListOf<MetaComp>()

        // 1. Apollo SSR / Preloaded state / __NEXT_DATA__ JSON extraction
        val jsonCandidates = extractEmbeddedJsonCandidates(html)
        for (jsonRaw in jsonCandidates) {
            val root = runCatching { JSONObject(jsonRaw) }.getOrNull() ?: continue
            collectCompsFromJsonObject(
                node = root,
                pageUrl = pageUrl,
                pbePatchVersion = pbePatchVersion,
                setLabel = setLabel,
                out = comps,
                depth = 0
            )
        }

        // 2. HTML comp guide card fallback when SSR renders cards directly in DOM
        if (comps.isEmpty()) {
            comps.addAll(parseHtmlCompCards(html, pageUrl, pbePatchVersion, setLabel))
        }

        val deduplicated = TftNinjaCompsScraper.sortCompsTierSDown(
            comps.distinctBy { it.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
        )

        return MobalyticsCompsFetchResult(
            pbeComps = deduplicated,
            detectedPbeSet = detectedSet,
            fetchedFromNetwork = deduplicated.isNotEmpty()
        )
    }

    private fun extractEmbeddedJsonCandidates(html: String): List<String> {
        val candidates = mutableListOf<String>()
        NEXT_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { candidates.add(it.trim()) }
        APOLLO_STATE_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { candidates.add(it.trim()) }
        PRELOADED_STATE_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { candidates.add(it.trim()) }
        for (match in JSON_SCRIPT_REGEX.findAll(html)) {
            val body = match.groupValues[1].trim()
            if (body.startsWith("{") && (body.contains("comp", true) || body.contains("champion", true) || body.contains("units", true))) {
                candidates.add(body)
            }
        }
        return candidates
    }

    private fun collectCompsFromJsonObject(
        node: JSONObject,
        pageUrl: String,
        pbePatchVersion: String,
        setLabel: String,
        out: MutableList<MetaComp>,
        depth: Int
    ) {
        if (depth > 8 || out.size >= 40) return

        // Try interpreting this object itself as a Mobalytics comp guide node
        buildCompFromJsonNode(node, pageUrl, pbePatchVersion, setLabel)?.let { comp ->
            out.add(comp)
            return
        }

        val keys = node.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = node.opt(key)
            when (value) {
                is JSONObject -> collectCompsFromJsonObject(value, pageUrl, pbePatchVersion, setLabel, out, depth + 1)
                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        val elem = value.optJSONObject(i) ?: continue
                        collectCompsFromJsonObject(elem, pageUrl, pbePatchVersion, setLabel, out, depth + 1)
                    }
                }
            }
        }
    }

    private fun buildCompFromJsonNode(
        obj: JSONObject,
        pageUrl: String,
        pbePatchVersion: String,
        setLabel: String
    ): MetaComp? {
        val title = obj.optString("title")
            .ifBlank { obj.optString("name") }
            .ifBlank { obj.optString("compTitle") }
            .trim()
        if (title.length !in 3..72) return null

        val unitsArr = obj.optJSONArray("champions")
            ?: obj.optJSONArray("units")
            ?: obj.optJSONArray("board")
            ?: obj.optJSONArray("finalBoard")
            ?: obj.optJSONArray("coreUnits")
            ?: return null
        if (unitsArr.length() < 3) return null

        val placements = mutableListOf<HexUnitPlacement>()
        val usedCoords = HashSet<Pair<Int, Int>>()
        val coreUnits = mutableListOf<String>()

        for (i in 0 until unitsArr.length()) {
            when (val elem = unitsArr.opt(i)) {
                is String -> {
                    val name = formatChampionDisplayName(elem)
                    if (name.isBlank() || TftAssetIconResolver.isKnownNonChampionAsset(name, TftEnvironment.PBE)) continue
                    coreUnits.add(name)
                    val (r, c) = nextOpenHex(i, preferBack = false, usedCoords = usedCoords)
                    placements.add(
                        HexUnitPlacement(
                            unitName = name,
                            row = r,
                            col = c,
                            cost = (TftAssetIconResolver.getChampionCost(name, TftEnvironment.PBE) ?: 3).coerceIn(1, 7),
                            isCarry = i == 0,
                            stars = 2
                        )
                    )
                }
                is JSONObject -> {
                    val rawUnit = elem.optString("championSlug")
                        .ifBlank { elem.optString("slug") }
                        .ifBlank { elem.optString("characterId") }
                        .ifBlank { elem.optString("apiName") }
                        .ifBlank { elem.optString("name") }
                        .ifBlank { elem.optString("unit") }
                    val name = formatChampionDisplayName(rawUnit)
                    if (name.isBlank() || TftAssetIconResolver.isKnownNonChampionAsset(name, TftEnvironment.PBE)) continue
                    coreUnits.add(name)

                    val items = extractUnitItems(elem)
                    val stars = elem.optInt("stars", elem.optInt("starLevel", 2)).coerceIn(1, 3)
                    val cost = elem.optInt("cost", TftAssetIconResolver.getChampionCost(name, TftEnvironment.PBE) ?: 3).coerceIn(1, 7)
                    val explicitRow = elem.optInt("row", elem.optInt("y", -1))
                    val explicitCol = elem.optInt("col", elem.optInt("x", -1))
                    val (r, c) = if (explicitRow in 0..3 && explicitCol in 0..6) {
                        usedCoords.add(explicitRow to explicitCol)
                        explicitRow to explicitCol
                    } else {
                        nextOpenHex(i, preferBack = items.isNotEmpty() && cost >= 3, usedCoords = usedCoords)
                    }
                    placements.add(
                        HexUnitPlacement(
                            unitName = name,
                            row = r,
                            col = c,
                            cost = cost,
                            items = items,
                            isCarry = elem.optBoolean("isCarry", false) || items.isNotEmpty() || i == 0,
                            stars = stars
                        )
                    )
                }
            }
        }

        val distinctUnits = coreUnits.distinct()
        if (distinctUnits.size < 3) return null

        val tier = parseTier(obj.optString("tier").ifBlank { obj.optString("rank") }) ?: TierRank.A
        val playstyle = obj.optString("playstyle")
            .ifBlank { obj.optString("difficulty") }
            .ifBlank { inferPlaystyleFromBoard(placements) }
        val carryName = placements.firstOrNull { it.isCarry }?.unitName ?: distinctUnits.first()
        val traits = extractTraits(obj, distinctUnits)
        val augments = extractAugments(obj)
        val slug = obj.optString("slug").ifBlank { title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-') }
        val guideUrl = obj.optString("url").takeIf { it.startsWith("https://mobalytics.gg", true) }
            ?: if (slug.isNotBlank()) "https://mobalytics.gg/tft/pbe/team-comps/$slug" else pageUrl
        val notes = obj.optString("description")
            .ifBlank { obj.optString("tips") }
            .ifBlank { obj.optString("summary") }
            .trim()
            .take(280)
            .ifBlank { "Curated Mobalytics PBE guide for $title." }
        val levelingGuide = obj.optString("leveling")
            .ifBlank { obj.optString("tempo") }
            .ifBlank { "$playstyle • Follow Mobalytics PBE transition stages." }
        val stages = extractLevelStages(obj, distinctUnits, playstyle)

        val defaultAvg = when (tier) {
            TierRank.S -> 4.05
            TierRank.A -> 4.32
            TierRank.B -> 4.58
            TierRank.C -> 4.82
            TierRank.X -> 4.45
        }
        val defaultTop4 = when (tier) {
            TierRank.S -> 56.5
            TierRank.A -> 52.0
            TierRank.B -> 48.0
            TierRank.C -> 44.0
            TierRank.X -> 50.0
        }

        return MetaComp(
            id = "mobalytics_pbe_${slug.replace('-', '_').take(44)}",
            environment = TftEnvironment.PBE,
            title = title,
            tier = tier,
            playstyle = playstyle,
            avgPlacement = obj.optDouble("avgPlacement", defaultAvg).takeIf { it in 1.0..8.0 } ?: defaultAvg,
            top4Rate = obj.optDouble("top4Rate", defaultTop4).takeIf { it in 10.0..95.0 } ?: defaultTop4,
            winRate = obj.optDouble("winRate", if (tier == TierRank.S) 16.5 else 12.5).takeIf { it in 1.0..60.0 } ?: 13.0,
            pickRate = obj.optDouble("pickRate", 1.0).takeIf { it in 0.05..40.0 } ?: 1.0,
            trendDelta = "Mobalytics PBE",
            isTrending = tier == TierRank.S,
            patchTag = pbePatchVersion,
            carryName = carryName,
            traits = traits,
            coreUnits = distinctUnits.take(10),
            hexPlacements = placements.take(10),
            augmentPriorities = augments,
            levelingGuide = levelingGuide,
            notes = notes,
            setName = setLabel,
            sourceUrl = guideUrl,
            teamPlannerCode = obj.optString("teamCode").ifBlank { obj.optString("plannerCode") },
            levelGuideStages = stages
        )
    }

    private fun parseHtmlCompCards(
        html: String,
        pageUrl: String,
        pbePatchVersion: String,
        setLabel: String
    ): List<MetaComp> {
        val out = mutableListOf<MetaComp>()
        for (match in COMP_LINK_REGEX.findAll(html)) {
            val href = match.groupValues[1].trim()
            val windowEnd = (match.range.last + 1800).coerceAtMost(html.length)
            val block = html.substring(match.range.first, windowEnd)
            val title = HEADING_OR_TITLE_REGEX.find(block)?.groupValues?.getOrNull(1)?.let(::stripTags)?.trim()
                ?.takeIf { it.length in 3..64 }
                ?: continue

            val units = UNIT_IMG_ALT_REGEX.findAll(block)
                .mapNotNull { m ->
                    val raw = m.groupValues[1].trim()
                    val formatted = formatChampionDisplayName(raw)
                    formatted.takeIf { it.length in 2..22 && !TftAssetIconResolver.isKnownNonChampionAsset(it, TftEnvironment.PBE) }
                }
                .distinct()
                .take(9)
                .toList()
            if (units.size < 3) continue

            val tier = TIER_BADGE_REGEX.find(block)?.groupValues?.getOrNull(1)?.let(::parseTier) ?: TierRank.A
            val usedCoords = HashSet<Pair<Int, Int>>()
            val placements = units.mapIndexed { idx, unit ->
                val cost = (TftAssetIconResolver.getChampionCost(unit, TftEnvironment.PBE) ?: 3).coerceIn(1, 7)
                val (r, c) = nextOpenHex(idx, preferBack = cost >= 4, usedCoords = usedCoords)
                HexUnitPlacement(
                    unitName = unit,
                    row = r,
                    col = c,
                    cost = cost,
                    isCarry = idx == 0,
                    stars = 2
                )
            }
            val fullUrl = if (href.startsWith("http", true)) href else "https://mobalytics.gg/${href.trimStart('/')}"
            val slug = title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40)

            out.add(
                MetaComp(
                    id = "mobalytics_pbe_$slug",
                    environment = TftEnvironment.PBE,
                    title = title,
                    tier = tier,
                    playstyle = inferPlaystyleFromBoard(placements),
                    avgPlacement = if (tier == TierRank.S) 4.05 else 4.32,
                    top4Rate = if (tier == TierRank.S) 56.5 else 52.0,
                    winRate = if (tier == TierRank.S) 16.5 else 12.5,
                    pickRate = 1.0,
                    trendDelta = "Mobalytics PBE",
                    isTrending = tier == TierRank.S,
                    patchTag = pbePatchVersion,
                    carryName = units.first(),
                    traits = extractTraits(JSONObject(), units),
                    coreUnits = units,
                    hexPlacements = placements,
                    augmentPriorities = emptyList(),
                    levelingGuide = "Mobalytics PBE curated guide.",
                    notes = "Curated PBE composition guide from Mobalytics.",
                    setName = setLabel,
                    sourceUrl = fullUrl
                )
            )
            if (out.size >= 24) break
        }
        return out
    }

    private fun extractUnitItems(elem: JSONObject): List<String> {
        val arr = elem.optJSONArray("items") ?: elem.optJSONArray("recommendedItems") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val raw = when (val item = arr.opt(i)) {
                is String -> item
                is JSONObject -> item.optString("name").ifBlank { item.optString("slug") }
                else -> ""
            }
            val formatted = formatRiotAssetLabel(raw)
            if (formatted.isNotBlank()) out.add(formatted)
        }
        return out.distinct().take(3)
    }

    private fun extractTraits(obj: JSONObject, units: List<String>): List<String> {
        val arr = obj.optJSONArray("traits") ?: obj.optJSONArray("synergies")
        if (arr != null && arr.length() > 0) {
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val raw = when (val item = arr.opt(i)) {
                    is String -> item
                    is JSONObject -> item.optString("name").ifBlank { item.optString("slug") }
                    else -> ""
                }
                val formatted = formatRiotAssetLabel(raw)
                if (formatted.isNotBlank()) list.add(formatted)
            }
            if (list.isNotEmpty()) return list.distinct().take(5)
        }
        val counts = LinkedHashMap<String, Int>()
        units.forEach { u ->
            TftAssetIconResolver.getChampionTraits(u, TftEnvironment.PBE).forEach { t ->
                counts[t] = (counts[t] ?: 0) + 1
            }
        }
        return counts.entries.sortedByDescending { it.value }.map { it.key }.take(4)
    }

    private fun extractAugments(obj: JSONObject): List<String> {
        val arr = obj.optJSONArray("augments") ?: obj.optJSONArray("recommendedAugments") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val raw = when (val item = arr.opt(i)) {
                is String -> item
                is JSONObject -> item.optString("name").ifBlank { item.optString("slug") }
                else -> ""
            }
            val formatted = formatRiotAssetLabel(raw)
            if (formatted.isNotBlank()) out.add(formatted)
        }
        return out.distinct().take(6)
    }

    private fun extractLevelStages(
        obj: JSONObject,
        units: List<String>,
        playstyle: String
    ): List<LevelTransitionStage> {
        val stagesArr = obj.optJSONArray("stages") ?: obj.optJSONArray("boards") ?: obj.optJSONArray("earlyBoards")
        val stages = mutableListOf<LevelTransitionStage>()
        if (stagesArr != null) {
            for (i in 0 until stagesArr.length()) {
                val st = stagesArr.optJSONObject(i) ?: continue
                val label = st.optString("title").ifBlank { st.optString("label") }.ifBlank { "Stage ${i + 2}" }
                val timing = st.optString("timing").ifBlank { st.optString("stage") }.ifBlank { "Level ${i + 5}" }
                val uArr = st.optJSONArray("units") ?: st.optJSONArray("champions")
                val stageUnits = mutableListOf<String>()
                if (uArr != null) {
                    for (j in 0 until uArr.length()) {
                        val raw = when (val u = uArr.opt(j)) {
                            is String -> u
                            is JSONObject -> u.optString("name").ifBlank { u.optString("slug") }
                            else -> ""
                        }
                        val formatted = formatChampionDisplayName(raw)
                        if (formatted.isNotBlank()) stageUnits.add(formatted)
                    }
                }
                if (stageUnits.isNotEmpty()) {
                    stages.add(
                        LevelTransitionStage(
                            levelLabel = label,
                            stageTiming = timing,
                            units = stageUnits.distinct(),
                            actionTip = st.optString("tip").ifBlank { st.optString("description") }
                        )
                    )
                }
            }
        }
        if (stages.isEmpty() && units.size >= 4) {
            stages.add(
                LevelTransitionStage(
                    levelLabel = "PBE Final Board",
                    stageTiming = playstyle,
                    units = units.take(8),
                    actionTip = "Mobalytics curated PBE positioning and itemization."
                )
            )
        }
        return stages
    }

    private fun nextOpenHex(idx: Int, preferBack: Boolean, usedCoords: HashSet<Pair<Int, Int>>): Pair<Int, Int> {
        var r = if (preferBack) 3 else if (idx < 4) 0 else 3
        var c = (idx * 2) % 7
        while (!usedCoords.add(r to c)) {
            c = (c + 1) % 7
            if (c == 0) r = (r + 1) % 4
        }
        return r to c
    }

    private fun inferPlaystyleFromBoard(placements: List<HexUnitPlacement>): String {
        val threeStar = placements.firstOrNull { it.stars >= 3 }
        return when {
            threeStar != null && threeStar.cost <= 2 -> "Slow Roll (Lvl 6)"
            threeStar != null && threeStar.cost == 3 -> "Slow Roll (Lvl 7)"
            placements.count { it.cost >= 5 } >= 3 -> "Fast 9"
            else -> "Fast 8"
        }
    }

    private fun parseTier(raw: String?): TierRank? = when (raw?.trim()?.uppercase(Locale.US)) {
        "S", "S+", "S-" -> TierRank.S
        "A", "A+", "A-" -> TierRank.A
        "B", "B+", "B-" -> TierRank.B
        "C", "D" -> TierRank.C
        else -> null
    }

    private fun detectSetNumber(raw: String): Int? {
        val match = SET_REGEX.find(raw) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 10..30 }
    }

    private fun stripTags(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()

    companion object {
        const val MOBALYTICS_PBE_COMPS_URL = "https://mobalytics.gg/tft/pbe/team-comps"

        private val PBE_GUIDE_URLS = listOf(
            MOBALYTICS_PBE_COMPS_URL,
            "https://mobalytics.gg/tft/pbe",
            "https://mobalytics.gg/tft/pbe-comps"
        )

        private val SET_REGEX = Regex("""(?:Set\s*|set-)(\d{2})""", RegexOption.IGNORE_CASE)
        private val NEXT_DATA_REGEX = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val APOLLO_STATE_REGEX = Regex(
            """window\.__APOLLO_STATE__\s*=\s*(\{.*?\})\s*;?\s*</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val PRELOADED_STATE_REGEX = Regex(
            """window\.__PRELOADED_STATE__\s*=\s*(\{.*?\})\s*;?\s*</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val JSON_SCRIPT_REGEX = Regex(
            """<script[^>]*type=["']application/json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val COMP_LINK_REGEX = Regex(
            """href=["']((?:https://mobalytics\.gg)?/tft/(?:pbe/)?(?:team-comps|comps-guide)/[^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val HEADING_OR_TITLE_REGEX = Regex(
            """<(?:h[234]|div[^>]*class=["'][^"']*title[^"']*["'])[^>]*>(.*?)</(?:h[234]|div)>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val UNIT_IMG_ALT_REGEX = Regex(
            """<img[^>]*alt=["']([A-Za-z][A-Za-z' .\-]{1,24})["'][^>]*>""",
            RegexOption.IGNORE_CASE
        )
        private val TIER_BADGE_REGEX = Regex(
            """>\s*([SABC][+-]?)\s*(?:Tier)?\s*<""",
            RegexOption.IGNORE_CASE
        )

        private fun defaultFetchUrl(url: String): String? {
            return try {
                val request = Request.Builder()
                    .url(url)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                    .header("Origin", "https://mobalytics.gg")
                    .header("Referer", "https://mobalytics.gg/tft/pbe")
                    .build()
                RiotApiClientFactory.publicOkHttp.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    resp.body?.string()?.takeIf { it.isNotBlank() }
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
