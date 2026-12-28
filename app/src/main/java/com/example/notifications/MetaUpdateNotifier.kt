package com.example.notifications

import android.content.Context
import com.example.data.model.MetaComp
import com.example.data.model.MetaSyncResult
import com.example.data.model.TftEnvironment
import com.example.data.network.TftAcademyCompsScraper
import com.example.data.repository.LocalPreferencesStore
import com.example.data.repository.OfflineMetaBundle
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MetaNotificationDispatchResult(
    val livePatchNotified: Boolean,
    val pbePatchNotified: Boolean,
    val newCompsDetectedCount: Int,
    val newCompsNotified: Boolean = false
)

object MetaUpdateNotifier {
    private val dispatchMutex = Mutex()

    /**
     * Records the current bundle versions and compositions as already seen (e.g. when the user
     * actively opens the UI) so subsequent background syncs will not send a notification unless a
     * newer update actually occurs later.
     */
    suspend fun markCurrentSnapshotAsSeen(
        bundle: OfflineMetaBundle,
        prefsStore: LocalPreferencesStore
    ) = dispatchMutex.withLock {
        val allCompIds = (bundle.liveComps + bundle.pbeComps).map { it.id }.toSet()
        val currentSig = TftAcademyCompsScraper.computeCompsSignature(bundle.liveComps, bundle.pbeComps)
        prefsStore.setLastNotifiedVersions(
            liveVer = bundle.liveVersionInfo.livePatchVersion,
            pbeVer = bundle.liveVersionInfo.pbePatchVersion
        )
        // UNION, never replace: the app has two disjoint comp-ID namespaces
        // (website catalog vs scraper fallback). Replacing the watermark with
        // only this bundle's IDs narrows it to one namespace, and the next
        // background sync landing on the other namespace then flags that
        // whole set as "new" (the false "39 New TFT Compositions Released"
        // alert of 28 Dec 2026). dispatchNotifications() already unions;
        // this now matches it.
        val existingKnown = prefsStore.getNotifiedCompIds().orEmpty()
        prefsStore.saveNotifiedCompIds(existingKnown + allCompIds)
        CompSourceGuard.classifyBundleSource(allCompIds)?.let { source ->
            prefsStore.setNotifiedCompSource(source)
        }
        prefsStore.setLastNotifiedCompsSignature(currentSig)
        val publishedKeys = (bundle.livePatches + bundle.pbePatches)
            .filter { it.headline.contains("notes are published", ignoreCase = true) }
            .map { it.environment.name + "_" + it.version }.toSet()
        val known = prefsStore.getNotifiedPatchNotesKeys().orEmpty()
        prefsStore.saveNotifiedPatchNotesKeys(known + publishedKeys)
    }

    /**
     * Evaluates newly synced LIVE/PBE patch versions and newly added/updated compositions strictly
     * against persisted notification watermarks. Initial baseline runs seed silently; subsequent
     * runs post OS notifications ONLY when an actual update occurred since the last notified state.
     */
    suspend fun dispatchNotifications(
        context: Context,
        syncResult: MetaSyncResult,
        bundle: OfflineMetaBundle,
        prefsStore: LocalPreferencesStore = LocalPreferencesStore(context.applicationContext),
        seedBaselineOnFirstRun: Boolean = true
    ): MetaNotificationDispatchResult = dispatchMutex.withLock {
        val prefs = prefsStore.getNotificationSnapshot()
        val versionInfo = syncResult.versionInfo
        val (lastNotifiedLive, lastNotifiedPbe) = prefsStore.getLastNotifiedVersions()
        val existingKnownCompIds = prefsStore.getNotifiedCompIds()
        val lastNotifiedCompsSig = prefsStore.getLastNotifiedCompsSignature()

        var newLastLive = lastNotifiedLive
        var newLastPbe = lastNotifiedPbe
        var livePatchNotified = false
        var pbePatchNotified = false

        val hasLiveUpdate = lastNotifiedLive != null &&
            !versionInfo.livePatchVersion.equals(lastNotifiedLive, ignoreCase = true)

        if (lastNotifiedLive == null && seedBaselineOnFirstRun) {
            newLastLive = versionInfo.livePatchVersion
        } else if (hasLiveUpdate) {
            if (prefs.patchAlertsEnabled) {
                val latestLivePatch = bundle.livePatches.firstOrNull()
                val cleanHeadline = latestLivePatch?.headline?.takeIf { it.isNotBlank() }
                    ?: "New LIVE patch ${versionInfo.livePatchVersion} balance updates are now available."
                val highlightsText = latestLivePatch?.highlights?.joinToString("\n• ", prefix = "• ").orEmpty()
                val posted = TftNotificationHelper.postPatchOrBalanceNotification(
                    context = context,
                    title = "TFT LIVE Patch ${versionInfo.livePatchVersion} Released",
                    shortBody = cleanHeadline,
                    expandedBody = buildString {
                        append(cleanHeadline)
                        if (highlightsText.isNotBlank()) {
                            append("\n")
                            append(highlightsText)
                        }
                    },
                    environment = TftEnvironment.LIVE,
                    notificationId = 10_001
                )
                if (posted) {
                    newLastLive = versionInfo.livePatchVersion
                    livePatchNotified = true
                }
            } else {
                newLastLive = versionInfo.livePatchVersion
            }
        }

        val hasPbeUpdate = lastNotifiedPbe != null &&
            !versionInfo.pbePatchVersion.equals(lastNotifiedPbe, ignoreCase = true)

        if (lastNotifiedPbe == null && seedBaselineOnFirstRun) {
            newLastPbe = versionInfo.pbePatchVersion
        } else if (hasPbeUpdate) {
            if (prefs.pbeAlertsEnabled) {
                val latestPbePatch = bundle.pbePatches.firstOrNull()
                val cleanHeadline = latestPbePatch?.headline?.takeIf { it.isNotBlank() }
                    ?: "New PBE patch ${versionInfo.pbePatchVersion} balance updates are now available."
                val highlightsText = latestPbePatch?.highlights?.joinToString("\n• ", prefix = "• ").orEmpty()
                val posted = TftNotificationHelper.postPatchOrBalanceNotification(
                    context = context,
                    title = "TFT PBE Patch ${versionInfo.pbePatchVersion} Released",
                    shortBody = cleanHeadline,
                    expandedBody = buildString {
                        append(cleanHeadline)
                        if (highlightsText.isNotBlank()) {
                            append("\n")
                            append(highlightsText)
                        }
                    },
                    environment = TftEnvironment.PBE,
                    notificationId = 10_002
                )
                if (posted) {
                    newLastPbe = versionInfo.pbePatchVersion
                    pbePatchNotified = true
                }
            } else {
                newLastPbe = versionInfo.pbePatchVersion
            }
        }

        val allComps = (bundle.liveComps + bundle.pbeComps).distinctBy { it.id }
        val allCompIds = allComps.map { it.id }.toSet()
        val currentCompsSig = TftAcademyCompsScraper.computeCompsSignature(bundle.liveComps, bundle.pbeComps)

        val isInitialCompSeed = existingKnownCompIds == null && seedBaselineOnFirstRun
        val newlyAddedPool: List<MetaComp> = if (isInitialCompSeed) {
            // Always seed initial baseline silently without firing notifications
            emptyList()
        } else {
            val known = existingKnownCompIds.orEmpty()
            val diffByStore = allComps.filter { it.id !in known }
            (diffByStore + syncResult.newlyAddedComps.filter { it.id !in known }).distinctBy { it.id }
        }

        // Namespace-flip / oversized-batch guard (CompSourceGuard): if this
        // bundle came from the OTHER comp-ID namespace than the watermark
        // was seeded from, the "new" pool is that namespace's whole set
        // wearing unfamiliar IDs — not new comps. Likewise a pool above
        // the cap is a re-seed, not news. Both re-seed silently below.
        val currentCompSource = CompSourceGuard.classifyBundleSource(allCompIds)
        val previousCompSource = prefsStore.getNotifiedCompSource()
        val compSourceFlipped = CompSourceGuard.isSourceFlip(previousCompSource, currentCompSource)
        val newCompAlertAction = CompSourceGuard.decideNewCompAlert(
            isInitialSeed = isInitialCompSeed,
            sourceFlipped = compSourceFlipped,
            newPoolSize = newlyAddedPool.size
        )

        var compsNotified = false
        var deferredUnnotifiedCompIds: Set<String> = emptySet()
        var nextCompsSig = lastNotifiedCompsSig

        if (lastNotifiedCompsSig == null && seedBaselineOnFirstRun) {
            nextCompsSig = currentCompsSig
        }

        if (!isInitialCompSeed && newlyAddedPool.isNotEmpty()) {
            if (newCompAlertAction == CompSourceGuard.NewCompAlertAction.RESEED_SILENTLY) {
                // Namespace flip or implausibly large batch: absorb the
                // pool into the watermark (the save at the end unions the
                // IDs) and advance the signature — no notification.
                nextCompsSig = currentCompsSig
            } else if (prefs.trendingAlertsEnabled) {
                val prioritized = newlyAddedPool.sortedWith(
                    compareBy<MetaComp> { it.tier.sortOrder }.thenBy { it.avgPlacement }
                )
                compsNotified = if (prioritized.size == 1) {
                    val comp = prioritized.first()
                    TftNotificationHelper.postTrendingCompNotification(
                        context = context,
                        compTitle = comp.title,
                        environment = comp.environment,
                        summary = "${comp.tier.label}-Tier • ${comp.setName} • Carry: ${comp.carryName} (${comp.top4Rate}% Top 4)"
                    )
                } else {
                    val lead = prioritized.first()
                    val summaryLines = prioritized.take(4).joinToString("\n") { comp ->
                        "• [${comp.environment.label} ${comp.tier.label}] ${comp.title} (Carry: ${comp.carryName})"
                    }
                    TftNotificationHelper.postNewCompsBatchNotification(
                        context = context,
                        title = "${prioritized.size} New TFT Compositions Released",
                        shortBody = "${lead.title} (${lead.tier.label}-Tier) & ${prioritized.size - 1} more compositions added",
                        expandedBody = summaryLines,
                        environment = lead.environment
                    )
                }
                if (compsNotified) {
                    nextCompsSig = currentCompsSig
                } else {
                    // Keep newly detected comps unmarked until OS notification permission is granted
                    deferredUnnotifiedCompIds = newlyAddedPool.map { it.id }.toSet()
                }
            } else {
                nextCompsSig = currentCompsSig
            }
        } else if (!isInitialCompSeed &&
            !compSourceFlipped &&
            lastNotifiedCompsSig != null &&
            currentCompsSig.isNotBlank() &&
            currentCompsSig != lastNotifiedCompsSig &&
            syncResult.compsUpdatedDetected
        ) {
            if (prefs.trendingAlertsEnabled || prefs.balanceAlertsEnabled) {
                val topSComps = allComps
                    .sortedWith(compareBy<MetaComp> { it.tier.sortOrder }.thenBy { it.avgPlacement })
                    .take(3)
                if (topSComps.isNotEmpty()) {
                    val lead = topSComps.first()
                    val summaryLines = topSComps.joinToString("\n") { comp ->
                        "• [${comp.environment.label} ${comp.tier.label}] ${comp.title} (Carry: ${comp.carryName})"
                    }
                    compsNotified = TftNotificationHelper.postNewCompsBatchNotification(
                        context = context,
                        title = "TFT Meta Compositions Updated",
                        shortBody = "Tier list & builds updated — Lead: ${lead.title} (${lead.tier.label}-Tier)",
                        expandedBody = summaryLines,
                        environment = lead.environment
                    )
                    if (compsNotified) {
                        nextCompsSig = currentCompsSig
                    }
                } else {
                    nextCompsSig = currentCompsSig
                }
            } else {
                nextCompsSig = currentCompsSig
            }
        }

        if (compSourceFlipped) {
            // The comps signature necessarily changed with the namespace;
            // absorb it silently so the next same-source sync is judged on
            // its own merits instead of firing a delayed "updated" alert
            // for the flip itself.
            nextCompsSig = currentCompsSig
        }

        // Patch-notes publication alerts: a record whose headline says
        // the official notes are published, not seen before on this
        // device, notifies even when the version label has not flipped
        // yet (notes usually publish the day before go-live, and the
        // PBE label is seeded before its notes land). First run seeds
        // silently. Permission-denied posts stay unmarked and retry.
        val publishedNotes = (bundle.livePatches + bundle.pbePatches)
            .filter { it.headline.contains("notes are published", ignoreCase = true) }
            .distinctBy { it.environment.name + "_" + it.version }
        val knownNotesKeys = prefsStore.getNotifiedPatchNotesKeys()
        if (knownNotesKeys == null) {
            if (seedBaselineOnFirstRun) {
                prefsStore.saveNotifiedPatchNotesKeys(
                    publishedNotes.map { it.environment.name + "_" + it.version }.toSet()
                )
            }
        } else {
            val updatedNotesKeys = knownNotesKeys.toMutableSet()
            for (rec in publishedNotes) {
                val key = rec.environment.name + "_" + rec.version
                if (key in knownNotesKeys) continue
                val alertsOn = if (rec.environment == TftEnvironment.PBE) {
                    prefs.pbeAlertsEnabled
                } else {
                    prefs.patchAlertsEnabled
                }
                if (!alertsOn) {
                    updatedNotesKeys.add(key)
                    continue
                }
                val bare = rec.version.removeSuffix("-PBE")
                val posted = TftNotificationHelper.postPatchOrBalanceNotification(
                    context = context,
                    title = "TFT ${rec.environment.label} Patch $bare Notes Published",
                    shortBody = rec.headline,
                    expandedBody = rec.headline,
                    environment = rec.environment,
                    notificationId = if (rec.environment == TftEnvironment.PBE) 10_012 else 10_011
                )
                if (posted) {
                    updatedNotesKeys.add(key)
                    if (rec.environment == TftEnvironment.PBE) pbePatchNotified = true
                    else livePatchNotified = true
                }
            }
            prefsStore.saveNotifiedPatchNotesKeys(updatedNotesKeys)
        }

        prefsStore.setLastNotifiedVersions(newLastLive, newLastPbe)
        val updatedKnownIds = (existingKnownCompIds.orEmpty() + allCompIds) - deferredUnnotifiedCompIds
        prefsStore.saveNotifiedCompIds(updatedKnownIds)
        currentCompSource?.let { prefsStore.setNotifiedCompSource(it) }
        nextCompsSig?.let { prefsStore.setLastNotifiedCompsSignature(it) }

        MetaNotificationDispatchResult(
            livePatchNotified = livePatchNotified,
            pbePatchNotified = pbePatchNotified,
            newCompsDetectedCount = newlyAddedPool.size,
            newCompsNotified = compsNotified
        )
    }
}
