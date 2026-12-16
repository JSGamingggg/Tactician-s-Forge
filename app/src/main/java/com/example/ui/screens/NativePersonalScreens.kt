package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.data.model.MetaComp
import com.example.data.model.hasRealStats
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/* Personal bundle + daily game + tier-list builder (15 Dec 2026).
   Native equivalents of the website features: everything is derived from
   the comp/catalogue data already in the app or stored on this device
   (SharedPreferences). No accounts, no backend, no website links,
   no invented stats — "played in comps" counts are board counts. */

private fun prefs(context: Context) =
    context.getSharedPreferences("tf_personal", Context.MODE_PRIVATE)

private fun playstyleCategory(comp: MetaComp): String {
    val s = comp.playstyle.lowercase(Locale.US)
    return when {
        "reroll" in s || "slow roll" in s -> "Reroll"
        "fast 9" in s -> "Fast 9"
        "fast 8" in s -> "Fast 8"
        "standard" in s -> "Standard"
        comp.playstyle.isNotBlank() -> comp.playstyle
        else -> "Not stated"
    }
}

private fun shareText(context: Context, text: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share"))
    }
}

/* ---------- Early-game stage boards + playstyle/difficulty filters ---------- */

@Composable
fun NativeEarlyBoardsScreen(
    comps: List<MetaComp>,
    onBack: () -> Unit,
    onOpenComp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var stage by rememberSaveable { mutableStateOf("Stage 2 — opener") }
    var style by rememberSaveable { mutableStateOf("All playstyles") }
    var difficulty by rememberSaveable { mutableStateOf("Any difficulty") }
    val stageNum = stage.substringAfter("Stage ").take(1).toIntOrNull() ?: 2
    fun stageUnits(comp: MetaComp): List<String> {
        if (stageNum == 2) return comp.earlyUnits
        val units = comp.earlyUnits.toMutableList()
        var matched = false
        comp.levelGuideStages.forEach { step ->
            val m = Regex("Stage (\\d)").find(step.stageTiming)
            val n = m?.groupValues?.get(1)?.toIntOrNull()
            if (n != null && n in 3..stageNum) {
                matched = true
                step.units.forEach { if (it !in units) units.add(it) }
            }
        }
        return if (matched && units.isNotEmpty()) units.take(10)
        else comp.coreUnits.take(if (stageNum == 3) 6 else 8)
    }
    val styles = listOf("All playstyles") + comps.map { playstyleCategory(it) }.distinct().sorted()
    val difficulties = listOf("Any difficulty") +
        listOf("EASY", "MEDIUM", "HARD").filter { d -> comps.any { it.difficulty == d } }
            .map { it.lowercase(Locale.US).replaceFirstChar { c -> c.uppercase() } } +
        if (comps.any { it.difficulty.isBlank() }) listOf("Difficulty not stated") else emptyList()
    val shown = comps.filter { comp ->
        stageUnits(comp).isNotEmpty() &&
            (style == "All playstyles" || playstyleCategory(comp) == style) &&
            when (difficulty) {
                "Any difficulty" -> true
                "Difficulty not stated" -> comp.difficulty.isBlank()
                else -> comp.difficulty.equals(difficulty, ignoreCase = true)
            }
    }.sortedWith(compareBy<MetaComp> { listOf("S","A","B","C","X").indexOf(it.tier.name).let { i -> if (i < 0) 9 else i } }
        .thenBy { if (it.hasRealStats) it.avgPlacement else 99.0 })
    NativePage(modifier) {
        WebBack("← Home", onBack)
        WebH1("Early-game boards — Stage $stageNum")
        WebSub("What to play at each stage, taken from each comp's own early board and level guide. Playstyle is read from the comp's own label; difficulty is only shown where the data states it.")
        WebSelect("Stage", stage,
            listOf("Stage 2 — opener", "Stage 3 — stabilise", "Stage 4 — roll / level"),
            { stage = it })
        Spacer(Modifier.height(8.dp))
        TwoPersonalFields(
            { m -> WebSelect("Playstyle", style, styles, { style = it }, m) },
            { m -> WebSelect("Difficulty", difficulty, difficulties, { difficulty = it }, m) })
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) WebNotice("No comps match that stage and those filters.")
        shown.forEach { comp ->
            WebCard(onClick = { onOpenComp(comp.id) }) {
                WebCardTitle("${comp.title} · ${comp.tier.name}-tier")
                WebCardMeta("${playstyleCategory(comp)} · ${comp.playstyle}" +
                    if (comp.hasRealStats) " · avg ${comp.avgPlacement} · top 4 ${comp.top4Rate}%" else " · stats forming")
                WebCardMeta(compTrustText(comp))
                Spacer(Modifier.height(6.dp))
                WebBody(stageUnits(comp).joinToString(" · "))
            }
        }
    }
}

@Composable
private fun TwoPersonalFields(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.weight(1f)); second(Modifier.weight(1f))
    }
}

/* ---------- Daily game (champion + item/augment, local streak) ---------- */

private fun dailyHash(text: String): Long {
    var h = 2166136261L
    for (ch in text) {
        h = h xor ch.code.toLong()
        h = (h * 16777619L) and 0xFFFFFFFFL
    }
    return h
}

private fun dateKey(offsetDays: Int = 0): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, offsetDays)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

private data class GearEntry(val name: String, val kind: String, val tier: String, val combine: List<String>)

private fun gearPool(data: NativeCatalog): List<GearEntry> {
    val items = data.items.filter {
        it.optJSONArray("combine").strings().size == 2 || it.optBoolean("artifact")
    }.map {
        GearEntry(it.optString("name"), "Item",
            if (it.optBoolean("artifact")) "Artifact" else "Completed item",
            it.optJSONArray("combine").strings())
    }
    val augs = data.augments.map {
        GearEntry(it.optString("name"), "Augment", it.optString("tier"), emptyList())
    }
    return (items + augs).sortedBy { it.name }
}

@Composable
fun NativeDailyScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val data = rememberNativeCatalog() ?: run { NativeLoading(modifier); return }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var mode by rememberSaveable { mutableStateOf("champ") }
    var guess by rememberSaveable { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val today = dateKey()
    val store = remember(refresh) {
        runCatching { JSONObject(prefs(context).getString("daily", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
    }
    fun modeState(): JSONObject {
        val existing = store.optJSONObject(mode)
        if (existing == null || existing.optString("date") != today) {
            val fresh = JSONObject().apply {
                put("date", today); put("guesses", JSONArray())
                put("done", false); put("won", false)
                put("streak", existing?.optInt("streak") ?: 0)
                put("best", existing?.optInt("best") ?: 0)
                put("lastWin", existing?.optString("lastWin") ?: "")
            }
            store.put(mode, fresh)
            prefs(context).edit().putString("daily", store.toString()).apply()
            return fresh
        }
        return existing
    }
    val ms = modeState()
    val guesses = ms.optJSONArray("guesses").strings()
    val champs = data.champions.sortedBy { it.optString("name") }
    val gear = gearPool(data)
    val poolNames = if (mode == "champ") champs.map { it.optString("name") } else gear.map { it.name }
    val answerName = if (poolNames.isEmpty()) "" else
        poolNames[(dailyHash("tf-daily-$mode-19-$today") % poolNames.size).toInt()]
    fun feedback(name: String): Pair<String, String> {
        // returns square to detail line
        if (mode == "champ") {
            val g = data.champion(name); val a = data.champion(answerName)
            if (g == null || a == null) return "⬛" to name
            val shared = g.optJSONArray("traits").strings()
                .filter { it in a.optJSONArray("traits").strings() }
            val costHint = when {
                g.optInt("cost") == a.optInt("cost") -> "same cost"
                a.optInt("cost") > g.optInt("cost") -> "answer costs more"
                else -> "answer costs less"
            }
            val square = when {
                name == answerName -> "🟩"
                shared.isNotEmpty() || g.optInt("cost") == a.optInt("cost") -> "🟨"
                else -> "⬛"
            }
            return square to "${g.optInt("cost")} cost · $costHint" +
                if (shared.isNotEmpty()) " · shared traits: ${shared.joinToString(", ")}"
                else " · no shared traits"
        }
        val g = gear.firstOrNull { it.name == name }
        val a = gear.firstOrNull { it.name == answerName }
        if (g == null || a == null) return "⬛" to name
        val shared = g.combine.filter { it in a.combine }
        val square = when {
            name == answerName -> "🟩"
            g.kind == a.kind || shared.isNotEmpty() -> "🟨"
            else -> "⬛"
        }
        return square to "${g.kind} · ${g.tier}" +
            (if (g.kind == a.kind) " · same kind" else " · different kind") +
            (if (g.tier == a.tier) " · same tier" else "") +
            if (shared.isNotEmpty()) " · shared component: ${shared.joinToString(", ")}" else ""
    }
    val done = ms.optBoolean("done"); val won = ms.optBoolean("won")
    val share = "Tactician's Forge Daily ${if (mode == "champ") "Champion" else "Gear"} $today — " +
        "${if (won) guesses.size else "X"}/6 ${guesses.joinToString("") { feedback(it).first }} " +
        "· streak ${ms.optInt("streak")}"
    NativePage(modifier) {
        WebBack("← Home", onBack)
        WebH1("Daily game")
        WebSub("One champion and one piece of gear a day, from the current set. Six guesses each. Streaks stay on this device — no account.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WebChip("Champion", selected = mode == "champ") { mode = "champ"; guess = "" }
            WebChip("Item / augment", selected = mode == "gear") { mode = "gear"; guess = "" }
        }
        Spacer(Modifier.height(12.dp))
        WebCard {
            WebCardTitle(if (mode == "champ") "Guess today's champion" else "Guess today's item or augment")
            WebCardMeta("$today · Guess ${minOf(guesses.size + if (done) 0 else 1, 6)} of 6 · " +
                "Streak ${ms.optInt("streak")} · Best ${ms.optInt("best")}")
            Spacer(Modifier.height(8.dp))
            guesses.forEach { name ->
                val (square, detail) = feedback(name)
                WebBody("$square $name")
                WebMutedText(detail, Modifier.padding(bottom = 8.dp))
            }
            if (done) {
                WebBody(if (won) "🎉 Got it in ${guesses.size}!" else "Out of guesses.")
                WebMutedText("Today's answer was $answerName. Come back tomorrow for a new one.")
                Spacer(Modifier.height(10.dp))
                WebButton("Copy share text", "gold", Modifier.fillMaxWidth()) {
                    clipboard.setText(AnnotatedString(share))
                }
                Spacer(Modifier.height(8.dp))
                WebButton("Share", "ghost", Modifier.fillMaxWidth()) { shareText(context, share) }
                Spacer(Modifier.height(8.dp))
                WebMutedText(share)
            } else {
                WebSelect("Your guess", guess.ifBlank { "Pick a name…" },
                    poolNames.filter { it !in guesses }, { guess = it }, searchable = true)
                Spacer(Modifier.height(10.dp))
                WebButton("Guess", "gold", Modifier.fillMaxWidth()) {
                    val hit = poolNames.firstOrNull { it.equals(guess, ignoreCase = true) }
                    if (hit != null && hit !in guesses) {
                        val arr = JSONArray(); (guesses + hit).forEach { arr.put(it) }
                        ms.put("guesses", arr)
                        if (hit == answerName) {
                            ms.put("done", true); ms.put("won", true)
                            val streak = if (ms.optString("lastWin") == dateKey(-1))
                                ms.optInt("streak") + 1 else 1
                            ms.put("streak", streak); ms.put("lastWin", today)
                            ms.put("best", maxOf(ms.optInt("best"), streak))
                        } else if (guesses.size + 1 >= 6) {
                            ms.put("done", true); ms.put("won", false); ms.put("streak", 0)
                        }
                        store.put(mode, ms)
                        prefs(context).edit().putString("daily", store.toString()).apply()
                        guess = ""; refresh++
                    }
                }
            }
        }
        WebMutedText("The daily answer is picked from the current set catalogue and changes at midnight on your device. Nothing is sent anywhere.")
    }
}

/* ---------- Tier-list builder (local, share text/image) ---------- */

private val TIER_ROWS = listOf("S", "A", "B", "C", "D")

@Composable
fun NativeTierBuilderScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val data = rememberNativeCatalog() ?: run { NativeLoading(modifier); return }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var type by rememberSaveable { mutableStateOf("Champions") }
    var selected by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val typeKey = when (type) { "Items" -> "items"; "Augments" -> "augments"; else -> "champs" }
    val pool = when (typeKey) {
        "items" -> data.items.map { it.optString("name") }.sorted()
        "augments" -> data.augments.map { it.optString("name") }.sorted()
        else -> data.champions.map { it.optString("name") }.sorted()
    }
    val all = remember(refresh) {
        runCatching { JSONObject(prefs(context).getString("tierbuilder", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
    }
    val state = all.optJSONObject(typeKey) ?: JSONObject().also { all.put(typeKey, it) }
    fun tierNames(tier: String): List<String> =
        state.optJSONArray(tier).strings().filter { it in pool }
    fun save() {
        prefs(context).edit().putString("tierbuilder", all.toString()).apply()
        refresh++
    }
    fun place(name: String, tier: String?) {
        TIER_ROWS.forEach { t ->
            val kept = tierNames(t).filter { it != name }
            state.put(t, JSONArray().apply { kept.forEach { put(it) } })
        }
        if (tier != null) {
            val row = tierNames(tier) + name
            state.put(tier, JSONArray().apply { row.forEach { put(it) } })
        }
        selected = ""; save()
    }
    val placed = TIER_ROWS.flatMap { tierNames(it) }.toSet()
    val unranked = pool.filter { it !in placed && (query.isBlank() || it.contains(query, true)) }
    NativePage(modifier) {
        WebBack("← Home", onBack)
        WebH1("Tier-list builder")
        WebSub("Your own S–D list for champions, items or augments. Tap a name, then tap a tier. Saved on this device — no account.")
        WebSelect("List type", type, listOf("Champions", "Items", "Augments"),
            { type = it; selected = "" })
        Spacer(Modifier.height(8.dp))
        WebSearch(query, "Search unranked…", { query = it })
        if (selected.isNotBlank()) WebBody("Placing $selected — tap a tier row.")
        else WebMutedText("Tap a name below (or in a tier) to pick it up.")
        Spacer(Modifier.height(8.dp))
        TIER_ROWS.forEach { tier ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp))
                    .background(WebCard).border(1.dp, WebLine, RoundedCornerShape(12.dp))
                    .clickable { if (selected.isNotBlank()) place(selected, tier) }
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(WebGold),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Text(tier, color = Color(0xFF0A1128), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(Modifier.weight(1f)) {
                    val names = tierNames(tier)
                    if (names.isEmpty()) WebMutedText("Empty — tap here to place the selected name")
                    else names.forEach { name ->
                        Text(name, color = if (selected == name) WebGold else WebText,
                            fontSize = 14.sp, modifier = Modifier.fillMaxWidth()
                                .clickable { selected = if (selected == name) "" else name }
                                .padding(vertical = 4.dp))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WebButton("Remove selected", "ghost", Modifier.weight(1f)) {
                if (selected.isNotBlank()) place(selected, null)
            }
            WebButton("Clear list", "ghost", Modifier.weight(1f)) {
                TIER_ROWS.forEach { state.put(it, JSONArray()) }
                selected = ""; save()
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WebButton("Copy share text", "gold", Modifier.weight(1f)) {
                val text = buildString {
                    append("My TFT $type tier list\n")
                    TIER_ROWS.forEach { t ->
                        append("$t: ${tierNames(t).joinToString(" · ").ifBlank { "—" }}\n")
                    }
                    append("Tactician's Forge")
                }
                clipboard.setText(AnnotatedString(text))
            }
            WebButton("Share image", "gold", Modifier.weight(1f)) {
                shareTierImage(context, type, TIER_ROWS.associateWith { tierNames(it) })
            }
        }
        WebH2("Unranked (${unranked.size})")
        unranked.take(120).forEach { name ->
            Text(name, color = if (selected == name) WebGold else WebText, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth()
                    .clickable { selected = if (selected == name) "" else name }
                    .padding(vertical = 6.dp))
        }
        if (unranked.size > 120) WebMutedText("Showing the first 120 — search to narrow it down.")
    }
}

private fun shareTierImage(context: Context, type: String, tiers: Map<String, List<String>>) {
    runCatching {
        val width = 1080; val rowH = 150; val height = 180 + TIER_ROWS.size * rowH + 70
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.rgb(10, 17, 40)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = android.graphics.Color.rgb(245, 196, 81); paint.textSize = 52f
        paint.isFakeBoldText = true
        canvas.drawText("My TFT $type tier list", 48f, 84f, paint)
        paint.isFakeBoldText = false; paint.textSize = 32f
        paint.color = android.graphics.Color.rgb(174, 186, 221)
        canvas.drawText("Tactician's Forge", 48f, 136f, paint)
        TIER_ROWS.forEachIndexed { i, tier ->
            val y = 180f + i * rowH
            paint.color = android.graphics.Color.rgb(245, 196, 81)
            canvas.drawRect(48f, y, 158f, y + rowH - 18f, paint)
            paint.color = android.graphics.Color.rgb(10, 17, 40); paint.textSize = 64f
            paint.isFakeBoldText = true
            canvas.drawText(tier, 82f, y + 88f, paint)
            paint.isFakeBoldText = false; paint.textSize = 30f
            paint.color = android.graphics.Color.rgb(238, 242, 255)
            val names = tiers[tier].orEmpty().joinToString(" · ").ifBlank { "—" }
            var line = ""; var ly = y + 48f
            names.split(" ").forEach { word ->
                if (paint.measureText("$line $word") > width - 280f && line.isNotBlank()) {
                    if (ly <= y + rowH - 30f) canvas.drawText(line, 198f, ly, paint)
                    ly += 40f; line = word
                } else line = if (line.isBlank()) word else "$line $word"
            }
            if (line.isNotBlank() && ly <= y + rowH - 20f) canvas.drawText(line, 198f, ly, paint)
        }
        val file = File(context.cacheDir, "tacticians-forge-tier-list.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            setType("image/png")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share tier list"))
    }.onFailure {
        val text = buildString {
            append("My TFT $type tier list\n")
            TIER_ROWS.forEach { t -> append("$t: ${tiers[t].orEmpty().joinToString(" · ")}\n") }
        }
        shareText(context, text)
    }
}

/* ---------- Personal tools: slam helper, played-in-comps, favourite
   patch diffs, local export/import ---------- */

@Composable
fun NativePersonalToolsScreen(
    comps: List<MetaComp>,
    favouriteIds: Set<String>,
    onToggleFavourite: (MetaComp) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val data = rememberNativeCatalog() ?: run { NativeLoading(modifier); return }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var have by remember { mutableStateOf<List<String>>(emptyList()) }
    var bisChamp by rememberSaveable { mutableStateOf("") }
    var bisItem by rememberSaveable { mutableStateOf("") }
    var importText by rememberSaveable { mutableStateOf("") }
    var importNote by rememberSaveable { mutableStateOf("") }

    val champItems = mutableMapOf<String, MutableMap<String, Int>>()
    val itemHolders = mutableMapOf<String, MutableMap<String, Int>>()
    val itemCompCount = mutableMapOf<String, Int>()
    val itemFavCount = mutableMapOf<String, Int>()
    comps.forEach { comp ->
        val seen = mutableSetOf<String>()
        comp.hexPlacements.forEach { hex ->
            hex.items.forEach { item ->
                if (data.item(item) == null) return@forEach
                val cm = champItems.getOrPut(hex.unitName) { mutableMapOf() }
                cm[item] = (cm[item] ?: 0) + 1
                val im = itemHolders.getOrPut(item) { mutableMapOf() }
                im[hex.unitName] = (im[hex.unitName] ?: 0) + 1
                if (seen.add(item)) {
                    itemCompCount[item] = (itemCompCount[item] ?: 0) + 1
                    if (comp.id in favouriteIds) itemFavCount[item] = (itemFavCount[item] ?: 0) + 1
                }
            }
        }
    }
    fun topCounts(map: Map<String, Int>?): List<Pair<String, Int>> =
        map.orEmpty().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
            .thenBy { it.key }).take(6).map { it.key to it.value }

    NativePage(modifier) {
        WebBack("← Home", onBack)
        WebH1("Personal tools")
        WebSub("Slam helper, played-in-comps lookups, what changed for your favourites, and local backup — all on this device, no account.")

        // Slam helper
        WebCard {
            WebCardTitle("🧰 Component slam helper")
            WebCardMeta("Tap + for each component you hold. Items you can slam now come first, ranked by favourite comps then listed comps that play them. “Flexible slam” = played in 5+ listed comps, safe to build early; “comp-specific” = played in one listed comp, hold the components unless you are on that line. Counts are boards, not performance stats.")
            Spacer(Modifier.height(10.dp))
            val componentNames = data.items.filter {
                it.optJSONArray("combine").strings().isEmpty() &&
                    it.optJSONArray("into").strings().isNotEmpty()
            }.map { it.optString("name") } +
                listOf("Spatula", "Frying Pan").filter { data.item(it) != null }
            componentNames.distinct().forEach { name ->
                val count = have.count { it == name }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WebThumb(data.icon("item", name), name)
                    Text(name, color = WebText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    WebChip("−") {
                        val i = have.indexOf(name)
                        if (i >= 0) have = have.toMutableList().also { it.removeAt(i) }
                    }
                    Text(count.toString(), color = WebGold, fontWeight = FontWeight.Bold)
                    WebChip("+") { if (have.size < 20) have = have + name }
                }
            }
            val counts = have.groupingBy { it }.eachCount()
            val can = mutableListOf<String>(); val oneAway = mutableListOf<Pair<String, String>>()
            data.items.forEach { item ->
                val combine = item.optJSONArray("combine").strings()
                if (combine.size != 2) return@forEach
                val need = combine.groupingBy { it }.eachCount()
                var missing = 0; var missingName = ""
                need.forEach { (n, c) ->
                    val short = c - (counts[n] ?: 0)
                    if (short > 0) { missing += short; missingName = n }
                }
                if (missing == 0) can.add(item.optString("name"))
                else if (missing == 1) oneAway.add(item.optString("name") to missingName)
            }
            val rank = compareByDescending<String> { itemFavCount[it] ?: 0 }
                .thenByDescending { itemCompCount[it] ?: 0 }.thenBy { it }
            fun note(item: String): String {
                val fav = itemFavCount[item] ?: 0; val total = itemCompCount[item] ?: 0
                val flex = when {
                    total >= 5 -> " · flexible slam"
                    total == 1 -> " · comp-specific — hold unless you are on that line"
                    else -> ""
                }
                return when {
                    fav > 0 -> " · ★ $fav favourite comp${if (fav == 1) "" else "s"}"
                    total > 0 -> " · $total listed comp${if (total == 1) "" else "s"}"
                    else -> ""
                } + flex
            }
            Spacer(Modifier.height(8.dp))
            if (can.isEmpty()) WebMutedText("Nothing completable yet — add two components that pair up.")
            else {
                WebBody("Slam now:")
                can.sortedWith(rank).forEach { WebMutedText("• $it${note(it)}") }
            }
            if (oneAway.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                WebBody("One component away:")
                oneAway.sortedWith(compareBy(rank) { it.first }).take(12)
                    .forEach { (item, missing) -> WebMutedText("• $item · +$missing${note(item)}") }
            }
        }

        // Lite best-in-slot, labelled played-in-comps
        WebCard {
            WebCardTitle("Played in current comps")
            WebCardMeta("Items actually played on a champion, and champions holding an item, across the listed comp boards — a count of boards, not a performance stat.")
            Spacer(Modifier.height(10.dp))
            WebSelect("Champion", bisChamp.ifBlank { "Pick a champion…" },
                data.champions.map { it.optString("name") }.sorted(),
                { bisChamp = it }, searchable = true)
            topCounts(champItems[bisChamp]).forEach { (item, n) ->
                WebMutedText("• $item · $n board${if (n == 1) "" else "s"}")
            }
            Spacer(Modifier.height(10.dp))
            WebSelect("Item", bisItem.ifBlank { "Pick an item…" },
                data.items.map { it.optString("name") }.sorted(),
                { bisItem = it }, searchable = true)
            topCounts(itemHolders[bisItem]).forEach { (unit, n) ->
                WebMutedText("• $unit · $n board${if (n == 1) "" else "s"}")
            }
        }

        // Favourite patch diffs
        WebCard {
            WebCardTitle("What changed for my favourites")
            val favComps = comps.filter { it.id in favouriteIds }
            if (favComps.isEmpty()) {
                WebCardMeta("Star a comp and patch changes naming its units, items, augments or traits will be listed here.")
            } else {
                val entities = mutableSetOf<String>()
                favComps.forEach { comp ->
                    entities += comp.coreUnits
                    comp.hexPlacements.forEach { hex ->
                        entities += hex.unitName; entities += hex.items
                    }
                    entities += comp.augmentPriorities
                    entities += comp.traits.map { it.replace(Regex("^\\d+\\s+"), "") }
                }
                val diffs = data.guides.optJSONObject("patchDiffs")
                val matches = mutableListOf<String>()
                diffs?.keys()?.asSequence()?.sorted()?.forEach { key ->
                    diffs.optJSONObject(key)?.optJSONArray("changes").objects().forEach { change ->
                        val what = change.optString("what")
                        val subject = what.substringBefore("—").trim()
                        if (subject in entities ||
                            entities.any { it.isNotBlank() && what.startsWith(it, ignoreCase = true) }) {
                            matches.add("$key · $what: ${change.optString("before")} → ${change.optString("after")}")
                        }
                    }
                }
                if (matches.isEmpty()) WebBody("No listed patch change names anything in your favourite comps.")
                else matches.forEach { WebMutedText("• $it", Modifier.padding(bottom = 4.dp)) }
                Spacer(Modifier.height(8.dp))
                WebBody("Your favourite comps right now:")
                favComps.forEach { comp ->
                    WebMutedText("• ${comp.title} — ${comp.tier.name}-tier · ${comp.playstyle} · " +
                        (if (comp.hasRealStats) "avg ${comp.avgPlacement} · " else "stats forming · ") +
                        compTrustText(comp))
                }
            }
        }

        // Local export / import
        WebCard {
            WebCardTitle("Back up or move your data")
            WebCardMeta("Export favourite comps, your tier lists and daily streaks as a code, then import it on another device. Nothing is uploaded — the code is the data.")
            Spacer(Modifier.height(10.dp))
            val bundle = JSONObject().apply {
                put("app", "tacticians-forge"); put("v", 1)
                put("favs", JSONObject().put("comps", JSONArray().apply {
                    favouriteIds.forEach { put(it) }
                }))
                put("tierBuilder", runCatching {
                    JSONObject(prefs(context).getString("tierbuilder", "{}") ?: "{}")
                }.getOrDefault(JSONObject()))
                put("daily", runCatching {
                    JSONObject(prefs(context).getString("daily", "{}") ?: "{}")
                }.getOrDefault(JSONObject()))
            }
            val code = "TF1." + Base64.encodeToString(
                bundle.toString().toByteArray(Charsets.UTF_8),
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            WebButton("Copy export code", "gold", Modifier.fillMaxWidth()) {
                clipboard.setText(AnnotatedString(code))
            }
            Spacer(Modifier.height(10.dp))
            WebSearch(importText, "Paste an export code here to import…", { importText = it })
            WebButton("Import code", "gold", Modifier.fillMaxWidth()) {
                importNote = runCatching {
                    val trimmed = importText.trim()
                    val json = if (trimmed.startsWith("TF1.")) {
                        String(Base64.decode(trimmed.removePrefix("TF1."),
                            Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
                    } else trimmed
                    val dataIn = JSONObject(json)
                    require(dataIn.optString("app") == "tacticians-forge") { "not an export" }
                    var added = 0
                    val favIdsIn = dataIn.optJSONObject("favs")
                        ?.optJSONArray("comps").strings().orEmpty()
                    favIdsIn.forEach { id ->
                        val comp = comps.firstOrNull { it.id == id }
                        if (comp != null && id !in favouriteIds) {
                            onToggleFavourite(comp); added++
                        }
                    }
                    dataIn.optJSONObject("tierBuilder")?.let { incoming ->
                        val all = runCatching {
                            JSONObject(prefs(context).getString("tierbuilder", "{}") ?: "{}")
                        }.getOrDefault(JSONObject())
                        listOf("champs", "items", "augments").forEach { type ->
                            val inc = incoming.optJSONObject(type) ?: return@forEach
                            val existing = all.optJSONObject(type) ?: JSONObject()
                            TIER_ROWS.forEach { tier ->
                                val merged = existing.optJSONArray(tier).strings().toMutableList()
                                inc.optJSONArray(tier).strings().forEach { name ->
                                    if (TIER_ROWS.none { t ->
                                            existing.optJSONArray(t).strings().contains(name)
                                        } && name !in merged) merged.add(name)
                                }
                                existing.put(tier, JSONArray().apply { merged.forEach { put(it) } })
                            }
                            all.put(type, existing)
                        }
                        prefs(context).edit().putString("tierbuilder", all.toString()).apply()
                    }
                    "Imported: $added favourite comps added. Tier lists merged."
                }.getOrElse { "That import could not be read — check the code." }
            }
            if (importNote.isNotBlank()) {
                Spacer(Modifier.height(8.dp)); WebMutedText(importNote)
            }
            WebMutedText("Import merges: favourites you already have are kept, and anything no longer in the current set is skipped.")
        }
    }
}
