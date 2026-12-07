package com.example.data.repository

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Riot ID saved by the user (game name + tag line + region).
 *
 * Local-only since accounts were removed (7 Dec 2026): it is stored in
 * this app's private SharedPreferences on the device and never sent
 * anywhere. The app only saves and displays it — no Riot API key is
 * used in the app and the ID is never resolved here.
 */
data class LinkedRiotAccount(
    val gameName: String,
    val tagLine: String,
    val region: String
) {
    val riotId: String get() = "$gameName#$tagLine"
}

/**
 * On-device storage for the saved Riot ID. Replaces the old synced
 * profile document; there is no account and no network access here.
 */
class LocalRiotIdStore(context: Context?) {

    private val prefs = context?.applicationContext
        ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _linkedAccount = MutableStateFlow(readStored())
    val linkedAccount: StateFlow<LinkedRiotAccount?> = _linkedAccount.asStateFlow()

    private fun readStored(): LinkedRiotAccount? {
        val gameName = prefs?.getString(KEY_GAME_NAME, null)?.trim().orEmpty()
        val tagLine = prefs?.getString(KEY_TAG_LINE, null)?.trim().orEmpty()
        val region = prefs?.getString(KEY_REGION, null)?.trim().orEmpty()
        if (gameName.isBlank() || tagLine.isBlank() || region.isBlank()) return null
        return LinkedRiotAccount(gameName = gameName, tagLine = tagLine, region = region)
    }

    /**
     * Validates and saves the Riot ID on this device only.
     * Returns null on success, or a user-facing error message.
     */
    fun save(gameName: String, tagLine: String, region: String): String? {
        val cleanGameName = gameName.trim()
        val cleanTagLine = tagLine.trim()
        val cleanRegion = region.trim().uppercase()
        if (cleanGameName.length !in 3..16 ||
            !cleanGameName.all { it.isLetterOrDigit() || it == ' ' }
        ) {
            return "Game name must be 3-16 letters, numbers or spaces."
        }
        if (cleanTagLine.length !in 3..5 || !cleanTagLine.all { it.isLetterOrDigit() }) {
            return "Tagline must be 3-5 letters or numbers (the part after the #)."
        }
        if (cleanRegion !in LINKED_REGIONS) return "Pick a region."
        prefs?.edit()
            ?.putString(KEY_GAME_NAME, cleanGameName)
            ?.putString(KEY_TAG_LINE, cleanTagLine)
            ?.putString(KEY_REGION, cleanRegion)
            ?.apply()
        _linkedAccount.value = LinkedRiotAccount(
            gameName = cleanGameName,
            tagLine = cleanTagLine,
            region = cleanRegion
        )
        return null
    }

    fun remove() {
        prefs?.edit()
            ?.remove(KEY_GAME_NAME)
            ?.remove(KEY_TAG_LINE)
            ?.remove(KEY_REGION)
            ?.apply()
        _linkedAccount.value = null
    }

    private companion object {
        const val PREFS_NAME = "tft_local_riot_id"
        const val KEY_GAME_NAME = "game_name"
        const val KEY_TAG_LINE = "tag_line"
        const val KEY_REGION = "region"

        // Same region list the profile UI offers.
        val LINKED_REGIONS = setOf(
            "EUW", "EUNE", "NA", "BR", "LAN", "LAS", "KR", "JP", "OCE",
            "TR", "RU", "PH", "SG", "TH", "TW", "VN", "ME"
        )
    }
}
