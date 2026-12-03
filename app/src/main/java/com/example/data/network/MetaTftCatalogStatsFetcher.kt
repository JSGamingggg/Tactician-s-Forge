package com.example.data.network

import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.ui.components.formatRiotAssetLabel
import okhttp3.CacheControl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class MetaTftCatalogStat(
    val apiName: String,
    val displayName: String,
    val avgPlacement: Double,
    val top4Rate: Double,
    val winRate: Double,
    val gamesCount: Int,
    val tier: TierRank
)

data class MetaTftCatalogStatsSnapshot(
    val environment: TftEnvironment,
    val itemsByNormKey: Map<String, MetaTftCatalogStat> = emptyMap(),
    val augmentsByNormKey: Map<String, MetaTftCatalogStat> = emptyMap(),
    val traitsByNormKey: Map<String, MetaTftCatalogStat> = emptyMap(),
    val fetchedFromNetwork: Boolean = false
)

/**
 * Dynamically fetches LIVE and PBE statistical rankings for Items, Augments, and Traits
 * from MetaTFT's public stat endpoints, computing calibrated Tier ranks, Average Placement,
 * Top 4%, and Win% with small-sample Bayesian smoothing.
 */
class MetaTftCatalogStatsFetcher(
    private val urlFetcher: (String) -> String? = { url -> defaultFetchUrl(url) }
) {
    fun fetchCatalogStats(environment: TftEnvironment): MetaTftCatalogStatsSnapshot {
        val isPbe = environment == TftEnvironment.PBE
        val itemUrls = if (isPbe) PBE_ITEM_STAT_URLS else LIVE_ITEM_STAT_URLS
        val augmentUrls = if (isPbe) PBE_AUGMENT_STAT_URLS else LIVE_AUGMENT_STAT_URLS
        val traitUrls = if (isPbe) PBE_TRAIT_STAT_URLS else LIVE_TRAIT_STAT_URLS

        val itemsFuture = IO_POOL.submit(Callable { firstNonBlank(itemUrls) })
        val augmentsFuture = IO_POOL.submit(Callable { firstNonBlank(augmentUrls) })
        val traitsFuture = IO_POOL.submit(Callable { firstNonBlank(traitUrls) })

        val itemsJson = runCatching { itemsFuture.get() }.getOrNull()
        val augmentsJson = runCatching { augmentsFuture.get() }.getOrNull()
        val traitsJson = runCatching { traitsFuture.get() }.getOrNull()

        return parseCatalogStatsPayloads(
            environment = environment,
            itemsJson = itemsJson,
            augmentsJson = augmentsJson,
            traitsJson = traitsJson
        )
    }

    internal fun parseCatalogStatsPayloads(
        environment: TftEnvironment,
        itemsJson: String?,
        augmentsJson: String?,
        traitsJson: String?
    ): MetaTftCatalogStatsSnapshot {
        val minGames = if (environment == TftEnvironment.PBE) 5 else 20
        val items = parseEntityStatsMap(itemsJson, entityKind = "item", minGames = minGames)
        val augments = parseEntityStatsMap(augmentsJson, entityKind = "augment", minGames = minGames)
        val traits = parseEntityStatsMap(traitsJson, entityKind = "trait", minGames = minGames)
        return MetaTftCatalogStatsSnapshot(
            environment = environment,
            itemsByNormKey = items,
            augmentsByNormKey = augments,
            traitsByNormKey = traits,
            fetchedFromNetwork = items.isNotEmpty() || augments.isNotEmpty() || traits.isNotEmpty()
        )
    }

    private fun parseEntityStatsMap(
        rawJson: String?,
        entityKind: String,
        minGames: Int
    ): Map<String, MetaTftCatalogStat> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        val parsed = LinkedHashMap<String, MetaTftCatalogStat>()
        val rawRecords = mutableListOf<MetaTftCatalogStat>()

        runCatching {
            val trimmed = rawJson.trim()
            val rootAny: Any = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
            val container: Any? = when (rootAny) {
                is JSONArray -> rootAny
                is JSONObject -> {
                    val directArrayKeys = listOf("results", "data", "items", "augments", "traits", "stats", "list")
                    directArrayKeys.firstNotNullOfOrNull { k ->
                        rootAny.optJSONArray(k)?.takeIf { it.length() > 0 }
                    } ?: directArrayKeys.firstNotNullOfOrNull { k ->
                        rootAny.optJSONObject(k)?.takeIf { it.length() > 0 }
                    } ?: rootAny
                }
                else -> null
            }

            when (container) {
                is JSONArray -> {
                    for (i in 0 until container.length()) {
                        val obj = container.optJSONObject(i) ?: continue
                        parseSingleStatEntry(obj, fallbackKey = "", entityKind = entityKind, minGames = minGames)
                            ?.let { rawRecords.add(it) }
                    }
                }
                is JSONObject -> {
                    val keys = container.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val obj = container.optJSONObject(k) ?: continue
                        parseSingleStatEntry(obj, fallbackKey = k, entityKind = entityKind, minGames = minGames)
                            ?.let { rawRecords.add(it) }
                    }
                }
            }
        }

        if (rawRecords.isEmpty()) return emptyMap()

        // Deduplicate by normalized displayName, preferring higher sample size / better avg placement
        // (important for traits that have multiple breakpoint rows like BeachPop_3, BeachPop_5, BeachPop_7)
        val grouped = LinkedHashMap<String, MutableList<MetaTftCatalogStat>>()
        rawRecords.forEach { rec ->
            val cleanName = rec.displayName
            val norm = normKey(cleanName)
            if (norm.length >= 2) {
                grouped.getOrPut(norm) { mutableListOf() }.add(rec)
            }
        }

        val consolidated = grouped.values.map { list ->
            if (list.size == 1) {
                list.first()
            } else {
                // Weighted average across breakpoints / variants so overall trait/item strength is accurate
                val totalGames = list.sumOf { it.gamesCount.coerceAtLeast(1) }
                val weightedAvg = list.sumOf { it.avgPlacement * it.gamesCount.coerceAtLeast(1) } / totalGames
                val weightedTop4 = list.sumOf { it.top4Rate * it.gamesCount.coerceAtLeast(1) } / totalGames
                val weightedWin = list.sumOf { it.winRate * it.gamesCount.coerceAtLeast(1) } / totalGames
                val best = list.maxBy { it.gamesCount }
                best.copy(
                    avgPlacement = ((weightedAvg.coerceIn(2.60, 5.60)) * 100.0).roundToInt() / 100.0,
                    top4Rate = ((weightedTop4.coerceIn(20.0, 85.0)) * 10.0).roundToInt() / 10.0,
                    winRate = ((weightedWin.coerceIn(2.0, 45.0)) * 10.0).roundToInt() / 10.0,
                    gamesCount = totalGames
                )
            }
        }

        // Calibrate S / A / B / C tiers relative to the field's placement distribution
        val sortedAvgs = consolidated.map { it.avgPlacement }.sorted()
        val sCutoff = sortedAvgs.getOrElse((sortedAvgs.size * 0.16).toInt().coerceAtMost(sortedAvgs.lastIndex)) { 4.18 }
            .coerceIn(3.60, 4.30)
        val aCutoff = sortedAvgs.getOrElse((sortedAvgs.size * 0.45).toInt().coerceAtMost(sortedAvgs.lastIndex)) { 4.42 }
            .coerceIn(sCutoff + 0.05, 4.55)
        val bCutoff = sortedAvgs.getOrElse((sortedAvgs.size * 0.78).toInt().coerceAtMost(sortedAvgs.lastIndex)) { 4.68 }
            .coerceIn(aCutoff + 0.05, 4.85)

        consolidated.forEach { rec ->
            val calibratedTier = when {
                rec.avgPlacement <= sCutoff -> TierRank.S
                rec.avgPlacement <= aCutoff -> TierRank.A
                rec.avgPlacement <= bCutoff -> TierRank.B
                else -> TierRank.C
            }
            val finalRec = rec.copy(tier = calibratedTier)
            val normDisplay = normKey(finalRec.displayName)
            val normApi = normKey(finalRec.apiName)
            if (normDisplay.isNotBlank()) parsed[normDisplay] = finalRec
            if (normApi.isNotBlank()) parsed.putIfAbsent(normApi, finalRec)
        }

        return parsed
    }

    private fun parseSingleStatEntry(
        obj: JSONObject,
        fallbackKey: String,
        entityKind: String,
        minGames: Int
    ): MetaTftCatalogStat? {
        val rawId = obj.optString("augment")
            .ifBlank { obj.optString("item") }
            .ifBlank { obj.optString("trait") }
            .ifBlank { obj.optString("apiName") }
            .ifBlank { obj.optString("name") }
            .ifBlank { obj.optString("id") }
            .ifBlank { fallbackKey }
            .trim()
        if (rawId.isBlank()) return null

        val cleanName = cleanEntityDisplayName(rawId, entityKind)
        if (cleanName.isBlank() || cleanName.length <= 2 || cleanName.equals("DA", ignoreCase = true)) {
            return null
        }

        // Extract placement histogram `places: [p1..p8]` if present
        val placesArr = obj.optJSONArray("places")
        if (placesArr != null && placesArr.length() >= 8) {
            var total = 0L
            var weighted = 0L
            var top4 = 0L
            var wins = 0L
            for (idx in 0 until 8) {
                val c = placesArr.optLong(idx, 0L).coerceAtLeast(0L)
                total += c
                weighted += c * (idx + 1)
                if (idx < 4) top4 += c
                if (idx == 0) wins += c
            }
            if (total <= 0L) return null
            val rawAvg = weighted.toDouble() / total
            val rawTop4 = (top4.toDouble() / total) * 100.0
            val rawWin = (wins.toDouble() / total) * 100.0
            val prior = minGames.toDouble().coerceAtLeast(10.0)
            val smoothedAvg = if (total < minGames) {
                (rawAvg * total + 4.45 * prior) / (total + prior)
            } else rawAvg
            val smoothedTop4 = if (total < minGames) {
                (rawTop4 * total + 50.0 * prior) / (total + prior)
            } else rawTop4
            val smoothedWin = if (total < minGames) {
                (rawWin * total + 12.5 * prior) / (total + prior)
            } else rawWin

            return MetaTftCatalogStat(
                apiName = rawId,
                displayName = cleanName,
                avgPlacement = (smoothedAvg.coerceIn(2.60, 5.60) * 100.0).roundToInt() / 100.0,
                top4Rate = (smoothedTop4.coerceIn(20.0, 85.0) * 10.0).roundToInt() / 10.0,
                winRate = (smoothedWin.coerceIn(2.0, 45.0) * 10.0).roundToInt() / 10.0,
                gamesCount = total.toInt().coerceAtLeast(1),
                tier = TierRank.B
            )
        }

        // Fallback: direct numeric avgPlacement / place / top4 fields
        val count = obj.optInt("count", obj.optInt("games", obj.optInt("plays", 0)))
        val rawAvg = listOf("avg", "avgPlacement", "avg_placement", "place", "placement")
            .firstNotNullOfOrNull { k ->
                val v = obj.optDouble(k, Double.NaN)
                v.takeIf { !it.isNaN() && it in 1.0..8.0 }
            } ?: return null

        val rawTop4 = listOf("top4", "top4Rate", "top4_rate", "topFour")
            .firstNotNullOfOrNull { k ->
                val v = obj.optDouble(k, Double.NaN)
                if (v.isNaN() || v <= 0.0) null else if (v <= 1.0) v * 100.0 else v
            } ?: (100.0 - (rawAvg - 1.5) * 18.0).coerceIn(30.0, 80.0)

        val rawWin = listOf("win", "winRate", "win_rate", "won")
            .firstNotNullOfOrNull { k ->
                val v = obj.optDouble(k, Double.NaN)
                if (v.isNaN() || v < 0.0) null else if (v <= 1.0) v * 100.0 else v
            } ?: (28.0 - (rawAvg - 2.5) * 7.5).coerceIn(4.0, 35.0)

        val effectiveCount = count.coerceAtLeast(1)
        val prior = minGames.toDouble().coerceAtLeast(10.0)
        val smoothedAvg = if (count in 1 until minGames) {
            (rawAvg * count + 4.45 * prior) / (count + prior)
        } else rawAvg

        return MetaTftCatalogStat(
            apiName = rawId,
            displayName = cleanName,
            avgPlacement = (smoothedAvg.coerceIn(2.60, 5.60) * 100.0).roundToInt() / 100.0,
            top4Rate = (rawTop4.coerceIn(20.0, 85.0) * 10.0).roundToInt() / 10.0,
            winRate = (rawWin.coerceIn(2.0, 45.0) * 10.0).roundToInt() / 10.0,
            gamesCount = effectiveCount,
            tier = TierRank.B
        )
    }

    private fun cleanEntityDisplayName(rawId: String, entityKind: String): String {
        val stripped = if (entityKind == "trait") {
            rawId.trim()
                .replace(Regex("""^(?:TFT\d+_|Set\d+_|DA_|Trait_)+""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""_\d+$"""), "")
        } else {
            rawId.trim()
                .replace(Regex("""^(?:TFT\d+_|Set\d+_|DA_\d+_|DA_)+""", RegexOption.IGNORE_CASE), "")
        }
        return formatRiotAssetLabel(stripped).ifBlank { formatRiotAssetLabel(rawId) }
    }

    private fun firstNonBlank(urls: List<String>): String? {
        for (url in urls) {
            val body = runCatching { urlFetcher(url) }.getOrNull()
            if (!body.isNullOrBlank()) return body
        }
        return null
    }

    private fun normKey(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    companion object {
        private val IO_POOL = Executors.newFixedThreadPool(3)

        private val LIVE_ITEM_STAT_URLS = listOf(
            "https://api-hc.metatft.com/tft-stat-api/items?queue=1100&days=2&rank=DIAMOND,MASTER,GRANDMASTER,CHALLENGER",
            "https://api-hc.metatft.com/tft-stat-api/items?queue=1100",
            "https://api-hc.metatft.com/tft-stat-api/items"
        )
        private val LIVE_AUGMENT_STAT_URLS = listOf(
            "https://api-hc.metatft.com/tft-stat-api/augments?queue=1100&days=2&rank=DIAMOND,MASTER,GRANDMASTER,CHALLENGER",
            "https://api-hc.metatft.com/tft-stat-api/augments?queue=1100",
            "https://api-hc.metatft.com/tft-stat-api/augments"
        )
        private val LIVE_TRAIT_STAT_URLS = listOf(
            "https://api-hc.metatft.com/tft-stat-api/traits?queue=1100&days=2&rank=DIAMOND,MASTER,GRANDMASTER,CHALLENGER",
            "https://api-hc.metatft.com/tft-stat-api/traits?queue=1100",
            "https://api-hc.metatft.com/tft-stat-api/traits"
        )

        private val PBE_ITEM_STAT_URLS = listOf(
            "https://api-hc.metatft.com/tft-stat-api/items?queue=1090&region=pbe",
            "https://api-hc.metatft.com/tft-stat-api/items?pbe=true",
            "https://api-hc.metatft.com/tft-stat-api/pbe_items"
        )
        private val PBE_AUGMENT_STAT_URLS = listOf(
            "https://api-hc.metatft.com/tft-stat-api/augments?queue=1090&region=pbe",
            "https://api-hc.metatft.com/tft-stat-api/augments?pbe=true",
            "https://api-hc.metatft.com/tft-stat-api/pbe_augments"
        )
        private val PBE_TRAIT_STAT_URLS = listOf(
            "https://api-hc.metatft.com/tft-stat-api/traits?queue=1090&region=pbe",
            "https://api-hc.metatft.com/tft-stat-api/traits?pbe=true",
            "https://api-hc.metatft.com/tft-stat-api/pbe_traits"
        )

        private fun defaultFetchUrl(url: String): String? {
            return runCatching {
                val request = Request.Builder()
                    .url(url)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Origin", "https://www.metatft.com")
                    .header("Referer", "https://www.metatft.com/")
                    .build()
                RiotApiClientFactory.publicOkHttp.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string()
                    if (body.isNullOrBlank()) null else body
                }
            }.getOrNull()
        }
    }
}
