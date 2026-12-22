package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

// REBORN palette (22 Dec 2026): same flat values as the website's
// Reborn override block and ui/theme/Color.kt — the old brighter navy
// here is why the native screens looked different from the site.
internal val WebBg = Color(0xFF070B16)
internal val WebBg2 = Color(0xFF0B1120)
internal val WebCard = Color(0xFF101830)
internal val WebCard2 = Color(0xFF16203C)
internal val WebLine = Color(0xFF26335A)
internal val WebGold = Color(0xFFF2B01E)
internal val WebTeal = Color(0xFF2DD4BF)
internal val WebText = Color(0xFFEEF1FF)
internal val WebMuted = Color(0xFF9AA3C7)
internal fun webCostColor(cost: Int): Color = when (cost) {
    2 -> Color(0xFF22C55E); 3 -> Color(0xFF3B82F6); 4 -> Color(0xFFA855F7)
    5 -> Color(0xFFF59E0B); 7 -> Color(0xFFFF5D8F); else -> Color(0xFF9AA3B2)
}

@Composable
internal fun NativePage(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().background(WebBg).verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp), content = content
    )
}
@Composable internal fun WebBack(label: String, onClick: () -> Unit) {
    Text(label, color = WebTeal, fontSize = 15.sp, modifier = Modifier.clickable { onClick() }.padding(bottom = 6.dp))
}
@Composable internal fun WebH1(text: String) =
    Text(text, color = WebText, fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
@Composable internal fun WebH2(text: String) =
    Text(text, color = WebGold, fontSize = 16.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
@Composable internal fun WebSub(text: String) =
    Text(text, color = WebMuted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 10.dp))
@Composable internal fun WebBody(text: String, modifier: Modifier = Modifier) =
    Text(text, color = WebText, fontSize = 14.sp, lineHeight = 20.sp, modifier = modifier)
@Composable internal fun WebMutedText(text: String, modifier: Modifier = Modifier) =
    Text(text, color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = modifier)

@Composable
internal fun WebCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
                     borderColor: Color = WebLine,
                     content: @Composable ColumnScope.() -> Unit) {
    var m = modifier.fillMaxWidth().padding(bottom = 12.dp)
        .clip(RoundedCornerShape(14.dp)).background(WebCard)
        .border(1.dp, borderColor, RoundedCornerShape(14.dp))
    if (onClick != null) m = m.clickable { onClick() }
    Column(m.padding(14.dp), content = content)
}
@Composable internal fun WebCardTitle(text: String) =
    Text(text, color = WebText, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp)
@Composable internal fun WebCardMeta(text: String) =
    Text(text, color = WebMuted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 2.dp))
@Composable
internal fun WebNotice(text: String) {
    Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(12.dp))
        .background(WebGold.copy(alpha = 0.10f)).border(1.dp, WebGold.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
        .padding(horizontal = 13.dp, vertical = 11.dp)) {
        Text(text, color = WebText, fontSize = 13.5.sp, lineHeight = 20.sp)
    }
}
@Composable
internal fun WebPill(text: String, color: Color = WebText, border: Color = WebLine) {
    Box(Modifier.clip(RoundedCornerShape(999.dp)).background(WebBg2)
        .border(1.dp, border, RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 3.dp)) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
@Composable
internal fun WebThumb(url: String?, name: String, size: Dp = 24.dp, radius: Dp = 7.dp,
                      border: Color? = null, locked: Boolean = false) {
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(WebBg2)
        .then(if (border != null) Modifier.border(2.dp, border, RoundedCornerShape(radius)) else Modifier),
        contentAlignment = Alignment.Center) {
        Text(name.take(2).uppercase(), color = WebMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        if (!url.isNullOrBlank()) AsyncImage(url, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (locked) {
            // Padlock badge (Jordon, 22 Dec) — same bottom-left dark
            // pill as every other face in the app and on the website.
            Box(
                Modifier.align(Alignment.BottomStart)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xD90A1128))
                    .padding(horizontal = 1.dp)
            ) {
                Text("\uD83D\uDD13", fontSize = 9.sp, maxLines = 1)
            }
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebChip(label: String, selected: Boolean = false, iconUrl: String? = null,
                     onClick: (() -> Unit)? = null) {
    var m = Modifier.clip(RoundedCornerShape(999.dp))
        .background(if (selected) WebGold.copy(alpha = 0.14f) else WebCard)
        .border(1.dp, if (selected) WebGold else WebLine, RoundedCornerShape(999.dp))
    if (onClick != null) m = m.clickable { onClick() }
    // Parity pass 2: 48dp min-height made every chip row on the
    // tools/finder screens read oversized next to the website's
    // ~37px pills — 40dp keeps a comfortable tap target at web size.
    Row(m.defaultMinSize(minHeight = 40.dp).padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (iconUrl != null) WebThumb(iconUrl, label)
        Text(label, color = WebText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable
internal fun WebSearch(value: String, placeholder: String, onChange: (String) -> Unit,
                       modifier: Modifier = Modifier) {
    OutlinedTextField(value, onChange, modifier.fillMaxWidth().padding(bottom = 10.dp),
        placeholder = { Text(placeholder, color = WebMuted, fontSize = 15.sp) },
        singleLine = true, shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = WebText, unfocusedTextColor = WebText,
            focusedContainerColor = WebCard, unfocusedContainerColor = WebCard,
            focusedBorderColor = WebTeal, unfocusedBorderColor = WebLine,
            cursorColor = WebTeal))
}
@Composable
internal fun WebNumberField(label: String, value: String, onChange: (String) -> Unit,
                            modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = WebMuted, fontSize = 13.sp, lineHeight = 18.sp)
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(top = 4.dp),
            singleLine = true, shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = WebText, unfocusedTextColor = WebText,
                focusedContainerColor = WebCard, unfocusedContainerColor = WebCard,
                focusedBorderColor = WebTeal, unfocusedBorderColor = WebLine, cursorColor = WebTeal))
    }
}
@Composable
internal fun WebTextField(label: String, value: String, placeholder: String,
                          onChange: (String) -> Unit, modifier: Modifier = Modifier,
                          readOnly: Boolean = false) {
    Column(modifier) {
        if (label.isNotBlank()) Text(label, color = WebMuted, fontSize = 13.sp)
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(top = 4.dp),
            placeholder = { Text(placeholder, color = WebMuted) }, singleLine = true,
            readOnly = readOnly, shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = WebText, unfocusedTextColor = WebText,
                focusedContainerColor = WebCard, unfocusedContainerColor = WebCard,
                focusedBorderColor = WebTeal, unfocusedBorderColor = WebLine, cursorColor = WebTeal))
    }
}
@Composable
internal fun WebButton(text: String, kind: String = "gold", modifier: Modifier = Modifier,
                       onClick: () -> Unit) {
    val bg = when (kind) { "gold" -> WebGold; "teal" -> WebTeal.copy(alpha = 0.12f); else -> WebCard }
    val fg = when (kind) { "gold" -> Color(0xFF1A1200); "teal" -> WebTeal; else -> WebText }
    val border = when (kind) { "teal" -> WebTeal; "ghost" -> WebLine; else -> Color.Transparent }
    Box(modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(14.dp)).background(bg)
        .border(1.dp, border, RoundedCornerShape(14.dp)).clickable { onClick() }
        .padding(horizontal = 18.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}
@Composable
internal fun WebSelect(label: String, value: String, options: List<String>,
                       onSelect: (String) -> Unit, modifier: Modifier = Modifier,
                       searchable: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        if (label.isNotBlank()) Text(label, color = WebMuted, fontSize = 13.sp, lineHeight = 18.sp)
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(WebCard).border(1.dp, WebLine, RoundedCornerShape(12.dp))
            .clickable { open = true }.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(value, color = WebText, fontSize = 15.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("▾", color = WebMuted, fontSize = 15.sp)
            }
        }
    }
    if (open) {
        var q by remember { mutableStateOf("") }
        val shown = if (q.isBlank()) options else options.filter { it.contains(q, true) }
        AlertDialog(onDismissRequest = { open = false },
            containerColor = WebBg2, titleContentColor = WebText, textContentColor = WebText,
            title = { Text(label.ifBlank { "Choose" }) },
            text = {
                Column {
                    if (searchable) WebSearch(q, "Search…", { q = it })
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(shown, key = { it }) { option ->
                            Text(option, color = if (option == value) WebGold else WebText,
                                fontSize = 15.sp, modifier = Modifier.fillMaxWidth()
                                    .clickable { onSelect(option); open = false }
                                    .padding(vertical = 10.dp, horizontal = 4.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close", color = WebTeal) } })
    }
}
@Composable
internal fun WebTable(headers: List<String>, rows: List<List<String>>) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            headers.forEach { h ->
                Text(h.uppercase(), color = WebMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 7.dp))
            }
        }
        HorizontalDivider(color = WebLine)
        rows.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { cell ->
                    Text(cell, color = WebText, fontSize = 13.5.sp, lineHeight = 19.sp,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 7.dp))
                }
            }
            if (index < rows.lastIndex) HorizontalDivider(color = WebLine)
        }
    }
}
@Composable
internal fun WebStats(stats: List<Triple<String, String, Boolean>>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(12.dp))
        .border(1.dp, WebLine, RoundedCornerShape(12.dp)).background(WebBg2)) {
        stats.forEachIndexed { index, (label, value, gold) ->
            if (index > 0) Box(Modifier.width(1.dp).height(54.dp).background(WebLine))
            Column(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = WebMuted, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(value, color = if (gold) WebGold else WebTeal, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
@Composable
internal fun NativeLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(WebBg), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = WebTeal)
    }
}
