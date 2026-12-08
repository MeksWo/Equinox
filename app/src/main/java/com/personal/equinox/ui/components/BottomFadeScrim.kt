package com.personal.equinox.ui.components

import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseInQuad
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * The fade run above the solid system navigation-bar inset when the tab bar
 * stands alone. Reaches full opacity at the top edge of the system nav bar so
 * scrolled titles never bleed behind 3-button Android navigation icons.
 */
private val FADE_HEIGHT = 132.dp

/**
 * Taller fade run once the mini player is stacked on top of the tab bar.
 */
private val FADE_HEIGHT_WITH_MINI_PLAYER = 204.dp

/**
 * How many colour stops the ramp is cut into to avoid 8-bit gradient banding.
 */
private const val STOPS = 16

@Composable
fun BottomFadeScrim(
    modifier: Modifier = Modifier,
    withMiniPlayer: Boolean = false,
    /**
     * Keeps the system navigation bar inset (gesture or 3-button bar) filled
     * solid [pageColor] so feed text never bleeds behind system nav buttons.
     * Pass false when reusing this scrim inverted at the top of the screen.
     */
    solidNavBarInset: Boolean = true,
    /**
     * The colour to fade in — whatever the page is painting at the foot of the
     * screen. The theme's background on a tab, and on a detail page the tint
     * its wash has settled into down here rather than the wash itself.
     */
    pageColor: Color = MaterialTheme.colorScheme.background,
) {
    val inset = floatingBarInsets.asPaddingValues().calculateBottomPadding()
    val fadeHeight by animateDpAsState(
        targetValue = if (withMiniPlayer) FADE_HEIGHT_WITH_MINI_PLAYER else FADE_HEIGHT,
        animationSpec = tween(220),
        label = "bottomScrimHeight",
    )

    val brush = remember(pageColor, solidNavBarInset) {
        val curve = if (solidNavBarInset) EaseInQuad else EaseInCubic
        Brush.verticalGradient(
            colorStops = Array(STOPS) { i ->
                val t = i / (STOPS - 1f)
                t to pageColor.copy(alpha = curve.transform(t))
            },
        )
    }

    if (solidNavBarInset) {
        Column(modifier = modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(fadeHeight)
                    .background(brush),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(inset)
                    .background(pageColor),
            )
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(inset + fadeHeight)
                .background(brush),
        )
    }
}

/**
 * How far above the floating bars the page stops taking touches. A tap that
 * just misses the top of the mini player belongs to it, not to whatever row
 * the feed happens to have scrolled under there.
 */
private val TAP_GUARD_MARGIN = 8.dp

/**
 * A dead strip across the foot of the screen, as tall as the floating bars
 * plus [TAP_GUARD_MARGIN], so a thumb that misses a tab or the mini player
 * lands on nothing rather than on a song or an album passing under the bars —
 * which played it, or opened it, out of a tap meant for the bar.
 *
 * Drawn after the page and before the bars, so the bars still take their own
 * touches and the page gets none here. Full width, gaps included: the space
 * beside the pill and between the bars is where a near miss lands. Scrolls
 * started on the strip are swallowed too — the page scrolls from anywhere
 * above it — which is how a tab bar behaves on iOS as well.
 *
 * Only the bottom: the fade at the top, over the status bar, guards nothing.
 *
 * [barsHeight] is read in layout only. The glass bar changes height on every
 * frame of its fold, and read in composition that would recompose the whole
 * app root along with it.
 */
@Composable
fun FloatingBarsTapGuard(
    barsHeight: () -> Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val bars = barsHeight()
                val height = if (bars <= 0) 0 else (bars + TAP_GUARD_MARGIN.roundToPx())
                val placeable = measurable.measure(
                    Constraints.fixed(
                        width = constraints.maxWidth,
                        height = height.coerceAtMost(constraints.maxHeight),
                    ),
                )
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .pointerInput(Unit) {
                // Being hit at all is what keeps the page underneath from
                // being hit. Consumed as well, so nothing above it in the tree
                // reads a tap out of it either.
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
    )
}
