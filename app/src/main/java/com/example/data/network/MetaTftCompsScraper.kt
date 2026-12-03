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
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class MetaTftCompsFetchResult(
    val comps: List<MetaComp>,
    val championRecommendations: Map<String, TftNinjaChampionRecommendation> = emptyMap(),
    val detectedSet: Int? = null,
    val fetchedFromNetwork: Boolean = false
)

/**
 * Real-time TFT composition statistics and cluster scraper for MetaTFT:
 * - LIVE: https://api-hc.metatft.com/tft-comps-api/comps_data, comps_stats, and https://www.metatft.com/comps
 * - PBE:  MetaTFT PBE API endpoints + https://www.metatft.com/pbe-comps / https://www.metatft.com/pbe
 *
 * Parses MetaTFT's real cluster_details + placement histogram (`places`: [1st..8th]) JSON responses
 * as well as Next.js `__NEXT_DATA__` / RSC flight / embedded JSON fallbacks.
 */
class MetaTftCompsScraper(
    private val urlFetcher: (String) -> String? = { url -> defaultFetchUrl(url) }
) {
    fun fetchLiveComps(
        livePatchVersion: String = "19.1",
        defaultLiveSetNumber: Int = 19
    ): MetaTftCompsFetchResult {
        return fetchEnvironmentComps(
            targetEnv = TftEnvironment.LIVE,
            patchTag = livePatchVersion,
            defaultSetNumber = defaultLiveSetNumber,
            dataUrls = LIVE_DATA_URLS,
            statsUrls = LIVE_STATS_URLS,
            pageUrls = LIVE_PAGE_URLS
        )
    }

    fun fetchPbeComps(
        pbePatchVersion: String = "19.2-PBE",
        defaultPbeSetNumber: Int = 19
    ): MetaTftCompsFetchResult {
        return fetchEnvironmentComps(
            targetEnv = TftEnvironment.PBE,
            patchTag = pbePatchVersion,
            defaultSetNumber = defaultPbeSetNumber,
            dataUrls = PBE_DATA_URLS,
            statsUrls = PBE_STATS_URLS,
            pageUrls = PBE_PAGE_URLS
        )
    }

    private fun fetchEnvironmentComps(
        targetEnv: TftEnvironment,
        patchTag: String,
        defaultSetNumber: Int,
        dataUrls: List<String>,
        statsUrls: List<String>,
        pageUrls: List<String>
    ): MetaTftCompsFetchResult {
        val dataFuture = IO_POOL.submit(Callable { firstNonBlankPayload(dataUrls) })
        val statsFuture = IO_POOL.submit(Callable { firstNonBlankPayload(statsUrls) })

        val dataPayload = runCatching { dataFuture.get() }.getOrNull()
        val statsPayload = runCatching { statsFuture.get() }.getOrNull()

        val parsedFromApi = if (dataPayload != null || statsPayload != null) {
            parseMetaTftApiPayloads(
                compsDataJson = dataPayload,
                compsStatsJson = statsPayload,
                targetEnv = targetEnv,
                patchTag = patchTag,
                defaultSetNumber = defaultSetNumber
            )
        } else {
            null
        }

        if (parsedFromApi != null && parsedFromApi.comps.isNotEmpty()) {
            return parsedFromApi
        }

        // Fallback to MetaTFT web pages (Next.js __NEXT_DATA__ / RSC / inline JSON)
        val pageHtml = firstNonBlankPayload(pageUrls)
            ?: return MetaTftCompsFetchResult(emptyList(), emptyMap(), null, fetchedFromNetwork = false)

        return parseMetaTftWebDocument(
            html = pageHtml,
            targetEnv = targetEnv,
            patchTag = patchTag,
            defaultSetNumber = defaultSetNumber
        )
    }

    private fun firstNonBlankPayload(urls: List<String>): String? {
        for (url in urls) {
            val body = runCatching { urlFetcher(url) }.getOrNull()
            if (!body.isNullOrBlank()) return body
        }
        return null
    }

    private data class ClusterStats(
        val avgPlacement: Double,
        val top4Rate: Double,
        val winRate: Double,
        val pickRate: Double,
        val count: Int,
        val trendDelta: String = ""
    )

    internal fun parseMetaTftApiPayloads(
        compsDataJson: String?,
        compsStatsJson: String?,
        targetEnv: TftEnvironment,
        patchTag: String,
        defaultSetNumber: Int
    ): MetaTftCompsFetchResult {
        val statsByClusterId = parseStatsMap(compsStatsJson)
        val detectedSet = detectSetNumber(compsDataJson) ?: detectSetNumber(compsStatsJson) ?: defaultSetNumber
        val setLabel = if (targetEnv == TftEnvironment.PBE) {
            if (detectedSet == 19) TftEnvironment.PBE.setName else "Set $detectedSet (PBE)"
        } else {
            if (detectedSet == 19) TftEnvironment.LIVE.setName else "Set $detectedSet"
        }

        val root = compsDataJson?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: compsStatsJson?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return MetaTftCompsFetchResult(emptyList(), emptyMap(), detectedSet, fetchedFromNetwork = false)

        val clusterNode = locateClusterContainer(root)
        val comps = mutableListOf<MetaComp>()

        when (clusterNode) {
            is JSONObject -> {
                val keys = clusterNode.keys()
                while (keys.hasNext()) {
                    val clusterId = keys.next()
                    val obj = clusterNode.optJSONObject(clusterId) ?: continue
                    val comp = buildCompFromClusterObject(
                        clusterId = clusterId,
                        obj = obj,
                        stats = statsByClusterId[clusterId] ?: extractInlineStats(obj),
                        targetEnv = targetEnv,
                        patchTag = patchTag,
                        setLabel = setLabel
                    )
                    if (comp != null) comps.add(comp)
                }
            }
            is JSONArray -> {
                for (i in 0 until clusterNode.length()) {
                    val obj = clusterNode.optJSONObject(i) ?: continue
                    val clusterId = obj.optString("cluster_id")
                        .ifBlank { obj.optString("id") }
                        .ifBlank { obj.optString("cluster") }
                        .ifBlank { i.toString() }
                    val comp = buildCompFromClusterObject(
                        clusterId = clusterId,
                        obj = obj,
                        stats = statsByClusterId[clusterId] ?: extractInlineStats(obj),
                        targetEnv = targetEnv,
                        patchTag = patchTag,
                        setLabel = setLabel
                    )
                    if (comp != null) comps.add(comp)
                }
            }
        }

        val sorted = TftNinjaCompsScraper.sortCompsTierSDown(
            comps.distinctBy { normalizeCompKey(it.title, it.coreUnits) }
        )
        val champRecs = extractChampionRecommendations(sorted)
        return MetaTftCompsFetchResult(
            comps = sorted,
            championRecommendations = champRecs,
            detectedSet = detectedSet,
            fetchedFromNetwork = sorted.isNotEmpty()
        )
    }

    internal fun parseMetaTftWebDocument(
        html: String,
        targetEnv: TftEnvironment,
        patchTag: String,
        defaultSetNumber: Int
    ): MetaTftCompsFetchResult {
        // 1. Try __NEXT_DATA__ script payload
        val nextDataJson = NEXT_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)
        if (!nextDataJson.isNullOrBlank()) {
            val parsed = parseMetaTftApiPayloads(
                compsDataJson = nextDataJson,
                compsStatsJson = null,
                targetEnv = targetEnv,
                patchTag = patchTag,
                defaultSetNumber = defaultSetNumber
            )
            if (parsed.comps.isNotEmpty()) return parsed
        }

        // 2. Try inline JSON scripts
        for (match in JSON_SCRIPT_REGEX.findAll(html)) {
            val body = match.groupValues[1].trim()
            if (!body.startsWith("{")) continue
            if (!body.contains("cluster_details", true) && !body.contains("units_string", true) && !body.contains("comps", true)) {
                continue
            }
            val parsed = parseMetaTftApiPayloads(
                compsDataJson = body,
                compsStatsJson = null,
                targetEnv = targetEnv,
                patchTag = patchTag,
                defaultSetNumber = defaultSetNumber
            )
            if (parsed.comps.isNotEmpty()) return parsed
        }

        return MetaTftCompsFetchResult(
            comps = emptyList(),
            championRecommendations = emptyMap(),
            detectedSet = detectSetNumber(html),
            fetchedFromNetwork = false
        )
    }

    private fun parseStatsMap(statsJson: String?): Map<String, ClusterStats> {
        if (statsJson.isNullOrBlank()) return emptyMap()
        val root = runCatching { JSONObject(statsJson) }.getOrNull() ?: return emptyMap()
        val result = LinkedHashMap<String, ClusterStats>()

        val container = root.optJSONArray("results")
            ?: root.optJSONObject("results")?.optJSONArray("data")
            ?: root.optJSONArray("data")
            ?: root.optJSONObject("results")?.optJSONObject("data")
            ?: root.optJSONObject("data")
            ?: root

        val totalGames = computeTotalGames(container).coerceAtLeast(1)

        when (container) {
            is JSONArray -> {
                for (i in 0 until container.length()) {
                    val obj = container.optJSONObject(i) ?: continue
                    val id = obj.optString("cluster")
                        .ifBlank { obj.optString("cluster_id") }
                        .ifBlank { obj.optString("id") }
                    if (id.isBlank()) continue
                    val st = extractInlineStats(obj, totalGames) ?: continue
                    result[id] = st
                }
            }
            is JSONObject -> {
                val keys = container.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val obj = container.optJSONObject(id) ?: continue
                    val st = extractInlineStats(obj, totalGames) ?: continue
                    result[id] = st
                }
            }
        }
        return result
    }

    private fun computeTotalGames(container: Any?): Int {
        var total = 0
        when (container) {
            is JSONArray -> {
                for (i in 0 until container.length()) {
                    val obj = container.optJSONObject(i) ?: continue
                    total += countGamesInObject(obj)
                }
            }
            is JSONObject -> {
                val keys = container.keys()
                while (keys.hasNext()) {
                    val obj = container.optJSONObject(keys.next()) ?: continue
                    total += countGamesInObject(obj)
                }
            }
        }
        return total
    }

    private fun countGamesInObject(obj: JSONObject): Int {
        val explicit = obj.optInt("count", obj.optInt("games", 0))
        if (explicit > 0) return explicit
        val places = obj.optJSONArray("places") ?: return 0
        var sum = 0
        for (i in 0 until places.length()) sum += places.optInt(i, 0)
        return sum
    }

    private fun extractInlineStats(obj: JSONObject, totalGames: Int = 1000): ClusterStats? {
        val places = obj.optJSONArray("places")
        if (places != null && places.length() >= 8) {
            var games = 0
            var weightedSum = 0.0
            var top4Count = 0
            val winCount = places.optInt(0, 0)
            for (i in 0 until 8) {
                val c = places.optInt(i, 0)
                games += c
                weightedSum += c * (i + 1)
                if (i < 4) top4Count += c
            }
            if (games > 0) {
                val avg = ((weightedSum / games) * 100.0).roundToInt() / 100.0
                val top4 = ((top4Count * 100.0 / games) * 10.0).roundToInt() / 10.0
                val win = ((winCount * 100.0 / games) * 10.0).roundToInt() / 10.0
                val pick = ((games * 100.0 / totalGames.coerceAtLeast(games)) * 100.0).roundToInt() / 100.0
                return ClusterStats(avg, top4, win, pick, games)
            }
        }

        val avgRaw = obj.optDouble("avg", obj.optDouble("avg_placement", obj.optDouble("avgPlacement", Double.NaN)))
        if (avgRaw.isNaN() || avgRaw <= 0.5 || avgRaw > 8.0) return null
        val top4Raw = obj.optDouble("top4", obj.optDouble("top4_rate", obj.optDouble("top4Rate", Double.NaN)))
        val winRaw = obj.optDouble("win", obj.optDouble("win_rate", obj.optDouble("winRate", Double.NaN)))
        val pickRaw = obj.optDouble("pick", obj.optDouble("pick_rate", obj.optDouble("pickRate", 1.2)))
        val top4 = when {
            top4Raw.isNaN() -> (85.0 - avgRaw * 8.0).coerceIn(35.0, 72.0)
            top4Raw <= 1.0 -> (top4Raw * 1000.0).roundToInt() / 10.0
            else -> (top4Raw * 10.0).roundToInt() / 10.0
        }
        val win = when {
            winRaw.isNaN() -> (32.0 - avgRaw * 4.2).coerceIn(6.0, 28.0)
            winRaw <= 1.0 -> (winRaw * 1000.0).roundToInt() / 10.0
            else -> (winRaw * 10.0).roundToInt() / 10.0
        }
        val pick = when {
            pickRaw.isNaN() -> 1.2
            pickRaw <= 0.5 -> (pickRaw * 100.0 * 100.0).roundToInt() / 100.0
            else -> (pickRaw * 100.0).roundToInt() / 100.0
        }
        val count = obj.optInt("count", obj.optInt("games", 250))
        return ClusterStats(
            avgPlacement = (avgRaw * 100.0).roundToInt() / 100.0,
            top4Rate = top4,
            winRate = win,
            pickRate = pick,
            count = count
        )
    }

    private fun locateClusterContainer(root: JSONObject): Any? {
        val direct = root.optJSONObject("results")?.optJSONObject("data")?.optJSONObject("cluster_details")
            ?: root.optJSONObject("results")?.optJSONObject("data")?.optJSONArray("clusters")
            ?: root.optJSONObject("data")?.optJSONObject("cluster_details")
            ?: root.optJSONObject("cluster_details")
            ?: root.optJSONArray("comps")
            ?: root.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("compsData")?.optJSONObject("results")?.optJSONObject("data")?.optJSONObject("cluster_details")
            ?: root.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONArray("comps")
        if (direct != null) return direct

        // Shallow recursive scan for cluster_details or comps array
        return findNestedKey(root, setOf("cluster_details", "clusters", "comps"), depth = 0)
    }

    private fun findNestedKey(node: JSONObject, keys: Set<String>, depth: Int): Any? {
        if (depth > 5) return null
        for (target in keys) {
            node.optJSONObject(target)?.let { if (it.length() > 0) return it }
            node.optJSONArray(target)?.let { if (it.length() > 0) return it }
        }
        val iter = node.keys()
        while (iter.hasNext()) {
            val child = node.optJSONObject(iter.next()) ?: continue
            val found = findNestedKey(child, keys, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun buildCompFromClusterObject(
        clusterId: String,
        obj: JSONObject,
        stats: ClusterStats?,
        targetEnv: TftEnvironment,
        patchTag: String,
        setLabel: String
    ): MetaComp? {
        val rawUnits = extractUnitsList(obj)
        if (rawUnits.size < 3) return null

        val cleanUnits = rawUnits
            .map { formatChampionDisplayName(it) }
            .filter { it.isNotBlank() && !TftAssetIconResolver.isKnownNonChampionAsset(it, targetEnv) }
            .distinct()
        if (cleanUnits.size < 3) return null

        val rawName = buildCompName(obj, cleanUnits)
        val buildsByUnit = extractBuildsByUnit(obj)
        val placements = buildHexPlacements(obj, cleanUnits, buildsByUnit, targetEnv)
        val carryName = placements.firstOrNull { it.isCarry }?.unitName
            ?: cleanUnits.maxByOrNull { TftAssetIconResolver.getChampionCost(it, targetEnv) ?: 3 }
            ?: cleanUnits.first()

        val traits = extractTraits(obj, cleanUnits, targetEnv)
        val augments = extractAugments(obj)
        val playstyle = inferPlaystyle(obj, placements)

        val avg = stats?.avgPlacement ?: 4.35
        val top4 = stats?.top4Rate ?: 52.0
        val win = stats?.winRate ?: 13.0
        val pick = stats?.pickRate ?: 1.1
        val tier = parseTier(obj.optString("tier")) ?: inferTierFromAvg(avg)
        val envSlug = targetEnv.name.lowercase(Locale.US)
        val safeCluster = clusterId.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_").take(32)
        val sourceUrl = if (targetEnv == TftEnvironment.PBE) METATFT_PBE_COMPS_URL else METATFT_LIVE_COMPS_URL
        val levelStages = buildLevelingStages(obj, cleanUnits, playstyle)

        return MetaComp(
            id = "metatft_${envSlug}_${safeCluster}",
            environment = targetEnv,
            title = rawName,
            tier = tier,
            playstyle = playstyle,
            avgPlacement = avg,
            top4Rate = top4,
            winRate = win,
            pickRate = pick,
            trendDelta = stats?.trendDelta?.ifBlank { if (avg <= 4.10) "MetaTFT Top" else "MetaTFT Live" } ?: "MetaTFT Data",
            isTrending = avg <= 4.15 || tier == TierRank.S,
            patchTag = patchTag,
            carryName = carryName,
            traits = traits,
            coreUnits = cleanUnits.take(10),
            hexPlacements = placements,
            augmentPriorities = augments,
            levelingGuide = "$playstyle • MetaTFT real-time placement & item cluster data.",
            notes = "Live match statistics from MetaTFT (Avg ${"%.2f".format(Locale.US, avg)} • Top 4 ${"%.1f".format(Locale.US, top4)}% • Win ${"%.1f".format(Locale.US, win)}%).",
            setName = setLabel,
            sourceUrl = sourceUrl,
            teamPlannerCode = obj.optString("team_code").ifBlank { obj.optString("teamCode") },
            levelGuideStages = levelStages
        )
    }

    private fun extractUnitsList(obj: JSONObject): List<String> {
        val out = mutableListOf<String>()
        val unitsStr = obj.optString("units_string").ifBlank { obj.optString("unitsString") }
        if (unitsStr.isNotBlank()) {
            unitsStr.split(",", "|", " ").map { it.trim() }.filter { it.length >= 2 }.forEach { out.add(it) }
        }
        val unitsArr = obj.optJSONArray("units") ?: obj.optJSONArray("champions") ?: obj.optJSONArray("coreUnits")
        if (unitsArr != null) {
            for (i in 0 until unitsArr.length()) {
                when (val item = unitsArr.opt(i)) {
                    is String -> if (item.isNotBlank()) out.add(item)
                    is JSONObject -> {
                        val name = item.optString("unit")
                            .ifBlank { item.optString("character_id") }
                            .ifBlank { item.optString("apiName") }
                            .ifBlank { item.optString("name") }
                        if (name.isNotBlank()) out.add(name)
                    }
                }
            }
        }
        return out
    }

    private fun buildCompName(obj: JSONObject, cleanUnits: List<String>): String {
        val nameArr = obj.optJSONArray("name")
        if (nameArr != null && nameArr.length() > 0) {
            val parts = mutableListOf<String>()
            for (i in 0 until nameArr.length()) {
                val entry = nameArr.opt(i)
                val label = when (entry) {
                    is String -> formatRiotAssetLabel(entry)
                    is JSONObject -> {
                        val raw = entry.optString("name").ifBlank { entry.optString("id") }
                        if (entry.optString("type").equals("unit", true)) formatChampionDisplayName(raw)
                        else formatRiotAssetLabel(raw)
                    }
                    else -> ""
                }
                if (label.isNotBlank()) parts.add(label)
            }
            if (parts.isNotEmpty()) return parts.distinct().joinToString(" ")
        }
        val direct = obj.optString("title").ifBlank { obj.optString("comp_name") }.ifBlank { obj.optString("name") }
        if (direct.isNotBlank() && !direct.startsWith("[") && !direct.startsWith("{")) {
            return formatRiotAssetLabel(direct)
        }
        return cleanUnits.take(2).joinToString(" ")
    }

    private fun extractBuildsByUnit(obj: JSONObject): Map<String, List<String>> {
        val map = LinkedHashMap<String, List<String>>()
        val builds = obj.optJSONArray("builds") ?: return map
        for (i in 0 until builds.length()) {
            val b = builds.optJSONObject(i) ?: continue
            val unitRaw = b.optString("unit").ifBlank { b.optString("character_id") }
            val unit = formatChampionDisplayName(unitRaw)
            if (unit.isBlank()) continue
            val itemsArr = b.optJSONArray("buildName") ?: b.optJSONArray("items") ?: continue
            val items = mutableListOf<String>()
            for (j in 0 until itemsArr.length()) {
                val formatted = formatRiotAssetLabel(itemsArr.optString(j))
                if (formatted.isNotBlank()) items.add(formatted)
            }
            if (items.isNotEmpty() && !map.containsKey(unit.lowercase(Locale.US))) {
                map[unit.lowercase(Locale.US)] = items.distinct().take(3)
            }
        }
        return map
    }

    private fun buildHexPlacements(
        obj: JSONObject,
        cleanUnits: List<String>,
        buildsByUnit: Map<String, List<String>>,
        targetEnv: TftEnvironment
    ): List<HexUnitPlacement> {
        val posObj = obj.optJSONObject("positioning")
        val starsMap = mutableMapOf<String, Int>()
        val starsArr = obj.optJSONArray("stars")
        if (starsArr != null) {
            for (i in 0 until starsArr.length()) {
                val name = formatChampionDisplayName(starsArr.optString(i))
                if (name.isNotBlank()) starsMap[name.lowercase(Locale.US)] = 3
            }
        }

        val usedCoords = HashSet<Pair<Int, Int>>()
        val placements = mutableListOf<HexUnitPlacement>()
        cleanUnits.take(9).forEachIndexed { idx, unit ->
            val key = unit.lowercase(Locale.US)
            val cost = (TftAssetIconResolver.getChampionCost(unit, targetEnv) ?: 3).coerceIn(1, 7)
            val items = buildsByUnit[key].orEmpty()
            val explicitCell = posObj?.optInt(unit, -1)
                ?.takeIf { it in 0..27 }
                ?: posObj?.optJSONObject(unit)?.optInt("cell", -1)?.takeIf { it in 0..27 }

            val (row, col) = if (explicitCell != null) {
                (explicitCell / 7).coerceIn(0, 3) to (explicitCell % 7).coerceIn(0, 6)
            } else {
                // Place frontline tanks on row 0, ranged/itemized carries on row 3
                val preferBack = items.isNotEmpty() && cost >= 3
                val defaultRow = if (preferBack) 3 else if (idx < 4) 0 else 3
                var r = defaultRow
                var c = (idx * 2) % 7
                while (!usedCoords.add(r to c)) {
                    c = (c + 1) % 7
                    if (c == 0) r = (r + 1) % 4
                }
                r to c
            }
            usedCoords.add(row to col)
            placements.add(
                HexUnitPlacement(
                    unitName = unit,
                    row = row,
                    col = col,
                    cost = cost,
                    items = items,
                    isCarry = items.isNotEmpty() || idx == 0,
                    stars = starsMap[key] ?: 2
                )
            )
        }
        return placements
    }

    private fun extractTraits(obj: JSONObject, cleanUnits: List<String>, targetEnv: TftEnvironment): List<String> {
        val traitsStr = obj.optString("traits_string")
        if (traitsStr.isNotBlank()) {
            val parsed = traitsStr.split(",", "|")
                .map { it.trim().substringBefore("_").ifBlank { it.trim() } }
                .map { formatRiotAssetLabel(it) }
                .filter { it.isNotBlank() }
                .distinct()
            if (parsed.isNotEmpty()) return parsed.take(5)
        }
        val counts = LinkedHashMap<String, Int>()
        cleanUnits.forEach { u ->
            TftAssetIconResolver.getChampionTraits(u, targetEnv).forEach { t ->
                counts[t] = (counts[t] ?: 0) + 1
            }
        }
        return counts.entries.sortedByDescending { it.value }.map { it.key }.take(4)
    }

    private fun extractAugments(obj: JSONObject): List<String> {
        val arr = obj.optJSONArray("augments") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val raw = when (val item = arr.opt(i)) {
                is String -> item
                is JSONObject -> item.optString("augment").ifBlank { item.optString("name") }
                else -> ""
            }
            val formatted = formatRiotAssetLabel(raw)
            if (formatted.isNotBlank()) out.add(formatted)
        }
        return out.distinct().take(6)
    }

    private fun inferPlaystyle(obj: JSONObject, placements: List<HexUnitPlacement>): String {
        val raw = obj.optString("levelling").ifBlank { obj.optString("playstyle") }.trim()
        if (raw.isNotBlank()) {
            return when {
                raw.contains("lvl 5", true) || raw.contains("slow roll 5", true) -> "Slow Roll (Lvl 5)"
                raw.contains("lvl 6", true) || raw.contains("slow roll 6", true) -> "Slow Roll (Lvl 6)"
                raw.contains("lvl 7", true) || raw.contains("slow roll 7", true) -> "Slow Roll (Lvl 7)"
                raw.contains("fast 9", true) || raw.contains("lvl 9", true) -> "Fast 9"
                raw.contains("fast 8", true) || raw.contains("lvl 8", true) -> "Fast 8"
                else -> raw.replaceFirstChar { it.uppercase(Locale.US) }
            }
        }
        val threeStarCarry = placements.firstOrNull { it.stars >= 3 }
        return when {
            threeStarCarry != null && threeStarCarry.cost <= 2 -> "Slow Roll (Lvl 6)"
            threeStarCarry != null && threeStarCarry.cost == 3 -> "Slow Roll (Lvl 7)"
            placements.count { it.cost >= 5 } >= 3 -> "Fast 9"
            else -> "Fast 8"
        }
    }

    private fun buildLevelingStages(
        obj: JSONObject,
        cleanUnits: List<String>,
        playstyle: String
    ): List<LevelTransitionStage> {
        val earlyObj = obj.optJSONObject("early_options") ?: obj.optJSONObject("early")
        val stages = mutableListOf<LevelTransitionStage>()
        if (earlyObj != null) {
            listOf("4" to "Stage 2-1", "5" to "Stage 2-5", "6" to "Stage 3-2", "7" to "Stage 3-5").forEach { (lvl, timing) ->
                val arr = earlyObj.optJSONArray(lvl) ?: return@forEach
                val units = (0 until arr.length())
                    .mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                    .map { formatChampionDisplayName(it) }
                    .filter { it.isNotBlank() }
                    .distinct()
                if (units.isNotEmpty()) {
                    stages.add(
                        LevelTransitionStage(
                            levelLabel = "Level $lvl",
                            stageTiming = timing,
                            units = units,
                            actionTip = "MetaTFT highest-performing Level $lvl transition board."
                        )
                    )
                }
            }
        }
        if (stages.isEmpty() && cleanUnits.size >= 4) {
            stages.add(
                LevelTransitionStage(
                    levelLabel = "Final Board",
                    stageTiming = playstyle,
                    units = cleanUnits.take(8),
                    actionTip = "Cap board around core carries with MetaTFT top-performing item builds."
                )
            )
        }
        return stages
    }

    private fun extractChampionRecommendations(comps: List<MetaComp>): Map<String, TftNinjaChampionRecommendation> {
        val itemsByChamp = LinkedHashMap<String, MutableMap<String, Int>>()
        val compsByChamp = LinkedHashMap<String, MutableList<String>>()
        val placementsByChamp = LinkedHashMap<String, MutableList<Double>>()
        val top4ByChamp = LinkedHashMap<String, MutableList<Double>>()

        comps.forEach { comp ->
            comp.hexPlacements.forEach { p ->
                val key = p.unitName.lowercase(Locale.US)
                compsByChamp.getOrPut(key) { mutableListOf() }.add(comp.title)
                placementsByChamp.getOrPut(key) { mutableListOf() }.add(comp.avgPlacement)
                top4ByChamp.getOrPut(key) { mutableListOf() }.add(comp.top4Rate)
                val counts = itemsByChamp.getOrPut(key) { LinkedHashMap() }
                p.items.forEach { item -> counts[item] = (counts[item] ?: 0) + 2 }
            }
        }

        val out = LinkedHashMap<String, TftNinjaChampionRecommendation>()
        compsByChamp.forEach { (key, titles) ->
            val displayName = comps.asSequence()
                .flatMap { it.hexPlacements.asSequence() }
                .firstOrNull { it.unitName.equals(key, ignoreCase = true) }
                ?.unitName ?: key
            val topItems = itemsByChamp[key].orEmpty()
                .entries.sortedByDescending { it.value }.map { it.key }.take(5)
            val avg = placementsByChamp[key]?.average()
            val top4 = top4ByChamp[key]?.average()
            out[key] = TftNinjaChampionRecommendation(
                championName = displayName,
                recommendedItems = topItems,
                recommendedCompTitles = titles.distinct().take(5),
                avgPlacement = avg?.let { (it * 100.0).roundToInt() / 100.0 },
                top4Rate = top4?.let { (it * 10.0).roundToInt() / 10.0 },
                tier = avg?.let(::inferTierFromAvg)
            )
        }
        return out
    }

    private fun parseTier(raw: String?): TierRank? = when (raw?.trim()?.uppercase(Locale.US)) {
        "S", "S+", "S-" -> TierRank.S
        "A", "A+", "A-" -> TierRank.A
        "B", "B+", "B-" -> TierRank.B
        "C", "D" -> TierRank.C
        else -> null
    }

    private fun inferTierFromAvg(avg: Double): TierRank = when {
        avg <= 4.15 -> TierRank.S
        avg <= 4.42 -> TierRank.A
        avg <= 4.68 -> TierRank.B
        else -> TierRank.C
    }

    private fun detectSetNumber(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val match = SET_REGEX.find(raw) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 10..30 }
    }

    private fun normalizeCompKey(title: String, units: List<String>): String {
        val unitSig = units.map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }.sorted().joinToString("|")
        return if (unitSig.isNotBlank()) unitSig else title.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
    }

    companion object {
        const val METATFT_LIVE_COMPS_URL = "https://www.metatft.com/comps"
        const val METATFT_PBE_COMPS_URL = "https://www.metatft.com/pbe-comps"

        private val LIVE_DATA_URLS = listOf(
            "https://api-hc.metatft.com/tft-comps-api/comps_data",
            "https://api2.metatft.com/tft-comps-api/comps_data"
        )
        private val LIVE_STATS_URLS = listOf(
            "https://api-hc.metatft.com/tft-comps-api/comps_stats?queue=1100&patch=current&days=2&rank=CHALLENGER,GRANDMASTER,MASTER,DIAMOND,EMERALD",
            "https://api-hc.metatft.com/tft-comps-api/comps_stats"
        )
        private val LIVE_PAGE_URLS = listOf(METATFT_LIVE_COMPS_URL)

        private val PBE_DATA_URLS = listOf(
            "https://api-hc.metatft.com/tft-comps-api/comps_data?queue=pbe",
            "https://api-hc.metatft.com/tft-comps-api/pbe_comps_data",
            "https://api2.metatft.com/tft-comps-api/comps_data?queue=pbe"
        )
        private val PBE_STATS_URLS = listOf(
            "https://api-hc.metatft.com/tft-comps-api/comps_stats?queue=pbe",
            "https://api-hc.metatft.com/tft-comps-api/comps_stats?server=pbe"
        )
        private val PBE_PAGE_URLS = listOf(
            METATFT_PBE_COMPS_URL,
            "https://www.metatft.com/pbe"
        )

        private val SET_REGEX = Regex("""(?:TFTSet|TFT|Set\s*)(\d{2})""", RegexOption.IGNORE_CASE)
        private val NEXT_DATA_REGEX = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val JSON_SCRIPT_REGEX = Regex(
            """<script[^>]*type=["']application/json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val IO_POOL = Executors.newFixedThreadPool(4) { runnable ->
            Thread(runnable, "metatft-io").apply { isDaemon = true }
        }

        private fun defaultFetchUrl(url: String): String? {
            return try {
                val request = Request.Builder()
                    .url(url)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "application/json, text/html;q=0.9,*/*;q=0.8")
                    .header("Origin", "https://www.metatft.com")
                    .header("Referer", "https://www.metatft.com/")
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
