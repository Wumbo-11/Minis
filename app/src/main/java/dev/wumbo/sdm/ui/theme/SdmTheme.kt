package dev.wumbo.sdm.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.wumbo.sdm.data.PaletteStyle
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.ThemeMode
import dev.wumbo.sdm.data.WindowSkin

private val OceanLight = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF97F0FF),
    onPrimaryContainer = Color(0xFF001F24),
    secondary = Color(0xFF4A6267),
    secondaryContainer = Color(0xFFCDE7EC),
    tertiary = Color(0xFF2563EB),
    surface = Color(0xFFF6FAFB),
    surfaceVariant = Color(0xFFDBE4E6)
)

private val OceanDark = darkColorScheme(
    primary = Color(0xFF4FD8EB),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFFB1CBD0),
    secondaryContainer = Color(0xFF334B4F),
    tertiary = Color(0xFF60A5FA),
    surface = Color(0xFF0E1415),
    surfaceVariant = Color(0xFF3F484A)
)

private val SunsetLight = lightColorScheme(
    primary = Color(0xFFBF360C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBD1),
    onPrimaryContainer = Color(0xFF3B0900),
    secondary = Color(0xFF77574E),
    secondaryContainer = Color(0xFFFFDBD1),
    tertiary = Color(0xFFE65100),
    surface = Color(0xFFFFF8F6),
    surfaceVariant = Color(0xFFF5DDD6)
)

private val SunsetDark = darkColorScheme(
    primary = Color(0xFFFFB5A0),
    onPrimary = Color(0xFF5F1500),
    primaryContainer = Color(0xFF8C2400),
    onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFFE7BDB2),
    secondaryContainer = Color(0xFF5D4038),
    tertiary = Color(0xFFFFB74D),
    surface = Color(0xFF1A110F),
    surfaceVariant = Color(0xFF53433F)
)

private val VioletLight = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71),
    secondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFF00BFA5),
    surface = Color(0xFFFEF7FF),
    surfaceVariant = Color(0xFFE7E0EC)
)

private val VioletDark = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    secondaryContainer = Color(0xFF4A4458),
    tertiary = Color(0xFF64FFDA),
    surface = Color(0xFF141218),
    surfaceVariant = Color(0xFF49454F)
)

private val IdmLight = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF001C3B),
    secondary = Color(0xFF16A34A),
    secondaryContainer = Color(0xFFDCFCE7),
    tertiary = Color(0xFFF59E0B),
    surface = Color(0xFFF8FAFF),
    surfaceVariant = Color(0xFFE1E6F0)
)

private val IdmDark = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF002E69),
    primaryContainer = Color(0xFF004494),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF4ADE80),
    secondaryContainer = Color(0xFF14532D),
    tertiary = Color(0xFFFBBF24),
    surface = Color(0xFF0B111E),
    surfaceVariant = Color(0xFF263147)
)

private val HackerCrtScheme = darkColorScheme(
    primary = Color(0xFF00FF66),
    onPrimary = Color(0xFF020A04),
    primaryContainer = Color(0xFF0B3B1D),
    onPrimaryContainer = Color(0xFF86EFAC),
    secondary = Color(0xFF22C55E),
    onSecondary = Color(0xFF020A04),
    secondaryContainer = Color(0xFF0E3A1E),
    onSecondaryContainer = Color(0xFFBBF7D0),
    tertiary = Color(0xFF00E5FF),
    background = Color(0xFF020804),
    onBackground = Color(0xFF00FF66),
    surface = Color(0xFF030B05),
    onSurface = Color(0xFF00FF66),
    surfaceVariant = Color(0xFF092413),
    onSurfaceVariant = Color(0xFF4ADE80),
    outline = Color(0xFF00CC52),
    outlineVariant = Color(0xFF15803D)
)

private val Win7AeroScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF031926),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF4ADE80),
    onSecondary = Color(0xFF052E16),
    secondaryContainer = Color(0xFF14532D),
    onSecondaryContainer = Color(0xFFDCFCE7),
    tertiary = Color(0xFF7DD3FC),
    background = Color(0xFF0B1C2E),
    onBackground = Color(0xFFF0F9FF),
    surface = Color(0xFF0F253D),
    onSurface = Color(0xFFF0F9FF),
    surfaceVariant = Color(0xFF1A3A5C),
    onSurfaceVariant = Color(0xFFBAE6FD),
    outline = Color(0xFF7DD3FC),
    outlineVariant = Color(0xFF38BDF8)
)

private val WinXpLunaScheme = lightColorScheme(
    primary = Color(0xFF0054E3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF0A246A),
    secondary = Color(0xFF3C9F32),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8F3D4),
    onSecondaryContainer = Color(0xFF14532D),
    tertiary = Color(0xFFD93B2B),
    background = Color(0xFFECE9D8),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFECE9D8),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFDCD8C0),
    onSurfaceVariant = Color(0xFF374151),
    outline = Color(0xFF7F9DB9),
    outlineVariant = Color(0xFF9CB4CC)
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun isSdmDarkTheme(): Boolean {
    val settings by SdmPrefs.settings.collectAsState()
    val systemDark = isSystemInDarkTheme()
    return when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.LIGHT -> false
    }
}

@Composable
fun SdmTheme(content: @Composable () -> Unit) {
    val settings by SdmPrefs.settings.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val isAmoled = settings.themeMode == ThemeMode.AMOLED
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.LIGHT -> false
    }
    val ctx = LocalContext.current
    val baseScheme: ColorScheme = when (settings.paletteStyle) {
        PaletteStyle.EXPRESSIVE_DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            } else {
                if (dark) OceanDark else OceanLight
            }
        }
        PaletteStyle.OCEAN_MINT -> if (dark) OceanDark else OceanLight
        PaletteStyle.SUNSET_CORAL -> if (dark) SunsetDark else SunsetLight
        PaletteStyle.CYBER_VIOLET -> if (dark) VioletDark else VioletLight
        PaletteStyle.IDM_CLASSIC -> if (dark) IdmDark else IdmLight
    }

    val scheme = when (settings.windowSkin) {
        WindowSkin.RETRO_CRT -> HackerCrtScheme
        WindowSkin.WIN7_AERO -> Win7AeroScheme
        WindowSkin.WIN_XP -> WinXpLunaScheme
        else -> if (isAmoled) {
            baseScheme.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceVariant = Color(0xFF141414),
                surfaceContainer = Color(0xFF0A0A0A),
                surfaceContainerLow = Color.Black,
                surfaceContainerHigh = Color(0xFF161616),
                onSurface = Color.White,
                onBackground = Color.White
            )
        } else {
            baseScheme
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        shapes = ExpressiveShapes
    ) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
            ProvideTextStyle(value = TextStyle(color = scheme.onSurface)) {
                content()
            }
        }
    }
}
