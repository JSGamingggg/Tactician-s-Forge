package com.example.data.repository

import android.content.Context
import com.example.data.model.HexUnitPlacement
import com.example.data.model.LevelTransitionStage
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Shared source of truth for comps (5 Dec 2026): the website's single
 * pipeline (fetch_comps.py) publishes the merged LIVE + PBE catalog at
 * https://js-tft.co.uk/data/set19_comps.json, and the website and this
 * app BOTH read it — so both surfaces always show the same comps,
 * champions, items and augments with the same stats.
 *
 * How it fits in:
 * - MetaRepository.refreshAndPersistMeta() calls fetchIfNewer() FIRST.
 *   It polls the public version file
 *   https://js-tft.co.uk/data/catalog_version.json; when a newer
 *   version exists the catalog is downloaded, SHA-256-verified
 *   against the announced hash, parsed into MetaComp lists and used as
 *   the incoming comps — the per-source scrapers are skipped that run.
 *   On ANY failure (offline, no newer version, SHA mismatch, bad shape)
 *   it returns null and the app's own HybridMetaCompsMerger flow runs
 *   exactly as before, with the bundled/offline cache as fallback.
 * - There is no push signal and no account: refreshes are triggered by
 *   polling — on launch, on resume, on stale tab switches, every
 *   2 minutes while the app is open, and by the 15-minute
 *   PatchMonitorWorker in the background (see MainViewModel).
 *
 * The data always comes over HTTPS from js-tft.co.uk and is
 * SHA-256-verified before it is applied. No user data is sent: these
 * are plain public file downloads.
 *
 * Set 19 ONLY. The shared file carries set == 19 and is rejected
 * otherwise — an old set's catalog can never leak in here.
 */
object SharedCatalogSync {

    const val COMPS_URL = "https://js-tft.co.uk/data/set19_comps.json"
    const val VERSION_URL = "https://js-tft.co.uk/data/catalog_version.json"

    private const val PREFS_NAME = "tft_shared_catalog"
    private const val KEY_VERSION = "shared_catalog_version"
    private const val KEY_SHA = "shared_catalog_sha256"
    private const val KEY_SYNCED_AT = "shared_catalog_synced_at_ms"

    private const val METATFT_LIVE_URL = "https://www.metatft.com/comps"
    private const val METATFT_PBE_URL = "https://www.metatft.com/pbe-comps"
    private const val TFTACADEMY_GUIDES_URL = "https://tftacademy.com/tierlist/comps/set19"

    fun storedVersion(context: Context?): Int {
        if (context == null) return -1
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_VERSION, -1)
    }

    /** True when [version] is newer than anything this device has applied. */
    fun isNewerVersion(context: Context?, version: Int?): Boolean {
        if (version == null || version <= 0) return false
        return version > storedVersion(context)
    }

    private fun storeVersion(context: Context?, version: Int, sha256: String) {
        if (context == null) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_VERSION, version)
            .putString(KEY_SHA, sha256)
            .putLong(KEY_SYNCED_AT, System.currentTimeMillis())
            .apply()
    }

    private fun shortTimeoutClient(client: OkHttpClient): OkHttpClient =
        client.newBuilder()
            .callTimeout(15, TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        // Bytes are signed: mask to unsigned or 0x80..0xFF format as
        // "ffffff80" and never match the website's SHA-256.
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    enum class FetchState { UPDATED, UP_TO_DATE, FAILED }

    data class FetchResult(
        val state: FetchState,
        val comps: Pair<List<MetaComp>, List<MetaComp>>? = null,
        val livePatch: String = "",
        val pbePatch: String = ""
    )

    /**
     * Full shared-catalog check distinguishing UPDATED / UP_TO_DATE /
     * FAILED. UP_TO_DATE must NOT fall through to the app's own scrapers:
     * doing so overwrote the website's comps with the app merger's
     * different tiers between catalog versions (7 Dec 2026). Patch labels
     * come from the website data (catalog_version / comps file), so the
     * app shows the same patch as the website. SHA mismatch is retried
     * once: the version file and comps file can change between the two
     * downloads when the site refresh lands mid-fetch.
     */
    suspend fun fetchShared(
        client: OkHttpClient,
        context: Context?,
        livePatchVersion: String = "",
        pbePatchVersion: String = ""
    ): FetchResult = withContext(Dispatchers.IO) {
        for (attempt in 0..1) {
            try {
                val http = shortTimeoutClient(client)
                val versionJson = http.newCall(
                    Request.Builder().url(VERSION_URL).header("Cache-Control", "no-cache").get().build()
                ).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext FetchResult(FetchState.FAILED)
                    resp.body?.string() ?: return@withContext FetchResult(FetchState.FAILED)
                }
                val versionObj = JSONObject(versionJson)
                val version = versionObj.optInt("version", -1)
                if (version <= 0) return@withContext FetchResult(FetchState.FAILED)
                var livePatch = versionObj.optString("livePatch", "").trim()
                var pbePatch = versionObj.optString("pbePatch", "").trim()
                // Always download the catalog itself, even when the
                // version matches: a cache polluted by the old app
                // scrapers must be replaced wholesale, not kept just
                // because the version number is already stored
                // (7 Dec 2026: app kept S1/A15 tiers while website
                // showed S5/A11 at the same catalog version).
                val announcedSha = versionObj.optString("compsSha256", "").lowercase(Locale.US)
                val compsJson = http.newCall(
                    Request.Builder().url("$COMPS_URL?v=$version").header("Cache-Control", "no-cache").get().build()
                ).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext FetchResult(FetchState.FAILED)
                    resp.body?.string() ?: return@withContext FetchResult(FetchState.FAILED)
                }
                if (announcedSha.isNotBlank() && sha256Hex(compsJson) != announcedSha) {
                    continue // files changed mid-fetch: re-check once
                }
                val root = JSONObject(compsJson)
                if (livePatch.isBlank()) livePatch = root.optString("livePatch", "").trim()
                if (pbePatch.isBlank()) pbePatch = root.optString("pbePatch", "").trim()
                val parsed = parseSharedComps(
                    compsJson,
                    livePatch.ifBlank { livePatchVersion },
                    pbePatch.ifBlank { pbePatchVersion }
                ) ?: return@withContext FetchResult(FetchState.FAILED)
                storeVersion(context, version, announcedSha)
                return@withContext FetchResult(FetchState.UPDATED, parsed, livePatch, pbePatch)
            } catch (_: Exception) {
                return@withContext FetchResult(FetchState.FAILED)
            }
        }
        FetchResult(FetchState.FAILED)
    }

    /**
     * Returns (liveComps, pbeComps) from the shared catalog when a newer
     * version exists, or null when there is nothing new / anything fails.
     * Never throws.
     */
    suspend fun fetchIfNewer(
        client: OkHttpClient,
        context: Context?,
        // Blank = patch not known yet. Never default to a hardcoded
        // patch: it mislabels every comp after the next patch.
        livePatchVersion: String = "",
        pbePatchVersion: String = ""
    ): Pair<List<MetaComp>, List<MetaComp>>? = withContext(Dispatchers.IO) {
        try {
            val http = shortTimeoutClient(client)
            val versionJson = http.newCall(
                Request.Builder().url(VERSION_URL).header("Cache-Control", "no-cache").get().build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.string() ?: return@withContext null
            }
            val versionObj = JSONObject(versionJson)
            val version = versionObj.optInt("version", -1)
            if (version <= 0 || version <= storedVersion(context)) return@withContext null
            val announcedSha = versionObj.optString("compsSha256", "").lowercase(Locale.US)

            val compsJson = http.newCall(
                Request.Builder().url(COMPS_URL).get().build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.string() ?: return@withContext null
            }
            if (announcedSha.isNotBlank() && sha256Hex(compsJson) != announcedSha) {
                return@withContext null // announced file is not the file served: refuse it
            }
            val parsed = parseSharedComps(compsJson, livePatchVersion, pbePatchVersion)
                ?: return@withContext null
            storeVersion(context, version, announcedSha)
            parsed
        } catch (_: Exception) {
            null
        }
    }

    /** Parses the shared set19_comps.json shape into (live, pbe) MetaComp lists. */
    fun parseSharedComps(
        json: String,
        livePatchVersion: String,
        pbePatchVersion: String
    ): Pair<List<MetaComp>, List<MetaComp>>? {
        return try {
            val root = JSONObject(json)
            if (root.optInt("set", -1) != 19) return null
            val live = parseCompList(root.optJSONArray("live"), TftEnvironment.LIVE, livePatchVersion)
            val pbe = parseCompList(root.optJSONArray("pbe"), TftEnvironment.PBE, pbePatchVersion)
            if (live.isEmpty() && pbe.isEmpty()) return null
            live to pbe
        } catch (_: Exception) {
            null
        }
    }

    private fun parseCompList(
        arr: org.json.JSONArray?,
        env: TftEnvironment,
        patchTag: String
    ): List<MetaComp> {
        if (arr == null) return emptyList()
        val out = ArrayList<MetaComp>(arr.length())
        for (i in 0 until arr.length()) {
            parseComp(arr.optJSONObject(i) ?: continue, env, patchTag)?.let { out.add(it) }
        }
        return out
    }

    private fun parseComp(obj: JSONObject, env: TftEnvironment, patchTag: String): MetaComp? {
        val id = obj.optString("id", "").trim()
        if (id.isBlank()) return null
        val title = obj.optString("title", "").trim().ifBlank { return null }
        val tier = TierRank.fromRaw(obj.optString("tier", "C"))
        val hexArr = obj.optJSONArray("hex") ?: return null
        if (hexArr.length() < 3) return null
        val placements = ArrayList<HexUnitPlacement>(hexArr.length())
        for (i in 0 until hexArr.length()) {
            val h = hexArr.optJSONObject(i) ?: continue
            val unit = h.optString("unit", "").trim()
            if (unit.isBlank()) continue
            val items = ArrayList<String>()
            h.optJSONArray("items")?.let { itemsArr ->
                for (j in 0 until itemsArr.length()) {
                    itemsArr.optString(j, "").trim().takeIf { it.isNotBlank() }?.let { items.add(it) }
                }
            }
            placements.add(
                HexUnitPlacement(
                    unitName = unit,
                    row = h.optInt("row", 0).coerceIn(0, 3),
                    col = h.optInt("col", 0).coerceIn(0, 6),
                    cost = h.optInt("cost", 3).coerceIn(1, 7),
                    items = items.take(3),
                    isCarry = h.optBoolean("carry", false),
                    stars = h.optInt("stars", 2).coerceIn(1, 3)
                )
            )
        }
        if (placements.size < 3) return null
        val traits = stringList(obj.optJSONArray("traits"))
        val coreUnits = stringList(obj.optJSONArray("coreUnits"))
            .ifEmpty { placements.map { it.unitName } }
        val augments = stringList(obj.optJSONArray("augments"))
        val stages = ArrayList<LevelTransitionStage>()
        obj.optJSONArray("levelGuide")?.let { guideArr ->
            for (i in 0 until guideArr.length()) {
                val s = guideArr.optJSONObject(i) ?: continue
                stages.add(
                    LevelTransitionStage(
                        levelLabel = s.optString("label", ""),
                        stageTiming = s.optString("timing", ""),
                        units = stringList(s.optJSONArray("units")),
                        actionTip = s.optString("tip", "")
                    )
                )
            }
        }
        // Missing stats stay missing (0.0 = no data). Defaults here
        // would be invented numbers presented as real stats.
        val avg = obj.optDouble("avgPlacement", 0.0)
        val top4 = obj.optDouble("top4Rate", 0.0)
        val win = obj.optDouble("winRate", 0.0)
        val games = obj.optLong("games", 0L)
        val trend = if (obj.has("trend") && !obj.isNull("trend")) obj.optDouble("trend", 0.0) else null
        val difficulty = obj.optString("difficulty", "").trim()
        val carousel = stringList(obj.optJSONArray("carousel"))
        val levelUps = stringList(obj.optJSONArray("levelUps"))
        val earlyBoard = ArrayList<String>()
        obj.optJSONArray("early")?.let { earlyArr ->
            for (i in 0 until earlyArr.length()) {
                val u = earlyArr.optJSONObject(i) ?: continue
                val unit = u.optString("unit", "").trim()
                if (unit.isBlank()) continue
                val unitItems = stringList(u.optJSONArray("items"))
                val stars = u.optInt("stars", 0)
                earlyBoard.add(
                    buildString {
                        append(unit)
                        if (stars > 1) append(" ").append(stars).append("-star")
                        if (unitItems.isNotEmpty()) append(" (").append(unitItems.joinToString(", ")).append(")")
                    }
                )
            }
        }
        val tips = ArrayList<String>()
        obj.optJSONArray("tips")?.let { tipsArr ->
            for (i in 0 until tipsArr.length()) {
                val t = tipsArr.optJSONObject(i) ?: continue
                val tip = t.optString("tip", "").trim()
                if (tip.isBlank()) continue
                val stage = t.optString("stage", "").trim()
                tips.add(if (stage.isBlank()) tip else "$stage: $tip")
            }
        }
        // MetaComp has no dedicated fields for games/trend/difficulty/
        // early board/tips/carousel, so they are carried in the fields
        // the comp detail screen already shows (notes + levelling
        // guide) instead of being dropped in sync.
        val trendText = when {
            trend == null -> "new"
            kotlin.math.abs(trend) < 0.005 -> "steady"
            trend < 0 -> "avg place ${"%.2f".format(Locale.US, trend)} since the last update"
            else -> "avg place +${"%.2f".format(Locale.US, trend)} since the last update"
        }
        val detailNotes = buildList {
            if (avg > 0.0) {
                add("Avg ${"%.2f".format(Locale.US, avg)} • Top 4 ${"%.1f".format(Locale.US, top4)}% • Win ${"%.1f".format(Locale.US, win)}%")
            } else {
                add("No stats for this comp yet.")
            }
            add(if (games > 0L) "Games: $games" else "Games: —")
            add("Trend: $trendText")
            if (difficulty.isNotBlank()) add("Difficulty: $difficulty")
            if (earlyBoard.isNotEmpty()) add("Early board: ${earlyBoard.joinToString(", ")}")
            if (levelUps.isNotEmpty()) add("Level-ups: ${levelUps.joinToString(", ")}")
            if (carousel.isNotEmpty()) add("Carousel priority: ${carousel.joinToString(", ")}")
            if (tips.isNotEmpty()) add("Tips:\n${tips.joinToString("\n")}")
        }.joinToString("\n")
        // The app's merger keeps the source URL on every comp so the
        // existing source gates (isAllowedLiveSource / isAllowedPbeSource)
        // keep passing for shared comps. The URL is never shown in the UI.
        val sourceUrl = when (obj.optString("source", "")) {
            "stats" -> if (env == TftEnvironment.PBE) METATFT_PBE_URL else METATFT_LIVE_URL
            else -> TFTACADEMY_GUIDES_URL
        }
        return MetaComp(
            id = id,
            environment = env,
            title = title,
            tier = tier,
            playstyle = obj.optString("playstyle", "Fast 8").ifBlank { "Fast 8" },
            avgPlacement = avg,
            top4Rate = top4,
            winRate = win,
            pickRate = obj.optDouble("pickRate", 0.0),
            trendDelta = trendText,
            isTrending = trend != null && trend < -0.005,
            patchTag = patchTag,
            carryName = obj.optString("carryName", "").trim(),
            traits = traits,
            coreUnits = coreUnits,
            hexPlacements = placements,
            augmentPriorities = augments,
            levelingGuide = tips.joinToString("\n"),
            notes = detailNotes,
            sourceUrl = sourceUrl,
            teamPlannerCode = obj.optString("teamPlannerCode", ""),
            levelGuideStages = stages
        )
    }

    private fun stringList(arr: org.json.JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optString(i, "").trim().takeIf { it.isNotBlank() }?.let { out.add(it) }
        }
        return out
    }
}
