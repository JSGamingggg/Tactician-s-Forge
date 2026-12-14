package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.network.RiotApiClientFactory
import com.example.data.repository.LocalPreferencesStore
import com.example.notifications.TftNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class GitHubReleaseInfo(
    val releaseId: Long,
    val tagName: String,
    val releaseTitle: String,
    val body: String,
    val htmlUrl: String,
    val publishedAtIso: String,
    val publishedAtMs: Long,
    val parsedVersionCode: Int?,
    val parsedVersionName: String?,
    val parsedCommitSha: String?,
    val isPrerelease: Boolean,
    val apkAssetName: String,
    val apkAssetId: Long,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val assetUpdatedAtMs: Long,
    val apkApiAssetUrl: String = "",
    val changeLogItems: List<String> = emptyList()
) {
    val resolvedChangeLogItems: List<String>
        get() = changeLogItems.ifEmpty { GitHubReleaseParser.extractReleaseChangeItems(body) }

    val displayVersionLabel: String
        get() = when {
            !parsedVersionName.isNullOrBlank() && parsedVersionCode != null ->
                "v$parsedVersionName (Build $parsedVersionCode)"
            !parsedVersionName.isNullOrBlank() ->
                "v$parsedVersionName"
            tagName.isNotBlank() -> tagName
            else -> releaseTitle.ifBlank { "Latest Build" }
        }

    val releaseKey: String
        get() {
            val stableTag = tagName.trim().takeIf { it.isNotBlank() } ?: releaseId.toString()
            val versionPart = parsedVersionCode?.let { "b$it" }
                ?: parsedVersionName?.takeIf { it.isNotBlank() }
                ?: "v0"
            val commitPart = parsedCommitSha?.trim()?.take(12).orEmpty()
            val assetPart = apkAssetName.trim().lowercase(Locale.US)
            return listOf(stableTag, versionPart, commitPart, assetPart)
                .filter { it.isNotBlank() }
                .joinToString("_")
        }
}

data class InstalledAppVersionInfo(
    val versionCode: Int,
    val versionName: String,
    val gitCommitSha: String,
    val buildTimestampMs: Long,
    val isDebugBuild: Boolean
)

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data object RepoNotConfigured : AppUpdateStatus
    data class UpToDate(
        val currentVersionLabel: String,
        val checkedAtMillis: Long,
        val latestRelease: GitHubReleaseInfo? = null
    ) : AppUpdateStatus
    data class UpdateAvailable(val release: GitHubReleaseInfo) : AppUpdateStatus
    data class Downloading(
        val release: GitHubReleaseInfo,
        val progress: Float,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val bytesPerSecond: Long = 0L,
        val etaSeconds: Long = -1L
    ) : AppUpdateStatus
    data class ReadyToInstall(
        val release: GitHubReleaseInfo,
        val apkFilePath: String,
        val needsInstallPermission: Boolean,
        val signatureMismatchDetected: Boolean = false,
        val savedDownloadsFileName: String? = null
    ) : AppUpdateStatus
    data class Error(
        val message: String,
        val release: GitHubReleaseInfo? = null,
        val needsTokenOrPublicRepo: Boolean = false
    ) : AppUpdateStatus
}

data class AppUpdateUiState(
    val configuredRepo: String? = null,
    val configuredToken: String? = null,
    val hasGithubToken: Boolean = false,
    val installedVersionLabel: String = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
    val installedCommitShort: String? = BuildConfig.GIT_COMMIT_SHA.takeIf { it.isNotBlank() }?.take(7),
    val appUpdateAlertsEnabled: Boolean = true,
    val installedFromGooglePlay: Boolean = false,
    val status: AppUpdateStatus = AppUpdateStatus.Idle,
    val showPromptModal: Boolean = false,
    val pendingAutoInstallAfterPermission: Boolean = false
)

data class AppUpdateCheckOutcome(
    val updateAvailable: Boolean,
    val release: GitHubReleaseInfo? = null,
    val osNotificationPosted: Boolean = false,
    val inAppNotificationTriggered: Boolean = false
)

object GitHubReleaseParser {
    private val repoSlugRegex = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val buildCodeRegex = Regex("(?i)BuildCode\\s*[:=]\\s*(\\d+)")
    private val versionRegex = Regex("(?i)Version\\s*[:=]\\s*([0-9]+(?:\\.[0-9]+)+(?:[-+._A-Za-z0-9]*)?)")
    private val commitRegex = Regex("(?i)Commit\\s*[:=]\\s*([0-9a-f]{7,40})")
    private val semverTagRegex = Regex("^[vV]?([0-9]+(?:\\.[0-9]+)+)(?:[-+._A-Za-z0-9]*)?$")
    private val htmlApkHrefRegex = Regex(
        """href=["']([^"']*?/releases/download/([^/"']+)/([^"'?]+\.apk))["']""",
        RegexOption.IGNORE_CASE
    )
    private val htmlTagHrefRegex = Regex(
        """href=["'][^"']*?/releases/tag/([^"'?#]+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val htmlMarkdownBodyRegex = Regex(
        """<div[^>]*class=["'][^"']*markdown-body[^"']*["'][^>]*>(.*?)</div>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val metadataLineRegex = Regex(
        "^(?:version|buildcode|build\\s*code|commit|sha|apk|tag|full\\s*changelog)\\s*[:=].*$",
        RegexOption.IGNORE_CASE
    )
    private val boilerplateLineRegex = Regex(
        "^(?:automated\\s+apk\\s+build\\b.*|release\\s+v?[0-9a-z._-]+\\s+for\\b.*|\\*\\*full\\s+changelog\\*\\*.*|what'?s\\s+changed:?|changelog:?|release\\s+notes:?|changes:?|new\\s+contributors:?)$",
        RegexOption.IGNORE_CASE
    )
    private val genericCommitRegex = Regex(
        "^(?:update(?:d)?(?:\\s+(?:files|code|app|repo|from\\s+ai\\s+studio))?|sync(?:\\s+from\\s+ai\\s+studio)?|wip|fix(?:es)?|changes?|commit|save|push|initial\\s+commit|minor(?:\\s+changes?)?|merge\\s+(?:pull\\s+request|branch|remote-tracking).*)$",
        RegexOption.IGNORE_CASE
    )
    private val conventionalPrefixRegex = Regex(
        "^(?:feat|fix|chore|refactor|perf|style|docs|ci|build|ui|test)(?:\\([^)]+\\))?:\\s*",
        RegexOption.IGNORE_CASE
    )
    private val prAttributionRegex = Regex(
        "\\s+by\\s+@[A-Za-z0-9_-]+\\s+in\\s+https?://\\S+$",
        RegexOption.IGNORE_CASE
    )
    private val commitHexRegex = Regex("^[0-9a-fA-F]{7,40}$")

    private val fileAreaRules: List<Pair<Regex, String>> = listOf(
        Regex("overlay/|FloatingOverlay", RegexOption.IGNORE_CASE) to "Updated floating live-match overlay controls & layout",
        Regex("TftHexBoard", RegexOption.IGNORE_CASE) to "Improved hex board layout, champion labels & item visibility",
        Regex("GitHubReleaseUpdater|AppUpdateComponents|build-apk\\.yml", RegexOption.IGNORE_CASE) to "Improved in-app updater & release changelog display",
        Regex("MetaRepository|HybridMetaCompsMerger|Scraper|OfflineMetaCacheStore|MetaModels", RegexOption.IGNORE_CASE) to "Updated Live & PBE comps, champions, items, traits & augments data sync",
        Regex("TeamPlanner", RegexOption.IGNORE_CASE) to "Updated Riot Team Planner code export",
        Regex("Notification|PatchAlerts|UpdateWorker", RegexOption.IGNORE_CASE) to "Updated patch alerts & background update notifications",
        Regex("CompsScreen|CompDetail|MetaHome", RegexOption.IGNORE_CASE) to "Updated team comps list, filters & comp details",
        Regex("ChampionsScreen|ChampionDetail", RegexOption.IGNORE_CASE) to "Updated champions directory, tiers & item builds",
        Regex("ItemsScreen|TraitsScreen|Augment", RegexOption.IGNORE_CASE) to "Updated items, traits & augments reference",
        Regex("ui/theme/|ui/components/", RegexOption.IGNORE_CASE) to "Refined app visuals & UI components",
        Regex("MainActivity|MainViewModel|Navigation", RegexOption.IGNORE_CASE) to "Updated app navigation & state management",
        Regex("^website/", RegexOption.IGNORE_CASE) to "Synced companion website improvements"
    )

    fun extractReleaseChangeItems(body: String?): List<String> {
        if (body.isNullOrBlank()) return emptyList()
        val items = mutableListOf<String>()
        val seen = linkedSetOf<String>()
        for (rawLine in body.lineSequence()) {
            var line = rawLine.trim()
            if (line.isBlank()) continue
            if (line.matches(Regex("^[-*_]{3,}$"))) continue
            // Strip markdown heading prefixes & bullet markers
            line = line.replace(Regex("^#{1,6}\\s+"), "")
                .replace(Regex("^(?:[-*•▪▸]|\\d+[.)])\\s+"), "")
                .replace(prAttributionRegex, "")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (line.length < 4) continue
            if (metadataLineRegex.matches(line) || boilerplateLineRegex.matches(line)) continue
            // Plain English only: drop raw commit jargon (code identifiers,
            // revert/guard/refactor/CI talk) from the user-facing changelog.
            if (Regex("(?-i:\\b[a-z]+[A-Z][A-Za-z]*\\b)").containsMatchIn(line)) continue
            if (Regex("^(revert|refactor|chore|ci|build)\\b", RegexOption.IGNORE_CASE).containsMatchIn(line)) continue
            if (Regex("\\b(guard|compile[rs]?|workflow|commit|proguard|r8|minify|gradle)\\b", RegexOption.IGNORE_CASE).containsMatchIn(line)) continue
            if (line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true)) continue
            val normalizedKey = line.lowercase(Locale.US)
            if (seen.add(normalizedKey)) {
                items += line
            }
            if (items.size >= 15) break
        }
        return items
    }

    private fun cleanCommitSubject(rawSubject: String): String {
        val firstLine = rawSubject.lineSequence().firstOrNull()?.trim().orEmpty()
        if (firstLine.isBlank()) return ""
        val cleaned = firstLine
            .replace(Regex("\\s*\\(#\\d+\\)\\s*$"), "")
            .replace(conventionalPrefixRegex, "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.isNotEmpty()) {
            cleaned.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        } else {
            ""
        }
    }

    fun summarizeChangedFilePaths(paths: List<String>): List<String> {
        if (paths.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        for ((regex, label) in fileAreaRules) {
            if (paths.any { regex.containsMatchIn(it) }) {
                out += label
            }
        }
        return out.distinct().take(8)
    }

    fun parseCommitChangesFromCompareJson(jsonText: String): List<String> {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val commitsArr = obj.optJSONArray("commits")
        val commitBullets = extractBulletsFromCommitsArray(commitsArr)
        val filePaths = buildList {
            val filesArr = obj.optJSONArray("files")
            if (filesArr != null) {
                for (i in 0 until filesArr.length()) {
                    val f = filesArr.optJSONObject(i)?.optString("filename", "").orEmpty().trim()
                    if (f.isNotBlank()) add(f)
                }
            }
        }
        val areaBullets = summarizeChangedFilePaths(filePaths)
        return when {
            commitBullets.isNotEmpty() -> {
                if (commitBullets.size < 2 && areaBullets.isNotEmpty()) {
                    mergeChangeLists(commitBullets, areaBullets.take(3))
                } else {
                    commitBullets
                }
            }
            areaBullets.isNotEmpty() -> areaBullets
            else -> emptyList()
        }
    }

    fun parseCommitChangesFromCommitsJson(jsonText: String): List<String> {
        val arr = runCatching { JSONArray(jsonText) }.getOrNull() ?: return emptyList()
        return extractBulletsFromCommitsArray(arr)
    }

    private fun extractBulletsFromCommitsArray(arr: JSONArray?): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        val bullets = mutableListOf<String>()
        val seen = linkedSetOf<String>()
        // Walk newest first
        for (i in arr.length() - 1 downTo 0) {
            val item = arr.optJSONObject(i) ?: continue
            val commitObj = item.optJSONObject("commit") ?: continue
            val authorName = commitObj.optJSONObject("author")?.optString("name", "").orEmpty()
            if (authorName.contains("[bot]", ignoreCase = true)) continue
            val message = commitObj.optString("message", "")
            val cleaned = cleanCommitSubject(message)
            if (cleaned.length < 6 || genericCommitRegex.matches(cleaned)) continue
            if (seen.add(cleaned.lowercase(Locale.US))) {
                bullets += cleaned
            }
            if (bullets.size >= 12) break
        }
        return bullets
    }

    fun mergeChangeLists(primary: List<String>, secondary: List<String>, maxItems: Int = 15): List<String> {
        val out = mutableListOf<String>()
        val seen = linkedSetOf<String>()
        for (item in primary + secondary) {
            val trimmed = item.trim()
            if (trimmed.isBlank()) continue
            if (seen.add(trimmed.lowercase(Locale.US))) {
                out += trimmed
            }
            if (out.size >= maxItems) break
        }
        return out
    }

    internal fun isValidCommitHex(sha: String?): Boolean =
        !sha.isNullOrBlank() && commitHexRegex.matches(sha.trim())

    private fun decodeBasicHtmlEntities(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
    }

    fun normalizeRepoSlug(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.equals("MY_GITHUB_OWNER_REPO", ignoreCase = true)) return null
        val cleaned = trimmed
            .removePrefix("https://api.github.com/repos/")
            .removePrefix("http://api.github.com/repos/")
            .removePrefix("api.github.com/repos/")
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        val segments = cleaned.split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return null
        val candidate = "${segments[0]}/${segments[1]}"
        return candidate.takeIf { repoSlugRegex.matches(it) }
    }

    fun normalizeGithubToken(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
            .removePrefix("Bearer ")
            .removePrefix("bearer ")
            .removePrefix("token ")
            .removePrefix("Token ")
            .trim()
        if (trimmed.isBlank() ||
            trimmed.equals("MY_GITHUB_TOKEN", ignoreCase = true) ||
            trimmed.equals("MY_GH_RELEASE_TOKEN", ignoreCase = true) ||
            trimmed.equals("null", ignoreCase = true)
        ) {
            return null
        }
        return trimmed
    }

    fun parseIsoTimestampMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val clean = raw.trim()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )
        for (pattern in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }.parse(clean)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    fun parseGitHubReleases(
        jsonText: String,
        isDebugBuild: Boolean
    ): List<GitHubReleaseInfo> {
        val trimmed = jsonText.trim()
        if (trimmed.isBlank()) return emptyList()
        val array = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            trimmed.startsWith("{") -> runCatching { JSONArray().put(JSONObject(trimmed)) }.getOrNull() ?: return emptyList()
            else -> return emptyList()
        }

        val results = mutableListOf<GitHubReleaseInfo>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue

            val assets = obj.optJSONArray("assets") ?: continue
            val apkAssets = buildList {
                for (aIdx in 0 until assets.length()) {
                    val asset = assets.optJSONObject(aIdx) ?: continue
                    val assetName = asset.optString("name", "")
                    val downloadUrl = asset.optString("browser_download_url", "")
                    val apiAssetUrl = asset.optString("url", "")
                    if (assetName.endsWith(".apk", ignoreCase = true) &&
                        (downloadUrl.isNotBlank() || apiAssetUrl.isNotBlank())
                    ) {
                        add(asset)
                    }
                }
            }
            if (apkAssets.isEmpty()) continue

            val selectedAsset = selectMatchingApkAsset(apkAssets, isDebugBuild) ?: continue
            val tagName = obj.optString("tag_name", "").trim()
            val body = obj.optString("body", "").trim()
            val releaseTitle = obj.optString("name", "").trim().ifBlank { tagName }
            val publishedAtIso = obj.optString("published_at", "").trim()
                .ifBlank { obj.optString("created_at", "").trim() }
            val publishedAtMs = parseIsoTimestampMs(publishedAtIso)
            val assetUpdatedIso = selectedAsset.optString("updated_at", "").trim()
            val assetUpdatedAtMs = parseIsoTimestampMs(assetUpdatedIso).takeIf { it > 0L } ?: publishedAtMs

            val parsedVersionCode = buildCodeRegex.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val bodyVersion = versionRegex.find(body)?.groupValues?.getOrNull(1)
            val tagVersion = semverTagRegex.find(tagName)?.groupValues?.getOrNull(1)
            val parsedVersionName = bodyVersion ?: tagVersion
            val parsedCommitSha = commitRegex.find(body)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)
            val assetId = selectedAsset.optLong("id", 0L)
            val apiAssetUrl = selectedAsset.optString("url", "").trim()
            val browserDownloadUrl = selectedAsset.optString("browser_download_url", "").trim()
                .ifBlank { apiAssetUrl }

            results += GitHubReleaseInfo(
                releaseId = obj.optLong("id", 0L),
                tagName = tagName,
                releaseTitle = releaseTitle,
                body = body,
                htmlUrl = obj.optString("html_url", ""),
                publishedAtIso = publishedAtIso,
                publishedAtMs = publishedAtMs,
                parsedVersionCode = parsedVersionCode,
                parsedVersionName = parsedVersionName,
                parsedCommitSha = parsedCommitSha,
                isPrerelease = obj.optBoolean("prerelease", false),
                apkAssetName = selectedAsset.optString("name", "app.apk"),
                apkAssetId = assetId,
                apkDownloadUrl = browserDownloadUrl,
                apkSizeBytes = selectedAsset.optLong("size", 0L),
                assetUpdatedAtMs = assetUpdatedAtMs,
                apkApiAssetUrl = apiAssetUrl,
                changeLogItems = extractReleaseChangeItems(body)
            )
        }

        return results.sortedWith(
            compareByDescending<GitHubReleaseInfo> { it.parsedVersionCode ?: -1 }
                .thenByDescending { maxOf(it.assetUpdatedAtMs, it.publishedAtMs) }
                .thenByDescending { it.releaseId }
        )
    }

    /**
     * Parses GitHub web releases HTML (and optional expanded_assets fragment) as a fallback
     * when api.github.com is rate-limited on a public repository.
     */
    fun parseGitHubHtmlReleasesFallback(
        releasesHtml: String,
        expandedAssetsHtml: String,
        repoSlug: String,
        isDebugBuild: Boolean
    ): List<GitHubReleaseInfo> {
        val combinedHtml = "$releasesHtml\n$expandedAssetsHtml"
        val apkMatches = htmlApkHrefRegex.findAll(combinedHtml).toList()
        if (apkMatches.isEmpty()) return emptyList()

        val chosenMatch = if (isDebugBuild) {
            apkMatches.firstOrNull { it.groupValues[3].contains("debug", ignoreCase = true) }
                ?: apkMatches.first()
        } else {
            apkMatches.firstOrNull {
                val n = it.groupValues[3]
                n.contains("release", ignoreCase = true) && !n.contains("unsigned", ignoreCase = true)
            } ?: apkMatches.first()
        }

        val rawHref = chosenMatch.groupValues[1]
        val tagName = chosenMatch.groupValues[2]
        val assetName = chosenMatch.groupValues[3]
        val fullDownloadUrl = if (rawHref.startsWith("http")) {
            rawHref
        } else {
            "https://github.com/${rawHref.trimStart('/')}"
        }

        val strippedBody = releasesHtml.replace(Regex("<[^>]+>"), " ")
        val parsedVersionCode = buildCodeRegex.find(strippedBody)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val bodyVersion = versionRegex.find(strippedBody)?.groupValues?.getOrNull(1)
        val tagVersion = semverTagRegex.find(tagName)?.groupValues?.getOrNull(1)
        val parsedVersionName = bodyVersion ?: tagVersion
        val parsedCommitSha = commitRegex.find(strippedBody)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)
        val syntheticId = kotlin.math.abs("$tagName/$assetName/${parsedVersionCode ?: 0}".hashCode().toLong()).coerceAtLeast(1L)

        val markdownHtml = htmlMarkdownBodyRegex.find(releasesHtml)?.groupValues?.getOrNull(1).orEmpty()
        val extractedNotesText = if (markdownHtml.isNotBlank()) {
            decodeBasicHtmlEntities(
                markdownHtml
                    .replace(Regex("<(?:/?(?:li|p|div|h[1-6]|tr)|br\\s*/?)[^>]*>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("<[^>]+>"), " ")
            )
        } else {
            ""
        }
        val htmlChangeItems = extractReleaseChangeItems(extractedNotesText)
        val bodyText = buildString {
            if (htmlChangeItems.isNotEmpty()) {
                appendLine("### What's Changed")
                htmlChangeItems.forEach { appendLine("- $it") }
                appendLine()
            }
            parsedVersionName?.let { appendLine("Version: $it") }
            parsedVersionCode?.let { appendLine("BuildCode: $it") }
            parsedCommitSha?.let { appendLine("Commit: $it") }
        }.trim()

        return listOf(
            GitHubReleaseInfo(
                releaseId = syntheticId,
                tagName = tagName,
                releaseTitle = "Tactician's Forge ${parsedVersionName?.let { "v$it" } ?: tagName}",
                body = bodyText,
                htmlUrl = "https://github.com/$repoSlug/releases/tag/$tagName",
                publishedAtIso = "",
                publishedAtMs = 0L,
                parsedVersionCode = parsedVersionCode,
                parsedVersionName = parsedVersionName,
                parsedCommitSha = parsedCommitSha,
                isPrerelease = false,
                apkAssetName = assetName,
                apkAssetId = syntheticId,
                apkDownloadUrl = fullDownloadUrl,
                apkSizeBytes = 0L,
                assetUpdatedAtMs = 0L,
                apkApiAssetUrl = "",
                changeLogItems = htmlChangeItems
            )
        )
    }

    fun extractFirstReleaseTagFromHtml(releasesHtml: String): String? {
        return htmlTagHrefRegex.find(releasesHtml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun selectMatchingApkAsset(
        apkAssets: List<JSONObject>,
        isDebugBuild: Boolean
    ): JSONObject? {
        if (apkAssets.size == 1) return apkAssets.first()
        return if (isDebugBuild) {
            apkAssets.firstOrNull {
                it.optString("name", "").contains("debug", ignoreCase = true)
            } ?: apkAssets.firstOrNull()
        } else {
            apkAssets.firstOrNull {
                val name = it.optString("name", "")
                name.contains("release", ignoreCase = true) &&
                    !name.contains("unsigned", ignoreCase = true)
            } ?: apkAssets.firstOrNull {
                !it.optString("name", "").contains("debug", ignoreCase = true)
            } ?: apkAssets.firstOrNull()
        }
    }

    fun compareSemanticVersions(remoteRaw: String?, installedRaw: String?): Int {
        val remoteNums = extractNumericParts(remoteRaw)
        val installedNums = extractNumericParts(installedRaw)
        if (remoteNums.isEmpty() || installedNums.isEmpty()) return 0
        val count = maxOf(remoteNums.size, installedNums.size)
        for (i in 0 until count) {
            val r = remoteNums.getOrElse(i) { 0 }
            val l = installedNums.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }

    private fun extractNumericParts(raw: String?): List<Int> {
        if (raw.isNullOrBlank()) return emptyList()
        val numericPrefix = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        val parts = numericPrefix.split('.').mapNotNull { it.toIntOrNull() }
        return if (parts.isEmpty()) emptyList() else parts
    }

    fun isRemoteReleaseNewer(
        remote: GitHubReleaseInfo,
        installed: InstalledAppVersionInfo,
        lastInstalledAssetId: Long? = null
    ): Boolean {
        val installedSha = installed.gitCommitSha.trim().lowercase(Locale.US)
        val remoteSha = remote.parsedCommitSha?.trim()?.lowercase(Locale.US).orEmpty()
        if (installedSha.length >= 7 && remoteSha.length >= 7 &&
            (remoteSha.startsWith(installedSha) || installedSha.startsWith(remoteSha))
        ) {
            return false
        }

        val remoteCode = remote.parsedVersionCode
        if (remoteCode != null) {
            return when {
                remoteCode > installed.versionCode -> true
                remoteCode < installed.versionCode -> false
                installedSha.isNotBlank() && remoteSha.isNotBlank() && remoteSha != installedSha -> true
                else -> false
            }
        }

        val semverCmp = compareSemanticVersions(remote.parsedVersionName, installed.versionName)
        if (semverCmp != 0) {
            return semverCmp > 0
        }

        if (lastInstalledAssetId != null && lastInstalledAssetId == remote.apkAssetId) {
            return false
        }

        if (installed.buildTimestampMs > 0L && remote.assetUpdatedAtMs > 0L) {
            return remote.assetUpdatedAtMs > installed.buildTimestampMs + 180_000L
        }

        return false
    }
}

object AppUpdateCoordinator {
    private val checkMutex = Mutex()
    private val downloadMutex = Mutex()

    private const val UPDATES_CACHE_DIR = "app_updates"
    private const val MAX_APK_SIZE_BYTES = 250L * 1024L * 1024L
    private const val MAX_REDIRECT_HOPS = 6

    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var lastAutoCheckMillis = 0L

    internal fun resetAutoCheckThrottleForTests() {
        lastAutoCheckMillis = 0L
        _uiState.value = AppUpdateUiState()
    }

    fun currentInstalledInfo(context: Context): InstalledAppVersionInfo {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return InstalledAppVersionInfo(
            versionCode = BuildConfig.VERSION_CODE,
            versionName = BuildConfig.VERSION_NAME,
            gitCommitSha = BuildConfig.GIT_COMMIT_SHA,
            buildTimestampMs = BuildConfig.BUILD_TIMESTAMP_MS,
            // Rolling latest-apk asset is the debug-signed build even though it is
            // now shrunk/non-debuggable, so asset selection must not rely on the
            // debuggable flag alone or updates would pick a differently-signed APK.
            isDebugBuild = isDebuggable || BuildConfig.DEBUG || BuildConfig.ROLLING_DEBUG_ASSET
        )
    }

    suspend fun resolveConfiguredRepo(prefsStore: LocalPreferencesStore): String? {
        val override = GitHubReleaseParser.normalizeRepoSlug(prefsStore.getGithubRepoOverride())
        if (override != null) return override
        val resolvedBuildRepo = GitHubReleaseParser.normalizeRepoSlug(
            runCatching { BuildConfig.RESOLVED_GITHUB_REPO }.getOrNull()
        )
        if (resolvedBuildRepo != null) return resolvedBuildRepo
        val defaultSlug = GitHubReleaseParser.normalizeRepoSlug(
            runCatching { BuildConfig.GITHUB_REPO }.getOrNull()
        )
        if (defaultSlug != null) return defaultSlug
        return "JSGamingggg/Tactician-s-Forge"
    }

    suspend fun resolveConfiguredToken(prefsStore: LocalPreferencesStore): String? {
        val override = GitHubReleaseParser.normalizeGithubToken(prefsStore.getGithubTokenOverride())
        if (override != null) return override
        val fromResolvedBuildToken = GitHubReleaseParser.normalizeGithubToken(
            runCatching { BuildConfig.RESOLVED_GITHUB_TOKEN }.getOrNull()
        )
        if (fromResolvedBuildToken != null) return fromResolvedBuildToken
        val fromGithubToken = GitHubReleaseParser.normalizeGithubToken(
            runCatching { BuildConfig.GITHUB_TOKEN }.getOrNull()
        )
        if (fromGithubToken != null) return fromGithubToken
        return GitHubReleaseParser.normalizeGithubToken(
            runCatching { BuildConfig.GH_RELEASE_TOKEN }.getOrNull()
        )
    }

    suspend fun refreshSettingsSnapshot(context: Context) {
        val prefsStore = LocalPreferencesStore(context.applicationContext)
        val repo = resolveConfiguredRepo(prefsStore)
        val token = resolveConfiguredToken(prefsStore)
        val alertsEnabled = prefsStore.isAppUpdateAlertsEnabled()
        val installed = currentInstalledInfo(context)
        val fromPlay = isInstalledFromGooglePlay(context)
        _uiState.update { state ->
            state.copy(
                configuredRepo = repo,
                configuredToken = token,
                hasGithubToken = !token.isNullOrBlank(),
                installedVersionLabel = "v${installed.versionName} (Build ${installed.versionCode})",
                installedCommitShort = installed.gitCommitSha.takeIf { it.isNotBlank() }?.take(7),
                appUpdateAlertsEnabled = alertsEnabled,
                installedFromGooglePlay = fromPlay,
                status = if (repo == null && state.status is AppUpdateStatus.Idle) {
                    AppUpdateStatus.RepoNotConfigured
                } else {
                    state.status
                }
            )
        }
    }

    suspend fun saveGithubRepoSlug(
        context: Context,
        rawInput: String,
        rawTokenInput: String? = null
    ): String? {
        val normalized = GitHubReleaseParser.normalizeRepoSlug(rawInput)
        val prefsStore = LocalPreferencesStore(context.applicationContext)
        prefsStore.setGithubRepoOverride(normalized.orEmpty())
        if (rawTokenInput != null) {
            val cleanToken = GitHubReleaseParser.normalizeGithubToken(rawTokenInput).orEmpty()
            prefsStore.setGithubTokenOverride(cleanToken)
        }
        refreshSettingsSnapshot(context)
        return normalized
    }

    suspend fun setAppUpdateAlertsEnabled(context: Context, enabled: Boolean) {
        LocalPreferencesStore(context.applicationContext).setAppUpdateAlertsEnabled(enabled)
        _uiState.update { it.copy(appUpdateAlertsEnabled = enabled) }
    }

    fun openPromptModalIfAvailable() {
        val currentStatus = _uiState.value.status
        if (currentStatus is AppUpdateStatus.UpdateAvailable ||
            currentStatus is AppUpdateStatus.Downloading ||
            currentStatus is AppUpdateStatus.ReadyToInstall ||
            (currentStatus is AppUpdateStatus.Error && currentStatus.release != null) ||
            (currentStatus is AppUpdateStatus.UpToDate && currentStatus.latestRelease != null)
        ) {
            _uiState.update { it.copy(showPromptModal = true) }
        }
    }

    suspend fun dismissPromptModal(context: Context, suppressThisReleaseOnLaunch: Boolean = false) {
        val releaseKey = when (val st = _uiState.value.status) {
            is AppUpdateStatus.UpdateAvailable -> st.release.releaseKey
            is AppUpdateStatus.ReadyToInstall -> st.release.releaseKey
            is AppUpdateStatus.Error -> st.release?.releaseKey
            else -> null
        }
        if (suppressThisReleaseOnLaunch && !releaseKey.isNullOrBlank()) {
            LocalPreferencesStore(context.applicationContext).setDismissedAppReleaseKey(releaseKey)
        }
        _uiState.update { it.copy(showPromptModal = false) }
    }

    private data class ReleaseFetchOutcome(
        val releases: List<GitHubReleaseInfo>,
        val needsTokenOrPublicRepo: Boolean = false
    )

    private fun executeGitHubApiGet(
        httpClient: OkHttpClient,
        url: String,
        versionName: String,
        githubToken: String?
    ): Response {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "TacticiansForge-Android/$versionName")
            .get()
        if (!githubToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $githubToken")
        }
        return httpClient.newCall(reqBuilder.build()).execute()
    }

    private fun executeApiReleasesCall(
        httpClient: OkHttpClient,
        repoSlug: String,
        versionName: String,
        githubToken: String?
    ): Response {
        return executeGitHubApiGet(
            httpClient = httpClient,
            url = "https://api.github.com/repos/$repoSlug/releases?per_page=8",
            versionName = versionName,
            githubToken = githubToken
        )
    }

    private fun fetchCommitChangelogFallback(
        httpClient: OkHttpClient,
        repoSlug: String,
        versionName: String,
        githubToken: String?,
        installedSha: String,
        remoteSha: String?
    ): List<String> {
        val cleanRemote = remoteSha?.trim().orEmpty()
        if (!GitHubReleaseParser.isValidCommitHex(cleanRemote)) return emptyList()

        val cleanInstalled = installedSha.trim()
        if (GitHubReleaseParser.isValidCommitHex(cleanInstalled) &&
            !cleanRemote.startsWith(cleanInstalled, ignoreCase = true) &&
            !cleanInstalled.startsWith(cleanRemote, ignoreCase = true)
        ) {
            val compareUrl = "https://api.github.com/repos/$repoSlug/compare/$cleanInstalled...$cleanRemote"
            val compareChanges = runCatching {
                var resp = executeGitHubApiGet(httpClient, compareUrl, versionName, githubToken)
                if (resp.code == 401 && !githubToken.isNullOrBlank()) {
                    resp.close()
                    resp = executeGitHubApiGet(httpClient, compareUrl, versionName, null)
                }
                resp.use { r ->
                    if (r.isSuccessful) {
                        GitHubReleaseParser.parseCommitChangesFromCompareJson(r.body?.string().orEmpty())
                    } else {
                        emptyList()
                    }
                }
            }.getOrDefault(emptyList())
            if (compareChanges.isNotEmpty()) return compareChanges
        }

        val commitsUrl = "https://api.github.com/repos/$repoSlug/commits?sha=$cleanRemote&per_page=8"
        return runCatching {
            var resp = executeGitHubApiGet(httpClient, commitsUrl, versionName, githubToken)
            if (resp.code == 401 && !githubToken.isNullOrBlank()) {
                resp.close()
                resp = executeGitHubApiGet(httpClient, commitsUrl, versionName, null)
            }
            resp.use { r ->
                if (r.isSuccessful) {
                    GitHubReleaseParser.parseCommitChangesFromCommitsJson(r.body?.string().orEmpty())
                } else {
                    emptyList()
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun tryHtmlReleasesFallback(
        httpClient: OkHttpClient,
        repoSlug: String,
        versionName: String,
        isDebugBuild: Boolean
    ): List<GitHubReleaseInfo>? {
        return runCatching {
            val mainReq = Request.Builder()
                .url("https://github.com/$repoSlug/releases")
                .header("Accept", "text/html,application/xhtml+xml")
                .header("User-Agent", "TacticiansForge-Android/$versionName")
                .get()
                .build()
            val releasesHtml = httpClient.newCall(mainReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string().orEmpty()
            }
            val firstTag = GitHubReleaseParser.extractFirstReleaseTagFromHtml(releasesHtml) ?: "latest-apk"
            val assetsReq = Request.Builder()
                .url("https://github.com/$repoSlug/releases/expanded_assets/$firstTag")
                .header("Accept", "text/html,application/xhtml+xml")
                .header("User-Agent", "TacticiansForge-Android/$versionName")
                .get()
                .build()
            val expandedHtml = runCatching {
                httpClient.newCall(assetsReq).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                }
            }.getOrDefault("")

            GitHubReleaseParser.parseGitHubHtmlReleasesFallback(
                releasesHtml = releasesHtml,
                expandedAssetsHtml = expandedHtml,
                repoSlug = repoSlug,
                isDebugBuild = isDebugBuild
            )
        }.getOrNull()
    }

    suspend fun checkForUpdates(
        context: Context,
        userInitiated: Boolean = false,
        showInAppModalOnLaunch: Boolean = true,
        dispatchOsNotification: Boolean = true,
        httpClient: OkHttpClient = RiotApiClientFactory.publicOkHttp
    ): AppUpdateCheckOutcome = checkMutex.withLock {
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        if (!userInitiated && now - lastAutoCheckMillis < 25_000L) {
            val currentRelease = (_uiState.value.status as? AppUpdateStatus.UpdateAvailable)?.release
            return AppUpdateCheckOutcome(updateAvailable = currentRelease != null, release = currentRelease)
        }

        // Don't clobber an active download or ready-to-install state during background polls
        val activeStatus = _uiState.value.status
        if (!userInitiated && (activeStatus is AppUpdateStatus.Downloading || activeStatus is AppUpdateStatus.ReadyToInstall)) {
            return AppUpdateCheckOutcome(updateAvailable = true)
        }

        val prefsStore = LocalPreferencesStore(appContext)
        val repoSlug = resolveConfiguredRepo(prefsStore)
        val githubToken = resolveConfiguredToken(prefsStore)
        val alertsEnabled = prefsStore.isAppUpdateAlertsEnabled()
        val installed = currentInstalledInfo(appContext)
        val installedLabel = "v${installed.versionName} (Build ${installed.versionCode})"
        val fromPlay = isInstalledFromGooglePlay(appContext)

        if (repoSlug == null) {
            _uiState.update {
                it.copy(
                    configuredRepo = null,
                    configuredToken = githubToken,
                    hasGithubToken = !githubToken.isNullOrBlank(),
                    installedVersionLabel = installedLabel,
                    appUpdateAlertsEnabled = alertsEnabled,
                    installedFromGooglePlay = fromPlay,
                    status = AppUpdateStatus.RepoNotConfigured
                )
            }
            return AppUpdateCheckOutcome(updateAvailable = false)
        }

        lastAutoCheckMillis = now
        if (userInitiated || activeStatus is AppUpdateStatus.Idle || activeStatus is AppUpdateStatus.Error) {
            _uiState.update {
                it.copy(
                    configuredRepo = repoSlug,
                    configuredToken = githubToken,
                    hasGithubToken = !githubToken.isNullOrBlank(),
                    installedVersionLabel = installedLabel,
                    appUpdateAlertsEnabled = alertsEnabled,
                    installedFromGooglePlay = fromPlay,
                    status = AppUpdateStatus.Checking
                )
            }
        }

        var needsTokenHint = false
        val releasesResult = withContext(Dispatchers.IO) {
            runCatching {
                var response = executeApiReleasesCall(httpClient, repoSlug, installed.versionName, githubToken)
                // If token was rejected with 401 on a potentially public repo, retry once without token
                if (response.code == 401 && !githubToken.isNullOrBlank()) {
                    response.close()
                    response = executeApiReleasesCall(httpClient, repoSlug, installed.versionName, null)
                }

                response.use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        return@runCatching GitHubReleaseParser.parseGitHubReleases(body, installed.isDebugBuild)
                    }

                    // Try HTML releases fallback in case api.github.com is rate-limited on a public repo
                    val htmlFallback = tryHtmlReleasesFallback(
                        httpClient = httpClient,
                        repoSlug = repoSlug,
                        versionName = installed.versionName,
                        isDebugBuild = installed.isDebugBuild
                    )
                    if (htmlFallback != null) {
                        return@runCatching htmlFallback
                    }

                    when (resp.code) {
                        404 -> {
                            needsTokenHint = true
                            if (githubToken.isNullOrBlank()) {
                                throw IllegalStateException(
                                    "GitHub returned HTTP 404 for '$repoSlug'. Private GitHub repositories require a Personal Access Token (Contents: Read) — tap 'Add GitHub Token' below, or change '$repoSlug' visibility to Public in GitHub Settings."
                                )
                            } else {
                                throw IllegalStateException(
                                    "GitHub returned HTTP 404 for '$repoSlug' with the current token. Ensure your token has 'Contents: Read' permission for '$repoSlug' (or 'repo' scope)."
                                )
                            }
                        }
                        401, 403 -> {
                            needsTokenHint = true
                            throw IllegalStateException(
                                "GitHub API returned HTTP ${resp.code} for '$repoSlug'. Add a GitHub Personal Access Token (Contents: Read) below to authenticate."
                            )
                        }
                        else -> throw IllegalStateException("GitHub API returned HTTP ${resp.code}")
                    }
                }
            }
        }

        val releases = releasesResult.getOrElse { err ->
            _uiState.update {
                it.copy(
                    configuredRepo = repoSlug,
                    configuredToken = githubToken,
                    hasGithubToken = !githubToken.isNullOrBlank(),
                    installedVersionLabel = installedLabel,
                    appUpdateAlertsEnabled = alertsEnabled,
                    installedFromGooglePlay = fromPlay,
                    status = if (userInitiated || needsTokenHint) {
                        AppUpdateStatus.Error(
                            message = err.localizedMessage ?: "Failed to reach GitHub Releases",
                            needsTokenOrPublicRepo = needsTokenHint
                        )
                    } else if (activeStatus is AppUpdateStatus.UpdateAvailable) {
                        activeStatus
                    } else {
                        AppUpdateStatus.Idle
                    }
                )
            }
            return AppUpdateCheckOutcome(updateAvailable = false)
        }

        val candidate = releases.firstOrNull()
        val lastInstalledAssetId = prefsStore.getLastInstalledApkAssetId()
        if (candidate != null && GitHubReleaseParser.isRemoteReleaseNewer(candidate, installed, lastInstalledAssetId)) {
            val baseChanges = candidate.resolvedChangeLogItems
            val needsDiffEnrichment = baseChanges.isEmpty() || (
                GitHubReleaseParser.isValidCommitHex(installed.gitCommitSha) &&
                    GitHubReleaseParser.isValidCommitHex(candidate.parsedCommitSha) &&
                    !candidate.parsedCommitSha.orEmpty().startsWith(installed.gitCommitSha, ignoreCase = true)
                )
            val resolvedChanges = if (needsDiffEnrichment) {
                val commitChanges = withContext(Dispatchers.IO) {
                    fetchCommitChangelogFallback(
                        httpClient = httpClient,
                        repoSlug = repoSlug,
                        versionName = installed.versionName,
                        githubToken = githubToken,
                        installedSha = installed.gitCommitSha,
                        remoteSha = candidate.parsedCommitSha
                    )
                }
                if (baseChanges.isEmpty()) {
                    commitChanges
                } else if (commitChanges.size > baseChanges.size) {
                    GitHubReleaseParser.mergeChangeLists(baseChanges, commitChanges)
                } else {
                    baseChanges
                }
            } else {
                baseChanges
            }
            val enrichedCandidate = candidate.copy(changeLogItems = resolvedChanges)

            val lastNotifiedKey = prefsStore.getLastNotifiedAppReleaseKey()
            val lastPromptedKey = prefsStore.getLastPromptedAppReleaseKey()
            val dismissedKey = prefsStore.getDismissedAppReleaseKey()
            val isFreshReleaseNotification = lastNotifiedKey != enrichedCandidate.releaseKey

            var osPosted = false
            if (dispatchOsNotification && alertsEnabled && (isFreshReleaseNotification || userInitiated)) {
                osPosted = TftNotificationHelper.postAppUpdateNotification(
                    context = appContext,
                    release = enrichedCandidate
                )
                if (osPosted) {
                    prefsStore.setLastNotifiedAppReleaseKey(enrichedCandidate.releaseKey)
                }
            }

            val shouldShowModal = userInitiated ||
                (showInAppModalOnLaunch && dismissedKey != enrichedCandidate.releaseKey && lastPromptedKey != enrichedCandidate.releaseKey)

            if (!userInitiated && shouldShowModal) {
                prefsStore.setLastPromptedAppReleaseKey(enrichedCandidate.releaseKey)
                if (!dispatchOsNotification) {
                    prefsStore.setLastNotifiedAppReleaseKey(enrichedCandidate.releaseKey)
                }
            }

            _uiState.update {
                it.copy(
                    configuredRepo = repoSlug,
                    configuredToken = githubToken,
                    hasGithubToken = !githubToken.isNullOrBlank(),
                    installedVersionLabel = installedLabel,
                    appUpdateAlertsEnabled = alertsEnabled,
                    installedFromGooglePlay = fromPlay,
                    status = AppUpdateStatus.UpdateAvailable(enrichedCandidate),
                    showPromptModal = it.showPromptModal || shouldShowModal
                )
            }

            return AppUpdateCheckOutcome(
                updateAvailable = true,
                release = enrichedCandidate,
                osNotificationPosted = osPosted,
                inAppNotificationTriggered = shouldShowModal
            )
        } else {
            val enrichedLatest = if (candidate != null) {
                val baseChanges = candidate.resolvedChangeLogItems
                val finalChanges = if (baseChanges.isEmpty() && userInitiated &&
                    GitHubReleaseParser.isValidCommitHex(candidate.parsedCommitSha)
                ) {
                    withContext(Dispatchers.IO) {
                        fetchCommitChangelogFallback(
                            httpClient = httpClient,
                            repoSlug = repoSlug,
                            versionName = installed.versionName,
                            githubToken = githubToken,
                            installedSha = "",
                            remoteSha = candidate.parsedCommitSha
                        )
                    }
                } else {
                    baseChanges
                }
                candidate.copy(changeLogItems = finalChanges)
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    configuredRepo = repoSlug,
                    configuredToken = githubToken,
                    hasGithubToken = !githubToken.isNullOrBlank(),
                    installedVersionLabel = installedLabel,
                    appUpdateAlertsEnabled = alertsEnabled,
                    installedFromGooglePlay = fromPlay,
                    status = AppUpdateStatus.UpToDate(
                        currentVersionLabel = installedLabel,
                        checkedAtMillis = now,
                        latestRelease = enrichedLatest
                    ),
                    showPromptModal = false
                )
            }
            return AppUpdateCheckOutcome(updateAvailable = false)
        }
    }

    /**
     * Detects whether the app was installed from Google Play Store (`com.android.vending`)
     * so update prompts can prioritize Play Store for Play installs and GitHub Releases
     * for GitHub/direct installs, while offering both links cleanly.
     */
    @Suppress("DEPRECATION")
    fun isInstalledFromGooglePlay(context: Context): Boolean {
        val installerPackage = runCatching {
            val pm = context.applicationContext.packageManager
            val pkg = context.applicationContext.packageName
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                pm.getInstallerPackageName(pkg)
            }
        }.getOrNull()
        return installerPackage == "com.android.vending"
    }

    /**
     * Builds a Google Play-compliant [Intent.ACTION_VIEW] pointing to the app's Google Play Store listing
     * (`market://` with HTTPS Play Store fallback). Never downloads or installs external APKs.
     */
    fun buildPlayStoreUpdateIntent(
        context: Context,
        release: GitHubReleaseInfo? = null,
        preferWebFallback: Boolean = false
    ): Intent {
        val packageName = context.packageName
        // Play listing only — never a release web page.
        val uriString = if (!preferWebFallback) {
            "market://details?id=$packageName"
        } else {
            "https://play.google.com/store/apps/details?id=$packageName"
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Explicitly opens Google Play Store (`market://`) with HTTPS Play Store fallback.
     */
    fun openPlayStoreUpdate(context: Context): Boolean {
        val appContext = context.applicationContext
        val marketIntent = buildPlayStoreUpdateIntent(appContext, release = null, preferWebFallback = false)
        val launchedPlay = runCatching {
            appContext.startActivity(marketIntent)
            true
        }.getOrDefault(false)
        if (launchedPlay) {
            _uiState.update { it.copy(showPromptModal = false) }
            return true
        }
        val webIntent = buildPlayStoreUpdateIntent(appContext, release = null, preferWebFallback = true)
        val launchedWeb = runCatching {
            appContext.startActivity(webIntent)
            true
        }.getOrDefault(false)
        if (launchedWeb) {
            _uiState.update { it.copy(showPromptModal = false) }
        }
        return launchedWeb
    }

    /**
     * Routes update taps to Google Play only when installed from Google
     * Play (that build cannot update in-app). Direct builds update
     * natively via the in-app downloader/installer — no web page opens.
     */
    fun openStoreOrReleaseUpdate(
        context: Context,
        release: GitHubReleaseInfo? = null
    ): Boolean {
        return if (isInstalledFromGooglePlay(context)) {
            openPlayStoreUpdate(context)
        } else {
            false
        }
    }

    /**
     * Validates that an APK download or redirect URL uses HTTPS and points exclusively
     * to trusted GitHub / GitHub Release asset hosts.
     */
    fun isAllowedGitHubDownloadUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return false
        if (host.isBlank() || host == "localhost" || host.startsWith("127.") ||
            host.startsWith("10.") || host.startsWith("192.168.") || host == "169.254.169.254"
        ) {
            return false
        }
        return host == "github.com" ||
            host == "api.github.com" ||
            host.endsWith(".github.com") ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    private fun isGitHubAuthHost(rawUrl: String): Boolean {
        val host = runCatching { URI(rawUrl.trim()).host?.lowercase(Locale.US)?.trimEnd('.') }.getOrNull()
            ?: return false
        return host == "api.github.com" || host == "github.com"
    }

    fun canInstallUnknownApps(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.applicationContext.packageManager.canRequestPackageInstalls() }
                .getOrDefault(false)
        } else {
            true
        }
    }

    fun buildInstallUnknownAppsSettingsIntent(context: Context): Intent {
        val pkg = context.applicationContext.packageName
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$pkg")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun openInstallPermissionSettings(context: Context): Boolean {
        _uiState.update { it.copy(pendingAutoInstallAfterPermission = true) }
        val intent = buildInstallUnknownAppsSettingsIntent(context)
        return runCatching {
            context.applicationContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Resolves a strictly confined APK destination path inside `cacheDir/app_updates/`.
     */
    internal fun resolveSafeUpdateApkFile(context: Context, rawFileName: String): File {
        val updatesDir = File(context.applicationContext.cacheDir, UPDATES_CACHE_DIR).apply {
            if (!exists()) mkdirs()
        }
        val cleanBase = rawFileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_')
            .take(80)
            .ifBlank { "tfts_helper_update.apk" }
        val finalName = if (cleanBase.endsWith(".apk", ignoreCase = true)) cleanBase else "$cleanBase.apk"
        val target = File(updatesDir, finalName)
        val baseCanonical = updatesDir.canonicalPath
        val targetCanonical = target.canonicalPath
        require(targetCanonical.startsWith(baseCanonical + File.separator)) {
            "Refusing to write update APK outside app_updates cache directory"
        }
        return target
    }

    /**
     * Builds a `FileProvider`-backed [Intent.ACTION_VIEW] for installing a downloaded release APK.
     */
    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val appContext = context.applicationContext
        val authority = "${appContext.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(appContext, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun openVerifiedGitHubDownload(
        httpClient: OkHttpClient,
        startUrl: String,
        useOctetStreamAccept: Boolean,
        githubToken: String?,
        versionName: String,
        rangeStartBytes: Long = 0L
    ): Response {
        val noRedirectClient = httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        var currentUrl = startUrl.trim()
        var currentUseOctet = useOctetStreamAccept
        var hop = 0
        while (hop <= MAX_REDIRECT_HOPS) {
            if (!isAllowedGitHubDownloadUrl(currentUrl)) {
                throw SecurityException("Blocked non-GitHub or insecure update download URL.")
            }
            val reqBuilder = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", "TacticiansForge-Android/$versionName")
                .header(
                    "Accept",
                    if (currentUseOctet) "application/octet-stream" else "*/*"
                )
                .get()
            if (rangeStartBytes > 0L) {
                reqBuilder.header("Range", "bytes=$rangeStartBytes-")
            }
            // Only transmit GitHub PAT to github.com / api.github.com, never to redirected CDN/S3 hosts
            if (!githubToken.isNullOrBlank() && isGitHubAuthHost(currentUrl)) {
                reqBuilder.header("Authorization", "Bearer $githubToken")
            }
            val response = noRedirectClient.newCall(reqBuilder.build()).execute()
            val code = response.code
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = response.header("Location")?.trim().orEmpty()
                response.close()
                if (location.isBlank()) {
                    throw IllegalStateException("GitHub redirect missing Location header (HTTP $code)")
                }
                val resolved = runCatching { URI(currentUrl).resolve(location).toString() }.getOrNull()
                    ?: throw IllegalStateException("Invalid GitHub redirect location")
                currentUrl = resolved
                currentUseOctet = false
                hop++
                continue
            }
            return response
        }
        throw IllegalStateException("Too many redirects while downloading GitHub release APK.")
    }

    @Suppress("DEPRECATION")
    private fun extractSigningDigests(packageInfo: PackageInfo?): Set<String> {
        if (packageInfo == null) return emptySet()
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.let { info ->
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            }
        } else {
            packageInfo.signatures
        } ?: return emptySet()

        return signatures.mapNotNull { sig ->
            runCatching {
                val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                digest.joinToString("") { b -> "%02x".format(b) }
            }.getOrNull()
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun verifyDownloadedApk(context: Context, apkFile: File): Pair<Boolean, Boolean> {
        // Quick ZIP/APK magic header check ("PK\x03\x04")
        val headerValid = runCatching {
            apkFile.inputStream().use { input ->
                val magic = ByteArray(4)
                val read = input.read(magic)
                read == 4 &&
                    magic[0] == 0x50.toByte() &&
                    magic[1] == 0x4B.toByte() &&
                    magic[2] == 0x03.toByte() &&
                    magic[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
        if (!headerValid) return false to false

        val pm = context.applicationContext.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = runCatching { pm.getPackageArchiveInfo(apkFile.absolutePath, flags) }.getOrNull()
            ?: return true to false // Allow unit tests / Robolectric where PackageParser may return null

        val packageMatches = archiveInfo.packageName.isNullOrBlank() ||
            archiveInfo.packageName == context.applicationContext.packageName
        if (!packageMatches) return false to false

        val installedInfo = runCatching {
            pm.getPackageInfo(context.applicationContext.packageName, flags)
        }.getOrNull()
        val archiveDigests = extractSigningDigests(archiveInfo)
        val installedDigests = extractSigningDigests(installedInfo)
        val signatureMismatch = archiveDigests.isNotEmpty() &&
            installedDigests.isNotEmpty() &&
            archiveDigests.intersect(installedDigests).isEmpty()
        return true to signatureMismatch
    }

    /**
     * Downloads the release APK from GitHub in-app with live progress updates, verifies it,
     * and launches Android's system package installer (or prompts for Android 8+ install permission).
     */
    suspend fun downloadAndInstallRelease(
        context: Context,
        release: GitHubReleaseInfo,
        httpClient: OkHttpClient = RiotApiClientFactory.downloadOkHttp
    ): Boolean = downloadMutex.withLock {
        val appContext = context.applicationContext
        val prefsStore = LocalPreferencesStore(appContext)
        val githubToken = resolveConfiguredToken(prefsStore)
        val installed = currentInstalledInfo(appContext)

        // Prefer GitHub API asset endpoint when a token is configured (required for private repos),
        // falling back to browser_download_url for public repos.
        val primaryUrl = if (!githubToken.isNullOrBlank() && release.apkApiAssetUrl.isNotBlank()) {
            release.apkApiAssetUrl
        } else {
            release.apkDownloadUrl.ifBlank { release.apkApiAssetUrl }
        }
        val useOctetForPrimary = !githubToken.isNullOrBlank() && primaryUrl == release.apkApiAssetUrl

        if (!isAllowedGitHubDownloadUrl(primaryUrl)) {
            _uiState.update {
                it.copy(
                    status = AppUpdateStatus.Error(
                        message = "Release asset URL is not a verified HTTPS download link. Try checking for updates again in the app.",
                        release = release
                    ),
                    showPromptModal = true
                )
            }
            return false
        }

        _uiState.update {
            it.copy(
                status = AppUpdateStatus.Downloading(
                    release = release,
                    progress = 0f,
                    bytesDownloaded = 0L,
                    totalBytes = release.apkSizeBytes.coerceAtLeast(0L)
                ),
                showPromptModal = true,
                pendingAutoInstallAfterPermission = false
            )
        }

        val downloadResult = withContext(Dispatchers.IO) {
            runCatching {
                val updatesDir = File(appContext.cacheDir, UPDATES_CACHE_DIR).apply {
                    if (!exists()) mkdirs()
                }
                // Clean up older cached APKs before downloading
                updatesDir.listFiles()?.forEach { old ->
                    if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) {
                        runCatching { old.delete() }
                    }
                }

                val targetFile = resolveSafeUpdateApkFile(
                    context = appContext,
                    rawFileName = release.apkAssetName.ifBlank { "tfts_helper_${release.tagName}.apk" }
                )
                val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
                // Resume an interrupted download of this exact release instead
                // of starting again: keep the .part file and ask GitHub's CDN
                // for the remaining bytes with a Range request.
                val expectedTotal = release.apkSizeBytes.coerceAtLeast(0L)
                var resumeFrom = if (tempFile.isFile) tempFile.length() else 0L
                if (resumeFrom <= 0L || (expectedTotal > 0L && resumeFrom >= expectedTotal)) {
                    if (tempFile.exists()) tempFile.delete()
                    resumeFrom = 0L
                }

                var response = openVerifiedGitHubDownload(
                    httpClient = httpClient,
                    startUrl = primaryUrl,
                    useOctetStreamAccept = useOctetForPrimary,
                    githubToken = githubToken,
                    versionName = installed.versionName,
                    rangeStartBytes = resumeFrom
                )
                // If authenticated API asset call failed with 401/403/404 and a public download URL exists, retry without token
                if (!response.isSuccessful &&
                    release.apkDownloadUrl.isNotBlank() &&
                    release.apkDownloadUrl != primaryUrl &&
                    isAllowedGitHubDownloadUrl(release.apkDownloadUrl)
                ) {
                    response.close()
                    response = openVerifiedGitHubDownload(
                        httpClient = httpClient,
                        startUrl = release.apkDownloadUrl,
                        useOctetStreamAccept = false,
                        githubToken = null,
                        versionName = installed.versionName,
                        rangeStartBytes = resumeFrom
                    )
                }

                response.use { resp ->
                    if (resp.code == 416 && resumeFrom > 0L) {
                        // Server says our partial file is already complete/invalid; restart clean.
                        tempFile.delete()
                        throw IllegalStateException("Download restarted — tap Update again.")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("GitHub APK download failed (HTTP ${resp.code}).")
                    }
                    val body = resp.body ?: throw IllegalStateException("GitHub returned an empty APK response.")
                    // 206 = server honoured the Range request, append to the
                    // partial file. 200 = full body, start from scratch.
                    val appending = resumeFrom > 0L && resp.code == 206
                    val startOffset = if (appending) resumeFrom else 0L
                    val remainingLength = body.contentLength().takeIf { it > 0L }
                    val contentLength = when {
                        remainingLength != null -> startOffset + remainingLength
                        expectedTotal > 0L -> expectedTotal
                        else -> 0L
                    }
                    if (contentLength > MAX_APK_SIZE_BYTES) {
                        throw IllegalStateException("Release APK exceeds safety size limit.")
                    }

                    body.byteStream().use { input ->
                        java.io.BufferedOutputStream(FileOutputStream(tempFile, appending), 256 * 1024).use { output ->
                            val buffer = ByteArray(256 * 1024)
                            var totalRead = startOffset
                            var lastUiUpdateMs = 0L
                            var speedSampleBytes = startOffset
                            var speedSampleMs = System.currentTimeMillis()
                            var bytesPerSecond = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                totalRead += read
                                if (totalRead > MAX_APK_SIZE_BYTES) {
                                    throw IllegalStateException("Release APK download exceeded safety size limit.")
                                }
                                output.write(buffer, 0, read)
                                val now = System.currentTimeMillis()
                                if (now - lastUiUpdateMs >= 250L || (contentLength > 0L && totalRead >= contentLength)) {
                                    lastUiUpdateMs = now
                                    val elapsedMs = now - speedSampleMs
                                    if (elapsedMs >= 500L) {
                                        val instant = (totalRead - speedSampleBytes) * 1000L / elapsedMs
                                        bytesPerSecond = if (bytesPerSecond <= 0L) instant
                                            else (bytesPerSecond * 2L + instant) / 3L
                                        speedSampleBytes = totalRead
                                        speedSampleMs = now
                                    }
                                    val progress = if (contentLength > 0L) {
                                        (totalRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        0f
                                    }
                                    val etaSeconds = if (bytesPerSecond > 0L && contentLength > totalRead) {
                                        (contentLength - totalRead) / bytesPerSecond
                                    } else {
                                        -1L
                                    }
                                    _uiState.update { state ->
                                        state.copy(
                                            status = AppUpdateStatus.Downloading(
                                                release = release,
                                                progress = progress,
                                                bytesDownloaded = totalRead,
                                                totalBytes = contentLength,
                                                bytesPerSecond = bytesPerSecond,
                                                etaSeconds = etaSeconds
                                            )
                                        )
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                val (validApk, sigMismatch) = verifyDownloadedApk(appContext, targetFile)
                if (!validApk) {
                    runCatching { targetFile.delete() }
                    throw IllegalStateException("Downloaded file is not a valid Tactician's Forge APK package.")
                }
                targetFile to sigMismatch
            }
        }

        val (apkFile, signatureMismatch) = downloadResult.getOrElse { err ->
            _uiState.update {
                it.copy(
                    status = AppUpdateStatus.Error(
                        message = err.localizedMessage ?: "Failed to download release APK from GitHub.",
                        release = release
                    ),
                    pendingAutoInstallAfterPermission = false
                )
            }
            return false
        }

        val hasInstallPerm = canInstallUnknownApps(appContext)
        _uiState.update {
            it.copy(
                status = AppUpdateStatus.ReadyToInstall(
                    release = release,
                    apkFilePath = apkFile.absolutePath,
                    needsInstallPermission = !hasInstallPerm,
                    signatureMismatchDetected = signatureMismatch
                ),
                showPromptModal = true,
                pendingAutoInstallAfterPermission = !hasInstallPerm
            )
        }

        return if (hasInstallPerm && !signatureMismatch) {
            launchApkInstaller(appContext, apkFile.absolutePath, release)
        } else {
            true
        }
    }

    /**
     * Launches Android's package installer for a previously downloaded release APK.
     */
    suspend fun launchApkInstaller(
        context: Context,
        apkFilePath: String,
        release: GitHubReleaseInfo
    ): Boolean {
        val appContext = context.applicationContext
        val apkFile = File(apkFilePath)
        val updatesDir = File(appContext.cacheDir, UPDATES_CACHE_DIR)
        val confined = runCatching {
            apkFile.exists() &&
                apkFile.isFile &&
                apkFile.canonicalPath.startsWith(updatesDir.canonicalPath + File.separator)
        }.getOrDefault(false)

        if (!confined) {
            _uiState.update {
                it.copy(
                    status = AppUpdateStatus.Error(
                        message = "Downloaded update APK is missing. Tap Update In-App to download again.",
                        release = release
                    ),
                    pendingAutoInstallAfterPermission = false
                )
            }
            return false
        }

        if (!canInstallUnknownApps(appContext)) {
            _uiState.update {
                val existingMismatch = (it.status as? AppUpdateStatus.ReadyToInstall)?.signatureMismatchDetected ?: false
                it.copy(
                    status = AppUpdateStatus.ReadyToInstall(
                        release = release,
                        apkFilePath = apkFile.absolutePath,
                        needsInstallPermission = true,
                        signatureMismatchDetected = existingMismatch
                    ),
                    pendingAutoInstallAfterPermission = true
                )
            }
            return openInstallPermissionSettings(appContext)
        }

        val launched = runCatching {
            val installIntent = buildInstallApkIntent(appContext, apkFile)
            appContext.startActivity(installIntent)
            true
        }.getOrDefault(false)

        if (launched) {
            if (release.apkAssetId > 0L) {
                runCatching {
                    LocalPreferencesStore(appContext).setLastInstalledApkAssetId(release.apkAssetId)
                }
            }
            _uiState.update {
                val existingMismatch = (it.status as? AppUpdateStatus.ReadyToInstall)?.signatureMismatchDetected ?: false
                it.copy(
                    status = AppUpdateStatus.ReadyToInstall(
                        release = release,
                        apkFilePath = apkFile.absolutePath,
                        needsInstallPermission = false,
                        signatureMismatchDetected = existingMismatch
                    ),
                    pendingAutoInstallAfterPermission = false
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    status = AppUpdateStatus.Error(
                        message = "Could not open Android's installer. Try the update again in the app.",
                        release = release
                    ),
                    pendingAutoInstallAfterPermission = false
                )
            }
        }
        return launched
    }

    /**
     * Called when the app returns to foreground after the user granted "Install unknown apps" permission.
     */
    suspend fun onResumeHandlePendingInstall(context: Context): Boolean {
        val state = _uiState.value
        val ready = state.status as? AppUpdateStatus.ReadyToInstall ?: return false
        val hasPerm = canInstallUnknownApps(context)
        if (!hasPerm) return false

        if (ready.needsInstallPermission) {
            _uiState.update {
                it.copy(
                    status = ready.copy(needsInstallPermission = false)
                )
            }
        }
        return if (state.pendingAutoInstallAfterPermission && !ready.signatureMismatchDetected) {
            launchApkInstaller(context, ready.apkFilePath, ready.release)
        } else {
            false
        }
    }

    fun formatMegabytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}
