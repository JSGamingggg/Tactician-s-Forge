package com.example.ui.components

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WorkspacePremium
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

internal data class HexBoardLayoutMetrics(
    val hexWidthDp: Float,
    val hexHeightDp: Float,
    val gapDp: Float,
    val sideMarginDp: Float,
    val rowStepYDp: Float,
    val itemIconSizeDp: Float,
    val itemTrayWidthDp: Float,
    val overlayWidthDp: Float,
    val badgeClearanceDp: Float,
    val namePillHeightDp: Float,
    val totalBoardWidthDp: Float,
    val totalBoardHeightDp: Float
)

/**
 * Computes responsive staggered 4x7 hex board dimensions with dedicated vertical clearance
 * so foreground unclipped item trays and high-contrast champion name pills never overlap
 * lower hex rows or get chopped by the pointy-top hexagon edges.
 */
internal fun computeHexBoardLayoutMetrics(
    maxWidthDp: Float,
    compact: Boolean
): HexBoardLayoutMetrics {
    val gapDp = if (compact) 2.5f else 4f
    val sideMarginDp = if (compact) 5f else 7f
    val usableWidth = (maxWidthDp - sideMarginDp * 2f - gapDp * 7f).coerceAtLeast(180f)
    val hexWidthDp = (usableWidth / 7.5f).coerceIn(
        if (compact) 28f else 36f,
        if (compact) 50f else 60f
    )
    val hexHeightDp = hexWidthDp * 1.05f
    // Items sit in their own tray row BELOW the portrait (never straddling
    // it — at overlay size the old straddle covered faces, 11 Dec 2026).
    // Icon size is derived FROM the hex width so a full 3-item tray
    // (3 icons + 2x1dp spacing + 2x1dp padding = 3*icon + 4) is always
    // 2dp narrower than the hex itself: adjacent trays can never merge
    // into one row (Ashe + Lulu, 12 Dec 2026) and keep a visible gap of
    // gapDp + 2dp between them.
    val itemIconSizeDp = ((hexWidthDp - 6f) / 3f).coerceIn(
        7f,
        if (compact) 11.5f else 13f
    )
    val itemTrayWidthDp = itemIconSizeDp * 3f + 4f
    val overlayWidthDp = hexWidthDp + if (compact) 3f else 4f
    val namePillHeightDp = if (compact) 12.5f else 13.5f
    // Row clearance = 1dp gap + tray (icon + 2dp padding) + 2dp gap +
    // name pill + 2dp before the next row's portrait.
    val badgeClearanceDp = itemIconSizeDp + namePillHeightDp + 7f
    val rowStepYDp = hexHeightDp + badgeClearanceDp
    val totalBoardWidthDp = sideMarginDp * 2f + hexWidthDp * 7.5f + gapDp * 7f
    val totalBoardHeightDp = hexHeightDp + rowStepYDp * (TFT_HEX_ROWS - 1) + badgeClearanceDp
    return HexBoardLayoutMetrics(
        hexWidthDp = hexWidthDp,
        hexHeightDp = hexHeightDp,
        gapDp = gapDp,
        sideMarginDp = sideMarginDp,
        rowStepYDp = rowStepYDp,
        itemIconSizeDp = itemIconSizeDp,
        itemTrayWidthDp = itemTrayWidthDp,
        overlayWidthDp = overlayWidthDp,
        badgeClearanceDp = badgeClearanceDp,
        namePillHeightDp = namePillHeightDp,
        totalBoardWidthDp = totalBoardWidthDp,
        totalBoardHeightDp = totalBoardHeightDp
    )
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
 * - Two-pass rendering: base hex tiles & portraits first, then unclipped foreground item trays
 *   and high-contrast champion name pills on top so names and items are always crisp and legible.
 * - Interactive tap-to-select & tap-to-move/swap positioning, Mirror Board (flip left/right),
 *   Reset positioning, selected-unit visual item bar, and direct champion inspection.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TftInteractiveHexBoard(
    comp: MetaComp,
    champions: List<ChampionTierEntry> = emptyList(),
    onChampionClick: ((String, Int) -> Unit)? = null,
    compact: Boolean = false,
    squareCells: Boolean = false,
    lockedUnits: Set<String> = emptySet(),
    onLockedUnitTap: ((HexUnitPlacement) -> Unit)? = null,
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

    fun handleCellTap(coord: Pair<Int, Int>, unit: HexUnitPlacement?) {
        // Tapping a locked champion (with nothing selected) shows how
        // to unlock it instead of selecting it for a move — Jordon,
        // 22 Dec. With a unit already selected, a locked unit is a
        // normal move/swap target.
        if (unit != null && selectedCoord == null && onLockedUnitTap != null &&
            unit.unitName in lockedUnits
        ) {
            onLockedUnitTap(unit)
            return
        }
        val active = selectedCoord
        if (active == null) {
            if (unit != null) {
                selectedCoord = coord
            }
        } else if (active == coord) {
            selectedCoord = null
        } else {
            boardPlacements = moveOrSwapHexUnit(boardPlacements, active, coord)
            selectedCoord = null
            isCustomized = true
        }
    }

    Surface(
        shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
        // Square mode: the grid carries its own panel (like the
        // website's .board), so the wrapper goes transparent and
        // borderless instead of double-panelling it.
        color = if (squareCells) Color.Transparent else surfaceVariant.copy(alpha = if (compact) 0.52f else 0.45f),
        border = if (squareCells) null else BorderStroke(1.dp, outline.copy(alpha = 0.75f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("tft_hex_board_${comp.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (squareCells) 0.dp else if (compact) 8.dp else 12.dp,
                    vertical = if (compact) 8.dp else 10.dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            // Header row: Title + Mirror & Reset controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    // Parity pass 2: the website board panel has no
                    // inner "Hex Board Positioning" title — the section
                    // head above the panel already names it. Only the
                    // live move/swap hint shows here, and only while a
                    // unit is selected (functional state, not chrome).
                    if (selectedUnit != null) {
                        Text(
                            text = "Tap any hex to move/swap ${selectedUnit.unitName}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = if (compact) 9.sp else 10.sp,
                            color = secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Square mode (comp page, website parity): no Mirror
                    // button inside the panel — the website's Mirror is
                    // the variant pill row above the board, which the
                    // comp page already has. Reset stays (native-only:
                    // it undoes tap-to-move edits; the website board is
                    // static so it has no equivalent).
                    if (!squareCells) {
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

            if (squareCells) {
                // Website board geometry (comp page): straight 4x7
                // grid of square rounded cells — no stagger — with
                // portrait / item tray / name stacked inside each
                // cell, exactly like the site's .board.comp-board.
                SquareBoardGrid(
                    comp = comp,
                    unitByCoord = unitByCoord,
                    selectedCoord = selectedCoord,
                    lockedUnits = lockedUnits,
                    onCellTap = { coord, unit -> handleCellTap(coord, unit) }
                )
            } else {
            // Responsive 4x7 staggered hexagonal TFT board with two-pass rendering
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF101830).copy(alpha = 0.97f),
                                Color(0xFF0B1120).copy(alpha = 0.97f)
                            )
                        ),
                        RoundedCornerShape(10.dp)
                    )
                    .border(1.dp, outline.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 6.dp else 10.dp)
            ) {
                val metrics = remember(maxWidth, compact) {
                    computeHexBoardLayoutMetrics(maxWidthDp = maxWidth.value, compact = compact)
                }
                val hexW = metrics.hexWidthDp.dp
                val hexH = metrics.hexHeightDp.dp
                val gapDp = metrics.gapDp.dp
                val sideMargin = metrics.sideMarginDp.dp
                val rowStepY = metrics.rowStepYDp.dp
                val itemIconSize = metrics.itemIconSizeDp.dp
                val totalBoardW = metrics.totalBoardWidthDp.dp
                val totalBoardH = metrics.totalBoardHeightDp.dp

                Box(
                    modifier = Modifier
                        .width(totalBoardW)
                        .height(totalBoardH)
                        .align(Alignment.Center)
                ) {
                    // PASS 1: Draw all 4x7 hex tiles (empty tiles + champion portraits + cost borders + star badges)
                    for (row in 0 until TFT_HEX_ROWS) {
                        val staggerX = if (row % 2 == 1) (hexW + gapDp) * 0.5f else 0.dp
                        val offsetY = rowStepY * row
                        for (col in 0 until TFT_HEX_COLS) {
                            val coord = row to col
                            val unit = unitByCoord[coord]
                            val isSelected = selectedCoord == coord
                            val offsetX = sideMargin + staggerX + (hexW + gapDp) * col

                            TftHexTileCell(
                                row = row,
                                col = col,
                                unit = unit,
                                environment = comp.environment,
                                isSelected = isSelected,
                                hasSelectionActive = selectedCoord != null,
                                hexWidth = hexW,
                                hexHeight = hexH,
                                compact = compact,
                                onClick = { handleCellTap(coord, unit) },
                                modifier = Modifier
                                    .offset(x = offsetX, y = offsetY)
                                    .testTag("hex_cell_${row}_$col")
                            )
                        }
                    }

                    // PASS 2: Draw unclipped item trays and high-contrast name pills STRICTLY ABOVE all hex tiles
                    for (row in 0 until TFT_HEX_ROWS) {
                        val staggerX = if (row % 2 == 1) (hexW + gapDp) * 0.5f else 0.dp
                        val offsetY = rowStepY * row
                        for (col in 0 until TFT_HEX_COLS) {
                            val coord = row to col
                            val unit = unitByCoord[coord] ?: continue
                            val isSelected = selectedCoord == coord
                            val offsetX = sideMargin + staggerX + (hexW + gapDp) * col

                            TftHexUnitBadgesOverlay(
                                unit = unit,
                                environment = comp.environment,
                                isSelected = isSelected,
                                locked = unit.unitName in lockedUnits,
                                hexWidth = hexW,
                                hexHeight = hexH,
                                itemIconSize = itemIconSize,
                                compact = compact,
                                onClick = { handleCellTap(coord, unit) },
                                modifier = Modifier.offset(x = offsetX, y = offsetY)
                            )
                        }
                    }
                }
            }
            }

            // Interactive action bar for the currently selected unit (with clear item icons & labels)
            if (selectedUnit != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = secondary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, secondary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hex_board_selected_bar")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TftChampionAvatar(
                                    name = selectedUnit.unitName,
                                    cost = selectedUnit.cost,
                                    isCarry = selectedUnit.isCarry,
                                    size = if (compact) 28.dp else 34.dp,
                                    environment = comp.environment,
                                    showBadge = false
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = selectedUnit.unitName,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selectedUnit.isCarry) Color(0xFFFFD86B) else onSurface,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${selectedUnit.cost}g • ${"★".repeat(selectedUnit.stars.coerceIn(1, 3))} • Row ${selectedUnit.row + 1}, Col ${selectedUnit.col + 1}",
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

                        if (selectedUnit.items.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("hex_board_selected_items")
                            ) {
                                selectedUnit.items.forEach { rawItem ->
                                    val cleanItem = formatRiotAssetLabel(rawItem)
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = Color(0xFF070B16).copy(alpha = 0.92f),
                                        border = BorderStroke(1.dp, secondary.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            TftItemIcon(
                                                itemName = cleanItem,
                                                size = if (compact) 15.dp else 18.dp,
                                                environment = comp.environment
                                            )
                                            Text(
                                                text = cleanItem,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = if (compact) 10.sp else 11.sp,
                                                color = onSurface,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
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

@Composable
private fun TftHexTileCell(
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
        isSelected -> Color(0xFF2DD4BF)
        // Carry keeps its cost-colour border; gold badge marks the carry.
        unit != null -> championCostColor(unit.cost)
        hasSelectionActive -> Color(0xFF2DD4BF).copy(alpha = 0.45f)
        // Empty hexes stay dim so occupied units carry the visual weight.
        row == 0 -> Color(0xFF26335A)
        else -> Color(0xFF26335A).copy(alpha = 0.75f)
    }
    val fillColor = when {
        isSelected -> Color(0xFF0E3A4D)
        unit != null -> Color(0xFF101830)
        hasSelectionActive -> Color(0xFF13283F).copy(alpha = 0.85f)
        row == 0 -> Color(0xFF0B1120)
        else -> Color(0xFF0B1120).copy(alpha = 0.85f)
    }
    val strokePx = with(density) {
        when {
            isSelected -> 2.4.dp.toPx()
            unit != null -> (if (unit.isCarry) 2.2.dp else 1.7.dp).toPx()
            else -> 1.dp.toPx()
        }
    }

    val cellDescription = if (unit != null) {
        val itemsSuffix = if (unit.items.isNotEmpty()) ", items: ${unit.items.joinToString(", ")}" else ""
        "${unit.unitName} at row ${row + 1} column ${col + 1}$itemsSuffix"
    } else {
        "Empty hex at row ${row + 1} column ${col + 1}"
    }

    Box(
        modifier = modifier
            .size(width = hexWidth, height = hexHeight)
            .semantics { contentDescription = cellDescription }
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
            val skinsOn = TftAssetIconResolver.showChampionSkins
            val urls = remember(unit.unitName, environment, catalogRev, skinsOn) {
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
                val starColor = if (unit.stars >= 3) Color(0xFFFFD166) else Color(0xFFF1F5F9)
                Text(
                    text = if (unit.stars >= 3) "★★★" else "★★",
                    fontSize = if (compact) 6.5.sp else 7.5.sp,
                    lineHeight = if (compact) 7.sp else 8.sp,
                    color = starColor,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (compact) 2.dp else 3.dp)
                        .background(Color(0xCC060C18), RoundedCornerShape(4.dp))
                        .padding(horizontal = 3.dp)
                )
            }
        }
    }
}

/**
 * Foreground overlay rendered in Pass 2 strictly above all hex tiles so equipped item icons
 * and champion name pills are NEVER clipped by the pointy hex edges or buried under lower rows.
 */
@Composable
private fun TftHexUnitBadgesOverlay(
    unit: HexUnitPlacement,
    environment: TftEnvironment,
    isSelected: Boolean,
    locked: Boolean = false,
    hexWidth: Dp,
    hexHeight: Dp,
    itemIconSize: Dp,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Must match computeHexBoardLayoutMetrics.overlayWidthDp: barely wider
    // than the hex so neighbouring trays/name pills never overlap.
    val overlayWidth = hexWidth + if (compact) 3.dp else 4.dp
    val horizontalOverhang = (overlayWidth - hexWidth) * 0.5f
    val hasItems = unit.items.isNotEmpty()
    val pillBorderColor = when {
        isSelected -> Color(0xFF2DD4BF)
        else -> championCostColor(unit.cost).copy(alpha = 0.85f)
    }
    val nameTextColor = when {
        isSelected -> Color(0xFF2DD4BF)
        unit.isCarry -> Color(0xFFFFE082)
        else -> Color(0xFFF8FAFF)
    }
    // Tray fully below the hex portrait, name pill below the tray —
    // neither covers the face (11 Dec 2026 overlap fix).
    val itemTrayTopY = hexHeight + 1.dp
    val namePillTopY = if (hasItems) {
        // Tray height is icon + 2dp vertical padding, then a 2dp gap.
        itemTrayTopY + itemIconSize + 4.dp
    } else {
        hexHeight + 1.dp
    }

    Box(
        modifier = modifier
            .offset(x = -horizontalOverhang)
            .width(overlayWidth)
    ) {
        // Unclipped high-visibility item tray straddling the lower rim of the hex
        if (hasItems) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = Color(0xF2060B16),
                border = BorderStroke(
                    width = if (unit.isCarry || isSelected) 1.dp else 0.8.dp,
                    color = pillBorderColor
                ),
                shadowElevation = 3.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = itemTrayTopY)
                    .clickable(onClick = onClick)
                    .testTag("hex_unit_items_${unit.row}_${unit.col}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 1.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    unit.items.take(3).forEach { rawItem ->
                        Box(
                            modifier = Modifier
                                .size(itemIconSize)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFF101C30))
                                .border(0.6.dp, Color(0x55FFFFFF), RoundedCornerShape(3.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            TftItemIcon(
                                itemName = rawItem,
                                size = itemIconSize,
                                environment = environment
                            )
                        }
                    }
                }
            }
        }

        // Padlock badge, top-left of the hex — same dark pill + glyph
        // as the square board / app faces (Jordon 22 Dec 2026: the
        // overlay hex board never badged locked units, so locks were
        // invisible mid-game). Top-left mirrors the carry badge.
        if (locked) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 6.dp, y = 3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xD90A1128))
                    .padding(horizontal = 1.dp)
                    .testTag("hex_unit_locked_${unit.row}_${unit.col}")
            ) {
                Text(
                    text = "\uD83D\uDD13",
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }
        }

        // Carry symbol badge, top-right of the hex (border stays cost colour)
        if (unit.isCarry) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-6).dp, y = 3.dp)
                    .size(if (compact) 14.dp else 17.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF2B01E))
                    .border(1.dp, Color(0xCC060C18), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = "Main Carry",
                    tint = Color(0xFF1A1200),
                    modifier = Modifier.size(if (compact) 9.dp else 11.dp)
                )
            }
        }

        // High-contrast dark capsule name pill directly below the hex / item tray
        Surface(
            shape = RoundedCornerShape(5.dp),
            color = Color(0xF0060B16),
            border = BorderStroke(
                width = if (unit.isCarry || isSelected) 1.dp else 0.75.dp,
                color = pillBorderColor
            ),
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = namePillTopY)
                .wrapContentWidth(unbounded = false)
                .widthIn(min = hexWidth * 0.78f, max = overlayWidth)
                .clickable(onClick = onClick)
                .testTag("hex_unit_name_${unit.row}_${unit.col}")
        ) {
            Text(
                text = unit.unitName,
                fontSize = if (compact) 7.5.sp else 9.sp,
                lineHeight = if (compact) 9.sp else 10.5.sp,
                color = nameTextColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = if (compact) 3.dp else 4.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * Website-parity board grid (comp page only): the site's
 * .board.comp-board is a straight 4x7 grid of square rounded cells
 * with the portrait / item tray / name strip stacked inside each
 * cell, the 3-star pill top-left, the carry badge top-right and the
 * padlock badge at the face's bottom-left. Tap-to-move behaviour is
 * unchanged (shared handleCellTap state above); the overlay keeps
 * the staggered hex board.
 *
 * Cell geometry is the website's phone-width spec, ported exactly
 * (style.css cascade-final values under 700px, Jordon confirmed
 * "It fits well on the website", 22 Dec 2026): panel padding 7,
 * gap 4, cell aspect .8, item tray icons 13 with 2 gap and 2/1/0
 * padding, name strip 8.5sp on an 11 line with 2 bottom padding.
 * The first port used aspect .72 with fixed 20dp tray icons: at
 * phone width the tray (26dp) + name (~15dp) left the portrait a
 * ~14dp strip — faces were slivers — and 3x20dp icons + gaps (66dp)
 * overflowed the ~40dp cell, so the third item was clipped by the
 * cell's rounded-corner clip (Jordon's screenshot, 22 Dec 11:11).
 * Icon size is therefore derived from the measured cell width,
 * capped at the website's 13: all 3 icons always fit.
 */
@Composable
private fun SquareBoardGrid(
    comp: MetaComp,
    unitByCoord: Map<Pair<Int, Int>, HexUnitPlacement>,
    selectedCoord: Pair<Int, Int>?,
    lockedUnits: Set<String>,
    onCellTap: (Pair<Int, Int>, HexUnitPlacement?) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // Cell width after panel padding (7dp x2) and column gaps
        // (4dp x6); tray icon = website's 13dp, shrunk only when the
        // cell is too narrow for 3 icons + tray padding + gaps.
        val cellWidthDp = (maxWidth.value - 14f - 24f) / TFT_HEX_COLS
        val itemIconSize = (((cellWidthDp - 10f) / 3f).coerceIn(8f, 13f)).dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF0C1A17), Color(0xFF0B1120))
                    )
                )
                .border(1.dp, Color(0xFF26335A), RoundedCornerShape(16.dp))
                .padding(7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (row in 0 until TFT_HEX_ROWS) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (col in 0 until TFT_HEX_COLS) {
                        val coord = row to col
                        val unit = unitByCoord[coord]
                        SquareBoardCell(
                            unit = unit,
                            environment = comp.environment,
                            isSelected = selectedCoord == coord,
                            hasSelectionActive = selectedCoord != null,
                            locked = unit != null && unit.unitName in lockedUnits,
                            itemIconSize = itemIconSize,
                            onClick = { onCellTap(coord, unit) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hex_cell_${row}_$col")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SquareBoardCell(
    unit: HexUnitPlacement?,
    environment: TftEnvironment,
    isSelected: Boolean,
    hasSelectionActive: Boolean,
    locked: Boolean,
    itemIconSize: Dp = 13.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isSelected -> Color(0xFF2DD4BF)
        unit != null -> championCostColor(unit.cost)
        hasSelectionActive -> Color(0xFF2DD4BF).copy(alpha = 0.45f)
        else -> Color(0xFF26335A)
    }
    Column(
        modifier = modifier
            .aspectRatio(0.8f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (unit != null) Color(0xFF101830) else Color(0x08FFFFFF))
            .border(
                if (unit != null) 2.dp else 1.dp,
                borderColor,
                RoundedCornerShape(10.dp)
            )
            .clickable(
                enabled = unit != null || hasSelectionActive,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        if (unit != null) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                SquareCellFace(unit.unitName, environment)
                if (unit.stars >= 3) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 1.dp, top = 1.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xC7040814))
                            .padding(horizontal = 2.dp)
                    ) {
                        Text(
                            text = "\u2605\u2605\u2605",
                            color = Color(0xFFF2B01E),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                if (unit.isCarry) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 1.dp, top = 1.dp)
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF2B01E)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "\u2694",
                            color = Color(0xFF1A1200),
                            fontSize = 8.sp,
                            maxLines = 1
                        )
                    }
                }
                if (locked) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 1.dp, bottom = 1.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xD90A1128))
                            .padding(horizontal = 1.dp)
                    ) {
                        Text(
                            text = "\uD83D\uDD13",
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }
            if (unit.items.isNotEmpty()) {
                // Website tray spec: icons 13 (here derived from the
                // cell width, capped at 13), gap 2, padding 2 top /
                // 1 sides / 0 bottom on the same near-black strip.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xEB030610))
                        .padding(start = 1.dp, end = 1.dp, top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
                ) {
                    unit.items.take(3).forEach { item ->
                        TftItemIcon(
                            itemName = formatRiotAssetLabel(item),
                            size = itemIconSize,
                            environment = environment
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xEB030610))
                    .padding(start = 1.dp, end = 1.dp, bottom = 2.dp)
            ) {
                Text(
                    text = unit.unitName,
                    color = Color.White,
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SquareCellFace(name: String, environment: TftEnvironment) {
    val context = LocalContext.current
    val catalogRev = TftAssetIconResolver.catalogRevision
    val skinsOn = TftAssetIconResolver.showChampionSkins
    val urls = remember(name, environment, catalogRev, skinsOn) {
        val square = TftAssetIconResolver.resolveSquareChampionPortraitUrl(name, environment)
        val fallbacks = TftAssetIconResolver.resolveChampionIconFallbackUrls(name, environment)
        (listOfNotNull(square) + fallbacks).distinct()
    }
    var urlIndex by remember(urls) { mutableIntStateOf(0) }
    val activeUrl = urls.getOrNull(urlIndex)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = championMonogram(name),
            color = Color(0xFF9AA7C7),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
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
                contentDescription = name,
                contentScale = ContentScale.Crop,
                onError = { if (urlIndex + 1 < urls.size) urlIndex++ },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
