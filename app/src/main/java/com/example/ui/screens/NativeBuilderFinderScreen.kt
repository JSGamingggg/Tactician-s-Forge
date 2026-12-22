package com.example.ui.screens

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MetaComp
import com.example.data.model.hasRealStats
import com.example.data.model.TftEnvironment
import com.example.ui.components.EnvironmentToggleBar
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private data class BoardUnit(val name: String, val stars: Int = 1, val items: List<String> = emptyList())

private fun boardToJson(board: Map<Int, BoardUnit>): JSONObject {
    val obj = JSONObject()
    board.forEach { (cell, unit) ->
        obj.put(cell.toString(), JSONObject().put("name", unit.name).put("stars", unit.stars)
            .put("items", JSONArray(unit.items)))
    }
    return obj
}
private fun boardFromJson(raw: JSONObject?, data: NativeCatalog): Map<Int, BoardUnit> {
    if (raw == null) return emptyMap()
    val out = linkedMapOf<Int, BoardUnit>(); val seen = mutableSetOf<String>()
    raw.keys().forEach { key ->
        val cell = key.toIntOrNull() ?: return@forEach
        val unit = raw.optJSONObject(key) ?: return@forEach
        val champ = data.champion(unit.optString("name")) ?: return@forEach
        val name = champ.optString("name")
        if (cell !in 0..27 || !seen.add(name)) return@forEach
        val known = data.items.map { it.optString("name") }.toSet()
        out[cell] = BoardUnit(name, unit.optInt("stars", 1).coerceIn(1, 3),
            unit.optJSONArray("items").strings().filter { it in known }.take(3))
    }
    return out
}

@Composable
fun NativeBuilderScreen(
    environment: TftEnvironment,
    onSelectEnvironment: (TftEnvironment) -> Unit,
    comps: List<MetaComp>,
    initialCompId: String?,
    onBack: () -> Unit,
    onOpenFinder: () -> Unit,
    onOpenComps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val data = rememberNativeCatalog() ?: run { NativeLoading(modifier); return }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("native_tools", Context.MODE_PRIVATE) }
    val clipboard = LocalClipboardManager.current
    var board by remember { mutableStateOf<Map<Int, BoardUnit>>(emptyMap()) }
    var teamName by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<Int?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var clearArm by remember { mutableStateOf(false) }
    var deleteArm by remember { mutableStateOf("") }
    var importCode by rememberSaveable { mutableStateOf("") }
    var shareText by remember { mutableStateOf("") }

    fun saveDraft() {
        prefs.edit().putString("builder_draft",
            JSONObject().put("board", boardToJson(board)).put("name", teamName).toString()).apply()
    }
    LaunchedEffect(data, initialCompId) {
        if (!loaded) {
            val draft = runCatching { JSONObject(prefs.getString("builder_draft", "") ?: "") }.getOrNull()
            board = boardFromJson(draft?.optJSONObject("board"), data)
            teamName = draft?.optString("name").orEmpty()
            loaded = true
        }
        if (!initialCompId.isNullOrBlank()) {
            val comp = comps.firstOrNull { it.id == initialCompId }
            if (comp != null) {
                board = comp.hexPlacements.mapNotNull { placement ->
                    val champ = data.champion(placement.unitName) ?: return@mapNotNull null
                    (placement.row.coerceIn(0, 3) * 7 + placement.col.coerceIn(0, 6)) to
                        BoardUnit(champ.optString("name"), placement.stars.coerceIn(1, 3),
                            placement.items.filter { data.item(it) != null }.take(3))
                }.toMap()
                teamName = comp.title; selected = null
            }
        }
    }
    LaunchedEffect(board, teamName) { if (loaded) saveDraft() }

    val units = board.entries.sortedBy { it.key }.map { it.key to it.value }
    fun teamCodeFor(name: String): String {
        val lookup = data.teamCodes.optJSONObject(if (environment == TftEnvironment.PBE) "pbe" else "live")
            ?: return ""
        val key = normKey(name)
        lookup.optString(key).takeIf { it.isNotBlank() }?.let { return it }
        val aliases = mapOf(
            "akalikda" to listOf("akalikda", "akali"),
            "akalitruedamage" to listOf("akalitruedamage", "akalitd"),
            "renataglasc" to listOf("renataglasc", "renata"),
            "renata" to listOf("renata", "renataglasc"),
            "drmundo" to listOf("drmundo", "mundo"),
            "nunu" to listOf("nunu", "nunuwillump"),
            "nunuwillump" to listOf("nunu", "nunuwillump"),
            "wukong" to listOf("monkeyking", "wukong"),
            "monkeyking" to listOf("wukong", "monkeyking"))
        aliases[key].orEmpty().forEach { alias ->
            lookup.optString(alias).takeIf { it.isNotBlank() }?.let { return it }
            lookup.optString("tft19$alias").takeIf { it.isNotBlank() }?.let { return it }
        }
        return lookup.optString("tft19$key")
    }
    val codeSlots = mutableListOf<String>(); val skipped = mutableListOf<String>()
    units.forEach { (_, unit) ->
        val hex = teamCodeFor(unit.name)
        if (hex.isNotBlank() && codeSlots.size < 10) codeSlots.add(hex) else skipped.add(unit.name)
    }
    val teamCode = "02" + codeSlots.joinToString("") + "000".repeat(10 - codeSlots.size) + "TFTSet19"

    NativePage(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("← Home", color = WebTeal, fontSize = 15.sp,
                modifier = Modifier.clickable { onBack() })
            Text("·", color = WebMuted)
            Text("Comps", color = WebTeal, fontSize = 15.sp,
                modifier = Modifier.clickable { onOpenComps() })
            Text("·", color = WebMuted)
            Text("Comp finder", color = WebTeal, fontSize = 15.sp,
                modifier = Modifier.clickable { onOpenFinder() })
        }
        Spacer(Modifier.height(6.dp))
        WebH1("Team builder — Set 19")
        WebSub("Set 19 · Prismatic Tour · ${environment.label} · Build a board, watch traits and breakpoints update live, then save it, share it, or copy a Team Planner code.")
        EnvironmentToggleBar(environment, onSelectEnvironment, modifier = Modifier.padding(bottom = 12.dp))
        if (message.isNotBlank()) WebNotice(message)

        WebCard {
            WebCardTitle("Hex board")
            Spacer(Modifier.height(10.dp))
            for (row in 0..3) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (col in 0..6) {
                        val cell = row * 7 + col
                        val unit = board[cell]
                        val champ = unit?.let { data.champion(it.name) }
                        Box(Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(8.dp))
                            .background(WebBg2)
                            .border(if (selected == cell) 2.dp else 1.dp,
                                if (unit != null) webCostColor(champ?.optInt("cost") ?: 1) else WebLine,
                                RoundedCornerShape(8.dp))
                            .clickable {
                                when {
                                    unit != null -> selected = cell
                                    selected != null && board.containsKey(selected) -> {
                                        val moving = board.getValue(selected!!)
                                        board = board - selected!! + (cell to moving); selected = cell
                                    }
                                    else -> message = "Tap a champion in the picker to add it, or tap a unit on the board first."
                                }
                            }) {
                            if (unit != null) {
                                Column(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(1f).fillMaxWidth()) {
                                        AsyncImage(data.icon("champ", unit.name), unit.name,
                                            Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        if (data.unlockFor(unit.name) != null) Text("\uD83D\uDD13",
                                            fontSize = 8.sp, modifier = Modifier.align(Alignment.BottomStart)
                                                .background(Color(0xD90A1128)).padding(horizontal = 1.dp))
                                        if (unit.stars > 1) Text("★".repeat(unit.stars), color = WebGold,
                                            fontSize = 8.sp, modifier = Modifier.align(Alignment.TopStart)
                                                .background(Color(0xC7040814)).padding(horizontal = 3.dp))
                                    }
                                    if (unit.items.isNotEmpty()) Row(
                                        Modifier.fillMaxWidth().background(Color(0xEB030610))
                                            .padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.Center) {
                                        unit.items.take(3).forEach {
                                            WebThumb(data.icon("item", it), it, 13.dp, 3.dp)
                                        }
                                    }
                                    Text(unit.name, color = Color.White, fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth().background(Color(0xEB030610))
                                            .padding(horizontal = 2.dp, vertical = 1.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(5.dp))
            }
            WebMutedText("Frontline top, backline bottom. Tap a unit to edit it; tap an empty hex to move the selected unit there.")
            if (units.isNotEmpty()) {
                val boardCost = units.sumOf { data.champion(it.second.name)?.optInt("cost") ?: 0 }
                val copiesCost = units.sumOf {
                    (data.champion(it.second.name)?.optInt("cost") ?: 0) *
                        listOf(0, 1, 3, 9)[it.second.stars]
                }
                WebStats(listOf(Triple("UNITS", units.size.toString(), false),
                    Triple("BOARD COST", "${boardCost}g", true),
                    Triple("COPIES COST", "${copiesCost}g", false)))
                WebMutedText("Board cost sums each unit's shop cost once. Copies cost counts every copy behind the star levels, assuming 3 copies per star-up (2★ = 3 copies, 3★ = 9).")
            }
        }

        WebCard {
            WebCardTitle("Board warnings — plain English")
            Spacer(Modifier.height(6.dp))
            if (units.isEmpty()) {
                WebMutedText("Warnings appear here: locked units you place, level gates and adjacency hints, in plain English.")
            } else {
                val lockedPlaced = units.mapNotNull { data.unlockFor(it.second.name) }
                if (lockedPlaced.isEmpty()) {
                    WebBody("No locked units on this board.")
                } else {
                    lockedPlaced.forEach { u ->
                        WebBody("🔓 ${u.name} is locked — ${u.condition} " +
                            (u.level?.let { "Level $it required, so do not plan around it before then." }
                                ?: "No level gate.") +
                            " Field a shop unit in its hex and hold its items on a temporary holder meanwhile. [Riot fact]")
                    }
                }
                val cells = units.map { it.first }.toSet()
                val isolated = units.filter { (cell, _) ->
                    val r = cell / 7; val col = cell % 7
                    listOf(-1 to -1, -1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0, 1 to 1)
                        .none { (dr, dc) -> col + dc in 0..6 && (r + dr) * 7 + (col + dc) in cells }
                }
                if (isolated.isNotEmpty() && units.size > 1) {
                    WebBody("Adjacency hint: ${isolated.joinToString(", ") { it.second.name }} " +
                        (if (isolated.size == 1) "has" else "have") +
                        " no neighbour — fine for isolation traits, wasted if a trait wants units next to each other. [Calculated]")
                }
                if (units.none { it.first / 7 == 0 }) {
                    WebBody("⚠️ No front line — nothing in the top row to soak damage for the back line.")
                }
                if (units.none { it.first / 7 == 3 }) {
                    WebBody("No back line — ranged/caster units usually survive longer in the bottom row, away from enemy melee.")
                }
            }
            WebMutedText("Saves on this device only, works offline, no account.", Modifier.padding(top = 6.dp))
        }

        WebCard {
            WebCardTitle("Selected unit")
            val selCell = selected; val selUnit = selCell?.let { board[it] }
            if (selUnit == null) {
                WebMutedText("No unit selected. Add champions from the picker, then tap one on the board to set its star level and items.",
                    Modifier.padding(top = 6.dp))
            } else {
                val champ = data.champion(selUnit.name)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WebThumb(data.icon("champ", selUnit.name), selUnit.name, 56.dp, 10.dp,
                        webCostColor(champ?.optInt("cost") ?: 1),
                        locked = data.unlockFor(selUnit.name) != null)
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(selUnit.name, color = WebText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            WebPill("${champ?.optInt("cost")} cost",
                                webCostColor(champ?.optInt("cost") ?: 1),
                                webCostColor(champ?.optInt("cost") ?: 1))
                        }
                        Spacer(Modifier.height(4.dp))
                        FlowChips(champ?.optJSONArray("traits").strings().map { data.traitDisplay(it) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WebMutedText("Star level")
                    (1..3).forEach { stars ->
                        Box(Modifier.clip(RoundedCornerShape(999.dp))
                            .background(if (selUnit.stars == stars) WebGold else WebCard)
                            .border(1.dp, if (selUnit.stars == stars) WebGold else WebLine,
                                RoundedCornerShape(999.dp))
                            .clickable { board = board + (selCell to selUnit.copy(stars = stars)) }
                            .padding(horizontal = 13.dp, vertical = 7.dp)) {
                            Text("$stars★", color = if (selUnit.stars == stars) Color(0xFF1A1200) else WebText,
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                WebButton("Remove unit", "ghost", Modifier.fillMaxWidth()) {
                    board = board - selCell; selected = null
                }
                Spacer(Modifier.height(12.dp))
                WebMutedText("Items (${selUnit.items.size}/3)")
                Spacer(Modifier.height(6.dp))
                if (selUnit.items.isEmpty()) WebMutedText("none")
                else FlowChips(selUnit.items.map { "$it ✕" }) { label ->
                    val item = label.removeSuffix(" ✕")
                    board = board + (selCell to selUnit.copy(items = selUnit.items - item))
                }
                if (selUnit.items.size < 3) {
                    var itemQ by rememberSaveable(selUnit.name) { mutableStateOf("") }
                    Spacer(Modifier.height(8.dp))
                    WebSearch(itemQ, "Search items to add…", { itemQ = it })
                    val known = data.items.map { it.optString("name") }.toSet()
                    val suggested = champ?.optJSONArray("items").strings().filter { it in known }
                    val list = if (itemQ.isBlank()) suggested else data.items
                        .filter { it.optString("name").contains(itemQ, true) }
                        .map { it.optString("name") }.sorted().take(30)
                    WebMutedText(when {
                        itemQ.isNotBlank() && list.isEmpty() -> "No items match that search."
                        itemQ.isBlank() && suggested.isNotEmpty() ->
                            "Catalogue suggested items — search to add any other Set 19 item:"
                        itemQ.isBlank() -> "Search to add an item:"
                        else -> ""
                    })
                    Spacer(Modifier.height(6.dp))
                    FlowChips(list) { item ->
                        if (selUnit.items.size >= 3) message = "That unit already holds three items."
                        else board = board + (selCell to selUnit.copy(items = selUnit.items + item))
                    }
                } else WebMutedText("Three items held — remove one to add another.",
                    Modifier.padding(top = 8.dp))
            }
        }

        WebCard {
            WebCardTitle("Traits")
            Spacer(Modifier.height(6.dp))
            BuilderTraits(data, units.map { it.second })
        }

        WebCard {
            WebCardTitle("Add champions")
            WebCardMeta("Tap a champion to place it in the first empty hex. A champion already on the board is selected instead of duplicated.")
            var q by rememberSaveable { mutableStateOf("") }
            var costFilter by rememberSaveable { mutableStateOf("All costs") }
            var traitFilter by rememberSaveable { mutableStateOf("All traits") }
            Spacer(Modifier.height(10.dp))
            WebSearch(q, "Search champions or traits…", { q = it })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WebSelect("", costFilter, listOf("All costs", "1-cost", "2-cost", "3-cost", "4-cost", "5-cost", "7-cost"),
                    { costFilter = it }, Modifier.weight(1f))
                WebSelect("", traitFilter, listOf("All traits") + data.traitNames.map { data.traitDisplay(it) },
                    { traitFilter = it }, Modifier.weight(1f), searchable = true)
            }
            Spacer(Modifier.height(10.dp))
            val onBoard = remember(units) { units.associate { it.second.name to it.first } }
            // Remembered (Part B fluidity): sorting/filtering the whole champion
            // catalogue (with per-champion trait lookups) was redone on every
            // recomposition, e.g. every board tap.
            val list = remember(data, q, costFilter, traitFilter) {
                data.champions.sortedWith(
                compareBy<org.json.JSONObject> { it.optInt("cost") }.thenBy { it.optString("name") })
                .filter { champ ->
                    (costFilter == "All costs" || champ.optInt("cost").toString() == costFilter.first().toString()) &&
                    (traitFilter == "All traits" || champ.optJSONArray("traits").strings()
                        .any { data.traitDisplay(it) == traitFilter }) &&
                    (q.isBlank() || champ.optString("name").contains(q, true) ||
                        champ.optJSONArray("traits").strings().any {
                            it.contains(q, true) || data.traitDisplay(it).contains(q, true)
                        })
                }
            }
            if (list.isEmpty()) WebNotice("No champions match that filter.")
            else LazyVerticalGrid(GridCells.Fixed(4), Modifier.height(520.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.optString("name") }, contentType = { "champion_picker_cell" }) { champ ->
                    val name = champ.optString("name"); val cell = onBoard[name]
                    Column(Modifier.clip(RoundedCornerShape(12.dp)).background(WebBg2)
                        .border(1.dp, if (selected == cell && cell != null) WebGold else WebLine,
                            RoundedCornerShape(12.dp))
                        .clickable {
                            if (cell != null) selected = cell
                            else {
                                val empty = (0..27).firstOrNull { it !in board }
                                if (empty == null) message = "The board is full — remove a unit first."
                                else { board = board + (empty to BoardUnit(name)); selected = empty }
                            }
                        }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                            AsyncImage(data.icon("champ", name), name, Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop)
                            if (data.unlockFor(name) != null) Text("\uD83D\uDD13",
                                fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomStart)
                                    .background(Color(0xD90A1128)).padding(horizontal = 1.dp))
                            if (cell != null) Text("On board", color = Color(0xFF1A1200),
                                fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.TopEnd).background(WebGold)
                                    .padding(horizontal = 5.dp, vertical = 2.dp))
                        }
                        Box(Modifier.fillMaxWidth().height(3.dp)
                            .background(webCostColor(champ.optInt("cost"))))
                        Text(name, color = WebText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                        Text("${champ.optInt("cost")} cost · " + champ.optJSONArray("traits").strings()
                            .joinToString(" · ") { data.traitDisplay(it) },
                            color = WebMuted, fontSize = 10.5.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp).padding(bottom = 6.dp))
                    }
                }
            }
        }

        WebCard {
            WebCardTitle("Save, share & Team Planner code")
            Spacer(Modifier.height(10.dp))
            WebTextField("Team name", teamName, "e.g. My K/DA board", { teamName = it })
            Spacer(Modifier.height(10.dp))
            WebTextField("Team Planner code", if (units.isEmpty()) "" else teamCode, "",
                {}, readOnly = true)
            WebMutedText(when {
                units.isEmpty() -> "Add units and the Team Planner code appears here, in board order. A code holds up to 10 champions."
                else -> "${codeSlots.size} of ${units.size} units in the code, in board order" +
                    (if (skipped.isNotEmpty()) " — left out: ${skipped.joinToString(", ")} (a code holds 10 champions, and any champion missing from the code table is skipped)" else "") +
                    ". Codes carry champions only, not positions, stars or items."
            }, Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WebButton("Save team", "gold", Modifier.weight(1f)) {
                    if (units.isEmpty()) message = "Add at least one champion before saving."
                    else {
                        val name = teamName.trim().ifBlank { "Unnamed team" }; teamName = name
                        val existing = runCatching {
                            JSONArray(prefs.getString("builder_teams", "[]") ?: "[]")
                        }.getOrDefault(JSONArray())
                        val kept = (0 until existing.length()).mapNotNull { existing.optJSONObject(it) }
                            .filter { it.optString("name") != name }
                        val updated = JSONArray()
                        updated.put(JSONObject().put("name", name).put("board", boardToJson(board))
                            .put("savedAt", System.currentTimeMillis()))
                        kept.take(49).forEach { updated.put(it) }
                        prefs.edit().putString("builder_teams", updated.toString()).apply()
                        message = "Saved “$name” on this device."
                    }
                }
                WebButton("⧉ Copy share code", "teal", Modifier.weight(1f)) {
                    if (units.isEmpty()) message = "Add at least one champion before sharing."
                    else {
                        val payload = JSONObject().put("v", 1).put("n", teamName)
                            .put("u", JSONArray().apply {
                                units.forEach { (cell, unit) ->
                                    put(JSONArray().put(cell).put(unit.name).put(unit.stars)
                                        .put(JSONArray(unit.items)))
                                }
                            }).toString()
                        // Native share code (no website link): paste it into
                        // Import in this app to restore this exact board.
                        shareText = "TF-BOARD:" +
                            Base64.encodeToString(payload.toByteArray(),
                                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
                        clipboard.setText(AnnotatedString(shareText))
                        message = "Share code copied — paste it into Import in the app to restore this exact board."
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WebButton("⧉ Copy code", "teal", Modifier.weight(1f)) {
                    if (units.isEmpty()) message = "Add at least one champion first."
                    else {
                        clipboard.setText(AnnotatedString(teamCode))
                        message = "Copied ${environment.label} (TFTSet19) code • ${codeSlots.size} units" +
                            (if (skipped.isNotEmpty()) " • Left out: ${skipped.joinToString(", ")}" else "") +
                            " • Paste in TFT"
                    }
                }
                WebButton(if (clearArm) "Tap again to clear" else "Clear board", "ghost",
                    Modifier.weight(1f)) {
                    if (units.isEmpty()) message = "The board is already empty."
                    else if (!clearArm) clearArm = true
                    else { clearArm = false; board = emptyMap(); selected = null; message = "Board cleared." }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WebButton("🖼️ Share board image", "teal", Modifier.weight(1f)) {
                    if (units.isEmpty()) message = "Add at least one champion first."
                    else shareBoardImage(context, ShareCard(
                        title = teamName.trim().ifBlank { "My Tactician's Forge board" },
                        sub = "Set 19 · Prismatic Tour · ${environment.label} · ${units.size} units",
                        units = units.map { (_, unit) ->
                            unit.name + (if (unit.stars > 1) " ${unit.stars}★" else "") +
                                if (unit.items.isNotEmpty())
                                    " (${unit.items.joinToString(", ")})" else ""
                        },
                        traits = emptyList(), code = teamCode,
                        url = "https://js-tft.co.uk/#/builder"))
                }
                WebButton("💬 Copy for Discord", "ghost", Modifier.weight(1f)) {
                    if (units.isEmpty()) message = "Add at least one champion first."
                    else {
                        clipboard.setText(AnnotatedString(discordShareText(ShareCard(
                            title = teamName.trim().ifBlank { "My Tactician's Forge board" },
                            sub = "Set 19 · Prismatic Tour · ${environment.label} · ${units.size} units",
                            units = units.map { (_, unit) ->
                                unit.name + (if (unit.stars > 1) " ${unit.stars}★" else "") +
                                    if (unit.items.isNotEmpty())
                                        " (${unit.items.joinToString(", ")})" else ""
                            },
                            traits = emptyList(), code = teamCode,
                            url = "https://js-tft.co.uk/#/builder"))))
                        message = "Copied for Discord — paste it in your server."
                    }
                }
            }
            if (shareText.isNotBlank()) WebMutedText(shareText, Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(12.dp))
            WebTextField("Import a Team Planner code or share code", importCode, "02…TFTSet19",
                { importCode = it })
            Spacer(Modifier.height(10.dp))
            WebButton("Import code", "ghost", Modifier.fillMaxWidth()) {
                val match = Regex("02([0-9a-f]{30})TFTSet19", RegexOption.IGNORE_CASE)
                    .find(importCode.trim())
                if (match != null) {
                    val reverse = data.champions.mapNotNull { champ ->
                        teamCodeFor(champ.optString("name")).takeIf { it.isNotBlank() }
                            ?.let { it to champ.optString("name") }
                    }.toMap()
                    val names = mutableListOf<String>(); var unknown = 0
                    match.groupValues[1].lowercase(Locale.US).chunked(3).forEach { slot ->
                        if (slot == "000") return@forEach
                        val name = reverse[slot]
                        if (name != null && name !in names) names.add(name) else unknown++
                    }
                    if (names.isEmpty()) message = "No champions in that code match the Set 19 catalogue."
                    else {
                        board = names.mapIndexed { index, name -> index to BoardUnit(name) }.toMap()
                        selected = null
                        message = "Imported ${names.size} champions" +
                            if (unknown > 0) " ($unknown slot${if (unknown == 1) "" else "s"} not in the catalogue, skipped)." else "."
                    }
                } else {
                    val decoded = runCatching {
                        JSONObject(String(Base64.decode(
                            // Accept the native TF-BOARD: code, a bare code, and
                            // (for boards shared before) a pasted website link.
                            importCode.trim().substringAfter("#/builder/")
                                .removePrefix("TF-BOARD:").trim()
                                .let { it + "=".repeat((4 - it.length % 4) % 4) },
                            Base64.URL_SAFE or Base64.NO_WRAP)))
                    }.getOrNull()
                    val rows = decoded?.optJSONArray("u")
                    if (rows == null) message = "That does not look like a Set 19 Team Planner code (02 + 10 champion slots + TFTSet19)."
                    else {
                        val raw = JSONObject()
                        for (i in 0 until rows.length()) {
                            val row = rows.optJSONArray(i) ?: continue
                            raw.put(row.optInt(0).toString(), JSONObject()
                                .put("name", row.optString(1)).put("stars", row.optInt(2, 1))
                                .put("items", row.optJSONArray(3) ?: JSONArray()))
                        }
                        board = boardFromJson(raw, data)
                        teamName = decoded.optString("n").take(60); selected = null
                        message = "Imported shared board."
                    }
                }
            }
            WebMutedText("Importing replaces the board. A code carries champions only, so imported units arrive at 1★ with no items, placed in board order.",
                Modifier.padding(top = 6.dp))
            WebH2("Saved teams")
            val teams = runCatching { JSONArray(prefs.getString("builder_teams", "[]") ?: "[]") }
                .getOrDefault(JSONArray()).let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                }
            if (teams.isEmpty()) WebMutedText("No saved teams yet. Name this board and tap Save team — saved teams stay on this device.")
            else teams.forEach { team ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(team.optString("name"), color = WebText, fontWeight = FontWeight.Bold,
                            fontSize = 15.sp)
                        WebMutedText("${team.optJSONObject("board")?.length() ?: 0} units")
                    }
                    WebButton("Load", "ghost") {
                        board = boardFromJson(team.optJSONObject("board"), data)
                        teamName = team.optString("name"); selected = null
                        message = "Loaded “${team.optString("name")}”."
                    }
                    WebButton(if (deleteArm == team.optString("name")) "Tap again to delete" else "Delete",
                        "ghost") {
                        if (deleteArm != team.optString("name")) deleteArm = team.optString("name")
                        else {
                            deleteArm = ""
                            val kept = teams.filter { it.optString("name") != team.optString("name") }
                            prefs.edit().putString("builder_teams",
                                JSONArray(kept).toString()).apply()
                            message = "Deleted “${team.optString("name")}”."
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuilderTraits(data: NativeCatalog, units: List<BoardUnit>) {
    if (units.isEmpty()) {
        WebMutedText("No units yet — trait counts and breakpoints appear here as you add champions.")
        return
    }
    val counts = linkedMapOf<String, Pair<Int, MutableList<String>>>()
    units.forEach { unit ->
        val champ = data.champion(unit.name) ?: return@forEach
        val traits = champ.optJSONArray("traits").strings().toMutableSet()
        unit.items.filter { it.endsWith(" Emblem") }.forEach {
            val trait = data.resolveTrait(it.removeSuffix(" Emblem"))
            if (trait in data.traitNames) traits.add(trait)
        }
        traits.forEach { trait ->
            val old = counts[trait]
            val add = if (trait == "KDA") unit.stars else 1
            counts[trait] = ((old?.first ?: 0) + add) to
                (old?.second ?: mutableListOf()).also { it.add(unit.name) }
        }
    }
    val sorted = counts.entries.sortedWith(
        compareBy<Map.Entry<String, Pair<Int, MutableList<String>>>> { entry ->
            val first = data.traitDetail(entry.key)?.let { traitTiers(it) }
                ?.filter { !it.optBoolean("prismatic") }?.minOfOrNull { it.optInt("at") }
            if (first != null && entry.value.first >= first) 0 else 1
        }.thenByDescending { it.value.first }.thenBy { it.key })
    sorted.forEach { (name, info) ->
        val tiers = data.traitDetail(name)?.let { traitTiers(it) }.orEmpty()
            .filter { !it.optBoolean("prismatic") }.sortedBy { it.optInt("at") }
        val active = tiers.lastOrNull { info.first >= it.optInt("at") }
        val next = tiers.firstOrNull { info.first < it.optInt("at") }
        val state = when {
            active != null -> "active ${active.optString("label").ifBlank { active.optInt("at").toString() }}" +
                if (next != null) " · next at ${next.optInt("at")}" else ""
            next != null -> "next at ${next.optInt("at")}"
            else -> ""
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            WebThumb(data.icon("trait", name), name, 28.dp, 8.dp)
            Column(Modifier.weight(1f)) {
                Text("${info.first}${if (name == "KDA") "★" else ""} ${data.traitDisplay(name)}",
                    color = if (active != null) WebTeal else WebText,
                    fontWeight = FontWeight.Bold, fontSize = 14.sp)
                WebMutedText(listOf(
                    data.traitBreakpoints(name).takeIf { it.isNotBlank() }?.let { "Tiers $it" },
                    state.takeIf { it.isNotBlank() }, info.second.joinToString(", "))
                    .filterNotNull().joinToString(" · "))
            }
        }
    }
    val groups = data.traitDetail("Collab")?.optJSONArray("combinations")
    if (groups != null && groups.length() > 0) {
        val onBoard = units.map { normKey(it.name) }.toSet()
        var best: Pair<List<String>, List<String>>? = null
        for (i in 0 until groups.length()) {
            val group = groups.optJSONArray(i).strings()
            val hit = group.filter { normKey(it) in onBoard }
            if (best == null || hit.size > best.second.size) best = group to hit
        }
        if (best != null && best.second.size >= 3) {
            WebMutedText("Possible Collab group: ${best.second.size} of ${best.first.size} fielded (${best.second.joinToString(", ")}). One of the ${groups.length()} preset groups is picked each game, so Collab tiers 3 and 5 are never guaranteed by this board" +
                if ("Collab" in counts) "; Sona always has Collab once unlocked." else ".",
                Modifier.padding(top = 8.dp))
        } else if ("Collab" in counts) {
            WebMutedText("Collab comes from that game's preset group of 5–6 champions; Sona always has it once unlocked. Tiers are 3 and 5.",
                Modifier.padding(top = 8.dp))
        }
    }
    if (units.any { unit -> unit.items.any { it.endsWith(" Emblem") } }) {
        WebMutedText("Emblem holders count towards the emblem's trait, as the item text states.",
            Modifier.padding(top = 8.dp))
    }
}

@Composable
fun NativeFinderScreen(
    environment: TftEnvironment,
    onSelectEnvironment: (TftEnvironment) -> Unit,
    comps: List<MetaComp>,
    onBack: () -> Unit,
    onOpenBuilder: (String?) -> Unit,
    onOpenComps: () -> Unit,
    onOpenComp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val data = rememberNativeCatalog() ?: run { NativeLoading(modifier); return }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("native_tools", Context.MODE_PRIVATE) }
    var selected by remember {
        val saved = runCatching { JSONObject(prefs.getString("finder", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        mutableStateOf(mapOf(
            "units" to saved.optJSONArray("units").strings().toSet(),
            "items" to saved.optJSONArray("items").strings().toSet(),
            "augs" to saved.optJSONArray("augs").strings().toSet(),
            "traits" to saved.optJSONArray("traits").strings().toSet(),
            "comps" to saved.optJSONArray("comps").strings().toSet()))
    }
    var contested by rememberSaveable {
        mutableStateOf(runCatching {
            JSONObject(prefs.getString("finder", "{}") ?: "{}").optBoolean("contested")
        }.getOrDefault(false))
    }
    fun toggle(kind: String, name: String) {
        selected = selected.toMutableMap().also { map ->
            map[kind] = if (name in map.getValue(kind)) map.getValue(kind) - name
            else map.getValue(kind) + name
        }
        prefs.edit().putString("finder", JSONObject().apply {
            selected.forEach { (k, v) -> put(k, JSONArray(v.toList())) }
            put("contested", contested)
        }.toString()).apply()
    }
    NativePage(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("← Home", color = WebTeal, fontSize = 15.sp, modifier = Modifier.clickable { onBack() })
            Text("·", color = WebMuted)
            Text("Comps", color = WebTeal, fontSize = 15.sp, modifier = Modifier.clickable { onOpenComps() })
            Text("·", color = WebMuted)
            Text("Team builder", color = WebTeal, fontSize = 15.sp,
                modifier = Modifier.clickable { onOpenBuilder(null) })
        }
        Spacer(Modifier.height(6.dp))
        WebH1("Solver — what do I play?")
        WebSub("Set 19 · Prismatic Tour · ${environment.label} · Tick your early units, components, items and augments and several lines are ranked by plain overlap — units first, then components that build into the board. You choose; nothing here reads your live game.")
        // Patch state is global (overhaul): the top-bar switch owns
        // LIVE/PBE for every screen, so the Solver no longer carries
        // its own toggle. PBE keeps its honesty label.
        if (environment == TftEnvironment.PBE) {
            WebNotice("PBE — small samples — stats still forming")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WebButton("✕ Clear selection", "ghost") {
                selected = mapOf("units" to emptySet(), "items" to emptySet(),
                    "augs" to emptySet(), "traits" to emptySet(), "comps" to emptySet())
                contested = false
                prefs.edit().remove("finder").apply()
            }
            WebButton((if (contested) "✓ " else "") + "Someone else is playing my line",
                if (contested) "gold" else "ghost") {
                contested = !contested
                prefs.edit().putString("finder", JSONObject().apply {
                    selected.forEach { (k, v) -> put(k, JSONArray(v.toList())) }
                    put("contested", contested)
                }.toString()).apply()
            }
        }
        Spacer(Modifier.height(12.dp))
        FinderSelector(data, "units", "Units you own", "Champions on your board or bench.",
            "Search champions…", selected.getValue("units")) { toggle("units", it) }
        FinderSelector(data, "traits", "Traits you are aiming for",
            "Matched against the traits each comp lists.", "Search traits…",
            selected.getValue("traits")) { toggle("traits", it) }
        FinderSelector(data, "comps", "Components you hold",
            "Matched against the recipes of each comp's board items — your components are the direction signal.",
            "Search components…", selected.getValue("comps")) { toggle("comps", it) }
        FinderSelector(data, "items", "Items you own",
            "Completed items count; board items and carousel priority are reported separately.",
            "Search items…", selected.getValue("items")) { toggle("items", it) }
        FinderSelector(data, "augs", "Augments you have", "Matched against each comp's listed augments.",
            "Search augments…", selected.getValue("augs")) { toggle("augs", it) }

        WebH2("Best matches")
        val envComps = remember(comps, environment) { comps.filter { it.environment == environment } }
        val total = selected.values.sumOf { it.size }
        if (total == 0) {
            WebNotice("What do I play? Tick what your spot already has — early units, components, items or augments — and several lines will be ranked by overlap, never one dictated answer.")
            return@NativePage
        }
        data class Scored(val comp: MetaComp, val boardUnits: List<String>, val boardItems: List<String>,
                          val units: List<String>, val items: List<String>, val augs: List<String>,
                          val traits: List<String>, val compsHeld: List<String>, val need: List<String>)
        // Remembered (Part B fluidity): ranking every comp (with catalogue
        // champion/item lookups per comp) was redone on every recomposition.
        val scored = remember(envComps, selected, contested, data) {
            envComps.map { comp ->
            val boardUnits = comp.hexPlacements.map { it.unitName }
            val boardItems = comp.hexPlacements.flatMap { it.items }.distinct()
            val compTraits = comp.traits.map {
                data.resolveTrait(it.replace(Regex("^\\d+\\s+"), ""))
            }
            Scored(comp, boardUnits, boardItems,
                boardUnits.filter { it in selected.getValue("units") ||
                    data.champion(it)?.optString("name")?.let { n -> n in selected.getValue("units") } == true },
                boardItems.filter { it in selected.getValue("items") },
                comp.augmentPriorities.filter { it in selected.getValue("augs") },
                compTraits.filter { it in selected.getValue("traits") },
                boardItems.flatMap { itemName ->
                    data.item(itemName)?.optJSONArray("combine").strings()
                }.distinct().filter { it in selected.getValue("comps") },
                comp.coreUnits.ifEmpty { boardUnits }.filter {
                    it !in selected.getValue("units") &&
                        data.champion(it)?.optString("name")?.let { n -> n in selected.getValue("units") } != true
                })
        }.filter { it.units.size + it.items.size + it.augs.size + it.traits.size + it.compsHeld.size > 0 }
            .sortedWith(compareBy<Scored> {
                    if (contested && contestedBand(it.comp) == "Very contested") 1 else 0 }
                .thenByDescending { it.units.size }
                .thenByDescending { it.compsHeld.size }
                .thenByDescending { it.items.size }.thenByDescending { it.augs.size }
                .thenByDescending { it.traits.size }
                .thenBy { if (it.comp.avgPlacement > 0) it.comp.avgPlacement else 99.0 }
                .thenBy { it.comp.title })
        }
        if (scored.isEmpty()) {
            WebNotice("No ${environment.label} comp overlaps with that selection yet.")
            return@NativePage
        }
        val shown = scored.take(20)
        WebMutedText("Several lines to consider, ranked by units matched, then components that build into the board, board items, augments and listed traits — plain overlap counts, no hidden score and no fake win % (overlap is Calculated; comp stats keep their Match sample label)." +
            (if (contested) " Very contested lines are pushed down because you said your line is taken." else "") +
            " Showing ${shown.size} of ${scored.size} comps with at least one match (${environment.label})." +
            if (envComps.none { it.augmentPriorities.isNotEmpty() })
                " Augment lists are not in this environment's comp data, so augment matches cannot show here." else "",
            Modifier.padding(bottom = 10.dp))
        shown.forEachIndexed { fitIndex, result ->
            val comp = result.comp
            WebCard(borderColor = if (fitIndex == 0) WebGold else WebLine) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(comp.title, color = WebText, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).clickable { onOpenComp(comp.id) })
                    WebPill(comp.tier.pillLabel, WebGold, WebGold)
                }
                // Website solver fit labels (.rb-fit row): top result is
                // BEST FIT with a gold card border, the next two ALSO
                // WORKS, and very contested lines carry AVOID. The app
                // showed none of these, so its results looked plainer
                // than the site's for the same ranking.
                val fitPills = buildList {
                    when {
                        fitIndex == 0 -> add(Triple("\u2605 BEST FIT", WebGold, Color(0xFF1A1200)))
                        fitIndex < 3 -> add(Triple("ALSO WORKS", WebTeal, WebTeal))
                    }
                    if (contestedBand(comp) == "Very contested") {
                        add(Triple("\u26a0 AVOID \u2014 very contested", Color(0xFFF472B6), Color(0xFFF472B6)))
                    }
                }
                if (fitPills.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        fitPills.forEach { (label, accent, fg) ->
                            val isBest = label.startsWith("\u2605")
                            Box(
                                Modifier.clip(RoundedCornerShape(999.dp))
                                    .background(if (isBest) WebGold else accent.copy(alpha = 0.15f))
                                    .border(1.dp, accent, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    label,
                                    color = if (isBest) fg else accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.4.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                WebCardMeta("${comp.playstyle} · " + if (comp.hasRealStats)
                    "avg ${comp.avgPlacement} · top 4 ${comp.top4Rate}% · win ${comp.winRate}% · pick ${comp.pickRate}%"
                else "stats forming")
                WebCardMeta(compTrustText(comp))
                Text("${result.units.size} of ${result.boardUnits.size} units · ${result.compsHeld.size} component${if (result.compsHeld.size == 1) "" else "s"} that build in · ${result.items.size} of ${result.boardItems.size} board items · ${result.augs.size} augment${if (result.augs.size == 1) "" else "s"} · ${result.traits.size} listed trait${if (result.traits.size == 1) "" else "s"} · Contested: ${contestedBand(comp)}",
                    color = WebMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp))
                run {
                    val why = listOfNotNull(
                        if (result.units.isNotEmpty()) "you own ${result.units.size} of its units" else null,
                        if (result.compsHeld.isNotEmpty()) "your components build into this board" else null,
                        if (result.items.isNotEmpty()) "you hold ${result.items.size} board item(s)" else null,
                        if (result.augs.isNotEmpty()) "augment match" else null
                    ).joinToString(" · ").ifBlank { "trait overlap" }
                    WebCardMeta("Why it fits: $why [Calculated]")
                    val compItems = result.boardItems.filter { itemName ->
                        data.item(itemName)?.optJSONArray("combine").strings()
                            .any { it in result.compsHeld }
                    }
                    if (compItems.isNotEmpty()) {
                        WebCardMeta("Your components (${result.compsHeld.joinToString(", ")}) build into: ${compItems.joinToString(", ")}")
                    }
                    val lockedNeed = result.need.mapNotNull { data.unlockFor(it) }
                    if (lockedNeed.isNotEmpty()) {
                        WebCardMeta("🔓 Unlock warning: " + lockedNeed.joinToString(" · ") { u ->
                            "${u.name} (${u.condition} " +
                                (u.level?.let { "Level $it required." } ?: "No level gate.") + ")"
                        })
                    }
                    val pivots = envComps.filter { o ->
                        o.id != comp.id && (o.carryName == comp.carryName && comp.carryName.isNotBlank() ||
                            o.coreUnits.count { it in comp.coreUnits } >= 4)
                    }.sortedByDescending { o -> o.coreUnits.count { it in comp.coreUnits } }.take(3)
                    if (contestedBand(comp) == "Very contested" || contestedBand(comp) == "Contested") {
                        WebCardMeta("⚠️ Contested (${contestedBand(comp).lowercase()}, from pick rate)" +
                            if (pivots.isNotEmpty()) " — pivot: ${pivots.joinToString(" · ") { it.title }}" else "")
                    } else if (pivots.isNotEmpty()) {
                        WebCardMeta("Pivot if taken: ${pivots.joinToString(" · ") { it.title }}")
                    }
                }
                if (result.units.isNotEmpty()) WebCardMeta("Units you have: " + result.units.joinToString(", "))
                if (result.compsHeld.isNotEmpty()) WebCardMeta("Your components build into this board: " + result.compsHeld.joinToString(", "))
                if (result.items.isNotEmpty()) WebCardMeta("Board items you have: " + result.items.joinToString(", "))
                if (result.augs.isNotEmpty()) WebCardMeta("Augments you have: " + result.augs.joinToString(", "))
                if (result.traits.isNotEmpty()) WebCardMeta("Listed traits you picked: " +
                    result.traits.joinToString(", ") { data.traitDisplay(it) })
                WebCardMeta(if (result.need.isNotEmpty()) "Still need: " + result.need.joinToString(", ")
                    else "You have every core unit.")
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    comp.hexPlacements.take(9).forEach { placement ->
                        WebThumb(data.icon("champ", placement.unitName), placement.unitName,
                            34.dp, 8.dp, webCostColor(placement.cost),
                            locked = data.unlockFor(placement.unitName) != null)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WebButton("Open comp", "teal", Modifier.weight(1f)) { onOpenComp(comp.id) }
                    WebButton("🧩 Builder", "ghost", Modifier.weight(1f)) { onOpenBuilder(comp.id) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FinderSelector(data: NativeCatalog, kind: String, title: String, desc: String,
                           placeholder: String, selected: Set<String>,
                           onToggle: (String) -> Unit) {
    var q by rememberSaveable(kind) { mutableStateOf("") }
    data class Option(val name: String, val label: String, val sub: String, val icon: String?)
    // Remembered (Part B fluidity): building options sorts/maps the whole
    // catalogue and resolves an icon URL per entry; it was redone on every
    // recomposition (every keystroke and toggle in this selector).
    val options = remember(data, kind) { when (kind) {
        "units" -> data.champions.sortedWith(
            compareBy<JSONObject> { it.optInt("cost") }.thenBy { it.optString("name") })
            .map { Option(it.optString("name"), it.optString("name"),
                "${it.optInt("cost")}-cost", data.icon("champ", it.optString("name"))) }
        "items" -> data.items.sortedBy { it.optString("name") }.map {
            Option(it.optString("name"), it.optString("name"),
                itemCategoryLabel(itemCategory(it)), data.icon("item", it.optString("name")))
        }
        "augs" -> data.augments.sortedBy { it.optString("name") }.map {
            Option(it.optString("name"), it.optString("name"), it.optString("tier"),
                data.icon("aug", it.optString("name")))
        }
        "comps" -> data.items.filter {
            it.optJSONArray("combine").strings().isEmpty() &&
                it.optJSONArray("into").strings().isNotEmpty()
        }.map { it.optString("name") }.plus(
            listOf("Spatula", "Frying Pan").filter { data.item(it) != null })
            .distinct().sorted().map {
                Option(it, it, "component", data.icon("item", it))
            }
        else -> data.traitNames.map {
            Option(it, data.traitDisplay(it), data.traitBreakpoints(it), data.icon("trait", it))
        }
    } }
    var open by rememberSaveable(kind) { mutableStateOf(false) }
    WebCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().clickable { open = !open }) {
            Text(if (open) "▾" else "▸", color = WebGold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            WebCardTitle(title); WebPill("${selected.size} selected")
        }
        if (!open) return@WebCard
        WebCardMeta(desc)
        Spacer(Modifier.height(10.dp))
        WebSearch(q, placeholder, { q = it })
        val filtered = remember(options, q, selected) {
            options.filter {
                q.isBlank() || it.name.contains(q, true) || it.label.contains(q, true)
            }.sortedWith(compareByDescending<Option> { it.name in selected }.thenBy { it.name })
        }
        val shown = filtered.take(60)
        if (shown.isEmpty()) WebMutedText("Nothing matches that search.")
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEach { option ->
                WebChip(option.label, selected = option.name in selected, iconUrl = option.icon) {
                    onToggle(option.name)
                }
            }
        }
        if (filtered.size > shown.size) WebMutedText(
            "Showing ${shown.size} of ${filtered.size} — search to narrow the list. Selected ones always come first.",
            Modifier.padding(top = 8.dp))
    }
}
