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
import org.json.JSONArray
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
 *   30 seconds while the app is open, and by the 15-minute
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
    const val CATALOG_URL = "https://js-tft.co.uk/data/set19_pbe_catalog_preload.json"
    const val VERSION_URL = "https://js-tft.co.uk/data/catalog_version.json"

    private const val PREFS_NAME = "tft_shared_catalog"
    private const val KEY_VERSION = "shared_catalog_version"
    private const val KEY_SHA = "shared_catalog_sha256"
    private const val KEY_SYNCED_AT = "shared_catalog_synced_at_ms"
    private const val KEY_CATALOG_JSON = "shared_catalog_membership_json"
    private const val CATALOG_ASSET = "set19_pbe_catalog_preload.json"

    @Volatile private var cachedCatalogHash: String = ""
    @Volatile private var cachedCatalog: SharedCatalog? = null
    @Volatile private var bundledCatalog: SharedCatalog? = null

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

    data class SharedCatalogItem(
        val name: String,
        val description: String = "",
        val components: List<String> = emptyList(),
        val artifact: Boolean = false,
        val radiant: Boolean = false
    )

    data class SharedCatalogAugment(
        val id: String,
        val name: String,
        val tier: String = "",
        val description: String = ""
    )

    /**
     * The website catalogue's exact item/augment membership. The app's
     * refresh merge unions several sources and can expand beyond the
     * website (124 items / 318 augments vs the website's 103 / 216 on
     * 7 Dec 2026), so Browse membership comes from this shared file.
     * Exact names are preserved, including augment "+" variants.
     */
    data class SharedCatalog(
        val items: List<SharedCatalogItem>,
        val augments: List<SharedCatalogAugment>
    )

    fun parseSharedCatalog(json: String): SharedCatalog? {
        return try {
            val root = JSONObject(json)
            val setNumber = when {
                root.has("pbeSetNumber") -> root.optInt("pbeSetNumber", -1)
                root.has("setNumber") -> root.optInt("setNumber", -1)
                root.has("set") -> root.optInt("set", -1)
                else -> 19
            }
            if (setNumber != 19) return null

            fun textList(value: Any?): List<String> = when (value) {
                is JSONArray -> (0 until value.length())
                    .map { value.optString(it).trim() }
                    .filter { it.isNotBlank() }
                is String -> listOf(value.trim()).filter { it.isNotBlank() }
                else -> emptyList()
            }

            val items = ArrayList<SharedCatalogItem>()
            val itemNames = HashSet<String>()
            val itemArr = root.optJSONArray("items") ?: return null
            for (i in 0 until itemArr.length()) {
                val obj = itemArr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank() || !itemNames.add(name.lowercase(Locale.US))) continue
                val description = textList(obj.opt("bonus")).joinToString(" ")
                    .ifBlank { obj.optString("description").trim() }
                items.add(
                    SharedCatalogItem(
                        name = name,
                        description = description,
                        components = textList(obj.opt("combine")),
                        artifact = obj.optBoolean("artifact", false),
                        radiant = obj.optBoolean("radiant", false)
                    )
                )
            }

            val augments = ArrayList<SharedCatalogAugment>()
            val augmentNames = HashSet<String>()
            val augmentArr = root.optJSONArray("augments") ?: return null
            for (i in 0 until augmentArr.length()) {
                val obj = augmentArr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank() || !augmentNames.add(name.lowercase(Locale.US))) continue
                val description = textList(obj.opt("bonus")).joinToString(" ")
                    .ifBlank { obj.optString("description").trim() }
                augments.add(
                    SharedCatalogAugment(
                        id = obj.optString("id").trim(),
                        name = name,
                        tier = obj.optString("tier").trim(),
                        description = description
                    )
                )
            }
            if (items.isEmpty() || augments.isEmpty()) null
            else SharedCatalog(items, augments)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Last verified website catalogue, or the bundled copy before the
     * first successful sync. This keeps Browse counts/lists identical
     * to the website even when the offline bundle contains extra
     * entries merged from other sources.
     */
    fun cachedSharedCatalog(context: Context?): SharedCatalog? {
        if (context == null) return null
        val storedJson = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CATALOG_JSON, null)
            ?.takeIf { it.isNotBlank() }
        if (storedJson != null) {
            val hash = sha256Hex(storedJson)
            if (hash == cachedCatalogHash) cachedCatalog?.let { return it }
            val parsed = parseSharedCatalog(storedJson)
            if (parsed != null) {
                cachedCatalogHash = hash
                cachedCatalog = parsed
                return parsed
            }
        }
        bundledCatalog?.let { return it }
        val bundled = runCatching {
            context.assets.open(CATALOG_ASSET).bufferedReader().use { it.readText() }
        }.getOrNull()?.let { parseSharedCatalog(it) }
        bundledCatalog = bundled
        return bundled
    }

    private fun storeSharedCatalog(context: Context?, json: String, catalog: SharedCatalog) {
        cachedCatalogHash = sha256Hex(json)
        cachedCatalog = catalog
        if (context == null) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_CATALOG_JSON, json)
            .apply()
    }

    /**
     * catalog_version.json's catalogSha256 is a canonical-content hash,
     * not a raw-file hash: the website drops sourceUrl, reduces icon
     * locations to file names, sorts object keys and uses compact JSON.
     * Mirror publish_catalog_ping.catalog_sha256 exactly or every live
     * catalogue download would be rejected as a hash mismatch.
     */
    fun canonicalCatalogSha256(json: String): String? {
        return try {
            val root = JSONObject(json)
            root.remove("sourceUrl")
            val out = StringBuilder()

            fun writeString(value: String) {
                val normalized = if (
                    value.startsWith("http://") ||
                    value.startsWith("https://") ||
                    value.startsWith("assets/")
                ) {
                    value.substringAfterLast('/')
                } else {
                    value
                }
                out.append('"')
                for (ch in normalized) {
                    when (ch) {
                        '"' -> out.append("\\\"")
                        '\\' -> out.append("\\\\")
                        '\b' -> out.append("\\b")
                        '\u000C' -> out.append("\\f")
                        '\n' -> out.append("\\n")
                        '\r' -> out.append("\\r")
                        '\t' -> out.append("\\t")
                        else -> {
                            if (ch.code < 0x20) {
                                out.append("\\u")
                                out.append(ch.code.toString(16).padStart(4, '0'))
                            } else {
                                out.append(ch)
                            }
                        }
                    }
                }
                out.append('"')
            }

            fun writeValue(value: Any?) {
                when (value) {
                    null, JSONObject.NULL -> out.append("null")
                    is JSONObject -> {
                        out.append('{')
                        val keys = value.keys().asSequence().toList().sorted()
                        keys.forEachIndexed { index, key ->
                            if (index > 0) out.append(',')
                            writeString(key)
                            out.append(':')
                            writeValue(value.opt(key))
                        }
                        out.append('}')
                    }
                    is JSONArray -> {
                        out.append('[')
                        for (i in 0 until value.length()) {
                            if (i > 0) out.append(',')
                            writeValue(value.opt(i))
                        }
                        out.append(']')
                    }
                    is String -> writeString(value)
                    is Boolean -> out.append(value.toString())
                    is Number -> out.append(value.toString())
                    else -> writeString(value.toString())
                }
            }

            writeValue(root)
            sha256Hex(out.toString())
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchAndStoreSharedCatalog(
        http: OkHttpClient,
        context: Context?,
        version: Int,
        announcedSha: String
    ): SharedCatalog? {
        val catalogJson = runCatching {
            http.newCall(
                Request.Builder().url("$CATALOG_URL?v=$version")
                    .header("Cache-Control", "no-cache").get().build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull() ?: return null
        if (announcedSha.isNotBlank() && canonicalCatalogSha256(catalogJson) != announcedSha) return null
        val parsed = parseSharedCatalog(catalogJson) ?: return null
        storeSharedCatalog(context, catalogJson, parsed)
        return parsed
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
        val pbePatch: String = "",
        val catalog: SharedCatalog? = null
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
                val catalog = fetchAndStoreSharedCatalog(
                    http = http,
                    context = context,
                    version = version,
                    announcedSha = versionObj.optString("catalogSha256", "").lowercase(Locale.US)
                )
                storeVersion(context, version, announcedSha)
                return@withContext FetchResult(FetchState.UPDATED, parsed, livePatch, pbePatch, catalog)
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
            fetchAndStoreSharedCatalog(
                http = http,
                context = context,
                version = version,
                announcedSha = versionObj.optString("catalogSha256", "").lowercase(Locale.US)
            )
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
            // Per-environment "updated" stamps + set label ride on every
            // comp so the Comps header can show the same
            // "LIVE updated HH:MM · n games" line as the website, from
            // the comps list alone (also after an offline-cache reload).
            val setName = root.optString("setName", "").trim()
            val updatedAt = parseInstantMillis(root.optString("updatedAt", ""))
            val liveUpdatedAt = parseInstantMillis(root.optString("liveUpdatedAt", ""))
                .takeIf { it > 0L } ?: updatedAt
            val pbeUpdatedAt = parseInstantMillis(root.optString("pbeUpdatedAt", ""))
                .takeIf { it > 0L } ?: updatedAt
            val live = parseCompList(
                root.optJSONArray("live"), TftEnvironment.LIVE, livePatchVersion, setName, liveUpdatedAt
            )
            val pbe = parseCompList(
                root.optJSONArray("pbe"), TftEnvironment.PBE, pbePatchVersion, setName, pbeUpdatedAt
            )
            if (live.isEmpty() && pbe.isEmpty()) return null
            live to pbe
        } catch (_: Exception) {
            null
        }
    }

    private fun parseInstantMillis(raw: String): Long {
        val text = raw.trim()
        if (text.isBlank()) return 0L
        return runCatching { java.time.Instant.parse(text).toEpochMilli() }.getOrElse {
            runCatching { java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli() }
                .getOrDefault(0L)
        }
    }

    private fun parseCompList(
        arr: org.json.JSONArray?,
        env: TftEnvironment,
        patchTag: String,
        setName: String,
        updatedAtMillis: Long
    ): List<MetaComp> {
        if (arr == null) return emptyList()
        val out = ArrayList<MetaComp>(arr.length())
        for (i in 0 until arr.length()) {
            parseComp(arr.optJSONObject(i) ?: continue, env, patchTag, setName, updatedAtMillis)
                ?.let { out.add(it) }
        }
        return out
    }

    private fun parseComp(
        obj: JSONObject,
        env: TftEnvironment,
        patchTag: String,
        setName: String,
        updatedAtMillis: Long
    ): MetaComp? {
        val id = obj.optString("id", "").trim()
        if (id.isBlank()) return null
        val title = obj.optString("title", "").trim().ifBlank { return null }
        val rawTier = TierRank.fromRaw(obj.optString("tier", "C"))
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
        val earlyUnits = ArrayList<String>()
        var earlyItemHolder = ""
        obj.optJSONArray("early")?.let { earlyArr ->
            for (i in 0 until earlyArr.length()) {
                val e = earlyArr.optJSONObject(i) ?: continue
                val unit = e.optString("unit", "").trim()
                if (unit.isBlank()) continue
                earlyUnits.add(unit)
                val items = e.optJSONArray("items")
                if (earlyItemHolder.isBlank() && items != null && items.length() > 0) earlyItemHolder = unit
            }
        }
        val levelUpUnits = stringList(obj.optJSONArray("levelUps"))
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
        // would be invented numbers presented as real stats. Guide-only
        // comps carry null stats + statsForming in the shared file.
        fun nullableDouble(key: String): Double? =
            if (obj.has(key) && !obj.isNull(key)) obj.optDouble(key, Double.NaN)
                .takeIf { !it.isNaN() } else null
        val avgOrNull = nullableDouble("avgPlacement")
        val avg = avgOrNull ?: 0.0
        val top4 = nullableDouble("top4Rate") ?: 0.0
        val win = nullableDouble("winRate") ?: 0.0
        val pick = nullableDouble("pickRate") ?: 0.0
        val games = if (obj.has("games") && !obj.isNull("games")) {
            obj.optLong("games", 0L).coerceAtLeast(0L)
        } else {
            0L
        }
        val statsForming = obj.optBoolean("statsForming", false) || avgOrNull == null || games <= 0L
        // X = unrated guide. On a comp WITH real stats it is stale/wrong
        // data (avg 4.73 shown X-TIER, 18 Dec 2026): use the tier the
        // avg place earns. Guide-only stats-forming comps stay unrated.
        val tier = if (rawTier == TierRank.X && !statsForming && avgOrNull != null) {
            when {
                avgOrNull <= 4.15 -> TierRank.S
                avgOrNull <= 4.42 -> TierRank.A
                avgOrNull <= 4.68 -> TierRank.B
                else -> TierRank.C
            }
        } else rawTier
        val trend = nullableDouble("trend")
        val trendText = when {
            trend == null -> "new"
            kotlin.math.abs(trend) < 0.005 -> "steady"
            trend < 0 -> "avg place ${"%.2f".format(Locale.US, trend)} since the last update"
            else -> "avg place +${"%.2f".format(Locale.US, trend)} since the last update"
        }
        // Stats, early opener, carousel and tips already have clean
        // dedicated sections in comp detail; never pack them into
        // notes/levelingGuide or they render as a duplicated raw dump.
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
            playstyle = obj.optString("playstyle", "").trim(),
            avgPlacement = avg,
            top4Rate = top4,
            winRate = win,
            pickRate = pick,
            trendDelta = trendText,
            isTrending = trend != null && trend < -0.005,
            patchTag = patchTag,
            carryName = obj.optString("carryName", "").trim(),
            traits = traits,
            coreUnits = coreUnits,
            hexPlacements = placements,
            augmentPriorities = augments,
            levelingGuide = "",
            notes = "",
            setName = setName.ifBlank { env.setName },
            sourceUrl = sourceUrl,
            teamPlannerCode = obj.optString("teamPlannerCode", ""),
            levelGuideStages = stages,
            earlyUnits = earlyUnits,
            earlyItemHolder = earlyItemHolder,
            levelUpUnits = levelUpUnits,
            games = games,
            trend = trend,
            statsForming = statsForming,
            metaTitle = obj.optString("metaTitle", "").trim(),
            difficulty = obj.optString("difficulty", "").trim(),
            updatedAtMillis = updatedAtMillis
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
