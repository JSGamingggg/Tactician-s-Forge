package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

private fun fmt(value: Double, digits: Int = 1): String =
    String.format(Locale.US, "%.${digits}f", value)
private fun binomAtLeast(n: Int, p: Double, k: Int): Double {
    if (k <= 0) return 1.0
    if (n <= 0 || p <= 0) return 0.0
    if (p >= 1) return 1.0
    var pmf = (1 - p).pow(n); var sum = pmf
    for (i in 0 until min(k - 1, n)) {
        pmf = pmf * (n - i) / (i + 1) * p / (1 - p); sum += pmf
    }
    return min(1.0, max(0.0, 1 - sum))
}
private fun hyperAtLeastOne(n: Int, k: Int, slots: Int): Double {
    if (k <= 0 || slots <= 0 || n <= 0) return 0.0
    if (k >= n) return 1.0
    var miss = 1.0
    for (i in 0 until slots) {
        if (n - k - i <= 0) return 1.0
        miss *= (n - k - i).toDouble() / (n - i)
    }
    return min(1.0, max(0.0, 1 - miss))
}
internal fun itemCategory(item: JSONObject): String {
    val name = item.optString("name")
    val combine = item.optJSONArray("combine").strings()
    val into = item.optJSONArray("into").strings()
    val support = setOf("Locket of the Iron Solari", "Zeke's Herald", "Banshee's Claw",
        "Aegis of the Legion", "Obsidian Cleaver", "Randuin's Omen", "Chalice of Power",
        "Shroud of Stillness", "Zz'Rot Portal")
    return when {
        item.optBoolean("radiant") || name.startsWith("Radiant ") -> "radiant"
        item.optBoolean("artifact") -> "artifact"
        name == "Spatula" || name == "Frying Pan" || name.endsWith("Emblem") ||
            "Spatula" in combine || "Frying Pan" in combine -> "spatula"
        name in support -> "support"
        combine.isEmpty() && into.isNotEmpty() -> "component"
        combine.isEmpty() && into.isEmpty() -> "artifact"
        else -> "completed"
    }
}
internal fun itemCategoryLabel(key: String): String = when (key) {
    "component" -> "Component"; "completed" -> "Completed Item"
    "spatula" -> "Spatula & Frying Pan"; "radiant" -> "Radiant Item"
    "artifact" -> "Artifact"; "support" -> "Support Item"; else -> key
}
private fun components(data: NativeCatalog): List<String> {
    val names = data.items.filter {
        it.optJSONArray("combine").strings().isEmpty() && it.optJSONArray("into").strings().isNotEmpty()
    }.map { it.optString("name") }.toMutableList()
    listOf("Spatula", "Frying Pan").forEach {
        if (data.item(it) != null && it !in names) names.add(it)
    }
    return names
}
private fun itemStatSums(data: NativeCatalog, names: List<String>): Map<String, Double> {
    val sums = mutableMapOf("ad" to 0.0, "as" to 0.0, "cr" to 0.0, "da" to 0.0,
        "ap" to 0.0, "hp" to 0.0, "ar" to 0.0, "mr" to 0.0, "dr" to 0.0)
    names.forEach { name ->
        data.item(name)?.optJSONArray("stats").objects().forEach { stat ->
            val key = stat.optString("name")
            if (key !in sums) return@forEach
            val raw = stat.optString("value")
            if (key in listOf("ad", "as", "cr", "da", "dr") && !raw.contains("%")) return@forEach
            raw.replace("%", "").toDoubleOrNull()?.let { sums[key] = sums.getValue(key) + it }
        }
    }
    return sums
}

@Composable
fun NativeCalculatorsScreen(
    onBack: () -> Unit,
    // Label follows the entry point: Home tile passes "\u2190 Home";
    // the Browse/Guides-hosted call returns to the guides hub, so the
    // default stays "\u2190 Guides".
    backLabel: String = "\u2190 Guides",
    modifier: Modifier = Modifier
) {
    val data = rememberNativeCatalog() ?: run { NativeLoading(modifier); return }
    val g = data.guides
    NativePage(modifier) {
        WebBack(backLabel, onBack)
        WebH1("Tools — calculators & item builder")
        WebSub("Set 19 · ${g.optString("setName")} · Only Set 19 items are ever shown here — recipes come from the current set's catalog.")
        RollCalculator(data)
        ItemBuilder(data)
        HaveBuilder(data)
        DpsCalculator(data)
        TankCalculator(data)
        AugmentOdds(data)
        WebH2("Shop odds by level")
        ShopOddsTable(data)
    }
}

@Composable
private fun TwoFields(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.weight(1f)); second(Modifier.weight(1f))
    }
}

@Composable
private fun RollCalculator(data: NativeCatalog) {
    val champs = data.champions.filter { it.optInt("cost") in 1..5 }
        .sortedWith(compareBy<JSONObject> { it.optInt("cost") }.thenBy { it.optString("name") })
    var level by rememberSaveable { mutableStateOf("8") }
    var champName by rememberSaveable { mutableStateOf(champs.firstOrNull()?.optString("name").orEmpty()) }
    var star by rememberSaveable { mutableStateOf("2★ (3 copies)") }
    var owned by rememberSaveable { mutableStateOf("0") }
    var out by rememberSaveable { mutableStateOf("0") }
    var gold by rememberSaveable { mutableStateOf("30") }
    WebCard {
        WebCardTitle("🎲 Roll calculator")
        WebCardMeta("Your chance of hitting a 2-star or 3-star for the gold you have, from the game's own shop odds and pool.")
        Spacer(Modifier.height(10.dp))
        TwoFields(
            { m -> WebSelect("Level", "Level $level",
                data.guides.optJSONObject("shopOdds")?.optJSONArray("levels").objects()
                    .filter { it.optInt("level") >= 2 }.map { "Level ${it.optInt("level")}" },
                { level = it.removePrefix("Level ") }, m) },
            { m -> WebSelect("Target unit", champName, champs.map { it.optString("name") },
                { champName = it }, m, searchable = true) })
        Spacer(Modifier.height(10.dp))
        TwoFields(
            { m -> WebSelect("Target star", star, listOf("2★ (3 copies)", "3★ (9 copies)"), { star = it }, m) },
            { m -> WebNumberField("Copies you own", owned, { owned = it }, m) })
        Spacer(Modifier.height(10.dp))
        TwoFields(
            { m -> WebNumberField("Copies out of the pool (taken by others)", out, { out = it }, m) },
            { m -> WebNumberField("Gold to spend on rolls", gold, { gold = it }, m) })
        Spacer(Modifier.height(12.dp))
        WebButton("Calculate my odds", "gold", Modifier.fillMaxWidth()) {}
        val champ = data.champion(champName)
        val cost = champ?.optInt("cost") ?: 1
        val levelNum = level.toIntOrNull() ?: 8
        val row = data.guides.optJSONObject("shopOdds")?.optJSONArray("levels").objects()
            .firstOrNull { it.optInt("level") == levelNum }
        val tierOdds = (row?.optJSONArray("odds")?.optInt(cost - 1) ?: 0) / 100.0
        val pool = data.guides.optJSONObject("shopOdds")?.optJSONObject("poolSizes")
            ?.optInt(cost.toString(), 9) ?: 9
        val ownedNum = max(0, owned.toIntOrNull() ?: 0)
        val outNum = max(0, out.toIntOrNull() ?: 0)
        val goldNum = max(0, gold.toIntOrNull() ?: 0)
        val distinct = data.champions.count { it.optInt("cost") == cost }
        val copiesLeft = max(0, pool - ownedNum - outNum)
        val tierLeft = max(1, distinct * pool - ownedNum - outNum)
        val pSlot = tierOdds * copiesLeft / tierLeft
        val rolls = goldNum / 2; val slots = rolls * 5
        val starNum = if (star.startsWith("3")) 3 else 2
        val need = max(0, (if (starNum == 3) 9 else 3) - ownedNum)
        val pOneRoll = 1 - (1 - pSlot).pow(5)
        val pHit = binomAtLeast(slots, pSlot, need)
        Spacer(Modifier.height(12.dp))
        WebBody("$champName · $cost-cost · Level $levelNum · ${fmt(tierOdds * 100, 0)}% of slots are $cost-cost · $copiesLeft of $pool copies left in the pool")
        val unlock = data.guides.optJSONArray("unlocks").objects()
            .firstOrNull { it.optString("name") == champName }
        if (unlock != null) WebMutedText("⚠️ $champName is unlockable — ${unlock.optString("condition")} Standard shop odds only apply once it is unlocked.",
            Modifier.padding(top = 6.dp))
        if (need == 0) {
            WebBody("You already own enough copies for $starNum★.", Modifier.padding(top = 8.dp))
        } else {
            WebStats(listOf(
                Triple("PER ROLL", fmt(pOneRoll * 100) + "%", false),
                Triple("WITH ${goldNum}G", fmt(pHit * 100) + "%", true),
                Triple("EXPECTED", fmt(slots * pSlot) + " copies", false),
                Triple("NEED", need.toString(), false)))
            WebMutedText("Chance of at least one copy in a single 5-slot roll: ${fmt(pOneRoll * 100)}%. Chance of $need more ${if (need == 1) "copy" else "copies"} in $rolls rolls ($slots slots): ${fmt(pHit * 100)}%. Rerolls cost 2 gold each." +
                if (pSlot <= 0) " No copies are left in the pool at these odds, so rolling cannot hit — pivot or level instead."
                else {
                    fun goldFor(target: Double): Int {
                        var lo = 0; var hi = 400
                        while (lo < hi) {
                            val mid = (lo + hi) / 2
                            if (binomAtLeast(mid * 5, pSlot, need) >= target) hi = mid else lo = mid + 1
                        }
                        return lo * 2
                    }
                    " About ${goldFor(0.5)} gold of rolls for a 50% chance and ${goldFor(0.8)} gold for 80% (contested copies out of the pool are already counted above)."
                })
        }
    }
}

@Composable
private fun ItemBuilder(data: NativeCatalog) {
    val comps = components(data)
    var a by rememberSaveable { mutableStateOf("B.F. Sword") }
    var b by rememberSaveable { mutableStateOf("B.F. Sword") }
    WebCard {
        WebCardTitle("⚔️ Item builder — pick 2 components")
        WebCardMeta("What do these two components make? Best holders come from the catalog's suggested items for each champion.")
        Spacer(Modifier.height(10.dp))
        TwoFields(
            { m -> WebSelect("Component 1", a, comps, { a = it }, m, searchable = true) },
            { m -> WebSelect("Component 2", b, comps, { b = it }, m, searchable = true) })
        Spacer(Modifier.height(12.dp))
        val made = data.items.filter {
            val combine = it.optJSONArray("combine").strings()
            combine.size == 2 && combine.sorted() == listOf(a, b).sorted()
        }
        if (made.isEmpty()) {
            WebNotice("Those two components don't make a completed item in Set 19.")
        } else made.forEach { item ->
            val name = item.optString("name")
            val holders = data.champions.filter {
                name in it.optJSONArray("items").strings()
            }.map { it.optString("name") }.take(6)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WebThumb(data.icon("item", name), name, 36.dp, 8.dp)
                Column(Modifier.weight(1f)) {
                    Text(name, color = WebText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    WebMutedText(item.optJSONArray("bonus").strings().joinToString(" "))
                    if (holders.isNotEmpty()) WebMutedText("Best holders: " + holders.joinToString(", "))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HaveBuilder(data: NativeCatalog) {
    val comps = components(data)
    var have by remember { mutableStateOf<List<String>>(emptyList()) }
    WebCard {
        WebCardTitle("🧰 Component slam helper — what do I build with what I have?")
        WebCardMeta("Tap the components on your bench — completed items you can slam now, and the ones one component away. Flexible items are played across many listed comps and are safe to build early; comp-specific items should wait until you are on that line (counts in Personal tools).")
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            comps.forEach { name ->
                WebChip(name, selected = name in have, iconUrl = data.icon("item", name)) {
                    have = if (name in have) have - name else have + name
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val counts = have.groupingBy { it }.eachCount()
        val can = mutableListOf<JSONObject>(); val oneAway = mutableListOf<Pair<JSONObject, String>>()
        data.items.forEach { item ->
            val combine = item.optJSONArray("combine").strings()
            if (combine.size != 2) return@forEach
            var missing = 0; var missingName = ""
            combine.groupingBy { it }.eachCount().forEach { (name, needed) ->
                val short = needed - (counts[name] ?: 0)
                if (short > 0) { missing += short; missingName = name }
            }
            if (missing == 0) can.add(item) else if (missing == 1) oneAway.add(item to missingName)
        }
        if (can.isEmpty()) WebMutedText("Nothing completable yet — tap two components that pair up.")
        else {
            WebBody("You can make now:", Modifier.padding(bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                can.forEach { WebChip(it.optString("name"), iconUrl = data.icon("item", it.optString("name"))) }
            }
        }
        if (oneAway.isNotEmpty()) {
            WebBody("One component away:", Modifier.padding(top = 10.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                oneAway.take(12).forEach { (item, missing) ->
                    WebChip("${item.optString("name")} · +$missing",
                        iconUrl = data.icon("item", item.optString("name")))
                }
            }
        }
    }
}

@Composable
private fun ItemPickers(data: NativeCatalog, values: List<String>, onChange: (Int, String) -> Unit) {
    val options = listOf("No item") + data.items.sortedBy { it.optString("name") }
        .map { it.optString("name") }
    values.forEachIndexed { index, value ->
        Spacer(Modifier.height(10.dp))
        WebSelect("Item ${index + 1}", value.ifBlank { "No item" }, options,
            { onChange(index, if (it == "No item") "" else it) }, searchable = true)
    }
}

@Composable
private fun DpsCalculator(data: NativeCatalog) {
    var ad by rememberSaveable { mutableStateOf("60") }
    var adPct by rememberSaveable { mutableStateOf("0") }
    var attackSpeed by rememberSaveable { mutableStateOf("0.8") }
    var asPct by rememberSaveable { mutableStateOf("0") }
    var crit by rememberSaveable { mutableStateOf("25") }
    var critDmg by rememberSaveable { mutableStateOf("140") }
    var amp by rememberSaveable { mutableStateOf("0") }
    var items by remember { mutableStateOf(listOf("", "", "")) }
    WebCard {
        WebCardTitle("⚔️ DPS calculator — your numbers, item stats from the catalogue")
        WebCardMeta("The catalogue carries no champion combat stats (no attack damage, attack speed, health, armour or magic resist per champion), so every base number below is yours to set — the starting values are examples only, not a champion's stats. Item stat lines are summed from the catalogue; item passives and actives are not included.")
        Spacer(Modifier.height(10.dp))
        TwoFields({ m -> WebNumberField("Base attack damage", ad, { ad = it }, m) },
            { m -> WebNumberField("Bonus attack damage %", adPct, { adPct = it }, m) })
        Spacer(Modifier.height(10.dp))
        TwoFields({ m -> WebNumberField("Base attack speed (attacks per second)", attackSpeed, { attackSpeed = it }, m) },
            { m -> WebNumberField("Bonus attack speed %", asPct, { asPct = it }, m) })
        Spacer(Modifier.height(10.dp))
        TwoFields({ m -> WebNumberField("Critical strike chance %", crit, { crit = it }, m) },
            { m -> WebNumberField("Critical strike damage % (a crit deals this % of a normal hit)", critDmg, { critDmg = it }, m) })
        Spacer(Modifier.height(10.dp))
        WebNumberField("Damage amp %", amp, { amp = it })
        ItemPickers(data, items) { i, v -> items = items.toMutableList().also { it[i] = v } }
        val picked = items.filter { it.isNotBlank() }
        val s = itemStatSums(data, picked)
        val totalAd = max(0.0, ad.toDoubleOrNull() ?: 0.0) *
            (1 + ((adPct.toDoubleOrNull() ?: 0.0) + s.getValue("ad")) / 100)
        val totalAs = max(0.0, attackSpeed.toDoubleOrNull() ?: 0.0) *
            (1 + ((asPct.toDoubleOrNull() ?: 0.0) + s.getValue("as")) / 100)
        val critRaw = max(0.0, crit.toDoubleOrNull() ?: 0.0) + s.getValue("cr")
        val critCapped = min(100.0, critRaw)
        val critMult = 1 + (critCapped / 100) * ((max(0.0, critDmg.toDoubleOrNull() ?: 100.0) / 100) - 1)
        val ampTotal = (amp.toDoubleOrNull() ?: 0.0) + s.getValue("da")
        val dps = totalAd * totalAs * critMult * (1 + ampTotal / 100)
        WebStats(listOf(Triple("DPS", fmt(dps), true), Triple("TOTAL AD", fmt(totalAd), false),
            Triple("ATTACKS / SEC", fmt(totalAs, 2), false),
            Triple("CRIT", fmt(critCapped, 0) + "%", false)))
        WebMutedText("Item stat lines counted: +${fmt(s.getValue("ad"), 0)}% AD, +${fmt(s.getValue("as"), 0)}% attack speed, +${fmt(s.getValue("cr"), 0)}% crit chance, +${fmt(s.getValue("da"), 0)}% damage amp" +
            (if (picked.isEmpty()) " (no items picked)." else " (${picked.joinToString(", ")}).") +
            (if (critRaw > 100) " Crit chance over 100% is capped at 100% here." else "") +
            " Auto-attack DPS only — abilities and item passives are not included.")
        WebMutedText("Assumptions, all adjustable above: total AD = base AD × (1 + bonus AD%); total attack speed = base × (1 + bonus AS%); crits average out to 1 + crit chance × (crit damage − 100%); damage amp multiplies the result. Ability damage, on-hit effects and item passives are not included. Only % attack-damage stat lines from items are counted.",
            Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TankCalculator(data: NativeCatalog) {
    var hp by rememberSaveable { mutableStateOf("1000") }
    var armour by rememberSaveable { mutableStateOf("50") }
    var mr by rememberSaveable { mutableStateOf("50") }
    var durability by rememberSaveable { mutableStateOf("0") }
    var divisor by rememberSaveable { mutableStateOf("100") }
    var items by remember { mutableStateOf(listOf("", "", "")) }
    WebCard {
        WebCardTitle("🛡️ Tank calculator — effective health")
        WebCardMeta("How much raw physical or magic damage a unit soaks before dying, from your health, armour and magic resist numbers. Item health, armour and magic resist are summed from the catalogue stat lines; shields, healing and item passives are not included.")
        Spacer(Modifier.height(10.dp))
        TwoFields({ m -> WebNumberField("Health", hp, { hp = it }, m) },
            { m -> WebNumberField("Armour", armour, { armour = it }, m) })
        Spacer(Modifier.height(10.dp))
        TwoFields({ m -> WebNumberField("Magic resist", mr, { mr = it }, m) },
            { m -> WebNumberField("Durability % (damage reduced by this %)", durability, { durability = it }, m) })
        Spacer(Modifier.height(10.dp))
        WebNumberField("Mitigation divisor (assumption: reduction = resist ÷ (resist + divisor))",
            divisor, { divisor = it })
        ItemPickers(data, items) { i, v -> items = items.toMutableList().also { it[i] = v } }
        val picked = items.filter { it.isNotBlank() }
        val s = itemStatSums(data, picked)
        val health = max(0.0, hp.toDoubleOrNull() ?: 0.0) + s.getValue("hp")
        val ar = (armour.toDoubleOrNull() ?: 0.0) + s.getValue("ar")
        val magic = (mr.toDoubleOrNull() ?: 0.0) + s.getValue("mr")
        val dur = min(99.0, max(0.0, (durability.toDoubleOrNull() ?: 0.0) + s.getValue("dr")))
        val div = max(1.0, divisor.toDoubleOrNull() ?: 100.0)
        val durMult = 1 / (1 - dur / 100)
        val ehpPhys = health * (1 + ar / div) * durMult
        val ehpMagic = health * (1 + magic / div) * durMult
        WebStats(listOf(
            Triple("EHP vs PHYSICAL", "%,d".format(Locale.UK, ehpPhys.roundToInt()), true),
            Triple("EHP vs MAGIC", "%,d".format(Locale.UK, ehpMagic.roundToInt()), false),
            Triple("HEALTH", "%,d".format(Locale.UK, health.roundToInt()), false),
            Triple("ARMOUR / MR", "${ar.roundToInt()} / ${magic.roundToInt()}", false)))
        WebMutedText("Mitigation at divisor ${fmt(div, 0)}: ${fmt(ar / (ar + div) * 100)}% physical, ${fmt(magic / (magic + div) * 100)}% magic." +
            (if (dur > 0) " Durability ${fmt(dur, 0)}% applied on top." else "") +
            " Item stat lines counted: +${fmt(s.getValue("hp"), 0)} health, +${fmt(s.getValue("ar"), 0)} armour, +${fmt(s.getValue("mr"), 0)} magic resist" +
            (if (s.getValue("dr") > 0) ", +${fmt(s.getValue("dr"), 0)}% durability" else "") +
            (if (picked.isEmpty()) " (no items picked)." else " (${picked.joinToString(", ")})."))
        WebMutedText("Effective health = health × (1 + resist ÷ divisor), then divided by (1 − durability%) when durability is set. The divisor is an assumption you can change; true damage ignores armour and magic resist, so effective health against it is just health (before durability).",
            Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun AugmentOdds(data: NativeCatalog) {
    var tier by rememberSaveable { mutableStateOf("Gold") }
    var targets by rememberSaveable { mutableStateOf("5") }
    var slots by rememberSaveable { mutableStateOf("3") }
    var refreshes by rememberSaveable { mutableStateOf("1") }
    var out by rememberSaveable { mutableStateOf("0") }
    fun poolSize(t: String) = data.augments.count { it.optString("tier") == t }
    WebCard {
        WebCardTitle("🎰 Augment odds — hitting an augment you want")
        WebCardMeta("Pool sizes come from the catalogue: ${data.augments.size} augments (${listOf("Silver", "Gold", "Prismatic").joinToString(", ") { "${poolSize(it)} $it" }}). Pick a tier, say how many different augments in that tier you would happily take, and get the exact chance at least one of them is offered.")
        Spacer(Modifier.height(10.dp))
        TwoFields(
            { m -> WebSelect("Augment tier", tier, listOf("Silver", "Gold", "Prismatic"), { tier = it }, m) },
            { m -> WebNumberField("Augments you would take (targets in that tier)", targets, { targets = it }, m) })
        Spacer(Modifier.height(10.dp))
        TwoFields(
            { m -> WebNumberField("Choices per offer (slots)", slots, { slots = it }, m) },
            { m -> WebNumberField("Refreshes (rerolls of the offer)", refreshes, { refreshes = it }, m) })
        Spacer(Modifier.height(10.dp))
        WebNumberField("Other augments of this tier already out of the pool", out, { out = it })
        val pool = poolSize(tier)
        val n = max(0, pool - max(0, floor(out.toDoubleOrNull() ?: 0.0).toInt()))
        val k = max(0, min(n, floor(targets.toDoubleOrNull() ?: 0.0).toInt()))
        val slotNum = max(1, floor(slots.toDoubleOrNull() ?: 3.0).toInt())
        val refreshNum = max(0, floor(refreshes.toDoubleOrNull() ?: 0.0).toInt())
        val offers = 1 + refreshNum
        if (n <= 0 || k <= 0) {
            WebBody("Set at least one target augment in a pool that still has augments left.",
                Modifier.padding(top = 12.dp))
        } else {
            val pOne = hyperAtLeastOne(n, k, slotNum)
            val pAll = 1 - (1 - pOne).pow(offers)
            WebStats(listOf(
                Triple("ONE OFFER", fmt(pOne * 100) + "%", false),
                Triple("WITH $refreshNum REFRESH${if (refreshNum == 1) "" else "ES"}", fmt(pAll * 100) + "%", true),
                Triple("POOL", "$k of $n", false), Triple("OFFERS", offers.toString(), false)))
            WebMutedText("Chance at least one of your $k $tier target${if (k == 1) "" else "s"} appears in a $slotNum-choice offer from a pool of $n: ${fmt(pOne * 100)}%. Across $offers offer${if (offers == 1) "" else "s"} (the first plus $refreshNum refresh${if (refreshNum == 1) "" else "es"}): ${fmt(pAll * 100)}%." +
                if (pOne > 0) " On average you would need about ${fmt(1 / pOne)} offers to see one." else "")
        }
        WebMutedText("Assumptions, all adjustable above: each offer draws its slots without replacement from that tier's pool (hypergeometric), and each refresh is a fresh independent draw from the same pool — augments you have already seen can come back. If the game removes seen augments from your pool, add them to \"already out of the pool\" instead. Augments locked behind conditions are counted in the catalogue pool; reduce the targets or raise \"already out\" if some cannot be offered to you.",
            Modifier.padding(top = 8.dp))
    }
}
