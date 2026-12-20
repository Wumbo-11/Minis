package dev.wumbo.sdm.ui.theme

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.wumbo.sdm.data.PaletteStyle
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.ThemeMode
import dev.wumbo.sdm.data.WindowSkin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks OS night-mode reactively so WindowManager overlays (hosted in a Service, not an Activity)
 * immediately follow Android 11-16 System Dark/Light changes without restarting the service.
 */
object SystemThemeTracker {
    private val _isSystemNight = MutableStateFlow(false)
    val isSystemNight: StateFlow<Boolean> = _isSystemNight.asStateFlow()

    fun sync(config: Configuration?) {
        config ?: return
        val night = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        if (_isSystemNight.value != night) {
            _isSystemNight.value = night
        }
    }
}

private val OceanLight = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF97F0FF),
    onPrimaryContainer = Color(0xFF001F24),
    secondary = Color(0xFF4A6267),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF006874),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF2563EB),
    background = Color(0xFFF6FAFB),
    onBackground = Color(0xFF171D1E),
    surface = Color(0xFFF6FAFB),
    onSurface = Color(0xFF171D1E),
    surfaceVariant = Color(0xFFDBE4E6),
    onSurfaceVariant = Color(0xFF3F484A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F5F6),
    surfaceContainer = Color(0xFFEAF0F1),
    surfaceContainerHigh = Color(0xFFE4EAEB),
    surfaceContainerHighest = Color(0xFFDEE4E5),
    outline = Color(0xFF6F797A),
    outlineVariant = Color(0xFFBFC8CA)
)

private val OceanDark = darkColorScheme(
    primary = Color(0xFF4FD8EB),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFFB1CBD0),
    onSecondary = Color(0xFF1C3438),
    secondaryContainer = Color(0xFF004F58),
    onSecondaryContainer = Color(0xFF97F0FF),
    tertiary = Color(0xFF60A5FA),
    background = Color(0xFF0E1415),
    onBackground = Color(0xFFDEE4E5),
    surface = Color(0xFF0E1415),
    onSurface = Color(0xFFE3EAEB),
    surfaceVariant = Color(0xFF263133),
    onSurfaceVariant = Color(0xFFBFC8CA),
    surfaceContainerLowest = Color(0xFF090F10),
    surfaceContainerLow = Color(0xFF161D1E),
    surfaceContainer = Color(0xFF1A2122),
    surfaceContainerHigh = Color(0xFF252B2C),
    surfaceContainerHighest = Color(0xFF2F3637),
    outline = Color(0xFF899294),
    outlineVariant = Color(0xFF3F484A)
)

private val SunsetLight = lightColorScheme(
    primary = Color(0xFFBF360C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBD1),
    onPrimaryContainer = Color(0xFF3B0900),
    secondary = Color(0xFF77574E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBF360C),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFE65100),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF231917),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF231917),
    surfaceVariant = Color(0xFFF5DDD6),
    onSurfaceVariant = Color(0xFF53433F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1ED),
    surfaceContainer = Color(0xFFFCEAE5),
    surfaceContainerHigh = Color(0xFFF6E4DF),
    surfaceContainerHighest = Color(0xFFF0DED9),
    outline = Color(0xFF85736E),
    outlineVariant = Color(0xFFD8C2BC)
)

private val SunsetDark = darkColorScheme(
    primary = Color(0xFFFFB5A0),
    onPrimary = Color(0xFF5F1500),
    primaryContainer = Color(0xFF8C2400),
    onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFFE7BDB2),
    onSecondary = Color(0xFF442A22),
    secondaryContainer = Color(0xFF8C2400),
    onSecondaryContainer = Color(0xFFFFDBD1),
    tertiary = Color(0xFFFFB74D),
    background = Color(0xFF1A110F),
    onBackground = Color(0xFFF1DFDA),
    surface = Color(0xFF1A110F),
    onSurface = Color(0xFFF5E4DF),
    surfaceVariant = Color(0xFF3B2C28),
    onSurfaceVariant = Color(0xFFD8C2BC),
    surfaceContainerLowest = Color(0xFF140C0A),
    surfaceContainerLow = Color(0xFF231917),
    surfaceContainer = Color(0xFF271D1B),
    surfaceContainerHigh = Color(0xFF322825),
    surfaceContainerHighest = Color(0xFF3D322F),
    outline = Color(0xFFA08C87),
    outlineVariant = Color(0xFF53433F)
)

private val VioletLight = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF6750A4),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF00BFA5),
    background = Color(0xFFFEF7FF),
    onBackground = Color(0xFF1D1B20),
    surface = Color(0xFFFEF7FF),
    onSurface = Color(0xFF1D1B20),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F2FA),
    surfaceContainer = Color(0xFFF3EDF7),
    surfaceContainerHigh = Color(0xFFECE6F0),
    surfaceContainerHighest = Color(0xFFE6E0E9),
    outline = Color(0xFF79747E),
    outlineVariant = Color(0xFFCAC4D0)
)

private val VioletDark = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF4F378B),
    onSecondaryContainer = Color(0xFFEADDFF),
    tertiary = Color(0xFF64FFDA),
    background = Color(0xFF141218),
    onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF141218),
    onSurface = Color(0xFFEBE6F0),
    surfaceVariant = Color(0xFF332E3D),
    onSurfaceVariant = Color(0xFFCAC4D0),
    surfaceContainerLowest = Color(0xFF0F0D13),
    surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26),
    surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF49454F)
)

private val IdmLight = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF001C3B),
    secondary = Color(0xFF16A34A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1565C0),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFF59E0B),
    background = Color(0xFFF8FAFF),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFF8FAFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE1E6F0),
    onSurfaceVariant = Color(0xFF3B4559),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5FC),
    surfaceContainer = Color(0xFFEAF0FA),
    surfaceContainerHigh = Color(0xFFE2E9F5),
    surfaceContainerHighest = Color(0xFFDCE3F0),
    outline = Color(0xFF6B778D),
    outlineVariant = Color(0xFFC2CCDE)
)

private val IdmDark = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF002E69),
    primaryContainer = Color(0xFF004494),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF4ADE80),
    onSecondary = Color(0xFF052E16),
    secondaryContainer = Color(0xFF1565C0),
    onSecondaryContainer = Color(0xFFEFF6FF),
    tertiary = Color(0xFFFBBF24),
    background = Color(0xFF0B111E),
    onBackground = Color(0xFFE5ECFA),
    surface = Color(0xFF0B111E),
    onSurface = Color(0xFFEBF1FC),
    surfaceVariant = Color(0xFF1D283E),
    onSurfaceVariant = Color(0xFFB4C1D9),
    surfaceContainerLowest = Color(0xFF070C16),
    surfaceContainerLow = Color(0xFF121A2B),
    surfaceContainer = Color(0xFF172034),
    surfaceContainerHigh = Color(0xFF1E2940),
    surfaceContainerHighest = Color(0xFF26334D),
    outline = Color(0xFF7B8CA8),
    outlineVariant = Color(0xFF31405E)
)

private val HackerCrtScheme = darkColorScheme(
    primary = Color(0xFF00FF66),
    onPrimary = Color(0xFF021408),
    primaryContainer = Color(0xFF0B3B1D),
    onPrimaryContainer = Color(0xFF86EFAC),
    secondary = Color(0xFF22C55E),
    onSecondary = Color(0xFF021408),
    secondaryContainer = Color(0xFF00FF66),
    onSecondaryContainer = Color(0xFF021408),
    tertiary = Color(0xFF00E5FF),
    background = Color(0xFF020804),
    onBackground = Color(0xFF86EFAC),
    surface = Color(0xFF030D06),
    onSurface = Color(0xFF86EFAC),
    surfaceVariant = Color(0xFF082111),
    onSurfaceVariant = Color(0xFF4ADE80),
    surfaceContainerLowest = Color(0xFF020703),
    surfaceContainerLow = Color(0xFF05140A),
    surfaceContainer = Color(0xFF071B0E),
    surfaceContainerHigh = Color(0xFF0A2413),
    surfaceContainerHighest = Color(0xFF0D2D18),
    outline = Color(0xFF16A34A),
    outlineVariant = Color(0xFF14532D)
)

private val Win7AeroScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF031926),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF4ADE80),
    onSecondary = Color(0xFF052E16),
    secondaryContainer = Color(0xFF38BDF8),
    onSecondaryContainer = Color(0xFF031926),
    tertiary = Color(0xFF7DD3FC),
    background = Color(0xFF0A1929),
    onBackground = Color(0xFFF0F9FF),
    surface = Color(0xFF0D2136),
    onSurface = Color(0xFFF0F9FF),
    surfaceVariant = Color(0xFF163352),
    onSurfaceVariant = Color(0xFFBAE6FD),
    surfaceContainerLowest = Color(0xFF081421),
    surfaceContainerLow = Color(0xFF102842),
    surfaceContainer = Color(0xFF132F4D),
    surfaceContainerHigh = Color(0xFF18385C),
    surfaceContainerHighest = Color(0xFF1D426B),
    outline = Color(0xFF7DD3FC),
    outlineVariant = Color(0xFF2E5B88)
)

private val WinXpLunaScheme = lightColorScheme(
    primary = Color(0xFF0054E3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF0A246A),
    secondary = Color(0xFF3C9F32),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF0054E3),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFD93B2B),
    background = Color(0xFFECE9D8),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFECE9D8),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE2DEC9),
    onSurfaceVariant = Color(0xFF334155),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F5EB),
    surfaceContainer = Color(0xFFF1EEE0),
    surfaceContainerHigh = Color(0xFFE7E3D0),
    surfaceContainerHighest = Color(0xFFDCD8C2),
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
    val trackerNight by SystemThemeTracker.isSystemNight.collectAsState()
    val config = LocalConfiguration.current
    SystemThemeTracker.sync(config)
    val composeNight = isSystemInDarkTheme()
    val systemDark = trackerNight || composeNight

    return when (settings.windowSkin) {
        WindowSkin.RETRO_CRT, WindowSkin.WIN7_AERO -> true
        WindowSkin.WIN_XP -> false
        else -> when (settings.themeMode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.DARK, ThemeMode.AMOLED -> true
            ThemeMode.LIGHT -> false
        }
    }
}

@Composable
fun SdmTheme(content: @Composable () -> Unit) {
    val settings by SdmPrefs.settings.collectAsState()
    val isAmoled = settings.themeMode == ThemeMode.AMOLED
    val dark = isSdmDarkTheme()
    val ctx = LocalContext.current

    val baseScheme: ColorScheme = when (settings.paletteStyle) {
        PaletteStyle.EXPRESSIVE_DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dyn = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                dyn.copy(
                    secondaryContainer = if (dark) dyn.primary else dyn.primary,
                    onSecondaryContainer = dyn.onPrimary
                )
            } else {
                if (dark) OceanDark else OceanLight
            }
        }
        PaletteStyle.OCEAN_MINT -> if (dark) OceanDark else OceanLight
        PaletteStyle.SUNSET_CORAL -> if (dark) SunsetDark else SunsetLight
        PaletteStyle.CYBER_VIOLET -> if (dark) VioletDark else VioletLight
        PaletteStyle.IDM_CLASSIC -> if (dark) IdmDark else IdmLight
    }

    val skinAdjusted = when (settings.windowSkin) {
        WindowSkin.RETRO_CRT -> HackerCrtScheme
        WindowSkin.WIN7_AERO -> Win7AeroScheme
        WindowSkin.WIN_XP -> WinXpLunaScheme
        WindowSkin.MACOS -> if (isAmoled) {
            amoledScheme(baseScheme)
        } else if (dark) {
            baseScheme.copy(
                background = Color(0xFF1C1C1E),
                surface = Color(0xFF1C1C1E),
                surfaceContainerLowest = Color(0xFF141416),
                surfaceContainerLow = Color(0xFF242426),
                surfaceContainer = Color(0xFF2C2C2E),
                surfaceContainerHigh = Color(0xFF343437),
                surfaceContainerHighest = Color(0xFF3A3A3D),
                surfaceVariant = Color(0xFF2C2C2E),
                onSurface = Color(0xFFF5F5F7),
                onSurfaceVariant = Color(0xFFD1D1D6)
            )
        } else {
            baseScheme.copy(
                background = Color(0xFFF5F5F7),
                surface = Color(0xFFF5F5F7),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFFFFFFF),
                surfaceContainer = Color(0xFFEEEEF2),
                surfaceContainerHigh = Color(0xFFE5E5EA),
                surfaceContainerHighest = Color(0xFFDCDCE2),
                surfaceVariant = Color(0xFFE5E5EA),
                onSurface = Color(0xFF1D1D1F),
                onSurfaceVariant = Color(0xFF48484A)
            )
        }
        WindowSkin.WIN11 -> if (isAmoled) {
            amoledScheme(baseScheme)
        } else if (dark) {
            baseScheme.copy(
                background = Color(0xFF202020),
                surface = Color(0xFF202020),
                surfaceContainerLowest = Color(0xFF171717),
                surfaceContainerLow = Color(0xFF272727),
                surfaceContainer = Color(0xFF2D2D2D),
                surfaceContainerHigh = Color(0xFF353535),
                surfaceContainerHighest = Color(0xFF3E3E3E),
                surfaceVariant = Color(0xFF2C2C2C),
                onSurface = Color(0xFFF5F5F5),
                onSurfaceVariant = Color(0xFFD0D0D0)
            )
        } else {
            baseScheme.copy(
                background = Color(0xFFF3F3F3),
                surface = Color(0xFFF3F3F3),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFFAFAFA),
                surfaceContainer = Color(0xFFEFEFEF),
                surfaceContainerHigh = Color(0xFFE8E8E8),
                surfaceContainerHighest = Color(0xFFE0E0E0),
                surfaceVariant = Color(0xFFE6E6E6),
                onSurface = Color(0xFF181818),
                onSurfaceVariant = Color(0xFF454545)
            )
        }
        WindowSkin.MODERN -> if (isAmoled) amoledScheme(baseScheme) else baseScheme
    }

    MaterialTheme(
        colorScheme = skinAdjusted,
        shapes = ExpressiveShapes
    ) {
        CompositionLocalProvider(LocalContentColor provides skinAdjusted.onSurface) {
            ProvideTextStyle(value = TextStyle(color = skinAdjusted.onSurface)) {
                content()
            }
        }
    }
}

private fun amoledScheme(baseScheme: ColorScheme): ColorScheme = baseScheme.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF141414),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF111111),
    surfaceContainerHigh = Color(0xFF171717),
    surfaceContainerHighest = Color(0xFF1E1E1E),
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFCCCCCC),
    onBackground = Color.White
)
