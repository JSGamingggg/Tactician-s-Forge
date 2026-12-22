package com.example.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.ChampionTierEntry
import com.example.data.model.DeltaType
import com.example.data.model.HexUnitPlacement
import com.example.data.model.LevelProgressionStep
import com.example.data.model.LevelTransitionStage
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.ui.theme.LocalHextechColors
import java.util.Locale

fun environmentSlideTransitionSpec(): AnimatedContentTransitionScope<TftEnvironment>.() -> ContentTransform = {
    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
}

@Composable
fun EnvironmentToggleBar(
    selected: TftEnvironment,
    onSelect: (TftEnvironment) -> Unit,
    liveLabel: String = "19.1",
    pbeLabel: String = "19.2-PBE",
    modifier: Modifier = Modifier
) {
    // Matches the website .env-toggle: full-width pill, equal halves,
    // gold LIVE / teal PBE when active, single centred line.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.78f), RoundedCornerShape(999.dp))
    ) {
        TftEnvironment.entries.forEach { env ->
            val isSelected = env == selected
            val activeColor = if (env == TftEnvironment.LIVE) Color(0xFFF2B01E) else Color(0xFF2DD4BF)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .background(if (isSelected) activeColor else Color.Transparent)
                    .clickable { onSelect(env) }
                    .testTag("env_toggle_${env.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${env.label} \u00b7 ${if (env == TftEnvironment.LIVE) liveLabel else pbeLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) Color(0xFF1A1200) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun TierBadge(tier: TierRank, modifier: Modifier = Modifier) {
    val hextech = LocalHextechColors.current
    val badgeColor = when (tier) {
        TierRank.S -> hextech.tierS
        TierRank.A -> hextech.tierA
        TierRank.B -> hextech.tierB
        TierRank.C -> hextech.tierC
        TierRank.X -> hextech.tierX
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        badgeColor.copy(alpha = 0.32f),
                        badgeColor.copy(alpha = 0.14f)
                    )
                )
            )
            .border(1.2.dp, badgeColor.copy(alpha = 0.88f), RoundedCornerShape(9.dp))
    ) {
        Text(
            text = tier.pillLabel,
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DeltaBadge(delta: DeltaType, modifier: Modifier = Modifier) {
    val hextech = LocalHextechColors.current
    val color = when (delta) {
        DeltaType.BUFF -> hextech.buff
        DeltaType.NERF -> hextech.nerf
        DeltaType.ADJUST -> hextech.adjust
        DeltaType.NEW -> hextech.pbeBadge
    }
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = color.copy(alpha = 0.22f),
        border = BorderStroke(1.1.dp, color.copy(alpha = 0.78f)),
        modifier = modifier
    ) {
        Text(
            text = delta.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
fun HextechPanelCard(
    modifier: Modifier = Modifier,
    accentBorder: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outline
    val surfaceColor = MaterialTheme.colorScheme.surface
    val elevatedTint = MaterialTheme.colorScheme.surfaceVariant
    val isDark = LocalHextechColors.current.isDark

    val borderStroke = remember(accentBorder, primary, secondary, outline) {
        if (accentBorder) {
            BorderStroke(
                width = 1.35.dp,
                brush = Brush.linearGradient(
                    listOf(
                        primary.copy(alpha = 0.88f),
                        secondary.copy(alpha = 0.62f)
                    )
                )
            )
        } else {
            BorderStroke(1.dp, outline.copy(alpha = if (isDark) 0.72f else 0.85f))
        }
    }

    val panelBackground = remember(surfaceColor, elevatedTint, isDark, accentBorder) {
        if (isDark) {
            Brush.verticalGradient(
                listOf(
                    elevatedTint.copy(alpha = if (accentBorder) 0.45f else 0.26f),
                    surfaceColor
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    surfaceColor,
                    elevatedTint.copy(alpha = if (accentBorder) 0.24f else 0.10f)
                )
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = MaterialTheme.shapes.medium,
            color = surfaceColor,
            shadowElevation = if (isDark) 2.dp else 3.dp,
            border = borderStroke,
            modifier = modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.background(panelBackground)) {
                content()
            }
        }
    } else {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = surfaceColor,
            shadowElevation = if (isDark) 2.dp else 3.dp,
            border = borderStroke,
            modifier = modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.background(panelBackground)) {
                content()
            }
        }
    }
}

/**
 * Resolves EVERY champion in a composition (combining all [MetaComp.hexPlacements],
 * [MetaComp.coreUnits], and [MetaComp.carryName] without truncation, while filtering out any
 * stray non-champion/item names) along with:
 * - `items`: website composition items ONLY on the composition's carries
 * - `otherItems`: additional viable/alternative items ONLY on the composition's carries
 * Non-carry champions are always returned as champions with empty `items` and `otherItems`.
 */
fun resolveFullBoardRosterUnits(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList(),
    allComps: List<MetaComp> = emptyList()
): List<HexUnitPlacement> {
    fun normKey(raw: String): String =
        formatRiotAssetLabel(raw).lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    fun cleanItemList(raw: List<String>): List<String> = raw
        .map { formatRiotAssetLabel(it).ifBlank { it.trim() } }
        .filter { it.isNotBlank() }
        .distinctBy { normKey(it) }

    val champBestItemsByKey = LinkedHashMap<String, List<String>>()
    champions.forEach { entry ->
        val k = normKey(entry.name)
        if (k.isBlank() || entry.bestItems.isEmpty()) return@forEach
        val cleaned = cleanItemList(entry.bestItems)
        if (cleaned.isNotEmpty() && (!champBestItemsByKey.containsKey(k) || entry.environment == comp.environment)) {
            champBestItemsByKey[k] = cleaned
        }
    }

    val crossCompItemsByKey = LinkedHashMap<String, MutableMap<String, Pair<String, Int>>>()
    allComps.forEach { otherComp ->
        if (otherComp.id == comp.id) return@forEach
        otherComp.hexPlacements.forEach { p ->
            val uKey = normKey(p.unitName)
            if (uKey.isBlank()) return@forEach
            val bucket = crossCompItemsByKey.getOrPut(uKey) { LinkedHashMap() }
            (p.items + p.otherItems).forEach { rawItem ->
                val clean = formatRiotAssetLabel(rawItem).ifBlank { rawItem.trim() }
                val iKey = normKey(clean)
                if (iKey.isNotBlank()) {
                    val prev = bucket[iKey]
                    bucket[iKey] = (prev?.first ?: clean) to ((prev?.second ?: 0) + 1)
                }
            }
        }
    }

    val carryKey = if (TftAssetIconResolver.isKnownNonChampionAsset(comp.carryName, comp.environment)) {
        ""
    } else {
        normKey(comp.carryName)
    }
    val byKey = LinkedHashMap<String, HexUnitPlacement>()

    comp.hexPlacements.forEach { placement ->
        if (TftAssetIconResolver.isKnownNonChampionAsset(placement.unitName, comp.environment)) return@forEach
        val cleanName = formatChampionDisplayName(placement.unitName).ifBlank { placement.unitName.trim() }
        val key = normKey(cleanName)
        if (key.isBlank() || TftAssetIconResolver.isKnownNonChampionAsset(cleanName, comp.environment)) return@forEach
        val isCarry = placement.isCarry || (carryKey.isNotBlank() && key == carryKey)
        val cost = placement.cost.takeIf { it in 1..5 }
            ?: resolveCompUnitCost(cleanName, comp)
        val cleanPrimary = cleanItemList(placement.items)
        val cleanOther = cleanItemList(placement.otherItems)
        val existing = byKey[key]
        if (existing == null) {
            byKey[key] = placement.copy(
                unitName = cleanName,
                cost = cost,
                isCarry = isCarry,
                items = cleanPrimary,
                otherItems = cleanOther
            )
        } else {
            val mergedPrimary = cleanItemList(existing.items + cleanPrimary)
            val mergedOther = cleanItemList(existing.otherItems + cleanOther)
            byKey[key] = existing.copy(
                cost = existing.cost.takeIf { it in 1..5 } ?: cost,
                stars = maxOf(existing.stars, placement.stars),
                isCarry = existing.isCarry || isCarry,
                items = mergedPrimary,
                otherItems = mergedOther
            )
        }
    }

    comp.coreUnits.forEach { rawUnit ->
        if (TftAssetIconResolver.isKnownNonChampionAsset(rawUnit, comp.environment)) return@forEach
        val cleanName = formatChampionDisplayName(rawUnit).ifBlank { rawUnit.trim() }
        val key = normKey(cleanName)
        if (key.isBlank() || byKey.containsKey(key) || TftAssetIconResolver.isKnownNonChampionAsset(cleanName, comp.environment)) return@forEach
        val isCarry = carryKey.isNotBlank() && key == carryKey
        val cost = resolveCompUnitCost(cleanName, comp)
        byKey[key] = HexUnitPlacement(
            unitName = cleanName,
            row = 0,
            col = 0,
            cost = cost,
            stars = if (isCarry && comp.playstyle.contains("reroll", ignoreCase = true)) 3 else 2,
            isCarry = isCarry,
            items = emptyList(),
            otherItems = emptyList()
        )
    }

    if (carryKey.isNotBlank() && !byKey.containsKey(carryKey)) {
        val cleanCarry = formatChampionDisplayName(comp.carryName).ifBlank { comp.carryName.trim() }
        byKey[carryKey] = HexUnitPlacement(
            unitName = cleanCarry,
            row = 0,
            col = 0,
            cost = resolveCompUnitCost(cleanCarry, comp),
            stars = if (comp.playstyle.contains("reroll", ignoreCase = true)) 3 else 2,
            isCarry = true,
            items = emptyList(),
            otherItems = emptyList()
        )
    }

    // Identify ONLY the composition's carries (main carry + up to 2 itemized secondary/frontline carries)
    val prioritizedCarryKeys = byKey.entries
        .filter { (key, unit) ->
            unit.isCarry || (carryKey.isNotBlank() && key == carryKey) || unit.items.isNotEmpty()
        }
        .sortedWith(
            compareByDescending<Map.Entry<String, HexUnitPlacement>> { it.key == carryKey }
                .thenByDescending { it.value.isCarry }
                .thenByDescending { it.value.items.size }
                .thenByDescending { it.value.cost }
        )
        .take(3)
        .map { it.key }
        .toSet()

    // Finalize items & Other Items STRICTLY for composition carries; non-carry units stay item-free
    val finalized = byKey.entries.map { (key, unit) ->
        if (key !in prioritizedCarryKeys) {
            unit.copy(isCarry = false, items = emptyList(), otherItems = emptyList())
        } else {
            val primaryItems = unit.items.take(3)
            val primaryKeys = primaryItems.map { normKey(it) }.toSet()
            val fromChampCatalog = champBestItemsByKey[key].orEmpty()
            val fromOtherComps = crossCompItemsByKey[key]?.values
                ?.sortedByDescending { it.second }
                ?.map { it.first }
                .orEmpty()
            val resolvedOthers = cleanItemList(unit.otherItems + fromChampCatalog + fromOtherComps)
                .filter { normKey(it) !in primaryKeys }
                .take(4)
            unit.copy(
                items = primaryItems,
                otherItems = resolvedOthers
            )
        }
    }

    return finalized.sortedWith(
        compareByDescending<HexUnitPlacement> { it.isCarry }
            .thenByDescending { it.items.isNotEmpty() }
            .thenByDescending { it.items.size }
            .thenByDescending { it.otherItems.isNotEmpty() }
            .thenByDescending { it.cost }
            .thenBy { it.unitName }
    )
}

/**
 * Resolves a structured stage-by-stage Level & Transition Guide (what to play at each level and
 * when to transition / roll) for a composition.
 *
 * - Preserves genuinely progressive explicit website stages when present (rejecting degenerate
 *   scraped boards that repeat the exact same champions across levels).
 * - Derives authentic TFT stage boards (Early Lv 4–5 -> Mid Lv 6–7 -> Final Lv 8–9) using
 *   legally obtainable low-cost units from the comp plus real same-set, trait-matching 1–2g
 *   openers/item holders and 3g mid-game bridges when the final board is 4–5 cost heavy.
 */
fun resolveCompLevelGuideStages(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList()
): List<LevelTransitionStage> {
    fun normUnitKey(raw: String): String =
        formatChampionDisplayName(raw)
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")

    fun normTraitKey(raw: String): String =
        raw.replace(Regex("""^\d+\s+"""), "")
            .trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")

    // Earliest level an unlockable champion may be fielded in a level
    // guide (mirrors the website): explicit level requirements plus the
    // earliest stage condition-only unlocks can realistically be met.
    // Smeech needs level 9, Sona level 10 — never show them earlier.
    val unlockEarliestLevel = mapOf(
        "kobuko" to 4, "ashe" to 4, "samira" to 4, "seraphine" to 4,
        "evelynn" to 4, "lulu" to 5, "tristana" to 5, "tibbers" to 5,
        "alistar" to 7, "alune" to 7, "jinx" to 7, "kayle" to 7,
        "vayne" to 7, "yasuo" to 7, "zac" to 7, "pyke" to 7,
        "thresh" to 7, "taliyah" to 7, "akalikda" to 8,
        "akalitruedamage" to 8, "aphelios" to 8, "gwen" to 8,
        "janna" to 8, "leesin" to 8, "mordekaiser" to 8, "teemo" to 8,
        "wukong" to 8, "vladimir" to 8, "rakan" to 8,
        "baronnashor" to 9, "smeech" to 9, "sona" to 10
    )
    fun unlockLevel(unitName: String): Int =
        unlockEarliestLevel[normUnitKey(unitName)] ?: 1
    fun stageMaxLevel(label: String): Int {
        if (label.contains("+") || label.contains("Late", true) ||
            label.contains("Cap", true)) return 10
        val nums = Regex("""Level\s*(\d+)(?:\s*[\u2013-]\s*(\d+))?""")
            .find(label) ?: return 10
        return nums.groupValues[2].toIntOrNull()
            ?: nums.groupValues[1].toIntOrNull() ?: 10
    }

    if (comp.levelGuideStages.isNotEmpty()) {
        val cleaned = comp.levelGuideStages.map { stage ->
            stage.copy(
                units = stage.units
                    .filterNot { TftAssetIconResolver.isKnownNonChampionAsset(it, comp.environment) }
                    .filter { unlockLevel(it) <= stageMaxLevel(stage.levelLabel) }
                    .distinctBy { normUnitKey(it) }
            )
        }
        val nonEmptySets = cleaned
            .map { stage -> stage.units.map(::normUnitKey).filter { it.isNotEmpty() }.toSet() }
            .filter { it.isNotEmpty() }
        val hasGenuineProgression = cleaned.size >= 2 &&
            nonEmptySets.size >= 2 &&
            nonEmptySets.distinct().size == nonEmptySets.size
        if (hasGenuineProgression) {
            return cleaned
        }
    }

    val roster = resolveFullBoardRosterUnits(comp = comp, champions = champions)
    val sortedByCost = roster
        .sortedWith(
            compareBy<HexUnitPlacement> { it.cost }
                .thenByDescending { it.isCarry }
                .thenBy { it.unitName }
        )
        .distinctBy { normUnitKey(it.unitName) }
    val lateUnits = sortedByCost.map { it.unitName }
    if (lateUnits.isEmpty()) return emptyList()

    val costByKey = HashMap<String, Int>(sortedByCost.size * 2)
    sortedByCost.forEach { u ->
        costByKey[normUnitKey(u.unitName)] = u.cost
    }

    // Build same-set champion pool (combining passed ChampionTierEntry list + preloaded set catalog)
    val catalogPoolMap = LinkedHashMap<String, TftAssetIconResolver.CatalogChampionInfo>()
    champions
        .filter { it.environment == comp.environment && it.cost in 1..9 && it.traits.isNotEmpty() }
        .forEach { champ ->
            val key = normUnitKey(champ.name)
            if (key.isNotEmpty() && !champ.name.contains("(") && !catalogPoolMap.containsKey(key)) {
                catalogPoolMap[key] = TftAssetIconResolver.CatalogChampionInfo(
                    name = champ.name,
                    cost = champ.cost,
                    traits = champ.traits
                )
            }
        }
    TftAssetIconResolver.getCatalogChampions(comp.environment).forEach { champ ->
        val key = normUnitKey(champ.name)
        if (key.isNotEmpty() && !champ.name.contains("(") && !catalogPoolMap.containsKey(key)) {
            catalogPoolMap[key] = champ
        }
    }
    val catalogPool = catalogPoolMap.values.toList()

    fun traitsForUnit(unitName: String): List<String> {
        val key = normUnitKey(unitName)
        return catalogPoolMap[key]?.traits?.takeIf { it.isNotEmpty() }
            ?: TftAssetIconResolver.getChampionTraits(unitName, comp.environment)
    }

    fun costForUnit(unitName: String): Int {
        val key = normUnitKey(unitName)
        return costByKey[key]
            ?: catalogPoolMap[key]?.cost
            ?: resolveCompUnitCost(unitName, comp)
    }

    val carry = comp.carryName.ifBlank {
        roster.firstOrNull { it.isCarry }?.unitName ?: lateUnits.last()
    }
    val carryKey = normUnitKey(carry)
    val carryCost = costForUnit(carry)
    val styleLower = comp.playstyle.lowercase(Locale.US)
    val primaryTrait = comp.traits.firstOrNull()?.replace(Regex("""^\d+\s+"""), "")?.trim().orEmpty()
    val traitHint = if (primaryTrait.isNotBlank()) "$primaryTrait opener" else "strongest early opener"

    val isSlowRollLow = styleLower.contains("slow roll") || styleLower.contains("hyper") ||
        (styleLower.contains("reroll") && carryCost <= 2)
    val isThreeCostReroll = !isSlowRollLow &&
        (styleLower.contains("7") || (styleLower.contains("reroll") && carryCost == 3))
    val isFast9 = !isSlowRollLow && !isThreeCostReroll &&
        (styleLower.contains("fast 9") || styleLower.contains("fast9") || carryCost >= 5)

    // Gather normalized trait keys for the comp and for the main carry
    val compTraitKeys = LinkedHashSet<String>()
    comp.traits.forEach { t ->
        val k = normTraitKey(t)
        if (k.isNotEmpty()) compTraitKeys.add(k)
    }
    sortedByCost.forEach { u ->
        traitsForUnit(u.unitName).forEach { t ->
            val k = normTraitKey(t)
            if (k.isNotEmpty()) compTraitKeys.add(k)
        }
    }
    val carryTraitKeys = traitsForUnit(carry).map(::normTraitKey).filter { it.isNotEmpty() }.toSet()

    fun pickSynergyBridges(
        initial: List<String>,
        maxCost: Int,
        targetSize: Int,
        preferCarryTrait: Boolean,
        preferMidCost: Boolean = false,
        excludeKeys: Set<String> = emptySet(),
        maxUnlockLevel: Int = 10
    ): List<String> {
        val result = initial.distinctBy(::normUnitKey).toMutableList()
        if (result.size >= targetSize || catalogPool.isEmpty()) return result

        while (result.size < targetSize) {
            val currentKeys = result.map(::normUnitKey).toSet()
            val boardTraitCounts = HashMap<String, Int>()
            result.forEach { u ->
                traitsForUnit(u).forEach { t ->
                    val tk = normTraitKey(t)
                    if (tk.isNotEmpty()) boardTraitCounts[tk] = (boardTraitCounts[tk] ?: 0) + 1
                }
            }

            val best = catalogPool
                .asSequence()
                .filter { c ->
                    val ck = normUnitKey(c.name)
                    c.cost in 1..maxCost && ck.isNotEmpty() && ck !in currentKeys && ck !in excludeKeys &&
                        unlockLevel(c.name) <= maxUnlockLevel
                }
                .maxWithOrNull(
                    compareBy<TftAssetIconResolver.CatalogChampionInfo> { c ->
                        val cTraits = c.traits.map(::normTraitKey).filter { it.isNotEmpty() }
                        var score = 0
                        cTraits.forEach { tk ->
                            if (preferCarryTrait && tk in carryTraitKeys) score += 7
                            if (tk in compTraitKeys) score += 4
                            if ((boardTraitCounts[tk] ?: 0) > 0) score += 3
                        }
                        if (preferMidCost && c.cost == 3) score += 4
                        if (!preferMidCost && c.cost <= 2) score += 2
                        score
                    }.thenBy { c ->
                        if (preferMidCost) -c.cost else c.cost
                    }.thenByDescending { c ->
                        // Deterministic tie-breaker
                        -c.name.hashCode()
                    }
                ) ?: break

            result.add(best.name)
        }
        return result
    }

    val compLowUnits = sortedByCost.filter { it.cost <= 2 }.map { it.unitName }
    val compThreeUnits = sortedByCost.filter { it.cost == 3 }.map { it.unitName }
    val compFourUnits = sortedByCost.filter { it.cost == 4 }.map { it.unitName }
    val compHighKeys = sortedByCost.filter { it.cost >= 4 }.map { normUnitKey(it.unitName) }.toSet()
    val lateKeys = lateUnits.map(::normUnitKey).toSet()

    // --- STAGE 1: Early Opener (Level 4-5, max 2-cost units when set catalog is available) ---
    val earlyTarget = if (lateUnits.size >= 5) 4 else maxOf(2, lateUnits.size - 2)
    val earlyCoreCap = minOf(earlyTarget, maxOf(1, lateUnits.size - 2))
    val earlyCoreSeed = buildList {
        if (carryCost <= 2) {
            compLowUnits.firstOrNull { normUnitKey(it) == carryKey }?.let { add(it) }
        }
        compLowUnits.filter { unlockLevel(it) <= 5 }.forEach { u ->
            if (size < earlyCoreCap && none { normUnitKey(it) == normUnitKey(u) }) {
                add(u)
            }
        }
    }
    var earlyUnits = if (catalogPool.isNotEmpty()) {
        pickSynergyBridges(
            initial = earlyCoreSeed,
            maxCost = 2,
            targetSize = earlyTarget,
            preferCarryTrait = carryCost >= 3,
            preferMidCost = false,
            excludeKeys = compHighKeys,
            maxUnlockLevel = 5
        )
    } else {
        // Fallback when no set catalog is loaded (e.g. isolated unit test with synthetic names)
        val fallbackSeed = (earlyCoreSeed + compThreeUnits).distinctBy(::normUnitKey)
        if (fallbackSeed.size >= 2) {
            fallbackSeed.take(earlyCoreCap)
        } else {
            lateUnits.take(earlyCoreCap)
        }
    }
    if (earlyUnits.isEmpty()) {
        earlyUnits = lateUnits.take(earlyTarget)
    }
    earlyUnits = earlyUnits.distinctBy(::normUnitKey)
        .sortedWith(compareBy<String> { costForUnit(it) }.thenBy { it })

    // Identify the best Early item holder when the main carry is a 3/4/5-cost unit not yet on board
    val earlyKeys = earlyUnits.map(::normUnitKey).toSet()
    val earlyItemHolder: String? = if (carryKey !in earlyKeys) {
        earlyUnits.maxWithOrNull(
            compareBy<String> { u ->
                val uTraits = traitsForUnit(u).map(::normTraitKey).toSet()
                uTraits.intersect(carryTraitKeys).size * 10 + costForUnit(u)
            }
        )
    } else {
        null
    }

    // --- STAGE 2: Mid-Game / Roll Board (Level 6-7, adds 3-cost core/bridges; never full 5-cost cap) ---
    val midTarget = when {
        lateUnits.size <= 4 -> maxOf(earlyUnits.size + 1, lateUnits.size - 1)
        isSlowRollLow -> minOf(6, maxOf(earlyUnits.size + 1, lateUnits.size - 1))
        isThreeCostReroll -> minOf(7, maxOf(earlyUnits.size + 2, lateUnits.size - 1))
        isFast9 -> minOf(7, maxOf(earlyUnits.size + 2, lateUnits.size - 1))
        else -> minOf(6, maxOf(earlyUnits.size + 2, lateUnits.size - 1))
    }

    val midSeed = mutableListOf<String>()
    fun addUniqueToMid(unit: String) {
        val k = normUnitKey(unit)
        if (k.isNotEmpty() && midSeed.none { normUnitKey(it) == k }) {
            midSeed.add(unit)
        }
    }

    // Carry enters in Mid for 1-2g Slow Roll and 3g Reroll; for Fast 8 / Fast 9 keep the item holder until transition
    if (isSlowRollLow || isThreeCostReroll) {
        sortedByCost.filter { it.cost <= 3 && unlockLevel(it.unitName) <= 7 }
            .forEach { addUniqueToMid(it.unitName) }
    } else if (isFast9) {
        // Keep early item holder + comp 1-3g units + at most 1-2 comp 4-cost stabilizers (never 5-costs!)
        earlyItemHolder?.let { addUniqueToMid(it) }
        compLowUnits.filter { unlockLevel(it) <= 7 }.forEach { addUniqueToMid(it) }
        compThreeUnits.filter { unlockLevel(it) <= 7 }.forEach { addUniqueToMid(it) }
        // Keep one additional trait-linked early opener if we have few comp low-cost units
        earlyUnits.take(2).forEach { addUniqueToMid(it) }
        compFourUnits
            .filter { normUnitKey(it) != carryKey && unlockLevel(it) <= 7 }
            .take(if (midSeed.size <= 4) 2 else 1)
            .forEach { addUniqueToMid(it) }
    } else {
        // Fast 8 / Standard: keep item holder + comp 1-3g core + at most 1 non-carry 4g frontline
        earlyItemHolder?.let { addUniqueToMid(it) }
        compLowUnits.filter { unlockLevel(it) <= 7 }.forEach { addUniqueToMid(it) }
        compThreeUnits.filter { unlockLevel(it) <= 7 }.forEach { addUniqueToMid(it) }
        earlyUnits.take(2).forEach { addUniqueToMid(it) }
        if (midSeed.size < midTarget) {
            compFourUnits
                .firstOrNull { normUnitKey(it) != carryKey && unlockLevel(it) <= 7 }
                ?.let { addUniqueToMid(it) }
        }
    }

    var midUnits = if (midSeed.size > midTarget) {
        midSeed.take(midTarget)
    } else if (catalogPool.isNotEmpty()) {
        // Fill remaining Level 6-7 slots with real 2-3g trait bridges from the same set
        pickSynergyBridges(
            initial = midSeed,
            maxCost = 3,
            targetSize = midTarget,
            preferCarryTrait = carryCost >= 4,
            preferMidCost = true,
            excludeKeys = compHighKeys,
            maxUnlockLevel = 7
        )
    } else {
        // Synthetic fallback without loaded set catalog
        val nextCompUnits = lateUnits.filter { normUnitKey(it) !in midSeed.map(::normUnitKey).toSet() }
        (midSeed + nextCompUnits).take(minOf(midTarget, maxOf(earlyUnits.size + 1, lateUnits.size - 1)))
    }

    // Guarantee Stage 1 != Stage 2 != Stage 3 (no two levels ever show the identical champion set)
    var midKeys = midUnits.map(::normUnitKey).toSet()
    if (midKeys == lateKeys && lateUnits.size >= 3) {
        val trimCount = if (midUnits.size > earlyUnits.size + 1) 1 else 1
        midUnits = midUnits
            .sortedWith(compareBy<String> { costForUnit(it) }.thenBy { it })
            .dropLast(trimCount)
        midKeys = midUnits.map(::normUnitKey).toSet()
    }
    if (midKeys == earlyKeys) {
        val extraFromComp = lateUnits.firstOrNull {
            val k = normUnitKey(it)
            k !in earlyKeys && unlockLevel(it) <= 7 &&
                (lateUnits.size <= earlyUnits.size + 1 || (earlyKeys + k) != lateKeys)
        }
        val extraFromCatalog = if (extraFromComp == null && catalogPool.isNotEmpty()) {
            pickSynergyBridges(
                initial = midUnits,
                maxCost = 3,
                targetSize = midUnits.size + 1,
                preferCarryTrait = true,
                preferMidCost = true,
                excludeKeys = lateKeys,
                maxUnlockLevel = 7
            ).firstOrNull { normUnitKey(it) !in earlyKeys }
        } else {
            null
        }
        val extra = extraFromComp ?: extraFromCatalog
        if (extra != null) {
            midUnits = (midUnits + extra).distinctBy(::normUnitKey)
            midKeys = midUnits.map(::normUnitKey).toSet()
        } else if (earlyUnits.size >= 3) {
            earlyUnits = earlyUnits.dropLast(1)
        }
    }
    if (midKeys == lateKeys && lateUnits.size >= 3 && catalogPool.isNotEmpty()) {
        // Swap out the priciest cap unit in Mid for a temporary 3-cost bridge so Final is a real transition
        val withoutCap = midUnits.sortedBy { costForUnit(it) }.dropLast(1)
        val bridge = pickSynergyBridges(
            initial = withoutCap,
            maxCost = 3,
            targetSize = withoutCap.size + 1,
            preferCarryTrait = true,
            preferMidCost = true,
            excludeKeys = lateKeys,
            maxUnlockLevel = 7
        )
        if (bridge.map(::normUnitKey).toSet() != earlyUnits.map(::normUnitKey).toSet()) {
            midUnits = bridge
        }
    }

    earlyUnits = earlyUnits.filter { unlockLevel(it) <= 5 }
        .distinctBy(::normUnitKey)
        .sortedWith(compareBy<String> { costForUnit(it) }.thenBy { it })
    midUnits = midUnits.filter { unlockLevel(it) <= 7 }
        .distinctBy(::normUnitKey)
        .sortedWith(compareBy<String> { costForUnit(it) }.thenBy { it })
    val finalUnits = lateUnits.distinctBy(::normUnitKey)
        .sortedWith(compareBy<String> { costForUnit(it) }.thenBy { it })

    val finalEarlyKeys = earlyUnits.map(::normUnitKey).toSet()
    val finalMidKeys = midUnits.map(::normUnitKey).toSet()
    val finalLateKeys = finalUnits.map(::normUnitKey).toSet()

    val addedInMid = midUnits.filter { normUnitKey(it) !in finalEarlyKeys }
    val addedInLate = finalUnits.filter { normUnitKey(it) !in finalMidKeys }
    val swappedOutInLate = midUnits.filter { normUnitKey(it) !in finalLateKeys }

    val midAddHint = addedInMid.take(3).joinToString(", ")
    val lateAddHint = addedInLate.take(3).joinToString(", ")
    val lateSwapHint = swappedOutInLate.take(2).joinToString(", ")

    return when {
        isSlowRollLow -> {
            val rollLevel = if (carryCost <= 1) "Level 5" else "Level 6"
            listOf(
                LevelTransitionStage(
                    levelLabel = "Level 4–5 • Early",
                    stageTiming = "Stage 2-1 → 3-1",
                    units = earlyUnits,
                    actionTip = "Avoid buying XP early. Play $traitHint, collect $carry copies, and build 50g interest."
                ),
                LevelTransitionStage(
                    levelLabel = "$rollLevel • Transition & Roll",
                    stageTiming = "Stage 3-2 → 4-1",
                    units = midUnits,
                    actionTip = buildString {
                        if (midAddHint.isNotBlank()) append("Add $midAddHint and ") else append("Transition onto core synergies and ")
                        append("slow-roll above 50g at $rollLevel until $carry hits 3★.")
                    }
                ),
                LevelTransitionStage(
                    levelLabel = "Level 7–8 • Cap Board",
                    stageTiming = "Stage 4-5+",
                    units = finalUnits,
                    actionTip = buildString {
                        append("Once $carry is 3★, push levels")
                        if (lateAddHint.isNotBlank()) append(" to add $lateAddHint")
                        if (lateSwapHint.isNotBlank()) append(" (drop $lateSwapHint)")
                        append(" and finish late-game traits.")
                    }
                )
            )
        }
        isThreeCostReroll -> {
            listOf(
                LevelTransitionStage(
                    levelLabel = "Level 4–5 • Early",
                    stageTiming = "Stage 2-1 → 2-6",
                    units = earlyUnits,
                    actionTip = buildString {
                        append("Level to 4 on 2-1 and play $traitHint. ")
                        if (earlyItemHolder != null) {
                            append("Slam $carry's items on $earlyItemHolder to save HP.")
                        } else {
                            append("Slam carry items on a temporary holder to save HP.")
                        }
                    }
                ),
                LevelTransitionStage(
                    levelLabel = "Level 6–7 • Transition & Roll",
                    stageTiming = "Stage 3-2 → 4-1",
                    units = midUnits,
                    actionTip = buildString {
                        append("Push Level 7 on 3-5 / 4-1")
                        if (midAddHint.isNotBlank()) append(" to add $midAddHint")
                        append(", move items onto $carry, and slow-roll above 50g for 3★.")
                    }
                ),
                LevelTransitionStage(
                    levelLabel = "Level 8–9 • Cap Board",
                    stageTiming = "Stage 5-1+",
                    units = finalUnits,
                    actionTip = buildString {
                        append("After hitting 3★ $carry, push Level 8/9")
                        if (lateAddHint.isNotBlank()) append(" to slot $lateAddHint")
                        if (lateSwapHint.isNotBlank()) append(" and swap out $lateSwapHint")
                        append(".")
                    }
                )
            )
        }
        isFast9 -> {
            listOf(
                LevelTransitionStage(
                    levelLabel = "Level 4–6 • Early Tempo",
                    stageTiming = "Stage 2-1 → 3-5",
                    units = earlyUnits,
                    actionTip = buildString {
                        append("Level aggressively on 2-1 / 2-5 / 3-2 with $traitHint. ")
                        if (earlyItemHolder != null) {
                            append("Hold $carry's items on $earlyItemHolder to preserve HP.")
                        } else {
                            append("Slam flexible items on an early holder to preserve HP.")
                        }
                    }
                ),
                LevelTransitionStage(
                    levelLabel = "Level 7–8 • Stabilize",
                    stageTiming = "Stage 4-1 → 4-5",
                    units = midUnits,
                    actionTip = buildString {
                        if (midAddHint.isNotBlank()) append("Add $midAddHint to stabilize mid-game. ")
                        append("Roll lightly at Level 8 only if below 50 HP; protect econ to push Level 9 cleanly.")
                    }
                ),
                LevelTransitionStage(
                    levelLabel = "Level 9 • Full Transition",
                    stageTiming = "Stage 5-1+",
                    units = finalUnits,
                    actionTip = buildString {
                        append("Transition at Level 9: ")
                        if (lateSwapHint.isNotBlank()) {
                            append("sell $lateSwapHint to move items onto $carry")
                        } else {
                            append("transfer BIS items onto $carry")
                        }
                        if (lateAddHint.isNotBlank()) append(" and slot $lateAddHint")
                        append(".")
                    }
                )
            )
        }
        else -> {
            listOf(
                LevelTransitionStage(
                    levelLabel = "Level 4–5 • Early",
                    stageTiming = "Stage 2-1 → 2-6",
                    units = earlyUnits,
                    actionTip = buildString {
                        append("Level to 4 on 2-1 and 5 on 2-5 with $traitHint. ")
                        if (earlyItemHolder != null) {
                            append("Hold $carry's items on $earlyItemHolder to save HP.")
                        } else {
                            append("Use an early item holder for $carry's items.")
                        }
                    }
                ),
                LevelTransitionStage(
                    levelLabel = "Level 6–7 • Mid Game",
                    stageTiming = "Stage 3-2 → 3-5",
                    units = midUnits,
                    actionTip = buildString {
                        append("Level to 6 on 3-2 and 7 on 3-5")
                        if (midAddHint.isNotBlank()) append(", adding $midAddHint")
                        append(". Hold 50g econ without over-rolling.")
                    }
                ),
                LevelTransitionStage(
                    levelLabel = "Level 8–9 • Transition",
                    stageTiming = "Stage 4-1 / 4-2",
                    units = finalUnits,
                    actionTip = buildString {
                        append("Push Level 8 on 4-1/4-2 and roll down")
                        if (lateAddHint.isNotBlank()) append(" for $lateAddHint")
                        if (lateSwapHint.isNotBlank()) append("; sell $lateSwapHint to move items onto $carry")
                        append(" and cap at Level 9.")
                    }
                )
            )
        }
    }
}

/**
 * Per-level levelling progression (12 Dec 2026), mirroring the website:
 * one step per level with explicit Keep / Add / Remove unit lists,
 * derived deterministically from the comp's opener, final board,
 * level-up units, costs and unlock levels. Temporary opener/bridge
 * units are swapped out for final units at the roll/spike level;
 * unlock units never appear before their level.
 */
fun resolveCompLevelProgression(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList()
): List<LevelProgressionStep> {
    fun normKey(raw: String): String =
        formatChampionDisplayName(raw).lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    val unlockEarliestLevel = mapOf(
        "kobuko" to 4, "ashe" to 4, "samira" to 4, "seraphine" to 4,
        "evelynn" to 4, "lulu" to 5, "tristana" to 5, "tibbers" to 5,
        "alistar" to 7, "alune" to 7, "jinx" to 7, "kayle" to 7,
        "vayne" to 7, "yasuo" to 7, "zac" to 7, "pyke" to 7,
        "thresh" to 7, "taliyah" to 7, "akalikda" to 8,
        "akalitruedamage" to 8, "aphelios" to 8, "gwen" to 8,
        "janna" to 8, "leesin" to 8, "mordekaiser" to 8, "teemo" to 8,
        "wukong" to 8, "vladimir" to 8, "rakan" to 8,
        "baronnashor" to 9, "smeech" to 9, "sona" to 10
    )
    fun unlockLevel(unitName: String): Int = unlockEarliestLevel[normKey(unitName)] ?: 1

    val final = comp.hexPlacements
        .filter { it.unitName.isNotBlank() }
        .distinctBy { normKey(it.unitName) }
    if (final.isEmpty()) return emptyList()
    val finalNames = final.map { it.unitName }
    val finalKeys = finalNames.map(::normKey).toSet()

    val style = comp.playstyle.lowercase(Locale.US)
    val threeStars = final.filter { it.stars >= 3 }
    val fiveCosts = final.filter { it.cost >= 5 }
    var kind = "fast8"
    var rollLevel = 8
    val slow = Regex("""slow roll \(lvl (\d)\)""").find(style)
    val rerollCost = Regex("""(\d)-cost reroll""").find(style)
    when {
        slow != null -> { kind = "reroll"; rollLevel = slow.groupValues[1].toInt() }
        rerollCost != null -> { kind = "reroll"; rollLevel = rerollCost.groupValues[1].toInt() + 4 }
        style.contains("fast 9") -> { kind = "fast9"; rollLevel = 9 }
        threeStars.any { it.cost <= 2 } -> { kind = "reroll"; rollLevel = 6 }
        threeStars.any { it.cost == 3 } -> { kind = "reroll"; rollLevel = 7 }
        fiveCosts.size >= 3 -> { kind = "fast9"; rollLevel = 9 }
        style == "standard" -> { kind = "standard"; rollLevel = 7 }
    }

    fun earliest(unit: HexUnitPlacement): Int {
        var base = when {
            unit.cost <= 2 -> 4
            unit.cost == 3 -> 5
            unit.cost == 4 -> if (kind == "fast8" || kind == "fast9") 8 else 7
            unit.cost == 5 -> if (kind == "fast9") 9 else 8
            else -> 9
        }
        if (kind == "reroll" && unit.cost >= 4) base = maxOf(base, rollLevel + 1)
        return maxOf(base, unlockLevel(unit.unitName))
    }
    fun candidateOrder(level: Int): Comparator<HexUnitPlacement> =
        compareBy<HexUnitPlacement> { if (earliest(it) == level) 0 else 1 }
            .thenBy { if (it.stars >= 3) 0 else 1 }
            .thenBy { if (normKey(it.unitName) == normKey(comp.carryName)) 0 else 1 }
            .thenByDescending { it.items.size }
            .thenBy { it.cost }
            .thenBy { it.unitName }

    var early = comp.earlyUnits
        .filter { it.isNotBlank() && unlockLevel(it) <= 5 }
        .distinctBy(::normKey)
    if (early.isEmpty()) {
        // Fall back to the first guide stage's units, then cheapest final units.
        early = comp.levelGuideStages.firstOrNull()?.units
            ?.filter { it.isNotBlank() && unlockLevel(it) <= 5 }
            ?.distinctBy(::normKey)
            .orEmpty()
    }
    if (early.isEmpty()) {
        early = final.filter { unlockLevel(it.unitName) <= 5 }
            .sortedBy { it.cost }.take(4).map { it.unitName }
    }
    val temps = early.filter { normKey(it) !in finalKeys }.toMutableList()
    val holder = comp.earlyItemHolder
    val ups = comp.levelUpUnits
        .filter { it.isNotBlank() && normKey(it) !in finalKeys }
        .distinctBy(::normKey)
    val spike = when (kind) {
        "reroll" -> rollLevel
        "standard" -> 7
        else -> 8
    }

    // Catalogue pool for temporary trait-bridge units.
    val catalogPoolMap = LinkedHashMap<String, TftAssetIconResolver.CatalogChampionInfo>()
    champions
        .filter { it.environment == comp.environment && it.cost in 1..9 && it.traits.isNotEmpty() }
        .forEach { champ ->
            val key = normKey(champ.name)
            if (key.isNotEmpty() && !champ.name.contains("(") && !catalogPoolMap.containsKey(key)) {
                catalogPoolMap[key] = TftAssetIconResolver.CatalogChampionInfo(champ.name, champ.cost, champ.traits)
            }
        }
    TftAssetIconResolver.getCatalogChampions(comp.environment).forEach { champ ->
        val key = normKey(champ.name)
        if (key.isNotEmpty() && !champ.name.contains("(") && !catalogPoolMap.containsKey(key)) {
            catalogPoolMap[key] = champ
        }
    }
    val compTraitKeys = comp.traits
        .map { it.replace(Regex("""^\d+\s+"""), "").trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
        .filter { it.isNotEmpty() }.toSet()
    fun traitKeysOf(unitName: String): Set<String> =
        (catalogPoolMap[normKey(unitName)]?.traits
            ?: TftAssetIconResolver.getChampionTraits(unitName, comp.environment))
            .map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
            .filter { it.isNotEmpty() }.toSet()

    fun bridgeFor(level: Int, board: List<String>, removed: Set<String>): String? {
        val boardKeys = board.map(::normKey).toSet()
        val earlyKeys = early.map(::normKey).toSet()
        val removedKeys = removed.map(::normKey).toSet()
        val boardTraitKeys = board.flatMap { traitKeysOf(it) }.toSet()
        var best: TftAssetIconResolver.CatalogChampionInfo? = null
        var bestScore = Int.MIN_VALUE
        catalogPoolMap.values.forEach { champ ->
            val key = normKey(champ.name)
            if (key in finalKeys || key in boardKeys || key in removedKeys || key in earlyKeys) return@forEach
            if (champ.cost > (if (level <= 5) 2 else 3) || unlockLevel(champ.name) > level) return@forEach
            val tr = champ.traits
                .map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
                .filter { it.isNotEmpty() }.toSet()
            val score = 4 * tr.intersect(compTraitKeys).size +
                3 * tr.intersect(boardTraitKeys).size +
                (if (champ.cost == 3 && level >= 6) 2 else 0)
            val current = best
            if (current == null || score > bestScore ||
                (score == bestScore && (champ.cost > current.cost ||
                    (champ.cost == current.cost && champ.name < current.name)))
            ) {
                best = champ
                bestScore = score
            }
        }
        return best?.name
    }

    val stageTips = comp.levelGuideStages.map { it.actionTip }
    val timing = mapOf(
        4 to "Stage 2-1", 5 to "Stage 2-5", 6 to "Stage 3-2", 7 to "Stage 3-5",
        8 to "Stage 4-1 → 4-2", 9 to "Stage 5-1", 10 to "Late game"
    )
    val steps = mutableListOf<LevelProgressionStep>()
    var board = mutableListOf<String>()
    val removedTemps = mutableSetOf<String>()

    for (level in 4..10) {
        val prev = board.toList()
        if (level == 4) {
            board = early.filter { unlockLevel(it) <= 4 }.take(4).toMutableList()
            final.filter { earliest(it) <= 4 && normKey(it.unitName) !in board.map(::normKey).toSet() }
                .sortedWith(candidateOrder(4))
                .forEach { if (board.size < 4) board.add(it.unitName) }
            while (board.size < 4) {
                val bridge = bridgeFor(4, board, removedTemps) ?: break
                board.add(bridge)
                temps.add(bridge)
            }
        } else {
            val target = minOf(level, finalNames.size + ups.size, 10)
            val boardKeysNow = { board.map(::normKey).toSet() }
            var cand = final
                .filter { normKey(it.unitName) !in boardKeysNow() && earliest(it) <= level }
                .sortedWith(candidateOrder(level))
                .map { it.unitName }
            cand = cand.filter { unit ->
                if (board.size < target) { board.add(unit); false } else true
            }
            if (finalKeys.all { it in boardKeysNow() }) {
                ups.forEach { unit ->
                    if (board.size < target && normKey(unit) !in boardKeysNow() && unlockLevel(unit) <= level) {
                        board.add(unit)
                    }
                }
            }
            temps.forEach { unit ->
                if (board.size < target && normKey(unit) !in boardKeysNow() &&
                    unit !in removedTemps && unlockLevel(unit) <= level
                ) {
                    board.add(unit)
                }
            }
            while (board.size < target) {
                val bridge = bridgeFor(level, board, removedTemps) ?: break
                board.add(bridge)
                temps.add(bridge)
            }
            if (level >= spike) {
                cand.forEach { unit ->
                    val onBoardTemps = board.filter { it in temps }
                        .sortedWith(
                            compareBy<String> { if (it == holder) 1 else 0 }
                                .thenByDescending { temps.indexOf(it) }
                        )
                    if (onBoardTemps.isNotEmpty()) {
                        board.remove(onBoardTemps.first())
                        removedTemps.add(onBoardTemps.first())
                        board.add(unit)
                    }
                }
                if (finalKeys.all { it in boardKeysNow() }) {
                    ups.forEach { unit ->
                        if (board.size < target && normKey(unit) !in boardKeysNow() && unlockLevel(unit) <= level) {
                            board.add(unit)
                        }
                    }
                }
            }
        }
        val prevKeys = prev.map(::normKey).toSet()
        val boardKeys = board.map(::normKey).toSet()
        val keep = board.filter { normKey(it) in prevKeys }
        val add = board.filter { normKey(it) !in prevKeys }
        val remove = prev.filter { normKey(it) !in boardKeys }
        val isFinal = finalKeys.all { it in boardKeys }
        var tip = ""
        if (level == 4) tip = stageTips.getOrNull(0).orEmpty()
        else if (kind == "reroll" && level == rollLevel) tip = stageTips.getOrNull(1).orEmpty()
        else if (kind != "reroll" && level == 6) tip = stageTips.getOrNull(1).orEmpty()
        else if (kind != "reroll" && level == 8) tip = stageTips.getOrNull(2).orEmpty()
        if (isFinal && (level >= 9 || ups.isEmpty() || ups.all { normKey(it) in boardKeys })) {
            tip = stageTips.getOrNull(3)?.takeIf { it.isNotBlank() } ?: tip
        }
        if (tip.isBlank()) {
            tip = when {
                kind == "reroll" && level < rollLevel ->
                    "Level to $level and keep collecting your reroll targets — do not roll yet, build towards 50 gold."
                kind == "reroll" && level > rollLevel ->
                    "Only level to $level once your three-stars are done (or one copy away) — add ${add.joinToString(", ").ifBlank { "the next unit" }} and keep the core fielded."
                remove.isNotEmpty() ->
                    "Swap out ${remove.joinToString(", ")} for ${add.joinToString(", ")} and move any items across."
                add.isNotEmpty() ->
                    "Level to $level and add ${add.joinToString(", ")} — keep everything else fielded."
                else ->
                    "Level to $level, keep the board as it is and bench pairs for the next swap."
            }
        }
        val phase = when {
            level <= 5 -> "Early"
            kind == "reroll" && level == rollLevel -> "Reroll — stay and roll"
            kind == "reroll" && level > rollLevel -> "After three-stars"
            level == 8 && kind != "reroll" -> "Roll-down"
            isFinal -> "Cap board"
            else -> "Mid game"
        }
        steps.add(
            LevelProgressionStep(
                level = level,
                levelLabel = "Level $level • $phase",
                stageTiming = timing[level].orEmpty(),
                board = board.toList(),
                keep = keep,
                add = add,
                remove = remove,
                actionTip = tip
            )
        )
        if (isFinal && (ups.isEmpty() || ups.all { normKey(it) in boardKeys } || level >= 9)) break
    }
    return steps
}

/**
 * Displays a clear, actionable Leveling & Transition Guide (what to play at each level and
 * when to transition / roll), replacing the old hex board in both the App and Live Overlay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompLevelTransitionGuideSection(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList(),
    onChampionClick: ((String, Int) -> Unit)? = null,
    compact: Boolean = false,
    lockedUnits: Set<String> = emptySet(),
    onLockedUnitClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outline
    val hextech = LocalHextechColors.current
    val catalogRev = TftAssetIconResolver.catalogRevision
    val steps = remember(
        comp.id,
        comp.levelGuideStages,
        comp.earlyUnits,
        comp.levelUpUnits,
        comp.playstyle,
        comp.coreUnits,
        comp.hexPlacements,
        comp.carryName,
        comp.traits,
        comp.environment,
        champions,
        catalogRev
    ) {
        resolveCompLevelProgression(comp = comp, champions = champions)
    }
    val champCostLookup = remember(champions, comp.environment) {
        champions
            .filter { it.environment == comp.environment && it.cost > 0 }
            .associateBy(
                keySelector = { formatChampionDisplayName(it.name).lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") },
                valueTransform = { it.cost }
            )
    }
    // Legacy cached comps packed stats/tips into notes+guide; that raw
    // dump duplicated the clean sections, so never render it.
    val cleanSiteGuide = remember(comp.levelingGuide) {
        sanitizeExternalSourceMentions(comp.levelingGuide).trim()
            .takeUnless { it.contains("Stage 2:") || it.contains("Early board:") }.orEmpty()
    }
    val cleanSiteNotes = remember(comp.notes) {
        sanitizeExternalSourceMentions(comp.notes).trim()
            .takeUnless { it.contains("Early board:") || it.contains("Carousel priority:") || it.startsWith("Avg ") }.orEmpty()
    }
    val showSiteGuideBanner = cleanSiteGuide.isNotBlank() &&
        !cleanSiteGuide.equals("${comp.playstyle} • ${comp.setName} (${comp.patchTag})", ignoreCase = true)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("level_transition_guide_${comp.id}"),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Levelling guide — keep / add / remove each level",
                style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                color = secondary,
                fontWeight = FontWeight.Bold
            )
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, primary.copy(alpha = 0.65f))
            ) {
                Text(
                    text = comp.playstyle,
                    style = MaterialTheme.typography.labelSmall,
                    color = primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
            steps.forEachIndexed { idx, step ->
                val stepAccent = when {
                    idx == 0 -> secondary
                    idx == steps.lastIndex -> primary
                    else -> MaterialTheme.colorScheme.tertiary
                }
                Surface(
                    shape = RoundedCornerShape(if (compact) 10.dp else 12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                    border = BorderStroke(1.dp, outline.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("level_guide_stage_${comp.id}_$idx")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(if (compact) 8.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = step.levelLabel,
                                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = stepAccent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "${step.stageTiming} · Board ${step.board.size}/${step.level}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = stepAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        @Composable
                        fun unitRow(label: String, units: List<String>, sign: String, accent: Color) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = label,
                                    fontSize = if (compact) 10.sp else 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = accent,
                                    modifier = Modifier
                                        .width(if (compact) 46.dp else 52.dp)
                                        .padding(top = if (compact) 8.dp else 10.dp)
                                )
                                if (units.isEmpty()) {
                                    Text(
                                        text = "—",
                                        fontSize = if (compact) 11.sp else 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = if (compact) 8.dp else 10.dp)
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        units.forEach { unitName ->
                                            val normU = formatChampionDisplayName(unitName)
                                                .lowercase(Locale.US)
                                                .replace(Regex("[^a-z0-9]"), "")
                                            val cost = champCostLookup[normU]
                                                ?: resolveCompUnitCost(unitName, comp)
                                            Surface(
                                                shape = RoundedCornerShape(9.dp),
                                                color = accent.copy(alpha = 0.10f),
                                                border = BorderStroke(1.dp, accent.copy(alpha = 0.65f))
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = sign,
                                                        fontSize = if (compact) 11.sp else 12.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = accent
                                                    )
                                                    TftChampionTile(
                                                        name = unitName,
                                                        cost = cost,
                                                        isCarry = unitName.equals(comp.carryName, ignoreCase = true),
                                                        size = if (compact) 24.dp else 28.dp,
                                                        labelFontSize = if (compact) 8.5.sp else 9.5.sp,
                                                        environment = comp.environment,
                                                        locked = unitName in lockedUnits,
                                                        onClick = if (unitName in lockedUnits && onLockedUnitClick != null) {
                                                            { onLockedUnitClick(unitName) }
                                                        } else {
                                                            onChampionClick?.let { cb -> { cb(unitName, cost) } }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        unitRow("KEEP", step.keep, "✓", MaterialTheme.colorScheme.onSurfaceVariant)
                        unitRow("ADD", step.add, "+", hextech.buff)
                        unitRow("REMOVE", step.remove, "−", hextech.nerf)

                        if (step.actionTip.isNotBlank()) {
                            Text(
                                text = step.actionTip,
                                style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = if (compact) 11.sp else 13.sp,
                                lineHeight = if (compact) 15.sp else 18.sp
                            )
                        }
                    }
                }
            }
        }

        if (showSiteGuideBanner || cleanSiteNotes.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, outline.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(if (compact) 8.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (showSiteGuideBanner) {
                        Text(
                            text = cleanSiteGuide,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = if (compact) 10.5.sp else 12.sp
                        )
                    }
                    if (cleanSiteNotes.isNotBlank()) {
                        Text(
                            text = cleanSiteNotes,
                            style = MaterialTheme.typography.labelSmall,
                            color = secondary,
                            fontSize = if (compact) 10.sp else 11.5.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Displays ALL champions in a clicked composition under the sub-header
 * "Full Board Roster & Unit Items":
 * - Every champion in the composition is displayed as a champion tile, with website composition
 *   item icons tucked directly UNDER the champion's icon ONLY for the composition's carries.
 * - Below the board roster, ONLY the composition's carries show their itemized build details
 *   (Comp Items + side-by-side "Other Items"). Non-carry champions show zero items.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompFullBoardRosterSection(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList(),
    allComps: List<MetaComp> = emptyList(),
    onChampionClick: ((String, Int) -> Unit)? = null,
    compact: Boolean = false,
    lockedUnits: Set<String> = emptySet(),
    onLockedUnitClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outline
    val rosterUnits = remember(comp.id, comp.coreUnits, comp.hexPlacements, comp.carryName, comp.environment, champions, allComps) {
        resolveFullBoardRosterUnits(comp = comp, champions = champions, allComps = allComps)
    }
    if (rosterUnits.isEmpty()) return

    val carryUnitsWithItems = remember(rosterUnits) {
        rosterUnits.filter { it.items.isNotEmpty() || it.otherItems.isNotEmpty() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("full_board_roster_section_${comp.id}"),
        verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Full Board Roster & Unit Items (${rosterUnits.size} Units)",
                style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                color = primary,
                fontWeight = FontWeight.Bold
            )
            if (onChampionClick != null) {
                Text(
                    text = "Carry items under champion icon • Other Items on the side • Tap unit for details",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1. Carry Item Builds + side-by-side "Other Items" at the top (ONLY shown for the composition's carries)
        if (carryUnitsWithItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp)) {
                Text(
                    text = "Carry Items & Other Items",
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = secondary,
                    fontWeight = FontWeight.Bold
                )
                carryUnitsWithItems.forEach { unit ->
                    val slug = unit.unitName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_")
                    val hasCompItems = unit.items.isNotEmpty()
                    val hasOtherItems = unit.otherItems.isNotEmpty()
                    Surface(
                        onClick = {
                            if (unit.unitName in lockedUnits && onLockedUnitClick != null) {
                                onLockedUnitClick(unit.unitName)
                            } else {
                                onChampionClick?.invoke(unit.unitName, unit.cost)
                            }
                        },
                        enabled = onChampionClick != null || onLockedUnitClick != null,
                        shape = RoundedCornerShape(if (compact) 10.dp else 12.dp),
                        color = primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, primary.copy(alpha = 0.72f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = if (compact) 52.dp else 60.dp)
                            .testTag("roster_unit_row_$slug")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (compact) 8.dp else 10.dp,
                                    vertical = if (compact) 7.dp else 9.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
                        ) {
                            // Carry Champion Icon with its Comp Items tucked directly underneath
                            TftChampionTile(
                                name = unit.unitName,
                                cost = unit.cost,
                                isCarry = true,
                                stars = unit.stars,
                                size = if (compact) 34.dp else 40.dp,
                                labelFontSize = if (compact) 9.5.sp else 10.5.sp,
                                environment = comp.environment,
                                equippedItems = unit.items,
                                itemIconSize = if (compact) 12.dp else 14.dp,
                                locked = unit.unitName in lockedUnits
                            )

                            // Comp Items + side-by-side "Other Items" strictly for this carry
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                if (hasCompItems) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Comp Items",
                                            fontSize = if (compact) 9.sp else 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primary,
                                            maxLines = 1
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            unit.items.forEach { itemName ->
                                                TftItemChip(
                                                    itemName = itemName,
                                                    compact = true,
                                                    environment = comp.environment
                                                )
                                            }
                                        }
                                    }
                                }

                                if (hasOtherItems) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = secondary.copy(alpha = 0.08f),
                                        border = BorderStroke(1.dp, secondary.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("roster_other_items_$slug")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(
                                                horizontal = if (compact) 5.dp else 7.dp,
                                                vertical = if (compact) 4.dp else 5.dp
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = "Other Items",
                                                fontSize = if (compact) 9.sp else 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = secondary,
                                                maxLines = 1
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                unit.otherItems.forEach { altItem ->
                                                    TftItemChip(
                                                        itemName = altItem,
                                                        compact = true,
                                                        environment = comp.environment
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Full Board Champions grid: ONLY carries show their composition items right under their champion icon
        Surface(
            shape = RoundedCornerShape(if (compact) 10.dp else 12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, outline.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("full_board_champions_grid_${comp.id}")
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 8.dp else 10.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)
            ) {
                rosterUnits.forEach { unit ->
                    val slug = unit.unitName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_")
                    TftChampionTile(
                        name = unit.unitName,
                        cost = unit.cost,
                        isCarry = unit.isCarry || unit.items.isNotEmpty(),
                        stars = unit.stars,
                        size = if (compact) 34.dp else 42.dp,
                        labelFontSize = if (compact) 9.5.sp else 11.sp,
                        environment = comp.environment,
                        equippedItems = unit.items,
                        itemIconSize = if (compact) 12.dp else 14.dp,
                        locked = unit.unitName in lockedUnits,
                        onClick = if (unit.unitName in lockedUnits && onLockedUnitClick != null) {
                            { onLockedUnitClick(unit.unitName) }
                        } else {
                            onChampionClick?.let { cb -> { cb(unit.unitName, unit.cost) } }
                        },
                        modifier = Modifier.testTag("roster_champ_tile_$slug")
                    )
                }
            }
        }
    }
}

@Composable
fun HextechEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    HextechPanelCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (action != null) {
                Spacer(Modifier.height(16.dp))
                action()
            }
        }
    }
}

@Composable
fun MadeByAttributionBadge(
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val hextech = LocalHextechColors.current
    Surface(
        shape = RoundedCornerShape(if (compact) 8.dp else 12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (compact) 0.55f else 0.72f),
        border = BorderStroke(1.dp, hextech.goldBorder.copy(alpha = 0.65f)),
        modifier = modifier.testTag("made_by_credits_badge")
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 5.dp else 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 6.dp else 7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
            Text(
                text = stringResource(R.string.made_by_credits),
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
