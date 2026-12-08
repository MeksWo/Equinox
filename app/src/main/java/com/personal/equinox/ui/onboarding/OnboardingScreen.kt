package com.personal.equinox.ui.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.equinox.R
import com.personal.equinox.sharedui.resources.Res
import com.personal.equinox.sharedui.resources.ic_google_g
import com.personal.equinox.sharedui.resources.ic_logo
import org.jetbrains.compose.resources.painterResource

/**
 * Single-screen welcome: sign in to YouTube Music with Google or skip straight
 * to browsing. Finishes automatically once signed in.
 */
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    /** Opens the Google sign-in. The caller finishes onboarding once it lands. */
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(signedIn) {
        if (signedIn) onFinish()
    }

    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF14141A),
                    0.48f to Color(0xFF0A0A0E),
                    1f to Color(0xFF050507),
                ),
            ),
    ) {
        // Static Equinox Obsidian & Platinum Eclipse Ring geometry (no neon cycling gradient).
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.82f
            val cy = size.height * 0.34f
            val baseR = size.minDimension * 0.42f
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = baseR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.4.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.14f),
                radius = baseR * 0.68f,
                center = Offset(cx - 18.dp.toPx(), cy + 8.dp.toPx()),
                style = Stroke(width = 1.8.dp.toPx()),
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.12f), Color.Transparent),
                ),
                start = Offset(0f, cy),
                end = Offset(size.width, cy),
                strokeWidth = 0.75.dp.toPx(),
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 28.dp),
            ) {
                Spacer(Modifier.height(56.dp))
                Image(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .height(34.dp)
                        .aspectRatio(800f / 479f),
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.onboarding_title),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 40.sp,
                        lineHeight = 44.sp,
                        letterSpacing = (-1.2).sp,
                    ),
                    color = Color.White,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.onboarding_connect_body),
                    style = MaterialTheme.typography.bodyLarge,
                    fontSize = 17.sp,
                    lineHeight = 23.sp,
                    color = Color.White.copy(alpha = 0.78f),
                )

                Spacer(Modifier.weight(1f))

                PillButton(
                    label = stringResource(R.string.onboarding_sign_in_google),
                    onClick = onSignIn,
                    primary = true,
                    leading = {
                        Image(
                            painter = painterResource(Res.drawable.ic_google_g),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
                Spacer(Modifier.height(12.dp))
                PillButton(
                    label = stringResource(R.string.onboarding_skip_sign_in),
                    onClick = onFinish,
                    primary = false,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PillButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "pillScale")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.4f, tween(180), label = "pillAlpha")
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontSize = 17.sp,
            fontWeight = FontWeight.W700,
            color = if (primary) Color.Black else Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
