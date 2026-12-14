package dev.wumbo.sdm.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppLanguage(val label: String) {
    ID("Indonesia"),
    EN("English")
}

enum class ThemeMode(val label: String) {
    SYSTEM("Sistem"),
    LIGHT("Terang"),
    DARK("Gelap"),
    AMOLED("AMOLED")
}

enum class PaletteStyle(val label: String) {
    EXPRESSIVE_DYNAMIC("Material Expressive"),
    OCEAN_MINT("Ocean Mint"),
    SUNSET_CORAL("Sunset Coral"),
    CYBER_VIOLET("Cyber Violet"),
    IDM_CLASSIC("IDM Classic")
}

enum class BackgroundStyle(val label: String) {
    NONE("Polos"),
    STARRY_DUNES("Bintang & Bukit"),
    OCEAN_WAVES("Ombak Samudra"),
    MOON_RAIN("Hujan Bulan"),
    AURORA("Aurora"),
    SAKURA_BREEZE("Sakura"),
    SUNSET_GLOW("Senja"),
    CYBER_GRID("Cyber Grid")
}

enum class DnsMode(val label: String) {
    SYSTEM("System"),
    CLOUDFLARE("Cloudflare"),
    GOOGLE("Google"),
    ADGUARD("AdGuard")
}

enum class WindowSkin(val label: String) {
    MODERN("Modern"),
    MACOS("macOS"),
    WIN11("Win 11"),
    WIN7_AERO("Win 7 Aero"),
    WIN_XP("Win XP"),
    RETRO_CRT("Hacker CRT")
}

data class SdmSettings(
    val language: AppLanguage = AppLanguage.EN,
    val threads: Int = 16,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteStyle: PaletteStyle = PaletteStyle.EXPRESSIVE_DYNAMIC,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.STARRY_DUNES,
    val windowSkin: WindowSkin = WindowSkin.MODERN,
    val floatingScale: Float = 1.0f,
    val overlayOpacity: Float = 0.92f,
    val autoCatchClipboard: Boolean = true,
    val autoRescue: Boolean = true,
    val wifiOnly: Boolean = false,
    // 0 = Unlimited (all downloads run in parallel), 1..4 = optional queue cap
    val maxConcurrent: Int = 0,
    val cobaltEndpoint: String = "https://api.cobalt.tools/",
    val browserHomepage: String = "https://www.google.com",
    val dnsMode: DnsMode = DnsMode.SYSTEM,
    val webDarkMode: Boolean = true,
    // IDM Pro lightweight controls
    val speedLimitKbps: Int = 0, // 0 = Unlimited
    val autoCategorize: Boolean = false,
    val pauseOnLowBattery: Boolean = false,
    val scheduleEnabled: Boolean = false,
    val scheduleStartHour: Int = 0
)

object SdmPrefs {
    private const val PREF_NAME = "sdm_prefs"
    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(SdmSettings())
    val settings: StateFlow<SdmSettings> = _settings.asStateFlow()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        _settings.value = load()
    }

    private fun load(): SdmSettings {
        return SdmSettings(
            language = runCatching {
                AppLanguage.valueOf(prefs.getString("language", AppLanguage.EN.name)!!)
            }.getOrDefault(AppLanguage.EN),
            threads = prefs.getInt("threads", 16).coerceIn(4, 32),
            themeMode = runCatching {
                ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name)!!)
            }.getOrDefault(ThemeMode.SYSTEM),
            paletteStyle = runCatching {
                PaletteStyle.valueOf(prefs.getString("palette_style", PaletteStyle.EXPRESSIVE_DYNAMIC.name)!!)
            }.getOrDefault(PaletteStyle.EXPRESSIVE_DYNAMIC),
            backgroundStyle = runCatching {
                BackgroundStyle.valueOf(prefs.getString("background_style", BackgroundStyle.STARRY_DUNES.name)!!)
            }.getOrDefault(BackgroundStyle.STARRY_DUNES),
            windowSkin = runCatching {
                WindowSkin.valueOf(prefs.getString("window_skin", WindowSkin.MODERN.name)!!)
            }.getOrDefault(WindowSkin.MODERN),
            floatingScale = prefs.getFloat("floating_scale", 1.0f).coerceIn(0.75f, 1.35f),
            overlayOpacity = prefs.getFloat("overlay_opacity", 0.92f).coerceIn(0.35f, 1.0f),
            autoCatchClipboard = prefs.getBoolean("auto_catch_clipboard", true),
            autoRescue = prefs.getBoolean("auto_rescue", true),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            maxConcurrent = prefs.getInt("max_concurrent", 0).coerceIn(0, 4),
            cobaltEndpoint = prefs.getString("cobalt_endpoint", "https://api.cobalt.tools/") ?: "https://api.cobalt.tools/",
            browserHomepage = prefs.getString("browser_homepage", "https://www.google.com") ?: "https://www.google.com",
            dnsMode = runCatching {
                DnsMode.valueOf(prefs.getString("dns_mode", DnsMode.SYSTEM.name)!!)
            }.getOrDefault(DnsMode.SYSTEM),
            webDarkMode = prefs.getBoolean("web_dark_mode", true),
            speedLimitKbps = prefs.getInt("speed_limit_kbps", 0).coerceIn(0, 50_000),
            autoCategorize = prefs.getBoolean("auto_categorize", false),
            pauseOnLowBattery = prefs.getBoolean("pause_on_low_battery", false),
            scheduleEnabled = prefs.getBoolean("schedule_enabled", false),
            scheduleStartHour = prefs.getInt("schedule_start_hour", 0).coerceIn(0, 23)
        )
    }

    fun update(transform: (SdmSettings) -> SdmSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("language", next.language.name)
            .putInt("threads", next.threads)
            .putString("theme_mode", next.themeMode.name)
            .putString("palette_style", next.paletteStyle.name)
            .putString("background_style", next.backgroundStyle.name)
            .putString("window_skin", next.windowSkin.name)
            .putFloat("floating_scale", next.floatingScale)
            .putFloat("overlay_opacity", next.overlayOpacity)
            .putBoolean("auto_catch_clipboard", next.autoCatchClipboard)
            .putBoolean("auto_rescue", next.autoRescue)
            .putBoolean("wifi_only", next.wifiOnly)
            .putInt("max_concurrent", next.maxConcurrent)
            .putString("cobalt_endpoint", next.cobaltEndpoint)
            .putString("browser_homepage", next.browserHomepage)
            .putString("dns_mode", next.dnsMode.name)
            .putBoolean("web_dark_mode", next.webDarkMode)
            .putInt("speed_limit_kbps", next.speedLimitKbps)
            .putBoolean("auto_categorize", next.autoCategorize)
            .putBoolean("pause_on_low_battery", next.pauseOnLowBattery)
            .putBoolean("schedule_enabled", next.scheduleEnabled)
            .putInt("schedule_start_hour", next.scheduleStartHour)
            .apply()
    }
}
