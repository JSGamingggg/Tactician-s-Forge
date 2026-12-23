package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.data.model.LiveVersionInfo
import com.example.data.model.PatchUpdateRecord
import com.example.data.model.ThemeMode
import com.example.data.model.TftEnvironment
import com.example.data.model.UserPreferencesDoc
import com.example.notifications.PatchMonitorWorker
import com.example.notifications.TftNotificationHelper
import com.example.overlay.OverlayController
import com.example.update.AppUpdateStatus
import com.example.update.AppUpdateUiState
import com.example.update.GitHubReleaseInfo

/* About — native parity with the website #/about page (phone portrait):
   ← Home, hero card (96dp logo centred, title, tagline, pills, Join the
   Discord + Browse comps, Discord note), Check for comp/app updates card,
   "What you can do here" feature cards, "Private by design",
   "Copyright and unofficial status", footer. App-only settings
   (notifications, floating overlay) sit below the website content.
   No update-source/repo/token UI and no website links are shown;
   Privacy and Terms open as native dialogs with the full text. */

private val AboutDiscord = Color(0xFF5865F2)
private val AboutOnGold = Color(0xFF1A1200)
private val AboutMuted2 = Color(0xFF6B7599)

@Composable
fun AboutScreen(
    environment: TftEnvironment,
    patches: List<PatchUpdateRecord>,
    preferences: UserPreferencesDoc,
    themeMode: ThemeMode,
    isOverlayRunning: Boolean,
    isOverlayPanelOpen: Boolean = false,
    appUpdateState: AppUpdateUiState,
    onCheckAppUpdate: () -> Unit,
    onCheckCompUpdate: () -> Unit = {},
    isRefreshingComps: Boolean = false,
    isCheckingAppUpdate: Boolean = false,
    onSaveGithubRepo: (String) -> Unit,
    onToggleAppUpdateAlerts: (Boolean) -> Unit,
    onDownloadAndInstallUpdate: (GitHubReleaseInfo) -> Unit = {},
    onInstallReadyUpdate: () -> Unit = {},
    onOpenInstallPermission: () -> Unit = {},
    onOpenPlayStoreUpdate: () -> Unit,
    onOpenAppUpdateDialog: () -> Unit,
    onUpdateAlertSettings: (Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onToggleOverlay: () -> Unit,
    onShowMessage: (String) -> Unit,
    onClearLocalData: () -> Unit = {},
    modifier: Modifier = Modifier,
    onNavigateHome: (() -> Unit)? = null,
    onBrowseComps: (() -> Unit)? = null,
    liveVersionInfo: LiveVersionInfo? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasNotifPerm by remember {
        mutableStateOf(TftNotificationHelper.hasNotificationPermission(context))
    }
    var canDrawOverlay by remember {
        mutableStateOf(OverlayController.canDrawOverlays(context))
    }
    var deniedPromptOnce by rememberSaveable { mutableStateOf(false) }
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var showTermsDialog by rememberSaveable { mutableStateOf(false) }
    var showClearLocalDialog by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPerm = TftNotificationHelper.hasNotificationPermission(context)
                canDrawOverlay = OverlayController.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openNotificationSettings: () -> Unit = {
        val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(settingsIntent) }
            .onFailure { runCatching { context.startActivity(fallbackIntent) } }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasNotifPerm = granted &&
                TftNotificationHelper.hasNotificationPermission(context)
            if (granted) {
                deniedPromptOnce = false
                PatchMonitorWorker.schedulePeriodicAndChainedBackgroundChecks(context)
                PatchMonitorWorker.enqueueImmediateCheck(context, expedited = true)
                onShowMessage("Notifications enabled.")
            } else {
                deniedPromptOnce = true
                onShowMessage(
                    "Notifications disabled — tap again to open Android " +
                        "Notification Settings."
                )
            }
        }
    )

    val requestOrOpenNotificationSettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !deniedPromptOnce && !hasNotifPerm
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    val openDiscord: () -> Unit = {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://discord.gg/umsXNkMbSe")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { onShowMessage("Unable to open Discord.") }
    }

    // Data-driven set/patch labels; unknown stays "patch unknown".
    val setLabel = liveVersionInfo?.liveSetName?.takeIf { it.isNotBlank() }
        ?: environment.setName
    val setNumber = Regex("""\d+""").find(setLabel)?.value
        ?: liveVersionInfo?.livePatchVersion?.substringBefore('.')
            ?.takeIf { it.isNotBlank() }
        ?: ""
    val livePatch = liveVersionInfo?.livePatchVersion
        ?.trim()?.removeSuffix("-PBE")?.takeIf { it.isNotBlank() }
        ?: patches.firstOrNull {
            !it.version.contains("PBE", ignoreCase = true) &&
                !it.sourceUrl.contains("-pbe", ignoreCase = true)
        }?.version?.trim()?.removeSuffix("-PBE")
        ?: "patch unknown"
    val pbePatch = liveVersionInfo?.pbePatchVersion
        ?.trim()?.takeIf { it.isNotBlank() }
        ?: patches.firstOrNull {
            it.version.contains("PBE", ignoreCase = true) ||
                it.sourceUrl.contains("-pbe", ignoreCase = true)
        }?.version?.trim()
        ?: "patch unknown"

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(WebBg)) {
        val twoColumns = maxWidth >= 700.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            item {
                WebBack("← Home") { onNavigateHome?.invoke() }
            }

            // Hero card: 96dp logo centred, title, tagline, pills, actions.
            item {
                AboutCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(
                                id = R.drawable.ic_tfts_helper_emblem
                            ),
                            contentDescription = "Tactician's Forge logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(22.dp))
                        )
                        Text(
                            text = "About Tactician's Forge",
                            color = WebText,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 29.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        Text(
                            text = "An unofficial companion for Teamfight Tactics — " +
                                "meta comps, team builder, comp finder and a full " +
                                "champion, item, augment and trait reference, on " +
                                "web and Android.",
                            color = WebMuted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        AboutPillRow {
                            AboutSolidPill(
                                "App v${BuildConfig.VERSION_NAME}",
                                WebGold,
                                AboutOnGold
                            )
                            AboutPlainPill(
                                if (setNumber.isNotBlank()) {
                                    "Set $setNumber LIVE · patch $livePatch"
                                } else {
                                    "LIVE · patch $livePatch"
                                }
                            )
                            AboutPlainPill("PBE · patch $pbePatch")
                            AboutPlainPill("No accounts · No ads · No tracking")
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 520.dp)
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AboutButton(
                                text = "Join the Discord",
                                fill = AboutDiscord,
                                contentColor = Color.White,
                                borderColor = AboutDiscord,
                                modifier = Modifier.weight(1f)
                                    .testTag("join_discord_button"),
                                onClick = openDiscord
                            )
                            AboutButton(
                                text = "Browse comps",
                                fill = Color.Transparent,
                                contentColor = WebText,
                                borderColor = WebLine,
                                modifier = Modifier.weight(1f)
                                    .testTag("about_browse_comps_button"),
                                onClick = { onBrowseComps?.invoke() }
                            )
                        }
                        Text(
                            text = "Questions, feedback, bug reports and live updates " +
                                "happen on Discord, a separate service handled under " +
                                "Discord's own terms and privacy policy — not by " +
                                "this app.",
                            color = WebMuted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }

            // Update card: comp updates + app updates (ghost buttons, as web).
            item {
                AboutCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AboutButton(
                            text = if (isRefreshingComps) {
                                "Checking comps…"
                            } else {
                                "Check for comp updates"
                            },
                            fill = Color.Transparent,
                            contentColor = WebText,
                            borderColor = WebLine,
                            enabled = !isRefreshingComps,
                            modifier = Modifier.weight(1f)
                                .testTag("check_comp_updates_button"),
                            onClick = onCheckCompUpdate
                        )
                        AboutButton(
                            text = if (isCheckingAppUpdate) {
                                "Checking app…"
                            } else {
                                "Check for app updates"
                            },
                            fill = Color.Transparent,
                            contentColor = WebText,
                            borderColor = WebLine,
                            enabled = !isCheckingAppUpdate,
                            modifier = Modifier.weight(1f)
                                .testTag("check_app_updates_button"),
                            onClick = onCheckAppUpdate
                        )
                    }
                    AboutUpdateStatus(
                        state = appUpdateState,
                        onDownloadAndInstall = onDownloadAndInstallUpdate,
                        onInstallReady = onInstallReadyUpdate,
                        onOpenInstallPermission = onOpenInstallPermission,
                        onOpenPlayStore = onOpenPlayStoreUpdate,
                        onToggleAlerts = onToggleAppUpdateAlerts
                    )
                }
            }

            item { AboutTealH2("What you can do here") }
            item {
                val features = listOf(
                    "Meta comps" to "LIVE and PBE compositions with tiers, hex " +
                        "boards, early and final boards, level guides, augments, " +
                        "carousel picks and tips.",
                    "Team builder" to "Build a board from the full roster, star " +
                        "units, equip items and watch traits and breakpoints " +
                        "update live. Save, share and use Team Planner codes.",
                    "Comp finder" to "Enter the units, items, augments and traits " +
                        "you have and get ranked comps that fit, with the reasons " +
                        "shown.",
                    "Full reference" to "Searchable champions, items, augments and " +
                        "traits with detail sheets, filters and trait tiers — " +
                        "plus guides, calculators and augment odds.",
                    "Patch notes" to "Current and upcoming patch notes shown " +
                        "in the app, updated as new patches and sets arrive.",
                    "Favourites, on your device" to "Star comps, champions, items " +
                        "and augments. Everything you save stays on your " +
                        "device — there are no accounts."
                )
                if (twoColumns) {
                    features.chunked(2).forEach { rowFeatures ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            rowFeatures.forEach { (title, text) ->
                                AboutFeatureCard(title, text, Modifier.weight(1f))
                            }
                            if (rowFeatures.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    features.forEach { (title, text) ->
                        AboutFeatureCard(title, text, Modifier.fillMaxWidth())
                    }
                }
            }

            item { AboutTealH2("Private by design") }
            item {
                AboutCard {
                    AboutKv(
                        "No accounts, no contact form, no ads, no analytics and no " +
                            "tracking cookies. Favourites, saved boards and " +
                            "settings are stored on your device only. The current " +
                            "patch keeps working offline once it has loaded."
                    )
                    AboutKv(
                        "Read-only reference companion: zero memory reading, zero " +
                            "game hooks, zero screen scraping, zero input " +
                            "automation.",
                        topPadding = 10.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AboutButton(
                            text = "Privacy policy",
                            fill = Color.Transparent,
                            contentColor = WebText,
                            borderColor = WebLine,
                            modifier = Modifier.weight(1f)
                                .testTag("view_privacy_policy_button"),
                            onClick = { showPrivacyDialog = true }
                        )
                        AboutButton(
                            text = "Terms of use",
                            fill = Color.Transparent,
                            contentColor = WebText,
                            borderColor = WebLine,
                            modifier = Modifier.weight(1f)
                                .testTag("view_terms_button"),
                            onClick = { showTermsDialog = true }
                        )
                    }
                    AboutButton(
                        text = "Clear data on this device",
                        fill = Color.Transparent,
                        contentColor = WebText,
                        borderColor = WebLine,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            .testTag("clear_local_data_button"),
                        onClick = { showClearLocalDialog = true }
                    )
                }
            }

            item { AboutTealH2("Copyright and unofficial status") }
            item {
                AboutCard {
                    AboutKv(
                        "© 2026 Tactician's Forge. All rights reserved. The " +
                            "Tactician's Forge name, logo, original text, design " +
                            "and code may not be copied, redistributed or reused " +
                            "without written permission.",
                        boldPrefix = "© 2026 Tactician's Forge. All rights reserved."
                    )
                    AboutKv(
                        "Tactician's Forge isn't endorsed by Riot Games and " +
                            "doesn't reflect the views or opinions of Riot Games " +
                            "or anyone officially involved in producing or " +
                            "managing Riot Games properties. Riot Games, and all " +
                            "associated properties are trademarks or registered " +
                            "trademarks of Riot Games, Inc. Tactician's Forge was " +
                            "created under Riot Games' \"Legal Jibber Jabber\" " +
                            "policy using assets owned by Riot Games. Riot Games " +
                            "does not endorse or sponsor this project. Teamfight " +
                            "Tactics artwork, names and other Riot material belong " +
                            "to Riot Games, Inc.",
                        topPadding = 10.dp
                    )
                }
            }

            // Footer, as web: © · version · set live (patch) · Privacy ·
            // Terms · Discord. Privacy/Terms open native dialogs.
            item {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = 6.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "© 2026 Tactician's Forge. All rights reserved. · " +
                            "App v${BuildConfig.VERSION_NAME} · " +
                            (if (setNumber.isNotBlank()) {
                                "Set $setNumber live (patch $livePatch)"
                            } else {
                                "Live (patch $livePatch)"
                            }),
                        color = AboutMuted2,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        AboutFooterLink("Privacy") { showPrivacyDialog = true }
                        Text(" · ", color = AboutMuted2, fontSize = 12.sp)
                        AboutFooterLink("Terms") { showTermsDialog = true }
                        Text(" · ", color = AboutMuted2, fontSize = 12.sp)
                        AboutFooterLink("Discord", openDiscord)
                    }
                }
            }

            // App-only settings, below the website content.
            item { AboutTealH2("App settings") }
            item {
                AboutCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Notifications",
                            color = WebText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasNotifPerm) {
                            AboutSolidPill("Enabled", WebTeal, Color(0xFF04211D))
                        } else {
                            AboutPlainPill("Off")
                        }
                    }
                    AboutButton(
                        text = when {
                            hasNotifPerm -> "Manage system notification settings"
                            deniedPromptOnce ||
                                Build.VERSION.SDK_INT <
                                Build.VERSION_CODES.TIRAMISU ->
                                "Open notification settings"
                            else -> "Enable notifications"
                        },
                        fill = if (hasNotifPerm) Color.Transparent else WebGold,
                        contentColor = if (hasNotifPerm) WebText else AboutOnGold,
                        borderColor = if (hasNotifPerm) WebLine else WebGold,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            .testTag("grant_notifications_button"),
                        onClick = if (hasNotifPerm) {
                            openNotificationSettings
                        } else {
                            requestOrOpenNotificationSettings
                        }
                    )
                    AboutToggleRow(
                        title = "LIVE game patch alerts",
                        subtitle = "Alert immediately when a new LIVE patch or " +
                            "hotfix ships",
                        checked = preferences.patchAlertsEnabled,
                        onCheckedChange = { onUpdateAlertSettings(it, null, null, null) }
                    )
                    AboutToggleRow(
                        title = "PBE patch deploy alerts",
                        subtitle = "Alert when experimental PBE cycles update",
                        checked = preferences.pbeAlertsEnabled,
                        onCheckedChange = { onUpdateAlertSettings(null, it, null, null) }
                    )
                    AboutToggleRow(
                        title = "Significant balance changes",
                        subtitle = "Champion/trait buffs & nerfs summary alerts",
                        checked = preferences.balanceAlertsEnabled,
                        onCheckedChange = { onUpdateAlertSettings(null, null, it, null) }
                    )
                    AboutToggleRow(
                        title = "Trending S-tier comps",
                        subtitle = "Alert when a composition surges in Top-4 rate",
                        checked = preferences.trendingAlertsEnabled,
                        onCheckedChange = { onUpdateAlertSettings(null, null, null, it) }
                    )
                    AboutButton(
                        text = "Send test ${environment.label} notification",
                        fill = Color.Transparent,
                        contentColor = WebText,
                        borderColor = WebLine,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            .testTag("test_patch_notification_button"),
                        onClick = {
                            if (!hasNotifPerm) {
                                requestOrOpenNotificationSettings()
                            } else {
                                val patch = patches.firstOrNull()
                                val posted =
                                    TftNotificationHelper
                                        .postPatchOrBalanceNotification(
                                            context = context,
                                            title = "${environment.label} patch " +
                                                "${patch?.version ?: livePatch} alert",
                                            shortBody = patch?.headline
                                                ?: "New balance updates live.",
                                            expandedBody = buildString {
                                                append(
                                                    patch?.headline
                                                        ?: "Balance updates ready."
                                                )
                                                patch?.balanceChanges?.take(4)
                                                    ?.forEach { change ->
                                                        val suffix =
                                                            if (change.previousValue
                                                                    .isNotBlank() &&
                                                                change.newValue
                                                                    .isNotBlank()
                                                            ) {
                                                                "${change.previousValue} " +
                                                                    "→ ${change.newValue}"
                                                            } else {
                                                                change.summary
                                                            }
                                                        append(
                                                            "\n• ${change.deltaType.label} " +
                                                                "${change.targetName}: " +
                                                                suffix
                                                        )
                                                    }
                                            },
                                            environment = environment
                                        )
                                onShowMessage(
                                    if (posted) {
                                        "Dispatched ${environment.label} patch " +
                                            "notification!"
                                    } else {
                                        "Notification blocked — check Android " +
                                            "notification permissions."
                                    }
                                )
                            }
                        }
                    )
                }
            }
            item {
                AboutCard {
                    Text(
                        text = "Live-match floating overlay",
                        color = WebText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Shows a draggable Tactician's Forge bubble over TFT " +
                            "Mobile that expands into your pinned favourites, unit " +
                            "items & level guides.",
                        color = WebMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    AboutButton(
                        text = when {
                            !canDrawOverlay ->
                                "Grant 'display over other apps' permission"
                            // v1.0.271 (bauble flow): the toggle is
                            // the overlay's on/off switch — it
                            // launches the floating bauble, and
                            // "Stop" whenever the overlay is running;
                            // the panel itself opens from the bauble.
                            isOverlayRunning -> "Stop live match overlay"
                            else -> "Launch live match overlay"
                        },
                        fill = WebGold,
                        contentColor = AboutOnGold,
                        borderColor = WebGold,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            .testTag("overlay_service_toggle_button"),
                        onClick = {
                            if (!canDrawOverlay) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                runCatching { context.startActivity(intent) }
                            } else {
                                onToggleOverlay()
                            }
                        }
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPrivacyDialog) {
        AboutLegalDialog(
            title = "Privacy policy",
            body = ABOUT_PRIVACY_TEXT,
            onDismiss = { showPrivacyDialog = false }
        )
    }
    if (showTermsDialog) {
        AboutLegalDialog(
            title = "Terms of use",
            body = ABOUT_TERMS_TEXT,
            onDismiss = { showTermsDialog = false }
        )
    }
    if (showClearLocalDialog) {
        AlertDialog(
            onDismissRequest = { showClearLocalDialog = false },
            containerColor = WebCard,
            title = { Text("Clear data on this device?", color = WebText) },
            text = {
                Text(
                    text = "This resets favourites, preferences, saved boards and " +
                        "your saved Riot ID stored on this device. There is no " +
                        "account and nothing is stored anywhere else.",
                    color = WebMuted,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearLocalDialog = false
                    onClearLocalData()
                }) {
                    Text("Clear data", color = WebGold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLocalDialog = false }) {
                    Text("Cancel", color = WebMuted)
                }
            }
        )
    }
}

/** In-app updater status/actions, without exposing where updates come from. */
@Composable
private fun AboutUpdateStatus(
    state: AppUpdateUiState,
    onDownloadAndInstall: (GitHubReleaseInfo) -> Unit,
    onInstallReady: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onOpenPlayStore: () -> Unit,
    onToggleAlerts: (Boolean) -> Unit
) {
    when (val status = state.status) {
        is AppUpdateStatus.Checking -> AboutStatusText("Checking for app updates…")
        is AppUpdateStatus.UpToDate ->
            AboutStatusText("You're on the latest version.")
        is AppUpdateStatus.UpdateAvailable -> {
            AboutStatusText("An app update is available.")
            if (state.installedFromGooglePlay) {
                AboutButton(
                    text = "Update in Play Store",
                    fill = WebGold,
                    contentColor = AboutOnGold,
                    borderColor = WebGold,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    onClick = onOpenPlayStore
                )
            } else {
                AboutButton(
                    text = "Download and install update",
                    fill = WebGold,
                    contentColor = AboutOnGold,
                    borderColor = WebGold,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                        .testTag("download_install_update_button"),
                    onClick = { onDownloadAndInstall(status.release) }
                )
            }
        }
        is AppUpdateStatus.Downloading -> {
            val percent = (status.progress * 100).toInt().coerceIn(0, 100)
            AboutStatusText("Downloading update… $percent%")
        }
        is AppUpdateStatus.ReadyToInstall -> {
            AboutStatusText("Update downloaded and ready to install.")
            AboutButton(
                text = if (status.needsInstallPermission) {
                    "Allow installing updates"
                } else {
                    "Install update"
                },
                fill = WebGold,
                contentColor = AboutOnGold,
                borderColor = WebGold,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    .testTag("install_ready_update_button"),
                onClick = if (status.needsInstallPermission) {
                    onOpenInstallPermission
                } else {
                    onInstallReady
                }
            )
        }
        is AppUpdateStatus.Error -> AboutStatusText(
            "Couldn't check for app updates just now — try again later."
        )
        else -> Unit
    }
    AboutToggleRow(
        title = "App update alerts",
        subtitle = "Let me know when a new app version is available",
        checked = state.appUpdateAlertsEnabled,
        onCheckedChange = onToggleAlerts
    )
}

@Composable
private fun AboutStatusText(text: String) {
    Text(
        text = text,
        color = WebMuted,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(top = 10.dp)
    )
}

@Composable
private fun AboutCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(WebCard)
            .border(1.dp, WebLine, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        content()
    }
}

@Composable
private fun AboutFeatureCard(title: String, text: String, modifier: Modifier = Modifier) {
    AboutCard(modifier = modifier) {
        Text(
            text = title,
            color = WebText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 21.sp
        )
        Text(
            text = text,
            color = WebMuted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun AboutTealH2(text: String) {
    Text(
        text = text,
        color = WebTeal,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 21.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
    )
}

@Composable
private fun AboutKv(
    text: String,
    topPadding: androidx.compose.ui.unit.Dp = 0.dp,
    boldPrefix: String? = null
) {
    Text(
        text = if (boldPrefix != null && text.startsWith(boldPrefix)) {
            androidx.compose.ui.text.buildAnnotatedString {
                withStyle(
                    androidx.compose.ui.text.SpanStyle(
                        color = WebGold,
                        fontWeight = FontWeight.Bold
                    )
                ) {
                    append(boldPrefix)
                }
                append(text.removePrefix(boldPrefix))
            }
        } else {
            androidx.compose.ui.text.AnnotatedString(text)
        },
        color = WebText,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        modifier = Modifier.padding(top = topPadding)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutPillRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(
            6.dp,
            Alignment.CenterHorizontally
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
    ) {
        content()
    }
}

@Composable
private fun AboutSolidPill(text: String, fill: Color, onFill: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(fill)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(text, color = onFill, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun AboutPlainPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(WebBg2)
            .border(1.dp, WebLine, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(text, color = WebText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun AboutButton(
    text: String,
    fill: Color,
    contentColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) fill else fill.copy(alpha = 0.45f))
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) contentColor else contentColor.copy(alpha = 0.55f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AboutFooterLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = WebTeal,
        fontSize = 12.sp,
        modifier = Modifier.clickable { onClick() }.padding(horizontal = 2.dp, vertical = 2.dp)
    )
}

@Composable
private fun AboutToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = WebText, fontSize = 15.sp, lineHeight = 20.sp)
            Text(subtitle, color = WebMuted, fontSize = 12.5.sp, lineHeight = 18.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AboutOnGold,
                checkedTrackColor = WebGold,
                uncheckedThumbColor = WebMuted,
                uncheckedTrackColor = WebBg2,
                uncheckedBorderColor = WebLine
            )
        )
    }
}

@Composable
private fun AboutLegalDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WebCard,
        title = { Text(title, color = WebText, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = body,
                    color = WebMuted,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = WebGold, fontWeight = FontWeight.Bold)
            }
        }
    )
}

/* Privacy / Terms: the website text, shown natively in-app (no web links). */
private val ABOUT_PRIVACY_TEXT = """
Last updated 7 December 2026. Tactician's Forge is run by Jordon as an unofficial fan project.

We collect no personal data

No user accounts: there are no user accounts in this app, and nothing you save here is sent to us or stored on our server.

No contact form: this app takes in no messages. If a Discord link is shown on the About page, contact happens on Discord, a separate service handled under Discord's own terms and privacy policy — not by this app.

Device storage: the app runs no advertising or analytics and sets no tracking cookies. It stores settings on your device only — favourites, your saved Riot ID, saved player searches, team-builder boards, finder choices and the live/PBE choice — and caches data so the app works offline. This storage is strictly necessary for those features and never leaves your device. Clearing the app's data removes it, and this page has a clear-device-data option.

Player lookup: player lookup is switched off. Searches are saved on your device only and are not sent to our server or to Riot. It will only be switched on if the data-protection position is revisited first.

Sharing

We do not sell or share personal data, because we do not collect any. The app carries no advertising or analytics.

Your rights

Because we hold no personal data about you, there is nothing to access, correct or delete on our side; device data is removed by clearing the app's data. You can complain to the Information Commissioner's Office (ICO) if you are unhappy with how data is handled.
""".trimIndent()

private val ABOUT_TERMS_TEXT = """
Last updated 7 December 2026.

Tactician's Forge is a free, unofficial fan-made companion for Teamfight Tactics. It is not endorsed by or affiliated with Riot Games. Teamfight Tactics, League of Legends, Riot Games and all associated properties, champion/item artwork and names are trademarks or copyrighted material of Riot Games, Inc. Tactician's Forge was created under Riot Games' "Legal Jibber Jabber" policy using assets owned by Riot Games. Riot Games does not endorse or sponsor this project.

Copyright: © 2026 Tactician's Forge. All rights reserved. The Tactician's Forge name, logo, original text, design and code may not be copied, redistributed, sold or reused without written permission. Riot Games material belongs to Riot Games, Inc. and is used under its Legal Jibber Jabber policy.

Use of the app: for personal, non-commercial reference only. Do not scrape, resell, or present this app's content as your own or as official. Statistics and guides are provided as-is, may be out of date, and are not guaranteed accurate.

No user accounts: there are no user accounts in this app. Favourites, your saved Riot ID and other settings are stored on your own device only, so clearing the app's data removes them and they do not follow you to another device.

Copyright / takedown: this app has no contact form and collects no personal data. If you believe anything here infringes your rights, please use the abuse process of the app store or hosting provider for this app, with details of the material and where it appears.

Liability: to the extent permitted by law, the app is provided without warranties and Jordon is not liable for losses from using it. Nothing here limits liability that cannot be limited by law.

Changes: these terms may be updated; the date above shows the current version.
""".trimIndent()
