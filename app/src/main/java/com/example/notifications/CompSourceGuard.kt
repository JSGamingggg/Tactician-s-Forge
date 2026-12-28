package com.example.notifications

/**
 * Pure, Android-free decision logic guarding the "new compositions"
 * notifications against comp-ID namespace flips.
 *
 * The app has TWO disjoint comp-ID namespaces for the same comps:
 *  - the shared website catalog (IDs starting `guide_` / `stats_`), used
 *    whenever the js-tft.co.uk catalog fetch succeeds, and
 *  - the scraper fallback (IDs starting `tftacademy_` / `metatft_` /
 *    `mobalytics_` / `tftninja_` / anything else), used when the catalog
 *    fetch fails (MetaRepository.refreshAndPersistMeta fallback).
 *
 * Before this guard existed, a background sync landing on the OTHER
 * namespace saw every comp in that set as "not in the watermark" and
 * fired a mass alert — e.g. the false "39 New TFT Compositions Released"
 * notification of 28 Dec 2026, where 39 was simply the whole scraper set.
 *
 * Canonical title/carry matching across the namespaces was rejected as
 * the primary defence: the two sources genuinely title the same comps
 * differently and even name different carries, so fuzzy keys cannot be
 * trusted to recognise the same comp. Source-path detection from the ID
 * prefixes is deterministic, so a sync whose bundle comes from a
 * different source than the watermark was seeded from is treated as a
 * silent re-seed instead of news. The batch-size cap below is the
 * belt-and-braces second line for any flip this classification misses.
 */
object CompSourceGuard {

    const val SOURCE_CATALOG = "catalog"
    const val SOURCE_SCRAPER = "scraper"
    const val SOURCE_MIXED = "mixed"

    /**
     * A "new comps" pool larger than this in a single sync is a re-seed
     * (namespace flip, fresh catalog drop, cache rebuild), not a batch of
     * genuine additions — real comp additions arrive a few at a time.
     */
    const val MAX_ALERTABLE_NEW_COMPS = 8

    enum class NewCompAlertAction {
        /** Post the new-comps notification for this pool. */
        NOTIFY,

        /** Absorb the pool into the watermark silently (flip or oversized batch). */
        RESEED_SILENTLY,

        /** Nothing to alert on (initial seed, or no new comps). */
        NONE
    }

    /** Shared-catalog IDs are the only ones the website pipeline mints. */
    fun isCatalogCompId(id: String): Boolean =
        id.startsWith("guide_") || id.startsWith("stats_")

    /** User-created comps exist in neither namespace; ignore them. */
    fun isCustomCompId(id: String): Boolean = id.startsWith("custom_")

    /**
     * Classifies which source produced a bundle, from its comp IDs.
     * Returns null when the bundle carries no classifiable comps (empty
     * or custom-only) — an unknown source never counts as a flip.
     */
    fun classifyBundleSource(compIds: Collection<String>): String? {
        val classified = compIds.filterNot { isCustomCompId(it) }
        if (classified.isEmpty()) return null
        val catalogCount = classified.count { isCatalogCompId(it) }
        return when {
            catalogCount == classified.size -> SOURCE_CATALOG
            catalogCount == 0 -> SOURCE_SCRAPER
            else -> SOURCE_MIXED
        }
    }

    /** True only when both sources are known and they differ. */
    fun isSourceFlip(previousSource: String?, currentSource: String?): Boolean =
        previousSource != null && currentSource != null && previousSource != currentSource

    /**
     * The single decision point for new-comp alerts:
     *  - the initial baseline seed never alerts;
     *  - a source flip never alerts — the pool is the other namespace's
     *    whole set wearing new IDs, not new comps;
     *  - a pool above [MAX_ALERTABLE_NEW_COMPS] never alerts, whatever
     *    the source — it is absorbed as a silent re-seed;
     *  - anything else is a genuine, alertable batch.
     */
    fun decideNewCompAlert(
        isInitialSeed: Boolean,
        sourceFlipped: Boolean,
        newPoolSize: Int
    ): NewCompAlertAction = when {
        isInitialSeed -> NewCompAlertAction.NONE
        newPoolSize <= 0 -> NewCompAlertAction.NONE
        sourceFlipped -> NewCompAlertAction.RESEED_SILENTLY
        newPoolSize > MAX_ALERTABLE_NEW_COMPS -> NewCompAlertAction.RESEED_SILENTLY
        else -> NewCompAlertAction.NOTIFY
    }
}
