package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

private data class GuideCard(val id: String, val icon: String, val title: String, val desc: String)
private val GUIDE_CARDS = listOf(
    GuideCard("beginner", "🔰", "Beginner guide", "New to TFT? How a game works, plus your first-10-games path with a local tick-off list."),
    GuideCard("econ", "💰", "Econ & streaks", "Interest breakpoints, streak gold, base income, and carousel priority — the economy rules in one place."),
    GuideCard("leveling", "📈", "Levelling guide", "Fast 8, Fast 9, Standard and reroll — when to level, what each level costs, and the shop odds at every level."),
    GuideCard("positioning", "🧭", "Positioning guide", "Frontline and backline, protecting the carry, plus a tap-the-better-spot trainer and scouting checklist."),
    GuideCard("unlocks", "🔓", "Unlocks guide", "Every unlockable champion — the exact unlock condition and level requirement for each."),
    GuideCard("quests", "✦", "Prismatic Quests", "The five traits whose Prismatic breakpoint only opens through a Prismatic quest augment."),
    GuideCard("collab", "🎵", "Collab explainer", "The trait that lands on a different set of champions every game — what it does and how it ties to Sona."),
    GuideCard("builder", "🧩", "Team builder", "Place champions on the hex board, set stars and items, watch trait breakpoints update live, then save, share or copy a Team Planner code."),
    GuideCard("finder", "🎯", "Comp finder", "What do I play? Tick your units, components, items and augments — lines ranked by plain overlap, with contested warnings."),
    GuideCard("tools", "🎲", "Calculators & item builder", "Roll odds for the gold you have, DPS and tankiness from your own numbers, augment odds, what two components build, and what to build with what you have."),
    GuideCard("patches", "🩹", "Patch diffs & movers", "What changed in the latest patch with before → after numbers, which comps rose and fell, and LIVE vs PBE."),
    GuideCard("player", "🔍", "Player lookup", "Search a Riot ID for rank, recent placements and comps played.")
)

@Composable
fun NativeGuidesScreen(
    onBack: () -> Unit,
    onOpenNative: (String) -> Unit,
    onOpenPatches: () -> Unit,
    modifier: Modifier = Modifier
) {
    val data = rememberNativeCatalog() ?: run { NativeLoading(modifier); return }
    var page by rememberSaveable { mutableStateOf("hub") }
    // Edge-swipe from a guide detail returns to the guides hub first.
    BackHandler(enabled = page != "hub") { page = "hub" }
    if (page != "hub") {
        NativeGuideDetail(page, data, onBack = { page = "hub" }, onOpenNative = onOpenNative, onOpenGuide = { page = it }, modifier = modifier)
        return
    }
    NativePage(modifier) {
        WebBack("← Browse", onBack)
        WebH1("Guides — Set 19: Prismatic Tour")
        WebSub("The Set 19 questions players actually search for, answered in one place. No ads, no invented numbers.")
        GUIDE_CARDS.forEach { card ->
            WebCard(onClick = {
                when (card.id) {
                    "builder", "finder", "tools" -> onOpenNative(card.id)
                    "patches" -> onOpenPatches()
                    else -> page = card.id
                }
            }) {
                WebCardTitle("${card.icon} ${card.title}")
                WebCardMeta(card.desc)
            }
        }
        WebNotice("Augment tier list: deliberately not here. The Set 19 catalog carries no augment quality rating, so no S/A/B grades are shown — each comp page lists the augments that fit that comp, and the Augments browser shows every augment's full in-game text.")
    }
}

@Composable
private fun NativeGuideDetail(page: String, data: NativeCatalog, onBack: () -> Unit,
                              onOpenNative: (String) -> Unit, onOpenGuide: (String) -> Unit,
                              modifier: Modifier) {
    val g = data.guides
    NativePage(modifier) {
        WebBack("← Guides", onBack)
        when (page) {
            "beginner" -> {
                TextGuide(g.optJSONObject("beginner"), "Beginner guide — Set 19: Prismatic Tour",
                    "Set 19 · New to TFT? Start here.", onOpenNative)
                First10Section(onOpenNative, onOpenGuide)
            }
            "positioning" -> {
                TextGuide(g.optJSONObject("positioning"), "Positioning guide",
                    "Set 19 · Where to stand your units — and why.", onOpenNative)
                PositioningTrainerSection()
            }
            "unlocks" -> UnlocksGuide(data)
            "quests" -> QuestsGuide(data)
            "collab" -> CollabGuide(data)
            "leveling" -> LevelingGuide(data)
            "econ" -> EconGuide(data)
            "player" -> PlayerGuide()
            else -> WebNotice("Guide data has not loaded yet — check back after the next site build.")
        }
    }
}

@Composable
private fun TextGuide(guide: JSONObject?, title: String, sub: String, onOpenNative: (String) -> Unit) {
    if (guide == null) { WebNotice("Guide data has not loaded yet — check back after the next site build."); return }
    WebH1(title); WebSub(sub); WebBody(guide.optString("intro"))
    guide.optJSONArray("sections").objects().forEach { section ->
        WebH2(section.optString("h")); WebBody(section.optString("body"))
    }
    WebH2("Keep going")
    FlowChips(guide.optJSONArray("next").strings().map { it.removePrefix("#/") }) { label ->
        if (label in listOf("builder", "finder", "tools")) onOpenNative(label)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowChips(labels: List<String>, onClick: ((String) -> Unit)? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { label -> WebChip(label, onClick = onClick?.let { { it(label) } }) }
    }
}

@Composable
private fun UnlocksGuide(data: NativeCatalog) {
    val g = data.guides
    val unlocks = g.optJSONArray("unlocks").objects()
    var q by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("all") }
    WebH1("Unlocks guide — ${unlocks.size} unlockable champions")
    WebSub("Set 19 · ${g.optString("setName")} · The exact unlock condition for each locked champion. Level is shown only where one applies.")
    WebBody(g.optString("unlockRules"), Modifier.padding(bottom = 12.dp))
    WebSearch(q, "Search unlockable champions…", { q = it })
    val costs = listOf("all", "1", "2", "3", "4", "5", "7").filter { c ->
        c == "all" || unlocks.any { data.champion(it.optString("name"))?.optInt("cost")?.toString() == c }
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        costs.forEach { c ->
            val selected = cost == c
            Box(Modifier.clip(RoundedCornerShape(999.dp))
                .background(if (selected) WebGold else WebCard)
                .border(1.dp, if (selected) WebGold else WebLine, RoundedCornerShape(999.dp))
                .clickable { cost = c }.padding(horizontal = 13.dp, vertical = 7.dp)) {
                Text(if (c == "all") "All costs" else "$c-cost",
                    color = if (selected) androidx.compose.ui.graphics.Color(0xFF1A1200) else WebText,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    val filtered = unlocks.filter { u ->
        (q.isBlank() || u.optString("name").contains(q, true) ||
            u.optString("condition").contains(q, true)) &&
            (cost == "all" || data.champion(u.optString("name"))?.optInt("cost")?.toString() == cost)
    }
    if (filtered.isEmpty()) { WebNotice("No unlockable champions match that filter."); return }
    listOf(1, 2, 3, 4, 5, 7).forEach { groupCost ->
        val group = filtered.filter { data.champion(it.optString("name"))?.optInt("cost") == groupCost }
            .sortedBy { it.optString("name") }
        if (group.isEmpty()) return@forEach
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$groupCost-cost", color = webCostColor(groupCost), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            HorizontalDivider(Modifier.weight(1f), color = WebLine)
            WebMutedText(group.size.toString())
        }
        group.forEach { u ->
            val name = u.optString("name")
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WebThumb(data.icon("champ", name), name, 44.dp, 10.dp, webCostColor(groupCost))
                Column(Modifier.weight(1f)) {
                    Text(name, color = WebText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    WebMutedText(u.optString("condition") +
                        if (u.optBoolean("numberNotStated")) " (No number is given for this one.)" else "")
                }
                val level = if (u.isNull("level")) 0 else u.optInt("level")
                WebPill(if (level > 0) "Level $level" else "No level req.",
                    if (level > 0) WebGold else WebText, if (level > 0) WebGold else WebLine)
            }
            HorizontalDivider(color = WebLine)
        }
    }
}

@Composable
private fun QuestsGuide(data: NativeCatalog) {
    val g = data.guides; val q = g.optJSONObject("prismaticQuests") ?: JSONObject()
    WebH1("Prismatic Trait Quests"); WebSub("Set 19 · ${g.optString("setName")}")
    WebBody(q.optString("text"))
    WebH2("How the quest augments work"); WebBody(q.optString("howItWorks"))
    WebH2("The five quests")
    FlowChips(q.optJSONArray("traits").strings().map { data.traitDisplay(it) })
    Spacer(Modifier.height(12.dp))
    q.optJSONArray("quests").objects().forEach { quest ->
        WebCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WebThumb(data.icon("trait", quest.optString("trait")), quest.optString("trait"))
                WebCardTitle("${data.traitDisplay(quest.optString("trait"))} — ${quest.optString("tier")}")
            }
            WebBody(quest.optString("objective"), Modifier.padding(top = 6.dp))
            WebCardMeta("Quest augment can appear: ${quest.optString("rounds")}")
        }
    }
    WebMutedText(q.optString("note"), Modifier.padding(top = 10.dp))
}

@Composable
private fun CollabGuide(data: NativeCatalog) {
    val g = data.guides; val collab = g.optJSONObject("collab") ?: JSONObject()
    WebH1("Collab — the trait that changes every game"); WebSub("Set 19 · ${g.optString("setName")}")
    WebBody(collab.optString("text"))
    WebBody(collab.optString("balance191b"), Modifier.padding(top = 8.dp))
    WebMutedText(collab.optString("checkIngame"), Modifier.padding(top = 10.dp))
    WebH2("How tiers 3 and 5 work")
    WebBody("Each game picks one of 40 preset groups of 5–6 champions and gives that group Collab. Field 3 of them for the first tier or 5 for the second. Sona always has Collab too once unlocked.")
    val groups = data.traitDetail("Collab")?.optJSONArray("combinations")
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (groups != null && groups.length() > 0) {
        WebCard(onClick = { expanded = !expanded }) {
            WebCardTitle("${if (expanded) "▾" else "▸"} All ${groups.length()} possible Collab groups")
            if (expanded) {
                WebCardMeta("One group is picked each game. Sona always has Collab too once unlocked and is not repeated in the groups.")
                for (i in 0 until groups.length()) {
                    WebBody("${i + 1}. " + groups.optJSONArray(i).strings().joinToString(", "),
                        Modifier.padding(top = 6.dp))
                }
            }
        }
    }
    val sona = g.optJSONArray("unlocks").objects().firstOrNull { it.optString("name") == "Sona" }
    WebH2("Collab and Sona")
    WebBody("Sona (7-cost, Producer / Collab) is unlockable: ${sona?.optString("condition").orEmpty()} Level ${sona?.optInt("level")} required.")
    Spacer(Modifier.height(10.dp))
    WebThumb(data.icon("champ", "Sona"), "Sona", 44.dp, 10.dp, webCostColor(7))
}

@Composable
internal fun ShopOddsTable(data: NativeCatalog) {
    val odds = data.guides.optJSONObject("shopOdds") ?: return
    WebTable(listOf("Level", "1-cost", "2-cost", "3-cost", "4-cost", "5-cost"),
        odds.optJSONArray("levels").objects().map { row ->
            listOf(row.optInt("level").toString()) +
                row.optJSONArray("odds").let { arr -> (0 until (arr?.length() ?: 0)).map { "${arr?.optInt(it)}%" } }
        })
    WebMutedText(odds.optString("note") + " " + odds.optString("poolNote"))
}

@Composable
private fun LevelingGuide(data: NativeCatalog) {
    val g = data.guides; val leveling = g.optJSONObject("leveling") ?: JSONObject()
    WebH1("Levelling guide — Fast 8 / Fast 9 / Standard / Reroll")
    WebSub("Set 19 · ${g.optString("setName")} · ${leveling.optString("note")}")
    leveling.optJSONArray("patterns").objects().forEach { pattern ->
        WebCard {
            WebCardTitle(pattern.optString("name")); WebCardMeta(pattern.optString("for"))
            WebBody(pattern.optString("plan"), Modifier.padding(top = 6.dp))
        }
    }
    WebH2("Typical level timings")
    WebTable(listOf("Level", "Around", "Why there"),
        leveling.optJSONArray("timings").objects().map {
            listOf(it.optInt("level").toString(), it.optString("around"), it.optString("why"))
        })
    WebH2("XP cost per level")
    val xp = g.optJSONObject("xpTable") ?: JSONObject()
    WebTable(listOf("Reach level", "XP needed", "Gold if you buy it all"),
        xp.optJSONArray("levels").objects().map {
            listOf(it.optInt("level").toString(), "${it.optInt("xp")} XP", "${it.optInt("xp")} gold")
        })
    WebMutedText(xp.optString("note") + " XP from level 7 to 8 is 60 in Set 19 (Riot raised it from 56 in the 19.1 notes).")
    WebH2("Shop odds by level"); ShopOddsTable(data)
}

@Composable
private fun EconGuide(data: NativeCatalog) {
    val g = data.guides; val econ = g.optJSONObject("econ") ?: JSONObject()
    WebH1("Econ & streaks guide"); WebSub("Set 19 · ${g.optString("setName")} · The economy rules in one place.")
    WebH2("Interest — gold held vs bonus gold per round")
    WebTable(listOf("Gold held", "Interest"), econ.optJSONArray("interest").objects().map {
        listOf(it.optString("gold"), "+${it.optInt("bonus")}")
    })
    WebH2("Streaks")
    WebTable(listOf("Streak", "Bonus gold"), econ.optJSONArray("streaks").objects().map {
        listOf("${it.optString("streak")} in a row", "+${it.optInt("bonus")}")
    })
    WebH2("Base income")
    WebTable(listOf("Round", "Gold"), econ.optJSONArray("baseIncome").objects().map {
        listOf(it.optString("round"), "+${it.optInt("gold")}")
    })
    WebBody("Winning a round pays +${econ.optInt("winBonus")} gold on top. " +
        econ.optJSONArray("notes").strings().joinToString(" "), Modifier.padding(top = 8.dp))
    WebH2("Carousel priority")
    val carousel = g.optJSONObject("carousel") ?: JSONObject()
    carousel.optJSONArray("rules").strings().forEach { WebBody("•  $it", Modifier.padding(bottom = 4.dp)) }
    WebMutedText(carousel.optString("note"))
}

@Composable
private fun PlayerGuide() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("native_tools", Context.MODE_PRIVATE) }
    var gameName by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf("EUW") }
    var saved by remember { mutableStateOf(prefs.getStringSet("player_searches", emptySet())?.toList().orEmpty()) }
    var notice by remember { mutableStateOf("") }
    var myId by remember { mutableStateOf(prefs.getString("my_riot_id", "").orEmpty()) }
    WebH1("Player lookup — Riot ID search")
    WebSub("Rank, LP, recent placements, comps played and augments taken — for any Riot ID.")
    WebCard {
        WebCardTitle("⚠️ Player lookup is switched off")
        WebCardMeta("Player lookup is disabled so this site collects no personal data. Searches are saved on this device only and are not sent anywhere — no player data is fetched.")
    }
    if (myId.isNotBlank()) {
        WebCard {
            WebCardTitle("🔗 My Riot ID"); WebBody(myId, Modifier.padding(top = 6.dp))
            WebCardMeta("Saved on this device only.")
            Spacer(Modifier.height(10.dp))
            WebButton("Remove", "ghost", Modifier.fillMaxWidth()) {
                prefs.edit().remove("my_riot_id").apply(); myId = ""
            }
        }
    }
    WebCard {
        WebCardTitle("Search a Riot ID")
        Spacer(Modifier.height(10.dp))
        WebTextField("Game name", gameName, "e.g. Faker", { gameName = it })
        Spacer(Modifier.height(10.dp))
        WebTextField("Tagline (after the #)", tag, "e.g. EUW", { tag = it })
        Spacer(Modifier.height(10.dp))
        WebSelect("Region", region, listOf("EUW","EUNE","NA","BR","LAN","LAS","KR","JP","OCE","TR","RU","PH","SG","TH","TW","VN","ME"),
            { region = it })
        Spacer(Modifier.height(12.dp))
        WebButton("Search player", "gold", Modifier.fillMaxWidth()) {
            val entry = "${gameName.trim()}#${tag.trim()}" + if (region != "EUW") " @ $region" else ""
            if (gameName.isNotBlank() && tag.isNotBlank()) {
                saved = (listOf(entry) + saved.filter { it != entry }).take(20)
                prefs.edit().putStringSet("player_searches", saved.toSet()).apply()
                notice = "Player lookup is switched off. Your search was saved on this device only; nothing was sent to the server and no player data was fetched."
            }
        }
        WebMutedText("Searches are saved on this device only and are not sent to any server.",
            Modifier.padding(top = 8.dp))
        if (notice.isNotBlank()) { Spacer(Modifier.height(10.dp)); WebNotice(notice) }
        if (saved.isNotEmpty()) {
            WebH2("Saved searches")
            saved.forEach { entry -> WebBody(entry, Modifier.padding(vertical = 6.dp)) }
            WebButton("Clear saved searches", "ghost", Modifier.fillMaxWidth()) {
                saved = emptyList(); prefs.edit().remove("player_searches").apply()
            }
        }
    }
    WebCard {
        WebCardTitle(if (myId.isBlank()) "Save my Riot ID" else "Edit my Riot ID")
        Spacer(Modifier.height(10.dp))
        WebButton("Save Riot ID", "gold", Modifier.fillMaxWidth()) {
            if (gameName.isNotBlank() && tag.isNotBlank()) {
                myId = "${gameName.trim()}#${tag.trim()} · $region"
                prefs.edit().putString("my_riot_id", myId).apply()
            }
        }
        WebMutedText("Saved on this device only — there are no user accounts, so it does not follow you to another device.",
            Modifier.padding(top = 8.dp))
    }
}
