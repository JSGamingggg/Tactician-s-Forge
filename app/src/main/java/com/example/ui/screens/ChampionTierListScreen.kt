package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.AugmentTier
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemTierEntry
import com.example.data.model.LiveVersionInfo
import com.example.data.model.MetaComp
import com.example.data.model.OfflineCacheStatus
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.model.TraitTierEntry
import com.example.ui.components.ChampionDetailModalSheet
import com.example.ui.components.TftAssetIconResolver
import java.util.Locale

private enum class TierCatalogTab(val label: String) {
    CHAMPIONS("Champions"),
    ITEMS("Items"),
    AUGMENTS("Augments"),
    TRAITS("Traits")
}

/**
 * Browse: chooser + website sub-pages.
 * Champions = 4-column square-face grid grouped by cost; Champion tier
 * list = S/A/B/C/X + "Not in a listed comp" rows (tier derived from the
 * current env's comps, as on the website); Items/Augments/Traits =
 * 46dp-thumb rows with the website tabs, dropdowns and recipe quick-view.
 * Row taps expand an inline detail (the app has no item/augment/trait
 * sheet yet); champion taps open the champion sheet.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChampionTierListScreen(
    environment: TftEnvironment,
    onSelectEnvironment: (TftEnvironment) -> Unit,
    champions: List<ChampionTierEntry>,
    items: List<ItemTierEntry>,
    augments: List<AugmentTierEntry>,
    liveVersionInfo: LiveVersionInfo?,
    offlineCacheStatus: OfflineCacheStatus,
    isRefreshing: Boolean,
    isGuestMode: Boolean,
    onRefreshSync: () -> Unit,
    onSignInRequested: () -> Unit,
    traits: List<TraitTierEntry> = emptyList(),
    patches: List<PatchUpdateRecord> = emptyList(),
    comps: List<MetaComp> = emptyList(),
    liveCompCount: Int = comps.count {
        it.environment == TftEnvironment.LIVE && !it.id.startsWith("custom_")
    },
    pbeCompCount: Int = comps.count {
        it.environment == TftEnvironment.PBE && !it.id.startsWith("custom_")
    },
    favoriteIds: Set<String> = emptySet(),
    pinnedIds: Set<String> = emptySet(),
    onToggleFavorite: ((MetaComp) -> Unit)? = null,
    onTogglePin: ((String, Boolean) -> Unit)? = null,
    copiedCompId: String? = null,
    onCopyCompCode: ((MetaComp) -> Unit)? = null,
    onOpenComps: () -> Unit = {},
    onOpenPatches: () -> Unit = {},
    onOpenComp: (String) -> Unit = {},
    // Optional until MainActivity wires Browse's "← Home" to the Home tab.
    onGoHome: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showChooser by rememberSaveable { mutableStateOf(true) }
    var nativePage by rememberSaveable { mutableStateOf("") }
    // Sub-page back stack (guides/builder/finder/tools): edge-swipe goes
    // back one in-app page instead of leaving the app.
    var nativePageHistory by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val openNativePage: (String) -> Unit = { page ->
        if (page != nativePage) {
            nativePageHistory = (nativePageHistory + nativePage).takeLast(20)
            nativePage = page
        }
    }
    val closeNativePage: () -> Unit = {
        nativePage = ""
        nativePageHistory = emptyList()
    }
    var showTierList by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = nativePage.isNotBlank()) {
        nativePage = nativePageHistory.lastOrNull().orEmpty()
        nativePageHistory = nativePageHistory.dropLast(1)
    }
    BackHandler(enabled = nativePage.isBlank() && showTierList) {
        showTierList = false
    }
    BackHandler(enabled = nativePage.isBlank() && !showTierList && !showChooser) {
        showChooser = true
    }
    var builderCompId by rememberSaveable { mutableStateOf("") }
    var activeSubTab by rememberSaveable { mutableStateOf(TierCatalogTab.CHAMPIONS) }

    // Website filter state (champ19UI / item19UI equivalents).
    var champQuery by rememberSaveable { mutableStateOf("") }
    var champSort by rememberSaveable { mutableStateOf("costAsc") }
    var champCost by rememberSaveable { mutableStateOf(0) } // 0 = all costs
    var champTrait by rememberSaveable { mutableStateOf("all") }
    var itemQuery by rememberSaveable { mutableStateOf("") }
    var itemCat by rememberSaveable { mutableStateOf("all") }
    var augTierKey by rememberSaveable { mutableStateOf("all") }
    var augSort by rememberSaveable { mutableStateOf("tierDesc") }
    var recipeComponent by rememberSaveable { mutableStateOf("") }

    var expandedId by remember { mutableStateOf<String?>(null) }
    var inspectedChampion by remember { mutableStateOf<Pair<String, Int?>?>(null) }
    var inspectedSynergyComp by remember { mutableStateOf<MetaComp?>(null) }

    LaunchedEffect(activeSubTab, environment, showTierList) { expandedId = null }
    LaunchedEffect(comps) {
        val active = inspectedSynergyComp ?: return@LaunchedEffect
        if (!active.id.startsWith("custom_")) {
            inspectedSynergyComp = comps.firstOrNull { it.id == active.id }
                ?: comps.firstOrNull {
                    it.title.equals(active.title, ignoreCase = true) &&
                        it.environment == active.environment
                }
                ?: active
        }
    }

    // Data-driven set/patch labels — never hardcoded.
    val setLabel = remember(liveVersionInfo, comps, environment) {
        comps.firstOrNull { it.setName.isNotBlank() }?.setName
            ?: if (environment == TftEnvironment.LIVE) {
                liveVersionInfo?.liveSetName
            } else {
                liveVersionInfo?.pbeSetName
            }?.takeIf { it.isNotBlank() }
            ?: environment.setName
    }
    val setNumber = remember(setLabel) { setNumberFromLabel(setLabel) }
    val setPrefix = if (setNumber != null) "Set $setNumber" else "Current set"
    val livePatch = liveVersionInfo?.livePatchVersion?.trim().orEmpty()
    val pbePatch = liveVersionInfo?.pbePatchVersion?.trim().orEmpty()
    val envPatch = if (environment == TftEnvironment.LIVE) livePatch else pbePatch

    val tierMap = remember(comps) { championTierMap(comps) }
    val availableCosts = remember(champions) { extractChampionCosts(champions) }
    val traitOptions = remember(champions, TftAssetIconResolver.catalogRevision) {
        extractChampionTraitOptions(champions)
    }
    // Builds-into derived from recipes when the synced entries predate
    // the buildsInto field.
    val buildsIntoByName = remember(items) {
        val map = HashMap<String, MutableList<String>>()
        items.forEach { item ->
            item.components.forEach { component ->
                map.getOrPut(normNameKey(component)) { mutableListOf() }.add(item.name)
            }
        }
        map.mapValues { (_, names) -> names.distinct().sorted() }
    }
    fun buildsIntoOf(item: ItemTierEntry): List<String> =
        item.buildsInto.ifEmpty { buildsIntoByName[normNameKey(item.name)].orEmpty() }

    if (nativePage.isNotBlank()) {
        when (nativePage) {
            "guides" -> NativeGuidesScreen(
                onBack = closeNativePage,
                onOpenNative = openNativePage,
                onOpenPatches = onOpenPatches,
                modifier = modifier
            )
            "builder" -> NativeBuilderScreen(
                environment = environment,
                onSelectEnvironment = onSelectEnvironment,
                comps = comps,
                initialCompId = builderCompId.ifBlank { null },
                onBack = closeNativePage,
                onOpenFinder = { openNativePage("finder") },
                onOpenComps = onOpenComps,
                modifier = modifier
            )
            "finder" -> NativeFinderScreen(
                environment = environment,
                onSelectEnvironment = onSelectEnvironment,
                comps = comps,
                onBack = closeNativePage,
                onOpenBuilder = { compId ->
                    builderCompId = compId.orEmpty()
                    openNativePage("builder")
                },
                onOpenComps = onOpenComps,
                onOpenComp = onOpenComp,
                modifier = modifier
            )
            "tools" -> NativeCalculatorsScreen(
                onBack = {
                    nativePage = "guides"
                    nativePageHistory = emptyList()
                },
                modifier = modifier
            )
        }
        return
    }

    if (showChooser) {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val wide = maxWidth >= 900.dp
            Column(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "\u2190 Home",
                    color = WebTeal,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .then(
                            if (onGoHome != null) {
                                Modifier.clickable { onGoHome.invoke() }
                            } else {
                                Modifier
                            }
                        )
                        .padding(bottom = 2.dp)
                )
                Text(
                    text = "Browse the set",
                    color = WebText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$setPrefix \u00b7 $setLabel \u00b7 ${environment.label} \u00b7 " +
                        envPatch.ifBlank { "patch unknown" },
                    color = WebMuted,
                    fontSize = 13.sp
                )
                // Card banners match the website Browse chooser exactly
                // (browseCats() in app.js): Champions/Compositions splash
                // art covers; Items/Augments/Guides are the website
                // icon-strip banners, shown whole and centred.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BrowseCard(
                        "Champions", "Every champion in the set, grouped by cost",
                        "${champions.size} champions",
                        "https://js-tft.co.uk/assets/home/Jinx_0.jpg",
                        stripBanner = false, wide = wide, stackFoot = !wide, modifier = Modifier.weight(1f)
                    ) {
                        activeSubTab = TierCatalogTab.CHAMPIONS
                        showTierList = false
                        showChooser = false
                    }
                    BrowseCard(
                        "Items", "Combined items, components and artifacts",
                        "${items.size} items",
                        "https://js-tft.co.uk/assets/home/browse-items.jpg",
                        stripBanner = true, wide = wide, stackFoot = !wide, modifier = Modifier.weight(1f)
                    ) {
                        activeSubTab = TierCatalogTab.ITEMS
                        showTierList = false
                        showChooser = false
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BrowseCard(
                        "Augments", "Every augment in the set, by tier",
                        "${augments.size} augments",
                        "https://js-tft.co.uk/assets/home/browse-augments.jpg",
                        stripBanner = true, wide = wide, stackFoot = !wide, modifier = Modifier.weight(1f)
                    ) {
                        activeSubTab = TierCatalogTab.AUGMENTS
                        showTierList = false
                        showChooser = false
                    }
                    BrowseCard(
                        "Compositions", "Meta comps with tiers, hex boards and level guides",
                        "$liveCompCount live \u00b7 $pbeCompCount PBE",
                        "https://js-tft.co.uk/assets/home/Yone_0.jpg",
                        stripBanner = false, wide = wide, stackFoot = !wide, modifier = Modifier.weight(1f)
                    ) { onOpenComps() }
                }
                BrowseCard(
                    "Guides",
                    "$setPrefix gameplay guides \u2014 beginner, econ, levelling, positioning",
                    "12 guides & tools",
                    "https://js-tft.co.uk/assets/home/browse-guides.jpg",
                    stripBanner = true, wide = wide, stackFoot = !wide,
                    modifier = Modifier.fillMaxWidth().weight(0.8f)
                ) { openNativePage("guides") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "\ud83e\udde9 Team builder" to "builder",
                        "\ud83c\udfaf Comp finder" to "finder",
                        "\ud83e\uddee Calculators" to "tools"
                    ).forEach { (label, page) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WebCard,
                            border = BorderStroke(1.dp, WebLine),
                            modifier = Modifier.weight(1f).clickable {
                                if (page == "builder") builderCompId = ""
                                openNativePage(page)
                            }
                        ) {
                            Text(
                                text = label,
                                color = WebGold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 11.dp)
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // ---- Filtered lists (website rules) ----
    val filteredChampions = remember(champions, champQuery, champCost, champTrait) {
        filterChampionTiers(
            champions = champions,
            searchQuery = champQuery,
            selectedTier = null,
            selectedCosts = if (champCost == 0) emptySet() else setOf(champCost),
            selectedTraits = if (champTrait == "all") emptySet() else setOf(champTrait)
        )
    }
    val itemCategoryCounts = remember(items, buildsIntoByName) {
        val counts = linkedMapOf("all" to items.size)
        items.forEach { item ->
            val cat = webItemCategory(item, buildsIntoOf(item).size)
            counts[cat] = (counts[cat] ?: 0) + 1
        }
        counts
    }
    val filteredItems = remember(items, itemQuery, itemCat, buildsIntoByName) {
        filterItemTiers(items, itemQuery, null, emptySet(), emptySet())
            .filter { itemCat == "all" || webItemCategory(it, buildsIntoOf(it).size) == itemCat }
    }
    val recipeComponents = remember(items, buildsIntoByName) {
        items.filter { it.components.none { c -> c.isNotBlank() } && buildsIntoOf(it).isNotEmpty() }
            .sortedBy { it.name.lowercase(Locale.US) }
    }
    val recipeResults = remember(items, recipeComponent, buildsIntoByName) {
        val selected = recipeComponents.firstOrNull { it.name == recipeComponent }
            ?: return@remember emptyList()
        buildsIntoOf(selected).mapNotNull { resultName ->
            val result = items.firstOrNull { it.name.equals(resultName, ignoreCase = true) }
                ?: return@mapNotNull null
            val partner = result.components
                .map { normalizeFilterLabel(it) }
                .firstOrNull { !it.equals(selected.name, ignoreCase = true) }
                ?: selected.name
            RecipeResult(result.id, result.name, partner)
        }
    }
    val augTierCounts = remember(augments) {
        val counts = linkedMapOf("all" to augments.size)
        augments.forEach { aug ->
            counts[aug.augmentTier.name] = (counts[aug.augmentTier.name] ?: 0) + 1
        }
        counts
    }
    val filteredAugments = remember(augments, itemQuery, augTierKey, augSort) {
        val base = filterAugmentTiers(
            augments = augments,
            searchQuery = itemQuery,
            selectedTier = null,
            selectedAugmentTiers = if (augTierKey == "all") {
                emptySet()
            } else {
                setOfNotNull(AugmentTier.entries.firstOrNull { it.name == augTierKey })
            },
            selectedCategories = emptySet()
        )
        when (augSort) {
            "name" -> base.sortedBy { it.name.lowercase(Locale.US) }
            "tierAsc" -> base.sortedWith(
                compareBy<AugmentTierEntry> {
                    when (it.augmentTier) {
                        AugmentTier.SILVER -> 0
                        AugmentTier.GOLD -> 1
                        AugmentTier.PRISMATIC -> 2
                    }
                }.thenBy { it.name.lowercase(Locale.US) }
            )
            else -> base // tierDesc is filterAugmentTiers' order
        }
    }
    val filteredTraits = remember(traits, itemQuery) {
        filterTraitTiers(traits, itemQuery, null)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val gridColumns = when {
            maxWidth >= 1100.dp -> 8
            maxWidth >= 640.dp -> 6
            else -> 4
        }
        val rowColumns = if (maxWidth >= 900.dp) 2 else 1

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 14.dp, end = 14.dp, top = 14.dp, bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (showTierList) {
                // ---- Champion tier list (#/tierlist) ----
                item {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (onGoHome != null) {
                                Text(
                                    text = "\u2190 Home",
                                    color = WebTeal,
                                    fontSize = 15.sp,
                                    modifier = Modifier.clickable { onGoHome.invoke() }
                                )
                                Text("\u00b7", color = WebMuted, fontSize = 15.sp)
                            }
                            Text(
                                text = "Champions",
                                color = WebTeal,
                                fontSize = 15.sp,
                                modifier = Modifier.clickable {
                                    showTierList = false
                                    activeSubTab = TierCatalogTab.CHAMPIONS
                                }
                            )
                            Text("\u00b7", color = WebMuted, fontSize = 15.sp)
                            Text(
                                text = "Comps",
                                color = WebTeal,
                                fontSize = 15.sp,
                                modifier = Modifier.clickable { onOpenComps() }
                            )
                        }
                        PageTitle("Champion tier list \u2014 ${environment.label}")
                        PageSub(
                            "$setLabel \u00b7 ${environment.label} \u00b7 " +
                                "${envPatch.ifBlank { "patch unknown" }} \u00b7 " +
                                "tap a champion for the full detail sheet"
                        )
                        WebEnvToggle(
                            selected = environment,
                            onSelect = onSelectEnvironment,
                            livePatch = livePatch,
                            pbePatch = pbePatch,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
                val rankOf: (ChampionTierEntry) -> Int = { champ ->
                    tierMap[normNameKey(champ.name)]?.sortOrder ?: 5
                }
                val ranked = champions.sortedWith(
                    compareBy<ChampionTierEntry> { rankOf(it) }
                        .thenBy { it.cost }
                        .thenBy { it.name.lowercase(Locale.US) }
                )
                if (ranked.isEmpty()) {
                    item { EmptyLine("No champions in the data.") }
                } else {
                    val tierOrder = TierRank.entries.sortedBy { it.sortOrder }
                    (tierOrder.map { it as TierRank? } + listOf(null)).forEach { tier ->
                        val group = ranked.filter { champ ->
                            if (tier == null) {
                                tierMap[normNameKey(champ.name)] == null
                            } else {
                                tierMap[normNameKey(champ.name)] == tier
                            }
                        }
                        if (group.isNotEmpty()) {
                            item(key = "tierlist_head_${tier?.name ?: "none"}") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (tier != null) {
                                        SolidTierPill(tier)
                                    } else {
                                        Text(
                                            text = "Not in a listed comp",
                                            color = WebText,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        color = WebLine
                                    )
                                    Text(
                                        text = "${group.size}",
                                        color = WebMuted,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                            items(
                                items = group.chunked(gridColumns),
                                key = { row ->
                                    "tierlist_${tier?.name ?: "none"}_" +
                                        row.joinToString("_") { it.id }
                                },
                                contentType = { "champion_grid_row" }
                            ) { rowChamps ->
                                ChampionGridRow(
                                    champs = rowChamps,
                                    columns = gridColumns,
                                    tierMap = tierMap,
                                    showTier = false,
                                    environment = environment,
                                    onChampionClick = { champ ->
                                        inspectedChampion = champ.name to champ.cost
                                    }
                                )
                            }
                        }
                    }
                }
                item {
                    Text(
                        text = "A champion's tier is the highest tier of the comps it " +
                            "appears in (core board), so it moves with the comps and " +
                            "the LIVE/PBE toggle. It is not a separate champion stat: " +
                            "open a comp to see the games behind its tier. " +
                            dataTrustNoteText(),
                        color = WebMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            } else if (activeSubTab == TierCatalogTab.CHAMPIONS) {
                // ---- Champions (#/champs, Browse pane) ----
                item {
                    Column {
                        Text(
                            text = "\u2190 Categories",
                            color = WebTeal,
                            fontSize = 15.sp,
                            modifier = Modifier
                                .clickable { showChooser = true }
                                .padding(bottom = 6.dp)
                        )
                        PageTitle("$setPrefix champions \u2014 ${environment.label}")
                        PageSub(
                            "$setLabel \u00b7 ${environment.label} \u00b7 " +
                                "${envPatch.ifBlank { "patch unknown" }} \u00b7 " +
                                "${champions.size} champions \u00b7 " +
                                "tap a champion for the full detail sheet"
                        )
                        WebEnvToggle(
                            selected = environment,
                            onSelect = onSelectEnvironment,
                            livePatch = livePatch,
                            pbePatch = pbePatch,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        if (environment == TftEnvironment.PBE) {
                            Text(
                                text = "PBE uses the same $setPrefix catalog as LIVE. " +
                                    "Only comps and patches differ between environments.",
                                color = WebMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                        }
                        WebSearchField(
                            value = champQuery,
                            placeholder = "Search champions\u2026",
                            onChange = { champQuery = it },
                            modifier = Modifier.padding(bottom = 10.dp),
                            testTag = "champion_search_input"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WebDropdown(
                                label = when (champSort) {
                                    "costDesc" -> "Cost: high \u2192 low"
                                    "name" -> "Name (A\u2013Z)"
                                    else -> "Cost: low \u2192 high"
                                },
                                options = listOf(
                                    "costAsc" to "Cost: low \u2192 high",
                                    "costDesc" to "Cost: high \u2192 low",
                                    "name" to "Name (A\u2013Z)"
                                ),
                                selectedKey = champSort,
                                onSelect = { champSort = it },
                                modifier = Modifier.weight(1f)
                            )
                            WebDropdown(
                                label = if (champCost == 0) "All costs" else "$champCost-cost",
                                options = listOf("0" to "All costs") +
                                    availableCosts.map { "$it" to "$it-cost" },
                                selectedKey = "$champCost",
                                onSelect = { champCost = it.toIntOrNull() ?: 0 },
                                modifier = Modifier.weight(1f)
                            )
                            WebDropdown(
                                label = if (champTrait == "all") "All traits" else champTrait,
                                options = listOf("all" to "All traits") +
                                    traitOptions.map { it.name to it.name },
                                selectedKey = champTrait,
                                onSelect = { champTrait = it },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = "\ud83c\udfc6 View as a tier list \u2192",
                            color = WebTeal,
                            fontSize = 12.5.sp,
                            modifier = Modifier
                                .clickable { showTierList = true }
                                .padding(top = 10.dp)
                        )
                    }
                }
                if (filteredChampions.isEmpty()) {
                    item { EmptyLine("No champions match that filter.") }
                } else if (champSort == "name") {
                    val sorted = filteredChampions.sortedBy { it.name.lowercase(Locale.US) }
                    items(
                        items = sorted.chunked(gridColumns),
                        key = { row -> "champ_name_${row.joinToString("_") { it.id }}" },
                        contentType = { "champion_grid_row" }
                    ) { rowChamps ->
                        ChampionGridRow(
                            champs = rowChamps,
                            columns = gridColumns,
                            tierMap = tierMap,
                            showTier = true,
                            environment = environment,
                            onChampionClick = { champ ->
                                inspectedChampion = champ.name to champ.cost
                            }
                        )
                    }
                } else {
                    // Website cost order 1,2,3,4,5,7 (reversed for desc);
                    // any other cost in the data groups after those.
                    val webOrder = listOf(1, 2, 3, 4, 5, 7)
                    val presentCosts = filteredChampions.map { it.cost }.distinct()
                    val orderedCosts = presentCosts.sortedWith(
                        compareBy<Int> {
                            val idx = webOrder.indexOf(it)
                            if (idx >= 0) idx else webOrder.size + it
                        }
                    ).let { if (champSort == "costDesc") it.reversed() else it }
                    orderedCosts.forEach { cost ->
                        val group = filteredChampions
                            .filter { it.cost == cost }
                            .sortedBy { it.name.lowercase(Locale.US) }
                        item(key = "cost_head_$cost") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "$cost-cost",
                                    color = webCostColor(cost),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = WebLine
                                )
                                Text(
                                    text = "${group.size}",
                                    color = WebMuted,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                        items(
                            items = group.chunked(gridColumns),
                            key = { row ->
                                "champ_cost_${cost}_${row.joinToString("_") { it.id }}"
                            },
                            contentType = { "champion_grid_row" }
                        ) { rowChamps ->
                            ChampionGridRow(
                                champs = rowChamps,
                                columns = gridColumns,
                                tierMap = tierMap,
                                showTier = true,
                                environment = environment,
                                onChampionClick = { champ ->
                                    inspectedChampion = champ.name to champ.cost
                                }
                            )
                        }
                    }
                }
                item {
                    Text(
                        text = "A champion's tier is the highest tier of the comps it " +
                            "appears in (core board). Sort by cost or name.",
                        color = WebMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            } else {
                // ---- Items / Augments / Traits (#/items) ----
                item {
                    Column {
                        Text(
                            text = "\u2190 Categories",
                            color = WebTeal,
                            fontSize = 15.sp,
                            modifier = Modifier
                                .clickable { showChooser = true }
                                .padding(bottom = 6.dp)
                        )
                        PageTitle(
                            "$setPrefix items, augments & traits \u2014 ${environment.label}"
                        )
                        PageSub(
                            "$setLabel \u00b7 ${environment.label} \u00b7 " +
                                "${envPatch.ifBlank { "patch unknown" }} \u00b7 " +
                                "tap any row for details"
                        )
                        WebEnvToggle(
                            selected = environment,
                            onSelect = onSelectEnvironment,
                            livePatch = livePatch,
                            pbePatch = pbePatch,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        if (environment == TftEnvironment.PBE) {
                            Text(
                                text = "PBE uses the same $setPrefix catalog as LIVE. " +
                                    "Only comps and patches differ between environments.",
                                color = WebMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WebChipButton(
                                label = "$setPrefix ${environment.label}",
                                selected = true,
                                selectedColor = WebGold,
                                selectedTextColor = WebOnGold,
                                onClick = {}
                            )
                        }
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                TierCatalogTab.ITEMS,
                                TierCatalogTab.AUGMENTS,
                                TierCatalogTab.TRAITS
                            ).forEach { tab ->
                                WebChipButton(
                                    label = tab.label,
                                    selected = activeSubTab == tab,
                                    selectedColor = WebTeal,
                                    selectedTextColor = WebOnTeal,
                                    onClick = { activeSubTab = tab },
                                    testTag = "tier_tab_${tab.name.lowercase(Locale.US)}"
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        when (activeSubTab) {
                            TierCatalogTab.ITEMS -> {
                                val options = WEB_ITEM_CATEGORIES
                                    .filter { (key, _) ->
                                        key == "all" || (itemCategoryCounts[key] ?: 0) > 0
                                    }
                                    .map { (key, label) ->
                                        key to "$label \u00b7 ${itemCategoryCounts[key] ?: 0}"
                                    }
                                WebDropdown(
                                    label = options.firstOrNull { it.first == itemCat }?.second
                                        ?: "All \u00b7 ${items.size}",
                                    options = options,
                                    selectedKey = itemCat,
                                    onSelect = { itemCat = it },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (recipeComponents.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "Recipe quick-view \u2014 tap a component " +
                                            "to see what it builds into:",
                                        color = WebMuted,
                                        fontSize = 12.5.sp,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(
                                            rememberScrollState()
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        recipeComponents.forEach { component ->
                                            WebChipButton(
                                                label = component.name,
                                                selected = recipeComponent == component.name,
                                                selectedColor = WebTeal,
                                                selectedTextColor = WebOnTeal,
                                                onClick = {
                                                    recipeComponent =
                                                        if (recipeComponent == component.name) {
                                                            ""
                                                        } else {
                                                            component.name
                                                        }
                                                }
                                            )
                                        }
                                    }
                                    if (recipeResults.isNotEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(9.dp)
                                        ) {
                                            recipeResults.forEach { result ->
                                                CatalogRow(
                                                    name = result.itemName,
                                                    sub = "$recipeComponent + ${result.partner}",
                                                    urls = TftAssetIconResolver
                                                        .resolveItemIconFallbackUrls(
                                                            result.itemName, environment
                                                        ),
                                                    onClick = {
                                                        expandedId = result.itemId
                                                        itemQuery = result.itemName
                                                        itemCat = "all"
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            TierCatalogTab.AUGMENTS -> {
                                val tierOptions = listOf(
                                    "all" to "All",
                                    AugmentTier.SILVER.name to "Silver",
                                    AugmentTier.GOLD.name to "Gold",
                                    AugmentTier.PRISMATIC.name to "Prismatic"
                                ).filter { (key, _) ->
                                    key == "all" || (augTierCounts[key] ?: 0) > 0
                                }.map { (key, label) ->
                                    key to "$label \u00b7 ${augTierCounts[key] ?: 0}"
                                }
                                WebDropdown(
                                    label = tierOptions.firstOrNull { it.first == augTierKey }
                                        ?.second ?: "All \u00b7 ${augments.size}",
                                    options = tierOptions,
                                    selectedKey = augTierKey,
                                    onSelect = { augTierKey = it },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                WebDropdown(
                                    label = when (augSort) {
                                        "tierAsc" -> "Tier (Silver \u2192 Prismatic)"
                                        "name" -> "Name (A\u2013Z)"
                                        else -> "Tier (Prismatic \u2192 Silver)"
                                    },
                                    options = listOf(
                                        "tierDesc" to "Tier (Prismatic \u2192 Silver)",
                                        "tierAsc" to "Tier (Silver \u2192 Prismatic)",
                                        "name" to "Name (A\u2013Z)"
                                    ),
                                    selectedKey = augSort,
                                    onSelect = { augSort = it },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            else -> Unit
                        }
                        Spacer(Modifier.height(10.dp))
                        WebSearchField(
                            value = itemQuery,
                            placeholder = "Search\u2026",
                            onChange = { itemQuery = it },
                            testTag = "catalog_search_input"
                        )
                    }
                }

                when (activeSubTab) {
                    TierCatalogTab.ITEMS -> {
                        if (filteredItems.isEmpty()) {
                            item { EmptyLine("No items match.") }
                        } else {
                            items(
                                items = filteredItems.chunked(rowColumns),
                                key = { row -> "item_row_${row.joinToString("_") { it.id }}" },
                                contentType = { "item_row" }
                            ) { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowItems.forEach { entry ->
                                        Column(modifier = Modifier.weight(1f)) {
                                            val into = buildsIntoOf(entry)
                                            val bonus = stripHtmlTags(
                                                entry.statsSummary.lineSequence()
                                                    .firstOrNull().orEmpty()
                                            )
                                            CatalogRow(
                                                name = entry.name,
                                                sub = buildString {
                                                    append(
                                                        bonus.ifBlank {
                                                            webItemCategoryLabel(
                                                                webItemCategory(entry, into.size)
                                                            )
                                                        }
                                                    )
                                                    if (into.isNotEmpty()) {
                                                        append(" \u00b7 builds into ${into.size}")
                                                    }
                                                },
                                                urls = TftAssetIconResolver
                                                    .resolveItemIconFallbackUrls(
                                                        entry.name, environment
                                                    ),
                                                onClick = {
                                                    expandedId =
                                                        if (expandedId == entry.id) {
                                                            null
                                                        } else {
                                                            entry.id
                                                        }
                                                },
                                                testTag = "item_tier_${entry.id}"
                                            )
                                            if (expandedId == entry.id) {
                                                ItemDetailCard(
                                                    item = entry,
                                                    buildsInto = into,
                                                    environment = environment,
                                                    champions = champions,
                                                    onChampionClick = { name, cost ->
                                                        inspectedChampion = name to cost
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    repeat(rowColumns - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    TierCatalogTab.AUGMENTS -> {
                        if (filteredAugments.isEmpty()) {
                            item { EmptyLine("No augments match.") }
                        } else {
                            items(
                                items = filteredAugments.chunked(rowColumns),
                                key = { row -> "aug_row_${row.joinToString("_") { it.id }}" },
                                contentType = { "augment_row" }
                            ) { rowAugs ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowAugs.forEach { entry ->
                                        Column(modifier = Modifier.weight(1f)) {
                                            CatalogRow(
                                                name = entry.name,
                                                sub = "${entry.augmentTier.label} \u00b7 " +
                                                    stripHtmlTags(entry.description).take(70),
                                                urls = TftAssetIconResolver
                                                    .resolveAugmentIconFallbackUrls(
                                                        entry.name, environment
                                                    ),
                                                thumbBorderColor = webAugmentFrameColor(
                                                    entry.augmentTier
                                                ),
                                                thumbBorderWidth = 2.dp,
                                                onClick = {
                                                    expandedId =
                                                        if (expandedId == entry.id) {
                                                            null
                                                        } else {
                                                            entry.id
                                                        }
                                                },
                                                testTag = "augment_tier_${entry.id}"
                                            )
                                            if (expandedId == entry.id) {
                                                AugmentDetailCard(augment = entry)
                                            }
                                        }
                                    }
                                    repeat(rowColumns - rowAugs.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    TierCatalogTab.TRAITS -> {
                        if (filteredTraits.isEmpty()) {
                            item { EmptyLine("No traits match.") }
                        } else {
                            items(
                                items = filteredTraits.chunked(rowColumns),
                                key = { row -> "trait_row_${row.joinToString("_") { it.id }}" },
                                contentType = { "trait_row" }
                            ) { rowTraits ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowTraits.forEach { entry ->
                                        Column(modifier = Modifier.weight(1f)) {
                                            val champCount = traitChampionNames(
                                                entry, champions
                                            ).size
                                            val summary = entry.breakpoints
                                                .distinct().joinToString(" / ")
                                            CatalogRow(
                                                name = normalizeFilterLabel(entry.name),
                                                sub = buildString {
                                                    if (summary.isNotBlank()) {
                                                        append("Tiers $summary \u00b7 ")
                                                    }
                                                    append(
                                                        "$champCount champion" +
                                                            if (champCount == 1) "" else "s"
                                                    )
                                                },
                                                subMaxLines = 2,
                                                urls = listOfNotNull(
                                                    TftAssetIconResolver.resolveTraitIconUrl(
                                                        entry.name, environment
                                                    )
                                                ),
                                                onClick = {
                                                    expandedId =
                                                        if (expandedId == entry.id) {
                                                            null
                                                        } else {
                                                            entry.id
                                                        }
                                                },
                                                testTag = "trait_tier_${entry.id}"
                                            )
                                            if (expandedId == entry.id) {
                                                TraitDetailCard(
                                                    trait = entry,
                                                    champions = champions,
                                                    environment = environment,
                                                    onChampionClick = { name, cost ->
                                                        inspectedChampion = name to cost
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    repeat(rowColumns - rowTraits.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    TierCatalogTab.CHAMPIONS -> Unit
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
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
                    inspectedSynergyComp = targetComp
                },
                onTraitClick = { trait ->
                    showTierList = false
                    activeSubTab = TierCatalogTab.CHAMPIONS
                    champTrait = normalizeFilterLabel(trait)
                    inspectedChampion = null
                }
            )
        }

        inspectedSynergyComp?.let { comp ->
            val compSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val isFav = favoriteIds.contains(comp.id)
            val isPinned = pinnedIds.contains(comp.id)
            ModalBottomSheet(
                onDismissRequest = { inspectedSynergyComp = null },
                sheetState = compSheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                CompDetailSheetContent(
                    comp = comp,
                    isFavorite = isFav,
                    isPinned = isPinned,
                    isCodeCopied = copiedCompId == comp.id,
                    champions = champions,
                    allComps = comps,
                    onCopyCode = onCopyCompCode?.let { cb -> { cb(comp) } },
                    onToggleFavorite = { onToggleFavorite?.invoke(comp) },
                    onTogglePin = {
                        if (!isFav) onToggleFavorite?.invoke(comp)
                        else onTogglePin?.invoke(comp.id, !isPinned)
                    },
                    onChampionClick = { unitName, cost ->
                        inspectedSynergyComp = null
                        inspectedChampion = unitName to cost
                    },
                    onOpenComp = { inspectedSynergyComp = it }
                )
            }
        }
    }
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text = text,
        color = WebText,
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 25.sp,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
    )
}

@Composable
private fun PageSub(text: String) {
    Text(
        text = text,
        color = WebMuted,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(bottom = 10.dp)
    )
}

@Composable
private fun EmptyLine(text: String) {
    Text(
        text = text,
        color = WebMuted,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 28.dp)
    )
}

/** .chip: padding 7x13, radius 999, 13sp/600; gold-on or teal-on. */
@Composable
private fun WebChipButton(
    label: String,
    selected: Boolean,
    selectedColor: Color,
    selectedTextColor: Color,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) selectedColor else WebCard)
            .border(
                1.dp,
                if (selected) selectedColor else WebLine,
                RoundedCornerShape(999.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 13.dp, vertical = 7.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Text(
            text = label,
            color = if (selected) selectedTextColor else WebText,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun ChampionGridRow(
    champs: List<ChampionTierEntry>,
    columns: Int,
    tierMap: Map<String, TierRank>,
    showTier: Boolean,
    environment: TftEnvironment,
    onChampionClick: (ChampionTierEntry) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        champs.forEach { champ ->
            ChampionUnitTile(
                champ = champ,
                tier = if (showTier) tierMap[normNameKey(champ.name)] else null,
                environment = environment,
                onClick = { onChampionClick(champ) },
                modifier = Modifier.weight(1f)
            )
        }
        repeat(columns - champs.size) { Spacer(modifier = Modifier.weight(1f)) }
    }
}

/**
 * Website .unit tile: square face with 3dp cost-colour bottom border,
 * name 12sp/600, sub "{cost} cost{ · X-tier} · {traits}".
 */
@Composable
private fun ChampionUnitTile(
    champ: ChampionTierEntry,
    tier: TierRank?,
    environment: TftEnvironment,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rev = TftAssetIconResolver.catalogRevision
    val skinsOn = TftAssetIconResolver.showChampionSkins
    val urls = remember(champ.name, environment, rev, skinsOn) {
        TftAssetIconResolver.resolveChampionIconFallbackUrls(champ.name, environment)
    }
    var attempt by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(attempt)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(WebCard)
            .border(1.dp, WebLine, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag("champ_tier_${champ.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(WebBg2),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initialsOf(champ.name),
                color = WebMuted,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            if (!url.isNullOrBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = champ.name,
                    contentScale = ContentScale.Crop,
                    onError = { if (attempt + 1 < urls.size) attempt += 1 },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(webCostColor(champ.cost))
            )
        }
        Text(
            text = champ.name,
            color = WebText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 15.sp,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 7.dp)
        )
        Text(
            text = buildString {
                append("${champ.cost} cost")
                if (tier != null) append(" \u00b7 ${tier.label}-tier")
                val traits = champ.traits.map { normalizeFilterLabel(it) }
                    .filter { it.isNotBlank() }
                if (traits.isNotEmpty()) append(" \u00b7 ${traits.joinToString(" \u00b7 ")}")
            },
            color = WebMuted,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 1.dp, bottom = 7.dp)
        )
    }
}

/** Website .row: 46dp thumb, name 15sp, muted sub, › chevron. */
@Composable
private fun CatalogRow(
    name: String,
    sub: String,
    urls: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    thumbBorderColor: Color = WebLine,
    thumbBorderWidth: Dp = 1.dp,
    subMaxLines: Int = 1,
    testTag: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(WebCard)
            .border(1.dp, WebLine, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CatalogThumb(
            name = name,
            urls = urls,
            size = 46.dp,
            borderColor = thumbBorderColor,
            borderWidth = thumbBorderWidth
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = WebText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = WebMuted,
                    fontSize = 12.5.sp,
                    maxLines = subMaxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(text = "\u203a", color = WebMuted2, fontSize = 18.sp)
    }
}

private fun webItemCategoryLabel(key: String): String = when (key) {
    "component" -> "Component"
    "completed" -> "Completed Item"
    "spatula" -> "Spatula & Frying Pan"
    "radiant" -> "Radiant Item"
    "artifact" -> "Artifact"
    "support" -> "Support Item"
    else -> "Item"
}

private fun traitChampionNames(
    trait: TraitTierEntry,
    champions: List<ChampionTierEntry>
): List<String> {
    if (trait.champions.isNotEmpty()) return trait.champions.distinct()
    return champions
        .filter { champ -> champ.traits.any { championTraitMatches(it, trait.name) } }
        .map { it.name }
}

@Composable
private fun DetailCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 9.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(WebCard)
            .border(1.dp, WebLine, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemDetailCard(
    item: ItemTierEntry,
    buildsInto: List<String>,
    environment: TftEnvironment,
    champions: List<ChampionTierEntry>,
    onChampionClick: (String, Int) -> Unit
) {
    DetailCard {
        val bonus = stripHtmlTags(item.statsSummary)
        if (bonus.isNotBlank()) {
            Text(bonus, color = WebText, fontSize = 14.sp, lineHeight = 20.sp)
        }
        val components = item.components.filter { it.isNotBlank() }
        if (components.isNotEmpty()) {
            Text("Built from", color = WebGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                components.forEach { PlainPill(normalizeFilterLabel(it)) }
            }
        } else if (webItemCategory(item, buildsInto.size) == "component") {
            Text(
                "Base component \u2014 not crafted.",
                color = WebMuted,
                fontSize = 13.sp
            )
        }
        if (buildsInto.isNotEmpty()) {
            Text("Builds into", color = WebGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                buildsInto.forEach { PlainPill(it) }
            }
        }
        if (item.bestHolders.isNotEmpty()) {
            Text("Best holders", color = WebGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item.bestHolders.forEach { holder ->
                    val cost = champions.firstOrNull {
                        normNameKey(it.name) == normNameKey(holder)
                    }?.cost ?: TftAssetIconResolver.getChampionCost(holder, environment) ?: 3
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ChampionFace(
                            name = holder,
                            cost = cost,
                            environment = environment,
                            size = 34.dp,
                            onClick = { onChampionClick(holder, cost) }
                        )
                        Text(
                            text = holder,
                            color = WebText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(54.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        // Only real, known stats — 0.0 means unknown and stays hidden.
        if (item.avgPlacement > 0.0) {
            Text(
                text = "Avg place ${fmtStat(item.avgPlacement)} (sample size not in the data)" +
                    if (item.top4Rate > 0.0) {
                        " \u00b7 Top 4 ${fmtStat(item.top4Rate)}%"
                    } else {
                        ""
                    },
                color = WebMuted,
                fontSize = 12.5.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AugmentDetailCard(augment: AugmentTierEntry) {
    DetailCard {
        val description = stripHtmlTags(augment.description)
        if (description.isNotBlank()) {
            Text(description, color = WebText, fontSize = 14.sp, lineHeight = 20.sp)
        }
        if (augment.synergyComps.isNotEmpty()) {
            Text("Seen in", color = WebGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                augment.synergyComps.forEach { PlainPill(it) }
            }
        }
        if (augment.avgPlacement > 0.0) {
            Text(
                text = "Avg place ${fmtStat(augment.avgPlacement)} (sample size not in the data)" +
                    if (augment.top4Rate > 0.0) {
                        " \u00b7 Top 4 ${fmtStat(augment.top4Rate)}%"
                    } else {
                        ""
                    },
                color = WebMuted,
                fontSize = 12.5.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TraitDetailCard(
    trait: TraitTierEntry,
    champions: List<ChampionTierEntry>,
    environment: TftEnvironment,
    onChampionClick: (String, Int) -> Unit
) {
    DetailCard {
        val description = stripHtmlTags(trait.description)
        if (description.isNotBlank()) {
            Text(description, color = WebText, fontSize = 14.sp, lineHeight = 20.sp)
        }
        if (trait.breakpoints.isNotEmpty()) {
            Text("Trait tiers", color = WebGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                trait.breakpoints.distinct().forEach { PlainPill("$it") }
            }
        }
        val names = traitChampionNames(trait, champions)
        if (names.isNotEmpty()) {
            Text("Champions", color = WebGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                names.forEach { champName ->
                    val cost = champions.firstOrNull {
                        normNameKey(it.name) == normNameKey(champName)
                    }?.cost ?: TftAssetIconResolver.getChampionCost(champName, environment) ?: 3
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ChampionFace(
                            name = champName,
                            cost = cost,
                            environment = environment,
                            size = 34.dp,
                            onClick = { onChampionClick(champName, cost) }
                        )
                        Text(
                            text = champName,
                            color = WebText,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(54.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        if (trait.synergyComps.isNotEmpty()) {
            Text("Seen in", color = WebGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                trait.synergyComps.forEach { PlainPill(it) }
            }
        }
        // No trait avg/top-4 anywhere: unknown stays unknown (the old
        // 4.25 / 51.0 model defaults were invented).
    }
}

@Composable
private fun BrowseCountBadge(count: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, WebLine)
    ) {
        Text(
            text = count,
            color = WebGold,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun BrowseCard(
    title: String,
    desc: String,
    count: String,
    banner: String,
    stripBanner: Boolean,
    wide: Boolean,
    stackFoot: Boolean = false,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = WebCard,
        border = BorderStroke(1.dp, WebLine),
        modifier = modifier.fillMaxSize().clickable { onClick() }
    ) {
        Column {
            AsyncImage(
                model = banner,
                contentDescription = null,
                // Icon-strip banners are shown whole (100% auto on the
                // website), never cropped; splash art covers.
                contentScale = if (stripBanner) ContentScale.FillWidth else ContentScale.Crop,
                alignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color(0xFF070D1F))
            )
            // Narrow half-width cards stack title above the count
            // badge (like the website's tight-width chooser) so long
            // titles such as "Compositions" never truncate beside
            // the badge; wide/full-width cards keep the side-by-side
            // foot.
            if (stackFoot) {
                Column(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = title,
                        color = WebText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    BrowseCountBadge(count)
                }
            } else {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (wide) 16.dp else 11.dp,
                        vertical = if (wide) 14.dp else 9.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = WebText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (wide) {
                            Text(
                                text = desc,
                                color = WebMuted,
                                fontSize = 12.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    BrowseCountBadge(count)
                }
            }
        }
    }
}
