package com.personal.equinox.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.personal.equinox.R
import com.personal.equinox.data.settings.AppFont
import com.personal.equinox.data.settings.ColorTheme

// Equinox rose-red accent kept for semantic destructive or highlight badges.
val AccentRed = Color(0xFFE11D48)

// 1. Monochrome (Equinox Smoked Obsidian)
private val MonochromeDarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    background = Color.Black,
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

// 2. Midnight Ocean (Deep Sapphire / Cyan Blue)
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

// 3. Emerald Forest (Nordic Jade / Electric Mint)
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

// 4. Sunset Amber (Cyber Gold / Flame)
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

// 5. Cyber Neon (Electric Violet / Orchid)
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

// 6. Crimson Ruby (Cherry Obsidian / Crimson Red)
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

fun ColorTheme.accentColor(darkTheme: Boolean): Color = when (this) {
    ColorTheme.MONOCHROME -> if (darkTheme) Color.White else Color.Black
    ColorTheme.MIDNIGHT -> if (darkTheme) Color(0xFF38BDF8) else Color(0xFF0284C7)
    ColorTheme.EMERALD -> if (darkTheme) Color(0xFF10B981) else Color(0xFF059669)
    ColorTheme.AMBER -> if (darkTheme) Color(0xFFF59E0B) else Color(0xFFD97706)
    ColorTheme.NEON -> if (darkTheme) Color(0xFFC084FC) else Color(0xFF9333EA)
    ColorTheme.CRIMSON -> if (darkTheme) Color(0xFFF43F5E) else Color(0xFFE11D48)
}

fun ColorTheme.previewBackground(darkTheme: Boolean): Color = when (this) {
    ColorTheme.MONOCHROME -> if (darkTheme) Color(0xFF141416) else Color(0xFFE5E5EA)
    ColorTheme.MIDNIGHT -> if (darkTheme) Color(0xFF0F1A2E) else Color(0xFFD6E4F0)
    ColorTheme.EMERALD -> if (darkTheme) Color(0xFF0F261A) else Color(0xFFCEEBD9)
    ColorTheme.AMBER -> if (darkTheme) Color(0xFF261A10) else Color(0xFFF5E4C4)
    ColorTheme.NEON -> if (darkTheme) Color(0xFF201338) else Color(0xFFE8DCF5)
    ColorTheme.CRIMSON -> if (darkTheme) Color(0xFF291015) else Color(0xFFF5D3D8)
}

fun ColorTheme.titleRes(): Int = when (this) {
    ColorTheme.MONOCHROME -> R.string.theme_monochrome
    ColorTheme.MIDNIGHT -> R.string.theme_midnight
    ColorTheme.EMERALD -> R.string.theme_emerald
    ColorTheme.AMBER -> R.string.theme_amber
    ColorTheme.NEON -> R.string.theme_neon
    ColorTheme.CRIMSON -> R.string.theme_crimson
}

val SpaceGroteskDisplay = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.W500),
    Font(R.font.space_grotesk_semibold, FontWeight.W600),
    Font(R.font.space_grotesk_bold, FontWeight.W700),
    Font(R.font.space_grotesk_bold, FontWeight.W800),
)

val EquinoxSans = FontFamily(
    Font(R.font.inter_regular, FontWeight.W400),
    Font(R.font.inter_regular, FontWeight.W500),
    Font(R.font.inter_medium, FontWeight.W600),
    Font(R.font.inter_semibold, FontWeight.W700),
    Font(R.font.inter_bold, FontWeight.W800),
)

/**
 * Equinox default typography: architectural Space Grotesk for large display
 * and section headings paired with SIL OFL Inter for dense track lists
 * and clean multi-script legibility.
 */
private val EquinoxTypography = Typography(
    displayLarge = TextStyle(fontFamily = SpaceGroteskDisplay, fontWeight = FontWeight.W700, fontSize = 33.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontFamily = SpaceGroteskDisplay, fontWeight = FontWeight.W700, fontSize = 29.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = SpaceGroteskDisplay, fontWeight = FontWeight.W700, fontSize = 21.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = SpaceGroteskDisplay, fontWeight = FontWeight.W600, fontSize = 19.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W600, fontSize = 14.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W400, fontSize = 14.sp),
    bodySmall = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W400, fontSize = 12.sp),
    labelLarge = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W600, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = EquinoxSans, fontWeight = FontWeight.W600, fontSize = 11.sp),
)

val EquinoxSansClassic = FontFamily(
    Font(R.font.inter_regular, FontWeight.W400),
    Font(R.font.inter_medium, FontWeight.W500),
    Font(R.font.inter_semibold, FontWeight.W600),
    Font(R.font.inter_bold, FontWeight.W700),
    Font(R.font.inter_extrabold, FontWeight.W800),
)

private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    titleSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 14.sp, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.W400, fontSize = 12.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.W600, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(EquinoxSansClassic)

private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun EquinoxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    colorTheme: ColorTheme = ColorTheme.MONOCHROME,
    content: @Composable () -> Unit,
) {
    val colorScheme = when (colorTheme) {
        ColorTheme.MONOCHROME -> if (darkTheme) MonochromeDarkColors else MonochromeLightColors
        ColorTheme.MIDNIGHT -> if (darkTheme) MidnightDarkColors else MidnightLightColors
        ColorTheme.EMERALD -> if (darkTheme) EmeraldDarkColors else EmeraldLightColors
        ColorTheme.AMBER -> if (darkTheme) AmberDarkColors else AmberLightColors
        ColorTheme.NEON -> if (darkTheme) NeonDarkColors else NeonLightColors
        ColorTheme.CRIMSON -> if (darkTheme) CrimsonDarkColors else CrimsonLightColors
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = when (font) {
            AppFont.DEFAULT -> EquinoxTypography
            AppFont.LEGACY -> LegacyTypography
        },
        content = content,
    )
}

@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

private tailrec fun findWindow(view: View): Window? {
    var ctx = view.context
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx.window
        ctx = ctx.baseContext
    }
    if (ctx is Activity) return ctx.window
    val parent = view.parent
    return if (parent is View) findWindow(parent) else null
}
