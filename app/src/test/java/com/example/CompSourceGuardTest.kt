package com.example

import com.example.notifications.CompSourceGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the false "39 New TFT Compositions Released" alert
 * (28 Dec 2026). The app has two disjoint comp-ID namespaces — the shared
 * website catalog (`guide_`/`stats_` IDs) and the scraper fallback
 * (`tftacademy_`/`metatft_`/...) — and a sync landing on the other
 * namespace used to flag that namespace's whole set as new comps.
 *
 * [FakeWatermark] mirrors MetaUpdateNotifier's watermark flow exactly:
 * pool = bundle IDs minus watermark, decision via
 * [CompSourceGuard.decideNewCompAlert], then the watermark UNIONS the
 * bundle IDs and records the bundle's classified source.
 */
class CompSourceGuardTest {

    private class FakeWatermark {
        var ids: Set<String>? = null
            private set
        var source: String? = null
            private set
        var alertsFired: Int = 0
            private set

        /** Mirrors dispatchNotifications() for one background sync. */
        fun dispatch(bundleIds: Set<String>): CompSourceGuard.NewCompAlertAction {
            val isInitialSeed = ids == null
            val pool = if (isInitialSeed) emptySet() else bundleIds - ids.orEmpty()
            val currentSource = CompSourceGuard.classifyBundleSource(bundleIds)
            val action = CompSourceGuard.decideNewCompAlert(
                isInitialSeed = isInitialSeed,
                sourceFlipped = CompSourceGuard.isSourceFlip(source, currentSource),
                newPoolSize = pool.size
            )
            if (action == CompSourceGuard.NewCompAlertAction.NOTIFY) alertsFired++
            // End-of-dispatch save: union the IDs, record the source.
            ids = ids.orEmpty() + bundleIds
            if (currentSource != null) source = currentSource
            return action
        }

        /** Mirrors markCurrentSnapshotAsSeen() (UI sync). Must UNION. */
        fun markAsSeen(bundleIds: Set<String>) {
            ids = ids.orEmpty() + bundleIds
            CompSourceGuard.classifyBundleSource(bundleIds)?.let { source = it }
        }
    }

    private fun catalogIds(count: Int, prefix: String = "guide_live_set_19_comp"): Set<String> =
        (1..count).map { "${prefix}_$it" }.toSet()

    private fun scraperIds(count: Int): Set<String> =
        (1..count).map { "tftacademy_live_comp_$it" }.toSet()

    @Test
    fun classifyBundleSource_recognisesNamespaces() {
        assertEquals(
            CompSourceGuard.SOURCE_CATALOG,
            CompSourceGuard.classifyBundleSource(setOf("guide_live_set_19_ashe", "stats_pbe_x"))
        )
        assertEquals(
            CompSourceGuard.SOURCE_SCRAPER,
            CompSourceGuard.classifyBundleSource(setOf("tftacademy_live_ashe", "metatft_live_1"))
        )
        assertEquals(
            CompSourceGuard.SOURCE_MIXED,
            CompSourceGuard.classifyBundleSource(setOf("guide_live_a", "tftacademy_live_b"))
        )
        // Custom comps live in neither namespace and are ignored.
        assertEquals(
            CompSourceGuard.SOURCE_CATALOG,
            CompSourceGuard.classifyBundleSource(setOf("guide_live_a", "custom_mine"))
        )
        assertNull(CompSourceGuard.classifyBundleSource(emptySet()))
        assertNull(CompSourceGuard.classifyBundleSource(setOf("custom_only")))
    }

    @Test
    fun isSourceFlip_requiresTwoKnownDifferentSources() {
        assertTrue(CompSourceGuard.isSourceFlip("catalog", "scraper"))
        assertFalse(CompSourceGuard.isSourceFlip("catalog", "catalog"))
        assertFalse(CompSourceGuard.isSourceFlip(null, "scraper"))
        assertFalse(CompSourceGuard.isSourceFlip("catalog", null))
        assertFalse(CompSourceGuard.isSourceFlip(null, null))
    }

    @Test
    fun namespaceFlip_catalogThenScraper_firesZeroAlerts() {
        val wm = FakeWatermark()
        val catalog = catalogIds(66) + (1..65).map { "stats_pbe_comp_$it" }
        val scraper = scraperIds(39) // the exact shape of the 28 Dec incident

        // First run seeds silently from the catalog.
        assertEquals(
            CompSourceGuard.NewCompAlertAction.NONE,
            wm.dispatch(catalog)
        )
        // UI opens on the same catalog bundle: no narrowing, no change.
        wm.markAsSeen(catalog)
        // Background sync lands on the scraper namespace (catalog fetch
        // failed): the whole 39-comp set must NOT alert.
        assertEquals(
            CompSourceGuard.NewCompAlertAction.RESEED_SILENTLY,
            wm.dispatch(scraper)
        )
        assertEquals(0, wm.alertsFired)
        // Same scraper bundle again: nothing new, still silent.
        assertEquals(
            CompSourceGuard.NewCompAlertAction.NONE,
            wm.dispatch(scraper)
        )
        // A genuinely new comp arriving via the now-current namespace DOES alert.
        assertEquals(
            CompSourceGuard.NewCompAlertAction.NOTIFY,
            wm.dispatch(scraper + "tftacademy_live_brand_new")
        )
        assertEquals(1, wm.alertsFired)
        // Flipping back to the catalog is likewise silent — in fact the
        // pool is empty, because the union watermark never evicted the
        // catalog IDs while the scraper namespace was current.
        assertEquals(
            CompSourceGuard.NewCompAlertAction.NONE,
            wm.dispatch(catalog)
        )
        assertEquals(1, wm.alertsFired)
    }

    @Test
    fun markAsSeen_unions_neverNarrowsTheWatermark() {
        val wm = FakeWatermark()
        val catalog = catalogIds(50)
        val scraper = scraperIds(30)
        wm.dispatch(catalog) // seed from catalog
        // A UI sync on the scraper namespace must not evict catalog IDs —
        // that narrowing was the original bug's trigger.
        wm.markAsSeen(scraper)
        assertTrue(wm.ids!!.containsAll(catalog))
        assertTrue(wm.ids!!.containsAll(scraper))
    }

    @Test
    fun oversizedBatch_sameSource_reseedsSilentlyAndIsAbsorbed() {
        val wm = FakeWatermark()
        val base = catalogIds(50)
        wm.dispatch(base)
        // 9 genuinely-new IDs at once exceeds the cap of 8: no alert,
        // and the batch is absorbed so it does not re-alert next sync.
        val batch = (51..59).map { "guide_live_set_19_comp_$it" }.toSet()
        assertEquals(
            CompSourceGuard.NewCompAlertAction.RESEED_SILENTLY,
            wm.dispatch(base + batch)
        )
        assertEquals(0, wm.alertsFired)
        assertEquals(
            CompSourceGuard.NewCompAlertAction.NONE,
            wm.dispatch(base + batch)
        )
    }

    @Test
    fun smallBatch_sameSource_alerts() {
        val wm = FakeWatermark()
        val base = catalogIds(50)
        wm.dispatch(base)
        val atCap = (51..58).map { "guide_live_set_19_comp_$it" }.toSet() // exactly 8
        assertEquals(
            CompSourceGuard.NewCompAlertAction.NOTIFY,
            wm.dispatch(base + atCap)
        )
        assertEquals(1, wm.alertsFired)
    }

    @Test
    fun preFixWatermark_withoutRecordedSource_isSavedByTheCap() {
        // Installs from before the fix have a watermark but no recorded
        // source, so the first post-fix flip cannot be detected as a flip.
        // The size cap must still swallow the other namespace's whole set.
        val action = CompSourceGuard.decideNewCompAlert(
            isInitialSeed = false,
            sourceFlipped = CompSourceGuard.isSourceFlip(null, CompSourceGuard.SOURCE_SCRAPER),
            newPoolSize = 39
        )
        assertEquals(CompSourceGuard.NewCompAlertAction.RESEED_SILENTLY, action)
    }

    @Test
    fun initialSeed_neverAlerts() {
        val action = CompSourceGuard.decideNewCompAlert(
            isInitialSeed = true,
            sourceFlipped = false,
            newPoolSize = 131
        )
        assertEquals(CompSourceGuard.NewCompAlertAction.NONE, action)
    }
}
