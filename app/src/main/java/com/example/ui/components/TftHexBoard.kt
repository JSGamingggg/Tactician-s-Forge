package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.example.data.model.ChampionTierEntry
import com.example.data.model.HexUnitPlacement
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import java.util.Locale

private const val TFT_HEX_ROWS = 4
private const val TFT_HEX_COLS = 7

/** Pointy-top hexagon matching the Teamfight Tactics arena tile geometry. */
private val PointyHexShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w * 0.5f, 0f)
    lineTo(w, h * 0.25f)
    lineTo(w, h * 0.75f)
    lineTo(w * 0.5f, h)
    lineTo(0f, h * 0.75f)
    lineTo(0f, h * 0.25f)
    close()
}

/**
 * Normalizes a composition's unit placements onto unique valid (row 0..3, col 0..6) hexes
 * while excluding non-champion props/summons and filling in any coreUnits missing coordinates.
 */
internal fun normalizeBoardPlacements(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList()
): List<HexUnitPlacement> {
    val used = HashSet<Pair<Int, Int>>()
    val out = mutableListOf<HexUnitPlacement>()
    val seenUnitKeys = HashSet<String>()

    fun normKey(name: String): String =
        formatChampionDisplayName(name).lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    fun nextFreeHex(preferBackline: Boolean): Pair<Int, Int> {
        val rowOrder = if (preferBackline) listOf(3, 2, 1, 0) else listOf(0, 1, 2, 3)
        val colOrder = if (preferBackline) listOf(0, 6, 1, 5, 2, 4, 3) else listOf(3, 2, 4, 1, 5, 0, 6)
        for (r in rowOrder) {
            for (c in colOrder) {
                if (used.add(r to c)) return r to c
            }
        }
        return 0 to 0
    }

    val champCostMap = champions
        .filter { it.environment == comp.environment && it.cost > 0 }
        .associate { normKey(it.name) to it.cost }

    comp.hexPlacements.forEach { raw ->
        if (TftAssetIconResolver.isKnownNonChampionAsset(raw.unitName, comp.environment)) return@forEach
        val cleanName = formatChampionDisplayName(raw.unitName).ifBlank { raw.unitName }
        val key = normKey(cleanName)
        if (key.isBlank() || !seenUnitKeys.add(key)) return@forEach
        val r = raw.row.coerceIn(0, TFT_HEX_ROWS - 1)
        val c = raw.col.coerceIn(0, TFT_HEX_COLS - 1)
        val (finalR, finalC) = if (used.add(r to c)) r to c else nextFreeHex(raw.isCarry || raw.row >= 2)
        val cost = raw.cost.takeIf { it in 1..9 }
            ?: champCostMap[key]
            ?: TftAssetIconResolver.getChampionCost(cleanName, comp.environment)
            ?: 3
        out.add(
            raw.copy(
                unitName = cleanName,
                row = finalR,
                col = finalC,
                cost = cost,
                isCarry = raw.isCarry || cleanName.equals(comp.carryName, ignoreCase = true)
            )
        )
    }

    comp.coreUnits.forEach { rawName ->
        if (TftAssetIconResolver.isKnownNonChampionAsset(rawName, comp.environment)) return@forEach
        val cleanName = formatChampionDisplayName(rawName).ifBlank { rawName }
        val key = normKey(cleanName)
        if (key.isBlank() || !seenUnitKeys.add(key)) return@forEach
        val cost = champCostMap[key] ?: TftAssetIconResolver.getChampionCost(cleanName, comp.environment) ?: 3
        val isCarry = cleanName.equals(comp.carryName, ignoreCase = true)
        val (r, c) = nextFreeHex(preferBackline = isCarry || cost >= 4)
        out.add(
            HexUnitPlacement(
                unitName = cleanName,
                row = r,
                col = c,
                cost = cost,
                isCarry = isCarry,
                stars = 2
            )
        )
    }

    return out
}

/** Horizontally mirrors every unit across the 7-column TFT board (col -> 6 - col). */
internal fun mirrorHexPlacements(placements: List<HexUnitPlacement>): List<HexUnitPlacement> =
    placements.map { p -> p.copy(col = (TFT_HEX_COLS - 1 - p.col).coerceIn(0, TFT_HEX_COLS - 1)) }

/**
 * Moves the unit at [fromCoord] to [toCoord], or swaps the two units if [toCoord] is already occupied.
 */
internal fun moveOrSwapHexUnit(
    placements: List<HexUnitPlacement>,
    fromCoord: Pair<Int, Int>,
    toCoord: Pair<Int, Int>
): List<HexUnitPlacement> {
    if (fromCoord == toCoord) return placements
    val fromUnit = placements.firstOrNull { it.row == fromCoord.first && it.col == fromCoord.second } ?: return placements
    val targetUnit = placements.firstOrNull { it.row == toCoord.first && it.col == toCoord.second }
    return placements.map { unit ->
        when {
            unit === fromUnit -> unit.copy(
                row = toCoord.first.coerceIn(0, TFT_HEX_ROWS - 1),
                col = toCoord.second.coerceIn(0, TFT_HEX_COLS - 1)
            )
            targetUnit != null && unit === targetUnit -> unit.copy(
                row = fromCoord.first.coerceIn(0, TFT_HEX_ROWS - 1),
                col = fromCoord.second.coerceIn(0, TFT_HEX_COLS - 1)
            )
            else -> unit
        }
    }
}

/**
 * Working, interactive 4x7 staggered TFT Hex Board for both the main app and the floating overlay.
 *
 * Features:
 * - True staggered 4-row x 7-column pointy-top hexagonal TFT arena grid.
 * - Cost-colored glowing borders, star level badges, carry halo, and equipped BIS item icons.
 * - Interactive tap-to-select & tap-to-move/swap positioning, Mirror Board (flip left/right),
 *   Reset positioning, and direct champion inspection.
 */
@Composable
fun TftInteractiveHexBoard(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList(),
    onChampionClick: ((String, Int) -> Unit)? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outline
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val defaultPlacements = remember(comp.id, comp.hexPlacements, comp.coreUnits, comp.carryName, champions) {
        normalizeBoardPlacements(comp = comp, champions = champions)
    }
    var boardPlacements by remember(comp.id) { mutableStateOf(defaultPlacements) }
    var isCustomized by remember(comp.id) { mutableStateOf(false) }
    var selectedCoord by remember(comp.id) { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(defaultPlacements) {
        if (!isCustomized) {
            boardPlacements = defaultPlacements
        }
    }

    val unitByCoord = remember(boardPlacements) {
        boardPlacements.associateBy { it.row to it.col }
    }
    val selectedUnit = selectedCoord?.let { unitByCoord[it] }

    Surface(
        shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
        color = surfaceVariant.copy(alpha = if (compact) 0.52f else 0.45f),
        border = BorderStroke(1.dp, outline.copy(alpha = 0.75f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("tft_hex_board_${comp.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            // Header row: Title + Mirror & Reset controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hex Board Positioning",
                        style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                        color = primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (selectedUnit != null) {
                            "Tap any hex to move/swap ${selectedUnit.unitName}"
                        } else {
                            "Frontline (top) → Backline (bottom) • Tap unit to move"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = if (compact) 9.sp else 10.sp,
                        color = if (selectedUnit != null) secondary else onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            boardPlacements = mirrorHexPlacements(boardPlacements)
                            selectedCoord = selectedCoord?.let { (r, c) -> r to (TFT_HEX_COLS - 1 - c) }
                            isCustomized = true
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = secondary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, secondary.copy(alpha = 0.65f)),
                        modifier = Modifier.testTag("hex_board_mirror_${comp.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = "Mirror hex board horizontally",
                                tint = secondary,
                                modifier = Modifier.size(if (compact) 13.dp else 15.dp)
                            )
                            Text(
                                text = "Mirror",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = if (compact) 9.sp else 11.sp,
                                color = secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isCustomized) {
                        Surface(
                            onClick = {
                                boardPlacements = defaultPlacements
                                selectedCoord = null
                                isCustomized = false
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = primary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, primary.copy(alpha = 0.65f)),
                            modifier = Modifier.testTag("hex_board_reset_${comp.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Reset hex board to default positioning",
                                    tint = primary,
                                    modifier = Modifier.size(if (compact) 13.dp else 15.dp)
                                )
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = if (compact) 9.sp else 11.sp,
                                    color = primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Responsive 4x7 staggered hexagonal TFT board
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF0A1424).copy(alpha = 0.9f),
                                Color(0xFF0D1B2E).copy(alpha = 0.95f)
                            )
                        ),
                        RoundedCornerShape(10.dp)
                    )
                    .border(1.dp, outline.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 6.dp else 10.dp)
            ) {
                val gapDp = if (compact) 2.5.dp else 4.dp
                // 7 columns + 0.5 column stagger on odd rows = 7.5 hex widths + 7 gaps
                val rawHexW = (maxWidth - gapDp * 7) / 7.5f
                val hexW = rawHexW.coerceIn(if (compact) 26.dp else 32.dp, if (compact) 48.dp else 56.dp)
                val hexH = hexW * 1.12f
                val rowStepY = hexH * 0.80f
                val totalBoardW = hexW * 7.5f + gapDp * 7
                val totalBoardH = hexH + rowStepY * (TFT_HEX_ROWS - 1) + if (compact) 8.dp else 12.dp

                Box(
                    modifier = Modifier
                        .width(totalBoardW)
                        .height(totalBoardH)
                        .align(Alignment.Center)
                ) {
                    for (row in 0 until TFT_HEX_ROWS) {
                        val staggerX = if (row % 2 == 1) (hexW + gapDp) * 0.5f else 0.dp
                        val offsetY = rowStepY * row
                        for (col in 0 until TFT_HEX_COLS) {
                            val coord = row to col
                            val unit = unitByCoord[coord]
                            val isSelected = selectedCoord == coord
                            val offsetX = staggerX + (hexW + gapDp) * col

                            TftHexCell(
                                row = row,
                                col = col,
                                unit = unit,
                                environment = comp.environment,
                                isSelected = isSelected,
                                hasSelectionActive = selectedCoord != null,
                                hexWidth = hexW,
                                hexHeight = hexH,
                                compact = compact,
                                onClick = {
                                    val active = selectedCoord
                                    if (active == null) {
                                        if (unit != null) {
                                            selectedCoord = coord
                                        }
                                    } else if (active == coord) {
                                        // Second tap on same unit deselects
                                        selectedCoord = null
                                    } else {
                                        boardPlacements = moveOrSwapHexUnit(boardPlacements, active, coord)
                                        selectedCoord = null
                                        isCustomized = true
                                    }
                                },
                                modifier = Modifier
                                    .offset(x = offsetX, y = offsetY)
                                    .testTag("hex_cell_${row}_$col")
                            )
                        }
                    }
                }
            }

            // Interactive action bar for the currently selected unit
            if (selectedUnit != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = secondary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, secondary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hex_board_selected_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${selectedUnit.unitName} • ${selectedUnit.cost}g • Row ${selectedUnit.row + 1}, Col ${selectedUnit.col + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selectedUnit.items.isNotEmpty()) {
                                Text(
                                    text = "Items: ${selectedUnit.items.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (onChampionClick != null) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                onClick = {
                                    onChampionClick(selectedUnit.unitName, selectedUnit.cost)
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = primary.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, primary.copy(alpha = 0.75f)),
                                modifier = Modifier.testTag("hex_board_inspect_unit")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = "Inspect ${selectedUnit.unitName}",
                                        tint = primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Inspect",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = primary,
                                        fontWeight = FontWeight.Bold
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

@Composable
private fun TftHexCell(
    row: Int,
    col: Int,
    unit: HexUnitPlacement?,
    environment: TftEnvironment,
    isSelected: Boolean,
    hasSelectionActive: Boolean,
    hexWidth: Dp,
    hexHeight: Dp,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val catalogRev = TftAssetIconResolver.catalogRevision
    val borderColor = when {
        isSelected -> Color(0xFF00E5FF)
        unit != null && unit.isCarry -> Color(0xFFFFD166)
        unit != null -> championCostColor(unit.cost)
        hasSelectionActive -> Color(0xFF38BDF8).copy(alpha = 0.45f)
        row == 0 -> Color(0xFF2D4363)
        else -> Color(0xFF1F314B)
    }
    val fillColor = when {
        isSelected -> Color(0xFF0E3A4D)
        unit != null -> Color(0xFF132238)
        hasSelectionActive -> Color(0xFF13283F).copy(alpha = 0.85f)
        row == 0 -> Color(0xFF132238).copy(alpha = 0.72f)
        else -> Color(0xFF0F1B2D).copy(alpha = 0.72f)
    }
    val strokePx = with(density) {
        when {
            isSelected -> 2.4.dp.toPx()
            unit != null -> (if (unit.isCarry) 2.2.dp else 1.7.dp).toPx()
            else -> 1.dp.toPx()
        }
    }

    val cellDescription = if (unit != null) {
        "${unit.unitName} at row ${row + 1} column ${col + 1}"
    } else {
        "Empty hex at row ${row + 1} column ${col + 1}"
    }

    Box(
        modifier = modifier
            .width(hexWidth)
            .height(hexHeight + if (compact) 9.dp else 12.dp)
            .semantics { contentDescription = cellDescription },
        contentAlignment = Alignment.TopCenter
    ) {
        // Pointy-top hex tile
        Box(
            modifier = Modifier
                .size(width = hexWidth, height = hexHeight)
                .clip(PointyHexShape)
                .background(fillColor)
                .drawWithCache {
                    val path = Path().apply {
                        moveTo(size.width * 0.5f, 0f)
                        lineTo(size.width, size.height * 0.25f)
                        lineTo(size.width, size.height * 0.75f)
                        lineTo(size.width * 0.5f, size.height)
                        lineTo(0f, size.height * 0.75f)
                        lineTo(0f, size.height * 0.25f)
                        close()
                    }
                    onDrawWithContent {
                        drawContent()
                        drawPath(path = path, color = borderColor, style = Stroke(width = strokePx))
                    }
                }
                .clickable(
                    enabled = unit != null || hasSelectionActive,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            if (unit != null) {
                val urls = remember(unit.unitName, environment, catalogRev) {
                    val square = TftAssetIconResolver.resolveSquareChampionPortraitUrl(unit.unitName, environment)
                    val fallbacks = TftAssetIconResolver.resolveChampionIconFallbackUrls(unit.unitName, environment)
                    (listOfNotNull(square) + fallbacks).distinct()
                }
                var urlIndex by remember(urls) { mutableIntStateOf(0) }
                val activeUrl = urls.getOrNull(urlIndex)

                if (activeUrl != null) {
                    val request = remember(activeUrl, context) {
                        ImageRequest.Builder(context)
                            .data(activeUrl)
                            .scale(Scale.FILL)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = unit.unitName,
                        contentScale = ContentScale.Crop,
                        onError = { if (urlIndex + 1 < urls.size) urlIndex++ },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = championMonogram(unit.unitName),
                        fontSize = if (compact) 9.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                // Star badge at top apex
                if (unit.stars >= 2) {
                    val starColor = if (unit.stars >= 3) Color(0xFFFFD166) else Color(0xFFE2E8F0)
                    Text(
                        text = if (unit.stars >= 3) "★★★" else "★★",
                        fontSize = if (compact) 6.5.sp else 7.5.sp,
                        lineHeight = if (compact) 7.sp else 8.sp,
                        color = starColor,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = if (compact) 2.dp else 3.dp)
                            .background(Color(0xAA070E1A), RoundedCornerShape(4.dp))
                            .padding(horizontal = 3.dp)
                    )
                }

                // Equipped mini item icons along bottom edge of hex
                if (unit.items.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (compact) 3.dp else 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconDp = if (compact) 10.dp else 12.dp
                        unit.items.take(3).forEach { itemName ->
                            TftItemIcon(
                                itemName = itemName,
                                size = iconDp,
                                environment = environment
                            )
                        }
                    }
                }
            }
        }

        // Compact champion name label right below the hex
        if (unit != null) {
            Text(
                text = unit.unitName,
                fontSize = if (compact) 7.5.sp else 8.5.sp,
                lineHeight = if (compact) 8.5.sp else 9.5.sp,
                color = if (unit.isCarry) Color(0xFFFFD166) else Color(0xFFE2E8F0),
                fontWeight = if (unit.isCarry || isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            )
        }
    }
}
