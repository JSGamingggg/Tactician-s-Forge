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

data class SharedCatalogPayload(
    val liveComps: List<MetaComp>,
    val pbeComps: List<MetaComp>,
    val setNumber: Int,
    val pbeSetNumber: Int,
    val setName: String,
    val livePatch: String?,
    val pbePatch: String?
)

sealed interface SharedCatalogFetchResult {
    data class Updated(
        val version: Int,
        val sha256: String,
        val payload: SharedCatalogPayload
    ) : SharedCatalogFetchResult

    data class UpToDate(
        val version: Int,
        val sha256: String
    ) : SharedCatalogFetchResult

    data object Unavailable : SharedCatalogFetchResult
}

/**
 * Shared source of truth for comps: the website's single pipeline
 * (fetch_comps.py) publishes the merged LIVE + PBE catalog at
 * https://js-tft.co.uk/data/set19_comps.json, and BOTH the website and
 * this Android app read it so both surfaces always display identical
 * armies, placements, items, augments, and stats.
 *
 * Future-set safe:
 * - Accepts any set >= [minSetNumber] (default 19), rejecting older sets
 *   while automatically upgrading to Set 20, Set 21, etc. the moment the
 *   website pipeline publishes them.
 * - Distinguishes [SharedCatalogFetchResult.UpToDate] from
 *   [SharedCatalogFetchResult.Unavailable] so MetaRepository keeps the
 *   synced website armies untouched on subsequent ticks instead of
 *   overwriting them with divergent per-source scrapes.
 */
object SharedCatalogSync {

    const val COMPS_URL = "https://js-tft.co.uk/data/set19_comps.json"
    const val VERSION_URL = "https://js-tft.co.uk/data/catalog_version.json"

    private const val PREFS_NAME = "tft_shared_catalog"
    private const val KEY_VERSION = "shared_catalog_version"
    private const val KEY_SHA = "shared_catalog_sha256"

    private const val METATFT_LIVE_URL = "https://www.metatft.com/comps"
    private const val METATFT_PBE_URL = "https://www.metatft.com/pbe-comps"
    private const val MINIMUM_SUPPORTED_SET = 19

    fun storedVersion(context: Context?): Int {
        if (context == null) return -1
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_VERSION, -1)
    }

    fun storedSha(context: Context?): String {
        if (context == null) return ""
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SHA, "")
            .orEmpty()
            .lowercase(Locale.US)
    }

    /** True when [version] is newer than anything this device has applied. */
    fun isNewerVersion(context: Context?, version: Int?): Boolean {
        if (version == null || version <= 0) return false
        return version > storedVersion(context)
    }

    internal fun clearStoredState(context: Context?) {
        if (context == null) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun storeVersion(context: Context?, version: Int, sha256: String) {
        if (context == null) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_VERSION, version)
            .putString(KEY_SHA, sha256.lowercase(Locale.US))
            .apply()
    }

    private fun shortTimeoutClient(client: OkHttpClient): OkHttpClient =
        client.newBuilder()
            .callTimeout(15, TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

    internal fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    /**
     * Checks the shared catalog version manifest and downloads/verifies
     * the shared comps payload when newer (or when [forceRefetch] is true).
     *
     * Returns:
     * - [SharedCatalogFetchResult.Updated] when new verified comps arrived.
     * - [SharedCatalogFetchResult.UpToDate] when the device already holds
     *   the exact latest shared version/SHA (caller must keep synced comps).
     * - [SharedCatalogFetchResult.Unavailable] on network, SHA, or schema failure.
     */
    suspend fun fetchLatest(
        client: OkHttpClient,
        context: Context?,
        livePatchVersion: String = "19.1",
        pbePatchVersion: String = "19.2-PBE",
        minSetNumber: Int = MINIMUM_SUPPORTED_SET,
        forceRefetch: Boolean = false,
        versionUrl: String = VERSION_URL,
        compsUrl: String = COMPS_URL
    ): SharedCatalogFetchResult = withContext(Dispatchers.IO) {
        try {
            val http = shortTimeoutClient(client)
            val versionJson = http.newCall(
                Request.Builder().url(versionUrl).get().build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SharedCatalogFetchResult.Unavailable
                resp.body?.string() ?: return@withContext SharedCatalogFetchResult.Unavailable
            }
            val versionObj = JSONObject(versionJson)
            val version = versionObj.optInt("version", -1)
            if (version <= 0) return@withContext SharedCatalogFetchResult.Unavailable
            val announcedSha = versionObj.optString("compsSha256", "").trim().lowercase(Locale.US)
            val localVersion = storedVersion(context)
            val localSha = storedSha(context)
            val shaMatches = announcedSha.isBlank() || (localSha.isNotBlank() && localSha == announcedSha)

            if (!forceRefetch && version <= localVersion && shaMatches) {
                return@withContext SharedCatalogFetchResult.UpToDate(
                    version = version,
                    sha256 = announcedSha.ifBlank { localSha }
                )
            }

            val compsJson = http.newCall(
                Request.Builder().url(compsUrl).get().build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SharedCatalogFetchResult.Unavailable
                resp.body?.string() ?: return@withContext SharedCatalogFetchResult.Unavailable
            }
            val actualSha = sha256Hex(compsJson)
            if (announcedSha.isNotBlank() && actualSha != announcedSha) {
                return@withContext SharedCatalogFetchResult.Unavailable
            }
            val parsed = parseSharedPayload(
                json = compsJson,
                fallbackLivePatchVersion = livePatchVersion,
                fallbackPbePatchVersion = pbePatchVersion,
                minSetNumber = minSetNumber
            ) ?: return@withContext SharedCatalogFetchResult.Unavailable

            val finalSha = announcedSha.ifBlank { actualSha }
            storeVersion(context, version, finalSha)
            SharedCatalogFetchResult.Updated(
                version = version,
                sha256 = finalSha,
                payload = parsed
            )
        } catch (_: Exception) {
            SharedCatalogFetchResult.Unavailable
        }
    }

    /**
     * Backward-compatible helper returning (liveComps, pbeComps) only when
     * newly updated, or null otherwise.
     */
    suspend fun fetchIfNewer(
        client: OkHttpClient,
        context: Context?,
        livePatchVersion: String = "19.1",
        pbePatchVersion: String = "19.2-PBE"
    ): Pair<List<MetaComp>, List<MetaComp>>? {
        return when (val result = fetchLatest(client, context, livePatchVersion, pbePatchVersion)) {
            is SharedCatalogFetchResult.Updated -> result.payload.liveComps to result.payload.pbeComps
            else -> null
        }
    }

    /** Parses the shared comps JSON into a validated [SharedCatalogPayload] (accepts current & future sets). */
    fun parseSharedPayload(
        json: String,
        fallbackLivePatchVersion: String,
        fallbackPbePatchVersion: String,
        minSetNumber: Int = MINIMUM_SUPPORTED_SET
    ): SharedCatalogPayload? {
        return try {
            val root = JSONObject(json)
            val setNumber = root.optInt("set", -1)
            val floor = minSetNumber.coerceAtLeast(MINIMUM_SUPPORTED_SET)
            if (setNumber < floor) return null

            val pbeSetNumber = root.optInt("pbeSet", setNumber).coerceAtLeast(setNumber)
            val rawSetName = root.optString("setName", "").trim()
            val setName = rawSetName.ifBlank { "Set $setNumber" }
            val livePatch = root.optString("livePatch", "").trim().takeIf { it.isNotBlank() }
            val pbePatch = root.optString("pbePatch", "").trim().takeIf { it.isNotBlank() }

            val effectiveLivePatch = livePatch ?: fallbackLivePatchVersion
            val effectivePbePatch = pbePatch ?: fallbackPbePatchVersion

            val live = parseCompList(root.optJSONArray("live"), TftEnvironment.LIVE, effectiveLivePatch, setNumber)
            val pbe = parseCompList(root.optJSONArray("pbe"), TftEnvironment.PBE, effectivePbePatch, pbeSetNumber)
            if (live.isEmpty() && pbe.isEmpty()) return null

            SharedCatalogPayload(
                liveComps = live,
                pbeComps = pbe,
                setNumber = setNumber,
                pbeSetNumber = pbeSetNumber,
                setName = setName,
                livePatch = livePatch,
                pbePatch = pbePatch
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Parses the shared comps JSON shape into (live, pbe) MetaComp lists. */
    fun parseSharedComps(
        json: String,
        livePatchVersion: String,
        pbePatchVersion: String,
        minSetNumber: Int = MINIMUM_SUPPORTED_SET
    ): Pair<List<MetaComp>, List<MetaComp>>? {
        val payload = parseSharedPayload(json, livePatchVersion, pbePatchVersion, minSetNumber) ?: return null
        return payload.liveComps to payload.pbeComps
    }

    private fun parseCompList(
        arr: org.json.JSONArray?,
        env: TftEnvironment,
        patchTag: String,
        setNumber: Int
    ): List<MetaComp> {
        if (arr == null) return emptyList()
        val out = ArrayList<MetaComp>(arr.length())
        for (i in 0 until arr.length()) {
            parseComp(arr.optJSONObject(i) ?: continue, env, patchTag, setNumber)?.let { out.add(it) }
        }
        return out
    }

    private fun parseComp(
        obj: JSONObject,
        env: TftEnvironment,
        patchTag: String,
        setNumber: Int
    ): MetaComp? {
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
        val avg = obj.optDouble("avgPlacement", 4.35)
        val top4 = obj.optDouble("top4Rate", 52.0)
        val win = obj.optDouble("winRate", 13.0)
        val sourceUrl = when (obj.optString("source", "")) {
            "stats" -> if (env == TftEnvironment.PBE) METATFT_PBE_URL else METATFT_LIVE_URL
            else -> "https://tftacademy.com/tierlist/comps/set$setNumber"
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
            pickRate = obj.optDouble("pickRate", 1.1),
            trendDelta = obj.optString("sourceLabel", "Community Data").ifBlank { "Community Data" },
            isTrending = tier == TierRank.S,
            patchTag = patchTag,
            carryName = obj.optString("carryName", "").trim(),
            traits = traits,
            coreUnits = coreUnits,
            hexPlacements = placements,
            augmentPriorities = augments,
            levelingGuide = "",
            notes = "Community Data: Avg ${"%.2f".format(Locale.US, avg)} • Top 4 ${"%.1f".format(Locale.US, top4)}% • Win ${"%.1f".format(Locale.US, win)}%",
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
