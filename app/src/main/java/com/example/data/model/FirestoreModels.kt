// Local data models. The file name is historical: these classes were
// Firestore documents while the app had accounts. Accounts were
// removed 7 Dec 2026 and the app has been local-only (DataStore on the
// device) since; audit #21 (27 Dec 2026) removed the Firebase
// libraries, the google-services plugin and its fallback config, so
// nothing in the shipped app talks to Firebase any more.
package com.example.data.model

import androidx.annotation.Keep

@Keep
data class FavoriteCompDoc(
    val id: String = "",
    val userId: String = "",
    val compId: String = "",
    val environment: String = "LIVE",
    val title: String = "",
    val tier: String = "S",
    val playstyle: String = "",
    val carryName: String = "",
    val coreUnits: List<String> = emptyList(),
    val hexPositions: List<String> = emptyList(),
    val pinnedToOverlay: Boolean = false,
    val notes: String? = null,
    val createdAtMillis: Long? = null,
    val updatedAtMillis: Long? = null
) {

    fun toMetaComp(): MetaComp = MetaComp(
        id = compId.ifBlank { id },
        environment = TftEnvironment.fromRaw(environment),
        title = com.example.ui.components.decodeHtmlEntities(title),
        tier = TierRank.fromRaw(tier),
        playstyle = playstyle,
        avgPlacement = 3.85,
        top4Rate = 61.5,
        winRate = 15.2,
        pickRate = 4.5,
        trendDelta = if (pinnedToOverlay) "PINNED" else "SAVED",
        isTrending = false,
        patchTag = if (environment.equals("PBE", ignoreCase = true)) "19.2-PBE" else "19.1",
        carryName = com.example.ui.components.formatChampionDisplayName(carryName).ifBlank { carryName },
        traits = emptyList(),
        coreUnits = coreUnits.map { com.example.ui.components.formatChampionDisplayName(it).ifBlank { it } },
        hexPlacements = hexPositions.mapNotNull { HexUnitPlacement.decode(it) }.map { p ->
            p.copy(
                unitName = com.example.ui.components.formatChampionDisplayName(p.unitName).ifBlank { p.unitName },
                items = p.items.map { com.example.ui.components.formatRiotAssetLabel(it).ifBlank { it } },
                otherItems = p.otherItems.map { com.example.ui.components.formatRiotAssetLabel(it).ifBlank { it } }
            )
        },
        augmentPriorities = emptyList(),
        levelingGuide = notes?.takeIf { it.isNotBlank() }?.let { com.example.ui.components.decodeHtmlEntities(it) }
            ?: "Custom saved favorite composition",
        notes = com.example.ui.components.decodeHtmlEntities(notes.orEmpty())
    )
}


@Keep
data class UserPreferencesDoc(
    val id: String = "",
    val userId: String = "",
    val themeMode: String = ThemeMode.DARK.name,
    val selectedEnvironment: String = TftEnvironment.LIVE.name,
    val patchAlertsEnabled: Boolean = true,
    val pbeAlertsEnabled: Boolean = true,
    val balanceAlertsEnabled: Boolean = true,
    val trendingAlertsEnabled: Boolean = true,
    val lastSeenLivePatch: String = "19.1",
    val lastSeenPbePatch: String = "19.2-PBE",
    val createdAtMillis: Long? = null,
    val updatedAtMillis: Long? = null
) {
}
