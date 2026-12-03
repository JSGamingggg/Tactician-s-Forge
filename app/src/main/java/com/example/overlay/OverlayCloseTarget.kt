package com.example.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.MistText
import com.example.ui.theme.NerfCrimson
import com.example.ui.theme.ObsidianVoid
import kotlin.math.hypot

internal const val OVERLAY_CLOSE_TARGET_SIZE_DP = 64
internal const val OVERLAY_CLOSE_TARGET_BOTTOM_MARGIN_DP = 24
internal const val OVERLAY_CLOSE_ZONE_HIT_RADIUS_DP = 76
internal const val OVERLAY_CLOSE_STRIP_HEIGHT_DP = 156

internal data class OverlayCloseTargetGeometry(
    val centerXPx: Float,
    val centerYPx: Float,
    val hitRadiusPx: Float
)

/**
 * Computes the screen-space center and hit radius of the bottom drag-to-close target,
 * aligned to the usable display bounds so it stays centered in both portrait and landscape
 * and respects navigation bars and display cutouts.
 */
internal fun computeOverlayCloseTargetGeometry(
    bounds: OverlayWindowBounds,
    targetSizeDp: Int = OVERLAY_CLOSE_TARGET_SIZE_DP,
    bottomMarginDp: Int = OVERLAY_CLOSE_TARGET_BOTTOM_MARGIN_DP,
    hitRadiusDp: Int = OVERLAY_CLOSE_ZONE_HIT_RADIUS_DP
): OverlayCloseTargetGeometry {
    val density = bounds.density.coerceAtLeast(1f)
    val targetSizePx = targetSizeDp * density
    val bottomMarginPx = bottomMarginDp * density
    val hitRadiusPx = hitRadiusDp * density
    val centerXPx = bounds.safeLeftPx + (bounds.usableWidthPx / 2f)
    val centerYPx = (bounds.heightPx - bounds.safeBottomPx - bottomMarginPx - (targetSizePx / 2f))
        .coerceAtLeast(bounds.safeTopPx.toFloat())
    return OverlayCloseTargetGeometry(
        centerXPx = centerXPx,
        centerYPx = centerYPx,
        hitRadiusPx = hitRadiusPx
    )
}

/**
 * Returns true when the floating bauble's center enters the bottom drag-to-close zone.
 */
internal fun isBaubleInCloseZone(
    bubbleLeftPx: Int,
    bubbleTopPx: Int,
    bubbleWidthPx: Int,
    bubbleHeightPx: Int,
    bounds: OverlayWindowBounds,
    targetSizeDp: Int = OVERLAY_CLOSE_TARGET_SIZE_DP,
    bottomMarginDp: Int = OVERLAY_CLOSE_TARGET_BOTTOM_MARGIN_DP,
    hitRadiusDp: Int = OVERLAY_CLOSE_ZONE_HIT_RADIUS_DP
): Boolean {
    val safeW = bubbleWidthPx.coerceAtLeast(1)
    val safeH = bubbleHeightPx.coerceAtLeast(1)
    val baubleCenterX = bubbleLeftPx + (safeW / 2f)
    val baubleCenterY = bubbleTopPx + (safeH / 2f)
    val target = computeOverlayCloseTargetGeometry(
        bounds = bounds,
        targetSizeDp = targetSizeDp,
        bottomMarginDp = bottomMarginDp,
        hitRadiusDp = hitRadiusDp
    )
    return hypot(baubleCenterX - target.centerXPx, baubleCenterY - target.centerYPx) <= target.hitRadiusPx
}

@Composable
internal fun OverlayCloseDropZone(
    isVisible: Boolean,
    isHovering: Boolean,
    bottomInsetDp: Dp,
    modifier: Modifier = Modifier
) {
    val closeDesc = stringResource(R.string.overlay_close_target_desc)
    val promptText = if (isHovering) {
        stringResource(R.string.overlay_release_to_close)
    } else {
        stringResource(R.string.overlay_drag_to_close)
    }

    val targetScale by animateFloatAsState(
        targetValue = if (isHovering) 1.16f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "overlayCloseTargetScale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isHovering) {
            NerfCrimson.copy(alpha = 0.96f)
        } else {
            ObsidianVoid.copy(alpha = 0.90f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "overlayCloseTargetContainerColor"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isHovering) Color.White.copy(alpha = 0.92f) else NerfCrimson.copy(alpha = 0.85f),
        animationSpec = tween(durationMillis = 150),
        label = "overlayCloseTargetBorderColor"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isHovering) Color.White else NerfCrimson,
        animationSpec = tween(durationMillis = 150),
        label = "overlayCloseTargetIconTint"
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (isHovering) 0.36f else 0.14f,
        animationSpec = tween(durationMillis = 160),
        label = "overlayCloseTargetHaloAlpha"
    )

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(animationSpec = tween(durationMillis = 150)) +
            slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                initialOffsetY = { it / 2 }
            ),
        exit = fadeOut(animationSpec = tween(durationMillis = 140)) +
            slideOutVertically(
                animationSpec = tween(durationMillis = 140),
                targetOffsetY = { it / 2 }
            ),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            if (isHovering) {
                                NerfCrimson.copy(alpha = 0.24f)
                            } else {
                                ObsidianVoid.copy(alpha = 0.56f)
                            },
                            if (isHovering) {
                                ObsidianVoid.copy(alpha = 0.86f)
                            } else {
                                ObsidianVoid.copy(alpha = 0.80f)
                            }
                        )
                    )
                )
                .padding(bottom = bottomInsetDp + OVERLAY_CLOSE_TARGET_BOTTOM_MARGIN_DP.dp)
                .testTag("overlay_bottom_close_zone")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isHovering) {
                        NerfCrimson.copy(alpha = 0.92f)
                    } else {
                        ObsidianVoid.copy(alpha = 0.86f)
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isHovering) Color.White.copy(alpha = 0.72f) else NerfCrimson.copy(alpha = 0.55f)
                    )
                ) {
                    Text(
                        text = promptText,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp
                        ),
                        color = if (isHovering) Color.White else MistText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(OVERLAY_CLOSE_TARGET_SIZE_DP.dp)
                        .graphicsLayer {
                            scaleX = targetScale
                            scaleY = targetScale
                        }
                        .semantics { contentDescription = closeDesc }
                        .testTag("overlay_bottom_close_target")
                ) {
                    // Subtle outer halo ring for unmistakable drop affordance
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        NerfCrimson.copy(alpha = haloAlpha),
                                        Color.Transparent
                                    )
                                ),
                                shape = CircleShape
                            )
                    )
                    Surface(
                        shape = CircleShape,
                        color = containerColor,
                        border = BorderStroke(
                            width = if (isHovering) 2.5.dp else 1.75.dp,
                            color = borderColor
                        ),
                        shadowElevation = if (isHovering) 12.dp else 6.dp,
                        modifier = Modifier.size((OVERLAY_CLOSE_TARGET_SIZE_DP - 8).dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
