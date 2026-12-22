package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MetaComp
import com.example.data.model.hasRealStats
import org.json.JSONObject

/* ---- Proof-approved upgrades (20 Dec 2026), native parity with web ----
   Unlock path inside every comp, freshness + in-comp buff/nerf chips,
   mirror/carry hex variants with plain reasons, honest-numbers labels.
   Everything reads data already loaded (guides unlocks + patch diffs,
   comp hex/early boards); nothing is invented and no augment win-rate
   or fake win % is ever shown. */

internal data class UnlockInfo(val name: String, val condition: String, val level: Int?)

internal fun NativeCatalog.unlockFor(name: String): UnlockInfo? =
    guides.optJSONArray("unlocks").objects()
        .firstOrNull { it.optString("name").equals(name, ignoreCase = true) }
        ?.let { u ->
            UnlockInfo(
                name = u.optString("name"),
                condition = u.optString("condition"),
                level = if (u.isNull("level")) null else u.optInt("level").takeIf { it > 0 }
            )
        }

internal fun NativeCatalog.isUnlockable(name: String): Boolean = unlockFor(name) != null

internal fun relAgoText(updatedAtMillis: Long): String {
    if (updatedAtMillis <= 0L) return "update time unknown"
    val mins = ((System.currentTimeMillis() - updatedAtMillis) / 60000L).coerceAtLeast(0L)
    return when {
        mins < 2L -> "updated just now"
        mins < 60L -> "updated $mins min ago"
        mins < 48L * 60L -> "updated ${mins / 60L} hr ago"
        else -> "updated ${mins / (24L * 60L)} days ago"
    }
}

/** (subject, isBuff) chips only for units/items/augments in this comp,
 *  only when the latest listed patch diff names them. Plus patch key. */
internal fun NativeCatalog.patchChipsFor(comp: MetaComp): Pair<String, List<Pair<String, Boolean>>> {
    val diffs = guides.optJSONObject("patchDiffs") ?: return "" to emptyList()
    val keys = diffs.keys().asSequence().toList()
    if (keys.isEmpty()) return "" to emptyList()
    val key = keys.last()
    val inComp = buildSet {
        comp.hexPlacements.forEach { add(it.unitName); addAll(it.items) }
        addAll(comp.coreUnits)
        addAll(comp.augmentPriorities)
    }
    val seen = mutableSetOf<String>()
    val chips = mutableListOf<Pair<String, Boolean>>()
    diffs.optJSONObject(key)?.optJSONArray("changes").objects().forEach { ch ->
        val dir = ch.optString("dir")
        if (dir != "buff" && dir != "nerf") return@forEach
        val subject = ch.optString("what").substringBefore(" — ").trim()
        if (subject !in inComp) return@forEach
        if (!seen.add(subject + "|" + dir)) return@forEach
        chips.add(subject to (dir == "buff"))
    }
    return key to chips
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatchChipsRow(patchKey: String, chips: List<Pair<String, Boolean>>) {
    if (chips.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 6.dp)
    ) {
        chips.forEach { (subject, isBuff) ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isBuff) WebTeal else Color(0xFFF472B6))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (isBuff) "▲ Buffed: $subject" else "▼ Nerfed: $subject",
                    color = if (isBuff) Color(0xFF04211D) else Color(0xFF2B0A1E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        Text(
            text = "$patchKey balance",
            color = WebMuted,
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.CenterVertically)
        )
    }
}

/** Website source tag (.pill next to a section intro): "Calculated",
 *  "Curated", "Riot fact" as a small dark pill — never bracketed text.
 *  Parity pass 2 (22 Dec 2026): the website renders these as pills in
 *  the board / why-here / items / stage intros and the unlock rows. */
@Composable
internal fun SrcTag(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(WebBg2)
            .border(1.dp, WebLine, RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = label, color = WebMuted, fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold, maxLines = 1
        )
    }
}

@Composable
internal fun ProofCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(WebCard)
            .border(1.dp, WebLine, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = WebText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnlockPathSection(comp: MetaComp, data: NativeCatalog?) {
    val names = (comp.hexPlacements.map { it.unitName } + comp.coreUnits).distinct()
    val locked = data?.let { d -> names.mapNotNull { d.unlockFor(it) } }.orEmpty()
    ProofCard("🔓 Unlock path" + if (locked.isNotEmpty()) " — ${locked.size} locked unit${if (locked.size == 1) "" else "s"}" else "") {
        when {
            data == null -> WebMutedText("Unlock data is still loading.")
            locked.isEmpty() -> FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "No unlockable units in this comp — every unit can be bought from the shop as normal.",
                    color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                SrcTag("Riot fact")
            }
            else -> {
                WebMutedText("Exact quest for each locked unit in this board. Plan the quest before you need the unit.")
                locked.forEach { u ->
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "🔓 ${u.name}: ${u.condition} " +
                                (u.level?.let { "Level $it required." } ?: "No level gate."),
                            color = WebText, fontSize = 14.sp, lineHeight = 20.sp,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        SrcTag("Riot fact")
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Until they unlock: " + untilUnlockText(comp, data),
                        color = WebText, fontSize = 14.sp, lineHeight = 20.sp,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SrcTag("Curated")
                }
            }
        }
    }
}

/** The "until they unlock" holder advice for a comp — one source for
 *  the Unlock path section and the tap-a-locked-champ popup. */
internal fun untilUnlockText(comp: MetaComp, data: NativeCatalog): String {
    val subs = comp.earlyUnits.filter { data.unlockFor(it) == null }.distinct()
    return if (subs.isNotEmpty()) {
        "field the opener — ${subs.joinToString(", ")} — and hold items on the opener holder, then swap across."
    } else {
        "field your strongest shop units and hold items on a temporary holder, then swap across."
    }
}

/**
 * Unlock popup (Jordon, 22 Dec): tapping a locked champion anywhere
 * on the comp page opens this — the champion's exact quest, its
 * level gate, and the until-they-unlock holder advice for this comp.
 * Quest text comes only from the guides unlock data; nothing is
 * invented for champions that are not in it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnlockPopupContent(
    comp: MetaComp,
    unitName: String,
    data: NativeCatalog?,
    onDismiss: () -> Unit
) {
    val unlock = data?.unlockFor(unitName)
    val cost = comp.hexPlacements.firstOrNull { it.unitName.equals(unitName, true) }?.cost
        ?: data?.champion(unitName)?.optInt("cost", 0)?.takeIf { it > 0 }
        ?: 3
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ChampionFace(
                name = unitName, cost = cost, environment = comp.environment,
                size = 48.dp, locked = true
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = unitName, color = WebText, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1
                )
                Text(
                    text = "Locked — unlockable champion",
                    color = WebMuted, fontSize = 12.5.sp
                )
            }
        }
        if (unlock == null) {
            WebMutedText("Unlock data is still loading — the exact quest for $unitName will show here once it lands.")
        } else {
            Text(
                text = "HOW TO UNLOCK",
                color = WebGold, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${unlock.condition} " +
                        (unlock.level?.let { "Level $it required." } ?: "No level gate."),
                    color = WebText, fontSize = 15.sp, lineHeight = 21.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                SrcTag("Riot fact")
            }
            if (data != null) {
                Text(
                    text = "UNTIL THEY UNLOCK",
                    color = WebGold, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = untilUnlockText(comp, data),
                        color = WebText, fontSize = 14.sp, lineHeight = 20.sp,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SrcTag("Curated")
                }
            }
        }
        Button(
            onClick = onDismiss,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = WebGold, contentColor = Color(0xFF1A1200)
            ),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text("Got it", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@Composable
internal fun HonestNumbersSection(comp: MetaComp) {
    ProofCard("Honest numbers") {
        val sample = if (comp.hasRealStats) {
            "${fmtGames(comp.games)} games (${sampleBand(comp)}), patch ${comp.patchTag.ifBlank { "unknown" }}"
        } else {
            "no ranked games behind this guide yet — stats forming, so no figures are shown"
        }
        WebBody("[Match sample] Avg / top 4 / win / pick: $sample.")
        WebBody("[Calculated] Tier is calculated from avg place (S ≤ 4.15 · A ≤ 4.42 · B ≤ 4.68 · else C); contested band is calculated from pick rate.")
        WebBody("[Curated] Board, items, augments and level guide are curated guidance, not measured results.")
        WebBody("[Riot fact] Unlock quests, level gates and patch changes are Riot's stated facts.")
        WebBody("Augments carry no win-rates here — that data does not exist in the feed, so none is invented.")
    }
}

/** Plain-English hex reasons from the board itself. Deterministic. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HexWhySection(comp: MetaComp, mirrored: Boolean) {
    val hex = comp.hexPlacements
    if (hex.isEmpty()) return
    fun colOf(c: Int) = if (mirrored) 6 - c else c
    ProofCard("Why here? — plain-English positioning") {
        // Website: intro line ends with a "Calculated" pill, and each
        // unit's name leads its line in gold bold (parity pass 2).
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            Text(
                text = if (mirrored) {
                    "Mirrored board: left and right are swapped — use this side when the enemy carry sits opposite your carry, so yours is not focused first."
                } else {
                    "Frontline top, backline bottom. Mirror the board when the enemy carry is on the same side as yours."
                },
                color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp,
                modifier = Modifier.weight(1f, fill = false)
            )
            SrcTag("Calculated")
        }
        hex.forEach { h ->
            val band = when (h.row) {
                0 -> "front line — soaks damage first"
                1 -> "second row — fights early, screened by the front line"
                2 -> "third row — mid-board, reaches the fight while staying covered"
                else -> "back line — furthest from enemy melee, casts/shoots safely"
            }
            val side = when {
                colOf(h.col) <= 1 -> "left side"
                colOf(h.col) >= 5 -> "right side"
                else -> "centre"
            }
            val near = hex.filter { o ->
                o !== h && kotlin.math.abs(o.row - h.row) <= 1 &&
                    kotlin.math.abs(colOf(o.col) - colOf(h.col)) <= 1
            }.map { it.unitName }
            val why = listOfNotNull(
                band, side,
                if (h.isCarry || h.unitName.equals(comp.carryName, true)) {
                    "carry — corner/edge keeps it alive longest"
                } else null,
                if (h.items.isNotEmpty()) "holds ${h.items.joinToString(", ")}" else null,
                if (near.isNotEmpty()) {
                    "next to ${near.take(3).joinToString(", ")} (adjacency)"
                } else {
                    "isolated — no adjacency needed"
                }
            ).joinToString(" · ")
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = WebGold, fontWeight = FontWeight.Bold)) {
                        append("${h.unitName}: ")
                    }
                    append("$why.")
                },
                color = WebText, fontSize = 14.sp, lineHeight = 20.sp
            )
        }
    }
}

/** Chip used by the pickers/filters. Parity pass 2 (22 Dec 2026):
 *  the website's variant/filter pills are compact (~37px tall) — the
 *  old 48dp-minimum chip with 12dp vertical padding is what made the
 *  comp page's variant row look oversized next to the site. Now
 *  38dp min height / 8dp vertical padding, same colours. */
@Composable
internal fun ProofChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) WebGold else WebCard)
            .border(1.dp, if (selected) WebGold else WebLine, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF1A1200) else WebText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/* ---- B: conditional comp logic (21 Dec 2026), native parity with web ----
   "If you get X, do Y" lines derived only from this comp's own listed
   traits, board items, opener and augments plus catalogue trait/artifact
   facts. No augment win-rates, no invented stats. Pure function so unit
   tests can drive it without a catalogue. */
internal fun conditionalLogicLines(
    comp: MetaComp,
    unitTraits: (String) -> List<String>,
    isArtifact: (String) -> Boolean
): List<Pair<String, String>> {
    val lines = mutableListOf<Pair<String, String>>()
    val hex = comp.hexPlacements
    val carry = hex.firstOrNull { it.isCarry }
        ?: hex.firstOrNull { it.unitName.equals(comp.carryName, ignoreCase = true) }

    // Emblem: biggest listed trait; holder must not already count for it.
    val traitMatch = comp.traits.firstNotNullOfOrNull { raw ->
        Regex("^(\\d+)\\s+(.+)$").find(raw.trim())?.let { m ->
            (m.groupValues[1].toIntOrNull() ?: 0) to m.groupValues[2].trim()
        }
    }
    if (traitMatch != null && hex.isNotEmpty()) {
        val (count, trait) = traitMatch
        val holder = hex
            .filter { h -> unitTraits(h.unitName).none { it.equals(trait, ignoreCase = true) } }
            .sortedWith(
                compareByDescending<com.example.data.model.HexUnitPlacement> {
                    it.unitName.equals(carry?.unitName, ignoreCase = true)
                }.thenByDescending { it.items.isNotEmpty() }
                    .thenByDescending { it.cost }
            )
            .firstOrNull()
        lines += if (holder != null) {
            "If you get a $trait emblem" to
                "Put it on ${holder.unitName} — ${holder.unitName} does not already count for " +
                "$trait, so the emblem takes the trait from $count to ${count + 1} on this board. " +
                "If ${holder.unitName}'s item slots are full, drop the weakest listed item for it. [Calculated]"
        } else {
            "If you get a $trait emblem" to
                "Every unit on this board already counts for $trait or the trait list is full, " +
                "so it adds nothing here — hold it for a splash unit instead of forcing it on. [Calculated]"
        }
    }

    // Artifact: only when one is actually listed on the board.
    val artifactHolder = hex.firstOrNull { h -> h.items.any(isArtifact) }
    if (artifactHolder != null) {
        val artifact = artifactHolder.items.first(isArtifact)
        lines += "If an artifact choice offers $artifact" to
            "Take it for ${artifactHolder.unitName} — it is already the listed item on " +
            "${artifactHolder.unitName} in this comp, ahead of a generic completed item. [Curated]"
    } else if (carry != null && carry.items.isNotEmpty()) {
        lines += "If an artifact choice offers something else" to
            "No artifact is listed on this board, so do not force one onto ${carry.unitName} — " +
            "finish the listed items (${carry.items.joinToString(", ")}) first. [Curated]"
    }

    // Opener / item holder.
    val opener = comp.earlyUnits.distinct().take(5)
    if (opener.isNotEmpty()) {
        val holderName = comp.earlyItemHolder.ifBlank { opener.first() }
        val carryItems = carry?.items.orEmpty().take(2)
        lines += "If your opener is ${opener.joinToString(", ")}" to
            "Field it and hold " +
            (if (carryItems.isNotEmpty()) carryItems.joinToString(" and ") else "completed items") +
            " on $holderName, then swap the items across when " +
            (carry?.unitName ?: "the carry") + " is upgraded. Bench pairs of the opener " +
            "instead of chasing a perfect trait board early. [Curated]"
    }

    // Augments: listed only, never win-rates.
    val augments = comp.augmentPriorities.distinct().take(3)
    if (augments.isNotEmpty()) {
        lines += "If offered ${augments.joinToString(", ")}" to
            "These are this comp's listed augments — pick the one that matches the items and " +
            "units you actually have, not just the rarest colour. No augment win-rates are " +
            "shown: that data does not exist in the feed. [Curated]"
    }
    return lines
}

@Composable
internal fun ConditionalLogicSection(comp: MetaComp, data: NativeCatalog?) {
    val lines = conditionalLogicLines(
        comp = comp,
        unitTraits = { name ->
            data?.champion(name)?.optJSONArray("traits").strings()
        },
        isArtifact = { name -> data?.item(name)?.optBoolean("artifact") == true }
    )
    if (lines.isEmpty()) return
    // Website (parity pass 2): not a titled card — a pink uppercase
    // section head (.rb-sec-head.pink "IF YOU GET IT"), muted intro,
    // then one card per line with the condition as a gold bold lead.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "IF YOU GET IT",
            color = Color(0xFFF472B6), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp, modifier = Modifier.padding(top = 6.dp)
        )
        WebMutedText(
            "Decisions for the emblem, artifact, opener and augment choices this comp " +
                "actually lists. Built from the board above — nothing invented."
        )
        lines.forEach { (condition, action) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(WebCard)
                    .border(1.dp, WebLine, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = WebGold, fontWeight = FontWeight.Bold)) {
                            append("$condition: ")
                        }
                        append(action)
                    },
                    color = WebText, fontSize = 14.sp, lineHeight = 20.sp
                )
            }
        }
    }
}

/* ---- Reborn: items by role (21 Dec 2026), native parity with web ----
   The comp data always carried tank items (e.g. Ashe Lulu: Taric with
   Gargoyle Stoneplate / Spirit Visage / Warmog's Armor, Annie with
   Gargoyle Stoneplate / Crownguard) but only the carry was headlined,
   so tanks looked itemless. Group every item holder by role: carry,
   tank & frontline (frontmost non-carry holders), other holders.
   Data only — an empty group is not shown. Pure function for tests. */
internal data class ItemRoleGroup(val label: String, val holders: List<Pair<String, List<String>>>)

internal fun itemRoleLines(comp: MetaComp): List<ItemRoleGroup> {
    val hex = comp.hexPlacements
    val carry = hex.firstOrNull { it.isCarry }
        ?: hex.firstOrNull { it.unitName.equals(comp.carryName, ignoreCase = true) }
    val holders = hex.filter { it.items.isNotEmpty() }
    val nonCarry = holders.filter { it !== carry }
    val frontRow = nonCarry.minOfOrNull { it.row } ?: 99
    val tank = if (frontRow <= 1) nonCarry.filter { it.row == frontRow } else emptyList()
    val other = nonCarry.filter { it !in tank }
    val groups = mutableListOf<ItemRoleGroup>()
    if (carry != null && carry.items.isNotEmpty()) {
        groups += ItemRoleGroup("⚔ Carry items", listOf(carry.unitName to carry.items))
    }
    if (tank.isNotEmpty()) {
        groups += ItemRoleGroup("🛡 Tank & frontline items", tank.map { it.unitName to it.items })
    }
    if (other.isNotEmpty()) {
        groups += ItemRoleGroup("✦ Other item holders", other.map { it.unitName to it.items })
    }
    return groups
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ItemsByRoleSection(
    comp: MetaComp,
    lockedUnits: Set<String> = emptySet(),
    onLockedUnitTap: ((String) -> Unit)? = null
) {
    // Website structure (parity pass 2): gold section head, intro with
    // a "Curated" pill, one filled group pill per role with a muted
    // description, then a holder card per unit — face, name + role
    // pill, stars/cost/items line, and the item chips right-aligned.
    // The old build put plain "Unit: item, item" lines inside one
    // card, which is why this section looked nothing like the site.
    val hex = comp.hexPlacements
    val carry = hex.firstOrNull { it.isCarry }
        ?: hex.firstOrNull { it.unitName.equals(comp.carryName, true) }
    val holders = hex.filter { it.items.isNotEmpty() }
    if (holders.isEmpty()) return
    val nonCarry = holders.filter { it !== carry }
    val frontRow = nonCarry.minOfOrNull { it.row } ?: 99
    val tank = if (frontRow <= 1) nonCarry.filter { it.row == frontRow } else emptyList()
    val other = nonCarry.filter { it !in tank }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Items by role — carry, tank & holders",
            color = WebGold, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Every item on this board, grouped by who holds it. Tank items are part of " +
                    "the comp — slam them on the frontline holders, do not leave them on the bench.",
                color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp,
                modifier = Modifier.weight(1f, fill = false)
            )
            SrcTag("Curated")
        }
        if (carry != null && carry.items.isNotEmpty()) {
            ItemRoleGroupBlock(
                label = "⚔ Carry items",
                desc = "your damage dealer, finish these first",
                pillBg = WebGold, pillFg = Color(0xFF1A1200),
                holders = listOf(carry), role = "Carry", comp = comp,
                lockedUnits = lockedUnits, onLockedUnitTap = onLockedUnitTap
            )
        }
        if (tank.isNotEmpty()) {
            ItemRoleGroupBlock(
                label = "🛡 Tank & frontline items",
                desc = "front row holders; these keep the carry alive",
                pillBg = WebTeal, pillFg = Color(0xFF04211D),
                holders = tank, role = "Tank", comp = comp,
                lockedUnits = lockedUnits, onLockedUnitTap = onLockedUnitTap
            )
        }
        if (other.isNotEmpty()) {
            ItemRoleGroupBlock(
                label = "✦ Other item holders",
                desc = "spare completed items sit here, never split them",
                pillBg = WebBg2, pillFg = WebText,
                holders = other, role = "Holder", comp = comp,
                lockedUnits = lockedUnits, onLockedUnitTap = onLockedUnitTap
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemRoleGroupBlock(
    label: String,
    desc: String,
    pillBg: Color,
    pillFg: Color,
    holders: List<com.example.data.model.HexUnitPlacement>,
    role: String,
    comp: MetaComp,
    lockedUnits: Set<String> = emptySet(),
    onLockedUnitTap: ((String) -> Unit)? = null
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(pillBg)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(label, color = pillFg, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Text(
            text = "— $desc", color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp,
            modifier = Modifier.align(Alignment.CenterVertically)
        )
    }
    holders.forEach { h ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(WebCard)
                .border(1.dp, WebLine, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            ChampionFace(
                name = h.unitName, cost = h.cost, environment = comp.environment,
                size = 44.dp, carry = role == "Carry",
                locked = h.unitName in lockedUnits,
                onClick = if (h.unitName in lockedUnits && onLockedUnitTap != null) {
                    { onLockedUnitTap(h.unitName) }
                } else {
                    null
                }
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(h.unitName, color = WebText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                when (role) {
                                    "Carry" -> WebGold
                                    "Tank" -> WebTeal
                                    else -> WebBg2
                                }
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            role,
                            color = when (role) {
                                "Carry" -> Color(0xFF1A1200)
                                "Tank" -> Color(0xFF04211D)
                                else -> WebMuted
                            },
                            fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1
                        )
                    }
                }
                Text(
                    text = "${"★".repeat(h.stars.coerceIn(1, 3))} · ${h.cost} cost · " +
                        h.items.joinToString(" · "),
                    color = WebMuted, fontSize = 12.5.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                h.items.forEach { item ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(WebBg2)
                            .border(1.dp, WebLine, RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.example.ui.components.TftItemIcon(
                            itemName = item, size = 16.dp, environment = comp.environment
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(item, color = WebText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

internal fun JSONObject?.optUnlockLevel(): Int? =
    if (this == null || isNull("level")) null else optInt("level").takeIf { it > 0 }

@Composable
internal fun RiotLegalFooter() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Tactician's Forge isn't endorsed by Riot Games and doesn't reflect the views " +
                "or opinions of Riot Games or anyone officially involved in producing or managing " +
                "Riot Games properties. Riot Games, and all associated properties are trademarks " +
                "or registered trademarks of Riot Games, Inc. Created under Riot Games' \"Legal " +
                "Jibber Jabber\" policy using assets owned by Riot Games. Riot Games does not " +
                "endorse or sponsor this project.",
            color = WebMuted, fontSize = 12.sp, lineHeight = 17.sp
        )
        Text(
            text = "© 2026 Tactician's Forge · No accounts · No ads · No analytics",
            color = WebMuted, fontSize = 12.sp
        )
        Spacer(Modifier.height(4.dp))
    }
}
