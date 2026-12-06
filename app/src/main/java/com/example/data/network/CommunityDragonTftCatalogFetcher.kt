package com.example.data.network

import com.example.data.model.AugmentTier
import com.example.data.model.TftEnvironment
import com.example.ui.components.TftAssetIconResolver
import com.example.ui.components.formatChampionDisplayName
import com.example.ui.components.formatRiotAssetLabel
import com.example.ui.components.sanitizeTftDescription
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

data class CDragonChampionRecord(
    val apiName: String,
    val name: String,
    val cost: Int,
    val traits: List<String>,
    val abilityName: String,
    val abilityDescription: String,
    val iconUrl: String
)

data class CDragonItemRecord(
    val apiName: String,
    val name: String,
    val description: String,
    val components: List<String>,
    val iconUrl: String,
    val isCurrentSetSpecific: Boolean
)

data class CDragonAugmentRecord(
    val apiName: String,
    val name: String,
    val description: String,
    val rarity: AugmentTier,
    val iconUrl: String,
    val isCurrentSetSpecific: Boolean
)

data class CDragonTraitRecord(
    val apiName: String,
    val name: String,
    val description: String,
    val breakpoints: List<Int>,
    val iconUrl: String
)

data class CDragonSetCatalogSnapshot(
    val environment: TftEnvironment,
    val setNumber: Int,
    val setName: String,
    val champions: List<CDragonChampionRecord>,
    val traits: List<CDragonTraitRecord> = emptyList(),
    val items: List<CDragonItemRecord>,
    val augments: List<CDragonAugmentRecord>,
    val championIcons: Map<String, String>,
    val championCosts: Map<String, Int>,
    val championTraits: Map<String, List<String>>,
    val championAbilities: Map<String, Pair<String, String>>,
    val traitIcons: Map<String, String>,
    val traitDescriptions: Map<String, String>,
    val itemIcons: Map<String, String>,
    val itemDescriptions: Map<String, String>,
    val itemComponents: Map<String, List<String>>,
    val augmentIcons: Map<String, String>,
    val augmentDescriptions: Map<String, String>,
    val fetchedFromNetwork: Boolean,
    val notModified: Boolean = false,
    val hasAuthoritativeSetAugmentList: Boolean = false,
    val hasAuthoritativeSetItemList: Boolean = false
)

/**
 * Dynamically fetches the latest Riot CommunityDragon TFT catalog (`en_us.json`) for
 * both LIVE (`latest`) and PBE (`pbe`) with HTTP ETag / Last-Modified caching.
 *
 * Automatically adapts to newly released sets (Set 19: Prismatic Tour, Set 20+, etc.),
 * unlockable 7-cost champions, new traits, items, recipes, and augments as soon as Riot
 * publishes them — with near-zero bandwidth on unchanged 304 responses.
 */
class CommunityDragonTftCatalogFetcher(
    private val client: OkHttpClient = RiotApiClientFactory.publicOkHttp
) {
    private data class CachedHttpEntry(
        val etag: String?,
        val lastModified: String?,
        val snapshot: CDragonSetCatalogSnapshot,
        val fetchedAtMillis: Long
    )

    fun fetchSetCatalog(
        environment: TftEnvironment,
        forceNetworkCheck: Boolean = false
    ): CDragonSetCatalogSnapshot? {
        val branch = if (environment == TftEnvironment.PBE) "pbe" else "latest"
        val url = "https://raw.communitydragon.org/$branch/cdragon/tft/en_us.json"
        val now = System.currentTimeMillis()
        val cached = cacheByEnv[environment]
        if (!forceNetworkCheck && cached != null && (now - cached.fetchedAtMillis) < MIN_RECHECK_INTERVAL_MS) {
            return cached.snapshot.copy(fetchedFromNetwork = false, notModified = true)
        }

        val httpClient = client.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "TFTsHelper/1.0 (Android)")
            .header("Accept", "application/json")
        cached?.etag?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("If-None-Match", it) }
        cached?.lastModified?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("If-Modified-Since", it) }

        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 304 && cached != null) {
                    cacheByEnv[environment] = cached.copy(fetchedAtMillis = now)
                    return@use cached.snapshot.copy(fetchedFromNetwork = true, notModified = true)
                }
                if (!resp.isSuccessful) {
                    return@use cached?.snapshot?.copy(fetchedFromNetwork = false, notModified = false)
                }
                val body = resp.body?.string()?.takeIf { it.isNotBlank() }
                    ?: return@use cached?.snapshot?.copy(fetchedFromNetwork = false, notModified = false)
                val parsed = parseCDragonTftJson(body, environment, branch)
                    ?: return@use cached?.snapshot?.copy(fetchedFromNetwork = false, notModified = false)
                cacheByEnv[environment] = CachedHttpEntry(
                    etag = resp.header("ETag"),
                    lastModified = resp.header("Last-Modified"),
                    snapshot = parsed,
                    fetchedAtMillis = now
                )
                parsed
            }
        }.getOrElse {
            cached?.snapshot?.copy(fetchedFromNetwork = false, notModified = false)
        }
    }

    internal fun parseCDragonTftJson(
        rawJson: String,
        environment: TftEnvironment,
        branch: String = if (environment == TftEnvironment.PBE) "pbe" else "latest"
    ): CDragonSetCatalogSnapshot? {
        return runCatching {
            val root = JSONObject(rawJson)
            val chosenSet = selectLatestStandardSet(root) ?: return@runCatching null
            val setNumber = chosenSet.first
            val setObj = chosenSet.second
            val rawSetName = setObj.optString("name").trim()
            val rawEmbeddedSetNum = Regex("""Set\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(rawSetName)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val setName = when {
                rawEmbeddedSetNum != null && rawEmbeddedSetNum != setNumber -> "Set $setNumber"
                rawSetName.contains("Set", ignoreCase = true) -> rawSetName
                rawSetName.isNotBlank() -> "Set $setNumber: $rawSetName"
                else -> "Set $setNumber"
            }

            val champRecords = mutableListOf<CDragonChampionRecord>()
            val champIcons = LinkedHashMap<String, String>()
            val champCosts = LinkedHashMap<String, Int>()
            val champTraits = LinkedHashMap<String, List<String>>()
            val champAbilities = LinkedHashMap<String, Pair<String, String>>()
            val seenChamps = HashSet<String>()

            val champsArr = setObj.optJSONArray("champions")
            if (champsArr != null) {
                for (i in 0 until champsArr.length()) {
                    val obj = champsArr.optJSONObject(i) ?: continue
                    val apiName = obj.optString("apiName").trim()
                    val rawName = obj.optString("name").trim()
                    val cost = obj.optInt("cost", 0)
                    val traitsArr = obj.optJSONArray("traits")
                    val traits = if (traitsArr != null) {
                        (0 until traitsArr.length()).mapNotNull { tIdx ->
                            traitsArr.optString(tIdx).trim().takeIf { it.isNotBlank() }
                        }
                    } else {
                        emptyList()
                    }
                    if (cost !in 1..7 || traits.isEmpty()) continue
                    if (isNonPlayableUnit(apiName, rawName)) continue
                    val explicitChampSet = extractExplicitSetNumber(apiName)
                    if (explicitChampSet != null && explicitChampSet != setNumber) continue

                    val displayName = formatChampionDisplayName(rawName.ifBlank { apiName })
                    if (displayName.isBlank()) continue
                    val norm = normKey(displayName)
                    if (norm.isBlank() || !seenChamps.add(norm)) continue

                    // tileIcon is the clear square face portrait; squareIcon is wide
                    // splash art that crops to a dark, muddy sliver in roster tiles.
                    val iconPath = obj.optString("tileIcon")
                        .ifBlank { obj.optString("squareIcon") }
                        .ifBlank { obj.optString("icon") }
                    val iconUrl = toCDragonAssetUrl(iconPath, branch)

                    val abilityObj = obj.optJSONObject("ability")
                    val abilityName = abilityObj?.optString("name")?.trim().orEmpty()
                    val abilityDesc = buildReadableAbilityDescription(abilityObj)

                    val cleanTraits = traits.map { formatRiotAssetLabel(it).ifBlank { it } }.distinct()
                    champRecords.add(
                        CDragonChampionRecord(
                            apiName = apiName,
                            name = displayName,
                            cost = cost,
                            traits = cleanTraits,
                            abilityName = abilityName,
                            abilityDescription = abilityDesc,
                            iconUrl = iconUrl
                        )
                    )
                    if (iconUrl.isNotBlank()) {
                        champIcons[displayName] = iconUrl
                        if (apiName.isNotBlank()) champIcons[apiName] = iconUrl
                    }
                    champCosts[displayName] = cost
                    if (apiName.isNotBlank()) champCosts[apiName] = cost
                    champTraits[displayName] = cleanTraits
                    if (apiName.isNotBlank()) champTraits[apiName] = cleanTraits
                    if (abilityName.isNotBlank() || abilityDesc.isNotBlank()) {
                        champAbilities[displayName] = abilityName to abilityDesc
                        if (apiName.isNotBlank()) champAbilities[apiName] = abilityName to abilityDesc
                    }
                }
            }

            if (champRecords.isEmpty()) return@runCatching null

            val traitRecords = mutableListOf<CDragonTraitRecord>()
            val traitIcons = LinkedHashMap<String, String>()
            val traitDescs = LinkedHashMap<String, String>()
            val seenTraits = HashSet<String>()
            val traitsArr = setObj.optJSONArray("traits")
            if (traitsArr != null) {
                for (i in 0 until traitsArr.length()) {
                    val obj = traitsArr.optJSONObject(i) ?: continue
                    val apiName = obj.optString("apiName").trim()
                    val rawTraitName = obj.optString("name").trim()
                    val name = formatRiotAssetLabel(rawTraitName).ifBlank { rawTraitName }
                    if (name.isBlank() || name.length <= 2 || name.equals("DA", ignoreCase = true)) continue
                    val norm = normKey(name)
                    if (norm.isBlank() || !seenTraits.add(norm)) continue
                    val iconUrl = toCDragonAssetUrl(obj.optString("icon"), branch)
                    if (iconUrl.isNotBlank()) {
                        traitIcons[name] = iconUrl
                        if (apiName.isNotBlank()) traitIcons[apiName] = iconUrl
                    }
                    val effectsArr = obj.optJSONArray("effects")
                    val breakpoints = extractTraitBreakpoints(effectsArr)
                    val desc = buildReadableTraitDescription(obj.optString("desc").trim(), effectsArr, breakpoints)
                    if (desc.isNotBlank()) {
                        traitDescs[name] = desc
                        if (apiName.isNotBlank()) traitDescs[apiName] = desc
                    }
                    traitRecords.add(
                        CDragonTraitRecord(
                            apiName = apiName,
                            name = name,
                            description = desc,
                            breakpoints = breakpoints,
                            iconUrl = iconUrl
                        )
                    )
                }
            }

            // Authoritative per-set allowlists published inside setData[i] (if present in Riot en_us.json)
            val setActiveAugmentIds = HashSet<String>()
            setObj.optJSONArray("augments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim()
                    if (id.isNotBlank()) setActiveAugmentIds.add(id.lowercase(Locale.US))
                }
            }
            val setActiveItemIds = HashSet<String>()
            setObj.optJSONArray("items")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim()
                    if (id.isNotBlank()) setActiveItemIds.add(id.lowercase(Locale.US))
                }
            }

            // Build complete set of active trait keys from this set's traits AND champions
            val activeTraitNorms = HashSet<String>(seenTraits).apply {
                champRecords.forEach { c ->
                    c.traits.forEach { t ->
                        val n = normKey(t)
                        if (n.length >= 2) add(n)
                    }
                }
            }

            // Build lookup for item apiName -> human name so recipes resolve cleanly
            val allItemsArr = root.optJSONArray("items")
            val itemNameByApi = HashMap<String, String>(512)
            if (allItemsArr != null) {
                for (i in 0 until allItemsArr.length()) {
                    val obj = allItemsArr.optJSONObject(i) ?: continue
                    val apiName = obj.optString("apiName").trim()
                    val name = formatRiotAssetLabel(obj.optString("name").trim())
                    if (apiName.isNotBlank() && name.isNotBlank()) {
                        itemNameByApi[apiName] = name
                    }
                }
            }

            val itemRecords = mutableListOf<CDragonItemRecord>()
            val augRecords = mutableListOf<CDragonAugmentRecord>()
            val itemIcons = LinkedHashMap<String, String>()
            val itemDescs = LinkedHashMap<String, String>()
            val itemComps = LinkedHashMap<String, List<String>>()
            val augIcons = LinkedHashMap<String, String>()
            val augDescs = LinkedHashMap<String, String>()
            val seenItems = HashSet<String>()
            val seenAugs = HashSet<String>()

            val currentSetPrefix = "TFT${setNumber}_"
            val currentDaPrefix = "DA_${setNumber}_"
            val hasAuthoritativeAugAllowlist = setActiveAugmentIds.size >= 15
            val hasAuthoritativeItemAllowlist = setActiveItemIds.size >= 15

            if (allItemsArr != null) {
                for (i in 0 until allItemsArr.length()) {
                    val obj = allItemsArr.optJSONObject(i) ?: continue
                    val apiName = obj.optString("apiName").trim()
                    val rawName = obj.optString("name").trim()
                    val iconPath = obj.optString("icon").trim()
                    if (apiName.isBlank() || rawName.isBlank()) continue
                    if (isIgnoredItemOrAugment(apiName, rawName, iconPath)) continue

                    val apiLower = apiName.lowercase(Locale.US)
                    val inSetAugAllowlist = setActiveAugmentIds.contains(apiLower)
                    val inSetItemAllowlist = setActiveItemIds.contains(apiLower)

                    val isAugment = inSetAugAllowlist ||
                        apiName.contains("Augment", ignoreCase = true) ||
                        iconPath.contains("/augments/", ignoreCase = true) ||
                        (apiName.startsWith("DA_", ignoreCase = true) && !apiName.contains("_Item_", ignoreCase = true) && !apiName.contains("Emblem", ignoreCase = true))

                    val setMatch = extractExplicitSetNumber(apiName)
                    val isCurrentSet = inSetAugAllowlist ||
                        inSetItemAllowlist ||
                        apiName.startsWith(currentSetPrefix, ignoreCase = true) ||
                        apiName.startsWith(currentDaPrefix, ignoreCase = true) ||
                        setMatch == setNumber

                    val isEvergreenCoreItem = !isAugment && (
                        apiName.startsWith("TFT_Item_", ignoreCase = true) ||
                            apiName.startsWith("TFT4_Item_Ornn", ignoreCase = true) ||
                            (apiName.startsWith("TFT5_Item_", ignoreCase = true) && !apiName.contains("Emblem", ignoreCase = true)) ||
                            apiName.startsWith("TFT9_Item_Ornn", ignoreCase = true) ||
                            apiName.startsWith("TFT9_Item_Support", ignoreCase = true) ||
                            apiName.startsWith("TFT9_Item_Crown", ignoreCase = true)
                        )

                    if (isAugment) {
                        if (hasAuthoritativeAugAllowlist) {
                            if (!inSetAugAllowlist && setMatch != setNumber) continue
                        } else {
                            // Never allow augments tagged with another Set number (e.g. DA_18_*, TFT18_*)
                            if (setMatch != null && setMatch != setNumber) continue
                            val isEvergreenAug = setMatch == null && (
                                apiName.startsWith("TFT_Augment_", ignoreCase = true) ||
                                    apiName.startsWith("DA_", ignoreCase = true)
                                )
                            if (!isCurrentSet && !isEvergreenAug) continue
                        }
                    } else {
                        if (hasAuthoritativeItemAllowlist) {
                            if (!inSetItemAllowlist && setMatch != setNumber && !isEvergreenCoreItem) continue
                        } else {
                            if (setMatch != null && setMatch != setNumber && !isEvergreenCoreItem) continue
                            if (!isCurrentSet && !isEvergreenCoreItem && setMatch != null) continue
                        }
                    }

                    val cleanName = formatRiotAssetLabel(rawName)
                    if (cleanName.isBlank() || cleanName.contains("null", ignoreCase = true)) continue
                    if (!isAugment && (TftAssetIconResolver.isBoardPropOrInstrument(cleanName) || TftAssetIconResolver.isBoardPropOrInstrument(apiName))) {
                        continue
                    }
                    val norm = normKey(cleanName)
                    if (norm.isBlank()) continue

                    val iconUrl = toCDragonAssetUrl(iconPath, branch)
                    val effectsObj = obj.optJSONObject("effects")
                    val resolvedDesc = substituteTemplateVariables(obj.optString("desc"), effectsObj)

                    if (isAugment) {
                        // Drop any trait/emblem augment referencing a trait not active in this set
                        if (!inSetAugAllowlist && isForeignTraitAugment(apiName, cleanName, resolvedDesc, activeTraitNorms)) {
                            continue
                        }
                        if (!seenAugs.add(norm) && !isCurrentSet) continue
                        val rarity = inferAugmentRarity(apiName, cleanName, iconPath)
                        augRecords.add(
                            CDragonAugmentRecord(
                                apiName = apiName,
                                name = cleanName,
                                description = resolvedDesc,
                                rarity = rarity,
                                iconUrl = iconUrl,
                                isCurrentSetSpecific = isCurrentSet
                            )
                        )
                        if (iconUrl.isNotBlank()) {
                            augIcons[cleanName] = iconUrl
                            augIcons[apiName] = iconUrl
                        }
                        if (resolvedDesc.isNotBlank()) {
                            augDescs[cleanName] = resolvedDesc
                        }
                    } else {
                        // Strictly reject retired-set emblems that don't belong to this set's active traits
                        if (cleanName.contains("Emblem", ignoreCase = true)) {
                            if (!inSetItemAllowlist && setMatch != null && setMatch != setNumber) continue
                            if (!inSetItemAllowlist && activeTraitNorms.size >= 6) {
                                val emblemTrait = extractEmblemTraitName(cleanName)
                                if (emblemTrait != null && !activeTraitNorms.contains(normKey(emblemTrait))) {
                                    continue
                                }
                            }
                        }
                        if (!seenItems.add(norm) && !isCurrentSet) continue
                        val compArr = obj.optJSONArray("composition")
                        val components = if (compArr != null) {
                            (0 until compArr.length()).mapNotNull { cIdx ->
                                val compId = compArr.optString(cIdx).trim()
                                val resolved = itemNameByApi[compId] ?: formatRiotAssetLabel(compId)
                                resolved.takeIf { it.isNotBlank() }
                            }
                        } else {
                            emptyList()
                        }
                        itemRecords.add(
                            CDragonItemRecord(
                                apiName = apiName,
                                name = cleanName,
                                description = resolvedDesc,
                                components = components,
                                iconUrl = iconUrl,
                                isCurrentSetSpecific = isCurrentSet
                            )
                        )
                        if (iconUrl.isNotBlank()) {
                            itemIcons[cleanName] = iconUrl
                            itemIcons[apiName] = iconUrl
                        }
                        if (resolvedDesc.isNotBlank()) {
                            itemDescs[cleanName] = resolvedDesc
                        }
                        if (components.isNotEmpty()) {
                            itemComps[cleanName] = components
                        }
                    }
                }
            }

            CDragonSetCatalogSnapshot(
                environment = environment,
                setNumber = setNumber,
                setName = setName,
                champions = champRecords,
                traits = traitRecords,
                items = itemRecords,
                augments = augRecords,
                championIcons = champIcons,
                championCosts = champCosts,
                championTraits = champTraits,
                championAbilities = champAbilities,
                traitIcons = traitIcons,
                traitDescriptions = traitDescs,
                itemIcons = itemIcons,
                itemDescriptions = itemDescs,
                itemComponents = itemComps,
                augmentIcons = augIcons,
                augmentDescriptions = augDescs,
                fetchedFromNetwork = true,
                notModified = false,
                hasAuthoritativeSetAugmentList = hasAuthoritativeAugAllowlist,
                hasAuthoritativeSetItemList = hasAuthoritativeItemAllowlist
            )
        }.getOrNull()
    }

    private fun selectLatestStandardSet(root: JSONObject): Pair<Int, JSONObject>? {
        val candidates = mutableListOf<Triple<Int, Int, JSONObject>>() // (setNumber, priorityScore, obj)

        // 1. `setData` array (authoritative in CommunityDragon en_us.json)
        val setDataArr = root.optJSONArray("setData")
        if (setDataArr != null) {
            for (i in 0 until setDataArr.length()) {
                val obj = setDataArr.optJSONObject(i) ?: continue
                val num = obj.optInt("number", -1)
                if (num !in 10..99) continue
                val mutator = obj.optString("mutator").trim()
                val champsCount = obj.optJSONArray("champions")?.length() ?: 0
                if (champsCount < 20) continue
                val isAux = isAuxiliaryMutator(mutator)
                val exactMutator = mutator.equals("TFTSet$num", ignoreCase = true)
                val score = (if (!isAux) 1000 else 0) + (if (exactMutator) 500 else 0) + champsCount
                candidates.add(Triple(num, score, obj))
            }
        }

        // 2. `sets` map keyed by set number ("19", "20", etc.)
        val setsObj = root.optJSONObject("sets")
        if (setsObj != null) {
            val keys = setsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val num = k.toIntOrNull() ?: continue
                if (num !in 10..99) continue
                val obj = setsObj.optJSONObject(k) ?: continue
                val champsCount = obj.optJSONArray("champions")?.length() ?: 0
                if (champsCount < 20) continue
                candidates.add(Triple(num, 900 + champsCount, obj))
            }
        }

        if (candidates.isEmpty()) return null
        val maxSetNum = candidates.maxOf { it.first }
        val bestForMax = candidates
            .filter { it.first == maxSetNum }
            .maxByOrNull { it.second }
            ?: return null
        return bestForMax.first to bestForMax.third
    }

    private fun isAuxiliaryMutator(mutator: String): Boolean {
        if (mutator.isBlank()) return false
        return mutator.contains("Event", ignoreCase = true) ||
            mutator.contains("Revival", ignoreCase = true) ||
            mutator.contains("Tutorial", ignoreCase = true) ||
            mutator.contains("Choncc", ignoreCase = true) ||
            mutator.contains("PVE", ignoreCase = true) ||
            mutator.contains("Turbo", ignoreCase = true)
    }

    private fun isNonPlayableUnit(apiName: String, rawName: String): Boolean {
        val combined = "$apiName $rawName"
        return NON_PLAYABLE_REGEX.containsMatchIn(combined)
    }

    private fun isIgnoredItemOrAugment(apiName: String, rawName: String, iconPath: String): Boolean {
        val combined = "$apiName $rawName $iconPath"
        return combined.contains("Debug", ignoreCase = true) ||
            combined.contains("Tutorial", ignoreCase = true) ||
            combined.contains("Consumable", ignoreCase = true) ||
            combined.contains("Corrupted", ignoreCase = true) ||
            combined.contains("Missing-", ignoreCase = true) ||
            combined.contains("Placeholder", ignoreCase = true) ||
            rawName.startsWith("tft_", ignoreCase = true) ||
            rawName.startsWith("TFTSet", ignoreCase = true)
    }

    private fun inferAugmentRarity(apiName: String, name: String, iconPath: String): AugmentTier {
        val combined = "$apiName $name $iconPath"
        return when {
            combined.contains("Prismatic", ignoreCase = true) ||
                combined.contains("Crown", ignoreCase = true) ||
                iconPath.contains("_iii.", ignoreCase = true) ||
                iconPath.contains("3.png", ignoreCase = true) ||
                iconPath.contains("3.tex", ignoreCase = true) ||
                name.endsWith(" III") -> AugmentTier.PRISMATIC
            combined.contains("Silver", ignoreCase = true) ||
                iconPath.contains("_i.", ignoreCase = true) ||
                iconPath.contains("1.png", ignoreCase = true) ||
                iconPath.contains("1.tex", ignoreCase = true) ||
                name.endsWith(" I") -> AugmentTier.SILVER
            else -> AugmentTier.GOLD
        }
    }

    private fun buildReadableAbilityDescription(abilityObj: JSONObject?): String {
        if (abilityObj == null) return ""
        val rawDesc = abilityObj.optString("desc").trim()
        if (rawDesc.isBlank()) return ""
        val varsArr = abilityObj.optJSONArray("variables")
        val valueMap = HashMap<String, String>()
        if (varsArr != null) {
            for (i in 0 until varsArr.length()) {
                val vObj = varsArr.optJSONObject(i) ?: continue
                val vName = vObj.optString("name").trim()
                val arr = vObj.optJSONArray("value")
                if (vName.isNotBlank() && arr != null) {
                    val formatted = formatStarScalingArray(arr)
                    if (formatted.isNotBlank()) {
                        valueMap[vName.lowercase(Locale.US)] = formatted
                    }
                }
            }
        }
        val replaced = TEMPLATE_TOKEN_REGEX.replace(rawDesc) { m ->
            val token = m.groupValues[1].trim()
            val baseKey = token.substringBefore('*').trim().lowercase(Locale.US)
            val multiplier = token.substringAfter('*', "").toDoubleOrNull()
            val direct = valueMap[baseKey] ?: valueMap[baseKey.removePrefix("modified")]
            if (direct != null) {
                if (multiplier != null && multiplier != 1.0) {
                    scaleFormattedValues(direct, multiplier)
                } else {
                    direct
                }
            } else {
                ""
            }
        }
        return sanitizeTftDescription(replaced)
    }

    private fun extractTraitBreakpoints(effectsArr: JSONArray?): List<Int> {
        if (effectsArr == null || effectsArr.length() == 0) return emptyList()
        val out = mutableListOf<Int>()
        for (i in 0 until effectsArr.length()) {
            val eObj = effectsArr.optJSONObject(i) ?: continue
            val minUnits = eObj.optInt("minUnits", 0)
            if (minUnits in 1..15) out.add(minUnits)
        }
        return out.distinct().sorted()
    }

    private fun buildReadableTraitDescription(
        rawDesc: String,
        effectsArr: JSONArray?,
        breakpoints: List<Int>
    ): String {
        if (rawDesc.isBlank()) {
            return if (breakpoints.isNotEmpty()) {
                "Breakpoints: ${breakpoints.joinToString(" / ")}"
            } else ""
        }
        // Aggregate variables across effect tiers so `@Var@` expands into `15/30/55`
        val valuesByVar = LinkedHashMap<String, MutableList<Double>>()
        if (effectsArr != null) {
            for (i in 0 until effectsArr.length()) {
                val eObj = effectsArr.optJSONObject(i) ?: continue
                val varsObj = eObj.optJSONObject("variables") ?: continue
                val keys = varsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = varsObj.optDouble(k, Double.NaN)
                    if (!v.isNaN()) {
                        valuesByVar.getOrPut(k.lowercase(Locale.US)) { mutableListOf() }.add(v)
                    }
                }
            }
        }
        val replaced = TEMPLATE_TOKEN_REGEX.replace(rawDesc) { m ->
            val token = m.groupValues[1].trim()
            val baseKey = token.substringBefore('*').trim().lowercase(Locale.US)
            val multiplier = token.substringAfter('*', "").toDoubleOrNull() ?: 1.0
            val list = valuesByVar[baseKey] ?: valuesByVar[baseKey.removePrefix("modified")]
            if (!list.isNullOrEmpty()) {
                val scaled = list.map { it * multiplier }
                if (scaled.all { abs(it - scaled.first()) < 0.001 }) {
                    formatCompactNumber(scaled.first())
                } else {
                    scaled.joinToString("/") { formatCompactNumber(it) }
                }
            } else {
                ""
            }
        }
        val cleaned = sanitizeTftDescription(replaced)
            .replace(Regex("""\s*\(\s*\)"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return cleaned.ifBlank {
            if (breakpoints.isNotEmpty()) "Breakpoints: ${breakpoints.joinToString(" / ")}" else ""
        }
    }

    private fun substituteTemplateVariables(rawDesc: String, effectsObj: JSONObject?): String {
        if (rawDesc.isBlank()) return ""
        val effectMap = HashMap<String, Double>()
        if (effectsObj != null) {
            val keys = effectsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = effectsObj.optDouble(k, Double.NaN)
                if (!v.isNaN()) {
                    effectMap[k.lowercase(Locale.US)] = v
                }
            }
        }
        val replaced = TEMPLATE_TOKEN_REGEX.replace(rawDesc) { m ->
            val token = m.groupValues[1].trim()
            val baseKey = token.substringBefore('*').trim().lowercase(Locale.US)
            val multiplier = token.substringAfter('*', "").toDoubleOrNull() ?: 1.0
            val num = effectMap[baseKey] ?: effectMap[baseKey.removePrefix("modified")]
            if (num != null) {
                formatCompactNumber(num * multiplier)
            } else {
                ""
            }
        }
        return sanitizeTftDescription(replaced)
    }

    private fun formatStarScalingArray(arr: JSONArray): String {
        // Riot stores star values at indices 1, 2, 3 (index 0 is 0-star)
        val nums = mutableListOf<Double>()
        val start = if (arr.length() >= 4) 1 else 0
        val end = minOf(arr.length(), start + 3)
        for (i in start until end) {
            val v = arr.optDouble(i, Double.NaN)
            if (!v.isNaN() && v != 0.0) nums.add(v)
        }
        if (nums.isEmpty()) return ""
        if (nums.all { abs(it - nums.first()) < 0.001 }) {
            return formatCompactNumber(nums.first())
        }
        return nums.joinToString("/") { formatCompactNumber(it) }
    }

    private fun scaleFormattedValues(formatted: String, multiplier: Double): String {
        return formatted.split('/').joinToString("/") { part ->
            val v = part.toDoubleOrNull()
            if (v != null) formatCompactNumber(v * multiplier) else part
        }
    }

    private fun formatCompactNumber(value: Double): String {
        val rounded = value.roundToInt()
        return if (abs(value - rounded) < 0.01) {
            rounded.toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    internal fun toCDragonAssetUrl(rawPath: String?, branch: String): String {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("https://", ignoreCase = true)) return trimmed
        val normalized = trimmed
            .trimStart('/')
            .lowercase(Locale.US)
            .replace(REGEX_TEX_OR_DDS_EXT, ".png")
        return "https://raw.communitydragon.org/$branch/game/$normalized"
    }

    private fun extractExplicitSetNumber(apiName: String): Int? {
        val m = SET_PREFIX_NUMBER_REGEX.find(apiName) ?: SET_EMBEDDED_NUMBER_REGEX.find(apiName)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..99 }
    }

    private fun extractEmblemTraitName(cleanName: String): String? {
        val m = EMBLEM_TRAIT_REGEX.find(cleanName.trim()) ?: return null
        val trait = m.groupValues[1].trim()
        if (trait.length < 3) return null
        val low = trait.lowercase(Locale.US)
        if (low in NON_TRAIT_PREFIX_WORDS) return null
        return trait
    }

    private fun isForeignTraitAugment(
        apiName: String,
        cleanName: String,
        description: String,
        activeTraitNorms: Set<String>
    ): Boolean {
        if (activeTraitNorms.size < 6) return false
        // 1. Direct `<Trait> Crest/Crown/Heart/Soul/Emblem` name check
        val nameMatch = TRAIT_AUGMENT_NAME_REGEX.find(cleanName.trim())
        if (nameMatch != null) {
            val trait = nameMatch.groupValues[1].trim()
            val low = trait.lowercase(Locale.US)
            if (trait.length >= 3 && low !in NON_TRAIT_PREFIX_WORDS && !activeTraitNorms.contains(normKey(trait))) {
                return true
            }
        }
        // 2. API name pattern like `DA_BlackthornTraitAugment`
        val apiTraitMatch = API_TRAIT_AUGMENT_REGEX.find(apiName)
        if (apiTraitMatch != null) {
            val apiTrait = apiTraitMatch.groupValues[1].trim()
            if (apiTrait.length >= 3 && !activeTraitNorms.contains(normKey(apiTrait))) {
                return true
            }
        }
        // 3. Description pattern like `Gain a Flora Fatalis Emblem`
        val descEmblemMatch = DESC_EMBLEM_REGEX.find(description)
        if (descEmblemMatch != null) {
            val trait = descEmblemMatch.groupValues[1].trim()
            val low = trait.lowercase(Locale.US)
            if (trait.length >= 3 && low !in NON_TRAIT_PREFIX_WORDS && !activeTraitNorms.contains(normKey(trait))) {
                return true
            }
        }
        return false
    }

    private fun normKey(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    companion object {
        private const val MIN_RECHECK_INTERVAL_MS = 60_000L // 1 minute minimum before re-hitting CDragon
        private val cacheByEnv = ConcurrentHashMap<TftEnvironment, CachedHttpEntry>()
        private val REGEX_TEX_OR_DDS_EXT = Regex("""\.(?:tex|dds)$""", RegexOption.IGNORE_CASE)
        private val TEMPLATE_TOKEN_REGEX = Regex("""@([^@]+)@""")
        private val SET_PREFIX_NUMBER_REGEX = Regex("""^(?:TFTSet|TFT_Set|TFT|DA_|Set)(\d{1,2})_""", RegexOption.IGNORE_CASE)
        private val SET_EMBEDDED_NUMBER_REGEX = Regex("""(?:_|^)(?:TFTSet|TFT_Set|Set|DA_)(\d{1,2})(?:_|$)""", RegexOption.IGNORE_CASE)
        private val EMBLEM_TRAIT_REGEX = Regex("""^([A-Za-z0-9'&/\-\s]+?)\s+Emblem$""", RegexOption.IGNORE_CASE)
        private val TRAIT_AUGMENT_NAME_REGEX = Regex("""^([A-Za-z0-9'&/\-\s]+?)\s+(?:Crest|Crown|Heart|Soul|Emblem)$""", RegexOption.IGNORE_CASE)
        private val API_TRAIT_AUGMENT_REGEX = Regex("""(?:^|_)(?:DA_|TFT_)?([A-Za-z]+)TraitAugment""", RegexOption.IGNORE_CASE)
        private val DESC_EMBLEM_REGEX = Regex("""\bGain\s+an?\s+([A-Z][A-Za-z0-9'&/\-]+(?:\s+[A-Z][A-Za-z0-9'&/\-]+)?)\s+Emblem\b""")
        private val NON_TRAIT_PREFIX_WORDS = setOf(
            "tactician's", "tacticians", "cursed", "radiant", "random", "class",
            "trait", "elusive", "golden", "silver", "prismatic", "spatula",
            "frying pan", "item", "support", "artifact", "void", "the", "a", "an"
        )
        private val NON_PLAYABLE_REGEX = Regex(
            """(?:dummy|prop|minion|summon|training|chest|turret|herald|carousel|portal|crystal|lifeblossom|stonebark|targetdummy)""",
            RegexOption.IGNORE_CASE
        )

        internal fun clearCacheForTests() {
            cacheByEnv.clear()
        }
    }
}
