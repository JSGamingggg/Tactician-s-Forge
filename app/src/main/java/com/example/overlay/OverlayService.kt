package com.example.overlay

// Overlay visuals follow the website/app theme (navy, gold, teal).

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.prefetch.MetaPrefetchScheduler
import com.example.prefetch.PrefetchScope
import com.example.data.model.ChampionTierEntry
import com.example.data.model.FavoriteCompDoc
import com.example.data.model.HexUnitPlacement
import com.example.data.model.ItemTierEntry
import com.example.data.model.MetaComp
import com.example.data.model.TftEnvironment
import com.example.data.model.TierRank
import com.example.data.network.TftNinjaCompsScraper
import com.example.data.repository.LocalPreferencesStore
import com.example.data.repository.MetaCacheUpdates
import com.example.data.repository.MetaRepository
import com.example.data.teamplanner.TftTeamPlannerCodeEncoder
import com.example.notifications.MetaUpdateNotifier
import com.example.notifications.TftNotificationHelper
import com.example.ui.components.ChampionDetailSheetContent
import com.example.ui.components.CompFullBoardRosterSection
import com.example.ui.components.CompLevelTransitionGuideSection
import com.example.ui.components.TftInteractiveHexBoard
import com.example.ui.components.TftAugmentChip
import com.example.ui.components.TftChampionAvatar
import com.example.ui.components.TftChampionTile
import com.example.ui.components.TftItemChip
import com.example.ui.components.TftItemIcon
import com.example.ui.components.TftTraitChip
import com.example.ui.components.TftTraitIcon
import com.example.ui.components.TierBadge
import com.example.ui.components.championCostColor
import com.example.ui.components.formatRiotAssetLabel
import com.example.ui.components.resolveChampionDetailProfile
import com.example.ui.components.resolveCompUnitCost
import com.example.ui.components.sanitizeExternalSourceMentions
import com.example.ui.components.sortCompUnitsByCostAscending
import com.example.ui.components.traitAccentColor
import com.example.ui.util.DisplayRefreshRateHelper
import com.example.ui.screens.compTrustText
import com.example.ui.screens.conditionalLogicLines
import com.example.ui.screens.patchChipsFor
import com.example.ui.screens.relAgoText
import com.example.ui.screens.rememberNativeCatalog
import com.example.ui.screens.unlockFor
import com.example.ui.screens.UnlockInfo
import com.example.ui.screens.groupCompsByTier
import com.example.data.model.hasRealStats
import com.example.ui.theme.ArcaneCyan
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BrushedGold
import com.example.ui.theme.DeepSlate
import com.example.ui.theme.MistText
import com.example.ui.theme.MutedSlateText
import com.example.ui.theme.MythicViolet
import com.example.ui.theme.NerfCrimson
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PbePurple
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.TacticiansForgeTheme
import com.example.ui.theme.TierAColor
import com.example.ui.theme.TierBColor
import com.example.ui.theme.TierCColor
import com.example.ui.theme.TierSColor
import com.example.ui.theme.TierXColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object OverlayController {
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isPanelOpen = MutableStateFlow(false)
    val isPanelOpen: StateFlow<Boolean> = _isPanelOpen.asStateFlow()

    internal fun setRunning(running: Boolean) {
        _isRunning.value = running
    }

    internal fun setPanelOpen(open: Boolean) {
        _isPanelOpen.value = open
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun start(context: Context) {
        if (!canDrawOverlays(context)) return
        val intent = Intent(context, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    /** The app Overlay button's action since v1.0.270 (Jordon
     *  23 Dec 2026 10:40): start the service if needed AND open the
     *  full Live Match panel immediately, pinned or not — the button
     *  never just arms a hidden overlay any more. Delivered as a
     *  start intent so a fresh service opens the panel from
     *  onStartCommand, and a running one opens it on the spot. */
    fun openPanel(context: Context) {
        if (!canDrawOverlays(context)) return
        val intent = Intent(context, OverlayService::class.java).apply {
            action = OverlayService.ACTION_OPEN_PANEL
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    /** The app Overlay button's action since v1.0.271 (Jordon
     *  23 Dec 2026 11:03: "It should load a bauble initially then
     *  when i click it that menu open"): start the service if needed
     *  and show the BAUBLE — the small floating handle — not the
     *  full panel. The panel opens from the bauble, by his tap.
     *  Delivered as a start intent so a fresh service shows the
     *  bauble from onStartCommand, and a running one re-asserts it. */
    fun startBauble(context: Context) {
        if (!canDrawOverlays(context)) return
        val intent = Intent(context, OverlayService::class.java).apply {
            action = OverlayService.ACTION_SHOW_BAUBLE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, OverlayService::class.java))
    }
}

enum class OverlayDisplayState {
    EDGE_COLLAPSED,
    BUBBLE,
    EXPANDED
}

enum class OverlayDockEdge {
    LEFT,
    RIGHT
}

data class OverlayEdgeSnapResult(
    val dockEdge: OverlayDockEdge,
    val shouldCollapseToEdge: Boolean
)

internal fun computeEdgeSnapDecision(
    leftEdgePx: Int,
    viewWidthPx: Int,
    screenWidthPx: Int,
    snapThresholdPx: Int
): OverlayEdgeSnapResult {
    val safeScreenWidth = screenWidthPx.coerceAtLeast(1)
    val safeViewWidth = viewWidthPx.coerceAtLeast(1)
    val leftGapPx = leftEdgePx.coerceAtLeast(0)
    val rightGapPx = (safeScreenWidth - (leftEdgePx + safeViewWidth)).coerceAtLeast(0)
    val centerX = leftEdgePx + safeViewWidth / 2
    val dockEdge = if (centerX < safeScreenWidth / 2) OverlayDockEdge.LEFT else OverlayDockEdge.RIGHT
    return OverlayEdgeSnapResult(
        dockEdge = dockEdge,
        shouldCollapseToEdge = minOf(leftGapPx, rightGapPx) <= snapThresholdPx
    )
}

data class OverlayWindowBounds(
    val widthPx: Int,
    val heightPx: Int,
    val safeLeftPx: Int = 0,
    val safeTopPx: Int = 0,
    val safeRightPx: Int = 0,
    val safeBottomPx: Int = 0,
    val density: Float = 1f
) {
    val usableWidthPx: Int get() = (widthPx - safeLeftPx - safeRightPx).coerceAtLeast(1)
    val usableHeightPx: Int get() = (heightPx - safeTopPx - safeBottomPx).coerceAtLeast(1)
}

internal fun resolveOverlayWindowBounds(
    windowManager: WindowManager?,
    resources: Resources
): OverlayWindowBounds {
    val density = resources.displayMetrics.density.coerceAtLeast(1f)
    if (windowManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val metrics = runCatching { windowManager.currentWindowMetrics }.getOrNull()
        if (metrics != null) {
            val bounds = metrics.bounds
            val visibleInsets = metrics.windowInsets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            val cutoutInsets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.displayCutout()
            )
            return OverlayWindowBounds(
                widthPx = bounds.width().coerceAtLeast(1),
                heightPx = bounds.height().coerceAtLeast(1),
                safeLeftPx = maxOf(visibleInsets.left, cutoutInsets.left).coerceAtLeast(0),
                safeTopPx = maxOf(visibleInsets.top, cutoutInsets.top).coerceAtLeast(0),
                safeRightPx = maxOf(visibleInsets.right, cutoutInsets.right).coerceAtLeast(0),
                safeBottomPx = maxOf(visibleInsets.bottom, cutoutInsets.bottom).coerceAtLeast(0),
                density = density
            )
        }
    }

    if (windowManager != null) {
        val realMetrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        val resolved = runCatching { windowManager.defaultDisplay?.getRealMetrics(realMetrics) }.isSuccess
        if (resolved && realMetrics.widthPixels > 0 && realMetrics.heightPixels > 0) {
            return OverlayWindowBounds(
                widthPx = realMetrics.widthPixels.coerceAtLeast(1),
                heightPx = realMetrics.heightPixels.coerceAtLeast(1),
                density = realMetrics.density.coerceAtLeast(1f)
            )
        }
    }

    val dm = resources.displayMetrics
    return OverlayWindowBounds(
        widthPx = dm.widthPixels.coerceAtLeast(1),
        heightPx = dm.heightPixels.coerceAtLeast(1),
        density = density
    )
}

internal fun resolveOverlayWindowScreenOrientation(
    @Suppress("UNUSED_PARAMETER") state: OverlayDisplayState
): Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

internal const val DEFAULT_LANDSCAPE_OVERLAY_WIDTH_DP = 650
internal const val DEFAULT_LANDSCAPE_OVERLAY_HEIGHT_DP = 391
internal const val OVERLAY_BAUBLE_TOUCH_TARGET_DP = 58
internal const val OVERLAY_BAUBLE_VISUAL_SIZE_DP = 48
internal const val MIN_OVERLAY_OPACITY = LocalPreferencesStore.MIN_OVERLAY_OPACITY
internal const val MAX_OVERLAY_OPACITY = LocalPreferencesStore.MAX_OVERLAY_OPACITY
internal const val DEFAULT_OVERLAY_OPACITY = LocalPreferencesStore.DEFAULT_OVERLAY_OPACITY
internal const val MIN_BAUBLE_IDLE_ALPHA = 0.60f

internal fun clampOverlayOpacity(raw: Float): Float =
    if (raw.isNaN()) DEFAULT_OVERLAY_OPACITY else raw.coerceIn(MIN_OVERLAY_OPACITY, MAX_OVERLAY_OPACITY)

/**
 * Computes a visibility-safe alpha for the floating bauble based on the user's overlay opacity.
 * While pressed, dragging, or open, the bauble snaps to full opacity so it never gets lost;
 * while idle, it dims gently down to [MIN_BAUBLE_IDLE_ALPHA] so it remains unobtrusive yet clearly visible.
 */
internal fun resolveBaubleAlpha(overlayOpacity: Float, isInteractive: Boolean): Float {
    if (isInteractive) return 1f
    val clamped = clampOverlayOpacity(overlayOpacity)
    val fraction = ((clamped - MIN_OVERLAY_OPACITY) / (MAX_OVERLAY_OPACITY - MIN_OVERLAY_OPACITY)).coerceIn(0f, 1f)
    return (MIN_BAUBLE_IDLE_ALPHA + fraction * (1f - MIN_BAUBLE_IDLE_ALPHA)).coerceIn(MIN_BAUBLE_IDLE_ALPHA, 1f)
}

/* ---- D: ghost bubble (21 Dec 2026) ----
   Ghost = expanded panel click-through + faded so taps reach the game;
   the bubble itself always stays tappable as the escape hatch (tap it to
   leave ghost). Auto-hide collapses the panel after inactivity. The
   collapsed bubble peeks the pinned/selected comp board + carry items,
   landscape-first wide. Resize + transparency already existed. */
internal const val GHOST_AUTO_HIDE_MS = 20_000L
internal const val AUTO_HIDE_MS = 45_000L
internal const val GHOST_MAX_ALPHA = 0.55f

data class OverlayTouchPolicy(
    val drawerTouchable: Boolean,
    val bubbleTouchable: Boolean,
    val drawerAlpha: Float
)

internal fun resolveOverlayTouchPolicy(
    isOpen: Boolean,
    ghostMode: Boolean,
    overlayOpacity: Float
): OverlayTouchPolicy {
    val clamped = clampOverlayOpacity(overlayOpacity)
    return OverlayTouchPolicy(
        drawerTouchable = isOpen && !ghostMode,
        bubbleTouchable = true,
        drawerAlpha = if (ghostMode) {
            clamped.coerceAtMost(GHOST_MAX_ALPHA).coerceAtLeast(MIN_OVERLAY_OPACITY)
        } else {
            clamped
        }
    )
}

internal fun resolveAutoHideDelayMs(ghostMode: Boolean, autoHide: Boolean): Long? = when {
    ghostMode -> GHOST_AUTO_HIDE_MS
    autoHide -> AUTO_HIDE_MS
    else -> null
}

/** Pinned comp for the bubble peek: selected comp first, then pinned
 *  favourites, then any favourite. Null when nothing is pinned/selected. */
internal fun resolvePeekComp(
    allComps: List<MetaComp>,
    favoriteDocs: List<FavoriteCompDoc>,
    selectedCompId: String?
): MetaComp? {
    if (selectedCompId != null) {
        allComps.firstOrNull { it.id == selectedCompId }?.let { return it }
    }
    val orderedFavs = favoriteDocs.filter { it.pinnedToOverlay } +
        favoriteDocs.filter { !it.pinnedToOverlay }
    for (fav in orderedFavs) {
        val fid = fav.compId.ifBlank { fav.id }
        allComps.firstOrNull { it.id == fid }?.let { return it }
    }
    return null
}

/* ---- Pin gate (Jordon 22 Dec 2026 20:00, phone test of v1.0.265) ----
   "I dont mind it but that should only appear after choosing a
   composition." The dynamic peek's browse fallback floated the card
   over his home screen showing an army he never chose, cycling
   "1 of 12". From this build the overlay shows NOTHING until a comp
   is pinned to it (Pin to Overlay in the app): no card, no pill, no
   bauble, no Open pill. The pinned comp is the only comp the peek
   can ever show — the browse list, the steppers and the auto-cycle
   have nothing to cycle. When the pin goes away, the overlay
   disappears completely again (see syncOverlayPinGate).

   SESSION PIN (Jordon 23 Dec 2026 00:54, phone test of v1.0.268):
   "im locked to it auto pinning a army" — the persisted
   pinnedToOverlay flag was ALSO set implicitly by every save path
   (app favourite save, custom-comp creation, overlay drawer save),
   so merely saving an army pinned it, and the stored flag
   resurrected the card on every fresh launch. The pin the gate
   obeys is now the SESSION pin (OverlayPinSession): in-memory
   only, null at every process start, set only by the explicit
   Pin to Overlay action, cleared by unpin / favourite removal /
   process end. The persisted flag survives only as the app UI's
   within-session button state and is cleared again at app launch;
   it can no longer show the overlay by itself.

   BAUBLE EXEMPTION (Jordon 23 Dec 2026 11:03, phone test of
   v1.0.270): "It should load a bauble initially then when i click
   it that menu open and when i reclick it then it collapses into
   showing pinned/fav comp." The gate above governs comp CONTENT —
   the peek card/pill still show only the session-pinned comp, and
   a service he never opened still shows nothing. But once HE
   starts the overlay from the app, the bare BAUBLE (the handle,
   no content) is exempt from the gate for the service's life: it
   is the control that opens/collapses the panel and drags the
   overlay around, and v1.0.270's gate hid it next to his open
   panel, leaving nothing to click or move. See
   resolvePinGateAction's SHOW_BAUBLE / KEEP_USER_PANEL. */

/** The ONE comp the overlay may show: the first favourite pinned to
 *  the overlay (pinnedToOverlay) that still resolves to a comp, in
 *  favourites order. A selection alone never shows the overlay, and
 *  neither does a merely-saved (unpinned) favourite. Null = the
 *  overlay stays completely hidden. */
internal fun resolvePinnedPeekComp(
    allComps: List<MetaComp>,
    favoriteDocs: List<FavoriteCompDoc>
): MetaComp? {
    for (fav in favoriteDocs) {
        if (!fav.pinnedToOverlay) continue
        val fid = fav.compId.ifBlank { fav.id }
        allComps.firstOrNull { it.id == fid }?.let { return it }
    }
    return null
}

/** The comp the overlay may show under the SESSION pin (Jordon
 *  23 Dec 2026 00:54): exactly the comp named by the session pin,
 *  resolved against the comp list. Null session pin, blank id or a
 *  comp that no longer exists all resolve to null — the overlay
 *  stays completely hidden. The persisted pinnedToOverlay flag is
 *  deliberately NOT consulted here: a stored flag from an earlier
 *  session (or set implicitly by a save) must never resurrect the
 *  card on a fresh launch. resolvePinnedPeekComp above remains as
 *  the pre-session resolver the older tests exercise. */
internal fun resolveSessionPinnedPeekComp(
    allComps: List<MetaComp>,
    sessionPinnedCompId: String?
): MetaComp? {
    val id = sessionPinnedCompId?.takeIf { it.isNotBlank() } ?: return null
    return allComps.firstOrNull { it.id == id }
}

/** What the pin gate (syncOverlayPinGate) should do on a given sync.
 *  HIDE_ALL: nothing pinned and the overlay was never opened by him
 *  this session — the whole overlay stays off screen (the v1.0.267
 *  gate; also the sticky-restart case, where no start intent ever
 *  arrives). SHOW_BUBBLE: a comp is pinned, so the bubble window
 *  shows exactly that comp. KEEP_USER_PANEL: nothing pinned, but HE
 *  opened the full Live Match panel himself (app button in
 *  v1.0.270, the bauble since v1.0.271) — the panel is his to
 *  browse/pick/pin from, so the gate must not collapse it.
 *  SHOW_BAUBLE: nothing pinned, but HE started the overlay from the
 *  app's Overlay button this session (v1.0.271, Jordon 23 Dec 2026
 *  11:03: "It should load a bauble initially then when i click it
 *  that menu open") — the bare bauble stands as the control surface:
 *  no card, no pill, no comp content of any kind, just the handle he
 *  taps to open the panel and drags to move. The gate must never
 *  hide the bauble while the service is running and user-opened. */
internal enum class PinGateAction {
    HIDE_ALL,
    SHOW_BUBBLE,
    SHOW_BAUBLE,
    KEEP_USER_PANEL
}

/** Pin-gate decision (v1.0.271). A pin always wins the bubble
 *  window. The KEEP_USER_PANEL exemption needs BOTH the explicit
 *  panel-open flag AND the drawer actually open: the flag alone
 *  never raises anything by itself, and the moment the drawer closes
 *  the flag is cleared (transitionDisplayState). SHOW_BAUBLE needs
 *  only the session's user-opened flag: set by an explicit start
 *  intent from the app (never by a sticky restart, which delivers a
 *  null intent), held for the service's whole life, so favourites /
 *  cache / network gate syncs can never strand his bauble. */
internal fun resolvePinGateAction(
    hasPinnedComp: Boolean,
    overlayOpenedByUser: Boolean,
    panelOpenedByUser: Boolean,
    isDrawerOpen: Boolean
): PinGateAction = when {
    hasPinnedComp -> PinGateAction.SHOW_BUBBLE
    panelOpenedByUser && isDrawerOpen -> PinGateAction.KEEP_USER_PANEL
    overlayOpenedByUser -> PinGateAction.SHOW_BAUBLE
    else -> PinGateAction.HIDE_ALL
}

data class OverlayPeekContent(
    val title: String,
    val boardUnits: List<String>,
    val carryLine: String?,
    val tankLine: String? = null,
    val stageLine: String? = null,
    val levelNowLine: String? = null
)

/** Every comp the peek can show, in peek priority order: the selected
 *  comp first, then pinned favourites, then any favourite (deduped by
 *  comp id). resolvePeekComp() is simply the head of this list; the
 *  saved-comps cycle (competitor item 12) walks the rest of it. */
internal fun resolvePeekCycleComps(
    allComps: List<MetaComp>,
    favoriteDocs: List<FavoriteCompDoc>,
    selectedCompId: String?
): List<MetaComp> {
    val ordered = LinkedHashMap<String, MetaComp>()
    if (selectedCompId != null) {
        allComps.firstOrNull { it.id == selectedCompId }?.let { ordered[it.id] = it }
    }
    val orderedFavs = favoriteDocs.filter { it.pinnedToOverlay } +
        favoriteDocs.filter { !it.pinnedToOverlay }
    for (fav in orderedFavs) {
        val fid = fav.compId.ifBlank { fav.id }
        allComps.firstOrNull { it.id == fid }?.let { ordered.putIfAbsent(it.id, it) }
    }
    return ordered.values.toList()
}

/** The peek comp after saved-comps cycling: the persisted cycle pick
 *  when it is still in the cycle list, otherwise the list head (which
 *  is exactly resolvePeekComp's answer). */
internal fun resolveCycledPeekComp(
    cycleComps: List<MetaComp>,
    cycleCompId: String?
): MetaComp? {
    if (cycleCompId != null) {
        cycleComps.firstOrNull { it.id == cycleCompId }?.let { return it }
    }
    return cycleComps.firstOrNull()
}

/** The comp AFTER [currentId] in the cycle list, wrapping to the head.
 *  Null when the list has fewer than 2 entries (nothing to cycle to). */
internal fun nextPeekCycleCompId(
    cycleComps: List<MetaComp>,
    currentId: String?
): String? {
    if (cycleComps.size < 2) return null
    val idx = cycleComps.indexOfFirst { it.id == currentId }
    return cycleComps[(idx + 1) % cycleComps.size].id
}

/* ---- Dynamic peek (Jordon 22 Dec 2026 16:37) ----
   "I mean it works but its soo static / It auto chooses a army / I
   have to manually click open / To see armys". The peek no longer
   sits frozen on one comp: when he has NOT chosen what it shows, it
   browses — auto-advancing every ~6s through his saved comps first,
   then the top comps by tier for the current env, with ◀ ▶ steppers
   on the card so he can flick through armies himself. Choosing is
   the lock: a comp selected in the drawer, or a favourite pinned to
   the overlay, freezes the peek on resolvePeekComp's answer exactly
   as before — no cycling, no steppers. Any manual interaction with
   the peek pauses the auto-cycle for ~15s so it never swaps away
   while he is reading it. */
internal const val PEEK_AUTO_CYCLE_INTERVAL_MS = 6_000L
internal const val PEEK_CYCLE_PAUSE_AFTER_INTERACT_MS = 15_000L
internal const val PEEK_BROWSE_MAX_CANDIDATES = 12

/** True when HE has chosen what the peek shows: a comp selected in
 *  the drawer (and still present), or a favourite pinned to the
 *  overlay (pinnedToOverlay is a deliberate pin in the app, distinct
 *  from merely saving the comp). While locked the peek never cycles. */
internal fun resolvePeekCycleLocked(
    allComps: List<MetaComp>,
    favoriteDocs: List<FavoriteCompDoc>,
    selectedCompId: String?
): Boolean {
    if (selectedCompId != null && allComps.any { it.id == selectedCompId }) return true
    return favoriteDocs.any { fav ->
        fav.pinnedToOverlay && allComps.any { it.id == (fav.compId.ifBlank { fav.id }) }
    }
}

/** The browse candidates for the dynamic peek, in show order: the
 *  saved-comps cycle list first (selected, pinned favourites, other
 *  favourites — the item-12 order), then the current env's comps by
 *  tier (S first, stable within a tier), deduped by comp id and
 *  capped so the tail stays a browsable shortlist. Saved comps are
 *  never dropped by the cap. */
internal fun resolvePeekBrowseComps(
    allComps: List<MetaComp>,
    favoriteDocs: List<FavoriteCompDoc>,
    selectedCompId: String?,
    environment: TftEnvironment
): List<MetaComp> {
    val ordered = LinkedHashMap<String, MetaComp>()
    resolvePeekCycleComps(allComps, favoriteDocs, selectedCompId).forEach {
        ordered[it.id] = it
    }
    val tail = allComps
        .filter { it.environment == environment }
        .sortedBy { it.tier.sortOrder }
    for (comp in tail) {
        if (ordered.size >= PEEK_BROWSE_MAX_CANDIDATES) break
        ordered.putIfAbsent(comp.id, comp)
    }
    return ordered.values.toList()
}

/** The comp [direction] steps from [currentId] in the list,
 *  wrapping at both ends (direction -1 steps back). A stale/missing
 *  current id steps from the head. Null when fewer than 2 entries. */
internal fun stepPeekCompId(
    cycleComps: List<MetaComp>,
    currentId: String?,
    direction: Int
): String? {
    if (cycleComps.size < 2 || direction == 0) return null
    val idx = cycleComps.indexOfFirst { it.id == currentId }
    val base = if (idx >= 0) idx else 0
    val size = cycleComps.size
    val next = ((base + direction) % size + size) % size
    return cycleComps[next].id
}

/** "n of N" for the peek's stepper row; null hides the row (locked,
 *  or fewer than two candidates to step between). */
internal fun peekBrowseNavLabel(
    browseComps: List<MetaComp>,
    currentCompId: String?,
    locked: Boolean
): String? {
    if (locked || browseComps.size < 2) return null
    val idx = browseComps.indexOfFirst { it.id == currentCompId }
    if (idx < 0) return null
    return "${idx + 1} of ${browseComps.size}"
}

/** Whether the auto-cycle may advance the peek right now. Every
 *  condition is a hard pause: locked by his pick, drawer open, mid
 *  drag, card minimised to the pill, unlock-quest popover open, too
 *  few candidates, inside the post-interaction pause, or the ~6s
 *  interval not yet elapsed since the last advance. */
internal fun resolvePeekAutoAdvanceDue(
    locked: Boolean,
    candidateCount: Int,
    isDrawerOpen: Boolean,
    isDragging: Boolean,
    peekMinimised: Boolean,
    questOpen: Boolean,
    millisSinceInteraction: Long,
    millisSinceAdvance: Long
): Boolean = !locked &&
    candidateCount >= 2 &&
    !isDrawerOpen &&
    !isDragging &&
    !peekMinimised &&
    !questOpen &&
    millisSinceInteraction >= PEEK_CYCLE_PAUSE_AFTER_INTERACT_MS &&
    millisSinceAdvance >= PEEK_AUTO_CYCLE_INTERVAL_MS

/* Reborn prefill (21 Dec 2026): selecting/pinning a comp prefills the
   whole peek — board, carry items, TANK items (frontmost non-carry
   holders; they were missing, so tanks looked itemless) and the first
   stage-plan line. Manual only: nothing reads the live game. */
internal fun overlayPeekContent(comp: MetaComp): OverlayPeekContent {
    val board = comp.hexPlacements
        .sortedWith(compareBy({ it.row }, { it.col }))
        .map { it.unitName }
        .distinct()
        .ifEmpty { comp.coreUnits.distinct() }
    val carry = comp.hexPlacements.firstOrNull { it.isCarry }
        ?: comp.hexPlacements.firstOrNull { it.unitName.equals(comp.carryName, ignoreCase = true) }
    val nonCarryHolders = comp.hexPlacements.filter { it !== carry && it.items.isNotEmpty() }
    val frontRow = nonCarryHolders.minOfOrNull { it.row } ?: 99
    val tanks = if (frontRow <= 1) nonCarryHolders.filter { it.row == frontRow } else emptyList()
    val stage = comp.levelGuideStages.firstOrNull()
    return OverlayPeekContent(
        title = comp.title,
        boardUnits = board.take(10),
        carryLine = carry?.takeIf { it.items.isNotEmpty() }?.let {
            "⚔ ${it.unitName}: ${it.items.joinToString(", ")}"
        },
        tankLine = tanks.takeIf { it.isNotEmpty() }?.let { list ->
            "🛡 " + list.joinToString(" · ") { "${it.unitName}: ${it.items.joinToString(", ")}" }
        },
        stageLine = stage?.let {
            val label = it.levelLabel.ifBlank { "Stage plan" }
            val units = it.units.takeIf { u -> u.isNotEmpty() }
                ?.joinToString(", ") ?: board.take(4).joinToString(", ")
            "NOW · $label: $units"
        },
        // "Level now?" (competitor item 9): the pinned comp's own
        // guide answers what level to be at right now, when, and the
        // one action for this stage — one glanceable line, guide data
        // only, nothing invented.
        levelNowLine = stage?.let {
            val timing = it.stageTiming.trim()
            val tip = it.actionTip.trim()
            buildString {
                append("LEVEL NOW · ")
                append(it.levelLabel.ifBlank { "Level" })
                if (timing.isNotEmpty()) append(" @ ").append(timing)
                if (tip.isNotEmpty()) append(" — ").append(tip)
            }
        }
    )
}

/** Landscape-first peek width: wide card in landscape, narrower upright. */
internal fun resolvePeekWidthDp(screenWidthDp: Int, screenHeightDp: Int): Int {
    val usable = (screenWidthDp - 24).coerceAtLeast(200)
    return if (screenWidthDp > screenHeightDp) minOf(420, usable) else minOf(320, usable)
}

/** Horizontal padding inside the peek card (10.dp per side in the
 *  card's Column); the avatar row and body text live inside it. */
internal const val PEEK_CARD_HORIZONTAL_PADDING_DP = 10
internal const val PEEK_AVATAR_BASE_SIZE_DP = 30
internal const val PEEK_AVATAR_SPACING_DP = 3

/** Smallest avatar size at which a single row is still preferred;
 *  below it the row wraps at this size instead of shrinking
 *  further. */
internal const val PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP = 22

/** How the peek card's champion avatars are laid out: one row of
 *  [perRow] avatars at [sizeDp] (further chunks wrap to more rows
 *  of at most [perRow]). */
internal data class PeekAvatarLayout(val sizeDp: Int, val perRow: Int)

/** Avatar fit for the peek card (Jordon 23 Dec 2026 00:54): "u can
 *  see the cropped icon and some dont even fit on" — the mini-board
 *  row was a fixed 30.dp per avatar, so 10 avatars needed
 *  10*30 + 9*3 = 327.dp while the upright card's inner width is
 *  only ~300.dp: the last icons were clipped at the card edge.
 *  Now the size is derived from the card's real inner width: all
 *  avatars shrink just enough to share ONE row (never below
 *  [PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP]); if even that size cannot
 *  fit them on one row they wrap at that size instead. Either way
 *  every row's width is <= [innerWidthDp] by construction, so no
 *  icon is ever cropped at the edge. */
internal fun resolvePeekAvatarLayout(innerWidthDp: Int, count: Int): PeekAvatarLayout {
    if (count <= 0) return PeekAvatarLayout(sizeDp = PEEK_AVATAR_BASE_SIZE_DP, perRow = 0)
    val oneRowSize = (innerWidthDp - (count - 1) * PEEK_AVATAR_SPACING_DP) / count
    if (oneRowSize >= PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP) {
        return PeekAvatarLayout(
            sizeDp = minOf(PEEK_AVATAR_BASE_SIZE_DP, oneRowSize),
            perRow = count
        )
    }
    val perRow = maxOf(
        1,
        (innerWidthDp + PEEK_AVATAR_SPACING_DP) /
            (PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP + PEEK_AVATAR_SPACING_DP)
    )
    return PeekAvatarLayout(
        sizeDp = PEEK_AVATAR_MIN_ONE_ROW_SIZE_DP,
        perRow = minOf(perRow, count)
    )
}

/* ---- Peek card height cap + internal body scroll (v1.0.273) ----
   Jordon 23 Dec 2026 13:11, phone-testing v1.0.272 in game (TFT
   loading screen, landscape): "Cant view the unlock quests as the
   text is pushing the pill too far down" / "Its using entire
   screen". The expanded peek card sized itself to its content —
   the bubble window is WRAP_CONTENT — so a comp with a long guide
   grew the card to the full display height and pushed the
   locked-unit quest rows to the very bottom edge, out of reach.
   The card now caps at a fraction of the display height, its
   header (title, minimise, Open) stays pinned at the top, and
   everything under the header scrolls inside the cap, so every
   quest row stays reachable however many champions a comp locks
   (the follow-up question, same day: "What if there's more than
   2 champs unlockable in a comp?"). */

/** The expanded peek card may use at most this fraction of the
 *  display height; the game always keeps the rest of the screen. */
internal const val PEEK_CARD_MAX_HEIGHT_FRACTION = 0.78

/** Floor for the cap, so a short landscape display still gets a
 *  usable card; it yields to the screen margin below, so the cap
 *  can never reach the full display height. */
internal const val PEEK_CARD_MIN_MAX_HEIGHT_DP = 200

/** Margin always kept between the card cap and the display edge. */
internal const val PEEK_CARD_SCREEN_MARGIN_DP = 16

/** Vertical padding inside the peek card (7.dp top + 7.dp bottom
 *  in the card's Column). */
internal const val PEEK_CARD_VERTICAL_PADDING_DP = 14

/** Height of the peek card's header row — the 22.dp minimise
 *  chip is its tallest element. The header is pinned above the
 *  scroll viewport, so the body's cap is the card cap minus the
 *  header and the card's vertical padding. */
internal const val PEEK_CARD_HEADER_HEIGHT_DP = 22

/** Height of one locked-unit quest row on the peek card: an
 *  11.sp text line (~14.dp) + 4.dp padding top and bottom. */
internal const val PEEK_QUEST_ROW_HEIGHT_DP = 22

/** Vertical spacing between elements inside the peek card body
 *  (Arrangement.spacedBy(2.dp) in the card Column). */
internal const val PEEK_CARD_ROW_SPACING_DP = 2

/** Height cap (dp) for the expanded peek card: at most
 *  [PEEK_CARD_MAX_HEIGHT_FRACTION] of the display height, at
 *  least the floor while the display can afford it, and never
 *  within [PEEK_CARD_SCREEN_MARGIN_DP] of the full display
 *  height — the card can never use the entire screen, in
 *  landscape or portrait. */
internal fun resolvePeekCardMaxHeightDp(screenHeightDp: Int): Int {
    val screen = screenHeightDp.coerceAtLeast(1)
    val headroom = (screen - PEEK_CARD_SCREEN_MARGIN_DP).coerceAtLeast(1)
    val byFraction = (screen * PEEK_CARD_MAX_HEIGHT_FRACTION).toInt()
    val floored = maxOf(byFraction, minOf(PEEK_CARD_MIN_MAX_HEIGHT_DP, headroom))
    return minOf(floored, headroom).coerceAtLeast(1)
}

/** Height cap (dp) for the peek card's scrolling body: the card
 *  cap minus the pinned header and the card's vertical padding. */
internal fun resolvePeekBodyMaxHeightDp(screenHeightDp: Int): Int =
    (resolvePeekCardMaxHeightDp(screenHeightDp) -
        PEEK_CARD_HEADER_HEIGHT_DP - PEEK_CARD_VERTICAL_PADDING_DP)
        .coerceAtLeast(1)

/** How far the peek body can scroll (px): the hidden part of the
 *  content, or zero when the content fits the viewport — nothing
 *  to scroll then, and drags belong to the window as before. */
internal fun resolvePeekMaxScrollOffsetPx(contentHeightPx: Int, viewportHeightPx: Int): Int =
    (contentHeightPx - viewportHeightPx).coerceAtLeast(0)

/** New body scroll offset after a finger drag of [fingerDeltaPx]
 *  (raw px since the previous move event; positive = the finger
 *  moved DOWN). Dragging the finger up scrolls the content up, so
 *  the offset grows; the result is clamped to the scrollable
 *  range so the body can never be dragged past either end. */
internal fun resolvePeekScrollOffsetPx(
    currentOffsetPx: Int,
    fingerDeltaPx: Int,
    maxOffsetPx: Int
): Int = (currentOffsetPx - fingerDeltaPx)
    .coerceIn(0, maxOffsetPx.coerceAtLeast(0))

/** True when the row spanning [rowTopPx, rowBottomPx] in content
 *  coordinates can be scrolled fully into a viewport of
 *  [viewportHeightPx]: some offset in [0, maxScrollOffsetPx]
 *  shows the whole row. Every row of a scrolling column
 *  satisfies this by construction when the row is no taller
 *  than the viewport; the regression tests assert it for every
 *  quest row of the largest comps the card can render. */
internal fun isPeekRowReachable(
    rowTopPx: Int,
    rowBottomPx: Int,
    viewportHeightPx: Int,
    maxScrollOffsetPx: Int
): Boolean {
    if (viewportHeightPx <= 0) return false
    if (rowBottomPx - rowTopPx > viewportHeightPx) return false
    val earliestOffset = (rowBottomPx - viewportHeightPx).coerceAtLeast(0)
    val latestOffset = minOf(rowTopPx, maxScrollOffsetPx.coerceAtLeast(0))
    return earliestOffset <= latestOffset
}

/** Estimated height (dp) of the peek card's scrolling body: the
 *  NOW stage line, the level-now guide paragraph wrapped to
 *  [guideTextLines] lines, [avatarRowCount] mini-board rows, the
 *  carry/tank/lock one-liners, [questRowCount] locked-unit quest
 *  rows and the optional stepper row. A layout MODEL for the
 *  regression tests — the card itself measures real sizes at
 *  runtime. Line heights use the card's real metrics (11.sp
 *  lines ~14.dp; avatar rows at [PEEK_AVATAR_BASE_SIZE_DP] plus
 *  the block's own 4.dp of vertical padding; quest rows at
 *  [PEEK_QUEST_ROW_HEIGHT_DP]; the stepper 24.dp + its 3.dp top
 *  padding), with the card's 2.dp spacing between elements, and
 *  every element is rounded UP so the model never understates a
 *  real card. */
internal fun estimatePeekBodyHeightDp(
    stageLineCount: Int,
    guideTextLines: Int,
    avatarRowCount: Int,
    infoLineCount: Int,
    questRowCount: Int,
    hasStepperRow: Boolean
): Int {
    var elements = 0
    var height = 0
    fun add(elementHeight: Int) {
        if (elements > 0) height += PEEK_CARD_ROW_SPACING_DP
        height += elementHeight
        elements++
    }
    repeat(stageLineCount.coerceAtLeast(0)) { add(14) }
    if (guideTextLines > 0) add(guideTextLines * 14)
    if (avatarRowCount > 0) {
        add(
            avatarRowCount * PEEK_AVATAR_BASE_SIZE_DP +
                (avatarRowCount - 1) * PEEK_AVATAR_SPACING_DP + 4
        )
    }
    repeat(infoLineCount.coerceAtLeast(0)) { add(14) }
    repeat(questRowCount.coerceAtLeast(0)) { add(PEEK_QUEST_ROW_HEIGHT_DP) }
    if (hasStepperRow) add(24 + 3)
    return height
}

/* ---- Peek minimise + lock awareness (Jordon 22 Dec 2026) ----
   "Make it so the pinned item is able to be minimised as its too big
   and obnoxious" + "overlay does not show locked champions". The
   expanded peek card carries a minimise control; minimised it is a
   small pill only. A manual minimise is persisted (LocalPreferencesStore)
   and is NEVER undone by stage changes, timers or restarts — only his
   tap on the minimised bubble/pill expands it again, and that tap
   re-expands the card instead of opening the drawer. */
enum class OverlayPeekPresentation {
    HIDDEN,
    EXPANDED,
    MINIMISED
}

internal fun resolvePeekPresentation(
    hasPeek: Boolean,
    minimised: Boolean
): OverlayPeekPresentation = when {
    !hasPeek -> OverlayPeekPresentation.HIDDEN
    minimised -> OverlayPeekPresentation.MINIMISED
    else -> OverlayPeekPresentation.EXPANDED
}

/** Short label for the minimised pill: the comp title, capped so the
 *  pill stays a pill. */
internal fun peekPillLabel(title: String): String {
    val clean = title.trim()
    return if (clean.length <= 18) clean else clean.take(17).trimEnd() + "…"
}

enum class OverlayBubbleTapAction {
    /** Panel closed -> open the full Live Match panel. */
    OPEN_PANEL,
    /** Panel open -> collapse back to the bubble state: the pinned
     *  comp's peek view when one is pinned this session, the bare
     *  bauble when nothing is. */
    COLLAPSE_DRAWER
}

/** BAUBLE FLOW (Jordon, 23 Dec 2026 11:03 — phone test of v1.0.270:
 *  "It should load a bauble initially then when i click it that menu
 *  open and when i reclick it then it collapses into showing
 *  pinned/fav comp"). The bauble is the overlay's control surface:
 *  a tap on it toggles the full Live Match panel — closed -> open,
 *  open -> collapsed back onto the pinned-comp view (or the bare
 *  bauble when nothing is pinned; a collapse can never invent a
 *  comp or fall back to a favourite). This SUPERSEDES the
 *  22 Dec 2026 11:45 pill<->peek-only bubble routing: minimising
 *  the peek card is now the card's own minus control, and expanding
 *  a minimised pill is a tap on the pill itself (the "expand_peek"
 *  tap region) — the bauble belongs to the panel cycle alone. The
 *  peek card's explicit Open chip still opens the panel too (see
 *  [resolvePeekExpandControlAction]). */
internal fun resolveBaubleTapAction(
    isDrawerOpen: Boolean
): OverlayBubbleTapAction = when {
    isDrawerOpen -> OverlayBubbleTapAction.COLLAPSE_DRAWER
    else -> OverlayBubbleTapAction.OPEN_PANEL
}

/** Panel pin toggle decision (v1.0.272 — Jordon 23 Dec 2026 11:29,
 *  phone test of v1.0.271: "what i pin does not show when bauble is
 *  collapsed"). Until this build the panel — the surface his whole
 *  bauble flow is built around — had NO pin action at all: a card
 *  tap only SELECTED the comp (selection has never been a pin,
 *  v1.0.267) and the star only SAVED it (a save has never been a
 *  pin, v1.0.269), so a comp "pinned" from the panel never reached
 *  OverlayPinSession and a collapse had nothing to land on. The
 *  panel now carries an explicit pin toggle with this decision:
 *  tapping it on the comp that IS the session pin unpins it;
 *  tapping it on any other comp pins that comp (replacing any
 *  previous pin, exactly like the app's Pin to Overlay). Pure, so
 *  the pin-set-then-collapse behaviour of every entry point is
 *  testable off-device. */
internal fun resolveSessionPinToggle(
    currentPinnedCompId: String?,
    compId: String
): Boolean = currentPinnedCompId != compId

/** The peek card's explicit expand/Open chip: a deliberate tap on
 *  it opens the full drawer, alongside the bauble itself (bauble
 *  flow, Jordon 23 Dec 2026 11:03). Kept as its own resolver so the
 *  chip's reachability stays testable on its own.
 *
 *  The chip is on screen in exactly one state: the expanded peek
 *  card (comp pinned, card not minimised). The no-comp case of the
 *  old resolver belonged to the no-comp Open pill (dead-tap fix,
 *  Jordon 22 Dec 15:06, "overlay wont open") — that pill is gone
 *  since v1.0.271 because the bauble itself is now the no-comp open
 *  control, so nothing with no comp pinned depends on this resolver
 *  any more. The persisted minimise flag belongs to the card; it
 *  must never hide the card's chip while the card is up. */
internal fun resolvePeekExpandControlAction(
    isDrawerOpen: Boolean,
    hasPeekComp: Boolean,
    peekMinimised: Boolean
): Boolean = !isDrawerOpen && (!peekMinimised || !hasPeekComp)

/** Temporary item holder while a locked unit is unavailable: the
 *  comp's early item holder when it is not itself locked, else the
 *  first non-locked opener. Null when the comp names neither. */
internal fun overlayLockHolder(comp: MetaComp, lockedNames: Set<String>): String? {
    val holder = comp.earlyItemHolder.trim()
    if (holder.isNotEmpty() && holder !in lockedNames) return holder
    return comp.earlyUnits.firstOrNull { it !in lockedNames }
}

/** One glanceable lock line for the peek card. When a unit in the
 *  current (first) stage plan is locked, the coach says who holds
 *  items until it unlocks; otherwise it just names the locked units.
 *  Real unlock data only — null when nothing is locked. */
internal fun overlayPeekLockLine(comp: MetaComp, locked: List<UnlockInfo>): String? {
    if (locked.isEmpty()) return null
    val lockedNames = locked.map { it.name }.toSet()
    val stage = comp.levelGuideStages.firstOrNull()
    val stageUnits = stage?.units?.takeIf { it.isNotEmpty() }
        ?: overlayPeekContent(comp).boardUnits.take(4)
    val lockedInStage = locked.firstOrNull { it.name in stageUnits }
    if (lockedInStage != null) {
        val holder = overlayLockHolder(comp, lockedNames)
        return if (holder != null) {
            "🔓 ${lockedInStage.name} locked — hold items on $holder until it unlocks"
        } else {
            "🔓 ${lockedInStage.name} locked — quest in the overlay unlock path"
        }
    }
    return "🔓 Locked: " + locked.joinToString(", ") { it.name }
}

/** Stage-coach lock line for the drawer: the first stage whose units
 *  include a locked unit gets a hold-items call, from the same real
 *  unlock data. Null when no stage involves a locked unit. */
internal fun overlayStageLockLine(comp: MetaComp, locked: List<UnlockInfo>): String? {
    if (locked.isEmpty()) return null
    val lockedNames = locked.map { it.name }.toSet()
    val stage = comp.levelGuideStages.firstOrNull { s ->
        s.units.any { it in lockedNames }
    } ?: return null
    val lockedName = stage.units.first { it in lockedNames }
    val label = stage.levelLabel.ifBlank { "This stage" }
    val holder = overlayLockHolder(comp, lockedNames)
    return if (holder != null) {
        "🔓 $label: $lockedName is locked — hold its items on $holder until it unlocks."
    } else {
        "🔓 $label: $lockedName is locked — finish its quest first (Unlock path below)."
    }
}

data class OverlayDrawerDimensions(
    val widthDp: Dp,
    val maxHeightDp: Dp,
    val isLandscape: Boolean,
    val useSideDetailPane: Boolean = widthDp >= 480.dp,
    val useTwoColumnCards: Boolean = widthDp >= 430.dp,
    val useFixedDefaultHeight: Boolean = isLandscape
)

internal fun computeOverlayDrawerDimensions(
    screenWidthDp: Int,
    screenHeightDp: Int
): OverlayDrawerDimensions {
    val safeW = screenWidthDp.coerceAtLeast(240)
    val safeH = screenHeightDp.coerceAtLeast(240)
    val isLandscape = safeW > safeH
    val widthDp = if (isLandscape) {
        // Default to 650dp in landscape, clamped safely inside usable screen width on compact displays
        DEFAULT_LANDSCAPE_OVERLAY_WIDTH_DP
            .coerceAtMost((safeW - 16).coerceAtLeast(280))
            .dp
    } else {
        // Keep landscape card proportions (width > height) even if opened before display finishes rotating
        (safeW - 16).coerceAtLeast(260).dp
    }
    val maxHeightDp = if (isLandscape) {
        // Default to 391dp in landscape, clamped safely inside usable screen height on compact displays
        DEFAULT_LANDSCAPE_OVERLAY_HEIGHT_DP
            .coerceAtMost((safeH - 16).coerceAtLeast(190))
            .dp
    } else {
        (widthDp.value * 0.78f)
            .roundToInt()
            .coerceIn(220, 320)
            .coerceAtMost((safeH - 48).coerceAtLeast(200))
            .dp
    }
    return OverlayDrawerDimensions(
        widthDp = widthDp,
        maxHeightDp = maxHeightDp,
        isLandscape = isLandscape,
        useSideDetailPane = widthDp >= 480.dp,
        useTwoColumnCards = widthDp >= 430.dp,
        useFixedDefaultHeight = isLandscape
    )
}

internal fun shouldResetOverlaySizeForOrientationChange(
    previousIsLandscape: Boolean?,
    currentIsLandscape: Boolean
): Boolean = previousIsLandscape != null && previousIsLandscape != currentIsLandscape

internal fun resolveEffectiveOverlayHeightDp(
    customHeightDp: Dp?,
    defaultDims: OverlayDrawerDimensions
): Dp? = customHeightDp ?: defaultDims.maxHeightDp.takeIf { defaultDims.useFixedDefaultHeight }

data class OverlaySizeBounds(
    val minWidthDp: Float,
    val minHeightDp: Float,
    val maxWidthDp: Float,
    val maxHeightDp: Float
)

internal fun resolveOverlaySizeBounds(
    screenWidthDp: Int,
    screenHeightDp: Int
): OverlaySizeBounds {
    val safeW = screenWidthDp.coerceAtLeast(240)
    val safeH = screenHeightDp.coerceAtLeast(240)
    val maxW = (safeW - 16).coerceAtLeast(240).toFloat()
    val maxH = (safeH - 16).coerceAtLeast(190).toFloat()
    val minW = 280f.coerceAtMost(maxW)
    val minH = 190f.coerceAtMost(maxH)
    return OverlaySizeBounds(
        minWidthDp = minW,
        minHeightDp = minH,
        maxWidthDp = maxW,
        maxHeightDp = maxH
    )
}

internal fun clampOverlayCustomSize(
    customWidthDp: Float?,
    customHeightDp: Float?,
    defaultDims: OverlayDrawerDimensions,
    bounds: OverlaySizeBounds
): Pair<Dp, Dp?> {
    val activeWidth = (customWidthDp ?: defaultDims.widthDp.value)
        .coerceIn(bounds.minWidthDp, bounds.maxWidthDp)
        .dp
    val activeHeight = customHeightDp?.coerceIn(bounds.minHeightDp, bounds.maxHeightDp)?.dp
    return activeWidth to activeHeight
}

internal fun computeLeftEdgeResizeResult(
    startOriginX: Int,
    startWidthDp: Float,
    deltaRawX: Float,
    density: Float,
    minLeftPx: Int,
    maxRightPx: Int,
    bounds: OverlaySizeBounds
): Pair<Float, Int> {
    val safeDensity = density.coerceAtLeast(1f)
    val fixedRightPx = (startOriginX + (startWidthDp * safeDensity).roundToInt()).coerceAtMost(maxRightPx)
    val desiredWidthDp = startWidthDp - (deltaRawX / safeDensity)
    val maxWidthFromRightPx = ((fixedRightPx - minLeftPx) / safeDensity).coerceAtLeast(bounds.minWidthDp)
    val clampedWidthDp = desiredWidthDp.coerceIn(bounds.minWidthDp, minOf(bounds.maxWidthDp, maxWidthFromRightPx))
    val newOriginX = (fixedRightPx - (clampedWidthDp * safeDensity).roundToInt()).coerceAtLeast(minLeftPx)
    return clampedWidthDp to newOriginX
}

internal fun toggleOverlayDisplayState(current: OverlayDisplayState): OverlayDisplayState =
    if (current == OverlayDisplayState.EXPANDED) {
        OverlayDisplayState.BUBBLE
    } else {
        OverlayDisplayState.EXPANDED
    }

internal fun clampBubbleWindowPosition(
    desiredX: Int,
    desiredY: Int,
    viewWidthPx: Int,
    viewHeightPx: Int,
    bounds: OverlayWindowBounds,
    marginPx: Int = 0
): Pair<Int, Int> {
    val safeW = viewWidthPx.coerceAtLeast(1)
    val safeH = viewHeightPx.coerceAtLeast(1)
    val safeMargin = marginPx.coerceAtLeast(0)
    val minX = bounds.safeLeftPx + safeMargin
    val maxX = (bounds.widthPx - bounds.safeRightPx - safeW - safeMargin).coerceAtLeast(minX)
    val minY = bounds.safeTopPx + safeMargin
    val maxY = (bounds.heightPx - bounds.safeBottomPx - safeH - safeMargin).coerceAtLeast(minY)
    return desiredX.coerceIn(minX, maxX) to desiredY.coerceIn(minY, maxY)
}

/** Window-local tap-region match: true when the point (localX,
 *  localY) — coordinates inside the bubble window, the same space
 *  the Compose controls report via positionInWindow() — falls inside
 *  the [l, t, r, b] region. Pure and JVM-testable. */
internal fun overlayPointInTapRegion(localX: Float, localY: Float, region: IntArray?): Boolean =
    region != null && region.size == 4 &&
        localX >= region[0] && localX < region[2] &&
        localY >= region[1] && localY < region[3]

/** First named window-local tap region containing the point, or
 *  null. Pure and JVM-testable. */
internal fun overlayNamedTapRegionAt(
    localX: Float,
    localY: Float,
    regions: List<Pair<String, IntArray>>
): String? = regions.firstOrNull { (_, r) -> overlayPointInTapRegion(localX, localY, r) }?.first

/**
 * Unified root touch state machine for the floating overlay bauble.
 * Handles touches starting from ANY point on the bauble (center, icon, badge, or edge),
 * cleanly separating taps (open/close drawer) from drags (reposition bauble anywhere).
 *
 * Coordinate spaces (dead-tap fix #2, Jordon 22 Dec 15:56 — the
 * "☰ Open overlay" pill rendered but taps on it did nothing):
 * drag maths uses RAW (screen) coordinates, which are unaffected by
 * the window moving mid-gesture. Tap-region routing uses LOCAL
 * coordinates (the event's position inside the bubble window) tested
 * against the bounds the Compose controls report via
 * positionInWindow() — the SAME space by construction. The previous
 * code instead added the window's LayoutParams x/y to the reported
 * bounds and compared against raw screen coordinates: two different
 * coordinate frames glued together by hand, so any divergence
 * between the LayoutParams bookkeeping and the window's real
 * on-screen origin (system-bar inset frame, cutout mode, system
 * repositioning) displaced every tap region from the control it
 * belonged to and taps fell through to the plain bubble tap — with
 * no peek comp that resolves to NONE, i.e. a visibly dead overlay.
 */
internal class OverlayBaubleGestureController(
    private val touchSlopPx: Int,
    private val marginPx: Int,
    private val currentOriginProvider: () -> Pair<Int, Int>,
    private val viewSizeProvider: () -> Pair<Int, Int>,
    private val boundsProvider: () -> OverlayWindowBounds,
    private val onPressedChanged: (Boolean) -> Unit,
    private val onDraggingChanged: (Boolean) -> Unit,
    private val onPositionUpdated: (Int, Int) -> Unit,
    private val onTap: () -> Unit,
    private val secondaryTapRegionProvider: () -> IntArray? = { null },
    private val onSecondaryTap: () -> Unit = {},
    private val extraTapRegionsProvider: () -> List<Pair<String, IntArray>> = { emptyList() },
    private val onExtraTapRegion: (String) -> Unit = {},
    private val isOverCloseZoneProvider: (Int, Int, Int, Int, OverlayWindowBounds) -> Boolean = { _, _, _, _, _ -> false },
    private val onCloseZoneHoverChanged: (Boolean) -> Unit = {},
    private val onDropInCloseZone: () -> Unit = {},
    // Peek body scroll (v1.0.273): the expanded peek card is
    // height-capped and its body scrolls under the pinned header.
    // Children never see touches in this window, so Compose cannot
    // scroll the body itself — a drag that STARTS inside the
    // scroll viewport while content is left to scroll becomes a
    // body scroll here instead of a window drag. Candidacy is
    // latched at ACTION_DOWN from the DOWN point (window-local,
    // the same space the viewport reports its bounds in), so a
    // gesture can never switch modes mid-flight.
    private val scrollRegionProvider: () -> IntArray? = { null },
    private val scrollMaxOffsetProvider: () -> Int = { 0 },
    private val onScrollBy: (Int) -> Unit = {}
) {
    private var startX = 0
    private var startY = 0
    private var initialRawX = 0f
    private var initialRawY = 0f
    private var moved = false
    private var tracking = false
    private var overCloseZone = false
    // Peek body scroll state (v1.0.273): latched at ACTION_DOWN,
    // fed per-MOVE finger deltas while the gesture scrolls.
    private var scrollGesture = false
    private var lastRawY = 0f
    // Window bounds are resolved once per gesture (at ACTION_DOWN)
    // instead of on every event: resolving them queries the window
    // metrics/insets over IPC, and doing that per MOVE event can
    // stall the drag on a loaded device (part of the "locks for a
    // second, then moves" drag feel, Jordon 22 Dec 15:58). Bounds
    // cannot meaningfully change mid-gesture.
    private var gestureBounds: OverlayWindowBounds? = null

    fun onTouchEvent(
        actionMasked: Int,
        rawX: Float,
        rawY: Float,
        localX: Float,
        localY: Float
    ): Boolean {
        val (viewW, viewH) = viewSizeProvider()
        val bounds = if (actionMasked == MotionEvent.ACTION_DOWN) {
            boundsProvider().also { gestureBounds = it }
        } else {
            gestureBounds ?: boundsProvider()
        }

        return when (actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val (originX, originY) = currentOriginProvider()
                startX = originX
                startY = originY
                initialRawX = rawX
                initialRawY = rawY
                moved = false
                tracking = true
                overCloseZone = false
                // Peek body scroll candidacy (v1.0.273), latched
                // from the DOWN point: inside the card's scroll
                // viewport AND content left to scroll. Otherwise
                // the gesture belongs to the window, as before.
                lastRawY = rawY
                scrollGesture = scrollRegionProvider()?.let { region ->
                    scrollMaxOffsetProvider() > 0 &&
                        overlayPointInTapRegion(localX, localY, region)
                } ?: false
                onPressedChanged(true)
                onDraggingChanged(false)
                onCloseZoneHoverChanged(false)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                if (scrollGesture) {
                    // Body scroll: the finger's per-event delta
                    // feeds the peek scroll; the window does NOT
                    // move, the close zone never arms, and the
                    // release below is consumed (no tap). The
                    // drag state callbacks stay untouched so the
                    // card never flickers or hides mid-scroll.
                    val stepDy = (rawY - lastRawY).roundToInt()
                    lastRawY = rawY
                    if (abs(rawX - initialRawX) > touchSlopPx ||
                        abs(rawY - initialRawY) > touchSlopPx
                    ) {
                        moved = true
                    }
                    if (moved && stepDy != 0) onScrollBy(stepDy)
                    return true
                }
                val dx = (rawX - initialRawX).roundToInt()
                val dy = (rawY - initialRawY).roundToInt()
                if (moved || abs(dx) > touchSlopPx || abs(dy) > touchSlopPx) {
                    moved = true
                    onDraggingChanged(true)
                    val (clampedX, clampedY) = clampBubbleWindowPosition(
                        desiredX = startX + dx,
                        desiredY = startY + dy,
                        viewWidthPx = viewW,
                        viewHeightPx = viewH,
                        bounds = bounds,
                        marginPx = marginPx
                    )
                    onPositionUpdated(clampedX, clampedY)
                    val nowOverCloseZone = isOverCloseZoneProvider(clampedX, clampedY, viewW, viewH, bounds)
                    if (nowOverCloseZone != overCloseZone) {
                        overCloseZone = nowOverCloseZone
                        onCloseZoneHoverChanged(nowOverCloseZone)
                    }
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                if (!tracking) return false
                tracking = false
                val droppedInCloseZone = moved && overCloseZone
                overCloseZone = false
                onCloseZoneHoverChanged(false)
                onPressedChanged(false)
                onDraggingChanged(false)
                if (scrollGesture && moved) {
                    // A body scroll ends here (v1.0.273): no tap,
                    // no close-zone drop, no position change.
                    scrollGesture = false
                    moved = false
                    gestureBounds = null
                    return true
                }
                // An unmoved press inside the scroll viewport was
                // never a scroll: it falls through to the tap
                // routing below with the flag cleared.
                scrollGesture = false
                if (droppedInCloseZone) {
                    moved = false
                    gestureBounds = null
                    onDropInCloseZone()
                    return true
                }
                if (moved) {
                    val (curX, curY) = currentOriginProvider()
                    val (clampedX, clampedY) = clampBubbleWindowPosition(
                        desiredX = curX,
                        desiredY = curY,
                        viewWidthPx = viewW,
                        viewHeightPx = viewH,
                        bounds = bounds,
                        marginPx = marginPx
                    )
                    onPositionUpdated(clampedX, clampedY)
                } else {
                    // A tap inside the secondary region (the peek
                    // card's minimise control) is a secondary tap,
                    // not a bubble tap — children never see touches,
                    // so the region is checked here. The check uses
                    // LOCAL (in-window) coordinates against the
                    // bounds the controls report via
                    // positionInWindow(): the same coordinate space
                    // by construction, so the tested region always
                    // sits exactly on the drawn control (dead-tap
                    // fix #2 — see the class doc). Named extra
                    // regions (the peek card's explicit expand
                    // control and its locked-unit rows) win over
                    // the secondary region and the plain tap.
                    val extraRegionId = overlayNamedTapRegionAt(
                        localX,
                        localY,
                        extraTapRegionsProvider()
                    )
                    val region = secondaryTapRegionProvider()
                    if (extraRegionId != null) {
                        onExtraTapRegion(extraRegionId)
                    } else if (overlayPointInTapRegion(localX, localY, region)) {
                        onSecondaryTap()
                    } else {
                        onTap()
                    }
                }
                moved = false
                gestureBounds = null
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (!tracking) return false
                tracking = false
                gestureBounds = null
                scrollGesture = false
                overCloseZone = false
                onCloseZoneHoverChanged(false)
                onPressedChanged(false)
                onDraggingChanged(false)
                if (moved) {
                    val (curX, curY) = currentOriginProvider()
                    val (clampedX, clampedY) = clampBubbleWindowPosition(
                        desiredX = curX,
                        desiredY = curY,
                        viewWidthPx = viewW,
                        viewHeightPx = viewH,
                        bounds = bounds,
                        marginPx = marginPx
                    )
                    onPositionUpdated(clampedX, clampedY)
                }
                moved = false
                true
            }
            else -> false
        }
    }
}

class OverlayService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private lateinit var windowManager: WindowManager
    private var displayManager: DisplayManager? = null
    private lateinit var prefsStore: LocalPreferencesStore
    private lateinit var metaRepository: MetaRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var drawerView: ComposeView? = null
    private lateinit var drawerLayoutParams: WindowManager.LayoutParams
    private var closeTargetView: ComposeView? = null
    private lateinit var closeTargetLayoutParams: WindowManager.LayoutParams
    private var bubbleView: View? = null
    private var bubbleComposeContentView: ComposeView? = null
    private lateinit var bubbleLayoutParams: WindowManager.LayoutParams

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    private val displayState = mutableStateOf(OverlayDisplayState.BUBBLE)
    // True only while the full Live Match panel is on screen because
    // HE opened it from the app's Overlay button (v1.0.270, Jordon
    // 23 Dec 2026 10:40). Session-only and in-memory like the pin:
    // set by openPanelFromAppButton, cleared the moment the panel
    // closes (transitionDisplayState) or the service dies. While it
    // is set the pin gate leaves the open panel alone — the gate
    // governs the bubble window, not a panel he asked for.
    private val panelOpenedByUserState = mutableStateOf(false)
    // True from the moment HE starts the overlay from the app until
    // the service dies (v1.0.271, Jordon 23 Dec 2026 11:03 — the
    // bauble flow). Session-only and in-memory like the pin: set
    // only by an explicit start intent in onStartCommand (a sticky
    // restart delivers a null intent and never sets it, so a
    // system-restarted service with no pin still starts hidden,
    // exactly as v1.0.269 requires). While it is set the pin gate
    // keeps the bauble on screen — the bauble is the control surface
    // for the whole overlay, and no favourites/cache/network gate
    // sync may strand it.
    private val overlayOpenedByUserState = mutableStateOf(false)
    // The session pin, mirrored into a Compose snapshot state
    // (v1.0.272 — Jordon 23 Dec 2026 11:29, phone test of v1.0.271:
    // "what i pin does not show when bauble is collapsed"). The pin
    // itself lives in OverlayPinSession, a StateFlow — and a plain
    // `.value` read of a StateFlow inside a composition is INVISIBLE
    // to Compose: nothing recomposes when the pin changes. The pin
    // gate only ever toggled the bubble window's visibility, which
    // in the bauble flow is already VISIBLE, so a pin set from the
    // app while the bauble sat collapsed changed no observed state
    // at all: the bubble content kept rendering the peekComp it had
    // captured at its last composition (null) and the collapsed
    // bauble stayed bare forever. The collector in
    // observeCacheAndFavorites mirrors every pin change into this
    // state, and currentPinnedPeekComp reads THIS — so a pin or
    // unpin recomposes the bubble and drawer content the moment it
    // lands, in every overlay state. OverlayPinSession stays the
    // single writer-facing holder (the app's Pin to Overlay writes
    // it; this service only mirrors it).
    private val sessionPinnedCompIdState = mutableStateOf<String?>(null)
    private val dockEdgeState = mutableStateOf(OverlayDockEdge.LEFT)
    private val isDraggingState = mutableStateOf(false)
    private val isOverCloseZoneState = mutableStateOf(false)
    private val closeTargetBottomInsetDpState = mutableStateOf(0.dp)
    private val isBaublePressedState = mutableStateOf(false)
    private val overlayOpacityState = mutableFloatStateOf(DEFAULT_OVERLAY_OPACITY)
    private val ghostModeState = mutableStateOf(false)
    private val autoHideState = mutableStateOf(false)
    private var autoHideJob: Job? = null
    private val peekMinimisedState = mutableStateOf(false)
    // Minimise control bounds inside the bubble window ([l,t,r,b] px),
    // reported by the peek card; converted to screen coords at tap time.
    private var peekMinimiseBoundsInWindowPx: IntArray? = null
    // Peek card's explicit expand control bounds (same reporting
    // pattern as the minimise control). This is the ONLY tap region
    // that may open the full drawer.
    private var peekExpandBoundsInWindowPx: IntArray? = null
    // Saved-comps cycle chip bounds (competitor item 12), same
    // reporting pattern; the cycled comp id is persisted in prefs.
    private var peekCycleBoundsInWindowPx: IntArray? = null
    // Minimised pill bounds (bauble flow, v1.0.271), same reporting
    // pattern: a tap on the pill itself re-expands the peek card
    // (the "expand_peek" region), while a tap on the bauble belongs
    // to the panel cycle alone.
    private var peekPillBoundsInWindowPx: IntArray? = null
    private val peekCycleCompIdState = mutableStateOf<String?>(null)
    // Dynamic peek (Jordon 22 Dec 2026 16:37): prev-stepper bounds
    // (same reporting pattern as the next/cycle chip), the browse
    // pick (in-memory only — the persisted cycle pick above belongs
    // to the locked favourites cycle), the slide direction for the
    // card transition, and the auto-cycle bookkeeping. Timestamps
    // use elapsedRealtime so wall-clock changes can't skew them.
    private var peekPrevBoundsInWindowPx: IntArray? = null
    private val peekBrowseCompIdState = mutableStateOf<String?>(null)
    private val peekTransitionDirectionState = mutableIntStateOf(1)
    private var peekAutoCycleJob: Job? = null
    private var lastPeekInteractionMs = 0L
    private var lastPeekAutoAdvanceMs = 0L
    // Peek card locked-unit row bounds, keyed by champion name; a tap
    // opens that unit's unlock quest popover inside the overlay.
    private val peekLockedBoundsInWindowPx = mutableMapOf<String, IntArray>()
    // Unlock quest popover shown inside the bubble window (peek card),
    // by champion name; null when closed.
    private val peekQuestUnitState = mutableStateOf<String?>(null)
    // Peek card body scroll (v1.0.273): the expanded card is
    // height-capped and its body scrolls under the pinned header.
    // The offset lives here (px, Compose snapshot state) because
    // the root gesture controller — not Compose — owns this
    // window's touches and drives the scroll. The viewport bounds
    // and the scrollable range are reported by the card in the
    // same window-local pattern as every other peek control.
    private val peekScrollOffsetPxState = mutableIntStateOf(0)
    private var peekScrollRegionInWindowPx: IntArray? = null
    private var peekScrollMaxOffsetPx = 0
    private val customWidthDpState = mutableStateOf<Float?>(null)
    private val customHeightDpState = mutableStateOf<Float?>(null)
    private var savedExpandedOriginPx: Pair<Int, Int>? = null
    // Audit #22 (27 Dec 2026): the bauble position persists on this
    // device (SharedPreferences) so it survives the overlay service
    // being stopped or killed — before, it lived only in this field
    // and reset to the default spot on every relaunch. Geometry only:
    // the session-only rule governs the pinned comp, not where the
    // bauble sits. Every assignment is clamped on screen at layout
    // time, so a stale position from another display can't strand it.
    private val bubbleGeomPrefs = "tf_overlay_geom"
    private val bubbleGeomX = "bubble_x"
    private val bubbleGeomY = "bubble_y"
    private var savedBubblePosPx: Pair<Int, Int>? = null
        set(value) {
            field = value
            if (value != null) {
                runCatching {
                    getSharedPreferences(bubbleGeomPrefs, MODE_PRIVATE).edit()
                        .putInt(bubbleGeomX, value.first)
                        .putInt(bubbleGeomY, value.second)
                        .apply()
                }
            }
        }

    private fun loadPersistedBubblePos(): Pair<Int, Int>? = runCatching {
        val prefs = getSharedPreferences(bubbleGeomPrefs, MODE_PRIVATE)
        if (prefs.contains(bubbleGeomX) && prefs.contains(bubbleGeomY)) {
            prefs.getInt(bubbleGeomX, 0) to prefs.getInt(bubbleGeomY, 0)
        } else {
            null
        }
    }.getOrNull()
    private var lastKnownIsLandscape: Boolean? = null
    private val configurationVersion = mutableIntStateOf(0)
    private val allCompsState = mutableStateOf<List<MetaComp>>(emptyList())
    private val allChampionsState = mutableStateOf<List<ChampionTierEntry>>(emptyList())
    private val allItemsState = mutableStateOf<List<ItemTierEntry>>(emptyList())
    private val favoriteDocsState = mutableStateOf<List<FavoriteCompDoc>>(emptyList())
    private val sessionState = OverlaySessionState()
    private val copiedCompIdState = mutableStateOf<String?>(null)
    private val copyBannerMessageState = mutableStateOf<String?>(null)
    private val copyBannerIsErrorState = mutableStateOf(false)
    private var isSearchInputFocused = false
    private var copyFeedbackClearJob: Job? = null
    private var closeTargetHideJob: Job? = null
    private var favoritesObserverJob: Job? = null
    private var activeOverlaySyncJob: Job? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            configurationVersion.intValue += 1
            clampOverlayPositionForCurrentBounds()
        }
    }

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        prefsStore = LocalPreferencesStore(this)
        overlayOpacityState.floatValue = prefsStore.readOverlayOpacity()
        autoHideState.value = prefsStore.readOverlayAutoHide()
        peekMinimisedState.value = prefsStore.readOverlayPeekMinimised()
        peekCycleCompIdState.value = prefsStore.readOverlayPeekCycleCompId()
        // Ghost never restarts click-through: it is session-only by design.
        ghostModeState.value = false
        metaRepository = MetaRepository(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        displayManager = (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.also { dm ->
            dm.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        }

        reloadCompsFromCache()
        observeCacheAndFavorites()
        startOverlayAutoSyncLoop()
        // Pin gate (Jordon 22 Dec 2026 20:00): the v1.0.265 dynamic
        // peek auto-cycle is GONE — the peek only ever shows the comp
        // he pinned, so there is nothing to cycle and the ticker is
        // never started. The interaction clock still starts at "long
        // ago" so a fresh pin is never treated as just-touched.
        lastPeekInteractionMs = 0L
        warmTeamPlannerMappings()

        TftNotificationHelper.ensureChannels(this)
        startCompliantForeground()
        attachOverlayView()
        OverlayController.setRunning(true)
    }

    private fun warmTeamPlannerMappings() {
        serviceScope.launch {
            runCatching {
                val liveSet = allCompsState.value
                    .firstOrNull { it.environment == TftEnvironment.LIVE }
                    ?.let { TftTeamPlannerCodeEncoder.extractTargetSetNumber(it) }
                    ?: 19
                val pbeSet = allCompsState.value
                    .firstOrNull { it.environment == TftEnvironment.PBE }
                    ?.let { TftTeamPlannerCodeEncoder.extractTargetSetNumber(it) }
                    ?: 19
                TftTeamPlannerCodeEncoder.ensureMappingLoaded(
                    context = applicationContext,
                    environment = TftEnvironment.LIVE,
                    requiredSetNumber = liveSet
                )
                TftTeamPlannerCodeEncoder.ensureMappingLoaded(
                    context = applicationContext,
                    environment = TftEnvironment.PBE,
                    requiredSetNumber = pbeSet
                )
            }
        }
    }

    private fun copyCompTeamCode(comp: MetaComp) {
        copyFeedbackClearJob?.cancel()
        copyBannerIsErrorState.value = false
        copyBannerMessageState.value = "Syncing ${comp.environment.label} Team Planner code for ${comp.title}…"
        serviceScope.launch {
            val result = TftTeamPlannerCodeEncoder.resolveTeamCode(applicationContext, comp)
            if (result.isSuccess) {
                val copiedOk = withContext(Dispatchers.Main.immediate) {
                    runCatching {
                        val clipboard = applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            ?: return@runCatching false
                        clipboard.setPrimaryClip(ClipData.newPlainText("TFT Team Planner Code", result.code))
                        true
                    }.getOrDefault(false)
                }
                if (copiedOk) {
                    copiedCompIdState.value = comp.id
                    copyBannerIsErrorState.value = false
                    val skippedSuffix = if (result.skippedUnits.isNotEmpty()) {
                        " • Skipped: ${result.skippedUnits.joinToString(", ")}"
                    } else {
                        ""
                    }
                    copyBannerMessageState.value =
                        "Copied ${comp.environment.label} (${result.setKey}) code (${result.matchedChampions.size} units$skippedSuffix) • Paste in TFT"
                } else {
                    copiedCompIdState.value = null
                    copyBannerIsErrorState.value = true
                    copyBannerMessageState.value =
                        "Could not access clipboard for ${comp.environment.label} code"
                }
            } else {
                copiedCompIdState.value = null
                copyBannerIsErrorState.value = true
                copyBannerMessageState.value =
                    result.errorMessage ?: "Could not load Riot ${result.setKey} IDs — check connection"
            }
            copyFeedbackClearJob?.cancel()
            copyFeedbackClearJob = serviceScope.launch {
                delay(if (copyBannerIsErrorState.value) 6000L else 3000L)
                copiedCompIdState.value = null
                copyBannerMessageState.value = null
                copyBannerIsErrorState.value = false
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_OVERLAY) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Any explicit start intent is HIM asking for the overlay
        // (the app's Overlay button, in either of its forms). A
        // sticky restart delivers a null intent instead — that must
        // never mark the overlay user-opened, or a system-restarted
        // service would float a bauble he never asked for (the
        // v1.0.269 fresh-start rule).
        if (intent != null) {
            overlayOpenedByUserState.value = true
        }
        reloadCompsFromCache()
        when (intent?.action) {
            ACTION_OPEN_PANEL -> openPanelFromAppButton()
            ACTION_SHOW_BAUBLE -> showBaubleFromAppButton()
            else -> if (intent != null) syncOverlayPinGate()
        }
        return START_STICKY
    }

    /** The app Overlay button (v1.0.271, Jordon 23 Dec 2026 11:03:
     *  "It should load a bauble initially then when i click it that
     *  menu open"): show the BAUBLE — the small floating handle —
     *  and nothing else. No panel, no card: the bauble is what he
     *  taps to open the panel and drags to move it, and the pin
     *  gate keeps it standing for the service's whole life now that
     *  he has opened the overlay himself (see resolvePinGateAction,
     *  SHOW_BAUBLE). Ghost mode is dropped first: a bauble he just
     *  asked for must be tappable, not click-through. */
    private fun showBaubleFromAppButton() {
        overlayOpenedByUserState.value = true
        if (ghostModeState.value) setGhostMode(false)
        notePeekInteraction()
        syncOverlayPinGate()
    }

    /** The app Overlay button (v1.0.270, Jordon 23 Dec 2026 10:40:
     *  "I want the overlay to open as soon as i click the button as
     *  right now it only opens when i have a army pinned"): raise the
     *  full Live Match panel NOW, pinned or not, so he can browse,
     *  pick and pin from it — exactly the panel his screenshot shows.
     *  The panelOpenedByUser flag is what tells the pin gate to leave
     *  this panel standing (see resolvePinGateAction); it clears the
     *  moment the panel closes, so nothing about the gate's
     *  hidden-until-pinned rule changes for the bubble window. Ghost
     *  mode is dropped first: a panel he just asked to browse must be
     *  touchable, not click-through. */
    private fun openPanelFromAppButton() {
        overlayOpenedByUserState.value = true
        panelOpenedByUserState.value = true
        if (ghostModeState.value) setGhostMode(false)
        notePeekInteraction()
        if (displayState.value != OverlayDisplayState.EXPANDED) {
            transitionDisplayState(OverlayDisplayState.EXPANDED)
        } else {
            syncDrawerWindowState(isOpen = true)
        }
        scheduleAutoHide()
    }

    private fun reloadCompsFromCache() {
        serviceScope.launch {
            val bundle = metaRepository.loadOfflineBundleAsync()
            allCompsState.value = TftNinjaCompsScraper.sortCompsTierSDown(bundle.liveComps) +
                TftNinjaCompsScraper.sortCompsTierSDown(bundle.pbeComps)
            allChampionsState.value = bundle.liveChampions + bundle.pbeChampions
            allItemsState.value = bundle.liveItems + bundle.pbeItems
            syncOverlayPinGate()
        }
    }

    private fun startOverlayAutoSyncLoop() {
        serviceScope.launch {
            val cachedAt = metaRepository.peekOfflineBundle().cachedAtMillis
            if (System.currentTimeMillis() - cachedAt >= ACTIVE_OVERLAY_SYNC_INTERVAL_MS * 2) {
                syncOverlayMetaFromNetwork(forceReplaceComps = true)
            }
            while (isActive) {
                delay(ACTIVE_OVERLAY_SYNC_INTERVAL_MS)
                syncOverlayMetaFromNetwork(forceReplaceComps = true)
            }
        }
    }

    private fun syncOverlayMetaFromNetwork(forceReplaceComps: Boolean = false) {
        if (activeOverlaySyncJob?.isActive == true) return
        activeOverlaySyncJob = serviceScope.launch {
            val sync = metaRepository.refreshAndPersistMeta(forceReplaceComps = forceReplaceComps)
            val bundle = metaRepository.loadOfflineBundleAsync()
            allCompsState.value = TftNinjaCompsScraper.sortCompsTierSDown(bundle.liveComps) +
                TftNinjaCompsScraper.sortCompsTierSDown(bundle.pbeComps)
            allChampionsState.value = bundle.liveChampions + bundle.pbeChampions
            allItemsState.value = bundle.liveItems + bundle.pbeItems
            syncOverlayPinGate()
            if (sync.syncedFromNetwork && (
                sync.newLivePatchDetected ||
                    sync.newPbePatchDetected ||
                    sync.compsUpdatedDetected ||
                    sync.newlyAddedComps.isNotEmpty() ||
                    sync.catalogAssetsUpdated
                )
            ) {
                MetaPrefetchScheduler.enqueuePrefetch(
                    context = applicationContext,
                    scope = if (sync.newLivePatchDetected || sync.newPbePatchDetected) PrefetchScope.ALL else PrefetchScope.DELTA_SYNC,
                    refreshSnapshot = false,
                    replaceExisting = true
                )
            }
            MetaUpdateNotifier.dispatchNotifications(
                context = applicationContext,
                syncResult = sync,
                bundle = bundle
            )
        }
    }

    private fun observeCacheAndFavorites() {
        serviceScope.launch {
            MetaCacheUpdates.lastCacheWriteMillis.collectLatest {
                reloadCompsFromCache()
            }
        }

        favoritesObserverJob?.cancel()
        favoritesObserverJob = serviceScope.launch {
            // Favourites are local-only (no accounts): the overlay reads
            // the same on-device favourites the main app writes.
            prefsStore.localFavoritesFlow.collectLatest { docs ->
                favoriteDocsState.value = docs
                prefsStore.publishOverlayPinnedComps(docs)
                syncOverlayPinGate()
            }
        }

        // Session pin (Jordon 23 Dec 2026 00:54): the gate follows
        // the in-memory session pin, so an explicit Pin to Overlay
        // tap in the app raises the overlay and an unpin drops it
        // completely — and because the holder is never persisted, a
        // fresh process start emits null first and the overlay
        // starts (and stays) hidden until he pins again.
        // v1.0.272: the pin is ALSO mirrored into
        // sessionPinnedCompIdState (a Compose snapshot state) before
        // the gate sync — the gate alone could not surface a pin on
        // an already-visible bubble window, because the composition
        // cannot observe the StateFlow the pin lives in (see the
        // state declaration). The mirror is what makes the pinned
        // peek actually DRAW the moment the pin lands.
        serviceScope.launch {
            OverlayPinSession.pinnedCompId.collectLatest { pinnedId ->
                sessionPinnedCompIdState.value = pinnedId
                syncOverlayPinGate()
            }
        }
    }

    private fun toggleFavoriteInOverlay(comp: MetaComp) {
        val currentFavs = favoriteDocsState.value
        val isFav = currentFavs.any { it.compId == comp.id || it.id == comp.id }
        serviceScope.launch {
            if (isFav) {
                prefsStore.removeLocalFavorite(comp.id)
                // Removing the pinned comp's favourite unpins it for
                // good (session-pin fix, Jordon 23 Dec 2026 00:54):
                // the card goes away and nothing brings it back.
                OverlayPinSession.unpin(comp.id)
            } else {
                // Saving from the drawer is a SAVE, never a pin
                // (session-pin fix, Jordon 23 Dec 2026 00:54: "auto
                // pinning a army"): it used to write
                // pinnedToOverlay = true, so browsing/saving an army
                // in the drawer silently pinned it to the overlay.
                // Pinning is the explicit Pin to Overlay action
                // only — the app's button, or the panel's pin
                // toggle since v1.0.272 — never a save.
                prefsStore.saveLocalFavorite(
                    FavoriteCompDoc(
                        id = comp.id,
                        userId = "local",
                        compId = comp.id,
                        environment = comp.environment.name,
                        title = comp.title,
                        tier = comp.tier.name,
                        playstyle = comp.playstyle,
                        carryName = comp.carryName,
                        coreUnits = comp.coreUnits,
                        hexPositions = comp.hexPlacements.map { it.encode() },
                        pinnedToOverlay = false,
                        notes = comp.notes.takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }

    /** The panel's explicit Pin to Overlay toggle (v1.0.272 —
     *  Jordon 23 Dec 2026 11:29: "what i pin does not show when
     *  bauble is collapsed"). The panel is where he browses and
     *  picks during a match, so it needs the same explicit pin the
     *  app has — until now it had none, and neither selecting a
     *  comp nor starring it could ever set the session pin. This
     *  writes the SAME session pin the app's Pin to Overlay writes
     *  (OverlayPinSession, via resolveSessionPinToggle) and mirrors
     *  the SAME stored-flag bookkeeping MainViewModel.toggleOverlayPin
     *  does: pinning a comp that is not a favourite yet saves it as
     *  one in the same step; unpinning clears the stored flag. The
     *  pin stays session-only — the stored flag is the app UI's
     *  button state, never a source the overlay obeys. */
    private fun toggleSessionPinFromPanel(comp: MetaComp) {
        if (resolveSessionPinToggle(OverlayPinSession.pinnedCompId.value, comp.id)) {
            OverlayPinSession.pin(comp.id)
            serviceScope.launch {
                val existing = favoriteDocsState.value.firstOrNull {
                    it.compId == comp.id || it.id == comp.id
                }
                if (existing == null) {
                    prefsStore.saveLocalFavorite(
                        FavoriteCompDoc(
                            id = comp.id,
                            userId = "local",
                            compId = comp.id,
                            environment = comp.environment.name,
                            title = comp.title,
                            tier = comp.tier.name,
                            playstyle = comp.playstyle,
                            carryName = comp.carryName,
                            coreUnits = comp.coreUnits,
                            hexPositions = comp.hexPlacements.map { it.encode() },
                            pinnedToOverlay = true,
                            notes = comp.notes.takeIf { it.isNotBlank() }
                        )
                    )
                } else {
                    prefsStore.setLocalFavoritePinned(comp.id, true)
                }
            }
        } else {
            OverlayPinSession.unpin(comp.id)
            serviceScope.launch {
                prefsStore.setLocalFavoritePinned(comp.id, false)
            }
        }
    }

    private fun startCompliantForeground() {
        val openAppIntent = PendingIntent.getActivity(
            this,
            3001,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            3002,
            Intent(this, OverlayService::class.java).apply { action = ACTION_STOP_OVERLAY },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, TftNotificationHelper.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Live Match Overlay Active")
            .setContentText("Tap the floating bauble to open the comp panel, tap it again to collapse it; in game it shows only the comp you pin.")
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.overlay_action_stop), stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun currentWindowBounds(): OverlayWindowBounds =
        resolveOverlayWindowBounds(windowManager = windowManager, resources = resources)

    private fun dpToPx(dp: Int): Int = (dp * currentWindowBounds().density).roundToInt()

    private fun currentSizeBounds(bounds: OverlayWindowBounds = currentWindowBounds()): OverlaySizeBounds {
        val widthDp = (bounds.usableWidthPx / bounds.density).roundToInt()
        val heightDp = (bounds.usableHeightPx / bounds.density).roundToInt()
        return resolveOverlaySizeBounds(screenWidthDp = widthDp, screenHeightDp = heightDp)
    }

    private fun currentDrawerDimensions(bounds: OverlayWindowBounds = currentWindowBounds()): OverlayDrawerDimensions {
        val widthDp = (bounds.usableWidthPx / bounds.density).roundToInt()
        val heightDp = (bounds.usableHeightPx / bounds.density).roundToInt()
        return computeOverlayDrawerDimensions(screenWidthDp = widthDp, screenHeightDp = heightDp)
    }

    private fun syncOrientationTransition(bounds: OverlayWindowBounds) {
        val currentIsLandscape = bounds.usableWidthPx > bounds.usableHeightPx
        if (shouldResetOverlaySizeForOrientationChange(lastKnownIsLandscape, currentIsLandscape)) {
            customWidthDpState.value = null
            customHeightDpState.value = null
            savedExpandedOriginPx = null
        }
        lastKnownIsLandscape = currentIsLandscape
    }

    private fun activeExpandedHeightDpValue(bounds: OverlayWindowBounds = currentWindowBounds()): Float {
        customHeightDpState.value?.let { return it }
        val defaultDims = currentDrawerDimensions(bounds)
        if (defaultDims.useFixedDefaultHeight) {
            return defaultDims.maxHeightDp.value
        }
        val measuredPx = drawerView?.height?.takeIf { it > 0 }
        if (measuredPx != null) {
            val sizeBounds = currentSizeBounds(bounds)
            return (measuredPx / bounds.density).coerceIn(sizeBounds.minHeightDp, sizeBounds.maxHeightDp)
        }
        return defaultDims.maxHeightDp.value
    }

    private fun applyExpandedBoundsToWindow(
        widthDp: Float?,
        heightDp: Float?,
        targetX: Int? = null,
        targetY: Int? = null
    ) {
        if (!::drawerLayoutParams.isInitialized) return
        val bounds = currentWindowBounds()
        val sizeBounds = currentSizeBounds(bounds)
        val defaultDims = currentDrawerDimensions(bounds)
        val (clampedW, clampedH) = clampOverlayCustomSize(widthDp, heightDp, defaultDims, sizeBounds)
        val effectiveFixedH = resolveEffectiveOverlayHeightDp(clampedH, defaultDims)

        customWidthDpState.value = widthDp?.let { clampedW.value }
        customHeightDpState.value = clampedH?.value

        val effectiveWpx = (clampedW.value * bounds.density).roundToInt()
        val effectiveHpx = ((effectiveFixedH?.value ?: defaultDims.maxHeightDp.value) * bounds.density).roundToInt()
        val minLeftX = bounds.safeLeftPx + dpToPx(8)
        val maxLeftX = (bounds.widthPx - bounds.safeRightPx - effectiveWpx - dpToPx(8)).coerceAtLeast(minLeftX)
        val minTopY = bounds.safeTopPx + dpToPx(8)
        val maxTopY = (bounds.heightPx - bounds.safeBottomPx - effectiveHpx - dpToPx(8)).coerceAtLeast(minTopY)

        drawerLayoutParams.gravity = Gravity.TOP or Gravity.START
        drawerLayoutParams.width = effectiveWpx
        drawerLayoutParams.height = if (effectiveFixedH != null) effectiveHpx else WindowManager.LayoutParams.WRAP_CONTENT
        val candidateX = targetX ?: savedExpandedOriginPx?.first ?: drawerLayoutParams.x
        val candidateY = targetY ?: savedExpandedOriginPx?.second ?: drawerLayoutParams.y
        val clampedX = candidateX.coerceIn(minLeftX, maxLeftX)
        val clampedY = candidateY.coerceIn(minTopY, maxTopY)
        drawerLayoutParams.x = clampedX
        drawerLayoutParams.y = clampedY
        if (savedExpandedOriginPx != null || targetX != null || targetY != null) {
            savedExpandedOriginPx = clampedX to clampedY
        }

        drawerView?.let { view ->
            if (view.isAttachedToWindow) {
                runCatching {
                    windowManager.updateViewLayout(view, drawerLayoutParams)
                    view.requestLayout()
                }
            }
        }
    }

    private fun extendExpandedToFullWidth() {
        if (!::drawerLayoutParams.isInitialized) return
        val bounds = currentWindowBounds()
        val sizeBounds = currentSizeBounds(bounds)
        val minLeftX = bounds.safeLeftPx + dpToPx(8)
        applyExpandedBoundsToWindow(
            widthDp = sizeBounds.maxWidthDp,
            heightDp = customHeightDpState.value,
            targetX = minLeftX,
            targetY = savedExpandedOriginPx?.second ?: drawerLayoutParams.y
        )
    }

    private fun resetExpandedSizeAndPosition() {
        customWidthDpState.value = null
        customHeightDpState.value = null
        savedExpandedOriginPx = null
        clampOverlayPositionForCurrentBounds()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configurationVersion.intValue += 1
        clampOverlayPositionForCurrentBounds()
    }

    private fun clampOverlayPositionForCurrentBounds() {
        val bounds = currentWindowBounds()
        syncOrientationTransition(bounds)
        val expandedMarginPx = dpToPx(8)
        val minY = bounds.safeTopPx + expandedMarginPx

        if (::drawerLayoutParams.isInitialized) {
            val defaultDims = currentDrawerDimensions(bounds)
            val sizeBounds = currentSizeBounds(bounds)
            val (activeW, activeH) = clampOverlayCustomSize(
                customWidthDpState.value,
                customHeightDpState.value,
                defaultDims,
                sizeBounds
            )
            val effectiveFixedH = resolveEffectiveOverlayHeightDp(activeH, defaultDims)
            if (customWidthDpState.value != null) customWidthDpState.value = activeW.value
            if (customHeightDpState.value != null) customHeightDpState.value = activeH?.value

            val effectiveWpx = (activeW.value * bounds.density).roundToInt()
            val effectiveHpx = ((effectiveFixedH?.value ?: defaultDims.maxHeightDp.value) * bounds.density).roundToInt()
            val minExpandedX = bounds.safeLeftPx + expandedMarginPx
            val maxExpandedX = (bounds.widthPx - bounds.safeRightPx - effectiveWpx - expandedMarginPx).coerceAtLeast(minExpandedX)
            val maxExpandedY = (bounds.heightPx - bounds.safeBottomPx - effectiveHpx - expandedMarginPx).coerceAtLeast(minY)
            val defaultExpandedX = if (defaultDims.isLandscape) (minExpandedX + maxExpandedX) / 2 else minExpandedX
            val defaultExpandedY = if (defaultDims.isLandscape) (minY + maxExpandedY) / 2 else (bounds.safeTopPx + dpToPx(72))

            drawerLayoutParams.screenOrientation = resolveOverlayWindowScreenOrientation(OverlayDisplayState.EXPANDED)
            drawerLayoutParams.gravity = Gravity.TOP or Gravity.START
            drawerLayoutParams.width = effectiveWpx
            drawerLayoutParams.height = if (effectiveFixedH != null) effectiveHpx else WindowManager.LayoutParams.WRAP_CONTENT
            val preferredX = savedExpandedOriginPx?.first ?: defaultExpandedX
            val preferredY = savedExpandedOriginPx?.second ?: defaultExpandedY
            drawerLayoutParams.x = preferredX.coerceIn(minExpandedX, maxExpandedX)
            drawerLayoutParams.y = preferredY.coerceIn(minY, maxExpandedY)
            DisplayRefreshRateHelper.applyToLayoutParams(this, drawerLayoutParams)

            drawerView?.let { view ->
                if (view.isAttachedToWindow) {
                    runCatching {
                        windowManager.updateViewLayout(view, drawerLayoutParams)
                        view.requestLayout()
                    }
                }
            }
        }

        if (::bubbleLayoutParams.isInitialized) {
            val viewW = bubbleView?.width?.takeIf { it > 0 } ?: dpToPx(OVERLAY_BAUBLE_TOUCH_TARGET_DP)
            val viewH = bubbleView?.height?.takeIf { it > 0 } ?: dpToPx(OVERLAY_BAUBLE_TOUCH_TARGET_DP)
            val targetX = savedBubblePosPx?.first ?: bubbleLayoutParams.x
            val targetY = savedBubblePosPx?.second ?: bubbleLayoutParams.y
            val (clampedX, clampedY) = clampBubbleWindowPosition(
                desiredX = targetX,
                desiredY = targetY,
                viewWidthPx = viewW,
                viewHeightPx = viewH,
                bounds = bounds,
                marginPx = dpToPx(6)
            )
            bubbleLayoutParams.screenOrientation = resolveOverlayWindowScreenOrientation(OverlayDisplayState.BUBBLE)
            bubbleLayoutParams.x = clampedX
            bubbleLayoutParams.y = clampedY
            DisplayRefreshRateHelper.applyToLayoutParams(this, bubbleLayoutParams)
            savedBubblePosPx = clampedX to clampedY

            bubbleView?.let { view ->
                if (view.isAttachedToWindow) {
                    runCatching {
                        windowManager.updateViewLayout(view, bubbleLayoutParams)
                        view.requestLayout()
                    }
                }
            }
        }

        syncCloseTargetWindowBounds(bounds)
    }

    private fun syncCloseTargetWindowBounds(bounds: OverlayWindowBounds = currentWindowBounds()) {
        val density = bounds.density.coerceAtLeast(1f)
        closeTargetBottomInsetDpState.value = (bounds.safeBottomPx / density).dp
        if (!::closeTargetLayoutParams.isInitialized) return
        val stripHeightPx = ((OVERLAY_CLOSE_STRIP_HEIGHT_DP * density).roundToInt() + bounds.safeBottomPx)
            .coerceAtMost(bounds.heightPx.coerceAtLeast(1))
            .coerceAtLeast(1)
        closeTargetLayoutParams.gravity = Gravity.TOP or Gravity.START
        closeTargetLayoutParams.x = bounds.safeLeftPx
        closeTargetLayoutParams.y = (bounds.heightPx - stripHeightPx).coerceAtLeast(0)
        closeTargetLayoutParams.width = bounds.usableWidthPx.coerceAtLeast(1)
        closeTargetLayoutParams.height = stripHeightPx
        closeTargetLayoutParams.screenOrientation = resolveOverlayWindowScreenOrientation(OverlayDisplayState.BUBBLE)
        DisplayRefreshRateHelper.applyToLayoutParams(this, closeTargetLayoutParams)
        closeTargetView?.let { view ->
            if (view.isAttachedToWindow) {
                runCatching {
                    windowManager.updateViewLayout(view, closeTargetLayoutParams)
                    view.requestLayout()
                }
            }
        }
    }

    private fun updateCloseTargetVisibility(dragging: Boolean) {
        if (dragging) {
            val needsShow = !isDraggingState.value || closeTargetView?.visibility != View.VISIBLE
            isDraggingState.value = true
            if (needsShow) {
                closeTargetHideJob?.cancel()
                // Drag-start lock fix (Jordon 22 Dec 15:58, "it
                // locks for a second then moves"): the close
                // target's bounds sync + first visible frame used
                // to run synchronously INSIDE the slop-crossing
                // MOVE event, stalling the bubble's own position
                // update behind another window's surface work.
                // Post it: the in-flight MOVE repositions the
                // bubble first, the close target appears a frame
                // later. The view also starts INVISIBLE (not GONE)
                // so its composition and surface already exist
                // before the first drag.
                closeTargetView?.post {
                    if (isDraggingState.value) {
                        syncCloseTargetWindowBounds()
                        closeTargetView?.visibility = View.VISIBLE
                    }
                }
            }
        } else {
            val wasDragging = isDraggingState.value
            isDraggingState.value = false
            if (wasDragging || closeTargetView?.visibility == View.VISIBLE) {
                closeTargetHideJob?.cancel()
                closeTargetHideJob = serviceScope.launch {
                    delay(180L)
                    if (!isDraggingState.value) {
                        closeTargetView?.visibility = View.INVISIBLE
                    }
                }
            }
        }
    }

    private fun syncDrawerWindowState(isOpen: Boolean) {
        if (!::drawerLayoutParams.isInitialized) return
        val bounds = currentWindowBounds()
        syncOrientationTransition(bounds)
        val expandedMarginPx = dpToPx(8)
        val minY = bounds.safeTopPx + expandedMarginPx
        val defaultDims = currentDrawerDimensions(bounds)
        val sizeBounds = currentSizeBounds(bounds)
        val (activeW, activeH) = clampOverlayCustomSize(
            customWidthDpState.value,
            customHeightDpState.value,
            defaultDims,
            sizeBounds
        )
        val effectiveFixedH = resolveEffectiveOverlayHeightDp(activeH, defaultDims)
        val effectiveWpx = (activeW.value * bounds.density).roundToInt()
        val effectiveHpx = ((effectiveFixedH?.value ?: defaultDims.maxHeightDp.value) * bounds.density).roundToInt()
        val minExpandedX = bounds.safeLeftPx + expandedMarginPx
        val maxExpandedX = (bounds.widthPx - bounds.safeRightPx - effectiveWpx - expandedMarginPx).coerceAtLeast(minExpandedX)
        val maxExpandedY = (bounds.heightPx - bounds.safeBottomPx - effectiveHpx - expandedMarginPx).coerceAtLeast(minY)
        val defaultExpandedX = if (defaultDims.isLandscape) (minExpandedX + maxExpandedX) / 2 else minExpandedX
        val defaultExpandedY = if (defaultDims.isLandscape) (minY + maxExpandedY) / 2 else (bounds.safeTopPx + dpToPx(72))

        drawerLayoutParams.screenOrientation = resolveOverlayWindowScreenOrientation(displayState.value)
        drawerLayoutParams.gravity = Gravity.TOP or Gravity.START
        drawerLayoutParams.width = effectiveWpx
        drawerLayoutParams.height = if (effectiveFixedH != null) effectiveHpx else WindowManager.LayoutParams.WRAP_CONTENT
        if (!isOpen) {
            isSearchInputFocused = false
        }
        drawerLayoutParams.flags = when {
            // Ghost: panel is click-through, taps reach the game underneath.
            !isOpen || ghostModeState.value ->
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            isSearchInputFocused -> WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            else -> WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        drawerLayoutParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN

        if (isOpen) {
            val preferredX = savedExpandedOriginPx?.first ?: defaultExpandedX
            val preferredY = savedExpandedOriginPx?.second ?: defaultExpandedY
            drawerLayoutParams.x = preferredX.coerceIn(minExpandedX, maxExpandedX)
            drawerLayoutParams.y = preferredY.coerceIn(minY, maxExpandedY)
        }

        drawerView?.let { view ->
            view.visibility = if (isOpen) View.VISIBLE else View.GONE
            if (view.isAttachedToWindow) {
                runCatching {
                    windowManager.updateViewLayout(view, drawerLayoutParams)
                    view.requestLayout()
                }
            }
        }
    }

    private fun setDrawerSearchFocusable(focusable: Boolean) {
        if (!::drawerLayoutParams.isInitialized) return
        val isOpen = displayState.value == OverlayDisplayState.EXPANDED
        val nextFocused = focusable && isOpen && !ghostModeState.value
        if (isSearchInputFocused == nextFocused) return
        isSearchInputFocused = nextFocused
        drawerLayoutParams.flags = when {
            !isOpen || ghostModeState.value ->
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            nextFocused -> WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            else -> WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        drawerLayoutParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        drawerView?.let { view ->
            if (view.isAttachedToWindow) {
                runCatching { windowManager.updateViewLayout(view, drawerLayoutParams) }
            }
        }
    }

    private fun transitionDisplayState(
        targetState: OverlayDisplayState,
        dockEdge: OverlayDockEdge = dockEdgeState.value
    ) {
        dockEdgeState.value = dockEdge
        displayState.value = targetState
        val isOpen = targetState == OverlayDisplayState.EXPANDED
        // The user-panel exemption lives only while the panel is
        // actually open: any close (his collapse tap, auto-hide,
        // the drawer's own controls) ends it, and the pin gate goes
        // back to hiding everything when nothing is pinned.
        if (!isOpen) panelOpenedByUserState.value = false
        OverlayController.setPanelOpen(isOpen)
        syncDrawerWindowState(isOpen)
    }

    /** Manual peek minimise/expand. Persisted immediately: a minimise
     *  survives stage changes, overlay restarts and app restarts, and
     *  nothing but his own tap on the minimised bubble/pill undoes it. */
    private fun setPeekMinimised(minimised: Boolean) {
        if (minimised) peekQuestUnitState.value = null
        peekMinimisedState.value = minimised
        prefsStore.saveOverlayPeekMinimised(minimised)
        notePeekInteraction()
    }

    /** Feed a finger drag (px, positive = the finger moved down)
     *  into the peek card's body scroll (v1.0.273). Called by the
     *  bauble gesture controller for drags that start inside the
     *  card's scroll viewport; the offset is clamped to the range
     *  the card last reported. */
    private fun scrollPeekBodyBy(fingerDeltaPx: Int) {
        peekScrollOffsetPxState.intValue = resolvePeekScrollOffsetPx(
            currentOffsetPx = peekScrollOffsetPxState.intValue,
            fingerDeltaPx = fingerDeltaPx,
            maxOffsetPx = peekScrollMaxOffsetPx
        )
    }

    /** The pinned comp the overlay is allowed to show, or null when
     *  nothing is pinned to the overlay (pin gate). Since the
     *  session-pin fix (Jordon 23 Dec 2026 00:54) the ONLY pin that
     *  counts is the session pin (OverlayPinSession): set by his
     *  explicit Pin to Overlay tap this session, gone the moment he
     *  unpins, removes the favourite, or the process restarts. A
     *  persisted pinnedToOverlay flag from an earlier session — or
     *  one a save path used to set implicitly — can no longer
     *  resurrect the card on a fresh launch. */
    private fun currentPinnedPeekComp(): MetaComp? = resolveSessionPinnedPeekComp(
        allComps = allCompsState.value,
        // The Compose-mirrored pin (v1.0.272), NOT the raw
        // OverlayPinSession StateFlow: compositions reading this
        // must recompose when the pin changes, and only a snapshot
        // state gives them that subscription. The mirror is fed by
        // the pin collector in observeCacheAndFavorites, so it can
        // never disagree with the holder for longer than a frame.
        sessionPinnedCompId = sessionPinnedCompIdState.value
    )

    /** PIN GATE enforcement (Jordon 22 Dec 2026 20:00): while no comp
     *  is pinned to the overlay AND he has not opened the overlay
     *  himself, the bubble window is GONE — bauble, peek card and
     *  minimised pill all stay off screen — and an open drawer or
     *  ghost mode collapses with it. The moment a pin exists the
     *  window comes back showing exactly that comp. Called whenever
     *  an input changes: favourites, the comp cache, a network sync,
     *  a start intent, and once after the windows attach.
     *
     *  v1.0.270 exemption (Jordon 23 Dec 2026 10:40): a full panel HE
     *  opened from the app's Overlay button is not the gate's to
     *  collapse — it is the comp browser he picks and pins from, so
     *  it stands until he closes it; the decision is
     *  resolvePinGateAction.
     *
     *  v1.0.271 bauble flow (Jordon 23 Dec 2026 11:03): once HE has
     *  started the overlay, the bauble itself is exempt from the
     *  gate for the service's whole life — it is the handle that
     *  opens the panel, collapses it and drags everything around,
     *  so a gate sync must never hide it (SHOW_BAUBLE, and the
     *  bauble stays up alongside his open panel under
     *  KEEP_USER_PANEL too: it is the collapse control). Only comp
     *  CONTENT stays gated: with no session pin the bubble window
     *  shows the bare bauble and nothing else. */
    private fun syncOverlayPinGate() {
        val bubble = bubbleView
        when (resolvePinGateAction(
            hasPinnedComp = currentPinnedPeekComp() != null,
            overlayOpenedByUser = overlayOpenedByUserState.value,
            panelOpenedByUser = panelOpenedByUserState.value,
            isDrawerOpen = displayState.value == OverlayDisplayState.EXPANDED
        )) {
            PinGateAction.SHOW_BUBBLE -> {
                if (bubble != null && bubble.visibility != View.VISIBLE) {
                    bubble.visibility = View.VISIBLE
                }
            }
            PinGateAction.SHOW_BAUBLE -> {
                // His bauble stands; the drawer is untouched (if it
                // is open he is browsing it — the bauble is how he
                // collapses it). The composable renders the bare
                // bauble only: no pin, no card, no pill.
                if (bubble != null && bubble.visibility != View.VISIBLE) {
                    bubble.visibility = View.VISIBLE
                }
            }
            PinGateAction.KEEP_USER_PANEL -> {
                // His panel stays exactly as it is, and the bauble
                // stays up WITH it (v1.0.271: in v1.0.270 the bubble
                // window hid here, which left him no bauble to click
                // or move — his exact complaint). The composable
                // suppresses peek content while the drawer is open,
                // so the window shows the bauble alone. Ghost cannot
                // coexist with a panel he is browsing — drop it
                // without collapsing the drawer.
                if (ghostModeState.value) setGhostMode(false)
                if (bubble != null && bubble.visibility != View.VISIBLE) {
                    bubble.visibility = View.VISIBLE
                }
            }
            PinGateAction.HIDE_ALL -> {
                if (ghostModeState.value) ghostModeState.value = false
                // Clear the quest popover with the pin: a previous comp's
                // quest must never bleed into the next pin (ghost fix,
                // Jordon 22 Dec 2026 20:35).
                peekQuestUnitState.value = null
                if (displayState.value == OverlayDisplayState.EXPANDED) {
                    transitionDisplayState(OverlayDisplayState.BUBBLE)
                }
                if (bubble != null && bubble.visibility != View.GONE) {
                    bubble.visibility = View.GONE
                }
            }
        }
    }

    /** True while HE has chosen the peek's comp (drawer selection or
     *  a favourite pinned to the overlay): the peek is locked on it
     *  and the dynamic cycle/steppers stay out of the way. */
    private fun isPeekCycleLocked(): Boolean = resolvePeekCycleLocked(
        allComps = allCompsState.value,
        favoriteDocs = favoriteDocsState.value,
        selectedCompId = sessionState.selectedCompId
    )

    /** Browse candidates for the peek: since the pin gate (Jordon
     *  22 Dec 2026 20:00) the peek can only ever show the pinned
     *  comp, so the candidate list is that one comp (or empty). The
     *  stepper row hides below 2 candidates and the auto-cycle can
     *  never be due — there is nothing left to cycle through. */
    private fun currentPeekBrowseComps(): List<MetaComp> =
        listOfNotNull(currentPinnedPeekComp())

    /** The comp the peek currently shows: the pinned comp, and only
     *  the pinned comp (pin gate, Jordon 22 Dec 2026 20:00). Before
     *  the gate this fell back to the browse list's head — the env's
     *  top comp — which is exactly the uninvited auto-chosen card he
     *  rejected on the v1.0.265 phone test. */
    private fun currentPeekComp(): MetaComp? = currentPinnedPeekComp()

    /** "n of N" for the peek card's stepper row; null hides the row
     *  (locked, or fewer than two candidates to step between). */
    private fun currentPeekNavLabel(): String? {
        val browse = currentPeekBrowseComps()
        val current = resolveCycledPeekComp(browse, peekBrowseCompIdState.value)
            ?: return null
        return peekBrowseNavLabel(browse, current.id, isPeekCycleLocked())
    }

    /** Any manual interaction with the peek (steppers, bubble/pill
     *  taps, minimise, quest rows, the Open control) pauses the
     *  auto-cycle for PEEK_CYCLE_PAUSE_AFTER_INTERACT_MS so the card
     *  never swaps away mid-read. */
    private fun notePeekInteraction() {
        lastPeekInteractionMs = SystemClock.elapsedRealtime()
    }

    /** Step the browse peek [direction] comps (+1 next, -1 previous),
     *  wrapping at both ends. Locked peeks ignore steps entirely —
     *  his pick stays on screen. Manual steps are NOT persisted: the
     *  persisted cycle pick belongs to the locked favourites cycle. */
    private fun stepPeekComp(direction: Int) {
        if (isPeekCycleLocked()) return
        val browse = currentPeekBrowseComps()
        val current = resolveCycledPeekComp(browse, peekBrowseCompIdState.value) ?: return
        val nextId = stepPeekCompId(browse, current.id, direction) ?: return
        peekQuestUnitState.value = null
        peekBrowseCompIdState.value = nextId
        peekTransitionDirectionState.intValue = if (direction >= 0) 1 else -1
        notePeekInteraction()
    }

    /** Auto-cycle ticker: checks once a second whether the peek may
     *  advance (see resolvePeekAutoAdvanceDue for the pause rules)
     *  and steps it forward when due. Runs for the life of the
     *  service; every pause condition is re-evaluated per tick, so
     *  locking, minimising, opening the drawer or touching the peek
     *  all stop the advance without any extra wiring. */
    private fun startPeekAutoCycleLoop() {
        peekAutoCycleJob?.cancel()
        peekAutoCycleJob = serviceScope.launch {
            while (isActive) {
                delay(1_000L)
                val now = SystemClock.elapsedRealtime()
                val browse = currentPeekBrowseComps()
                val due = resolvePeekAutoAdvanceDue(
                    locked = isPeekCycleLocked(),
                    candidateCount = browse.size,
                    isDrawerOpen = displayState.value == OverlayDisplayState.EXPANDED,
                    isDragging = isDraggingState.value,
                    peekMinimised = peekMinimisedState.value,
                    questOpen = peekQuestUnitState.value != null,
                    millisSinceInteraction = if (lastPeekInteractionMs == 0L) {
                        Long.MAX_VALUE
                    } else {
                        now - lastPeekInteractionMs
                    },
                    millisSinceAdvance = now - lastPeekAutoAdvanceMs
                )
                if (due) {
                    val current = resolveCycledPeekComp(browse, peekBrowseCompIdState.value)
                    val nextId = stepPeekCompId(browse, current?.id, direction = 1)
                    if (nextId != null) {
                        peekBrowseCompIdState.value = nextId
                        peekTransitionDirectionState.intValue = 1
                    }
                    lastPeekAutoAdvanceMs = now
                }
            }
        }
    }

    /** Bauble tap routing — BAUBLE FLOW (Jordon, 23 Dec 2026
     *  11:03). The bauble is the overlay's control surface: a tap
     *  toggles the full Live Match panel — closed -> open, open ->
     *  collapsed back onto the pinned-comp view (the peek card/pill
     *  when a comp is pinned this session, the bare bauble when
     *  nothing is; the composable derives that from the session pin
     *  alone, so a collapse can never invent a comp). This
     *  supersedes the 22 Dec 2026 11:45 routing, under which a
     *  bauble tap could never open the panel: minimising the peek
     *  is the card's own minus control now, and a minimised pill
     *  re-expands from a tap on the pill itself (the "expand_peek"
     *  tap region), never from the bauble. See
     *  [resolveBaubleTapAction]. */
    private fun handleBubbleTap() {
        notePeekInteraction()
        // Bubble is the ghost escape hatch: tapping it leaves ghost mode
        // and collapses to the pinned-comp peek bubble.
        if (ghostModeState.value) {
            setGhostMode(false)
            transitionDisplayState(OverlayDisplayState.BUBBLE)
            syncOverlayPinGate()
            return
        }
        when (resolveBaubleTapAction(
            isDrawerOpen = displayState.value == OverlayDisplayState.EXPANDED
        )) {
            OverlayBubbleTapAction.OPEN_PANEL -> {
                // A panel HE opened by tapping the bauble gets the
                // same gate protection as one opened from the app
                // button (KEEP_USER_PANEL): no gate sync may
                // collapse it while he browses.
                panelOpenedByUserState.value = true
                peekQuestUnitState.value = null
                transitionDisplayState(OverlayDisplayState.EXPANDED)
                scheduleAutoHide()
            }
            OverlayBubbleTapAction.COLLAPSE_DRAWER -> {
                transitionDisplayState(OverlayDisplayState.BUBBLE)
                // Re-assert the gate at the exact moment of
                // collapse (v1.0.272): the collapsed state is where
                // the pinned peek must be standing, so the gate is
                // re-synced against the LIVE session pin here rather
                // than trusting whatever the last incidental sync
                // left behind.
                syncOverlayPinGate()
            }
        }
    }

    /** The peek card's explicit path into the full drawer: a
     *  deliberate tap on the card's expand/Open chip (its reported
     *  tap region, or its accessibility click). Since the bauble
     *  flow (v1.0.271) the bauble tap opens the panel too, via
     *  [handleBubbleTap] — this chip remains as the card's own
     *  deliberate control, gated by [resolvePeekExpandControlAction]. */
    private fun openDrawerFromPeekControl() {
        val allowed = resolvePeekExpandControlAction(
            isDrawerOpen = displayState.value == OverlayDisplayState.EXPANDED,
            hasPeekComp = currentPeekComp() != null,
            peekMinimised = peekMinimisedState.value
        )
        if (!allowed) return
        notePeekInteraction()
        peekQuestUnitState.value = null
        transitionDisplayState(OverlayDisplayState.EXPANDED)
        scheduleAutoHide()
    }

    /** Tapping a locked-unit row on the peek card opens (or closes)
     *  that unit's unlock quest popover inside the overlay. */
    private fun togglePeekQuest(unitName: String) {
        notePeekInteraction()
        peekQuestUnitState.value =
            if (peekQuestUnitState.value == unitName) null else unitName
    }

    private fun updateOverlayOpacity(newOpacity: Float) {
        val clamped = clampOverlayOpacity(newOpacity)
        overlayOpacityState.floatValue = clamped
        prefsStore.saveOverlayOpacity(clamped)
        scheduleAutoHide()
    }

    private fun setGhostMode(enabled: Boolean) {
        ghostModeState.value = enabled
        if (enabled) {
            setDrawerSearchFocusable(false)
            if (displayState.value != OverlayDisplayState.EXPANDED) {
                transitionDisplayState(OverlayDisplayState.EXPANDED)
            } else {
                syncDrawerWindowState(isOpen = true)
            }
        } else if (displayState.value == OverlayDisplayState.EXPANDED) {
            syncDrawerWindowState(isOpen = true)
        }
        scheduleAutoHide()
    }

    private fun setAutoHide(enabled: Boolean) {
        autoHideState.value = enabled
        prefsStore.saveOverlayAutoHide(enabled)
        scheduleAutoHide()
    }

    /** (Re)arm the inactivity collapse. Ghost always auto-hides sooner;
     *  plain auto-hide uses the longer delay. Interaction callbacks call
     *  this to push the deadline back. */
    private fun scheduleAutoHide() {
        autoHideJob?.cancel()
        val delayMs = resolveAutoHideDelayMs(ghostModeState.value, autoHideState.value)
            ?: return
        if (displayState.value != OverlayDisplayState.EXPANDED) return
        autoHideJob = serviceScope.launch {
            delay(delayMs)
            ghostModeState.value = false
            transitionDisplayState(OverlayDisplayState.BUBBLE)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayView() {
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val initialBounds = currentWindowBounds()
        lastKnownIsLandscape = initialBounds.usableWidthPx > initialBounds.usableHeightPx
        val initialDrawerDims = currentDrawerDimensions(initialBounds)
        val initialFixedHeightDp = resolveEffectiveOverlayHeightDp(null, initialDrawerDims)
        val initialDrawerWpx = (initialDrawerDims.widthDp.value * initialBounds.density).roundToInt()
        val initialDrawerHpx = ((initialFixedHeightDp?.value ?: initialDrawerDims.maxHeightDp.value) * initialBounds.density).roundToInt()
        val initialMarginPx = dpToPx(8)
        val initialMinX = initialBounds.safeLeftPx + initialMarginPx
        val initialMaxX = (initialBounds.widthPx - initialBounds.safeRightPx - initialDrawerWpx - initialMarginPx).coerceAtLeast(initialMinX)
        val initialMinY = initialBounds.safeTopPx + initialMarginPx
        val initialMaxY = (initialBounds.heightPx - initialBounds.safeBottomPx - initialDrawerHpx - initialMarginPx).coerceAtLeast(initialMinY)
        val initialDrawerX = if (initialDrawerDims.isLandscape) (initialMinX + initialMaxX) / 2 else initialMinX
        val initialDrawerY = if (initialDrawerDims.isLandscape) {
            (initialMinY + initialMaxY) / 2
        } else {
            (initialBounds.safeTopPx + dpToPx(72)).coerceIn(initialMinY, initialMaxY)
        }

        drawerLayoutParams = WindowManager.LayoutParams(
            initialDrawerWpx,
            if (initialFixedHeightDp != null) initialDrawerHpx else WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialDrawerX
            y = initialDrawerY
            screenOrientation = resolveOverlayWindowScreenOrientation(OverlayDisplayState.EXPANDED)
            DisplayRefreshRateHelper.applyToLayoutParams(this@OverlayService, this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val drawerComposeView = ComposeView(this).apply {
            visibility = View.GONE
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                TacticiansForgeTheme {
                    OverlayDrawerContent(
                        isOpen = displayState.value == OverlayDisplayState.EXPANDED,
                        configVersion = configurationVersion.intValue,
                        customWidthDp = customWidthDpState.value,
                        customHeightDp = customHeightDpState.value,
                        overlayOpacity = overlayOpacityState.floatValue,
                        onOpacityChanged = ::updateOverlayOpacity,
                        ghostMode = ghostModeState.value,
                        autoHide = autoHideState.value,
                        onGhostModeChanged = ::setGhostMode,
                        onAutoHideChanged = ::setAutoHide,
                        allComps = allCompsState.value,
                        allChampions = allChampionsState.value,
                        allItems = allItemsState.value,
                        favoriteDocs = favoriteDocsState.value,
                        sessionState = sessionState,
                        copiedCompId = copiedCompIdState.value,
                        copyBannerMessage = copyBannerMessageState.value,
                        copyBannerIsError = copyBannerIsErrorState.value,
                        onSearchFocusChanged = ::setDrawerSearchFocusable,
                        windowOriginProvider = { drawerLayoutParams.x to drawerLayoutParams.y },
                        windowSizeProvider = {
                            val b = currentWindowBounds()
                            val activeW = customWidthDpState.value ?: currentDrawerDimensions(b).widthDp.value
                            val activeH = activeExpandedHeightDpValue(b)
                            activeW to activeH
                        },
                        densityProvider = { currentWindowBounds().density },
                        onMoveExpandedWindow = { nextX, nextY ->
                            applyExpandedBoundsToWindow(
                                widthDp = customWidthDpState.value,
                                heightDp = customHeightDpState.value,
                                targetX = nextX,
                                targetY = nextY
                            )
                            scheduleAutoHide()
                        },
                        onResizeExpandedWindow = { nextW, nextH, nextX ->
                            applyExpandedBoundsToWindow(
                                widthDp = nextW,
                                heightDp = nextH,
                                targetX = nextX
                            )
                        },
                        onExtendFullWidth = ::extendExpandedToFullWidth,
                        onResetExpandedSize = ::resetExpandedSizeAndPosition,
                        onCloseDrawer = {
                            ghostModeState.value = false
                            autoHideJob?.cancel()
                            setDrawerSearchFocusable(false)
                            transitionDisplayState(OverlayDisplayState.BUBBLE)
                            // Same collapse re-sync as the bauble
                            // tap (v1.0.272): the pinned peek must be
                            // standing when the panel closes.
                            syncOverlayPinGate()
                        },
                        onRefresh = {
                            scheduleAutoHide()
                            reloadCompsFromCache()
                            observeCacheAndFavorites()
                            syncOverlayMetaFromNetwork(forceReplaceComps = true)
                        },
                        onToggleFavorite = { comp ->
                            scheduleAutoHide()
                            toggleFavoriteInOverlay(comp)
                        },
                        pinnedCompId = sessionPinnedCompIdState.value,
                        onTogglePin = { comp ->
                            scheduleAutoHide()
                            toggleSessionPinFromPanel(comp)
                        },
                        onCopyCompCode = { comp ->
                            scheduleAutoHide()
                            copyCompTeamCode(comp)
                        }
                    )
                }
            }
        }

        val defaultBubbleSizePx = dpToPx(OVERLAY_BAUBLE_TOUCH_TARGET_DP)
        val persistedBubblePos = loadPersistedBubblePos()
        val (initialBubbleX, initialBubbleY) = clampBubbleWindowPosition(
            desiredX = persistedBubblePos?.first ?: (initialBounds.safeLeftPx + dpToPx(12)),
            desiredY = persistedBubblePos?.second ?: (initialBounds.safeTopPx + dpToPx(18)),
            viewWidthPx = defaultBubbleSizePx,
            viewHeightPx = defaultBubbleSizePx,
            bounds = initialBounds,
            marginPx = dpToPx(6)
        )
        savedBubblePosPx = initialBubbleX to initialBubbleY

        bubbleLayoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialBubbleX
            y = initialBubbleY
            screenOrientation = resolveOverlayWindowScreenOrientation(OverlayDisplayState.BUBBLE)
            DisplayRefreshRateHelper.applyToLayoutParams(this@OverlayService, this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val closeStripHeightPx = ((OVERLAY_CLOSE_STRIP_HEIGHT_DP * initialBounds.density.coerceAtLeast(1f)).roundToInt() + initialBounds.safeBottomPx)
            .coerceAtMost(initialBounds.heightPx.coerceAtLeast(1))
            .coerceAtLeast(1)
        closeTargetBottomInsetDpState.value = (initialBounds.safeBottomPx / initialBounds.density.coerceAtLeast(1f)).dp
        closeTargetLayoutParams = WindowManager.LayoutParams(
            initialBounds.usableWidthPx.coerceAtLeast(1),
            closeStripHeightPx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialBounds.safeLeftPx
            y = (initialBounds.heightPx - closeStripHeightPx).coerceAtLeast(0)
            screenOrientation = resolveOverlayWindowScreenOrientation(OverlayDisplayState.BUBBLE)
            DisplayRefreshRateHelper.applyToLayoutParams(this@OverlayService, this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val closeTargetComposeView = ComposeView(this).apply {
            // INVISIBLE, not GONE: the view is measured, composed
            // and surface-allocated at attach time, so the first
            // drag does not pay that cost inside a touch event
            // (drag-start lock fix, Jordon 22 Dec 15:58). The
            // window is FLAG_NOT_TOUCHABLE, so an invisible-but-
            // present close target can never eat a touch.
            visibility = View.INVISIBLE
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                TacticiansForgeTheme {
                    OverlayCloseDropZone(
                        isVisible = isDraggingState.value,
                        isHovering = isOverCloseZoneState.value,
                        bottomInsetDp = closeTargetBottomInsetDpState.value
                    )
                }
            }
        }

        val bubbleComposeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                TacticiansForgeTheme {
                    OverlayFloatingBauble(
                        isDrawerOpen = displayState.value == OverlayDisplayState.EXPANDED,
                        isDragging = isDraggingState.value,
                        isOverCloseZone = isOverCloseZoneState.value,
                        isPressed = isBaublePressedState.value,
                        overlayOpacity = overlayOpacityState.floatValue,
                        onBubbleTap = ::handleBubbleTap,
                        peekComp = currentPeekComp(),
                        ghostMode = ghostModeState.value,
                        peekMinimised = peekMinimisedState.value,
                        onMinimisePeek = { setPeekMinimised(true) },
                        onMinimiseBoundsChanged = { bounds ->
                            peekMinimiseBoundsInWindowPx = bounds
                        },
                        onOpenDrawerFromPeek = ::openDrawerFromPeekControl,
                        onExpandBoundsChanged = { bounds ->
                            peekExpandBoundsInWindowPx = bounds
                        },
                        onPillBoundsChanged = { bounds ->
                            peekPillBoundsInWindowPx = bounds
                        },
                        onPillTap = {
                            notePeekInteraction()
                            setPeekMinimised(false)
                        },
                        peekNavLabel = currentPeekNavLabel(),
                        onStepPeekComp = { direction -> stepPeekComp(direction) },
                        onCycleBoundsChanged = { bounds ->
                            peekCycleBoundsInWindowPx = bounds
                        },
                        onPrevBoundsChanged = { bounds ->
                            peekPrevBoundsInWindowPx = bounds
                        },
                        peekTransitionDirection = peekTransitionDirectionState.intValue,
                        questUnitName = peekQuestUnitState.value,
                        onLockedUnitTap = { unitName -> togglePeekQuest(unitName) },
                        onLockedUnitBoundsChanged = { unitName, bounds ->
                            if (bounds == null) {
                                peekLockedBoundsInWindowPx.remove(unitName)
                            } else {
                                peekLockedBoundsInWindowPx[unitName] = bounds
                            }
                        },
                        onCloseQuest = { peekQuestUnitState.value = null },
                        peekScrollOffsetPx = peekScrollOffsetPxState.intValue,
                        onPeekScrollRegionChanged = { bounds ->
                            peekScrollRegionInWindowPx = bounds
                        },
                        onPeekScrollMetricsChanged = { contentHeightPx, viewportHeightPx ->
                            peekScrollMaxOffsetPx = resolvePeekMaxScrollOffsetPx(
                                contentHeightPx,
                                viewportHeightPx
                            )
                            // If the content shrank under the live
                            // offset (a shorter comp pinned), pull
                            // the offset back inside the range.
                            if (peekScrollOffsetPxState.intValue > peekScrollMaxOffsetPx) {
                                peekScrollOffsetPxState.intValue = peekScrollMaxOffsetPx
                            }
                        },
                        onPeekScrollReset = { peekScrollOffsetPxState.intValue = 0 }
                    )
                }
            }
        }

        val touchSlopPx = ViewConfiguration.get(this@OverlayService).scaledTouchSlop.coerceAtLeast(8)
        val bubbleContainer = object : FrameLayout(this) {
            private val gestureController = OverlayBaubleGestureController(
                touchSlopPx = touchSlopPx,
                marginPx = dpToPx(6),
                currentOriginProvider = { bubbleLayoutParams.x to bubbleLayoutParams.y },
                viewSizeProvider = {
                    (width.takeIf { it > 0 } ?: defaultBubbleSizePx) to
                        (height.takeIf { it > 0 } ?: defaultBubbleSizePx)
                },
                boundsProvider = ::currentWindowBounds,
                onPressedChanged = { pressed -> isBaublePressedState.value = pressed },
                onDraggingChanged = { dragging -> updateCloseTargetVisibility(dragging) },
                onPositionUpdated = { clampedX, clampedY ->
                    bubbleLayoutParams.gravity = Gravity.TOP or Gravity.START
                    bubbleLayoutParams.x = clampedX
                    bubbleLayoutParams.y = clampedY
                    savedBubblePosPx = clampedX to clampedY
                    if (isAttachedToWindow) {
                        runCatching { windowManager.updateViewLayout(this, bubbleLayoutParams) }
                    }
                },
                onTap = { performClick() },
                secondaryTapRegionProvider = {
                    // The minimise control only exists while the
                    // expanded peek card is actually on screen. The
                    // reported bounds are window-local and are used
                    // exactly as reported: the gesture controller
                    // tests them against the tap's window-local
                    // coordinates (dead-tap fix #2 — no LayoutParams
                    // conversion anywhere in the tap path).
                    val local = peekMinimiseBoundsInWindowPx
                    val peekOnScreen = displayState.value == OverlayDisplayState.BUBBLE &&
                        !peekMinimisedState.value &&
                        !isDraggingState.value &&
                        currentPeekComp() != null
                    if (local == null || !peekOnScreen) {
                        null
                    } else {
                        local.copyOf()
                    }
                },
                onSecondaryTap = { setPeekMinimised(true) },
                extraTapRegionsProvider = {
                    // Named regions: "expand" (the peek card's
                    // explicit Open chip) exists on the expanded peek
                    // card only; "expand_peek" (the minimised pill
                    // itself) re-expands the card; "cycle"/"cycle_prev"
                    // (the peek stepper chips) and "locked:<name>"
                    // rows (quest popover) exist on the expanded card
                    // only. Everything else in the window falls
                    // through to onTap — the bauble tap, which runs
                    // the panel cycle (bauble flow, v1.0.271). The
                    // no-comp Open pill that used to carry an
                    // "expand" region is gone: with nothing pinned,
                    // the bauble itself is the open control.
                    val isBubble = displayState.value == OverlayDisplayState.BUBBLE &&
                        !isDraggingState.value
                    val peekCompNow = currentPeekComp()
                    val cardUp = isBubble && peekCompNow != null &&
                        !peekMinimisedState.value
                    val pillUp = isBubble && peekCompNow != null &&
                        peekMinimisedState.value
                    if (!cardUp && !pillUp) {
                        emptyList()
                    } else {
                        // Window-local bounds, used exactly as the
                        // controls reported them (dead-tap fix #2).
                        buildList {
                            if (cardUp) {
                                peekExpandBoundsInWindowPx?.let { local ->
                                    add("expand" to local.copyOf())
                                }
                                peekCycleBoundsInWindowPx?.let { local ->
                                    add("cycle" to local.copyOf())
                                }
                                peekPrevBoundsInWindowPx?.let { local ->
                                    add("cycle_prev" to local.copyOf())
                                }
                                peekLockedBoundsInWindowPx.forEach { (name, local) ->
                                    add("locked:$name" to local.copyOf())
                                }
                            }
                            if (pillUp) {
                                peekPillBoundsInWindowPx?.let { local ->
                                    add("expand_peek" to local.copyOf())
                                }
                            }
                        }
                    }
                },
                onExtraTapRegion = { regionId ->
                    when {
                        regionId == "expand" -> openDrawerFromPeekControl()
                        regionId == "expand_peek" -> {
                            notePeekInteraction()
                            setPeekMinimised(false)
                        }
                        regionId == "cycle" -> stepPeekComp(1)
                        regionId == "cycle_prev" -> stepPeekComp(-1)
                        regionId.startsWith("locked:") ->
                            togglePeekQuest(regionId.removePrefix("locked:"))
                    }
                },
                isOverCloseZoneProvider = { bubbleLeft, bubbleTop, bubbleW, bubbleH, bounds ->
                    isBaubleInCloseZone(
                        bubbleLeftPx = bubbleLeft,
                        bubbleTopPx = bubbleTop,
                        bubbleWidthPx = bubbleW,
                        bubbleHeightPx = bubbleH,
                        bounds = bounds
                    )
                },
                onCloseZoneHoverChanged = { hovering ->
                    if (hovering && !isOverCloseZoneState.value) {
                        runCatching { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                    }
                    isOverCloseZoneState.value = hovering
                },
                onDropInCloseZone = {
                    runCatching { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
                    stopSelf()
                },
                scrollRegionProvider = {
                    // The peek scroll viewport exists only while
                    // the expanded peek card is actually on screen
                    // (the same gating as the minimise region).
                    // Window-local bounds, used exactly as the
                    // card reported them (dead-tap fix #2 pattern).
                    val local = peekScrollRegionInWindowPx
                    val peekOnScreen = displayState.value == OverlayDisplayState.BUBBLE &&
                        !peekMinimisedState.value &&
                        !isDraggingState.value &&
                        currentPeekComp() != null
                    if (local == null || !peekOnScreen) {
                        null
                    } else {
                        local.copyOf()
                    }
                },
                scrollMaxOffsetProvider = { peekScrollMaxOffsetPx },
                onScrollBy = { deltaPx -> scrollPeekBodyBy(deltaPx) }
            )

            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                // Intercept at the root container BEFORE child Compose views so dragging works
                // seamlessly from ANY point on the bauble (center, icon, badge, or edge).
                // ev.x/ev.y are this container's LOCAL coordinates — the container IS the
                // bubble window's root view, so they are in exactly the window-local space
                // the Compose controls report their tap-region bounds in (dead-tap fix #2).
                return gestureController.onTouchEvent(
                    ev.actionMasked,
                    ev.rawX,
                    ev.rawY,
                    ev.x,
                    ev.y
                ) || super.dispatchTouchEvent(ev)
            }

            override fun performClick(): Boolean {
                super.performClick()
                handleBubbleTap()
                return true
            }

            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                // Peek card widens the bubble window: keep it on screen.
                if (w <= 0 || h <= 0 || !isAttachedToWindow) return
                val (clampedX, clampedY) = clampBubbleWindowPosition(
                    desiredX = bubbleLayoutParams.x,
                    desiredY = bubbleLayoutParams.y,
                    viewWidthPx = w,
                    viewHeightPx = h,
                    bounds = currentWindowBounds(),
                    marginPx = dpToPx(6)
                )
                if (clampedX != bubbleLayoutParams.x || clampedY != bubbleLayoutParams.y) {
                    bubbleLayoutParams.x = clampedX
                    bubbleLayoutParams.y = clampedY
                    savedBubblePosPx = clampedX to clampedY
                    runCatching { windowManager.updateViewLayout(this, bubbleLayoutParams) }
                }
            }
        }.apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            addView(
                bubbleComposeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        // Attach drawer first, close target second, then bubble last so the bauble stays on top of both
        drawerView = drawerComposeView
        windowManager.addView(drawerComposeView, drawerLayoutParams)
        closeTargetView = closeTargetComposeView
        windowManager.addView(closeTargetComposeView, closeTargetLayoutParams)
        bubbleComposeContentView = bubbleComposeView
        bubbleView = bubbleContainer
        windowManager.addView(bubbleContainer, bubbleLayoutParams)
        // Pin gate, applied before any start intent lands: with
        // nothing pinned and the overlay not yet opened by him, the
        // bubble window starts hidden. His start intent (or a pin)
        // re-syncs the gate and raises the bauble/peek from there.
        syncOverlayPinGate()
    }

    override fun onDestroy() {
        super.onDestroy()
        displayManager?.unregisterDisplayListener(displayListener)
        displayManager = null
        copyFeedbackClearJob?.cancel()
        closeTargetHideJob?.cancel()
        autoHideJob?.cancel()
        peekAutoCycleJob?.cancel()
        ghostModeState.value = false
        copiedCompIdState.value = null
        copyBannerMessageState.value = null
        isDraggingState.value = false
        isOverCloseZoneState.value = false
        // Clear remembered filters and composition only when overlay is fully closed off
        sessionState.reset()
        serviceScope.cancel()
        OverlayController.setRunning(false)
        OverlayController.setPanelOpen(false)
        bubbleComposeContentView?.let { composeView ->
            runCatching { composeView.disposeComposition() }
        }
        bubbleComposeContentView = null
        bubbleView?.let { view ->
            // Always attempt the removal (runCatching swallows the
            // not-added case), exactly like the drawer and close
            // target below: gating on isAttachedToWindow can skip a
            // removal during detach races and leave the window on
            // screen after the service is gone (ghost fix, Jordon
            // 22 Dec 2026 20:35).
            runCatching { windowManager.removeView(view) }
        }
        bubbleView = null
        closeTargetView?.let { view ->
            runCatching { view.disposeComposition() }
            if (view.isAttachedToWindow) {
                runCatching { windowManager.removeView(view) }
            }
        }
        closeTargetView = null
        drawerView?.let { view ->
            runCatching { view.disposeComposition() }
            if (view.isAttachedToWindow) {
                runCatching { windowManager.removeView(view) }
            }
        }
        drawerView = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }

    companion object {
        private const val NOTIFICATION_ID = 7701
        private const val ACTIVE_OVERLAY_SYNC_INTERVAL_MS = 60_000L
        const val ACTION_STOP_OVERLAY = "com.example.overlay.ACTION_STOP"
        const val ACTION_OPEN_PANEL = "com.example.overlay.ACTION_OPEN_PANEL"
        const val ACTION_SHOW_BAUBLE = "com.example.overlay.ACTION_SHOW_BAUBLE"
    }
}

@Composable
private fun OverlayFloatingBauble(
    isDrawerOpen: Boolean,
    isDragging: Boolean,
    isOverCloseZone: Boolean,
    isPressed: Boolean,
    overlayOpacity: Float,
    onBubbleTap: () -> Unit,
    peekComp: MetaComp? = null,
    ghostMode: Boolean = false,
    peekMinimised: Boolean = false,
    onMinimisePeek: () -> Unit = {},
    onMinimiseBoundsChanged: (IntArray?) -> Unit = {},
    onOpenDrawerFromPeek: () -> Unit = {},
    onExpandBoundsChanged: (IntArray?) -> Unit = {},
    onPillBoundsChanged: (IntArray?) -> Unit = {},
    onPillTap: () -> Unit = {},
    peekNavLabel: String? = null,
    onStepPeekComp: (Int) -> Unit = {},
    onCycleBoundsChanged: (IntArray?) -> Unit = {},
    onPrevBoundsChanged: (IntArray?) -> Unit = {},
    peekTransitionDirection: Int = 1,
    questUnitName: String? = null,
    onLockedUnitTap: (String) -> Unit = {},
    onLockedUnitBoundsChanged: (String, IntArray?) -> Unit = { _, _ -> },
    onCloseQuest: () -> Unit = {},
    // Body scroll (v1.0.273): the offset is owned by the service
    // (the gesture controller drives it); the card reports its
    // scroll viewport bounds + content/viewport heights back.
    peekScrollOffsetPx: Int = 0,
    onPeekScrollRegionChanged: (IntArray?) -> Unit = {},
    onPeekScrollMetricsChanged: (Int, Int) -> Unit = { _, _ -> },
    onPeekScrollReset: () -> Unit = {}
) {
    val dragScale by animateFloatAsState(
        targetValue = when {
            isOverCloseZone -> 1.04f
            isDragging -> 1.12f
            isPressed -> 0.94f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "overlayBubbleDragScale"
    )
    val baubleAlpha by animateFloatAsState(
        targetValue = resolveBaubleAlpha(
            overlayOpacity = overlayOpacity,
            isInteractive = isDrawerOpen || isDragging || isPressed
        ),
        animationSpec = tween(durationMillis = 160),
        label = "overlayBubbleAlpha"
    )
    val borderBrush = Brush.linearGradient(
        when {
            isOverCloseZone -> listOf(NerfCrimson, Color(0xFFFF9A9E))
            isDragging -> listOf(ArcaneCyan, BrightGold)
            isDrawerOpen -> listOf(ArcaneCyan, BrightGold, ArcaneCyan)
            else -> listOf(BrightGold, ArcaneCyan)
        }
    )
    val actionLabel = when {
        ghostMode ->
            "Ghost mode on: panel is click-through. Tap bubble to exit ghost and collapse"
        isDrawerOpen ->
            "Live Match panel is open. Tap the bubble to collapse it back to the pinned comp, drag to move, drag to bottom to close"
        peekComp != null && peekMinimised ->
            "Pinned comp ${peekComp.title} is minimised. Tap the pill to show the coach card again, tap the bubble to open the full panel, drag to move, drag to bottom to close"
        peekComp != null ->
            "Pinned comp ${peekComp.title}. Tap the bubble to open the full Live Match panel, drag to move, drag to bottom to close. The card's minus button minimises the coach card"
        else ->
            "Tactician's Forge overlay bubble. Tap to open the Live Match panel, drag to move, drag to bottom to close"
    }
    val configuration = LocalConfiguration.current
    val peekContent = if (!isDrawerOpen && !isDragging) peekComp?.let { overlayPeekContent(it) } else null
    val presentation = resolvePeekPresentation(peekContent != null, peekMinimised)
    val peek = if (presentation == OverlayPeekPresentation.EXPANDED) peekContent else null
    // Body scroll reset (v1.0.273): a different comp — or a card
    // returning from minimised/closed — always starts at the top
    // of its own guide, never mid-scroll on another comp's.
    LaunchedEffect(peekComp?.id, presentation) {
        if (presentation == OverlayPeekPresentation.EXPANDED) onPeekScrollReset()
    }
    // Lock awareness: same guides unlock data as the app (32 unlockable
    // champions); locked units are badged in the roster line and get a
    // coach line under the stage plan.
    val catalog = rememberNativeCatalog()
    val lockedInfos = remember(peekComp, catalog) {
        val comp = peekComp
        if (comp == null || catalog == null) {
            emptyList()
        } else {
            val names = (comp.hexPlacements.map { it.unitName } + comp.coreUnits).distinct()
            names.mapNotNull { catalog.unlockFor(it) }
        }
    }
    // Tier accent (overlay visual pass, Jordon 22 Dec 2026): the
    // shown comp's own tier colour drives the peek card's border
    // gradient, the wash behind its content and the pill dot, so an
    // S-tier army reads gold-hot while a C-tier one stays quiet —
    // the same tier language as the drawer's tier rows.
    val peekTierColor = when (peekComp?.tier) {
        TierRank.S -> TierSColor
        TierRank.A -> TierAColor
        TierRank.B -> TierBColor
        TierRank.C -> TierCColor
        TierRank.X -> TierXColor
        null -> BrightGold
    }

    // Overhaul overlay (mock 09-11): bubble + peek/pill in a row, and
    // the unlock quest popover stacked underneath inside the same
    // bubble window — tapping a locked unit never leaves the overlay.
    Column {
    Row(verticalAlignment = Alignment.CenterVertically) {

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(OVERLAY_BAUBLE_TOUCH_TARGET_DP.dp)
            .graphicsLayer {
                scaleX = dragScale
                scaleY = dragScale
                alpha = baubleAlpha
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = actionLabel
                onClick(label = actionLabel) {
                    onBubbleTap()
                    true
                }
            }
            .testTag("overlay_bubble_button")
    ) {
        // Non-clickable Surface so root touch handler receives 100% of drag & tap events
        // across the entire 58dp hit zone while the visual bauble is 48dp (with headroom for drag scale & shadow).
        Surface(
            shape = CircleShape,
            color = DeepSlate.copy(alpha = 0.98f),
            border = BorderStroke(
                width = if (isDragging || isDrawerOpen) 2.5.dp else 2.dp,
                brush = borderBrush
            ),
            shadowElevation = if (isDragging || isDrawerOpen) 12.dp else 8.dp,
            modifier = Modifier
                .size(OVERLAY_BAUBLE_VISUAL_SIZE_DP.dp)
                .testTag("overlay_bubble_visual")
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isDrawerOpen) {
                    Icon(
                        imageVector = Icons.Default.CloseFullscreen,
                        contentDescription = null,
                        tint = ArcaneCyan,
                        modifier = Modifier.size(21.dp)
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.ic_forge_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
    if (peek != null) {
        Spacer(Modifier.width(6.dp))
        // One width drives the card AND the avatar fit below, so the
        // mini-board row is sized against the card's real inner
        // width (card width minus the Column's horizontal padding).
        val peekCardWidthDp = resolvePeekWidthDp(
            configuration.screenWidthDp,
            configuration.screenHeightDp
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = DeepSlate.copy(alpha = 0.94f),
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        peekTierColor.copy(alpha = 0.85f),
                        BrightGold.copy(alpha = 0.38f)
                    )
                )
            ),
            shadowElevation = 10.dp,
            modifier = Modifier
                .width(peekCardWidthDp.dp)
                // Height cap (v1.0.273): the card can never grow
                // past the capped fraction of the display; the
                // body scrolls inside it (see the viewport below).
                .heightIn(
                    max = resolvePeekCardMaxHeightDp(configuration.screenHeightDp).dp
                )
                .graphicsLayer {
                    alpha = clampOverlayOpacity(overlayOpacity).coerceAtLeast(0.85f)
                }
                .testTag("overlay_peek_card")
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                peekTierColor.copy(alpha = 0.13f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Tier dot: the shown comp's tier colour, matching
                    // the card border + drawer tier rows.
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(peekTierColor)
                    )
                    Spacer(Modifier.width(6.dp))
                    // Plain title text. It used to crossfade via
                    // AnimatedContent, like the body below — same
                    // frozen-transition ghost risk (GHOST FIX, Jordon
                    // 22 Dec 2026 20:35), so a pin change hard-swaps
                    // the title too. Exactly one layer, always.
                    Text(
                        text = "📌 " + peek.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = BrightGold,
                        // Wrap, never truncate (Jordon 23 Dec 2026
                        // 00:54: lines were cut off at the card edge
                        // with an ellipsis). The card grows taller;
                        // nothing is clipped horizontally.
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    // Minimise control (Jordon 22 Dec 2026). Physical
                    // taps never reach children — the root gesture
                    // controller owns every touch — so this chip only
                    // REPORTS its bounds; the service turns a tap
                    // inside them into the minimise. The semantics
                    // click covers switch/TalkBack activation.
                    DisposableEffect(Unit) {
                        onDispose { onMinimiseBoundsChanged(null) }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(SlateElevated)
                            .border(1.dp, SlateOutline, CircleShape)
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInWindow()
                                onMinimiseBoundsChanged(
                                    intArrayOf(
                                        pos.x.roundToInt(),
                                        pos.y.roundToInt(),
                                        (pos.x + coords.size.width).roundToInt(),
                                        (pos.y + coords.size.height).roundToInt()
                                    )
                                )
                            }
                            .semantics {
                                contentDescription = "Minimise pinned comp card"
                                onClick(label = "Minimise pinned comp card") {
                                    onMinimisePeek()
                                    true
                                }
                            }
                            .testTag("overlay_peek_minimise")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = null,
                            tint = MistText,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    // Explicit expand control (tap-behaviour fix,
                    // Jordon 22 Dec 2026 11:45): this chip — and ONLY
                    // this chip — opens the full drawer. Like the
                    // minimise chip it only REPORTS its bounds; the
                    // gesture controller routes a tap inside them to
                    // openDrawerFromPeekControl. Bubble/pill taps can
                    // never reach that path.
                    DisposableEffect(Unit) {
                        onDispose { onExpandBoundsChanged(null) }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(BrightGold.copy(alpha = 0.16f))
                            .border(1.dp, BrightGold.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInWindow()
                                onExpandBoundsChanged(
                                    intArrayOf(
                                        pos.x.roundToInt(),
                                        pos.y.roundToInt(),
                                        (pos.x + coords.size.width).roundToInt(),
                                        (pos.y + coords.size.height).roundToInt()
                                    )
                                )
                            }
                            .semantics {
                                contentDescription = "Open full overlay"
                                onClick(label = "Open full overlay") {
                                    onOpenDrawerFromPeek()
                                    true
                                }
                            }
                            .testTag("overlay_peek_expand")
                    ) {
                        Text(
                            text = "☰ Open",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrightGold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                // Scroll viewport (v1.0.273): everything under the
                // pinned header lives in this height-capped, clipped
                // viewport; the inner column is shifted by the scroll
                // offset the bauble gesture controller drives (the
                // window root owns every touch, so Compose never sees
                // a scroll gesture — drags starting inside this
                // viewport become offset changes instead). The card's
                // total height is capped on the Surface above; this
                // viewport takes the body share of that cap.
                val peekBodyMaxHeightDp = resolvePeekBodyMaxHeightDp(
                    configuration.screenHeightDp
                )
                var peekContentHeightPx by remember { mutableIntStateOf(0) }
                var peekViewportHeightPx by remember { mutableIntStateOf(0) }
                LaunchedEffect(peekContentHeightPx, peekViewportHeightPx) {
                    onPeekScrollMetricsChanged(peekContentHeightPx, peekViewportHeightPx)
                }
                DisposableEffect(Unit) {
                    onDispose { onPeekScrollRegionChanged(null) }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = peekBodyMaxHeightDp.dp)
                        .clipToBounds()
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInWindow()
                            onPeekScrollRegionChanged(
                                intArrayOf(
                                    pos.x.roundToInt(),
                                    pos.y.roundToInt(),
                                    (pos.x + coords.size.width).roundToInt(),
                                    (pos.y + coords.size.height).roundToInt()
                                )
                            )
                        }
                        .onSizeChanged { peekViewportHeightPx = it.height }
                ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(unbounded = true, align = Alignment.Top)
                        .offset { IntOffset(0, -peekScrollOffsetPx) }
                        .onSizeChanged { peekContentHeightPx = it.height }
                ) {
                        // Coach order (mock 09 — the comp's Plan zone
                        // miniaturised): NOW stage line first, then the mini
                        // board with padlocks, carry/tank one-liners and the
                        // lock-aware coach line. (The locked-unit rows below
                        // live inside the same scroll viewport: they report
                        // tap bounds, and scrolling shifts those bounds —
                        // onGloballyPositioned re-reports the true position
                        // on every layout, and taps are only routed on a
                        // release that did not move, so the routing stays
                        // exact at any scroll position.)
                        //
                        // GHOST FIX (Jordon 22 Dec 2026 20:35): this body used
                        // to be an AnimatedContent slide/fade between comps.
                        // AnimatedContent composes BOTH the outgoing and the
                        // incoming body for the whole transition, offset by
                        // the slide — and on the v1.0.267 phone test a pin
                        // change racing the pin gate's GONE -> VISIBLE window
                        // toggle left that transition frozen mid-flight, so
                        // the card rendered DOUBLED (every body line and the
                        // avatar row printed twice with an offset) and the
                        // frozen pair stayed on screen after the bauble was
                        // closed. The body now renders the pinned comp
                        // directly: exactly one layer can ever exist, a pin
                        // change hard-swaps, and there is no transition state
                        // left to freeze or bleed through.
                        val bodyComp = peekComp
                        if (bodyComp != null) {
                            val bodyLockedNames = lockedInfos.map { it.name }.toSet()
                            val bodyLockLine = overlayPeekLockLine(bodyComp, lockedInfos)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                peek.stageLine?.let { line ->
                                    Text(
                                        text = line,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ArcaneCyan
                                    )
                                }
                                peek.levelNowLine?.let { line ->
                                    Text(
                                        text = line,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BrightGold
                                    )
                                }
                                if (bodyComp.hexPlacements.isNotEmpty()) {
                                    // Avatar fit (Jordon 23 Dec 2026 00:54):
                                    // the row used to be a fixed 30.dp per
                                    // avatar, so a full 10-unit board (327.dp)
                                    // overflowed the upright card's ~300.dp
                                    // inner width and the last icons were
                                    // cropped at the card edge. The layout is
                                    // now derived from the card's real inner
                                    // width: avatars shrink to share one row,
                                    // or wrap to a second row at the minimum
                                    // size — never cropped.
                                    val peekPlacements = bodyComp.hexPlacements
                                        .sortedWith(compareBy({ it.row }, { it.col }))
                                        .take(10)
                                    val avatarLayout = resolvePeekAvatarLayout(
                                        innerWidthDp = peekCardWidthDp -
                                            2 * PEEK_CARD_HORIZONTAL_PADDING_DP,
                                        count = peekPlacements.size
                                    )
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    ) {
                                        peekPlacements
                                            .chunked(avatarLayout.perRow)
                                            .forEach { rowPlacements ->
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    rowPlacements.forEach { placement ->
                                                        TftChampionAvatar(
                                                            name = placement.unitName,
                                                            cost = placement.cost,
                                                            isCarry = placement.isCarry ||
                                                                placement.unitName.equals(bodyComp.carryName, ignoreCase = true),
                                                            size = avatarLayout.sizeDp.dp,
                                                            environment = bodyComp.environment,
                                                            locked = placement.unitName in bodyLockedNames
                                                        )
                                                    }
                                                }
                                            }
                                    }
                                } else {
                                    Text(
                                        text = peek.boardUnits.joinToString(" · ") { name ->
                                            if (name in bodyLockedNames) "$name 🔒" else name
                                        },
                                        fontSize = 11.sp,
                                        color = MistText
                                    )
                                }
                                peek.carryLine?.let { line ->
                                    Text(
                                        text = line,
                                        fontSize = 11.sp,
                                        color = ArcaneCyan
                                    )
                                }
                                peek.tankLine?.let { line ->
                                    Text(
                                        text = line,
                                        fontSize = 11.sp,
                                        color = MistText
                                    )
                                }
                                bodyLockLine?.let { line ->
                                    Text(
                                        text = line,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BrightGold
                                    )
                                }
                            }
                        }
                        // Locked-unit rows: tap one to open its unlock quest
                        // popover inside the overlay (mock 10). Like the
                        // chips above, each row only REPORTS its bounds; the
                        // gesture controller routes the tap.
                        lockedInfos.forEach { info ->
                            DisposableEffect(info.name) {
                                onDispose { onLockedUnitBoundsChanged(info.name, null) }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(BrightGold.copy(alpha = 0.08f))
                                    .border(1.dp, BrightGold.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                    .onGloballyPositioned { coords ->
                                        val pos = coords.positionInWindow()
                                        onLockedUnitBoundsChanged(
                                            info.name,
                                            intArrayOf(
                                                pos.x.roundToInt(),
                                                pos.y.roundToInt(),
                                                (pos.x + coords.size.width).roundToInt(),
                                                (pos.y + coords.size.height).roundToInt()
                                            )
                                        )
                                    }
                                    .semantics {
                                        contentDescription = "${info.name} is locked. Show unlock quest"
                                        onClick(label = "Show unlock quest for ${info.name}") {
                                            onLockedUnitTap(info.name)
                                            true
                                        }
                                    }
                                    .testTag("overlay_peek_locked_${info.name}")
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "🔒 ${info.name} — tap for quest",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrightGold
                                )
                            }
                        }
                        // Peek steppers (dynamic peek, Jordon 22 Dec 2026
                        // 16:37 — replaces the item-12 "Next saved comp"
                        // chip): ◀ "n of N" ▶ along the card's bottom edge,
                        // so he can flick through armies himself without
                        // opening the drawer. Like every other card control
                        // the chips only REPORT their bounds; the gesture
                        // controller routes taps to the "cycle_prev" /
                        // "cycle" regions. Shown only while browsing —
                        // peekNavLabel is null when the peek is locked on
                        // his own pick and when there is nothing to step to.
                        if (peekNavLabel != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                DisposableEffect(Unit) {
                                    onDispose { onPrevBoundsChanged(null) }
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(ArcaneCyan.copy(alpha = 0.14f))
                                        .border(1.dp, ArcaneCyan.copy(alpha = 0.6f), CircleShape)
                                        .onGloballyPositioned { coords ->
                                            val pos = coords.positionInWindow()
                                            onPrevBoundsChanged(
                                                intArrayOf(
                                                    pos.x.roundToInt(),
                                                    pos.y.roundToInt(),
                                                    (pos.x + coords.size.width).roundToInt(),
                                                    (pos.y + coords.size.height).roundToInt()
                                                )
                                            )
                                        }
                                        .semantics {
                                            contentDescription = "Show previous comp"
                                            onClick(label = "Show previous comp") {
                                                onStepPeekComp(-1)
                                                true
                                            }
                                        }
                                        .testTag("overlay_peek_prev")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = null,
                                        tint = ArcaneCyan,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = peekNavLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MutedSlateText,
                                    maxLines = 1
                                )
                                DisposableEffect(Unit) {
                                    onDispose { onCycleBoundsChanged(null) }
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(ArcaneCyan.copy(alpha = 0.14f))
                                        .border(1.dp, ArcaneCyan.copy(alpha = 0.6f), CircleShape)
                                        .onGloballyPositioned { coords ->
                                            val pos = coords.positionInWindow()
                                            onCycleBoundsChanged(
                                                intArrayOf(
                                                    pos.x.roundToInt(),
                                                    pos.y.roundToInt(),
                                                    (pos.x + coords.size.width).roundToInt(),
                                                    (pos.y + coords.size.height).roundToInt()
                                                )
                                            )
                                        }
                                        .semantics {
                                            contentDescription = "Show next comp"
                                            onClick(label = "Show next comp") {
                                                onStepPeekComp(1)
                                                true
                                            }
                                        }
                                        .testTag("overlay_peek_cycle")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = ArcaneCyan,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                }
                }
            }
        }
    }
    if (presentation == OverlayPeekPresentation.MINIMISED && peekContent != null) {
        Spacer(Modifier.width(6.dp))
        // The pill reports its bounds like every other control: a
        // tap ON THE PILL re-expands the coach card (the
        // "expand_peek" region), while a tap on the bauble beside
        // it belongs to the panel cycle alone (bauble flow,
        // v1.0.271).
        DisposableEffect(Unit) {
            onDispose { onPillBoundsChanged(null) }
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = DeepSlate.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, peekTierColor.copy(alpha = 0.65f)),
            shadowElevation = 8.dp,
            modifier = Modifier
                .graphicsLayer {
                    alpha = clampOverlayOpacity(overlayOpacity).coerceAtLeast(0.85f)
                }
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    onPillBoundsChanged(
                        intArrayOf(
                            pos.x.roundToInt(),
                            pos.y.roundToInt(),
                            (pos.x + coords.size.width).roundToInt(),
                            (pos.y + coords.size.height).roundToInt()
                        )
                    )
                }
                .semantics {
                    contentDescription = "Show pinned comp card"
                    onClick(label = "Show pinned comp card") {
                        // Accessibility activation mirrors the
                        // physical pill tap region exactly: expand
                        // the card, never the panel cycle.
                        onPillTap()
                        true
                    }
                }
                .testTag("overlay_peek_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_forge_logo),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(16.dp).clip(CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(peekTierColor)
                )
                Text(
                    text = peekPillLabel(peekContent.title),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = BrightGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                peekComp?.levelGuideStages?.firstOrNull()?.levelLabel
                    ?.takeIf { it.isNotBlank() }?.let { stageLabel ->
                        Text(
                            text = "· $stageLabel",
                            fontSize = 10.sp,
                            color = MistText,
                            maxLines = 1
                        )
                    }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = BrightGold,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
    // No-comp state renders the BAUBLE ALONE (bauble flow,
    // v1.0.271). The no-comp Open pill that used to sit beside it
    // (dead-tap fix, Jordon 22 Dec 15:06) existed only because a
    // bauble tap could not open the panel under the old routing;
    // since 23 Dec 2026 11:03 the bauble tap IS the open control,
    // so the pill would just duplicate it.
    }
    // Unlock quest popover (mock 10): opened by tapping a locked-unit
    // row on the peek card; exact quest + level gate + holder advice,
    // rendered inside the bubble window so the game never loses focus.
    val questInfo = if (presentation == OverlayPeekPresentation.EXPANDED) {
        lockedInfos.firstOrNull { it.name == questUnitName }
    } else {
        null
    }
    if (questInfo != null && peekComp != null) {
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.width(
            resolvePeekWidthDp(
                configuration.screenWidthDp,
                configuration.screenHeightDp
            ).dp + OVERLAY_BAUBLE_TOUCH_TARGET_DP.dp + 6.dp
        )) {
            OverlayUnlockCard(
                info = questInfo,
                comp = peekComp,
                onClose = onCloseQuest
            )
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun OverlayDrawerContent(
    isOpen: Boolean,
    configVersion: Int,
    customWidthDp: Float?,
    customHeightDp: Float?,
    overlayOpacity: Float,
    onOpacityChanged: (Float) -> Unit,
    ghostMode: Boolean = false,
    autoHide: Boolean = false,
    onGhostModeChanged: (Boolean) -> Unit = {},
    onAutoHideChanged: (Boolean) -> Unit = {},
    allComps: List<MetaComp>,
    allChampions: List<ChampionTierEntry> = emptyList(),
    allItems: List<ItemTierEntry> = emptyList(),
    favoriteDocs: List<FavoriteCompDoc>,
    sessionState: OverlaySessionState,
    copiedCompId: String?,
    copyBannerMessage: String?,
    copyBannerIsError: Boolean,
    onSearchFocusChanged: (Boolean) -> Unit,
    windowOriginProvider: () -> Pair<Int, Int>,
    windowSizeProvider: () -> Pair<Float, Float>,
    densityProvider: () -> Float,
    onMoveExpandedWindow: (Int, Int) -> Unit,
    onResizeExpandedWindow: (Float?, Float?, Int?) -> Unit,
    onExtendFullWidth: () -> Unit,
    onResetExpandedSize: () -> Unit,
    onCloseDrawer: () -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: (MetaComp) -> Unit,
    onCopyCompCode: (MetaComp) -> Unit,
    // The session pin as the compositions may show it (v1.0.272):
    // the id of the comp pinned to the overlay this session, or
    // null. Read from the service's Compose-mirrored pin state, so
    // the pin toggles on the cards and in the detail pane stay live
    // as the pin changes — including pins set from the app.
    pinnedCompId: String? = null,
    onTogglePin: (MetaComp) -> Unit = {}
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val (defaultDrawerDims, sizeBounds) = remember(
        configVersion,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.orientation
    ) {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val bounds = resolveOverlayWindowBounds(windowManager = wm, resources = context.resources)
        val wDp = (bounds.usableWidthPx / bounds.density).roundToInt().takeIf { it > 0 } ?: configuration.screenWidthDp
        val hDp = (bounds.usableHeightPx / bounds.density).roundToInt().takeIf { it > 0 } ?: configuration.screenHeightDp
        computeOverlayDrawerDimensions(screenWidthDp = wDp, screenHeightDp = hDp) to
            resolveOverlaySizeBounds(screenWidthDp = wDp, screenHeightDp = hDp)
    }
    val (activeWidthDp, activeHeightDp) = clampOverlayCustomSize(
        customWidthDp = customWidthDp,
        customHeightDp = customHeightDp,
        defaultDims = defaultDrawerDims,
        bounds = sizeBounds
    )
    val effectiveFixedHeightDp = resolveEffectiveOverlayHeightDp(activeHeightDp, defaultDrawerDims)
    val drawerDims = OverlayDrawerDimensions(
        widthDp = activeWidthDp,
        maxHeightDp = effectiveFixedHeightDp ?: defaultDrawerDims.maxHeightDp,
        isLandscape = defaultDrawerDims.isLandscape,
        useSideDetailPane = activeWidthDp >= 480.dp,
        useTwoColumnCards = activeWidthDp >= 430.dp,
        useFixedDefaultHeight = defaultDrawerDims.useFixedDefaultHeight
    )
    val isCustomResized = customWidthDp != null || customHeightDp != null
    if (!isOpen) return
    val favoriteIds = remember(favoriteDocs) {
        favoriteDocs.map { it.compId.ifBlank { it.id } }.toSet()
    }
    val mergedAllComps = remember(allComps, favoriteDocs) {
        val byId = LinkedHashMap<String, MetaComp>()
        allComps.forEach { byId[it.id] = it }
        favoriteDocs.forEach { fav ->
            val fid = fav.compId.ifBlank { fav.id }
            if (!byId.containsKey(fid)) {
                byId[fid] = fav.toMetaComp()
            }
        }
        byId.values.toList()
    }

    // All user inputs and selected composition live in OverlaySessionState until full close
    val browseMode = sessionState.browseMode
    val envFilter = sessionState.envFilter
    val tierFilter = sessionState.tierFilter
    val selectedCompId = sessionState.selectedCompId
    val inspectedOverlayChampion = sessionState.inspectedChampion
    val expandedOverlayTiers = sessionState.expandedTiers

    val favoriteComps = remember(mergedAllComps, favoriteDocs, favoriteIds) {
        val matched = mergedAllComps.filter { favoriteIds.contains(it.id) }
        val extra = favoriteDocs
            .filter { doc -> matched.none { it.id == doc.compId || it.id == doc.id } }
            .map { it.toMetaComp() }
        matched + extra
    }

    val liveAllComps = remember(mergedAllComps) {
        mergedAllComps.filter { it.environment == TftEnvironment.LIVE }
    }
    val pbeAllComps = remember(mergedAllComps) {
        mergedAllComps.filter { it.environment == TftEnvironment.PBE }
    }
    val liveAllCompsByTier = remember(liveAllComps) {
        groupCompsByTier(liveAllComps)
    }
    val pbeAllCompsByTier = remember(pbeAllComps) {
        groupCompsByTier(pbeAllComps)
    }
    val liveFavoriteComps = remember(favoriteComps) {
        favoriteComps.filter { it.environment == TftEnvironment.LIVE }
    }
    val pbeFavoriteComps = remember(favoriteComps) {
        favoriteComps.filter { it.environment == TftEnvironment.PBE }
    }

    val envAllComps = if (envFilter == TftEnvironment.LIVE) liveAllComps else pbeAllComps
    val envFavoriteComps = if (envFilter == TftEnvironment.LIVE) liveFavoriteComps else pbeFavoriteComps
    val envCatalogItems = remember(allItems, envFilter) {
        allItems.filter { it.environment == envFilter }
    }
    val allCompsSearchIndex = remember(envAllComps, envCatalogItems) {
        OverlayArmySearchEngine.buildSearchIndex(envAllComps, envCatalogItems)
    }
    val favoriteCompsSearchIndex = remember(envFavoriteComps, envCatalogItems) {
        OverlayArmySearchEngine.buildSearchIndex(envFavoriteComps, envCatalogItems)
    }
    val championChoices = remember(envAllComps, allChampions, envFilter) {
        OverlayArmySearchEngine.extractChampionChoices(envAllComps, allChampions, envFilter)
    }
    val itemChoices = remember(envAllComps, envCatalogItems, envFilter) {
        OverlayArmySearchEngine.extractItemChoices(envAllComps, envCatalogItems, envFilter)
    }
    val traitChoices = remember(envAllComps) {
        OverlayArmySearchEngine.extractTraitChoices(envAllComps)
    }

    val envScopedCompsCount = envAllComps.size
    val envScopedFavoritesCount = envFavoriteComps.size

    val selectedChampions = sessionState.selectedChampions
    val selectedItems = sessionState.selectedItems
    val selectedTraits = sessionState.selectedTraits
    val isSortedByTrait = sessionState.isSortedByTrait
    val collapsedOverlayTraits = sessionState.collapsedTraits
    val finderQuery = sessionState.finderQuery
    val hasActiveArmyFilters = sessionState.hasActiveArmyFilters

    val isDefaultAllCompsView = browseMode == OverlayBrowseMode.ALL_COMPS &&
        tierFilter == null &&
        !hasActiveArmyFilters &&
        !isSortedByTrait

    val displayed = remember(
        isDefaultAllCompsView,
        envAllComps,
        allCompsSearchIndex,
        favoriteCompsSearchIndex,
        browseMode,
        tierFilter,
        selectedChampions,
        selectedItems,
        selectedTraits,
        isSortedByTrait,
        finderQuery
    ) {
        if (isDefaultAllCompsView) {
            envAllComps
        } else {
            val activeIndex = if (browseMode == OverlayBrowseMode.FAVORITES) {
                favoriteCompsSearchIndex
            } else {
                allCompsSearchIndex
            }
            OverlayArmySearchEngine.filterIndexedArmies(
                index = activeIndex,
                tierFilter = tierFilter,
                selectedChampions = selectedChampions,
                selectedItems = selectedItems,
                query = finderQuery,
                selectedTraits = selectedTraits,
                sortByTrait = isSortedByTrait
            )
        }
    }
    val displayedByTier = remember(isDefaultAllCompsView, envFilter, liveAllCompsByTier, pbeAllCompsByTier, displayed) {
        if (isDefaultAllCompsView) {
            if (envFilter == TftEnvironment.LIVE) liveAllCompsByTier else pbeAllCompsByTier
        } else {
            groupCompsByTier(displayed)
        }
    }
    val displayedByTrait = remember(isSortedByTrait, displayed) {
        if (isSortedByTrait) OverlayArmySearchEngine.groupCompsByPrimaryTrait(displayed) else emptyList()
    }
    val selectedComp = remember(displayed, mergedAllComps, selectedCompId) {
        if (selectedCompId == null) null
        else displayed.firstOrNull { it.id == selectedCompId }
            ?: mergedAllComps.firstOrNull { it.id == selectedCompId }
    }

    var moveStartOrigin by remember { mutableStateOf(0 to 0) }
    var moveStartRaw by remember { mutableStateOf(0f to 0f) }
    var resizeStartSize by remember { mutableStateOf(drawerDims.widthDp.value to drawerDims.maxHeightDp.value) }
    var resizeStartRaw by remember { mutableStateOf(0f to 0f) }

    val surfaceSizeModifier = if (effectiveFixedHeightDp != null) {
        Modifier
            .width(activeWidthDp)
            .height(effectiveFixedHeightDp)
    } else {
        Modifier
            .width(activeWidthDp)
            .heightIn(max = drawerDims.maxHeightDp)
    }

    val clampedOverlayOpacity = resolveOverlayTouchPolicy(
        isOpen = true,
        ghostMode = ghostMode,
        overlayOpacity = overlayOpacity
    ).drawerAlpha

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianVoid.copy(alpha = 0.98f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(listOf(BrightGold, SlateOutline, ArcaneCyan))
        ),
        shadowElevation = 18.dp,
        modifier = surfaceSizeModifier
            .graphicsLayer {
                alpha = clampedOverlayOpacity
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .testTag("overlay_expanded_drawer")
    ) {
        Box(
            modifier = if (effectiveFixedHeightDp != null) {
                Modifier.fillMaxWidth().fillMaxHeight()
            } else {
                Modifier.fillMaxWidth()
            }
        ) {
            Column(
                modifier = (if (effectiveFixedHeightDp != null) {
                    Modifier.fillMaxWidth().fillMaxHeight()
                } else {
                    Modifier.fillMaxWidth()
                })
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 12.dp
                    )
            ) {
                val inlineBrowseChips = drawerDims.widthDp >= 430.dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            moveStartOrigin = windowOriginProvider()
                                            moveStartRaw = event.rawX to event.rawY
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val dx = (event.rawX - moveStartRaw.first).roundToInt()
                                            val dy = (event.rawY - moveStartRaw.second).roundToInt()
                                            onMoveExpandedWindow(
                                                moveStartOrigin.first + dx,
                                                moveStartOrigin.second + dy
                                            )
                                            true
                                        }
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                                        else -> false
                                    }
                                }
                                .testTag("overlay_drag_move_header")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DragIndicator,
                                contentDescription = "Drag to move overlay",
                                tint = MutedSlateText,
                                modifier = Modifier.size(16.dp)
                            )
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = BrightGold,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Live Match",
                                style = MaterialTheme.typography.titleMedium,
                                color = MistText,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        if (inlineBrowseChips) {
                            OverlayEnvChip(
                                label = "${envFilter.label} ($envScopedCompsCount)",
                                selected = browseMode == OverlayBrowseMode.ALL_COMPS,
                                icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                                onClick = {
                                    sessionState.selectBrowseMode(OverlayBrowseMode.ALL_COMPS)
                                }
                            )
                            OverlayEnvChip(
                                label = "Favs ($envScopedFavoritesCount)",
                                selected = browseMode == OverlayBrowseMode.FAVORITES,
                                icon = Icons.Filled.Star,
                                onClick = {
                                    sessionState.selectBrowseMode(OverlayBrowseMode.FAVORITES)
                                }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val isAtFullWidth = activeWidthDp.value >= sizeBounds.maxWidthDp - 6f
                        IconButton(
                            onClick = {
                                if (isAtFullWidth) {
                                    val compactW = if (defaultDrawerDims.isLandscape) {
                                        defaultDrawerDims.widthDp.value
                                    } else {
                                        (sizeBounds.maxWidthDp * 0.62f)
                                            .coerceAtLeast(sizeBounds.minWidthDp)
                                    }
                                    onResizeExpandedWindow(compactW, customHeightDp, null)
                                } else {
                                    onExtendFullWidth()
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("overlay_extend_full_width_button")
                        ) {
                            Icon(
                                if (isAtFullWidth) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
                                contentDescription = if (isAtFullWidth) {
                                    "Compact overlay width"
                                } else {
                                    "Extend overlay across full device width"
                                },
                                tint = ArcaneCyan,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        if (isCustomResized) {
                            IconButton(
                                onClick = onResetExpandedSize,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("overlay_reset_size_button")
                            ) {
                                Icon(
                                    Icons.Default.RestartAlt,
                                    contentDescription = "Reset overlay to default landscape size",
                                    tint = BrightGold,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        val isOpacityCustom = abs(clampOverlayOpacity(overlayOpacity) - DEFAULT_OVERLAY_OPACITY) > 0.02f || ghostMode || autoHide
                        IconButton(
                            onClick = { sessionState.toggleOpacityControl() },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("overlay_opacity_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Opacity,
                                contentDescription = stringResource(R.string.overlay_opacity_toggle_desc),
                                tint = when {
                                    sessionState.isOpacityControlOpen -> BrightGold
                                    isOpacityCustom -> ArcaneCyan
                                    else -> MutedSlateText
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("overlay_refresh_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh comps & favorites", tint = ArcaneCyan, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = onCloseDrawer,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("overlay_minimize_bubble_button")
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close overlay drawer (keep bauble visible)", tint = MistText, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                AnimatedVisibility(visible = sessionState.isOpacityControlOpen) {
                    OverlayOpacityControlBar(
                        opacity = clampOverlayOpacity(overlayOpacity),
                        showPresets = drawerDims.widthDp >= 430.dp,
                        onOpacityChanged = onOpacityChanged,
                        onResetOpacity = { onOpacityChanged(DEFAULT_OVERLAY_OPACITY) },
                        ghostMode = ghostMode,
                        autoHide = autoHide,
                        onGhostModeChanged = onGhostModeChanged,
                        onAutoHideChanged = onAutoHideChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 4.dp)
                    )
                }

                        // A/C (20 Dec 2026): freshness line + offline/stale banner.
                        // Patch/games/update time come from the comps themselves;
                        // unknown values are named unknown, never invented.
                        if (selectedComp == null && envAllComps.isNotEmpty()) {
                            val freshPatch = envAllComps.map { it.patchTag }
                                .filter { it.isNotBlank() }
                                .groupingBy { it }.eachCount()
                                .maxByOrNull { it.value }?.key ?: "unknown"
                            val freshUpdated = envAllComps.maxOfOrNull { it.updatedAtMillis } ?: 0L
                            val freshGames = envAllComps.sumOf { it.games }
                            val isStale = freshUpdated <= 0L ||
                                System.currentTimeMillis() - freshUpdated > 6L * 60L * 60L * 1000L
                            Text(
                                text = if (isStale) {
                                    "Offline / stale — showing saved patch $freshPatch data, " +
                                        relAgoText(freshUpdated) + ". Tap refresh when back online."
                                } else {
                                    "Patch $freshPatch · " + relAgoText(freshUpdated) +
                                        if (freshGames > 0L) " · Match sample" else ""
                                },
                                fontSize = 11.sp,
                                fontWeight = if (isStale) FontWeight.Bold else FontWeight.Normal,
                                color = if (isStale) BrightGold else MutedSlateText,
                                maxLines = 2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp)
                                    .testTag("overlay_freshness_line")
                            )
                        }

                        // Compact single filter strip while browsing comps list
                        if (selectedComp == null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(top = 2.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!inlineBrowseChips) {
                                    OverlayEnvChip(
                                        label = "Comps ($envScopedCompsCount)",
                                        selected = browseMode == OverlayBrowseMode.ALL_COMPS,
                                        icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                                        onClick = {
                                            sessionState.selectBrowseMode(OverlayBrowseMode.ALL_COMPS)
                                        }
                                    )
                                    OverlayEnvChip(
                                        label = "Favs ($envScopedFavoritesCount)",
                                        selected = browseMode == OverlayBrowseMode.FAVORITES,
                                        icon = Icons.Filled.Star,
                                        onClick = {
                                            sessionState.selectBrowseMode(OverlayBrowseMode.FAVORITES)
                                        }
                                    )
                                }
                                OverlayEnvChip("LIVE", envFilter == TftEnvironment.LIVE, Icons.Default.Bolt) {
                                    sessionState.selectEnvironment(TftEnvironment.LIVE)
                                }
                                OverlayEnvChip("PBE", envFilter == TftEnvironment.PBE, Icons.Default.Science) {
                                    sessionState.selectEnvironment(TftEnvironment.PBE)
                                }
                                val activeFinderCount = sessionState.activeArmyFilterCount
                                val finderActive = sessionState.isArmyFinderOpen || activeFinderCount > 0 || isSortedByTrait
                                OverlayEnvChip(
                                    label = when {
                                        activeFinderCount > 0 -> "Find ($activeFinderCount)"
                                        isSortedByTrait -> "Find • Trait"
                                        else -> "Find"
                                    },
                                    selected = finderActive,
                                    icon = Icons.Default.Search,
                                    accentColor = when {
                                        activeFinderCount > 0 -> BrightGold
                                        isSortedByTrait -> MythicViolet
                                        else -> ArcaneCyan
                                    }
                                ) {
                                    if (sessionState.isArmyFinderOpen) {
                                        onSearchFocusChanged(false)
                                    }
                                    sessionState.toggleArmyFinder()
                                }
                                OverlayEnvChip(
                                    label = "From my start",
                                    selected = sessionState.isArmyFinderOpen,
                                    icon = Icons.Default.Search,
                                    accentColor = BrightGold
                                ) {
                                    sessionState.updateArmyFinderOpen(true)
                                }
                                TierRank.entries.forEach { t ->
                                    val tColor = when (t) {
                                        TierRank.S -> TierSColor
                                        TierRank.A -> TierAColor
                                        TierRank.B -> TierBColor
                                        TierRank.C -> TierCColor
                                        TierRank.X -> TierXColor
                                    }
                                    OverlayEnvChip(
                                        label = "${t.label}-Tier",
                                        selected = tierFilter == t,
                                        accentColor = tColor,
                                        icon = if (t == TierRank.S) Icons.Default.WorkspacePremium else null
                                    ) {
                                        sessionState.toggleTierFilter(t)
                                    }
                                }
                                if (isSortedByTrait && displayedByTrait.isNotEmpty()) {
                                    val allTraitKeys = displayedByTrait.map { OverlayArmySearchEngine.normalize(it.first) }.toSet()
                                    val anyOpen = allTraitKeys.any { !collapsedOverlayTraits.contains(it) }
                                    OverlayEnvChip(
                                        label = if (anyOpen) "Close All" else "Open All",
                                        selected = anyOpen,
                                        accentColor = MythicViolet
                                    ) {
                                        sessionState.setCollapsedTraits(
                                            if (anyOpen) allTraitKeys else emptySet()
                                        )
                                    }
                                } else if (displayedByTier.isNotEmpty() && !sessionState.hasActiveArmyFilters) {
                                    val anyOpen = displayedByTier.any { expandedOverlayTiers.contains(it.first) }
                                    OverlayEnvChip(
                                        label = if (anyOpen) "Close All" else "Open All",
                                        selected = anyOpen,
                                        accentColor = ArcaneCyan
                                    ) {
                                        sessionState.setExpandedTiers(
                                            if (anyOpen) emptySet()
                                            else displayedByTier.map { it.first }.toSet()
                                        )
                                    }
                                }
                            }
                            if (sessionState.hasActiveArmyFilters || isSortedByTrait) {
                                OverlayActiveArmyFiltersBar(
                                    selectedChampions = selectedChampions,
                                    selectedItems = selectedItems,
                                    selectedTraits = selectedTraits,
                                    sortByTrait = isSortedByTrait,
                                    finderQuery = finderQuery,
                                    matchedCount = displayed.size,
                                    environment = envFilter,
                                    onRemoveChampion = { sessionState.toggleSelectedChampion(it) },
                                    onRemoveItem = { sessionState.toggleSelectedItem(it) },
                                    onRemoveTrait = { sessionState.toggleSelectedTrait(it) },
                                    onClearSortByTrait = { sessionState.selectArmySortMode(OverlayArmySortMode.TIER) },
                                    onClearQuery = { sessionState.updateFinderQuery("") },
                                    onClearAll = {
                                        onSearchFocusChanged(false)
                                        sessionState.clearArmyFilters()
                                    },
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                            if (sessionState.isArmyFinderOpen) {
                                OverlayArmyFinderPanel(
                                    environment = envFilter,
                                    sessionState = sessionState,
                                    championChoices = championChoices,
                                    itemChoices = itemChoices,
                                    traitChoices = traitChoices,
                                    matchedArmiesCount = displayed.size,
                                    onSearchFocusChanged = onSearchFocusChanged,
                                    onClosePanel = {
                                        onSearchFocusChanged(false)
                                        sessionState.updateArmyFinderOpen(false)
                                    },
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                        } else {
                            Spacer(Modifier.height(6.dp))
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = effectiveFixedHeightDp != null)
                        ) {
                            val activeMode = browseMode
                            val activeEnv = envFilter
                            val activeOverlayChamp = inspectedOverlayChampion
                            if (activeOverlayChamp != null) {
                                val profile = remember(activeOverlayChamp, envFilter, allChampions, envAllComps, allItems) {
                                    resolveChampionDetailProfile(
                                        championName = activeOverlayChamp.first,
                                        environment = envFilter,
                                        champions = allChampions,
                                        comps = envAllComps,
                                        items = allItems,
                                        fallbackCost = activeOverlayChamp.second
                                    )
                                }
                                    val paneHeightModifier = if (effectiveFixedHeightDp != null) {
                                        Modifier.fillMaxHeight()
                                    } else {
                                        Modifier.heightIn(max = (drawerDims.maxHeightDp - 84.dp).coerceAtLeast(180.dp))
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = DeepSlate,
                                        border = BorderStroke(
                                            width = 1.4.dp,
                                            brush = Brush.linearGradient(listOf(BrightGold, ArcaneCyan))
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(paneHeightModifier)
                                            .testTag("overlay_champion_detail_pane")
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    onClick = { sessionState.closeChampionInspector() },
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = SlateElevated,
                                                    border = BorderStroke(1.dp, ArcaneCyan.copy(alpha = 0.65f)),
                                                    modifier = Modifier.testTag("overlay_champion_back_button")
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                            contentDescription = "Back",
                                                            tint = ArcaneCyan,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Text(
                                                            text = "Back",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = ArcaneCyan
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = "${profile.name} Inspector",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = BrightGold,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                IconButton(
                                                    onClick = { sessionState.closeChampionInspector() },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Close champion inspector",
                                                        tint = MutedSlateText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            val inspectorCatalog = rememberNativeCatalog()
                                            OverlayUnlockCard(
                                                info = inspectorCatalog?.unlockFor(profile.name),
                                                comp = selectedComp,
                                                onClose = null
                                            )
                                            ChampionDetailSheetContent(
                                                profile = profile,
                                                onClose = null,
                                                onSelectChampion = { nextName, nextCost ->
                                                    sessionState.inspectChampion(nextName, nextCost)
                                                },
                                                onOpenComp = { targetComp ->
                                                    sessionState.openCompInEnvironment(targetComp.id, targetComp.environment)
                                                }
                                            )
                                        }
                                    }
                                } else if (selectedComp != null) {
                                    val leftWeight = if (drawerDims.widthDp >= 600.dp) 0.49f else 0.46f
                                    val rightWeight = 1f - leftWeight
                                    val paneHeightModifier = if (effectiveFixedHeightDp != null) {
                                        Modifier.fillMaxHeight()
                                    } else {
                                        Modifier.heightIn(max = (drawerDims.maxHeightDp - 84.dp).coerceAtLeast(180.dp))
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (effectiveFixedHeightDp != null) Modifier.fillMaxHeight() else Modifier),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        OverlayCompLeftDetailPane(
                                            comp = selectedComp,
                                            isFavorite = favoriteIds.contains(selectedComp.id),
                                            isPinned = pinnedCompId == selectedComp.id,
                                            isCodeCopied = copiedCompId == selectedComp.id,
                                            champions = allChampions,
                                            allComps = envAllComps,
                                            initialScrollOffset = sessionState.detailScrollOffset,
                                            onScrollChanged = { sessionState.updateDetailScroll(it) },
                                            onCopyCode = { onCopyCompCode(selectedComp) },
                                            onToggleFavorite = { onToggleFavorite(selectedComp) },
                                            onTogglePin = { onTogglePin(selectedComp) },
                                            onBackToComps = { sessionState.selectComp(null) },
                                            onChampionClick = { unitName, cost ->
                                                sessionState.inspectChampion(unitName, cost)
                                            },
                                            modifier = Modifier
                                                .weight(leftWeight)
                                                .then(paneHeightModifier)
                                        )
                                        OverlayLevelGuideRightPane(
                                            comp = selectedComp,
                                            fillAvailableHeight = effectiveFixedHeightDp != null,
                                            onChampionClick = { unitName, cost ->
                                                sessionState.inspectChampion(unitName, cost)
                                            },
                                            modifier = Modifier
                                                .weight(rightWeight)
                                                .then(paneHeightModifier)
                                        )
                                    }
                                } else if (displayed.isEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(DeepSlate, RoundedCornerShape(12.dp))
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                sessionState.hasActiveArmyFilters ->
                                                    "No ${activeEnv.label} armies include all selected champions, items, or traits."
                                                activeMode == OverlayBrowseMode.FAVORITES ->
                                                    "No ${activeEnv.label} favorites yet. Tap the Star icon on any composition to add it."
                                                else ->
                                                    "No compositions match the active ${activeEnv.label} or tier filter."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MutedSlateText
                                        )
                                        if (sessionState.hasActiveArmyFilters || tierFilter != null) {
                                            Surface(
                                                onClick = {
                                                    onSearchFocusChanged(false)
                                                    sessionState.clearArmyFilters()
                                                    tierFilter?.let { sessionState.toggleTierFilter(it) }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                color = ArcaneCyan.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, ArcaneCyan.copy(alpha = 0.6f))
                                            ) {
                                                Text(
                                                    text = "Clear all filters",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ArcaneCyan,
                                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    val listState = rememberLazyListState(
                                        initialFirstVisibleItemIndex = sessionState.listScrollIndex,
                                        initialFirstVisibleItemScrollOffset = sessionState.listScrollOffset
                                    )
                                    LaunchedEffect(listState) {
                                        snapshotFlow {
                                            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                                        }.collect { (idx, off) ->
                                            sessionState.updateListScroll(idx, off)
                                        }
                                    }
                                    val useFullWidthTwoColGrid = drawerDims.widthDp >= 640.dp

                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (isSortedByTrait) {
                                            displayedByTrait.forEach { (traitName, traitComps) ->
                                                val traitKey = OverlayArmySearchEngine.normalize(traitName)
                                                val isTraitOpen = !collapsedOverlayTraits.contains(traitKey)
                                                item(
                                                    key = "overlay_trait_header_$traitKey",
                                                    contentType = "overlay_trait_header"
                                                ) {
                                                    OverlayTraitSubHeader(
                                                        traitName = traitName,
                                                        environment = activeEnv,
                                                        comps = traitComps,
                                                        expanded = isTraitOpen,
                                                        onClick = {
                                                            sessionState.toggleTraitExpanded(traitKey)
                                                        }
                                                    )
                                                }
                                                if (isTraitOpen) {
                                                    if (useFullWidthTwoColGrid) {
                                                        val rows = traitComps.chunked(2)
                                                        items(
                                                            items = rows,
                                                            key = { pair -> "trait_${traitKey}_row_${pair.joinToString("_") { it.id }}" },
                                                            contentType = { "overlay_comp_row" }
                                                        ) { rowComps ->
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                rowComps.forEach { comp ->
                                                                    val isFav = favoriteIds.contains(comp.id)
                                                                    OverlayCompCard(
                                                                        comp = comp,
                                                                        isFavorite = isFav,
                                                                        isCodeCopied = copiedCompId == comp.id,
                                                                        selected = false,
                                                                        expanded = false,
                                                                        opensInSidePane = true,
                                                                        useTwoColumnLayout = false,
                                                                        champions = allChampions,
                                                                        allComps = envAllComps,
                                                                        onCardClick = { sessionState.selectComp(comp.id) },
                                                                        onChampionClick = { unitName, cost ->
                                                                            sessionState.inspectChampion(unitName, cost)
                                                                        },
                                                                        onCopyCode = { onCopyCompCode(comp) },
                                                                        isPinned = pinnedCompId == comp.id,
                                                                        onToggleFavorite = { onToggleFavorite(comp) },
                                                                        onTogglePin = { onTogglePin(comp) },
                                                                        modifier = Modifier.weight(1f)
                                                                    )
                                                                }
                                                                if (rowComps.size == 1) {
                                                                    Spacer(Modifier.weight(1f))
                                                                }
                                                            }
                                                        }
                                                    } else {
                                                        items(
                                                            items = traitComps,
                                                            key = { "trait_${traitKey}_${it.id}" },
                                                            contentType = { "overlay_comp" }
                                                        ) { comp ->
                                                            val isFav = favoriteIds.contains(comp.id)
                                                            OverlayCompCard(
                                                                comp = comp,
                                                                isFavorite = isFav,
                                                                isCodeCopied = copiedCompId == comp.id,
                                                                selected = false,
                                                                expanded = false,
                                                                opensInSidePane = true,
                                                                useTwoColumnLayout = false,
                                                                champions = allChampions,
                                                                allComps = envAllComps,
                                                                onCardClick = { sessionState.selectComp(comp.id) },
                                                                onChampionClick = { unitName, cost ->
                                                                    sessionState.inspectChampion(unitName, cost)
                                                                },
                                                                onCopyCode = { onCopyCompCode(comp) },
                                                                isPinned = pinnedCompId == comp.id,
                                                                onToggleFavorite = { onToggleFavorite(comp) },
                                                                onTogglePin = { onTogglePin(comp) }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            displayedByTier.forEach { (tier, tierComps) ->
                                                val isTierOpen = sessionState.hasActiveArmyFilters || expandedOverlayTiers.contains(tier)
                                                item(
                                                    key = "overlay_tier_header_${tier.name}",
                                                    contentType = "overlay_tier_header"
                                                ) {
                                                    OverlayTierSubHeader(
                                                        tier = tier,
                                                        comps = tierComps,
                                                        expanded = isTierOpen,
                                                        onClick = {
                                                            sessionState.toggleTierExpanded(tier)
                                                        }
                                                    )
                                                }
                                                if (isTierOpen) {
                                                    if (useFullWidthTwoColGrid) {
                                                        val rows = tierComps.chunked(2)
                                                        items(
                                                            items = rows,
                                                            key = { pair -> "${tier.name}_row_${pair.joinToString("_") { it.id }}" },
                                                            contentType = { "overlay_comp_row" }
                                                        ) { rowComps ->
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                rowComps.forEach { comp ->
                                                                    val isFav = favoriteIds.contains(comp.id)
                                                                    OverlayCompCard(
                                                                        comp = comp,
                                                                        isFavorite = isFav,
                                                                        isCodeCopied = copiedCompId == comp.id,
                                                                        selected = false,
                                                                        expanded = false,
                                                                        opensInSidePane = true,
                                                                        useTwoColumnLayout = false,
                                                                        champions = allChampions,
                                                                        allComps = envAllComps,
                                                                        onCardClick = { sessionState.selectComp(comp.id) },
                                                                        onChampionClick = { unitName, cost ->
                                                                            sessionState.inspectChampion(unitName, cost)
                                                                        },
                                                                        onCopyCode = { onCopyCompCode(comp) },
                                                                        isPinned = pinnedCompId == comp.id,
                                                                        onToggleFavorite = { onToggleFavorite(comp) },
                                                                        onTogglePin = { onTogglePin(comp) },
                                                                        modifier = Modifier.weight(1f)
                                                                    )
                                                                }
                                                                if (rowComps.size == 1) {
                                                                    Spacer(Modifier.weight(1f))
                                                                }
                                                            }
                                                        }
                                                    } else {
                                                        items(
                                                            items = tierComps,
                                                            key = { "${tier.name}_${it.id}" },
                                                            contentType = { "overlay_comp" }
                                                        ) { comp ->
                                                            val isFav = favoriteIds.contains(comp.id)
                                                            OverlayCompCard(
                                                                comp = comp,
                                                                isFavorite = isFav,
                                                                isCodeCopied = copiedCompId == comp.id,
                                                                selected = false,
                                                                expanded = false,
                                                                opensInSidePane = true,
                                                                useTwoColumnLayout = false,
                                                                champions = allChampions,
                                                                allComps = envAllComps,
                                                                onCardClick = { sessionState.selectComp(comp.id) },
                                                                onChampionClick = { unitName, cost ->
                                                                    sessionState.inspectChampion(unitName, cost)
                                                                },
                                                                onCopyCode = { onCopyCompCode(comp) },
                                                                isPinned = pinnedCompId == comp.id,
                                                                onToggleFavorite = { onToggleFavorite(comp) },
                                                                onTogglePin = { onTogglePin(comp) }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                        }

                        AnimatedVisibility(visible = !copyBannerMessage.isNullOrBlank()) {
                            val bannerBg = if (copyBannerIsError) DeepSlate else DeepSlate
                            val bannerBorder = if (copyBannerIsError) BrightGold else ArcaneCyan
                            val bannerTextColor = if (copyBannerIsError) MistText else MistText
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = bannerBg,
                                border = BorderStroke(1.dp, bannerBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .testTag("overlay_copy_feedback_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (copyBannerIsError) Icons.Default.Warning else Icons.Default.Check,
                                        contentDescription = null,
                                        tint = bannerBorder,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = copyBannerMessage.orEmpty(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = bannerTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SlateElevated.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                .testTag("overlay_made_by_credits"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.made_by_credits),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = BrightGold
                            )
                            Text(
                                text = "Drag edge/corner to resize • ${drawerDims.widthDp.value.roundToInt()}×${drawerDims.maxHeightDp.value.roundToInt()}dp",
                                fontSize = 9.sp,
                                color = MutedSlateText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        }

                        // Left-edge horizontal resize grip (extends leftward across device width)
                        var leftResizeStartOriginX by remember { mutableIntStateOf(0) }
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(14.dp)
                                .height(76.dp)
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            leftResizeStartOriginX = windowOriginProvider().first
                                            resizeStartSize = windowSizeProvider()
                                            resizeStartRaw = event.rawX to event.rawY
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val d = densityProvider().coerceAtLeast(1f)
                                            val deltaRawX = event.rawX - resizeStartRaw.first
                                            val (nextW, nextX) = computeLeftEdgeResizeResult(
                                                startOriginX = leftResizeStartOriginX,
                                                startWidthDp = resizeStartSize.first,
                                                deltaRawX = deltaRawX,
                                                density = d,
                                                minLeftPx = 0,
                                                maxRightPx = Int.MAX_VALUE,
                                                bounds = sizeBounds
                                            )
                                            onResizeExpandedWindow(nextW, customHeightDp, nextX)
                                            true
                                        }
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                                        else -> false
                                    }
                                }
                                .testTag("overlay_resize_left_handle"),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 3.dp)
                                    .width(3.dp)
                                    .height(34.dp)
                                    .background(BrushedGold.copy(alpha = 0.72f), RoundedCornerShape(2.dp))
                            )
                        }

                        // Right-edge horizontal resize grip (extends rightward across device width)
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(14.dp)
                                .height(76.dp)
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            resizeStartSize = windowSizeProvider()
                                            resizeStartRaw = event.rawX to event.rawY
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val d = densityProvider().coerceAtLeast(1f)
                                            val nextW = resizeStartSize.first + (event.rawX - resizeStartRaw.first) / d
                                            onResizeExpandedWindow(nextW, customHeightDp, null)
                                            true
                                        }
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                                        else -> false
                                    }
                                }
                                .testTag("overlay_resize_right_handle"),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 3.dp)
                                    .width(3.dp)
                                    .height(34.dp)
                                    .background(BrushedGold.copy(alpha = 0.72f), RoundedCornerShape(2.dp))
                            )
                        }

                        // Bottom-edge vertical resize grip
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(12.dp)
                                .padding(horizontal = 44.dp)
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            resizeStartSize = windowSizeProvider()
                                            resizeStartRaw = event.rawX to event.rawY
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val d = densityProvider().coerceAtLeast(1f)
                                            val nextH = resizeStartSize.second + (event.rawY - resizeStartRaw.second) / d
                                            onResizeExpandedWindow(customWidthDp, nextH, null)
                                            true
                                        }
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                                        else -> false
                                    }
                                }
                                .testTag("overlay_resize_bottom_handle"),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(bottom = 3.dp)
                                    .width(42.dp)
                                    .height(3.dp)
                                    .background(BrushedGold.copy(alpha = 0.72f), RoundedCornerShape(2.dp))
                            )
                        }

                        // Bottom-right corner diagonal resize grip (width + height freely)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(30.dp)
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            resizeStartSize = windowSizeProvider()
                                            resizeStartRaw = event.rawX to event.rawY
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val d = densityProvider().coerceAtLeast(1f)
                                            val nextW = resizeStartSize.first + (event.rawX - resizeStartRaw.first) / d
                                            val nextH = resizeStartSize.second + (event.rawY - resizeStartRaw.second) / d
                                            onResizeExpandedWindow(nextW, nextH, null)
                                            true
                                        }
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                                        else -> false
                                    }
                                }
                                .testTag("overlay_resize_corner_handle"),
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .size(20.dp)
                                    .padding(end = 4.dp, bottom = 4.dp)
                            ) {
                                val w = size.width
                                val h = size.height
                                drawLine(
                                    color = ArcaneCyan,
                                    start = Offset(w * 0.25f, h),
                                    end = Offset(w, h * 0.25f),
                                    strokeWidth = 2.4f,
                                    cap = StrokeCap.Round
                                )
                                drawLine(
                                    color = BrightGold,
                                    start = Offset(w * 0.62f, h),
                                    end = Offset(w, h * 0.62f),
                                    strokeWidth = 2.4f,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
        }
    }
}

@Composable
private fun OverlayTierSubHeader(
    tier: TierRank,
    comps: List<MetaComp>,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tierColor = when (tier) {
        TierRank.S -> TierSColor
        TierRank.A -> TierAColor
        TierRank.B -> TierBColor
        TierRank.C -> TierCColor
        TierRank.X -> TierXColor
    }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "overlayTierChevron_${tier.name}"
    )
    val previewCarries = remember(comps) {
        comps.map { it.carryName }.filter { it.isNotBlank() }.distinct().take(3)
    }
    // Tier hierarchy (overlay visual pass, Jordon 22 Dec 2026): S
    // rows are the richest — strongest colour wash, full-strength
    // border, taller accent bar — and every lower tier steps down,
    // so the collapsed list reads in priority order at a glance.
    // X (unrated) sits mid-pack: visible, never dressed as premium.
    val washAlpha = when (tier) {
        TierRank.S -> if (expanded) 0.26f else 0.20f
        TierRank.A -> if (expanded) 0.20f else 0.14f
        TierRank.B -> if (expanded) 0.15f else 0.10f
        TierRank.C -> if (expanded) 0.10f else 0.06f
        TierRank.X -> if (expanded) 0.17f else 0.12f
    }
    val borderWidth = when (tier) {
        TierRank.S -> 1.4.dp
        TierRank.A -> 1.2.dp
        TierRank.B -> 1.dp
        TierRank.C -> 1.dp
        TierRank.X -> 1.1.dp
    }
    val borderAlpha = when (tier) {
        TierRank.S -> 1f
        TierRank.A -> 0.8f
        TierRank.B -> 0.62f
        TierRank.C -> 0.4f
        TierRank.X -> 0.7f
    }
    // The collapsed row names its top comp (the tier list is in
    // priority order) — the row used to be badge + count + dead
    // space, so the best army in the tier was invisible until the
    // row was opened.
    val topTitle = comps.firstOrNull()?.title?.takeIf { it.isNotBlank() }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (expanded) SlateElevated else DeepSlate,
        border = BorderStroke(
            width = borderWidth,
            color = tierColor.copy(alpha = if (expanded) 1f else borderAlpha)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("overlay_tier_header_${tier.label}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            tierColor.copy(alpha = washAlpha),
                            Color.Transparent
                        )
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (tier == TierRank.S) 4.dp else 3.dp)
                            .height(if (tier == TierRank.S) 28.dp else 22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(tierColor)
                    )
                    TierBadge(tier = tier)
                    Text(
                        text = "${comps.size} ${if (comps.size == 1) "Comp" else "Comps"}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MistText
                    )
                    if (!expanded && topTitle != null) {
                        Text(
                            text = topTitle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MutedSlateText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!expanded && previewCarries.isNotEmpty()) {
                        // Bigger stacked portraits (18dp -> 26dp):
                        // recognisable carries at a glance instead
                        // of a smudge of colour at the row's edge.
                        val stackW = (26 + (previewCarries.size - 1) * 17).dp
                        Box(
                            modifier = Modifier
                                .width(stackW)
                                .height(26.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            previewCarries.forEachIndexed { idx, carry ->
                                TftChampionAvatar(
                                    name = carry,
                                    cost = 4,
                                    isCarry = false,
                                    size = 26.dp,
                                    modifier = Modifier.offset(x = (idx * 17).dp)
                                )
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse ${tier.label}-Tier" else "Expand ${tier.label}-Tier",
                        tint = if (expanded) tierColor else MutedSlateText,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(rotation)
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayTraitSubHeader(
    traitName: String,
    environment: TftEnvironment,
    comps: List<MetaComp>,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = remember(traitName) { traitAccentColor(traitName) }
    val traitKey = remember(traitName) { OverlayArmySearchEngine.normalize(traitName) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "overlayTraitChevron_$traitKey"
    )
    val previewCarries = remember(comps) {
        comps.map { it.carryName }.filter { it.isNotBlank() }.distinct().take(3)
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (expanded) SlateElevated else DeepSlate,
        border = BorderStroke(
            width = if (expanded) 1.3.dp else 1.dp,
            color = if (expanded) accentColor else accentColor.copy(alpha = 0.45f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("overlay_trait_header_$traitKey")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            accentColor.copy(alpha = if (expanded) 0.18f else 0.08f),
                            Color.Transparent
                        )
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accentColor)
                    )
                    TftTraitIcon(
                        traitName = traitName,
                        environment = environment,
                        size = 18.dp
                    )
                    Text(
                        text = traitName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (expanded) MistText else MistText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "• ${comps.size} ${if (comps.size == 1) "Comp" else "Comps"}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!expanded && previewCarries.isNotEmpty()) {
                        val stackW = (20 + (previewCarries.size - 1) * 12).dp
                        Box(
                            modifier = Modifier
                                .width(stackW)
                                .height(20.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            previewCarries.forEachIndexed { idx, carry ->
                                TftChampionAvatar(
                                    name = carry,
                                    cost = 4,
                                    isCarry = false,
                                    size = 18.dp,
                                    environment = environment,
                                    modifier = Modifier.offset(x = (idx * 12).dp)
                                )
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse $traitName trait group" else "Expand $traitName trait group",
                        tint = if (expanded) accentColor else MutedSlateText,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(rotation)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverlayCompLeftDetailPane(
    comp: MetaComp,
    isFavorite: Boolean,
    // The explicit session-pin toggle (v1.0.272): this comp IS the
    // overlay's session pin when isPinned is true; the pin button
    // beside the star pins/unpins it. Selection and the star never
    // pin — this button is the panel's Pin to Overlay.
    isPinned: Boolean = false,
    isCodeCopied: Boolean = false,
    champions: List<ChampionTierEntry> = emptyList(),
    allComps: List<MetaComp> = emptyList(),
    initialScrollOffset: Int = 0,
    onScrollChanged: (Int) -> Unit = {},
    onCopyCode: () -> Unit = {},
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit = {},
    onBackToComps: () -> Unit,
    onChampionClick: ((String, Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState(initial = initialScrollOffset)
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.value }.collect { offset ->
            onScrollChanged(offset)
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DeepSlate,
        border = BorderStroke(
            width = 1.4.dp,
            brush = Brush.linearGradient(listOf(BrightGold, ArcaneCyan))
        ),
        modifier = modifier.testTag("overlay_left_comp_pane")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onBackToComps,
                    shape = RoundedCornerShape(8.dp),
                    color = SlateElevated,
                    border = BorderStroke(1.dp, ArcaneCyan.copy(alpha = 0.65f)),
                    modifier = Modifier.testTag("overlay_detail_back_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to compositions list",
                            tint = ArcaneCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Comps",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ArcaneCyan
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OverlayCopyCodeButton(
                        compTitle = comp.title,
                        copied = isCodeCopied,
                        onClick = onCopyCode,
                        testTag = "overlay_detail_copy_code_${comp.id}"
                    )
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overlay_detail_pin_${comp.id}")
                    ) {
                        Icon(
                            imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "Unpin from overlay" else "Pin to overlay",
                            tint = if (isPinned) ArcaneCyan else MutedSlateText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overlay_detail_fav_${comp.id}")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = if (isFavorite) BrightGold else MutedSlateText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onBackToComps,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overlay_detail_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close composition details",
                            tint = MutedSlateText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Text(
                text = "Team Planner code copies champions only — items and augments stay in this guide.",
                fontSize = 10.sp,
                color = MutedSlateText
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TierBadge(tier = comp.tier)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = comp.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MistText,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${comp.playstyle} • " +
                            (if (comp.hasRealStats) {
                                "Avg ${String.format(Locale.US, "%.2f", comp.avgPlacement)} • Top 4 ${String.format(Locale.US, "%.1f", comp.top4Rate)}%"
                            } else {
                                "Stats forming"
                            }) + " • ${compTrustText(comp)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (comp.environment == TftEnvironment.PBE) PbePurple else ArcaneCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (comp.traits.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    comp.traits.take(6).forEach { trait ->
                        TftTraitChip(traitLabel = trait, environment = comp.environment)
                    }
                }
            }

            // B (20 Dec 2026): Standard/Mirror/Carry-side hex variants,
            // unlock path, buff/nerf chips, honest-numbers labels.
            var hexMode by remember(comp.id) { mutableStateOf("normal") }
            val carryPlacement = comp.hexPlacements.firstOrNull { it.isCarry }
                ?: comp.hexPlacements.firstOrNull { it.unitName.equals(comp.carryName, true) }
            val mirrored = when (hexMode) {
                "mirror" -> true
                "carry-left" -> (carryPlacement?.col ?: 3) > 3
                "carry-right" -> (carryPlacement?.col ?: 3) < 3
                else -> false
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "normal" to "Standard", "mirror" to "Mirror",
                    "carry-left" to "Carry left", "carry-right" to "Carry right"
                ).forEach { (mode, label) ->
                    OverlayEnvChip(label, hexMode == mode) { hexMode = mode }
                }
            }
            Text(
                text = "Mirror / carry-side swaps left and right only — same units, same rows. " +
                    "Use the side that puts your carry away from the enemy carry. [Calculated]",
                fontSize = 10.sp,
                color = MutedSlateText
            )
            // Lock awareness (Jordon 22 Dec 2026): the overlay never
            // passed lock data down, so locked units were unbadged on
            // the board and roster and tapping one did nothing. Same
            // guides unlock data as the app; tapping a locked unit
            // opens its unlock card right here in the overlay.
            val detailCatalog = rememberNativeCatalog()
            val lockedUnits = remember(comp.id, detailCatalog) {
                if (detailCatalog == null) {
                    emptySet()
                } else {
                    (comp.hexPlacements.map { it.unitName } + comp.coreUnits)
                        .distinct()
                        .filter { detailCatalog.unlockFor(it) != null }
                        .toSet()
                }
            }
            var unlockPopupInfo by remember(comp.id) { mutableStateOf<UnlockInfo?>(null) }
            TftInteractiveHexBoard(
                comp = if (mirrored) {
                    comp.copy(hexPlacements = comp.hexPlacements.map { it.copy(col = 6 - it.col) })
                } else {
                    comp
                },
                champions = champions,
                onChampionClick = onChampionClick,
                compact = true,
                lockedUnits = lockedUnits,
                onLockedUnitTap = { unit ->
                    unlockPopupInfo = detailCatalog?.unlockFor(unit.unitName)
                }
            )
            unlockPopupInfo?.let { info ->
                OverlayUnlockCard(
                    info = info,
                    comp = comp,
                    onClose = { unlockPopupInfo = null }
                )
            }
            OverlayProofSections(comp = comp)

            CompFullBoardRosterSection(
                comp = comp,
                champions = champions,
                allComps = allComps,
                onChampionClick = onChampionClick,
                compact = true,
                lockedUnits = lockedUnits,
                onLockedUnitClick = { name ->
                    unlockPopupInfo = detailCatalog?.unlockFor(name)
                }
            )

            if (comp.augmentPriorities.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Recommended Augments",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = BrightGold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        comp.augmentPriorities.forEach { aug ->
                            TftAugmentChip(augmentName = aug, compact = true, environment = comp.environment)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayLevelGuideRightPane(
    comp: MetaComp,
    fillAvailableHeight: Boolean,
    onChampionClick: ((String, Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DeepSlate,
        border = BorderStroke(
            width = 1.4.dp,
            brush = Brush.linearGradient(listOf(ArcaneCyan, BrightGold))
        ),
        modifier = modifier.testTag("overlay_right_level_guide_pane")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillAvailableHeight) Modifier.fillMaxHeight() else Modifier)
                .verticalScroll(scrollState)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompLevelTransitionGuideSection(
                comp = comp,
                onChampionClick = onChampionClick,
                compact = true
            )
            // Stage coach accounts for locks: if a stage fields a
            // locked unit, say who holds its items until it unlocks.
            val guideCatalog = rememberNativeCatalog()
            val guideLocked = remember(comp.id, guideCatalog) {
                if (guideCatalog == null) {
                    emptyList()
                } else {
                    (comp.hexPlacements.map { it.unitName } + comp.coreUnits)
                        .distinct()
                        .mapNotNull { guideCatalog.unlockFor(it) }
                }
            }
            overlayStageLockLine(comp, guideLocked)?.let { line ->
                Text(
                    text = line,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = BrightGold,
                    modifier = Modifier.testTag("overlay_stage_lock_line")
                )
            }
            OverlayConditionalLines(comp)
        }
    }
}

@Composable
private fun OverlayConditionalLines(comp: MetaComp) {
    val catalog = rememberNativeCatalog()
    val lines = conditionalLogicLines(
        comp = comp,
        unitTraits = { name ->
            val arr = catalog?.champion(name)?.optJSONArray("traits")
            if (arr == null) emptyList() else List(arr.length()) { arr.optString(it) }
        },
        isArtifact = { name -> catalog?.item(name)?.optBoolean("artifact") == true }
    )
    if (lines.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 6.dp).testTag("overlay_conditional_lines")
    ) {
        Text(
            text = "If you get it — conditional calls",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = BrightGold
        )
        lines.forEach { (condition, action) ->
            Text(
                text = "$condition: $action",
                fontSize = 11.sp,
                color = MistText,
                lineHeight = 15.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverlayCompCard(
    comp: MetaComp,
    isFavorite: Boolean,
    // The explicit session-pin toggle (v1.0.272), same contract as
    // the detail pane's: isPinned marks the session-pinned comp,
    // the pin button pins/unpins it. A card tap still only selects.
    isPinned: Boolean = false,
    isCodeCopied: Boolean = false,
    selected: Boolean = false,
    expanded: Boolean,
    opensInSidePane: Boolean = false,
    useTwoColumnLayout: Boolean = false,
    champions: List<ChampionTierEntry> = emptyList(),
    allComps: List<MetaComp> = emptyList(),
    onCardClick: () -> Unit,
    onChampionClick: ((String, Int) -> Unit)? = null,
    onCopyCode: () -> Unit = {},
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SlateElevated else DeepSlate,
        border = BorderStroke(
            width = if (selected) 1.6.dp else if (isFavorite) 1.3.dp else 1.dp,
            color = when {
                selected -> ArcaneCyan
                isFavorite -> BrushedGold.copy(alpha = 0.85f)
                else -> SlateOutline
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .clickable(onClick = onCardClick)
            .testTag("overlay_comp_${comp.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = comp.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MistText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${comp.tier.label}-Tier • ${compTrustText(comp)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (comp.environment == TftEnvironment.PBE) PbePurple else ArcaneCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    OverlayCopyCodeButton(
                        compTitle = comp.title,
                        copied = isCodeCopied,
                        onClick = onCopyCode,
                        testTag = "overlay_copy_code_${comp.id}"
                    )
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overlay_pin_${comp.id}")
                    ) {
                        Icon(
                            imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "Unpin from overlay" else "Pin to overlay",
                            tint = if (isPinned) ArcaneCyan else MutedSlateText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overlay_fav_${comp.id}")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = if (isFavorite) BrightGold else MutedSlateText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = "Carry: ${comp.carryName} • ${comp.playstyle} • " +
                    if (comp.hasRealStats) {
                        "Avg ${String.format(Locale.US, "%.2f", comp.avgPlacement)} • Top 4 ${String.format(Locale.US, "%.1f", comp.top4Rate)}%"
                    } else {
                        "Stats forming"
                    },
                style = MaterialTheme.typography.bodySmall,
                color = BrightGold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            if (comp.traits.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    comp.traits.take(4).forEach { trait ->
                        TftTraitChip(traitLabel = trait, environment = comp.environment)
                    }
                }
            }
            OverlayCardProofLine(comp = comp)

            if (!expanded) {
                Spacer(Modifier.height(5.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val sortedUnits = remember(comp.coreUnits, comp.hexPlacements, comp.environment) {
                        sortCompUnitsByCostAscending(comp)
                    }
                    sortedUnits.forEach { unit ->
                        val isCarryUnit = unit.equals(comp.carryName, ignoreCase = true)
                        val unitCost = resolveCompUnitCost(unit, comp)
                        TftChampionTile(
                            name = unit,
                            cost = unitCost,
                            isCarry = isCarryUnit,
                            size = 34.dp,
                            labelFontSize = 10.sp,
                            environment = comp.environment,
                            onClick = onChampionClick?.let { cb -> { cb(unit, unitCost) } }
                        )
                    }
                }
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                if (useTwoColumnLayout) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1.05f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TftInteractiveHexBoard(
                                comp = comp,
                                champions = champions,
                                onChampionClick = onChampionClick,
                                compact = true
                            )
                            CompFullBoardRosterSection(
                                comp = comp,
                                champions = champions,
                                allComps = allComps,
                                onChampionClick = onChampionClick,
                                compact = true
                            )
                            if (comp.augmentPriorities.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    comp.augmentPriorities.take(3).forEach { aug ->
                                        TftAugmentChip(augmentName = aug, compact = true, environment = comp.environment)
                                    }
                                }
                            }
                        }
                        CompLevelTransitionGuideSection(
                            comp = comp,
                            champions = champions,
                            onChampionClick = onChampionClick,
                            compact = true,
                            modifier = Modifier.weight(0.95f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TftInteractiveHexBoard(
                            comp = comp,
                            champions = champions,
                            onChampionClick = onChampionClick,
                            compact = true
                        )
                        CompFullBoardRosterSection(
                            comp = comp,
                            champions = champions,
                            allComps = allComps,
                            onChampionClick = onChampionClick,
                            compact = true
                        )
                        CompLevelTransitionGuideSection(
                            comp = comp,
                            champions = champions,
                            onChampionClick = onChampionClick,
                            compact = true
                        )
                        OverlayConditionalLines(comp)
                        if (comp.augmentPriorities.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                comp.augmentPriorities.take(3).forEach { aug ->
                                    TftAugmentChip(augmentName = aug, compact = true, environment = comp.environment)
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = if (opensInSidePane) {
                        "Tap card for Unit Items (Left) & Level Guide (Right) →"
                    } else {
                        "Tap card for Full Board Roster, Unit Items & Level Guide"
                    },
                    fontSize = 9.sp,
                    color = MutedSlateText,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun OverlayCopyCodeButton(
    compTitle: String,
    copied: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val accent = if (copied) ArcaneCyan else ArcaneCyan
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = if (copied) 0.24f else 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (copied) 0.95f else 0.65f)),
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                contentDescription = if (copied) {
                    "Copied TFT Team Planner code for $compTitle"
                } else {
                    "Copy TFT Team Planner code for $compTitle"
                },
                tint = accent,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = if (copied) "Copied" else "Code",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun OverlayEnvChip(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    accentColor: Color = BrightGold,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) accentColor.copy(alpha = 0.24f) else SlateElevated,
        border = BorderStroke(1.dp, if (selected) accentColor else SlateOutline),
        // Slimmed (visual pass, Jordon 22 Dec 2026): the chip row is
        // once-per-game controls — 48dp min height ate vertical
        // space the comp list needs. 40dp keeps a comfortable tap
        // target in the drawer window (children receive touches
        // here, unlike the bubble window).
        modifier = Modifier.defaultMinSize(minHeight = 40.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) accentColor else MutedSlateText,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) accentColor else MutedSlateText,
                maxLines = 1
            )
        }
    }
}


@Composable
private fun OverlayOpacityControlBar(
    opacity: Float,
    showPresets: Boolean,
    onOpacityChanged: (Float) -> Unit,
    onResetOpacity: () -> Unit,
    modifier: Modifier = Modifier,
    ghostMode: Boolean = false,
    autoHide: Boolean = false,
    onGhostModeChanged: (Boolean) -> Unit = {},
    onAutoHideChanged: (Boolean) -> Unit = {}
) {
    val percent = (clampOverlayOpacity(opacity) * 100f).roundToInt()
    val sliderDesc = stringResource(R.string.overlay_opacity_slider_desc)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = DeepSlate.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, ArcaneCyan.copy(alpha = 0.45f)),
        modifier = modifier.testTag("overlay_opacity_panel")
    ) {
      Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Opacity,
                contentDescription = null,
                tint = BrightGold,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = stringResource(R.string.overlay_opacity_label),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MistText,
                maxLines = 1
            )
            Text(
                text = "$percent%",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ArcaneCyan,
                maxLines = 1,
                modifier = Modifier
                    .width(34.dp)
                    .testTag("overlay_opacity_value")
            )
            Slider(
                value = clampOverlayOpacity(opacity),
                onValueChange = { onOpacityChanged(it) },
                valueRange = MIN_OVERLAY_OPACITY..MAX_OVERLAY_OPACITY,
                colors = SliderDefaults.colors(
                    thumbColor = BrightGold,
                    activeTrackColor = ArcaneCyan,
                    inactiveTrackColor = SlateOutline
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .semantics { contentDescription = "$sliderDesc: $percent%" }
                    .testTag("overlay_opacity_slider")
            )
            if (showPresets) {
                OverlayOpacityPresetChip(
                    label = "50%",
                    selected = abs(opacity - 0.50f) < 0.03f,
                    onClick = { onOpacityChanged(0.50f) },
                    testTag = "overlay_opacity_preset_50"
                )
                OverlayOpacityPresetChip(
                    label = "100%",
                    selected = abs(opacity - 1.0f) < 0.03f,
                    onClick = { onOpacityChanged(1.0f) },
                    testTag = "overlay_opacity_preset_100"
                )
            }
            if (abs(opacity - DEFAULT_OVERLAY_OPACITY) > 0.02f) {
                IconButton(
                    onClick = onResetOpacity,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("overlay_opacity_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = stringResource(R.string.overlay_opacity_reset_desc),
                        tint = BrightGold,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OverlayOpacityPresetChip(
                label = if (ghostMode) "👻 Ghost on — tap bubble to exit" else "👻 Ghost (click-through)",
                selected = ghostMode,
                onClick = { onGhostModeChanged(!ghostMode) },
                testTag = "overlay_ghost_toggle"
            )
            OverlayOpacityPresetChip(
                label = if (autoHide) "⏱ Auto-hide on (45s)" else "⏱ Auto-hide",
                selected = autoHide,
                onClick = { onAutoHideChanged(!autoHide) },
                testTag = "overlay_auto_hide_toggle"
            )
        }
        Text(
            text = "Ghost fades the panel and lets taps through to the game; it " +
                "auto-hides after 20s. The bubble always stays tappable.",
            fontSize = 10.5.sp,
            color = MutedSlateText,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
        )
      }
    }
}

@Composable
private fun OverlayOpacityPresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(7.dp),
        color = if (selected) ArcaneCyan.copy(alpha = 0.22f) else SlateElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) ArcaneCyan else SlateOutline.copy(alpha = 0.7f)
        ),
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag(testTag)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) ArcaneCyan else MutedSlateText,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}


/* Compact unlock card shown inside the overlay when a locked unit
   is tapped (board, roster) or inspected: exact quest + level gate +
   until-they-unlock holder advice, same guides data and wording as
   the app's unlock popup. Renders nothing for unlocked champions. */
@Composable
private fun OverlayUnlockCard(
    info: UnlockInfo?,
    comp: MetaComp?,
    onClose: (() -> Unit)?
) {
    if (info == null) return
    val catalog = rememberNativeCatalog()
    val holder = remember(info.name, comp?.id, catalog) {
        val c = comp ?: return@remember null
        val lockedNames = if (catalog == null) {
            setOf(info.name)
        } else {
            (c.hexPlacements.map { it.unitName } + c.coreUnits)
                .distinct()
                .filter { catalog.unlockFor(it) != null }
                .toSet()
        }
        overlayLockHolder(c, lockedNames)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DeepSlate,
        border = BorderStroke(1.2.dp, BrightGold.copy(alpha = 0.8f)),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("overlay_unlock_card_${info.name}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "🔓 ${info.name} — how to unlock",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = BrightGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onClose != null) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        onClick = onClose,
                        shape = CircleShape,
                        color = SlateElevated,
                        border = BorderStroke(1.dp, SlateOutline),
                        modifier = Modifier.size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close unlock card",
                                tint = MistText,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
            Text(
                text = "${info.condition} " +
                    (info.level?.let { "Level $it required." } ?: "No level gate.") +
                    " [Riot fact]",
                fontSize = 11.sp,
                color = MistText,
                lineHeight = 15.sp
            )
            Text(
                text = if (holder != null) {
                    "Until it unlocks: hold its items on $holder, then swap across. [Curated]"
                } else {
                    "Until it unlocks: field your strongest shop units and hold items " +
                        "on a temporary holder, then swap across. [Curated]"
                },
                fontSize = 11.sp,
                color = MistText,
                lineHeight = 15.sp
            )
        }
    }
}

/* ---- Overlay A+B proof sections (20 Dec 2026) ----
   Reads the same guides/patch-diff data as the app screens via
   rememberNativeCatalog; nothing invented, no augment win-rates. */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverlayCardProofLine(comp: MetaComp) {
    val catalog = rememberNativeCatalog() ?: return
    val names = (comp.hexPlacements.map { it.unitName } + comp.coreUnits).distinct()
    val locked = names.mapNotNull { catalog.unlockFor(it) }
    val (patchKey, chips) = catalog.patchChipsFor(comp)
    if (locked.isEmpty() && chips.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 5.dp)
    ) {
        if (locked.isNotEmpty()) {
            Text(
                text = "🔓 Locked: " + locked.joinToString(", ") { u ->
                    u.name + (u.level?.let { " (Lv $it)" } ?: "")
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = BrightGold,
                maxLines = 2
            )
        }
        if (chips.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                chips.forEach { (subject, isBuff) ->
                    Text(
                        text = if (isBuff) "▲ Buffed: $subject" else "▼ Nerfed: $subject",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isBuff) ArcaneCyan else NerfCrimson,
                        maxLines = 1
                    )
                }
                if (patchKey.isNotBlank()) {
                    Text(
                        text = "$patchKey balance",
                        fontSize = 10.sp,
                        color = MutedSlateText,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverlayProofSections(comp: MetaComp) {
    val catalog = rememberNativeCatalog()
    val names = (comp.hexPlacements.map { it.unitName } + comp.coreUnits).distinct()
    val locked = catalog?.let { d -> names.mapNotNull { d.unlockFor(it) } }.orEmpty()
    val (patchKey, chips) = if (catalog == null) {
        "" to emptyList()
    } else {
        catalog.patchChipsFor(comp)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (chips.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                chips.forEach { (subject, isBuff) ->
                    Text(
                        text = if (isBuff) "▲ Buffed: $subject" else "▼ Nerfed: $subject",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isBuff) ArcaneCyan else NerfCrimson,
                        maxLines = 1
                    )
                }
                if (patchKey.isNotBlank()) {
                    Text(
                        text = "$patchKey balance",
                        fontSize = 10.sp,
                        color = MutedSlateText,
                        maxLines = 1
                    )
                }
            }
        }
        Text(
            text = "🔓 Unlock path" +
                if (locked.isNotEmpty()) " — ${locked.size} locked unit" +
                    if (locked.size == 1) "" else "s" else "",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = BrightGold
        )
        when {
            catalog == null -> Text(
                text = "Unlock data is still loading.",
                fontSize = 11.sp, color = MutedSlateText
            )
            locked.isEmpty() -> Text(
                text = "No unlockable units in this comp — every unit can be bought " +
                    "from the shop as normal. [Riot fact]",
                fontSize = 11.sp, color = MistText
            )
            else -> {
                locked.forEach { u ->
                    Text(
                        text = "🔓 ${u.name}: ${u.condition} " +
                            (u.level?.let { "Level $it required." } ?: "No level gate.") +
                            " [Riot fact]",
                        fontSize = 11.sp, color = MistText
                    )
                }
                val subs = comp.earlyUnits
                    .filter { catalog.unlockFor(it) == null }.distinct()
                Text(
                    text = "Until they unlock: " + if (subs.isNotEmpty()) {
                        "field the opener — ${subs.joinToString(", ")} — and hold items " +
                            "on the opener holder, then swap across. [Curated]"
                    } else {
                        "field your strongest shop units and hold items on a temporary " +
                            "holder, then swap across. [Curated]"
                    },
                    fontSize = 11.sp, color = MistText
                )
            }
        }
        Text(
            text = "Honest numbers",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = BrightGold
        )
        Text(
            text = "[Match sample] " + if (comp.hasRealStats) {
                "${comp.games} games, patch ${comp.patchTag.ifBlank { "unknown" }}, " +
                    relAgoText(comp.updatedAtMillis) + "."
            } else {
                "no ranked games behind this guide yet — stats forming, so no figures are shown."
            },
            fontSize = 11.sp, color = MistText
        )
        Text(
            text = "[Calculated] Tier is calculated from avg place. " +
                "[Curated] Board, items, augments and level guide are curated guidance. " +
                "[Riot fact] Unlock quests, level gates and patch changes are Riot's stated facts. " +
                "Augments carry no win-rates here — that data does not exist, so none is invented.",
            fontSize = 11.sp, color = MistText
        )
    }
}
