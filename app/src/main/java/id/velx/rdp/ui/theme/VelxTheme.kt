package id.velx.rdp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VelxColors {
    val Background = Color(0xFF09090B)
    val Surface = Color(0xFF111114)
    val SurfaceElevated = Color(0xFF18181B)
    val Border = Color(0xFF27272A)
    val BorderFocused = Color(0xFF52525B)
    val TextPrimary = Color(0xFFFAFAFA)
    val TextSecondary = Color(0xFF71717A)
    val ButtonPrimaryBg = Color(0xFFFFFFFF)
    val ButtonPrimaryFg = Color(0xFF09090B)
    val StatusConnected = Color(0xFF22C55E)
    val StatusError = Color(0xFFEF4444)
    val OverlayBg = Color(0xD9111114)
}

private val VelxDarkColorScheme = darkColorScheme(
    primary = VelxColors.ButtonPrimaryBg,
    onPrimary = VelxColors.ButtonPrimaryFg,
    background = VelxColors.Background,
    onBackground = VelxColors.TextPrimary,
    surface = VelxColors.Surface,
    onSurface = VelxColors.TextPrimary,
    surfaceVariant = VelxColors.SurfaceElevated,
    onSurfaceVariant = VelxColors.TextSecondary,
    outline = VelxColors.Border,
    error = VelxColors.StatusError,
    onError = VelxColors.TextPrimary
)

private val VelxTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = 0.5.sp,
        color = VelxColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        color = VelxColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        color = VelxColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        color = VelxColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        letterSpacing = 0.4.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        color = VelxColors.TextSecondary
    )
)

@Composable
fun VelxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VelxDarkColorScheme,
        typography = VelxTypography,
        content = content
    )
}
