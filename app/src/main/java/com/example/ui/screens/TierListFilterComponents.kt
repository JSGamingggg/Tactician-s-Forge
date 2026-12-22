package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.AugmentTier
import com.example.data.model.AugmentTierEntry
import com.example.data.model.ChampionTierEntry
import com.example.data.model.ItemCategory
import com.example.data.model.ItemTierEntry
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.model.TraitTierEntry
import com.example.data.model.hasRealStats
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.formatRiotAssetLabel
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Website-parity building blocks shared by the Comps list and the Browse
 * sub-pages (champions / champion tier list / items / augments / traits).
 * Values mirror style.css exactly: CSS px -> dp, font px -> sp.
 * (WebBg/WebCard/WebLine/WebGold/WebTeal/WebText/WebMuted/webCostColor
 * live in NativeToolsUi.kt, same package.)
 */

internal val WebMuted2 = Color(0xFF6B7599)
internal val WebOnGold = Color(0xFF1A1200)
internal val WebOnTeal = Color(0xFF04211D)
internal val WebTrendWorse = Color(0xFFF472B6)

/** Solid tier pill colours (style.css .pill.tier-*), B blue / C grey. */
internal fun webTierColor(tier: TierRank): Color = when (tier) {
    TierRank.S -> Color(0xFFF2B01E)
    TierRank.A -> Color(0xFF2DD4BF)
    TierRank.B -> Color(0xFF60A5FA)
    TierRank.C -> Color(0xFF9AA3B2)
    TierRank.X -> Color(0xFFF472B6)
}

internal fun webTierOnColor(tier: TierRank): Color = when (tier) {
    TierRank.S -> Color(0xFF1A1200)
    TierRank.A -> Color(0xFF04211D)
    TierRank.B -> Color(0xFF081226)
    TierRank.C -> Color(0xFF14181F)
    TierRank.X -> Color(0xFF2B0A1E)
}

/** .pill.tier-*: solid fill, 999 radius, 12sp/700, padding 3x10, "S-TIER". */
@Composable
internal fun SolidTierPill(tier: TierRank, modifier: Modifier = Modifier) {
    val fill = webTierColor(tier)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(fill)
            .border(1.dp, fill, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = tier.pillLabel,
            color = webTierOnColor(tier),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * .env-toggle: full-width pill, equal halves, 13sp/700, padding 8x16,
 * LIVE-on gold, PBE-on teal, inactive muted, card track + line border.
 * Patch labels are data-driven; blank means "patch unknown", never a
 * hardcoded patch.
 */
@Composable
internal fun WebEnvToggle(
    selected: TftEnvironment,
    onSelect: (TftEnvironment) -> Unit,
    livePatch: String,
    pbePatch: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(WebCard)
            .border(1.dp, WebLine, RoundedCornerShape(999.dp))
    ) {
        TftEnvironment.entries.forEach { env ->
            val isSelected = env == selected
            val patch = if (env == TftEnvironment.LIVE) livePatch else pbePatch
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        when {
                            !isSelected -> Color.Transparent
                            env == TftEnvironment.LIVE -> WebGold
                            else -> WebTeal
                        }
                    )
                    .clickable { onSelect(env) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("env_toggle_${env.name.lowercase(Locale.US)}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${env.label} \u00b7 ${patch.ifBlank { "patch unknown" }}",
                    color = when {
                        !isSelected -> WebMuted
                        env == TftEnvironment.LIVE -> WebOnGold
                        else -> WebOnTeal
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** .dd-btn / .dd-select: card bg, line border, radius 12, 13sp/600. */
@Composable
internal fun WebDdButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    goldBorder: Boolean = false,
    testTag: String? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(WebCard)
            .border(1.dp, if (goldBorder) WebGold else WebLine, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            color = WebText,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(text = "\u25be", color = WebMuted, fontSize = 11.sp)
    }
}

@Composable
internal fun WebDropdown(
    label: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        WebDdButton(
            label = label,
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            testTag = testTag
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (key, optionLabel) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = optionLabel,
                            color = if (key == selectedKey) WebGold else WebText,
                            fontSize = 13.sp,
                            fontWeight = if (key == selectedKey) {
                                FontWeight.Bold
                            } else {
                                FontWeight.SemiBold
                            }
                        )
                    },
                    onClick = {
                        onSelect(key)
                        open = false
                    }
                )
            }
        }
    }
}

/** .fav-toggle: pill, card bg, muted; on = gold text/border + gold tint. */
@Composable
internal fun FavTogglePill(
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (on) WebGold.copy(alpha = 0.10f) else WebCard)
            .border(1.dp, if (on) WebGold else WebLine, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Text(
            text = label,
            color = if (on) WebGold else WebMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** .search: card bg, line border (teal on focus), radius 12, padding 11x14. */
@Composable
internal fun WebSearchField(
    value: String,
    placeholder: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(WebCard)
            .border(1.dp, if (focused) WebTeal else WebLine, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = WebText, fontSize = 15.sp),
            cursorBrush = SolidColor(WebTeal),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .then(
                    if (focusRequester != null) {
                        Modifier.focusRequester(focusRequester)
                    } else {
                        Modifier
                    }
                )
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(placeholder, color = WebMuted, fontSize = 15.sp, maxLines = 1)
                    }
                    inner()
                }
            }
        )
    }
}

/** Plain .pill: bg2, line border, text colour, 12sp/700, padding 3x10. */
@Composable
internal fun PlainPill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(WebBg2)
            .border(1.dp, WebLine, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = WebText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/** Website initials(): first letters of up to two words, uppercase. */
internal fun initialsOf(name: String): String =
    name.replace(Regex("[^A-Za-z0-9 ]"), "")
        .split(" ")
        .filter { it.isNotEmpty() }
        .map { it.first() }
        .joinToString("")
        .take(2)
        .uppercase(Locale.US)
        .ifEmpty { "?" }

/**
 * Roster face: square, radius 8, 2dp cost-colour border, initials behind
 * the art, gold carry badge (⚔) top-right. No name label (website roster).
 */
@Composable
internal fun ChampionFace(
    name: String,
    cost: Int,
    environment: TftEnvironment?,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    carry: Boolean = false,
    locked: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val rev = TftAssetIconResolver.catalogRevision
    val skinsOn = TftAssetIconResolver.showChampionSkins
    val urls = remember(name, environment, rev, skinsOn) {
        TftAssetIconResolver.resolveChampionIconFallbackUrls(name, environment)
    }
    var attempt by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(attempt)
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(WebBg2)
                .border(2.dp, webCostColor(cost), RoundedCornerShape(8.dp))
                .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initialsOf(name),
                color = WebMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            if (!url.isNullOrBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    onError = { if (attempt + 1 < urls.size) attempt += 1 },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        if (carry) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .offset(x = 1.dp, y = (-1).dp)
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(WebGold),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "\u2694",
                    color = WebOnGold,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        if (locked) {
            // Padlock badge (Jordon, 22 Dec): every locked champion is
            // marked wherever a face appears — same corner as the
            // website's .lock-badge (bottom-left, dark pill).
            Box(
                modifier = Modifier
                    .offset(x = 1.dp, y = (-1).dp)
                    .align(Alignment.BottomStart)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xD90A1128)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "\uD83D\uDD13",
                    fontSize = 9.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 1.dp)
                )
            }
        }
    }
}

/** .row .thumb: 46dp, radius 10, 1dp line border (augments: 2dp tier frame). */
@Composable
internal fun CatalogThumb(
    name: String,
    urls: List<String>,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    borderColor: Color = WebLine,
    borderWidth: Dp = 1.dp
) {
    var attempt by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(attempt)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(WebBg2)
            .border(borderWidth, borderColor, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initialsOf(name),
            color = WebMuted,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                onError = { if (attempt + 1 < urls.size) attempt += 1 },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Augment tier frame colours (style.css .thumb.aug-*). */
internal fun webAugmentFrameColor(tier: AugmentTier): Color = when (tier) {
    AugmentTier.SILVER -> Color(0xFFB9C2D4)
    AugmentTier.GOLD -> WebGold
    AugmentTier.PRISMATIC -> Color(0xFFC7D2FE)
}

/** Web number rendering: String(value) — 3.92, 61.6, 0.46, never 61.60. */
internal fun fmtStat(value: Double): String {
    val rounded = String.format(Locale.US, "%.2f", value)
    return rounded.trimEnd('0').trimEnd('.').ifEmpty { "0" }
}

/** en-GB grouped games count, e.g. 2,860,718. */
internal fun fmtGames(games: Long): String =
    NumberFormat.getIntegerInstance(Locale.UK).format(games)

internal data class TrendLabel(val text: String, val color: Color)

/**
 * Website trendHtml(): "0.19 better avg place" (teal) / "0.05 worse
 * avg place" (pink) — plain words, no arrows (they read as inverted
 * because a lower avg place is better) / — steady /
 * — forming (no trend yet, or no comp anywhere has a real trend).
 */
internal fun trendLabel(comp: MetaComp, trendDataForming: Boolean): TrendLabel {
    val trend = comp.trend
    return when {
        !comp.hasRealStats -> TrendLabel("trend \u2014 stats forming", WebMuted)
        trend == null || trendDataForming -> TrendLabel("trend \u2014 forming", WebMuted)
        abs(trend) < 0.005 -> TrendLabel("trend \u2014 steady", WebMuted)
        trend < 0 -> TrendLabel(
            "${String.format(Locale.US, "%.2f", abs(trend))} better avg place", WebTeal
        )
        else -> TrendLabel(
            "${String.format(Locale.US, "%.2f", trend)} worse avg place", WebTrendWorse
        )
    }
}

/** Website normKey(): lowercase alphanumerics only (K'Sante -> ksante). */
internal fun normNameKey(raw: String): String =
    raw.lowercase(Locale.US).filter { it.isLetterOrDigit() }

/**
 * Champion tier derivation, exactly as the website: the highest tier of
 * the comps (current env, core board) the champion appears in. Absent
 * from the map = not in a listed comp (distinct from an X-tier comp).
 */
internal fun championTierMap(comps: List<MetaComp>): Map<String, TierRank> {
    val out = HashMap<String, TierRank>()
    comps.forEach { comp ->
        if (comp.id.startsWith("custom_")) return@forEach
        val units = comp.hexPlacements.map { it.unitName }.ifEmpty { comp.coreUnits }
        units.forEach { unit ->
            val key = normNameKey(unit)
            if (key.isBlank()) return@forEach
            val current = out[key]
            if (current == null || comp.tier.sortOrder < current.sortOrder) {
                out[key] = comp.tier
            }
        }
    }
    return out
}

/** Set number from a data-driven label like "Set 19: Prismatic Tour". */
internal fun setNumberFromLabel(label: String): Int? =
    Regex("""Set\s+(\d+)""").find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()

internal fun stripHtmlTags(text: String): String =
    text.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()

/** Website ITEM_CATS, in order. Zero-count categories are hidden in UI. */
internal val WEB_ITEM_CATEGORIES: List<Pair<String, String>> = listOf(
    "all" to "All",
    "component" to "Components",
    "completed" to "Completed Items",
    "spatula" to "Spatula & Frying Pan Items",
    "radiant" to "Radiant Items",
    "artifact" to "Artifacts",
    "support" to "Support Items"
)

private val WEB_SUPPORT_ITEM_NAMES = setOf(
    "Locket of the Iron Solari", "Zeke's Herald", "Banshee's Claw",
    "Aegis of the Legion", "Obsidian Cleaver", "Randuin's Omen",
    "Chalice of Power", "Shroud of Stillness", "Zz'Rot Portal"
)

/** Website itemCategory19(): exactly one category per item. */
internal fun webItemCategory(
    item: ItemTierEntry,
    buildsIntoCount: Int = item.buildsInto.size
): String {
    val name = item.name
    val combine = item.components.filter { it.isNotBlank() }
    val into = List(buildsIntoCount) { "" }
    if (item.radiant || name.startsWith("Radiant ")) return "radiant"
    if (item.artifact) return "artifact"
    if (name == "Spatula" || name == "Frying Pan" || name.endsWith("Emblem") ||
        combine.any { it.equals("Spatula", true) || it.equals("Frying Pan", true) }
    ) {
        return "spatula"
    }
    if (name in WEB_SUPPORT_ITEM_NAMES) return "support"
    if (combine.isEmpty() && into.isNotEmpty()) return "component"
    if (combine.isEmpty() && into.isEmpty()) return "artifact"
    return "completed"
}

internal data class ChampionTraitOption(
    val name: String,
    val championCount: Int
)

internal data class ItemCategoryOption(
    val category: ItemCategory,
    val itemCount: Int
)

internal data class RecipeResult(val itemId: String, val itemName: String, val partner: String)

internal data class ItemComponentOption(
    val name: String,
    val itemCount: Int
)

internal data class AugmentRarityOption(
    val augmentTier: AugmentTier,
    val augmentCount: Int
)

internal data class AugmentCategoryOption(
    val name: String,
    val augmentCount: Int
)

internal fun normalizeFilterLabel(rawLabel: String): String {
    val formatted = formatRiotAssetLabel(rawLabel).trim()
    return formatted.ifEmpty { rawLabel.trim() }
}

internal fun championTraitMatches(rawTrait: String, selectedTrait: String): Boolean {
    val normalizedTarget = normalizeFilterLabel(selectedTrait)
    val normalizedTrait = normalizeFilterLabel(rawTrait)
    return rawTrait.trim().equals(selectedTrait.trim(), ignoreCase = true) ||
        normalizedTrait.equals(normalizedTarget, ignoreCase = true)
}

internal fun itemComponentMatches(rawComponent: String, selectedComponent: String): Boolean {
    val normalizedTarget = normalizeFilterLabel(selectedComponent)
    val normalizedComponent = normalizeFilterLabel(rawComponent)
    return rawComponent.trim().equals(selectedComponent.trim(), ignoreCase = true) ||
        normalizedComponent.equals(normalizedTarget, ignoreCase = true)
}

internal fun augmentCategoryMatches(rawCategory: String, selectedCategory: String): Boolean =
    rawCategory.trim().equals(selectedCategory.trim(), ignoreCase = true)

internal fun filterTestTagSlug(label: String): String =
    label.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .ifEmpty { "filter" }

/** Only costs with champions are offered (website hides empty options). */
internal fun extractChampionCosts(champions: List<ChampionTierEntry>): List<Int> =
    champions.map { it.cost }.filter { it > 0 }.distinct().sorted()

/** All traits, A–Z by display name (website trait dropdown order). */
internal fun extractChampionTraitOptions(champions: List<ChampionTierEntry>): List<ChampionTraitOption> {
    if (champions.isEmpty()) return emptyList()
    val countsByKey = linkedMapOf<String, Pair<String, MutableSet<String>>>()
    champions.forEach { champ ->
        val uniqueChampKey = champ.id.ifBlank { champ.name }
        champ.traits.forEach { rawTrait ->
            val display = normalizeFilterLabel(rawTrait)
            if (display.isNotBlank()) {
                val key = display.lowercase(Locale.US)
                val existing = countsByKey[key]
                if (existing == null) {
                    countsByKey[key] = display to linkedSetOf(uniqueChampKey)
                } else {
                    existing.second.add(uniqueChampKey)
                }
            }
        }
    }
    return countsByKey.values
        .map { (display, ids) -> ChampionTraitOption(name = display, championCount = ids.size) }
        .sortedBy { it.name.lowercase(Locale.US) }
}

/** Website champions search: name + traits (incl. display names) only. */
internal fun filterChampionTiers(
    champions: List<ChampionTierEntry>,
    searchQuery: String,
    selectedTier: TierRank?,
    selectedCosts: Set<Int>,
    selectedTraits: Set<String>
): List<ChampionTierEntry> {
    val query = searchQuery.trim()
    return champions
        .filter { champ ->
            val matchesSearch = query.isEmpty() ||
                champ.name.contains(query, ignoreCase = true) ||
                champ.traits.any {
                    it.contains(query, ignoreCase = true) ||
                        normalizeFilterLabel(it).contains(query, ignoreCase = true)
                }
            val matchesCost = selectedCosts.isEmpty() || champ.cost in selectedCosts
            val matchesTier = selectedTier == null || champ.tier == selectedTier
            val matchesTraits = selectedTraits.isEmpty() || selectedTraits.all { selectedTrait ->
                champ.traits.any { champTrait -> championTraitMatches(champTrait, selectedTrait) }
            }
            matchesSearch && matchesCost && matchesTier && matchesTraits
        }
        .sortedWith(
            compareBy<ChampionTierEntry> { it.cost }
                .thenBy { it.name.lowercase(Locale.US) }
        )
}

internal fun extractItemCategoryOptions(items: List<ItemTierEntry>): List<ItemCategoryOption> {
    if (items.isEmpty()) return emptyList()
    val counts = items.groupingBy { it.category }.eachCount()
    return ItemCategory.entries
        .mapNotNull { cat -> counts[cat]?.let { ItemCategoryOption(cat, it) } }
}

internal fun extractItemComponentOptions(items: List<ItemTierEntry>): List<ItemComponentOption> {
    if (items.isEmpty()) return emptyList()
    val countsByKey = linkedMapOf<String, Pair<String, MutableSet<String>>>()
    items.forEach { item ->
        val uniqueItemKey = item.id.ifBlank { item.name }
        item.components.forEach { rawComp ->
            val display = normalizeFilterLabel(rawComp)
            if (display.isNotBlank()) {
                val key = display.lowercase(Locale.US)
                val existing = countsByKey[key]
                if (existing == null) {
                    countsByKey[key] = display to linkedSetOf(uniqueItemKey)
                } else {
                    existing.second.add(uniqueItemKey)
                }
            }
        }
    }
    return countsByKey.values
        .map { (display, ids) -> ItemComponentOption(name = display, itemCount = ids.size) }
        .sortedBy { it.name.lowercase(Locale.US) }
}

/** Website items search: name + bonus text; rows A–Z. */
internal fun filterItemTiers(
    items: List<ItemTierEntry>,
    searchQuery: String,
    selectedTier: TierRank?,
    selectedCategories: Set<ItemCategory>,
    selectedComponents: Set<String>
): List<ItemTierEntry> {
    val query = searchQuery.trim()
    return items
        .filter { item ->
            val matchesSearch = query.isEmpty() ||
                item.name.contains(query, ignoreCase = true) ||
                item.statsSummary.contains(query, ignoreCase = true)
            val matchesTier = selectedTier == null || item.tier == selectedTier
            val matchesCategory = selectedCategories.isEmpty() || item.category in selectedCategories
            val matchesComponents = selectedComponents.isEmpty() || selectedComponents.all { targetComp ->
                item.components.any { itemComp -> itemComponentMatches(itemComp, targetComp) }
            }
            matchesSearch && matchesTier && matchesCategory && matchesComponents
        }
        .sortedBy { it.name.lowercase(Locale.US) }
}

internal fun extractAugmentRarityOptions(augments: List<AugmentTierEntry>): List<AugmentRarityOption> {
    if (augments.isEmpty()) return emptyList()
    val counts = augments.groupingBy { it.augmentTier }.eachCount()
    return AugmentTier.entries
        .mapNotNull { rank -> counts[rank]?.let { AugmentRarityOption(rank, it) } }
}

internal fun extractAugmentCategoryOptions(augments: List<AugmentTierEntry>): List<AugmentCategoryOption> {
    if (augments.isEmpty()) return emptyList()
    val countsByKey = linkedMapOf<String, Pair<String, MutableSet<String>>>()
    augments.forEach { aug ->
        val uniqueAugKey = aug.id.ifBlank { aug.name }
        val display = aug.category.trim()
        if (display.isNotBlank()) {
            val key = display.lowercase(Locale.US)
            val existing = countsByKey[key]
            if (existing == null) {
                countsByKey[key] = display to linkedSetOf(uniqueAugKey)
            } else {
                existing.second.add(uniqueAugKey)
            }
        }
    }
    return countsByKey.values
        .map { (display, ids) -> AugmentCategoryOption(name = display, augmentCount = ids.size) }
        .sortedBy { it.name.lowercase(Locale.US) }
}

/** Website augments search: name + bonus; default Prismatic -> Silver. */
internal fun filterAugmentTiers(
    augments: List<AugmentTierEntry>,
    searchQuery: String,
    selectedTier: TierRank?,
    selectedAugmentTiers: Set<AugmentTier>,
    selectedCategories: Set<String>
): List<AugmentTierEntry> {
    val query = searchQuery.trim()
    fun tierRank(tier: AugmentTier): Int = when (tier) {
        AugmentTier.PRISMATIC -> 0
        AugmentTier.GOLD -> 1
        AugmentTier.SILVER -> 2
    }
    return augments
        .filter { aug ->
            val matchesSearch = query.isEmpty() ||
                aug.name.contains(query, ignoreCase = true) ||
                aug.description.contains(query, ignoreCase = true)
            val matchesTier = selectedTier == null || aug.tier == selectedTier
            val matchesRarity = selectedAugmentTiers.isEmpty() || aug.augmentTier in selectedAugmentTiers
            val matchesCategories = selectedCategories.isEmpty() || selectedCategories.any { targetCat ->
                augmentCategoryMatches(aug.category, targetCat)
            }
            matchesSearch && matchesTier && matchesRarity && matchesCategories
        }
        .sortedWith(
            compareBy<AugmentTierEntry> { tierRank(it.augmentTier) }
                .thenBy { it.name.lowercase(Locale.US) }
        )
}

/** Website traits search: name/display/breakpoint summary; rows A–Z. */
internal fun filterTraitTiers(
    traits: List<TraitTierEntry>,
    searchQuery: String,
    selectedTier: TierRank?
): List<TraitTierEntry> {
    val query = searchQuery.trim()
    return traits
        .filter { trait ->
            val matchesSearch = query.isEmpty() ||
                trait.name.contains(query, ignoreCase = true) ||
                normalizeFilterLabel(trait.name).contains(query, ignoreCase = true) ||
                trait.breakpoints.joinToString(" / ").contains(query, ignoreCase = true)
            val matchesTier = selectedTier == null || trait.tier == selectedTier
            matchesSearch && matchesTier
        }
        .sortedBy { normalizeFilterLabel(it.name).lowercase(Locale.US) }
}
