package be.jellepauwels.wtracker.settings

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Map orientation when the app starts. */
enum class StartOrientation { Last, NorthUp, HeadingUp }

/** App language: the phone's language, or a fixed one. */
enum class AppLanguage(val tag: String) { System(""), Dutch("nl"), English("en") }

/** The settings of phase 12, kept in SharedPreferences and readable as a flow. */
data class AppSettingsValues(
    val startOrientation: StartOrientation = StartOrientation.Last,
    /** Seconds between GPS fixes while recording: 1, 2 or 5. */
    val gpsIntervalS: Int = 1,
    val keepScreenOn: Boolean = false,
    /** "Toon op scherm": what is drawn on top of the map. */
    val showElevation: Boolean = true,
    val showGps: Boolean = true,
    val showScale: Boolean = true,
    /** Download regional map packages only over unmetered Wi-Fi. */
    val mapsWifiOnly: Boolean = true,
)

object AppSettings {
    private const val PREFS = "app"
    val GPS_INTERVALS = listOf(1, 2, 5)

    private val mutable = MutableStateFlow<AppSettingsValues?>(null)

    fun flow(context: Context): StateFlow<AppSettingsValues?> {
        if (mutable.value == null) mutable.value = load(context)
        return mutable.asStateFlow()
    }

    fun get(context: Context): AppSettingsValues = mutable.value ?: load(context).also { mutable.value = it }

    fun update(context: Context, change: (AppSettingsValues) -> AppSettingsValues) {
        val new = change(get(context))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("start_orientation", new.startOrientation.name)
            .putInt("gps_interval_s", new.gpsIntervalS)
            .putBoolean("keep_screen_on", new.keepScreenOn)
            .putBoolean("show_elevation", new.showElevation)
            .putBoolean("show_gps", new.showGps)
            .putBoolean("show_scale", new.showScale)
            .putBoolean("maps_wifi_only", new.mapsWifiOnly)
            .apply()
        mutable.value = new
    }

    private fun load(context: Context): AppSettingsValues {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = AppSettingsValues()
        return AppSettingsValues(
            startOrientation = p.getString("start_orientation", null)
                ?.let { n -> StartOrientation.entries.firstOrNull { it.name == n } } ?: d.startOrientation,
            gpsIntervalS = p.getInt("gps_interval_s", d.gpsIntervalS).takeIf { it in GPS_INTERVALS } ?: d.gpsIntervalS,
            keepScreenOn = p.getBoolean("keep_screen_on", d.keepScreenOn),
            showElevation = p.getBoolean("show_elevation", d.showElevation),
            showGps = p.getBoolean("show_gps", d.showGps),
            showScale = p.getBoolean("show_scale", d.showScale),
            mapsWifiOnly = p.getBoolean("maps_wifi_only", d.mapsWifiOnly),
        )
    }

    /** Per-app language (Android 13+); older phones always follow the phone's language. */
    val languageSupported get() = Build.VERSION.SDK_INT >= 33

    fun language(context: Context): AppLanguage {
        if (!languageSupported) return AppLanguage.System
        val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
        if (locales.isEmpty) return AppLanguage.System
        return AppLanguage.entries.firstOrNull { it.tag.isNotEmpty() && locales[0].language == it.tag } ?: AppLanguage.System
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        if (!languageSupported) return
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            if (language == AppLanguage.System) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
    }
}
