package com.example.ui.screens

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

internal data class NativeCatalog(
    val guides: JSONObject,
    val traits: JSONObject,
    val teamCodes: JSONObject,
    val catalog: JSONObject
) {
    val champions: List<JSONObject> by lazy {
        val details = catalog.optJSONObject("championDetails") ?: JSONObject()
        details.keys().asSequence().mapNotNull { details.optJSONObject(it) }.toList()
    }
    val items: List<JSONObject> by lazy { catalog.optJSONArray("items").objects() }
    val augments: List<JSONObject> by lazy { catalog.optJSONArray("augments").objects() }
    val traitNames: List<String> by lazy {
        champions.flatMap { it.optJSONArray("traits").strings() }.distinct().sorted()
    }
    fun champion(name: String): JSONObject? =
        champions.firstOrNull { it.optString("name").equals(name, true) }
            ?: champions.firstOrNull { normKey(it.optString("name")) == normKey(name) }
    fun item(name: String): JSONObject? = items.firstOrNull { it.optString("name").equals(name, true) }
    fun traitDetail(name: String): JSONObject? {
        val all = traits.optJSONObject("traits") ?: return null
        return all.optJSONObject(resolveTrait(name))
    }
    fun resolveTrait(name: String): String =
        traitNames.firstOrNull { it == name }
            ?: traitNames.firstOrNull { normKey(it) == normKey(name) }
            ?: name
    fun traitDisplay(name: String): String =
        traitDetail(name)?.optString("displayName")?.ifBlank { name } ?: name
    fun traitBreakpoints(name: String): String {
        val detail = traitDetail(name) ?: return ""
        return traitTiers(detail).map { it.optString("label").ifBlank { it.optInt("at").toString() } }
            .distinct().joinToString(" / ")
    }
    fun icon(kind: String, name: String): String? {
        val mapName = when (kind) {
            "champ" -> "championIcons"; "item" -> "itemIcons"
            "aug" -> "augmentIcons"; else -> "traitIcons"
        }
        val map = catalog.optJSONObject(mapName) ?: return null
        val raw = map.optString(name).ifBlank {
            map.keys().asSequence().firstOrNull { normKey(it) == normKey(name) }
                ?.let { map.optString(it) }.orEmpty()
        }
        if (raw.isBlank()) return null
        return if (raw.startsWith("http")) raw else "https://js-tft.co.uk/" + raw.trimStart('/')
    }
}

internal fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}
internal fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).map { optString(it) }.filter { it.isNotBlank() }
}
internal fun normKey(value: String): String =
    value.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
internal fun traitTiers(detail: JSONObject): List<JSONObject> {
    val direct = detail.optJSONArray("tiers").objects()
    if (direct.isNotEmpty()) return direct
    return detail.optJSONArray("groups").objects().flatMap { it.optJSONArray("tiers").objects() }
}

private object NativeToolsCache {
    @Volatile var value: NativeCatalog? = null
}

@Composable
internal fun rememberNativeCatalog(): NativeCatalog? {
    val context = LocalContext.current
    var data by remember { mutableStateOf(NativeToolsCache.value) }
    LaunchedEffect(Unit) {
        if (data == null) {
            data = withContext(Dispatchers.IO) { loadNativeCatalog(context.applicationContext) }
            NativeToolsCache.value = data
        }
    }
    return data
}

private fun loadNativeCatalog(context: Context): NativeCatalog? = runCatching {
    fun load(file: String): JSONObject {
        val live = runCatching {
            val conn = URL("https://js-tft.co.uk/data/$file").openConnection() as HttpURLConnection
            conn.connectTimeout = 5000; conn.readTimeout = 5000
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.inputStream.bufferedReader().use { it.readText() }
        }.getOrNull()
        val text = live ?: context.assets.open(file).bufferedReader().use { it.readText() }
        return JSONObject(text)
    }
    NativeCatalog(
        guides = load("set19_guides.json"),
        traits = load("set19_trait_details.json"),
        teamCodes = load("teamplanner_codes.json"),
        catalog = load("set19_pbe_catalog_preload.json")
    )
}.getOrNull()
