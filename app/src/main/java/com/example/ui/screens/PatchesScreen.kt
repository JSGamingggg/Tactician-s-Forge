package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DeltaType
import com.example.data.model.LiveVersionInfo
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.notifications.PatchMonitorWorker
import com.example.notifications.TftNotificationHelper
import com.example.ui.components.EnvironmentToggleBar
import com.example.ui.components.sanitizeExternalSourceMentions

/* Patches — native parity with the website #/patches page (phone portrait):
   ← Home, "Patches — LIVE|PBE", subline, env toggle, LIVE (gold) + NEXT
   (teal) status cards (PBE card on PBE), extra published-patch cards,
   notification explainer notice, "What changed" before → after section
   when balance data exists, footer line. No Sync button, no spotlight
   banner, no balance-feed-first layout; data fetching still runs on entry. */

private val PatchPink = Color(0xFFF472B6)
private val PatchOnGold = Color(0xFF1A1200)
private val PatchOnTeal = Color(0xFF04211D)

/** Scheduled go-live dates, mirroring the website: notes publishing early
 *  must not flip LIVE before the patch actually goes live. */
private val PatchGoLiveDates = mapOf("19.2" to "15 Dec 2026")

private fun patchKeyOf(version: String): String =
    version.trim().lowercase().removeSuffix("-pbe")

private fun isPbeRecord(patch: PatchUpdateRecord): Boolean =
    patch.version.contains("PBE", ignoreCase = true) ||
        patch.sourceUrl.contains("-pbe", ignoreCase = true)

private fun riotPatchUrl(key: String): String =
    "https://teamfighttactics.leagueoflegends.com/en-us/news/game-updates/" +
        "teamfight-tactics-patch-${key.lowercase().replace('.', '-')}/"

/** "2026-12-01" -> "1 Dec 2026"; anything else is shown as supplied. */
private fun formatPatchDate(raw: String): String {
    val clean = sanitizeExternalSourceMentions(raw).trim().ifBlank { raw.trim() }
    val match = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(clean) ?: return clean
    val months = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )
    val month = match.groupValues[2].toIntOrNull()?.let { months.getOrNull(it - 1) }
        ?: return clean
    val day = match.groupValues[3].toIntOrNull() ?: return clean
    return "$day $month ${match.groupValues[1]}"
}

private fun nextPatchKey(livePatch: String): String {
    val match = Regex("""^(\d+)\.(\d+)""").find(livePatch) ?: return ""
    val minor = match.groupValues[2].toIntOrNull() ?: return ""
    return "${match.groupValues[1]}.${minor + 1}"
}

@Composable
fun PatchesScreen(
    environment: TftEnvironment,
    onSelectEnvironment: (TftEnvironment) -> Unit,
    patches: List<PatchUpdateRecord>,
    liveVersionInfo: LiveVersionInfo?,
    isRefreshingVersions: Boolean,
    onRefreshVersions: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateHome: (() -> Unit)? = null,
    onOpenComps: (() -> Unit)? = null,
    championCount: Int? = null,
    pbeCompCount: Int? = null
) {
    val context = LocalContext.current
    val isPbe = environment == TftEnvironment.PBE

    // Data fetching is kept (the old Sync button is gone): check once on
    // entry; the background monitor and live sync keep it fresh after that.
    var fetchStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!fetchStarted) {
            fetchStarted = true
            onRefreshVersions()
            PatchMonitorWorker.enqueueImmediateCheck(
                context = context,
                expedited = true,
                replaceExisting = true
            )
        }
    }

    // LIVE shows only live patches, PBE only PBE patches, whatever a
    // stale cache or misclassified record claims.
    val envPatches = remember(patches, environment) {
        patches.filter { patch ->
            patch.sourceUrl.contains("leagueoflegends.com", ignoreCase = true) &&
                if (isPbe) isPbeRecord(patch) else !isPbeRecord(patch)
        }.distinctBy {
            it.id.trim().lowercase()
                .ifBlank { "${it.environment.name}_${it.version.lowercase()}" }
        }
    }
    val liveRecords = remember(patches) {
        patches.filter {
            it.sourceUrl.contains("leagueoflegends.com", ignoreCase = true) &&
                !isPbeRecord(it)
        }
    }
    val pbeRecords = remember(patches) {
        patches.filter {
            it.sourceUrl.contains("leagueoflegends.com", ignoreCase = true) &&
                isPbeRecord(it)
        }
    }

    val setLabel = liveVersionInfo?.liveSetName?.takeIf { it.isNotBlank() }
        ?: environment.setName
    val setNumber = Regex("""\d+""").find(setLabel)?.value ?: ""

    // Patch labels are data-driven; unknown stays "patch unknown".
    val livePatch = liveVersionInfo?.livePatchVersion
        ?.let { patchKeyOf(it) }?.takeIf { it.isNotBlank() }
        ?: liveRecords.firstOrNull()?.let { patchKeyOf(it.version) }
        ?: ""
    val nextPatch = if (livePatch.isNotBlank()) nextPatchKey(livePatch) else ""
    val pbePatch = liveVersionInfo?.pbePatchVersion
        ?.let { patchKeyOf(it) }?.takeIf { it.isNotBlank() }
        ?: pbeRecords.firstOrNull()?.let { patchKeyOf(it.version) }
        ?: nextPatch
    val liveLabel = livePatch.ifBlank { "patch unknown" }
    val pbeLabel = if (pbePatch.isBlank()) "patch unknown" else "$pbePatch-PBE"
    val nextLabel = when {
        nextPatch.isBlank() -> "to be confirmed"
        PatchGoLiveDates[nextPatch] != null -> "$nextPatch · ${PatchGoLiveDates[nextPatch]}"
        else -> nextPatch
    }

    val liveRecord = liveRecords.firstOrNull { patchKeyOf(it.version) == livePatch }
        ?: liveRecords.firstOrNull()
    val nextRecord = liveRecords.firstOrNull {
        nextPatch.isNotBlank() && patchKeyOf(it.version) == nextPatch
    }
    val pbeRecord = pbeRecords.firstOrNull { patchKeyOf(it.version) == pbePatch }
        ?: pbeRecords.firstOrNull()
    val extraPublished = envPatches.filter { patch ->
        val key = patchKeyOf(patch.version)
        key != livePatch && key != nextPatch && key != pbePatch
    }
    val changedRecord = (if (isPbe) pbeRecord else liveRecord)
        ?.takeIf { it.balanceChanges.isNotEmpty() }

    val openRiotNotes: (String) -> Unit = { url ->
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(WebBg)) {
        val twoColumns = maxWidth >= 900.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            item {
                WebBack("← Home") { onNavigateHome?.invoke() }
                WebH1("Patches — ${if (isPbe) "PBE" else "LIVE"}")
                WebSub(
                    "Live and upcoming patch status for $setLabel — " +
                        "official notes linked, updated automatically"
                )
                EnvironmentToggleBar(
                    selected = environment,
                    onSelect = onSelectEnvironment,
                    liveLabel = liveLabel,
                    pbeLabel = pbeLabel,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                )
            }

            // Status cards: LIVE + NEXT, or the PBE card. Two columns on
            // wide screens, one column on phone (website meta-grid).
            item {
                val cards: List<@Composable (Modifier) -> Unit> = buildList {
                    if (!isPbe) {
                        add { cardModifier ->
                            PatchStatusCard(
                                borderColor = WebGold.copy(alpha = 0.55f),
                                modifier = cardModifier
                            ) {
                                PatchTagRow {
                                    PatchSolidPill("LIVE · $liveLabel", WebGold, PatchOnGold)
                                    liveRecord?.releaseDate
                                        ?.takeIf { it.isNotBlank() }?.let { date ->
                                            PatchPlainPill("Published ${formatPatchDate(date)}")
                                        }
                                }
                                PatchMeta(
                                    if (championCount != null) {
                                        "$setLabel is live — $championCount champions in " +
                                            "the current set catalog. Older sets are " +
                                            "automatically removed."
                                    } else {
                                        "$setLabel is live. Older sets are " +
                                            "automatically removed."
                                    }
                                )
                                PatchNotesLine(
                                    record = liveRecord,
                                    patchKey = livePatch,
                                    label = liveLabel,
                                    onOpen = openRiotNotes
                                )
                            }
                        }
                        add { cardModifier ->
                            PatchStatusCard(
                                borderColor = WebTeal.copy(alpha = 0.50f),
                                modifier = cardModifier
                            ) {
                                PatchTagRow {
                                    PatchSolidPill(
                                        "NEXT · ${nextPatch.ifBlank { "to be confirmed" }}",
                                        WebTeal,
                                        PatchOnTeal
                                    )
                                    PatchPlainPill("Upcoming $nextLabel")
                                }
                                PatchMeta(
                                    "Next scheduled live balance patch for $setLabel. " +
                                        "Full notes appear here automatically once " +
                                        "Riot publishes them."
                                )
                                PatchNotesLine(
                                    record = nextRecord,
                                    patchKey = nextPatch,
                                    label = nextPatch.ifBlank { "to be confirmed" },
                                    onOpen = openRiotNotes
                                )
                            }
                        }
                    } else {
                        add { cardModifier ->
                            PatchStatusCard(
                                borderColor = WebGold.copy(alpha = 0.55f),
                                modifier = cardModifier
                            ) {
                                PatchTagRow {
                                    PatchSolidPill(
                                        "PBE · ${pbePatch.ifBlank { "patch unknown" }}",
                                        WebTeal,
                                        PatchOnTeal
                                    )
                                    PatchPlainPill("Upcoming $nextLabel")
                                }
                                PatchMeta(
                                    "Preview patch on the Public Beta Environment " +
                                        "for $setLabel."
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 8.dp)
                                ) {
                                    Text(
                                        text = "PBE comps: ",
                                        color = WebMuted,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp
                                    )
                                    Text(
                                        text = "Meta comps — PBE",
                                        color = WebTeal,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        textDecoration = TextDecoration.Underline,
                                        modifier = Modifier
                                            .clickable { onOpenComps?.invoke() }
                                            .testTag("patches_pbe_comps_link")
                                    )
                                    if (pbeCompCount != null) {
                                        Text(
                                            text = " ($pbeCompCount comps with PBE stats).",
                                            color = WebMuted,
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp
                                        )
                                    } else {
                                        Text(
                                            text = ".",
                                            color = WebMuted,
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp
                                        )
                                    }
                                }
                                PatchNotesLine(
                                    record = pbeRecord,
                                    patchKey = if (pbePatch.isBlank()) "" else "$pbePatch-pbe",
                                    label = pbeLabel,
                                    onOpen = openRiotNotes
                                )
                            }
                        }
                    }
                    extraPublished.forEach { patch ->
                        add { cardModifier ->
                            PatchStatusCard(borderColor = WebLine, modifier = cardModifier) {
                                PatchTagRow {
                                    PatchPlainPill(
                                        "${if (isPbe) "PBE" else "LIVE"} · " +
                                            patchKeyOf(patch.version)
                                    )
                                    if (setNumber.isNotBlank()) {
                                        PatchPlainPill("Set $setNumber")
                                    }
                                }
                                PatchNotesLine(
                                    record = patch,
                                    patchKey = patchKeyOf(patch.version),
                                    label = patchKeyOf(patch.version),
                                    onOpen = openRiotNotes
                                )
                            }
                        }
                    }
                }
                if (twoColumns) {
                    cards.chunked(2).forEach { rowCards ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            rowCards.forEach { card -> card(Modifier.weight(1f)) }
                            if (rowCards.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    cards.forEach { card -> card(Modifier.fillMaxWidth()) }
                }
            }

            item {
                PatchNotificationNotice(isRefreshing = isRefreshingVersions)
            }

            // "What changed" from the app's balance-change data, when it
            // exists. "What moved" / "PBE vs LIVE" need comp trend data,
            // which this screen is not given, so they are not shown.
            if (changedRecord != null) {
                item {
                    PatchTealH2("What changed — buffs & nerfs with before → after")
                }
                item {
                    PatchStatusCard(borderColor = WebLine) {
                        Text(
                            text = changedRecord.title.ifBlank {
                                "Patch ${patchKeyOf(changedRecord.version)}"
                            },
                            color = WebText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 21.sp
                        )
                        val headline = sanitizeExternalSourceMentions(changedRecord.headline)
                        if (headline.isNotBlank()) PatchMeta(headline)
                        Spacer(Modifier.height(8.dp))
                        PatchChangeHeaderRow()
                        changedRecord.balanceChanges.forEach { change ->
                            PatchChangeRow(
                                deltaType = change.deltaType,
                                what = change.targetName +
                                    if (change.category.isNotBlank()) {
                                        " (${change.category})"
                                    } else {
                                        ""
                                    },
                                before = change.previousValue,
                                after = change.newValue,
                                summary = change.summary
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "New patches and sets appear here automatically once Riot " +
                        "publishes them — old sets and retired comps are removed " +
                        "automatically.",
                    color = WebMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 24.dp)
                )
            }
        }
    }
}

@Composable
private fun PatchStatusCard(
    borderColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(WebCard)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PatchTagRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        content()
    }
}

@Composable
private fun PatchSolidPill(text: String, fill: Color, onFill: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(fill)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(text, color = onFill, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PatchPlainPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(WebBg2)
            .border(1.dp, WebLine, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(text, color = WebText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PatchMeta(text: String) {
    Text(
        text = text,
        color = WebMuted,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(top = 8.dp)
    )
}

/** Title/date + link out to Riot; the full notes are never reproduced. */
@Composable
private fun PatchNotesLine(
    record: PatchUpdateRecord?,
    patchKey: String,
    label: String,
    onOpen: (String) -> Unit
) {
    if (patchKey.isBlank() && record == null) {
        PatchMeta("Patch details are not available yet — check back after the next data refresh.")
        return
    }
    val url = record?.sourceUrl
        ?.takeIf { it.contains("leagueoflegends.com", ignoreCase = true) }
        ?: riotPatchUrl(patchKey)
    if (record == null) {
        PatchLinkLine(
            prefix = "Full notes for $label aren't published yet — read them on " +
                "Riot's site when they land: ",
            linkText = "Riot — TFT patch $label",
            suffix = ".",
            onClick = { onOpen(url) }
        )
        return
    }
    val title = sanitizeExternalSourceMentions(record.title)
        .ifBlank { "TFT patch $label" }
    val published = record.releaseDate.takeIf { it.isNotBlank() }
        ?.let { " · published ${formatPatchDate(it)}" } ?: ""
    PatchLinkLine(
        prefix = "$title$published — ",
        linkText = "read the full notes on Riot's site",
        suffix = ".",
        onClick = { onOpen(url) }
    )
}

@Composable
private fun PatchLinkLine(
    prefix: String,
    linkText: String,
    suffix: String,
    onClick: () -> Unit
) {
    Text(
        text = buildAnnotatedString {
            append(prefix)
            withStyle(
                SpanStyle(color = WebTeal, textDecoration = TextDecoration.Underline)
            ) {
                append(linkText)
            }
            append(suffix)
        },
        color = WebMuted,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        modifier = Modifier
            .padding(top = 8.dp)
            .clickable { onClick() }
            .testTag("patch_riot_notes_link")
    )
}

@Composable
private fun PatchNotificationNotice(isRefreshing: Boolean) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(TftNotificationHelper.hasNotificationPermission(context))
    }
    var deniedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasPermission = granted &&
                TftNotificationHelper.hasNotificationPermission(context)
            if (granted) {
                deniedOnce = false
                PatchMonitorWorker.schedulePeriodicAndChainedBackgroundChecks(context)
                PatchMonitorWorker.enqueueImmediateCheck(context, expedited = true)
            } else {
                deniedOnce = true
            }
        }
    )
    val notifyMe: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !deniedOnce && !hasPermission
        ) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val fallbackIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settingsIntent) }
                .onFailure { runCatching { context.startActivity(fallbackIntent) } }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(WebGold.copy(alpha = 0.10f))
            .border(1.dp, WebGold.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp)
    ) {
        Text(
            text = "Patch notes are checked every few minutes and this page updates " +
                "itself. A banner and a dot on Patches appear here when new notes " +
                "publish; the Android app also sends a phone notification." +
                if (isRefreshing) " Checking now…" else "",
            color = WebText,
            fontSize = 13.5.sp,
            lineHeight = 20.sp
        )
        when {
            hasPermission -> Text(
                text = "Phone patch notifications are on for this device (there is " +
                    "no account or push server).",
                color = WebMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
            deniedOnce -> Text(
                text = "Phone patch notifications are blocked in Android's " +
                    "notification settings for this app. The in-app banner and " +
                    "Patches dot still appear here.",
                color = WebMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
            else -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text(
                    text = "Get a phone notification on this device when new patch " +
                        "notes publish. ",
                    color = WebMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(WebGold)
                        .clickable { notifyMe() }
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("patch_notify_me_button")
                ) {
                    Text(
                        "Notify me",
                        color = PatchOnGold,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PatchTealH2(text: String) {
    Text(
        text = text,
        color = WebTeal,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 21.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
    )
}

@Composable
private fun PatchChangeHeaderRow() {
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Spacer(Modifier.width(64.dp))
        PatchTableHead("What", Modifier.weight(1.4f))
        PatchTableHead("Before", Modifier.weight(1f))
        PatchTableHead("After", Modifier.weight(1f))
    }
}

@Composable
private fun PatchTableHead(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        color = WebMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp,
        modifier = modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun PatchChangeRow(
    deltaType: DeltaType,
    what: String,
    before: String,
    after: String,
    summary: String
) {
    val (pillText, pillColor) = when (deltaType) {
        DeltaType.BUFF -> "Buff" to WebTeal
        DeltaType.NERF -> "Nerf" to PatchPink
        else -> "Change" to WebText
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(64.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(WebBg2)
                        .border(
                            1.dp,
                            if (deltaType == DeltaType.ADJUST ||
                                deltaType == DeltaType.NEW
                            ) {
                                WebLine
                            } else {
                                pillColor
                            },
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        pillText,
                        color = pillColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = what,
                color = WebText,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1.4f).padding(horizontal = 4.dp)
            )
            Text(
                text = before.replace(Regex("\\s+"), " ").trim().ifBlank { "—" },
                color = WebText,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
            )
            Text(
                text = after.replace(Regex("\\s+"), " ").trim().ifBlank { "—" },
                color = WebText,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
            )
        }
        val cleanSummary = sanitizeExternalSourceMentions(summary)
        if (cleanSummary.isNotBlank()) {
            Text(
                text = cleanSummary,
                color = WebMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(start = 64.dp, top = 2.dp)
            )
        }
    }
    Box(
        Modifier.fillMaxWidth().height(1.dp).background(WebLine)
    )
}
