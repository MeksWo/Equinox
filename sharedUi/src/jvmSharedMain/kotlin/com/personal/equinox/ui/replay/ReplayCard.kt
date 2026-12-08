package com.personal.equinox.ui.replay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.equinox.sharedui.resources.*
import com.personal.equinox.ui.player.MeshGradientBackground
import com.personal.equinox.ui.player.rememberArtworkColors
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

/**
 * Equinox Vinyl Sleeve Replay Card.
 *
 * Presents one headline listening fact (minutes, top artist, song, or album) as
 * an editorial matte record-sleeve card with an emerging etched obsidian vinyl
 * disc on the trailing edge, directly echoing Equinox's X-Vinyl and Eclipse
 * identity rather than a wallet credit card.
 */
@Composable
fun OrbitSleeveCard(
    label: String,
    value: String,
    detail: String?,
    artworkUrl: String?,
    /** Listener label; empty falls back to the localized default. */
    holder: String,
    /** `MM/YY`, or null when unavailable. */
    memberSince: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkColors(artworkUrl)
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .aspectRatio(CARD_RATIO)
            .shadow(6.dp, CardShape, clip = false)
            .clip(CardShape)
            .background(Color(0xFF0E0E12))
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), CardShape)
            .clickable(onClick = onClick),
    ) {
        // Still artwork-lit backdrop, muted into matte obsidian so typography pops.
        MeshGradientBackground(
            palette = palette,
            trackKey = artworkUrl ?: label,
            blurRadius = 38.dp,
            animated = false,
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color(0xFF0A0A0E).copy(alpha = 0.78f),
                        0.58f to Color(0xFF0C0C11).copy(alpha = 0.56f),
                        1.0f to Color(0xFF060608).copy(alpha = 0.74f),
                    ),
                ),
        )
        // Etched Equinox Vinyl Record disc peeking out from the right edge of the sleeve.
        Canvas(Modifier.fillMaxSize()) {
            val discRadius = size.height * 0.58f
            val cx = size.width * 0.94f
            val cy = size.height * 0.54f
            val center = Offset(cx, cy)

            // Outer obsidian vinyl body.
            drawCircle(
                color = Color(0xFF070709).copy(alpha = 0.72f),
                radius = discRadius,
                center = center,
            )
            // Subtle vinyl specular edge.
            drawCircle(
                color = Color.White.copy(alpha = 0.16f),
                radius = discRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
            // Micro-grooves concentric to the record center.
            for (step in listOf(0.86f, 0.74f, 0.62f, 0.50f)) {
                drawCircle(
                    color = Color.White.copy(alpha = if (step == 0.74f) 0.08f else 0.045f),
                    radius = discRadius * step,
                    center = center,
                    style = Stroke(width = 0.75.dp.toPx()),
                )
            }
            // Inner Eclipse center label ring tinted subtly by active accent.
            drawCircle(
                color = accent.copy(alpha = 0.28f),
                radius = discRadius * 0.30f,
                center = center,
                style = Stroke(width = 1.4.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = discRadius * 0.08f,
                center = center,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            // Left-anchored Equinox wordmark + quiet descriptor tag.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(0.84f),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.94f),
                    modifier = Modifier
                        .height(17.dp)
                        .aspectRatio(800f / 479f),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.85f)),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(Res.string.your_listening_experience),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W500,
                    letterSpacing = 0.3.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.weight(1f))

            // Primary display stat constrained away from the vinyl disc center.
            Column(Modifier.fillMaxWidth(0.74f)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 31.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.W700,
                        letterSpacing = (-0.6).sp,
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.W500,
                        letterSpacing = 0.2.sp,
                    ),
                    color = Color.White.copy(alpha = 0.74f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(12.dp))

            // Restrained Eclipse Horizon hairline dividing stat from listener footer.
            Canvas(
                modifier = Modifier
                    .fillMaxWidth(0.58f)
                    .height(6.dp),
            ) {
                val r = 2.2.dp.toPx()
                val cy = size.height / 2f
                drawCircle(
                    color = accent.copy(alpha = 0.85f),
                    radius = r,
                    center = Offset(r, cy),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
                val lineStart = r * 2f + 4.dp.toPx()
                if (lineStart < size.width) {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            0f to accent.copy(alpha = 0.50f),
                            1f to Color.Transparent,
                            startX = lineStart,
                            endX = size.width,
                        ),
                        start = Offset(lineStart, cy),
                        end = Offset(size.width, cy),
                        strokeWidth = 0.9.dp.toPx(),
                    )
                }
            }

            Spacer(Modifier.weight(0.45f))

            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(0.84f),
            ) {
                val listenerName = holder.ifBlank { stringResource(Res.string.default_replay_holder) }
                val metaLine = buildString {
                    append(listenerName)
                    if (!detail.isNullOrBlank()) {
                        append(" · ")
                        append(detail)
                    }
                    if (!memberSince.isNullOrBlank()) {
                        append(" · ")
                        append(memberSince)
                    }
                }
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.W500,
                        letterSpacing = 0.2.sp,
                    ),
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * A rank badge. Number one is the accent; the rest are quiet, because a chart
 * where every position shouts has no first place.
 */
@Composable
fun RankBadge(rank: Int, accent: Color, modifier: Modifier = Modifier) {
    Text(
        text = rank.toString(),
        style = if (rank == 1) {
            MaterialTheme.typography.titleLarge
        } else {
            MaterialTheme.typography.titleMedium
        },
        fontWeight = FontWeight.W700,
        color = if (rank == 1) accent else Color.White.copy(alpha = 0.45f),
        modifier = modifier.width(28.dp),
    )
}

/**
 * A stand-in cover for a row that has no artwork, coloured stably from the label.
 */
@Composable
fun InitialTile(text: String, size: Dp, shape: Shape) {
    val hue = (text.hashCode().toFloat() % 360f + 360f) % 360f
    val color = Color.hsl(hue, 0.55f, 0.45f)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.take(1).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.W700,
            color = Color.White,
        )
    }
}

private val CardShape = RoundedCornerShape(18.dp)

/** Sleek editorial vinyl-sleeve card aspect ratio (distinct from ISO 85.6x54mm credit cards). */
private const val CARD_RATIO = 1.68f
