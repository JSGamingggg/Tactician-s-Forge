package com.example.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/* Session-only overlay pin (Jordon 23 Dec 2026 00:54, phone test of
   v1.0.268): "Needs fixing im locked to it auto pinning a army".

   Until this build the pin lived in the PERSISTED favourite flag
   (pinnedToOverlay in DataStore), and three save paths set it
   implicitly — saving a favourite in the app, creating a custom comp,
   and saving from the overlay drawer all wrote pinnedToOverlay=true.
   Merely saving an army silently pinned it, the flag survived every
   restart, and the card resurrected on each fresh launch with no way
   out short of hunting down the pin toggle or deleting the
   favourite: he was locked to an army he never chose to pin.

   The pin the overlay obeys now lives ONLY here: process memory,
   never persisted. It starts null on every process start, so a fresh
   launch shows nothing — no matter what any stored flag says. It is
   set only by the explicit Pin to Overlay action
   (MainViewModel.toggleOverlayPin / pin button / Comp of the Day
   pin), and cleared by the matching unpin, by removing the pinned
   favourite, or by the process ending. Nothing else may write it:
   no save path, no restore, no comp-of-the-day auto-pick. */
object OverlayPinSession {
    private val _pinnedCompId = MutableStateFlow<String?>(null)

    /** The session-pinned comp id, or null when nothing is pinned
     *  this session (the overlay then stays completely hidden). */
    val pinnedCompId: StateFlow<String?> = _pinnedCompId.asStateFlow()

    /** Explicit pin action only. Blank ids are ignored. */
    fun pin(compId: String) {
        if (compId.isNotBlank()) _pinnedCompId.value = compId
    }

    /** Explicit unpin: clears the session pin when it names the
     *  currently pinned comp; a no-op otherwise. */
    fun unpin(compId: String) {
        if (_pinnedCompId.value == compId) _pinnedCompId.value = null
    }

    /** Drop the session pin entirely (e.g. the pinned favourite was
     *  removed). The overlay hides and stays hidden. */
    fun clear() {
        _pinnedCompId.value = null
    }
}
