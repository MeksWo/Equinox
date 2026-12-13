package com.personal.equinox.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.equinox.desktop.data.DesktopColorTheme
import com.personal.equinox.desktop.data.DesktopFont
import com.personal.equinox.desktop.data.DesktopThemeMode

private val MonochromeDarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    background = Color(0xFF09090D),
    onBackground = Color(0xFFFAFAFC),
    surface = Color(0xFF121216),
    onSurface = Color(0xFFFAFAFC),
    surfaceVariant = Color(0xFF1E1E24),
    onSurfaceVariant = Color(0xFF9A9AA3),
    outline = Color(0xFF2E2E36),
)

private val MonochromeLightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    background = Color(0xFFF6F6F9),
    onBackground = Color(0xFF0A0A0D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0A0A0D),
    surfaceVariant = Color(0xFFEBEBF0),
    onSurfaceVariant = Color(0xFF63636B),
    outline = Color(0xFFDADAE0),
)

private val MidnightDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF001E2B),
    background = Color(0xFF070B14),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF0D1424),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF162038),
    onSurfaceVariant = Color(0xFF889BB8),
    outline = Color(0xFF1E2D4A),
)

private val MidnightLightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    background = Color(0xFFF0F6FC),
    onBackground = Color(0xFF0A1428),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2ECF8),
    onSurfaceVariant = Color(0xFF556987),
    outline = Color(0xFFCBD8E8),
)

private val EmeraldDarkColors = darkColorScheme(
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF002114),
    background = Color(0xFF060F0A),
    onBackground = Color(0xFFE2F0E7),
    surface = Color(0xFF0C1D14),
    onSurface = Color(0xFFF0FDF4),
    surfaceVariant = Color(0xFF142E20),
    onSurfaceVariant = Color(0xFF82A691),
    outline = Color(0xFF1B3D2B),
)

private val EmeraldLightColors = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color.White,
    background = Color(0xFFF0FDF4),
    onBackground = Color(0xFF062817),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F291E),
    surfaceVariant = Color(0xFFDCFCE7),
    onSurfaceVariant = Color(0xFF4B6E59),
    outline = Color(0xFFC2E8D2),
)

private val AmberDarkColors = darkColorScheme(
    primary = Color(0xFFF59E0B),
    onPrimary = Color(0xFF261600),
    background = Color(0xFF100B06),
    onBackground = Color(0xFFFDF0E2),
    surface = Color(0xFF1C130B),
    onSurface = Color(0xFFFFFBEB),
    surfaceVariant = Color(0xFF2A1E12),
    onSurfaceVariant = Color(0xFFA6907C),
    outline = Color(0xFF3D2C1B),
)

private val AmberLightColors = lightColorScheme(
    primary = Color(0xFFD97706),
    onPrimary = Color.White,
    background = Color(0xFFFFFBEB),
    onBackground = Color(0xFF291804),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF241505),
    surfaceVariant = Color(0xFFFEF3C7),
    onSurfaceVariant = Color(0xFF78624C),
    outline = Color(0xFFEAD8B8),
)

private val NeonDarkColors = darkColorScheme(
    primary = Color(0xFFC084FC),
    onPrimary = Color(0xFF23003F),
    background = Color(0xFF0D061A),
    onBackground = Color(0xFFF3E8FF),
    surface = Color(0xFF170D2D),
    onSurface = Color(0xFFFAF5FF),
    surfaceVariant = Color(0xFF251644),
    onSurfaceVariant = Color(0xFFA28CB8),
    outline = Color(0xFF372261),
)

private val NeonLightColors = lightColorScheme(
    primary = Color(0xFF9333EA),
    onPrimary = Color.White,
    background = Color(0xFFFAF5FF),
    onBackground = Color(0xFF1E0A38),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF200B3B),
    surfaceVariant = Color(0xFFF3E8FF),
    onSurfaceVariant = Color(0xFF6B5384),
    outline = Color(0xFFDDD0F0),
)

private val CrimsonDarkColors = darkColorScheme(
    primary = Color(0xFFF43F5E),
    onPrimary = Color(0xFF2E0007),
    background = Color(0xFF120507),
    onBackground = Color(0xFFFEE2E2),
    surface = Color(0xFF1F090D),
    onSurface = Color(0xFFFFF1F2),
    surfaceVariant = Color(0xFF331218),
    onSurfaceVariant = Color(0xFFA88288),
    outline = Color(0xFF4C1D24),
)

private val CrimsonLightColors = lightColorScheme(
    primary = Color(0xFFE11D48),
    onPrimary = Color.White,
    background = Color(0xFFFFF1F2),
    onBackground = Color(0xFF26050B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2B0A12),
    surfaceVariant = Color(0xFFFFE4E6),
    onSurfaceVariant = Color(0xFF7D5058),
    outline = Color(0xFFF2CCD1),
)

fun DesktopColorTheme.swatchColor(darkTheme: Boolean): Color = when (this) {
    DesktopColorTheme.MONOCHROME -> if (darkTheme) Color.White else Color.Black
    DesktopColorTheme.MIDNIGHT -> if (darkTheme) Color(0xFF38BDF8) else Color(0xFF0284C7)
    DesktopColorTheme.EMERALD -> if (darkTheme) Color(0xFF10B981) else Color(0xFF059669)
    DesktopColorTheme.AMBER -> if (darkTheme) Color(0xFFF59E0B) else Color(0xFFD97706)
    DesktopColorTheme.NEON -> if (darkTheme) Color(0xFFC084FC) else Color(0xFF9333EA)
    DesktopColorTheme.CRIMSON -> if (darkTheme) Color(0xFFF43F5E) else Color(0xFFE11D48)
}

val DesktopSpaceGrotesk = FontFamily(
    Font("fonts/space_grotesk_medium.ttf", FontWeight.W500),
    Font("fonts/space_grotesk_semibold.ttf", FontWeight.W600),
    Font("fonts/space_grotesk_bold.ttf", FontWeight.W700),
    Font("fonts/space_grotesk_bold.ttf", FontWeight.W800),
)

val DesktopInter = FontFamily(
    Font("fonts/inter_regular.ttf", FontWeight.W400),
    Font("fonts/inter_medium.ttf", FontWeight.W500),
    Font("fonts/inter_semibold.ttf", FontWeight.W600),
    Font("fonts/inter_bold.ttf", FontWeight.W700),
    Font("fonts/inter_extrabold.ttf", FontWeight.W800),
)

private val EquinoxDesktopTypography = Typography(
    displayLarge = TextStyle(fontFamily = DesktopSpaceGrotesk, fontWeight = FontWeight.W700, fontSize = 30.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontFamily = DesktopSpaceGrotesk, fontWeight = FontWeight.W700, fontSize = 26.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = DesktopSpaceGrotesk, fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = DesktopSpaceGrotesk, fontWeight = FontWeight.W600, fontSize = 18.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W600, fontSize = 15.sp, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W600, fontSize = 13.sp),
    bodyLarge = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W400, fontSize = 15.sp),
    bodyMedium = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W400, fontSize = 13.5.sp),
    bodySmall = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W400, fontSize = 12.sp),
    labelLarge = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W600, fontSize = 13.5.sp),
    labelMedium = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = DesktopInter, fontWeight = FontWeight.W600, fontSize = 11.sp),
)

private val ClassicDesktopTypography = EquinoxDesktopTypography.copy(
    displayLarge = EquinoxDesktopTypography.displayLarge.copy(fontFamily = DesktopInter),
    headlineLarge = EquinoxDesktopTypography.headlineLarge.copy(fontFamily = DesktopInter),
    headlineMedium = EquinoxDesktopTypography.headlineMedium.copy(fontFamily = DesktopInter),
    titleLarge = EquinoxDesktopTypography.titleLarge.copy(fontFamily = DesktopInter),
)

@Composable
fun EquinoxDesktopTheme(
    themeMode: DesktopThemeMode,
    colorTheme: DesktopColorTheme,
    font: DesktopFont,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        DesktopThemeMode.DARK -> true
        DesktopThemeMode.LIGHT -> false
        DesktopThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = when (colorTheme) {
        DesktopColorTheme.MONOCHROME -> if (darkTheme) MonochromeDarkColors else MonochromeLightColors
        DesktopColorTheme.MIDNIGHT -> if (darkTheme) MidnightDarkColors else MidnightLightColors
        DesktopColorTheme.EMERALD -> if (darkTheme) EmeraldDarkColors else EmeraldLightColors
        DesktopColorTheme.AMBER -> if (darkTheme) AmberDarkColors else AmberLightColors
        DesktopColorTheme.NEON -> if (darkTheme) NeonDarkColors else NeonLightColors
        DesktopColorTheme.CRIMSON -> if (darkTheme) CrimsonDarkColors else CrimsonLightColors
    }
    MaterialTheme(
        colorScheme = colors,
        typography = if (font == DesktopFont.CLASSIC) ClassicDesktopTypography else EquinoxDesktopTypography,
        content = content,
    )
}

/** Signature Equinox Eclipse Horizon architectural rule (`o ---------`). */
@Composable
fun EclipseHorizonRule(
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp),
    ) {
        val r = 3.2.dp.toPx()
        val cy = size.height / 2f
        drawCircle(
            color = accent.copy(alpha = 0.85f),
            radius = r,
            center = Offset(r + 1.dp.toPx(), cy),
            style = Stroke(width = 1.4.dp.toPx()),
        )
        val startX = r * 2f + 10.dp.toPx()
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(accent.copy(alpha = 0.42f), Color.Transparent),
                startX = startX,
                endX = size.width,
            ),
            start = Offset(startX, cy),
            end = Offset(size.width, cy),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
