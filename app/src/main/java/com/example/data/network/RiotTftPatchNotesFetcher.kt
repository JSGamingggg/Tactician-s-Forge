package com.example.data.network

import com.example.data.model.BalanceChangeEntry
import com.example.data.model.DeltaType
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class RiotPatchNotesFetchResult(
    val livePatchRecords: List<PatchUpdateRecord>,
    val fetchedFromNetwork: Boolean
)

/**
 * Fetches official Teamfight Tactics Patch Notes directly from Riot's official
 * TFT Game Updates hub (https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/)
 * so newly released patches automatically appear in the Patches tab to read through
 * even before third-party trackers publish diffs, and enrich existing patch records.
 */
class RiotTftPatchNotesFetcher(
    private val client: OkHttpClient = RiotApiClientFactory.publicOkHttp
) {
    fun fetchOfficialPatchNotes(maxArticles: Int = 3): RiotPatchNotesFetchResult {
        val indexHtml = fetchUrl(RIOT_TFT_GAME_UPDATES_URL)
            ?: return RiotPatchNotesFetchResult(emptyList(), fetchedFromNetwork = false)

        val candidates = parsePatchArticleLinks(indexHtml).take(maxArticles)
        if (candidates.isEmpty()) {
            return RiotPatchNotesFetchResult(emptyList(), fetchedFromNetwork = false)
        }

        val futures = candidates.map { candidate ->
            FETCH_POOL.submit(Callable {
                val articleHtml = runCatching { fetchUrl(candidate.url) }.getOrNull()
                if (articleHtml != null) {
                    parseOfficialPatchArticle(candidate, articleHtml)
                } else {
                    buildFallbackRecord(candidate)
                }
            })
        }

        val records = futures.mapNotNull { fut ->
            runCatching { fut.get() }.getOrNull()
        }.distinctBy { normalizePatchVersionKey(it.version) }

        return RiotPatchNotesFetchResult(
            livePatchRecords = records,
            fetchedFromNetwork = records.isNotEmpty()
        )
    }

    private fun fetchUrl(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    internal data class PatchArticleLink(
        val url: String,
        val version: String,
        val title: String,
        val releaseDate: String
    )

    internal fun parsePatchArticleLinks(indexHtml: String): List<PatchArticleLink> {
        val links = LinkedHashMap<String, PatchArticleLink>()

        // Match both href="/en-us/news/game-updates/teamfight-tactics-patch-19-1-notes/" and absolute URLs / JSON URLs
        for (match in PATCH_ARTICLE_URL_REGEX.findAll(indexHtml)) {
            val rawPath = match.groupValues[1].trim().replace("\\/", "/")
            val fullUrl = if (rawPath.startsWith("http", ignoreCase = true)) {
                rawPath
            } else {
                "https://teamfighttactics.leagueoflegends.com/${rawPath.trimStart('/')}"
            }
            val version = extractVersionFromSlugOrText(rawPath) ?: continue
            val normVer = normalizePatchVersionKey(version)
            if (links.containsKey(normVer)) continue

            val forwardEnd = (match.range.last + 260).coerceAtMost(indexHtml.length)
            val forwardWindow = indexHtml.substring(match.range.first, forwardEnd)
            val backwardStart = (match.range.first - 140).coerceAtLeast(0)
            val backwardWindow = indexHtml.substring(backwardStart, match.range.first)
            val dateText = DATE_ISO_REGEX.find(forwardWindow)?.groupValues?.getOrNull(1)
                ?: DATE_HUMAN_REGEX.find(forwardWindow)?.value
                ?: DATE_ISO_REGEX.findAll(backwardWindow).lastOrNull()?.groupValues?.getOrNull(1)
                ?: DATE_HUMAN_REGEX.findAll(backwardWindow).lastOrNull()?.value
                ?: "Official Release"

            links[normVer] = PatchArticleLink(
                url = fullUrl,
                version = version,
                title = "TFT Patch $version Notes",
                releaseDate = dateText
            )
        }

        return links.values.sortedWith(compareByDescending { parsePatchSortKey(it.version) })
    }

    internal fun parseOfficialPatchArticle(
        candidate: PatchArticleLink,
        articleHtml: String
    ): PatchUpdateRecord {
        val titleText = H1_REGEX.find(articleHtml)?.groupValues?.getOrNull(1)?.let(::cleanText)
            ?.takeIf { it.isNotBlank() && it.length <= 120 }
            ?: candidate.title

        val version = extractVersionFromSlugOrText(titleText) ?: candidate.version
        val releaseDate = META_DATE_REGEX.find(articleHtml)?.groupValues?.getOrNull(1)?.take(10)
            ?: candidate.releaseDate

        val metaDesc = META_DESC_REGEX.find(articleHtml)?.groupValues?.getOrNull(1)?.let(::cleanText)
            ?.takeIf { it.length in 16..260 }

        val highlights = mutableListOf<String>()
        val balanceChanges = mutableListOf<BalanceChangeEntry>()
        val seenTargets = HashSet<String>()
        var changeIdx = 0

        // Parse headings (h2/h3/h4) and following list items (ul/li) to extract structured balance notes
        val sections = SECTION_HEADER_REGEX.findAll(articleHtml).toList()
        var currentCategory = "System"
        for (i in sections.indices) {
            val heading = cleanText(sections[i].groupValues[2])
            if (heading.isBlank() || heading.length > 90) continue
            val detectedCategory = detectCategoryFromHeading(heading)
            if (detectedCategory != null) {
                currentCategory = detectedCategory
                if (highlights.size < 6 && !highlights.any { it.equals(heading, ignoreCase = true) }) {
                    highlights.add(heading)
                }
            }

            val chunkStart = sections[i].range.last + 1
            val chunkEnd = if (i + 1 < sections.size) {
                sections[i + 1].range.first
            } else {
                (chunkStart + 8000).coerceAtMost(articleHtml.length)
            }
            if (chunkStart >= chunkEnd) continue
            val chunk = articleHtml.substring(chunkStart, chunkEnd)

            // Look for bullet items inside this section
            for (liMatch in LI_REGEX.findAll(chunk)) {
                val line = cleanText(liMatch.groupValues[1])
                if (line.length < 10 || line.length > 340) continue
                if (IGNORED_NAV_TEXT.any { line.contains(it, ignoreCase = true) }) continue

                val arrowMatch = ARROW_REGEX.find(line)
                val colonTarget = line.substringBefore(":").trim()
                val targetName = when {
                    colonTarget.length in 2..40 && line.contains(":") && !colonTarget.contains("http", true) ->
                        colonTarget.removePrefix("New ").trim()
                    heading.length in 2..36 && detectedCategory == null -> heading
                    else -> currentCategory
                }

                val summaryBody = if (line.contains(":") && colonTarget.length in 2..40) {
                    line.substringAfter(":").trim().ifBlank { line }
                } else {
                    line
                }

                val prevVal = sanitizeCompactStat(arrowMatch?.groupValues?.getOrNull(1).orEmpty())
                val nextVal = sanitizeCompactStat(arrowMatch?.groupValues?.getOrNull(2).orEmpty())
                val delta = inferDeltaType(line, prevVal, nextVal)

                val dedupeKey = "${targetName.lowercase(Locale.US)}|${summaryBody.take(48).lowercase(Locale.US)}"
                if (!seenTargets.add(dedupeKey)) continue

                changeIdx++
                balanceChanges.add(
                    BalanceChangeEntry(
                        id = "riot_bc_live_${normalizePatchVersionKey(version)}_$changeIdx",
                        targetName = targetName,
                        category = refineCategory(currentCategory, targetName, line),
                        deltaType = delta,
                        summary = summaryBody.take(300),
                        previousValue = prevVal,
                        newValue = nextVal
                    )
                )
                if (balanceChanges.size >= 80) break
            }
            if (balanceChanges.size >= 80) break
        }

        val buffs = balanceChanges.count { it.deltaType == DeltaType.BUFF }
        val nerfs = balanceChanges.count { it.deltaType == DeltaType.NERF }
        val other = balanceChanges.size - buffs - nerfs
        val statParts = buildList {
            if (buffs > 0) add("$buffs Buff${if (buffs > 1) "s" else ""}")
            if (nerfs > 0) add("$nerfs Nerf${if (nerfs > 1) "s" else ""}")
            if (other > 0) add("$other Adjustment${if (other > 1) "s" else ""}")
        }

        val headline = when {
            metaDesc != null -> metaDesc
            statParts.isNotEmpty() -> "Official Patch $version — ${statParts.joinToString(", ")}"
            else -> "Official Teamfight Tactics Patch $version notes and balance updates."
        }

        val finalHighlights = buildList {
            if (statParts.isNotEmpty()) add("Official Notes: ${statParts.joinToString(", ")}")
            highlights.forEach { if (size < 6) add(it) }
            if (isEmpty()) add("Official Riot Games TFT Patch $version balance updates.")
        }

        val bareVer = version.removeSuffix("-PBE").trim()
        val isMajor = bareVer.isNotEmpty() && !bareVer.last().isLetter()

        return PatchUpdateRecord(
            id = "riot_live_${normalizePatchVersionKey(version)}",
            environment = TftEnvironment.LIVE,
            version = version,
            title = titleText,
            releaseDate = releaseDate,
            isMajorPatch = isMajor,
            headline = headline,
            highlights = finalHighlights,
            balanceChanges = balanceChanges,
            trendingCompIds = emptyList(),
            sourceUrl = candidate.url
        )
    }

    private fun buildFallbackRecord(candidate: PatchArticleLink): PatchUpdateRecord {
        val bareVer = candidate.version.removeSuffix("-PBE").trim()
        return PatchUpdateRecord(
            id = "riot_live_${normalizePatchVersionKey(candidate.version)}",
            environment = TftEnvironment.LIVE,
            version = candidate.version,
            title = candidate.title,
            releaseDate = candidate.releaseDate,
            isMajorPatch = bareVer.isNotEmpty() && !bareVer.last().isLetter(),
            headline = "Official Teamfight Tactics Patch ${candidate.version} notes.",
            highlights = listOf("Official Riot Games Patch ${candidate.version} release"),
            balanceChanges = emptyList(),
            trendingCompIds = emptyList(),
            sourceUrl = candidate.url
        )
    }

    private fun detectCategoryFromHeading(heading: String): String? {
        val lower = heading.lowercase(Locale.US)
        return when {
            lower.contains("champion") || lower.contains("unit") || lower.contains("cost") -> "Champion"
            lower.contains("trait") -> "Trait"
            lower.contains("item") || lower.contains("artifact") || lower.contains("radiant") -> "Item"
            lower.contains("augment") -> "Augment"
            lower.contains("system") || lower.contains("encounter") || lower.contains("portal") ||
                lower.contains("bug") || lower.contains("mid-patch") || lower.contains("b-patch") -> "System"
            else -> null
        }
    }

    private fun refineCategory(currentCategory: String, targetName: String, line: String): String {
        val combined = "$targetName $line".lowercase(Locale.US)
        return when {
            currentCategory != "System" -> currentCategory
            combined.contains("emblem") || combined.contains("artifact") || combined.contains("item") -> "Item"
            combined.contains("augment") || combined.contains("crown") || combined.contains("crest") -> "Augment"
            combined.contains("trait") -> "Trait"
            else -> currentCategory
        }
    }

    private fun inferDeltaType(line: String, prevVal: String, nextVal: String): DeltaType {
        val lower = line.lowercase(Locale.US)
        if (lower.startsWith("new") || lower.contains("added") || lower.contains("introduced")) {
            return DeltaType.NEW
        }
        val prevNums = FIRST_NUMBER_REGEX.findAll(prevVal).mapNotNull { it.value.toDoubleOrNull() }.toList()
        val nextNums = FIRST_NUMBER_REGEX.findAll(nextVal).mapNotNull { it.value.toDoubleOrNull() }.toList()
        val pairCount = minOf(prevNums.size, nextNums.size)
        var changedPrev: Double? = null
        var changedNext: Double? = null
        for (idx in 0 until pairCount) {
            if (prevNums[idx] != nextNums[idx]) {
                changedPrev = prevNums[idx]
                changedNext = nextNums[idx]
                break
            }
        }
        if (changedPrev != null && changedNext != null) {
            val isManaCost = lower.contains("mana") && !lower.contains("mana per") && !lower.contains("mana regen")
            val isCooldown = lower.contains("cooldown")
            return if (isManaCost || isCooldown) {
                if (changedNext < changedPrev) DeltaType.BUFF else DeltaType.NERF
            } else {
                if (changedNext > changedPrev) DeltaType.BUFF else DeltaType.NERF
            }
        }
        return when {
            lower.contains("buff") || lower.contains("increased") -> DeltaType.BUFF
            lower.contains("nerf") || lower.contains("reduced") || lower.contains("decreased") || lower.contains("removed") -> DeltaType.NERF
            else -> DeltaType.ADJUST
        }
    }

    private fun extractVersionFromSlugOrText(raw: String): String? {
        val slugMatch = SLUG_VERSION_REGEX.find(raw)
        if (slugMatch != null) {
            val major = slugMatch.groupValues[1]
            val minor = slugMatch.groupValues[2]
            val suffix = slugMatch.groupValues.getOrNull(3).orEmpty().lowercase(Locale.US)
            return "$major.$minor$suffix"
        }
        val dotMatch = DOT_VERSION_REGEX.find(raw) ?: return null
        return dotMatch.value.lowercase(Locale.US)
    }

    private fun sanitizeCompactStat(raw: String): String {
        val cleaned = cleanText(raw)
        if (cleaned.isBlank() || cleaned.length > 26) return ""
        if (cleaned.split(' ').count { it.isNotBlank() } > 3) return ""
        return cleaned
    }

    private fun cleanText(raw: String): String {
        return raw
            .replace(HTML_TAG_REGEX, " ")
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&rarr;", "→")
            .replace("&gt;", ">")
            .replace("&lt;", "<")
            .replace("&nbsp;", " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    companion object {
        const val RIOT_TFT_GAME_UPDATES_URL = "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/"

        fun normalizePatchVersionKey(version: String): String =
            version.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

        /**
         * Returns a comparable integer sort key so newer patches always sort first:
         * e.g. 19.2 -> 19_02_00, 19.1b -> 19_01_02, 19.1 -> 19_01_00, 18.7 -> 18_07_00.
         */
        fun parsePatchSortKey(version: String): Int {
            val match = Regex("""(\d+)\.(\d+)([a-z])?""", RegexOption.IGNORE_CASE).find(version)
                ?: return 0
            val major = match.groupValues[1].toIntOrNull() ?: 0
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            val letter = match.groupValues.getOrNull(3)?.lowercase(Locale.US)?.firstOrNull()
            val letterScore = if (letter != null && letter in 'a'..'z') (letter - 'a') + 1 else 0
            return major * 10_000 + minor * 100 + letterScore
        }

        private val PATCH_ARTICLE_URL_REGEX = Regex(
            """(?:https://teamfighttactics\.leagueoflegends\.com)?(/en-us/news/game-updates/teamfight-tactics-patch-[0-9]+-[0-9]+[a-z]?-[a-z0-9-]*/?)""",
            RegexOption.IGNORE_CASE
        )
        private val SLUG_VERSION_REGEX = Regex(
            """patch-(\d{2})-(\d{1,2})([a-z])?(?:-|/|$)""",
            RegexOption.IGNORE_CASE
        )
        private val DOT_VERSION_REGEX = Regex(
            """\b(?:1[3-9]|2[0-9])\.\d{1,2}[a-z]?\b""",
            RegexOption.IGNORE_CASE
        )
        private val DATE_ISO_REGEX = Regex("""(\d{4}-\d{2}-\d{2})""")
        private val DATE_HUMAN_REGEX = Regex(
            """(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4}""",
            RegexOption.IGNORE_CASE
        )
        private val H1_REGEX = Regex(
            """<h1[^>]*>(.*?)</h1>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val META_DATE_REGEX = Regex(
            """(?:datePublished|article:published_time)["'\s:=]+["']?(\d{4}-\d{2}-\d{2})""",
            RegexOption.IGNORE_CASE
        )
        private val META_DESC_REGEX = Regex(
            """<meta[^>]*name=["']description["'][^>]*content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val SECTION_HEADER_REGEX = Regex(
            """<(h[234])[^>]*>(.*?)</\1>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val LI_REGEX = Regex(
            """<li[^>]*>(.*?)</li>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val ARROW_REGEX = Regex("""([0-9.%+/\-]+)\s*(?:⇒|→|->|»)\s*([0-9.%+/\-]+)""")
        private val FIRST_NUMBER_REGEX = Regex("""\d+(?:\.\d+)?""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val WHITESPACE_REGEX = Regex("""\s+""")
        private val IGNORED_NAV_TEXT = listOf(
            "privacy notice",
            "terms of service",
            "cookie preferences",
            "sign in",
            "play now"
        )
        private val FETCH_POOL = Executors.newFixedThreadPool(3) { runnable ->
            Thread(runnable, "riot-patch-io").apply { isDaemon = true }
        }
    }
}
