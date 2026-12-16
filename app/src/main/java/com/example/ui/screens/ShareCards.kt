package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import java.util.Locale

/* Share cards, game plan, first-10 path and positioning trainer
   (16 Dec 2026 £0 list). Native mirrors of the website features in
   app.js: all local/manual-input only, no live reading, no accounts,
   no invented stats. Share cards carry the board, the Team Planner
   code and the comp link so they work in Discord. */

internal data class ShareCard(
    val title: String,
    val sub: String,
    val units: List<String>,
    val traits: List<String>,
    val code: String,
    val url: String
)

internal fun compShareCard(comp: MetaComp): ShareCard {
    val stats = if (comp.hasRealStats)
        "avg ${String.format(Locale.US, "%.2f", comp.avgPlacement)} · ${comp.games} games (${sampleBand(comp)})"
    else "stats forming"
    return ShareCard(
        title = comp.title,
        sub = listOf("${comp.tier.name}-tier", comp.playstyle,
            "${comp.environment.label} · ${comp.patchTag.ifBlank { "patch unknown" }}", stats)
            .filter { it.isNotBlank() }.joinToString(" · "),
        units = comp.hexPlacements.map { hex ->
            hex.unitName + if (hex.items.isNotEmpty()) " (${hex.items.joinToString(", ")})" else ""
        },
        traits = comp.traits,
        code = comp.teamPlannerCode,
        url = "https://js-tft.co.uk/#/comp/${comp.id}"
    )
}

internal fun discordShareText(card: ShareCard): String = listOf(
    "**${card.title}**",
    card.sub,
    if (card.units.isNotEmpty()) "Units: " + card.units.joinToString(" · ") else "",
    if (card.traits.isNotEmpty()) "Traits: " + card.traits.joinToString(" · ") else "",
    if (card.code.isNotBlank()) "Team Planner code: `${card.code}`" else "",
    card.url
).filter { it.isNotBlank() }.joinToString("\n")

internal fun shareBoardImage(context: Context, card: ShareCard) {
    runCatching {
        fun wrap(text: String, max: Int): List<String> {
            val out = mutableListOf<String>(); var line = ""
            text.split(" ").forEach { w ->
                if (line.isNotBlank() && (line + " " + w).length > max) { out.add(line); line = w }
                else line = if (line.isBlank()) w else "$line $w"
            }
            if (line.isNotBlank()) out.add(line)
            return out
        }
        val lines = mutableListOf<Pair<String, String>>()
        wrap(card.units.joinToString(" · "), 52).forEach { lines.add("Units" to it) }
        if (card.traits.isNotEmpty())
            wrap(card.traits.joinToString(" · "), 52).forEach { lines.add("Traits" to it) }
        val width = 1080
        val height = 250 + lines.size * 46 + (if (card.code.isNotBlank()) 90 else 30) + 80
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.rgb(10, 17, 40)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = android.graphics.Color.rgb(245, 196, 81); paint.textSize = 50f
        paint.isFakeBoldText = true
        wrap(card.title, 34).take(2).forEachIndexed { i, l ->
            canvas.drawText(l, 48f, 82f + i * 56f, paint)
        }
        paint.isFakeBoldText = false; paint.textSize = 30f
        paint.color = android.graphics.Color.rgb(174, 186, 221)
        canvas.drawText(card.sub.take(64), 48f, 196f, paint)
        var y = 262f
        lines.forEach { (label, l) ->
            paint.color = android.graphics.Color.rgb(45, 212, 191); paint.textSize = 28f
            paint.isFakeBoldText = true
            canvas.drawText(label, 48f, y, paint)
            paint.isFakeBoldText = false; paint.textSize = 30f
            paint.color = android.graphics.Color.rgb(238, 242, 255)
            canvas.drawText(l, 190f, y, paint)
            y += 46f
        }
        if (card.code.isNotBlank()) {
            paint.color = android.graphics.Color.rgb(174, 186, 221); paint.textSize = 26f
            canvas.drawText("Team Planner code — paste in TFT:", 48f, y + 24f, paint)
            paint.color = android.graphics.Color.rgb(245, 196, 81); paint.textSize = 30f
            paint.isFakeBoldText = true
            canvas.drawText(card.code, 48f, y + 66f, paint)
            paint.isFakeBoldText = false
        }
        paint.color = android.graphics.Color.rgb(174, 186, 221); paint.textSize = 28f
        canvas.drawText("Tactician's Forge · js-tft.co.uk · no ads, no account", 48f, height - 36f, paint)
        val file = File(context.cacheDir, "tacticians-forge-board.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            setType("image/png")
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, discordShareText(card))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share board"))
    }
}

/* Game plan at a glance + pivot options: only fields the comp data
   already carries (opener/holder, carry + tank items, listed augments,
   contested band from pick rate, pivot comps by shared core units). */
internal fun pivotComps(comp: MetaComp, allComps: List<MetaComp>): List<MetaComp> {
    val mine = comp.coreUnits.toSet()
    return allComps.filter { it.id != comp.id && it.environment == comp.environment }
        .map { other ->
            Triple(other, other.coreUnits.count { it in mine },
                other.carryName.isNotBlank() && other.carryName == comp.carryName)
        }
        .filter { it.third || it.second >= 4 }
        .sortedWith(compareByDescending<Triple<MetaComp, Int, Boolean>> { it.second }
            .thenBy { if (it.first.avgPlacement > 0) it.first.avgPlacement else 99.0 })
        .take(3).map { it.first }
}

@Composable
internal fun GamePlanSection(comp: MetaComp, allComps: List<MetaComp>,
                             onOpenComp: (MetaComp) -> Unit = {}) {
    val carry = comp.hexPlacements.firstOrNull { it.unitName == comp.carryName }
        ?: comp.hexPlacements.firstOrNull { it.isCarry }
    val tank = comp.hexPlacements.filter { it != carry && it.items.isNotEmpty() }
        .minByOrNull { it.row }
    val pivots = pivotComps(comp, allComps)
    val rows = listOf(
        "Early board" to comp.earlyUnits.joinToString(", "),
        "Item holder" to if (comp.earlyItemHolder.isNotBlank())
            "${comp.earlyItemHolder} holds items until the carry lands" else "",
        "Carry" to (carry?.let { it.unitName +
            if (it.items.isNotEmpty()) " — " + it.items.joinToString(", ") else "" } ?: ""),
        "Tank" to (tank?.let { it.unitName +
            if (it.items.isNotEmpty()) " — " + it.items.joinToString(", ") else "" } ?: ""),
        "Augments listed" to comp.augmentPriorities.joinToString(", "),
        "Stages" to comp.levelGuideStages.joinToString(" → ") {
            it.levelLabel + if (it.stageTiming.isNotBlank()) " (${it.stageTiming})" else ""
        },
        "If contested" to (contestedBand(comp) +
            (if (comp.hasRealStats) " (pick rate ${String.format(Locale.US, "%.2f", comp.pickRate)}%)" else "") +
            if (pivots.isNotEmpty()) " — pivot to " + pivots.joinToString(", ") { it.title } +
                " (same carry or most of this board)"
            else " — no close pivot listed; play for top four rather than rolling to zero")
    ).filter { it.second.isNotBlank() }
    WebCard {
        WebCardTitle("🎯 Game plan at a glance")
        Spacer(Modifier.height(6.dp))
        rows.forEach { (label, text) ->
            Text("$label: $text", color = WebText, fontSize = 13.5.sp,
                lineHeight = 19.sp, modifier = Modifier.padding(vertical = 2.dp))
        }
        WebMutedText("Full stage-by-stage keep / add / remove is in the levelling guide below. " +
            "Nothing here is a live read of your game — it is this comp's listed plan.",
            Modifier.padding(top = 6.dp))
    }
    if (pivots.isNotEmpty()) {
        Text("Pivot options — if this comp is taken", color = WebGold, fontSize = 16.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
        WebMutedText("Comps that share this carry or most of this board, so the switch costs the fewest units:",
            Modifier.padding(bottom = 8.dp))
        pivots.forEach { other ->
            val shared = other.coreUnits.count { it in comp.coreUnits.toSet() }
            // Whole card taps through to that comp; roster icons show the army.
            WebCard(onClick = { onOpenComp(other) }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    WebCardTitle(other.title)
                    Text("›", color = WebGold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                WebCardMeta("${other.tier.name}-tier · " +
                    (if (other.hasRealStats)
                        "avg ${String.format(Locale.US, "%.2f", other.avgPlacement)} · ${other.games} games (${sampleBand(other)})"
                    else "stats forming") +
                    " · " + if (other.carryName.isNotBlank() && other.carryName == comp.carryName)
                        "same carry (${other.carryName})" else "$shared shared units")
                Spacer(Modifier.height(8.dp))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val roster = if (other.hexPlacements.isNotEmpty())
                        other.hexPlacements.take(9).map { Triple(it.unitName, it.cost,
                            it.isCarry || it.unitName.equals(other.carryName, ignoreCase = true)) }
                    else other.coreUnits.take(9).map { Triple(it, 1,
                        it.equals(other.carryName, ignoreCase = true)) }
                    roster.forEach { (unit, cost, isCarry) ->
                        ChampionFace(name = unit, cost = cost,
                            environment = other.environment, size = 34.dp, carry = isCarry)
                    }
                }
            }
        }
    }
}

/* Beginner first-10-games path: one system per game, local tick-off. */
private val FIRST10 = listOf(
    Triple("Game 1 — Gold first",
        "Hold gold to earn interest and do not roll every round. Mistake to avoid: spending below interest for a unit that does not make a pair.", "econ"),
    Triple("Game 2 — Pairs before traits",
        "Buy pairs of the same champion; a two-star unit beats a weak trait. Mistake to avoid: fielding five one-stars for a trait bonus.", ""),
    Triple("Game 3 — Slam items",
        "Combine two components into a finished item early instead of waiting for a perfect one. Mistake to avoid: holding components all game.", "tools"),
    Triple("Game 4 — One carry, one tank",
        "Put damage items on one carry and tank items on one frontline unit. Mistake to avoid: spreading items across the whole board.", "finder"),
    Triple("Game 5 — Augments set direction",
        "Read all three augment choices and pick the one that fits your items and units, not just the rarest colour.", ""),
    Triple("Game 6 — Level on time",
        "Level at the usual timings for your comp style instead of rolling at a low level. Mistake to avoid: levelling late with a weak board.", "leveling"),
    Triple("Game 7 — Position on purpose",
        "Tanks in front, carry behind, and move the carry away from the enemy carry's side.", "positioning"),
    Triple("Game 8 — Scout the lobby",
        "Check who else is buying your units. If your line is contested, plan a pivot early instead of forcing it.", "finder"),
    Triple("Game 9 — Pivot, do not force",
        "If your items or units point at a different comp, switch. Several good lines beat one forced line.", ""),
    Triple("Game 10 — One lesson per game",
        "After the game, name one decision you would change — gold, items, levelling or positioning — and fix only that next game.", "")
)

@Composable
internal fun First10Section(onOpenNative: (String) -> Unit, onOpenGuide: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("tf_personal", Context.MODE_PRIVATE) }
    var done by remember {
        mutableStateOf(runCatching {
            JSONArray(prefs.getString("first10", "[]") ?: "[]").let { arr ->
                (0 until arr.length()).map { arr.optInt(it) }.toSet()
            }
        }.getOrDefault(emptySet()))
    }
    WebCard {
        WebCardTitle("🔰 Your first 10 games — one lesson per game")
        WebCardMeta("Tick each game off as you play it. Progress is saved on this device only — no account. ${done.size} of 10 done.")
        FIRST10.forEachIndexed { i, (title, body, target) ->
            Spacer(Modifier.height(10.dp))
            Text(title, color = WebText, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            WebMutedText(body, Modifier.padding(vertical = 3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WebButton(if (i in done) "✓ Done" else "Tick off",
                    if (i in done) "gold" else "ghost") {
                    done = if (i in done) done - i else done + i
                    prefs.edit().putString("first10",
                        JSONArray(done.toList()).toString()).apply()
                }
                if (target in listOf("builder", "finder", "tools"))
                    WebButton("Open →", "teal") { onOpenNative(target) }
                else if (target.isNotBlank())
                    WebButton("Open →", "teal") { onOpenGuide(target) }
            }
        }
    }
}

/* Positioning trainer: static scenarios, tap the better spot, local score. */
private data class PosQuestion(val q: String, val options: List<String>,
                               val correct: Int, val why: String)
private val POS_QUIZ = listOf(
    PosQuestion("The enemy carry is in their bottom-left corner. Where does your carry go?",
        listOf("Bottom-left, same side", "Bottom-right, opposite side"), 1,
        "Opposite side: your carry targets their frontline first and stays out of the enemy carry's opening damage."),
    PosQuestion("The enemy team deals heavy area damage. How should your frontline stand?",
        listOf("Clumped in the centre", "Spread across the front row"), 1,
        "Spread out so one area spell cannot hit every tank at once."),
    PosQuestion("An enemy diver jumps to your backline every fight. Where does your carry stand?",
        listOf("Alone in the far corner", "One hex in, with a tank beside them"), 1,
        "A bodyguard next to the carry gives the diver a second target and buys your carry time."),
    PosQuestion("Where does your main tank belong?",
        listOf("Front row, centre", "Back row, protecting the carry"), 0,
        "Front and centre: the tank takes the first hits so the carry can deal damage."),
    PosQuestion("You have five seconds before the fight. What is the best use of them?",
        listOf("Roll once for luck", "Scout the next opponent and move your carry"), 1,
        "Scouting and moving the carry opposite their carry wins more fights than one hopeful roll."),
    PosQuestion("Your carry keeps dying to a single-target backline threat. What helps most?",
        listOf("More damage items on the carry", "Move the carry and put a cheap unit where it stood"), 1,
        "Bait the threat onto a cheap unit and keep the carry out of its line.")
)

@Composable
internal fun PositioningTrainerSection() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("tf_personal", Context.MODE_PRIVATE) }
    var answers by remember {
        mutableStateOf(runCatching {
            val obj = JSONObject(prefs.getString("pos_trainer", "{}") ?: "{}")
            obj.keys().asSequence().mapNotNull { k ->
                k.toIntOrNull()?.let { it to obj.optInt(k) }
            }.toMap()
        }.getOrDefault(emptyMap()))
    }
    fun save(next: Map<Int, Int>) {
        answers = next
        prefs.edit().putString("pos_trainer", JSONObject().apply {
            next.forEach { (k, v) -> put(k.toString(), v) }
        }.toString()).apply()
    }
    val score = POS_QUIZ.indices.count { answers[it] == POS_QUIZ[it].correct }
    WebCard {
        WebCardTitle("🧭 Positioning trainer — tap the better spot")
        WebCardMeta("Six static scenarios. Score is saved on this device only. " +
            if (answers.isEmpty()) "Not started yet."
            else "Score: $score of ${answers.size} answered.")
        POS_QUIZ.forEachIndexed { i, question ->
            Spacer(Modifier.height(12.dp))
            Text("${i + 1}. ${question.q}", color = WebText, fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold, lineHeight = 20.sp)
            Spacer(Modifier.height(6.dp))
            question.options.forEachIndexed { j, option ->
                WebButton(option, when {
                    answers[i] == null -> "ghost"
                    j == question.correct -> "gold"
                    answers[i] == j -> "teal"
                    else -> "ghost"
                }, Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    save(answers + (i to j))
                }
            }
            answers[i]?.let { picked ->
                WebMutedText((if (picked == question.correct) "✓ Correct. " else "✗ Not quite. ") +
                    question.why)
            }
        }
        if (answers.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            WebButton("Reset trainer", "ghost") { save(emptyMap()) }
        }
        Spacer(Modifier.height(14.dp))
        WebCardTitle("60-second scouting checklist")
        listOf(
            "Which side is the enemy carry on? Move yours opposite.",
            "Is anyone diving or sniping your backline? Add a bodyguard or bait unit.",
            "Heavy area damage opposite? Spread the frontline.",
            "Is your line contested? Check who is buying your units before you roll."
        ).forEach { WebMutedText("• $it", Modifier.padding(top = 4.dp)) }
    }
}
