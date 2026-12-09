package com.example.data.network

import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.LocalDate
import java.util.Locale

data class RiotPatchNotesFetchResult(
    val livePatchRecords: List<PatchUpdateRecord>,
    val pbePatchRecords: List<PatchUpdateRecord> = emptyList(),
    val livePatchVersion: String? = null,
    val pbePatchVersion: String? = null,
    val fetchedFromNetwork: Boolean
)

/**
 * Patch notes come ONLY from Riot's official pages: the LIVE article
 * (teamfight-tactics-patch-<major>-<minor>) and the PBE article
 * (teamfight-tactics-patch-<major>-<minor>-pbe). Classification is by
 * the URL slug, so a -pbe article can never appear under LIVE.
 * Only a short summary and a link to Riot's page are kept; the full
 * notes text is Riot's writing and is not reproduced.
 */
class RiotTftPatchNotesFetcher(
    private val client: OkHttpClient = RiotApiClientFactory.publicOkHttp
) {
    fun fetchOfficialPatchNotes(maxArticles: Int = 6): RiotPatchNotesFetchResult {
        val indexHtml = fetchUrl(RIOT_TFT_GAME_UPDATES_URL)
        val candidates = LinkedHashMap<String, PatchArticleLink>()
        if (indexHtml != null) {
            parsePatchArticleLinks(indexHtml).forEach { candidates[it.key] = it }
        }
        // Always probe the next minor's -pbe page (and its LIVE page) so
        // the PBE feed tracks the upcoming patch even before Riot lists
        // it on the index. A 404 simply means "not published yet".
        val highestLive = candidates.values.filter { !it.isPbe }
            .maxByOrNull { parsePatchSortKey(it.version) }
        if (highestLive != null) {
            val m = VERSION_REGEX.find(highestLive.version)
            if (m != null) {
                val major = m.groupValues[1].toInt()
                val nextMinor = m.groupValues[2].toInt() + 1
                listOf(false, true).forEach { pbe ->
                    val link = PatchArticleLink(
                        url = patchUrl(major, nextMinor, pbe),
                        version = "$major.$nextMinor" + if (pbe) "-PBE" else "",
                        isPbe = pbe,
                        title = "Teamfight Tactics patch $major.$nextMinor" + if (pbe) " (PBE)" else "",
                        releaseDate = ""
                    )
                    candidates.putIfAbsent(link.key, link)
                }
            }
        }
        if (candidates.isEmpty()) {
            return RiotPatchNotesFetchResult(emptyList(), emptyList(), null, null, fetchedFromNetwork = false)
        }
        val records = candidates.values.take(maxArticles + 2).mapNotNull { candidate ->
            val html = fetchUrl(candidate.url)
            when {
                html != null -> summaryRecord(candidate, html, published = true)
                candidate.isPbe || !isLiveNow(candidate.version) ->
                    summaryRecord(candidate, null, published = false)
                else -> null
            }
        }.distinctBy { it.environment.name + "_" + normalizePatchVersionKey(it.version) }

        val live = records.filter { it.environment == TftEnvironment.LIVE }
            .sortedByDescending { parsePatchSortKey(it.version) }
        val pbe = records.filter { it.environment == TftEnvironment.PBE }
            .sortedByDescending { parsePatchSortKey(it.version) }
        return RiotPatchNotesFetchResult(
            livePatchRecords = live,
            pbePatchRecords = pbe,
            livePatchVersion = live.firstOrNull()?.version,
            pbePatchVersion = pbe.firstOrNull()?.version,
            fetchedFromNetwork = records.isNotEmpty()
        )
    }

    private fun summaryRecord(
        candidate: PatchArticleLink,
        articleHtml: String?,
        published: Boolean
    ): PatchUpdateRecord {
        val bare = candidate.version.removeSuffix("-PBE")
        val title = articleHtml?.let { H1_REGEX.find(it)?.groupValues?.getOrNull(1) }
            ?.let(::cleanText)?.takeIf { it.isNotBlank() && it.length <= 120 }
            ?: candidate.title
        val releaseDate = articleHtml?.let { META_DATE_REGEX.find(it)?.groupValues?.getOrNull(1)?.take(10) }
            ?: candidate.releaseDate
        return PatchUpdateRecord(
            id = "riot_" + (if (candidate.isPbe) "pbe_" else "live_") + normalizePatchVersionKey(bare),
            environment = if (candidate.isPbe) TftEnvironment.PBE else TftEnvironment.LIVE,
            version = candidate.version,
            title = title,
            releaseDate = releaseDate,
            isMajorPatch = bare.isNotEmpty() && !bare.last().isLetter(),
            headline = if (published && !candidate.isPbe && !isLiveNow(candidate.version)) {
                // Notes out before go-live: show them as NEXT (the LIVE
                // label itself is gated in MetaRepository), so the app
                // matches the website and can notify on publication.
                "Official patch $bare notes are published — the patch goes live " +
                    (goLiveDate(candidate.version) ?: "soon") +
                    ". Read the full notes on Riot's site."
            } else if (published) {
                "Official patch $bare notes are published — read the full notes on Riot's site."
            } else {
                "Official patch $bare notes aren't published yet — they will appear on Riot's site when they land."
            },
            highlights = emptyList(),
            balanceChanges = emptyList(),
            trendingCompIds = emptyList(),
            sourceUrl = candidate.url
        )
    }

    private fun fetchUrl(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-GB,en;q=0.9")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) null
                else resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    internal data class PatchArticleLink(
        val url: String,
        val version: String,
        val isPbe: Boolean,
        val title: String,
        val releaseDate: String
    ) {
        val key: String get() = (if (isPbe) "pbe_" else "live_") + normalizePatchVersionKey(version)
    }

    internal fun parsePatchArticleLinks(indexHtml: String): List<PatchArticleLink> {
        val links = LinkedHashMap<String, PatchArticleLink>()
        for (match in PATCH_ARTICLE_URL_REGEX.findAll(indexHtml)) {
            val rawPath = match.groupValues[1].trim().replace("\\/", "/")
            val slug = SLUG_REGEX.find(rawPath) ?: continue
            val major = slug.groupValues[1].toIntOrNull() ?: continue
            val minor = slug.groupValues[2].toIntOrNull() ?: continue
            val letter = slug.groupValues.getOrNull(3).orEmpty().lowercase(Locale.US)
            // The -pbe slug suffix is the classification: never dropped.
            val isPbe = slug.groupValues.getOrNull(4)?.isNotBlank() == true
            val bare = "$major.$minor$letter"
            val link = PatchArticleLink(
                url = patchUrl(major, minor, isPbe, letter),
                version = bare + if (isPbe) "-PBE" else "",
                isPbe = isPbe,
                title = "Teamfight Tactics patch $bare" + if (isPbe) " (PBE)" else "",
                releaseDate = ""
            )
            links.putIfAbsent(link.key, link)
        }
        return links.values.sortedWith(compareByDescending { parsePatchSortKey(it.version) })
    }

    private fun cleanText(raw: String): String = raw
        .replace(HTML_TAG_REGEX, " ")
        .replace("&amp;", "&").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&quot;", "\"").replace("&nbsp;", " ")
        .replace(WHITESPACE_REGEX, " ").trim()

    companion object {
        const val RIOT_TFT_GAME_UPDATES_URL = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/"

        // Scheduled LIVE go-live dates: notes publishing early must not
        // flip a patch into the LIVE feed before this date.
        private val PATCH_GO_LIVE = mapOf("19.2" to "2026-12-15")

        fun goLiveDate(version: String): String? =
            PATCH_GO_LIVE[version.removeSuffix("-PBE").trim()]

        fun isLiveNow(version: String): Boolean {
            val bare = version.removeSuffix("-PBE").trim()
            val go = PATCH_GO_LIVE[bare] ?: return true
            return LocalDate.now().toString() >= go
        }

        fun patchUrl(major: Int, minor: Int, isPbe: Boolean, letter: String = ""): String =
            "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/" +
                "teamfight-tactics-patch-$major-$minor$letter" + (if (isPbe) "-pbe" else "") + "/"

        fun normalizePatchVersionKey(version: String): String =
            version.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

        fun parsePatchSortKey(version: String): Int {
            val match = VERSION_REGEX.find(version) ?: return 0
            val major = match.groupValues[1].toIntOrNull() ?: 0
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            val letter = match.groupValues.getOrNull(3)?.lowercase(Locale.US)?.firstOrNull()
            val letterScore = if (letter != null && letter in 'a'..'z') (letter - 'a') + 1 else 0
            return major * 10_000 + minor * 100 + letterScore
        }

        private val VERSION_REGEX = Regex("""(\d+)\.(\d+)([a-z])?""", RegexOption.IGNORE_CASE)
        private val PATCH_ARTICLE_URL_REGEX = Regex(
            """(?:https://teamfighttactics\.leagueoflegends\.com)?(/en-us/news/game-updates/teamfight-tactics-patch-[0-9]+-[0-9]+[a-z]?(?:-pbe)?/?)""",
            RegexOption.IGNORE_CASE
        )
        private val SLUG_REGEX = Regex(
            """patch-(\d+)-(\d+)([a-z])?(-pbe)?(?:/|$)""",
            RegexOption.IGNORE_CASE
        )
        private val H1_REGEX = Regex("""<h1[^>]*>(.*?)</h1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val META_DATE_REGEX = Regex(
            """(?:datePublished|article:published_time)["'\s:=]+["']?(\d{4}-\d{2}-\d{2})""",
            RegexOption.IGNORE_CASE
        )
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val WHITESPACE_REGEX = Regex("""\s+""")
    }
}
