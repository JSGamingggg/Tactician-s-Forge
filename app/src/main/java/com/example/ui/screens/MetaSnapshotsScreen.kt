package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChampionTierEntry
import com.example.data.model.FavoriteCompDoc
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.OfflineCacheStatus
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.model.hasRealStats
import com.example.ui.components.ChampionDetailModalSheet
import com.example.ui.components.CompFullBoardRosterSection
import com.example.ui.components.CompLevelTransitionGuideSection
import com.example.ui.components.HextechPanelCard
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.TftAugmentChip
import com.example.ui.components.TftTraitChip
import com.example.ui.components.resolveCompUnitCost
import com.example.ui.theme.LocalHextechColors
import com.example.ui.theme.WebGoldDim
import com.example.ui.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Tier sections S -> C (X last), empty tiers omitted. Within a tier:
 * real-stats comps by avg place, stats-forming comps last (their 0.0
 * placeholder must never sort them to the top).
 */
internal fun groupCompsByTier(comps: List<MetaComp>): List<Pair<TierRank, List<MetaComp>>> {
    if (comps.isEmpty()) return emptyList()
    return TierRank.entries
        .sortedBy { it.sortOrder }
        .mapNotNull { tier ->
            val tierComps = comps
                .filter { it.tier == tier }
                .sortedWith(
                    compareByDescending<MetaComp> { it.hasRealStats }
                        .thenBy { if (it.hasRealStats) it.avgPlacement else Double.MAX_VALUE }
                        .thenByDescending { it.top4Rate }
                        .thenBy { it.title.lowercase(Locale.US) }
                )
            if (tierComps.isEmpty()) null else tier to tierComps
        }
}

/* ---- Data-trust layer (16 Dec 2026), mirroring the website ----------
   Patch, environment, sample size and freshness from the data itself on
   every comp/tier surface. Feed/source names stay hidden, so labels say
   what the numbers are, never where they came from. No rank band is
   carried in the data, so none is shown or implied. Sample bands:
   large >= 10,000 games, moderate 1,000-9,999, small 100-999,
   very small under 100. */
internal fun sampleBand(comp: MetaComp): String = when {
    !comp.hasRealStats -> "no sample yet"
    comp.games >= 10_000L -> "large sample"
    comp.games >= 1_000L -> "moderate sample"
    comp.games >= 100L -> "small sample \u2014 tier can move"
    else -> "very small sample \u2014 tier can swing"
}

internal fun compTrustText(comp: MetaComp): String {
    val stamp = if (comp.updatedAtMillis > 0L) {
        "data updated " + SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK)
            .format(Date(comp.updatedAtMillis))
    } else {
        "update time unknown"
    }
    val sample = if (comp.hasRealStats) {
        "${fmtGames(comp.games)} games (${sampleBand(comp)})"
    } else {
        "stats forming \u2014 no games behind this guide yet"
    }
    return "${comp.environment.label} \u00b7 " +
        "${comp.patchTag.ifBlank { "patch unknown" }} \u00b7 $sample \u00b7 $stamp"
}

internal fun dataTrustNoteText(): String =
    "How to read these numbers: Avg Place, Win %, Top 4 % and Pick Rate are " +
        "ranked-game stats for the patch shown; Games is the sample behind that " +
        "comp (large sample = 10,000+ games, moderate = 1,000\u20139,999, " +
        "small = 100\u2013999, very small = under 100, where a tier can swing " +
        "on a handful of games). Guide-only comps show \u201cstats forming\u201d " +
        "and no figures. The data does not carry a rank band, so no rank band " +
        "is shown \u2014 do not read these as Challenger-only or any single " +
        "rank. Tiers come from avg place (S \u2264 4.15 \u00b7 A \u2264 4.42 " +
        "\u00b7 B \u2264 4.68 \u00b7 else C); UNRATED means a guide with " +
        "no ranked games behind it yet (stats forming). Trend is avg-place change vs " +
        "the last data update. PBE numbers come from far fewer games and move " +
        "minute to minute; LIVE numbers change slowly."

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MetaSnapshotsScreen(
    environment: TftEnvironment,
    onSelectEnvironment: (TftEnvironment) -> Unit,
    comps: List<MetaComp>,
    favoritesState: UiState<List<FavoriteCompDoc>>,
    liveVersionInfo: LiveVersionInfo?,
    offlineCacheStatus: OfflineCacheStatus,
    isRefreshing: Boolean,
    isCheckingAppUpdate: Boolean = false,
    isGuestMode: Boolean,
    isOverlayRunning: Boolean,
    onRefreshSync: () -> Unit,
    onCheckAppUpdates: () -> Unit = {},
    onSignInRequested: () -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleFavorite: (MetaComp) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onCreateCustomComp: (String, TftEnvironment, TierRank, String, String, String, String) -> Unit,
    copiedCompId: String? = null,
    onCopyCompCode: (MetaComp) -> Unit = {},
    patches: List<PatchUpdateRecord> = emptyList(),
    champions: List<ChampionTierEntry> = emptyList(),
    items: List<ItemTierEntry> = emptyList(),
    favouritesSignal: Int = 0,
    openCompSignal: Pair<String, Int>? = null,
    onGoHome: () -> Unit = {},
    // Website "About these stats" links. Optional until MainActivity
    // wires them to the native finder/builder pages; when null the
    // words render as plain text, never as dead links.
    onOpenFinder: (() -> Unit)? = null,
    onOpenBuilder: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val proofCatalog = rememberNativeCatalog()
    LaunchedEffect(Unit) {
        val saved = context.getSharedPreferences("tft_ui_prefs", android.content.Context.MODE_PRIVATE)
            .getBoolean("show_champion_skins", true)
        TftAssetIconResolver.updateShowChampionSkins(saved)
    }
    val showSkins = TftAssetIconResolver.showChampionSkins
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedTier by rememberSaveable { mutableStateOf("ALL") }
    var showFavoritesOnly by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(favouritesSignal) { if (favouritesSignal > 0) showFavoritesOnly = true }
    var inspectedComp by remember { mutableStateOf<MetaComp?>(null) }
    LaunchedEffect(openCompSignal, comps) {
        val compId = openCompSignal?.first ?: return@LaunchedEffect
        comps.firstOrNull { it.id == compId }?.let { inspectedComp = it }
    }
    var inspectedChampion by remember { mutableStateOf<Pair<String, Int?>?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var sortMode by rememberSaveable { mutableStateOf("tier") }
    var minGames by rememberSaveable { mutableStateOf(0L) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var statsOpen by rememberSaveable { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchOpen) {
        if (searchOpen) runCatching { searchFocus.requestFocus() }
    }

    LaunchedEffect(comps) {
        val active = inspectedComp ?: return@LaunchedEffect
        if (!active.id.startsWith("custom_")) {
            val updated = comps.firstOrNull { it.id == active.id }
                ?: comps.firstOrNull {
                    it.title.equals(active.title, ignoreCase = true) &&
                        it.environment == active.environment
                }
            inspectedComp = updated
        }
    }

    val favorites = (favoritesState as? UiState.Success)?.data.orEmpty()
    val favoriteIds = remember(favorites) { favorites.map { it.compId.ifBlank { it.id } }.toSet() }
    val pinnedIds = remember(favorites) {
        favorites.filter { it.pinnedToOverlay }.map { it.compId.ifBlank { it.id } }.toSet()
    }

    // Website list = published comps only. Custom comps stay reachable
    // through Favourites only and never inflate the header count.
    val publishedComps = remember(comps) { comps.filter { !it.id.startsWith("custom_") } }
    val presentTiers = remember(publishedComps) {
        TierRank.entries.sortedBy { it.sortOrder }
            .filter { tier -> publishedComps.any { it.tier == tier } }
    }
    // A tier saved by an older build (or absent in this env) filters
    // nothing rather than hiding the whole list.
    val effectiveTier = if (selectedTier == "ALL" ||
        presentTiers.any { it.label == selectedTier }
    ) {
        selectedTier
    } else {
        "ALL"
    }
    val trendDataForming = remember(publishedComps) {
        publishedComps.none { it.trend != null && abs(it.trend) >= 0.005 }
    }

    val displayedComps = remember(
        comps, publishedComps, favorites, showFavoritesOnly,
        searchQuery, effectiveTier, environment, sortMode, minGames
    ) {
        val baseList = if (showFavoritesOnly) {
            val compsById = comps.associateBy { it.id }
            favorites.filter { it.environment == environment.name }.map { fav ->
                compsById[fav.compId.ifBlank { fav.id }] ?: fav.toMetaComp()
            }
        } else {
            publishedComps
        }
        val query = searchQuery.trim()
        val filtered = baseList.filter { comp ->
            // Website search: title / core units / traits / playstyle.
            val matchesSearch = query.isEmpty() ||
                comp.title.contains(query, ignoreCase = true) ||
                comp.coreUnits.any { it.contains(query, ignoreCase = true) } ||
                comp.traits.any { it.contains(query, ignoreCase = true) } ||
                comp.playstyle.contains(query, ignoreCase = true)
            val matchesTier = effectiveTier == "ALL" || comp.tier.label == effectiveTier
            val matchesSample = minGames <= 0L ||
                (comp.hasRealStats && comp.games >= minGames)
            matchesSearch && matchesTier && matchesSample
        }
        // Website sorts; missing stats always last.
        when (sortMode) {
            "avg" -> filtered.sortedWith(
                compareByDescending<MetaComp> { it.hasRealStats }
                    .thenBy { if (it.hasRealStats) it.avgPlacement else Double.MAX_VALUE }
            )
            "win" -> filtered.sortedWith(
                compareByDescending<MetaComp> { it.hasRealStats }
                    .thenByDescending { it.winRate }
            )
            "top4" -> filtered.sortedWith(
                compareByDescending<MetaComp> { it.hasRealStats }
                    .thenByDescending { it.top4Rate }
            )
            "pick" -> filtered.sortedWith(
                compareByDescending<MetaComp> { it.hasRealStats }
                    .thenByDescending { it.pickRate }
            )
            "games" -> filtered.sortedByDescending { it.games }
            else -> filtered
        }
    }

    val compsByTier = remember(displayedComps) { groupCompsByTier(displayedComps) }

    // Header data: set label / patch / count / updated / games are all
    // derived from the synced data — nothing hardcoded.
    val setLabel = remember(publishedComps, liveVersionInfo, environment) {
        publishedComps.firstOrNull { it.setName.isNotBlank() }?.setName
            ?: if (environment == TftEnvironment.LIVE) {
                liveVersionInfo?.liveSetName
            } else {
                liveVersionInfo?.pbeSetName
            }?.takeIf { it.isNotBlank() }
            ?: environment.setName
    }
    val livePatch = liveVersionInfo?.livePatchVersion?.trim().orEmpty()
    val pbePatch = liveVersionInfo?.pbePatchVersion?.trim().orEmpty()
    val envPatch = if (environment == TftEnvironment.LIVE) livePatch else pbePatch
    val updatedLine = remember(publishedComps, environment, envPatch) {
        val stamp = publishedComps.maxOfOrNull { it.updatedAtMillis } ?: 0L
        if (stamp <= 0L) {
            ""
        } else {
            val time = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK).format(Date(stamp))
            val games = publishedComps.sumOf { it.games }
            buildString {
                append("${environment.label} patch ${envPatch.ifBlank { "unknown" }} \u00b7 ${relAgoText(stamp)} ($time)")
                if (games > 0L) append(" \u00b7 ${fmtGames(games)} games behind listed comps")
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useSideDetail = maxWidth >= 680.dp && inspectedComp != null
        // Website comp-grid: 1 column on phones, 2 from 900px.
        val cardColumns = if (!useSideDetail && maxWidth >= 900.dp) 2 else 1
        val chunkedCompsByTier = remember(compsByTier, cardColumns) {
            if (cardColumns > 1) {
                compsByTier.associate { (tier, tierComps) -> tier to tierComps.chunked(cardColumns) }
            } else {
                emptyMap()
            }
        }
        val chunkedDisplayed = remember(displayedComps, cardColumns) {
            if (cardColumns > 1) displayedComps.chunked(cardColumns) else emptyList()
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(
                    modifier = if (useSideDetail) {
                        Modifier.weight(0.46f).fillMaxHeight()
                    } else {
                        Modifier.fillMaxSize()
                    },
                    contentPadding = PaddingValues(
                        start = 14.dp, end = 14.dp, top = 14.dp, bottom = 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Column {
                            Text(
                                text = "\u2190 Home",
                                color = WebTeal,
                                fontSize = 15.sp,
                                modifier = Modifier
                                    .clickable { onGoHome() }
                                    .padding(bottom = 6.dp)
                            )
                            Text(
                                text = "Meta comps \u2014 ${environment.label}",
                                color = WebText,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 25.sp,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                            )
                            // Website list header (parity pass 2): the
                            // subtitle is just "Set · N comps" and the
                            // patch/updated/games line is its own
                            // full-width stamp pill with a gold left bar
                            // and gold LIVE lead — not one long muted
                            // sentence under the title.
                            Text(
                                text = "$setLabel \u00b7 ${publishedComps.size} comps",
                                color = WebMuted,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            if (updatedLine.isNotBlank()) {
                                val stampParts = updatedLine.split(" \u00b7 ", limit = 2)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                        .height(IntrinsicSize.Min)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(WebCard)
                                        .border(1.dp, WebLine, RoundedCornerShape(14.dp)),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .fillMaxHeight()
                                            .background(WebGold)
                                    )
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(
                                                SpanStyle(
                                                    color = WebGold,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            ) { append(stampParts[0]) }
                                            if (stampParts.size > 1) {
                                                append(" \u00b7 ")
                                                withStyle(SpanStyle(color = WebMuted)) {
                                                    append(stampParts[1])
                                                }
                                            }
                                        },
                                        fontSize = 13.sp, lineHeight = 18.sp,
                                        modifier = Modifier.padding(
                                            horizontal = 12.dp, vertical = 10.dp
                                        )
                                    )
                                }
                            }
                            // Patch state is global now (overhaul):
                            // the top-bar switch owns LIVE/PBE for
                            // every screen, so this page no longer
                            // carries its own toggle. PBE keeps its
                            // honesty label wherever it shows.
                            if (environment == TftEnvironment.PBE) {
                                Text(
                                    text = "PBE \u2014 small samples \u2014 stats still forming",
                                    color = Color(0xFFC4B5FD),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                        .testTag("comps_pbe_note")
                                )
                            }
                            // Collapsed "About these stats" details, as web.
                            Text(
                                text = "About these stats \u00b7 \ud83c\udfaf Comp finder " +
                                    "\u00b7 \ud83e\udde9 Team builder " +
                                    if (statsOpen) "\u25b4" else "\u25be",
                                color = WebMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier
                                    .clickable { statsOpen = !statsOpen }
                                    .padding(vertical = 4.dp)
                            )
                            if (statsOpen) {
                                AboutStatsText(
                                    environment = environment,
                                    onOpenFinder = onOpenFinder,
                                    onOpenBuilder = onOpenBuilder
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            // Proof-approved declutter (20 Dec 2026):
                            // search always visible + 4 quick chips,
                            // everything else behind one Filters toggle.
                            var filtersOpen by rememberSaveable { mutableStateOf(false) }
                            val activeFilters = (if (sortMode != "tier") 1 else 0) +
                                (if (minGames > 0L) 1 else 0) +
                                (if (showFavoritesOnly) 1 else 0)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                WebSearchField(
                                    value = searchQuery,
                                    placeholder = "Search comps, units or traits\u2026",
                                    onChange = { searchQuery = it },
                                    modifier = Modifier.weight(1f),
                                    testTag = "meta_search_input",
                                    focusRequester = searchFocus
                                )
                                if (searchQuery.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(WebCard)
                                            .border(1.dp, WebLine, RoundedCornerShape(14.dp))
                                            .clickable { searchQuery = "" }
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "\u2715 Clear",
                                            color = WebText,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            // Tier deck rail (overhaul): every tier
                            // with its REAL count from the current
                            // data; tapping a tier filters the deck.
                            TierDeckRail(
                                comps = publishedComps,
                                effectiveTier = effectiveTier,
                                onSelect = { selectedTier = it }
                            )
                            Spacer(Modifier.height(8.dp))
                            // Website: Filters is a full-width card row
                            // with a chevron, not a small chip (pass 2).
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(WebCard)
                                    .border(1.dp, WebLine, RoundedCornerShape(14.dp))
                                    .clickable { filtersOpen = !filtersOpen }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (activeFilters > 0) {
                                        "Filters ($activeFilters active)"
                                    } else {
                                        "Filters"
                                    },
                                    color = WebText, fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (filtersOpen) "\u25b4" else "\u25be",
                                    color = WebMuted, fontSize = 14.sp
                                )
                            }
                            if (filtersOpen) {
                                Spacer(Modifier.height(8.dp))
                                val sortLabel = when (sortMode) {
                                    "avg" -> "Avg place"
                                    "win" -> "Win %"
                                    "top4" -> "Top 4 %"
                                    "pick" -> "Pick rate"
                                    "games" -> "Games"
                                    else -> "Tier (S \u2192 C)"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    WebDropdown(
                                        label = sortLabel,
                                        options = listOf(
                                            "tier" to "Tier (S \u2192 C)",
                                            "avg" to "Avg place",
                                            "win" to "Win %",
                                            "top4" to "Top 4 %",
                                            "pick" to "Pick rate",
                                            "games" to "Games"
                                        ),
                                        selectedKey = sortMode,
                                        onSelect = { sortMode = it },
                                        modifier = Modifier.weight(1f)
                                    )
                                    WebDropdown(
                                        label = if (effectiveTier == "ALL") {
                                            "All tiers"
                                        } else {
                                            if (effectiveTier == "X") "unrated" else "$effectiveTier-tier"
                                        },
                                        options = listOf("ALL" to "All tiers") +
                                            presentTiers.map { it.label to it.tierLabel },
                                        selectedKey = effectiveTier,
                                        onSelect = { selectedTier = it },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                WebDropdown(
                                    label = when (minGames) {
                                        100L -> "100+ games"
                                        1_000L -> "1,000+ games"
                                        10_000L -> "10,000+ games (large sample)"
                                        else -> "Any sample size"
                                    },
                                    options = listOf(
                                        "0" to "Any sample size",
                                        "100" to "100+ games",
                                        "1000" to "1,000+ games",
                                        "10000" to "10,000+ games (large sample)"
                                    ),
                                    selectedKey = minGames.toString(),
                                    onSelect = { minGames = it.toLongOrNull() ?: 0L },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FavTogglePill(
                                        label = "\u2605 Favourites only",
                                        on = showFavoritesOnly,
                                        onClick = { showFavoritesOnly = !showFavoritesOnly }
                                    )
                                    FavTogglePill(
                                        label = "\ud83c\udfa8 Skins ${if (showSkins) "on" else "off"}",
                                        on = showSkins,
                                        onClick = {
                                            val next = !showSkins
                                            TftAssetIconResolver.updateShowChampionSkins(next)
                                            context.getSharedPreferences(
                                                "tft_ui_prefs",
                                                android.content.Context.MODE_PRIVATE
                                            ).edit().putBoolean("show_champion_skins", next).apply()
                                        },
                                        testTag = "skins_toggle_chip"
                                    )
                                }
                            }
                        }
                    }

                    if (displayedComps.isEmpty()) {
                        item(key = "empty_comps", contentType = "empty_state") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = when {
                                        publishedComps.isNotEmpty() || showFavoritesOnly ->
                                            "No comps match \u2014 clear filters to see every comp."
                                        isRefreshing -> "Loading Tactician's Forge\u2026"
                                        else -> "Comp data has not loaded yet \u2014 " +
                                            "check back after the next site build."
                                    },
                                    color = WebMuted,
                                    fontSize = 15.sp
                                )
                                if (publishedComps.isNotEmpty() || showFavoritesOnly) {
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(WebGold)
                                            .clickable {
                                                searchQuery = ""
                                                selectedTier = "ALL"
                                                sortMode = "tier"
                                                minGames = 0L
                                                showFavoritesOnly = false
                                            }
                                            .padding(horizontal = 18.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Clear filters",
                                            color = Color(0xFF1A1200),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (publishedComps.isEmpty() && !isRefreshing) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(WebCard)
                                            .border(1.dp, WebLine, RoundedCornerShape(14.dp))
                                            .clickable { onRefreshSync() }
                                            .padding(horizontal = 18.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "Sync ${environment.label} comps",
                                            color = WebText,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    } else if (sortMode != "tier") {
                        if (cardColumns > 1) {
                            items(
                                items = chunkedDisplayed,
                                key = { row -> "sorted_row_${row.joinToString("_") { it.id }}" },
                                contentType = { "comp_card_row" }
                            ) { rowComps ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowComps.forEach { comp ->
                                        MetaCompCard(
                                            comp = comp,
                                            isFavorite = favoriteIds.contains(comp.id),
                                            trendDataForming = trendDataForming,
                                            patchChips = proofCatalog?.patchChipsFor(comp) ?: ("" to emptyList()),
                                            lockedNames = proofCatalog?.let { d -> comp.hexPlacements.map { it.unitName }.filter { d.isUnlockable(it) } }.orEmpty(),
                                            onCardClick = { inspectedComp = comp },
                                            onChampionClick = { unitName, cost ->
                                                inspectedChampion = unitName to cost
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(cardColumns - rowComps.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            items(
                                items = displayedComps,
                                key = { "sorted_${it.id}" },
                                contentType = { "comp_card" }
                            ) { comp ->
                                MetaCompCard(
                                    comp = comp,
                                    isFavorite = favoriteIds.contains(comp.id),
                                    trendDataForming = trendDataForming,
                                    patchChips = proofCatalog?.patchChipsFor(comp) ?: ("" to emptyList()),
                                    lockedNames = proofCatalog?.let { d -> comp.hexPlacements.map { it.unitName }.filter { d.isUnlockable(it) } }.orEmpty(),
                                    onCardClick = { inspectedComp = comp },
                                    onChampionClick = { unitName, cost ->
                                        inspectedChampion = unitName to cost
                                    }
                                )
                            }
                        }
                    } else {
                        compsByTier.forEach { (tier, tierComps) ->
                            item(key = "tier_header_${tier.name}", contentType = "tier_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SolidTierPill(tier)
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        color = WebLine
                                    )
                                    Text(
                                        text = "${tierComps.size}",
                                        color = WebMuted,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                            if (cardColumns > 1) {
                                val chunkedRows = chunkedCompsByTier[tier].orEmpty()
                                items(
                                    items = chunkedRows,
                                    key = { row ->
                                        "${tier.name}_row_${row.joinToString("_") { it.id }}"
                                    },
                                    contentType = { "comp_card_row" }
                                ) { rowComps ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        rowComps.forEach { comp ->
                                            MetaCompCard(
                                                comp = comp,
                                                isFavorite = favoriteIds.contains(comp.id),
                                                trendDataForming = trendDataForming,
                                                patchChips = proofCatalog?.patchChipsFor(comp) ?: ("" to emptyList()),
                                                lockedNames = proofCatalog?.let { d -> comp.hexPlacements.map { it.unitName }.filter { d.isUnlockable(it) } }.orEmpty(),
                                                onCardClick = { inspectedComp = comp },
                                                onChampionClick = { unitName, cost ->
                                                    inspectedChampion = unitName to cost
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(cardColumns - rowComps.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else {
                                items(
                                    items = tierComps,
                                    key = { "${tier.name}_${it.id}" },
                                    contentType = { "comp_card" }
                                ) { comp ->
                                    MetaCompCard(
                                        comp = comp,
                                        isFavorite = favoriteIds.contains(comp.id),
                                        trendDataForming = trendDataForming,
                                        patchChips = proofCatalog?.patchChipsFor(comp) ?: ("" to emptyList()),
                                        lockedNames = proofCatalog?.let { d -> comp.hexPlacements.map { it.unitName }.filter { d.isUnlockable(it) } }.orEmpty(),
                                        onCardClick = { inspectedComp = comp },
                                        onChampionClick = { unitName, cost ->
                                            inspectedChampion = unitName to cost
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (displayedComps.isNotEmpty()) {
                        item {
                            Text(
                                text = "Tiers: S \u2264 4.15 avg \u00b7 A \u2264 4.42 \u00b7 " +
                                    "B \u2264 4.68 \u00b7 else C \u00b7 UNRATED = stats forming, " +
                                    "no games yet. Tap a comp for the hex " +
                                    "board, level guide and items.",
                                color = WebMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }

                if (useSideDetail) {
                    val sideComp = inspectedComp
                    if (sideComp != null) {
                        val isFav = favoriteIds.contains(sideComp.id)
                        val isPinned = pinnedIds.contains(sideComp.id)
                        HextechPanelCard(
                            accentBorder = true,
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight()
                                .padding(top = 16.dp, end = 16.dp, bottom = 16.dp)
                                .testTag("meta_side_detail_pane")
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 8.dp, top = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Composition Details",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    IconButton(
                                        onClick = { inspectedComp = null },
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("meta_side_detail_close")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Close detail panel",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                CompDetailSheetContent(
                                    comp = sideComp,
                                    isFavorite = isFav,
                                    isPinned = isPinned,
                                    isCodeCopied = copiedCompId == sideComp.id,
                                    champions = champions,
                                    allComps = comps,
                                    trendDataForming = trendDataForming,
                                    onCopyCode = { onCopyCompCode(sideComp) },
                                    onToggleFavorite = { onToggleFavorite(sideComp) },
                                    onTogglePin = {
                                        // Session-pin fix (Jordon 23 Dec
                                        // 2026 00:54): the pin gateway
                                        // itself saves the comp as a
                                        // favourite when pinning one
                                        // that isn't saved yet — the
                                        // old save-first detour through
                                        // onToggleFavorite was what
                                        // made EVERY save a pin.
                                        onTogglePin(sideComp.id, !isPinned)
                                    },
                                    onChampionClick = { unitName, cost ->
                                        inspectedChampion = unitName to cost
                                    },
                                    onOpenComp = { inspectedComp = it }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!useSideDetail) {
            inspectedComp?.let { comp ->
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                val isFav = favoriteIds.contains(comp.id)
                val isPinned = pinnedIds.contains(comp.id)
                ModalBottomSheet(
                    onDismissRequest = { inspectedComp = null },
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    CompDetailSheetContent(
                        comp = comp,
                        isFavorite = isFav,
                        isPinned = isPinned,
                        isCodeCopied = copiedCompId == comp.id,
                        champions = champions,
                        allComps = comps,
                        trendDataForming = trendDataForming,
                        onCopyCode = { onCopyCompCode(comp) },
                        onToggleFavorite = { onToggleFavorite(comp) },
                        onTogglePin = {
                            // Session-pin fix (Jordon 23 Dec 2026
                            // 00:54): see the side-detail pane — the
                            // pin gateway saves-if-needed itself.
                            onTogglePin(comp.id, !isPinned)
                        },
                        onChampionClick = { unitName, cost ->
                            inspectedChampion = unitName to cost
                        },
                        onOpenComp = { inspectedComp = it }
                    )
                }
            }
        }

        inspectedChampion?.let { (champName, champCost) ->
            ChampionDetailModalSheet(
                championName = champName,
                environment = environment,
                champions = champions,
                comps = comps,
                items = items,
                fallbackCost = champCost,
                onDismiss = { inspectedChampion = null },
                onSelectChampion = { nextName, nextCost ->
                    inspectedChampion = nextName to nextCost
                },
                onOpenComp = { targetComp ->
                    inspectedChampion = null
                    inspectedComp = targetComp
                }
            )
        }
    }

    if (showCreateDialog) {
        CreateCustomCompDialog(
            defaultEnvironment = environment,
            onDismiss = { showCreateDialog = false },
            onSave = { title, env, tier, playstyle, carry, units, notes ->
                onCreateCustomComp(title, env, tier, playstyle, carry, units, notes)
                showCreateDialog = false
            }
        )
    }
}

/** Website "About these stats" paragraph, finder/builder as teal links. */
@Composable
private fun AboutStatsText(
    environment: TftEnvironment,
    onOpenFinder: (() -> Unit)?,
    onOpenBuilder: (() -> Unit)?
) {
    val text = remember(environment, onOpenFinder, onOpenBuilder) {
        buildAnnotatedString {
            append("Got units or items already? ")
            if (onOpenFinder != null) {
                pushStringAnnotation("finder", "finder")
                withStyle(SpanStyle(color = WebTeal)) { append("Comp finder") }
                pop()
            } else {
                append("Comp finder")
            }
            append(" ranks comps by overlap. Building your own? ")
            if (onOpenBuilder != null) {
                pushStringAnnotation("builder", "builder")
                withStyle(SpanStyle(color = WebTeal)) { append("Team builder") }
                pop()
            } else {
                append("Team builder")
            }
            append(".")
            if (environment == TftEnvironment.PBE) {
                append(" PBE comps carry PBE stats \u2014 boards are the same as LIVE.")
            }
            append(" " + dataTrustNoteText())
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        color = WebMuted,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        onTextLayout = { layout = it },
        modifier = Modifier
            .padding(top = 4.dp)
            .pointerInput(text, onOpenFinder, onOpenBuilder) {
                detectTapGestures { offset ->
                    val result = layout ?: return@detectTapGestures
                    val position = result.getOffsetForPosition(offset)
                    text.getStringAnnotations(position, position).firstOrNull()?.let { ann ->
                        when (ann.tag) {
                            "finder" -> onOpenFinder?.invoke()
                            "builder" -> onOpenBuilder?.invoke()
                        }
                    }
                }
            }
    )
}

/**
 * Website .comp-card exactly: teal title + solid tier pill, meta line
 * with pick rate, games/trend line, up to 4 plain trait pills, roster of
 * up to 9 square 34dp faces in board order, "★ Saved" line. The whole
 * card opens the comp; saving / pinning / copy-code live on the detail
 * (as on the website), not on the card.
 */
@OptIn(ExperimentalLayoutApi::class)
/** Tier deck rail: one box per tier (S/A/B/C/X) with the real comp
 *  count for this environment, plus an All box. Counts come from the
 *  published comp list — never typed in. X is labelled "unrated",
 *  matching the design note. */
@Composable
private fun TierDeckRail(
    comps: List<MetaComp>,
    effectiveTier: String,
    onSelect: (String) -> Unit
) {
    val counts = remember(comps) { comps.groupingBy { it.tier }.eachCount() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().testTag("comps_tier_rail")
    ) {
        TierRailBox(
            letter = "ALL",
            count = comps.size,
            fill = WebCard,
            onFill = WebText,
            selected = effectiveTier == "ALL",
            modifier = Modifier.weight(1f)
        ) { onSelect("ALL") }
        TierRank.entries.sortedBy { it.sortOrder }.forEach { tier ->
            val count = counts[tier] ?: 0
            if (count == 0) return@forEach
            TierRailBox(
                letter = if (tier == TierRank.X) "X" else tier.label,
                count = count,
                fill = webTierColor(tier),
                onFill = webTierOnColor(tier),
                selected = effectiveTier == tier.label,
                modifier = Modifier.weight(1f)
            ) { onSelect(tier.label) }
        }
    }
    if (effectiveTier == "X") {
        Text(
            text = "X = new / unrated \u2014 guide only, stats still forming.",
            color = WebMuted, fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun TierRailBox(
    letter: String,
    count: Int,
    fill: Color,
    onFill: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(fill)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) WebText else fill,
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 7.dp)
    ) {
        Text(
            text = letter,
            color = onFill, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
        )
        Text(
            text = "$count",
            color = onFill, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetaCompCard(
    comp: MetaComp,
    isFavorite: Boolean,
    trendDataForming: Boolean,
    patchChips: Pair<String, List<Pair<String, Boolean>>> = "" to emptyList(),
    lockedNames: List<String> = emptyList(),
    onCardClick: () -> Unit,
    onChampionClick: ((String, Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(WebCard)
            .border(1.dp, WebLine, RoundedCornerShape(14.dp))
            .clickable { onCardClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("comp_card_${comp.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Tier deck box (overhaul): the row is judgeable before
            // opening — tier box first, like the website deck.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(webTierColor(comp.tier))
            ) {
                Text(
                    text = comp.tier.label,
                    color = webTierOnColor(comp.tier),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
            Text(
                text = comp.title,
                color = WebTeal,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            SolidTierPill(comp.tier)
        }
        Text(
            text = buildString {
                if (comp.playstyle.isNotBlank()) append("${comp.playstyle} \u00b7 ")
                append(comp.environment.label)
                if (comp.hasRealStats) {
                    append(" \u00b7 avg ${fmtStat(comp.avgPlacement)}")
                    append(" \u00b7 top 4 ${fmtStat(comp.top4Rate)}%")
                    append(" \u00b7 win ${fmtStat(comp.winRate)}%")
                    append(" \u00b7 ${fmtGames(comp.games)} games")
                } else {
                    append(" \u00b7 stats forming")
                }
            },
            color = WebMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(top = 3.dp)
        )
        val trend = trendLabel(comp, trendDataForming)
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = trend.color)) { append(trend.text) }
            },
            color = WebMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(top = 3.dp)
        )
        PatchChipsRow(patchChips.first, patchChips.second)
        if (lockedNames.isNotEmpty()) {
            Text(
                text = "\ud83d\udd13 Locked: ${lockedNames.joinToString(", ")} \u2014 unlock path in the comp",
                color = WebMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Text(
            text = "Match sample \u00b7 " + if (comp.hasRealStats) {
                "${fmtGames(comp.games)} games (${sampleBand(comp)})"
            } else {
                "no games yet"
            } + " \u00b7 Tier: Calculated from avg place",
            color = WebMuted,
            fontSize = 11.5.sp,
            modifier = Modifier.padding(top = 3.dp)
        )
        if (comp.traits.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                comp.traits.take(4).forEach { trait ->
                    PlainPill(text = traitPillLabel(trait))
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val roster = remember(comp.hexPlacements, comp.coreUnits, comp.carryName) {
                if (comp.hexPlacements.isNotEmpty()) {
                    comp.hexPlacements.take(9).map { placement ->
                        Triple(
                            placement.unitName,
                            placement.cost,
                            placement.isCarry ||
                                placement.unitName.equals(comp.carryName, ignoreCase = true)
                        )
                    }
                } else {
                    comp.coreUnits.take(9).map { unit ->
                        Triple(
                            unit,
                            resolveCompUnitCost(unit, comp),
                            unit.equals(comp.carryName, ignoreCase = true)
                        )
                    }
                }
            }
            roster.forEach { (unit, cost, isCarry) ->
                ChampionFace(
                    name = unit,
                    cost = cost,
                    environment = comp.environment,
                    size = 34.dp,
                    carry = isCarry,
                    locked = unit in lockedNames,
                    onClick = onChampionClick?.let { cb -> { cb(unit, cost) } }
                )
            }
        }
        // Carry + tank lines (overhaul deck rows): same item-role
        // rule as the COTD hero and the website — carry holder first,
        // then frontmost non-carry holders as tanks, only where the
        // board data actually gives them items.
        val deckCarry = remember(comp.hexPlacements, comp.carryName) {
            comp.hexPlacements.firstOrNull { it.isCarry }
                ?: comp.hexPlacements.firstOrNull {
                    it.unitName.equals(comp.carryName, ignoreCase = true)
                }
        }
        val deckTanks = remember(comp.hexPlacements, deckCarry) {
            val holders = comp.hexPlacements.filter { it.items.isNotEmpty() && it !== deckCarry }
            val frontRow = holders.minOfOrNull { it.row } ?: 99
            if (frontRow <= 1) holders.filter { it.row == frontRow } else emptyList()
        }
        if (deckCarry != null && deckCarry.items.isNotEmpty()) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = WebGold, fontWeight = FontWeight.Bold)) {
                        append("\u2694 Carry: ")
                    }
                    append("${deckCarry.unitName} \u2014 ${deckCarry.items.joinToString(" / ")}")
                },
                color = WebText, fontSize = 12.5.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(top = 7.dp)
            )
        }
        deckTanks.forEach { tank ->
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color(0xFF7DD3FC), fontWeight = FontWeight.Bold)) {
                        append("\uD83D\uDEE1 Tank: ")
                    }
                    append("${tank.unitName} \u2014 ${tank.items.joinToString(" / ")}")
                },
                color = WebText, fontSize = 12.5.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        Text(
            text = if (isFavorite) "\u2605 Saved" else "",
            color = WebMuted2,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/** "3 Choreographer" -> count prefix + display name, as the website. */
private fun traitPillLabel(trait: String): String {
    val match = Regex("""^(\d+)\s+(.*)$""").find(trait.trim())
    return if (match != null) {
        "${match.groupValues[1]} ${normalizeFilterLabel(match.groupValues[2])}"
    } else {
        normalizeFilterLabel(trait)
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = WebMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AppCopyCodeButton(
    compTitle: String,
    copied: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val hextech = LocalHextechColors.current
    val accent = if (copied) hextech.buff else MaterialTheme.colorScheme.secondary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = if (copied) 0.28f else 0.18f),
        border = BorderStroke(1.3.dp, accent.copy(alpha = if (copied) 0.95f else 0.75f)),
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                contentDescription = if (copied) {
                    "Copied TFT Team Planner code for $compTitle"
                } else {
                    "Copy TFT Team Planner code for $compTitle"
                },
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (copied) "Copied!" else "Copy Code",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

/** Website contestedBand(), derived from pick rate and labelled as such. */
internal fun contestedBand(comp: MetaComp): String {
    if (!comp.hasRealStats) return "Not known yet"
    return when {
        comp.pickRate >= 5.0 -> "Very contested"
        comp.pickRate >= 2.0 -> "Contested"
        comp.pickRate >= 0.8 -> "Somewhat contested"
        else -> "Quiet"
    }
}

/**
 * Website comp-code panel (parity pass 2): gold-bordered card
 * directly under the stats strip, solid gold copy button (flips
 * teal once copied), the code itself in a dashed box, and the
 * plain-English explainer — replacing the old lone outlined
 * "Copy Team Planner Code" button near the bottom of the page.
 * Copy behaviour is unchanged: [onCopyCode] still runs the same
 * clipboard path and the button keeps its detail_copy_code testTag.
 */
@Composable
private fun CompCodePanel(
    comp: MetaComp,
    isCodeCopied: Boolean,
    onCopyCode: (() -> Unit)?
) {
    val code = comp.teamPlannerCode.trim()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(WebCard)
            .border(1.dp, WebGoldDim, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Comp code",
                color = WebGold, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            WebPill(
                if (comp.id.startsWith("custom_")) "Built from core units" else "Listed code"
            )
        }
        if (code.isBlank()) {
            Text(
                text = "No Team Planner code can be built for this comp yet \u2014 its units " +
                    "have no code-table entries, so none is invented.",
                color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
        } else {
            if (onCopyCode != null) {
                val units = comp.hexPlacements.map { it.unitName }.distinct()
                    .ifEmpty { comp.coreUnits.distinct() }.size
                Button(
                    onClick = onCopyCode,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isCodeCopied) WebTeal else WebGold,
                        contentColor = if (isCodeCopied) WebOnTeal else WebOnGold
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .height(52.dp)
                        .testTag("detail_copy_code_${comp.id}")
                ) {
                    Icon(
                        if (isCodeCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isCodeCopied) "\u2713 Copied \u2014 paste in TFT"
                        else "\u29c9 Copy comp code \u00b7 $units units",
                        fontWeight = FontWeight.Bold, fontSize = 15.5.sp
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x08FFFFFF))
                    .drawBehind {
                        drawRoundRect(
                            color = WebLine,
                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(6.dp.toPx(), 4.dp.toPx())
                                )
                            )
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    code, color = WebText, fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "One tap copies it \u2014 paste into TFT's Team Planner. " +
                    "Champions only: no items, stars or positions.",
                color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CompDetailSheetContent(
    comp: MetaComp,
    isFavorite: Boolean,
    isPinned: Boolean,
    isCodeCopied: Boolean = false,
    champions: List<ChampionTierEntry> = emptyList(),
    allComps: List<MetaComp> = emptyList(),
    trendDataForming: Boolean = false,
    onCopyCode: (() -> Unit)? = null,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onChampionClick: ((String, Int) -> Unit)? = null,
    onOpenComp: (MetaComp) -> Unit = {}
) {
    // Unlock wiring (Jordon, 22 Dec): one catalog handle for the whole
    // page — the locked-unit set drives the padlock badges, and
    // tapping a locked champion opens the unlock popup.
    val catalog = rememberNativeCatalog()
    val lockedUnits = remember(comp.id, catalog) {
        val names = (comp.hexPlacements.map { it.unitName } + comp.coreUnits).distinct()
        catalog?.let { d -> names.filter { d.unlockFor(it) != null }.toSet() } ?: emptySet()
    }
    var unlockPopupUnit by remember(comp.id) { mutableStateOf<String?>(null) }
    val openUnlockPopup: (String) -> Unit = { unlockPopupUnit = it }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(androidx.compose.runtime.remember(comp.id) { androidx.compose.foundation.ScrollState(0) })
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text(
                text = comp.title,
                color = WebText,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 25.sp
            )
            if (comp.metaTitle.isNotBlank()) {
                Text(
                    text = comp.metaTitle,
                    color = WebMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SolidTierPill(comp.tier)
                val envFill = if (comp.environment == TftEnvironment.PBE) WebTeal else WebGold
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(envFill)
                        .border(1.dp, envFill, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${comp.environment.label} \u00b7 " +
                            comp.patchTag.ifBlank { "patch unknown" },
                        color = if (comp.environment == TftEnvironment.PBE) {
                            WebOnTeal
                        } else {
                            WebOnGold
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                if (comp.playstyle.isNotBlank()) PlainPill(comp.playstyle)
                if (comp.difficulty.isNotBlank()) PlainPill(comp.difficulty)
            }
        }

        // Stats strip in the header, directly under the title — the
        // website comp page moved it there in the Reborn overhaul
        // (AVG/TOP 4/WIN/PICK/GAMES/TREND), or the honest
        // stats-forming notice — never avg 0.00 placeholders.
        if (comp.hasRealStats) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WebBg2)
                    .border(1.dp, WebLine, RoundedCornerShape(12.dp))
                    .testTag("comp_detail_stats_${comp.id}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Website comp page strip has exactly five cells
                // (AVG/TOP 4/WIN/PICK/GAMES) — the extra TREND cell
                // was an app-only addition (parity pass 2). Trend
                // still shows on the comp cards in the list.
                StatCell("AVG", fmtStat(comp.avgPlacement), WebTeal, Modifier.weight(1f))
                StatCell("TOP 4", "${fmtStat(comp.top4Rate)}%", WebGold, Modifier.weight(1f))
                StatCell("WIN", "${fmtStat(comp.winRate)}%", Color(0xFFC084FC), Modifier.weight(1f))
                StatCell("PICK", "${fmtStat(comp.pickRate)}%", WebTeal, Modifier.weight(1f))
                StatCell("GAMES", fmtGames(comp.games), WebTeal, Modifier.weight(1f))
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WebGold.copy(alpha = 0.10f))
                    .border(1.dp, WebGold.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 13.dp, vertical = 11.dp)
            ) {
                Text(
                    text = "Stats forming \u2014 no ranked games back this guide yet, " +
                        "so no average, top-4, win or pick rate is shown.",
                    color = WebText,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            }
        }

        // Unlock path sits directly under the header/stats strip
        // (Jordon, 22 Dec: "Should unlock path be so far down?") —
        // a player sees locked units and their quests before
        // positioning and items detail. Same move on the website.
        UnlockPathSection(comp, catalog)

        // Website order: the comp code panel sits directly under the
        // stats strip (parity pass 2) — gold-bordered panel, solid
        // gold copy button, the code itself in a dashed box. It used
        // to be a lone outlined button near the bottom of the page.
        CompCodePanel(comp = comp, isCodeCopied = isCodeCopied, onCopyCode = onCopyCode)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onToggleFavorite,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Icon(
                    if (isFavorite) Icons.Default.Star else Icons.Outlined.StarOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isFavorite) "\u2605 Saved" else "\u2606 Save comp",
                    fontWeight = FontWeight.Bold
                )
            }
            FilledTonalButton(
                onClick = onTogglePin,
                shape = RoundedCornerShape(14.dp),
                // Website comp page: the overlay CTA is a solid teal
                // block (.rb-overlay-cta) — the app's washed-out tonal
                // button looked weaker than the site's. Pinned state
                // flips to solid gold so the state still reads at a
                // glance. Same tap behaviour as before.
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isPinned) WebGold else WebTeal,
                    contentColor = if (isPinned) WebOnGold else WebOnTeal
                ),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Icon(
                    if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isPinned) "Pinned Overlay" else "Pin to Overlay",
                    fontWeight = FontWeight.Bold, fontSize = 16.sp
                )
            }
        }

        // Cockpit zones (overhaul): Board / Items / Plan / More as a
        // tap-switch under the header + Unlock Path strip, instead of
        // one endless scroll. Every pre-overhaul section lives in
        // exactly one zone (see APK-NOTES mapping).
        var zone by remember(comp.id) { mutableStateOf("Board") }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().testTag("comp_zones_${comp.id}")
        ) {
            listOf("Board", "Items", "Plan", "More").forEach { name ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (zone == name) WebGold else WebCard)
                        .border(1.dp, if (zone == name) WebGold else WebLine, RoundedCornerShape(999.dp))
                        .clickable { zone = name }
                        .padding(vertical = 8.dp)
                        .testTag("comp_zone_$name")
                ) {
                    Text(
                        text = name,
                        color = if (zone == name) WebOnGold else WebMuted,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }

        if (zone == "Board") {
        var hexMode by remember(comp.id) { mutableStateOf("normal") }
        val carryPlacement = comp.hexPlacements.firstOrNull { it.isCarry }
            ?: comp.hexPlacements.firstOrNull { it.unitName.equals(comp.carryName, true) }
        val mirrored = when (hexMode) {
            "mirror" -> true
            "carry-left" -> (carryPlacement?.col ?: 3) > 3
            "carry-right" -> (carryPlacement?.col ?: 3) < 3
            else -> false
        }
        Text(
            text = "Hex board \u2014 frontline top, backline bottom" +
                if (mirrored) " (mirrored)" else "",
            color = WebGold, fontSize = 16.sp, fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "normal" to "Standard", "mirror" to "Mirror board",
                "carry-left" to "Carry left", "carry-right" to "Carry right"
            ).forEach { (mode, label) ->
                ProofChip(label, hexMode == mode) { hexMode = mode }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Mirror / carry-side variants swap left and right only \u2014 same units, " +
                    "same rows. Use the side that puts your carry away from the enemy carry.",
                color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp,
                modifier = Modifier.weight(1f, fill = false)
            )
            SrcTag("Calculated")
        }
        com.example.ui.components.TftInteractiveHexBoard(
            comp = if (mirrored) {
                comp.copy(hexPlacements = comp.hexPlacements.map { it.copy(col = 6 - it.col) })
            } else {
                comp
            },
            champions = champions,
            onChampionClick = onChampionClick,
            compact = false,
            squareCells = true,
            lockedUnits = lockedUnits,
            onLockedUnitTap = { unit -> openUnlockPopup(unit.unitName) }
        )
        HexWhySection(comp, mirrored)
        }
        if (zone == "Items") {
        ItemsByRoleSection(
            comp,
            lockedUnits = lockedUnits,
            onLockedUnitTap = openUnlockPopup
        )
        }
        // Website section order (parity pass 2 + unlock move, 22 Dec):
        // conditional logic, stage-by-stage boards, honest numbers,
        // then the overlay CTA row where the website's PLAY IN
        // OVERLAY button sits, then traits and the roster sections.
        if (zone == "Plan") {
        ConditionalLogicSection(comp, catalog)
        CompLevelTransitionGuideSection(
            comp = comp,
            champions = champions,
            onChampionClick = onChampionClick,
            lockedUnits = lockedUnits,
            onLockedUnitClick = openUnlockPopup
        )
        HonestNumbersSection(comp)
        GamePlanSection(comp, allComps, onOpenComp)
        }


        if (zone == "More") {
        if (comp.traits.isNotEmpty()) {
            Text(
                text = "Active Synergies & Traits",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                comp.traits.forEach { trait ->
                    TftTraitChip(traitLabel = trait, environment = comp.environment)
                }
            }
        }

        CompFullBoardRosterSection(
            comp = comp,
            champions = champions,
            allComps = allComps,
            onChampionClick = onChampionClick,
            lockedUnits = lockedUnits,
            onLockedUnitClick = openUnlockPopup
        )

        Text(
            text = compTrustText(comp) +
                ". The data does not carry a rank band, so none is shown.",
            color = WebMuted,
            fontSize = 12.5.sp
        )
        Text(
            text = buildString {
                append("Contested: ${contestedBand(comp)}")
                if (comp.hasRealStats) append(" (from pick rate ${fmtStat(comp.pickRate)}%)")
                append(" \u00b7 Difficulty: ${comp.difficulty.ifBlank { "Not stated" }}")
            },
            color = WebMuted,
            fontSize = 12.5.sp
        )


        run {
            val shareContext = androidx.compose.ui.platform.LocalContext.current
            val shareClipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { shareBoardImage(shareContext, compShareCard(comp)) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("🖼️ Share board image", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        shareClipboard.setText(
                            androidx.compose.ui.text.AnnotatedString(
                                discordShareText(compShareCard(comp))))
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("💬 Copy for Discord", fontWeight = FontWeight.Bold) }
            }
        }

        if (comp.augmentPriorities.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Recommended Augments (no win-rates \u2014 that data does not exist in the feed)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f, fill = false)
                )
                SrcTag("Curated")
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                comp.augmentPriorities.forEach { aug ->
                    TftAugmentChip(augmentName = aug, environment = comp.environment)
                }
            }
        }
        RiotLegalFooter()
        }
    }

    // Unlock popup: opens when any locked champion on this page is
    // tapped (board, items-by-role faces, stage guide, roster).
    val popupUnit = unlockPopupUnit
    if (popupUnit != null) {
        ModalBottomSheet(
            onDismissRequest = { unlockPopupUnit = null },
            containerColor = WebCard
        ) {
            UnlockPopupContent(
                comp = comp,
                unitName = popupUnit,
                data = catalog,
                onDismiss = { unlockPopupUnit = null }
            )
        }
    }
}

@Composable
private fun CreateCustomCompDialog(
    defaultEnvironment: TftEnvironment,
    onDismiss: () -> Unit,
    onSave: (String, TftEnvironment, TierRank, String, String, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var env by remember { mutableStateOf(defaultEnvironment) }
    var tier by remember { mutableStateOf(TierRank.S) }
    var playstyle by remember { mutableStateOf("Fast 8") }
    var carry by remember { mutableStateOf("") }
    var unitsCsv by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Favourite Comp") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WebEnvToggle(
                    selected = env,
                    onSelect = { env = it },
                    livePatch = "",
                    pbePatch = ""
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Composition Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = carry,
                        onValueChange = { carry = it },
                        label = { Text("Main Carry") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = playstyle,
                        onValueChange = { playstyle = it },
                        label = { Text("Tempo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TierRank.entries.forEach { t ->
                        FilterChip(
                            selected = tier == t,
                            onClick = { tier = t },
                            label = { Text(t.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = unitsCsv,
                    onValueChange = { unitsCsv = it },
                    label = { Text("Units (comma-separated)") },
                    placeholder = { Text("Ahri, Ornn, Lillia, Syndra") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("In-Game Notes (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title, env, tier, playstyle, carry, unitsCsv, notes) }) {
                Text("Save & Pin")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
