package com.patilweb.tvstreambrowser.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.patilweb.tvstreambrowser.browser.SearchEngine
import com.patilweb.tvstreambrowser.browser.UrlUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val homePage: String = UrlUtils.HOME_URL,
    val restoreTabs: Boolean = true,
    val thirdPartyCookies: Boolean = true,
    val defaultUserAgent: UserAgentMode = UserAgentMode.DEFAULT,
    val autoplay: Boolean = true,
    val cursorSpeed: Int = 3,
    val cursorOnStart: Boolean = false,
    val enhancedDpad: Boolean = true,
    val pipEnabled: Boolean = true,
    val darkTheme: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val malwareProtectionEnabled: Boolean = true,
    val antiTrackingEnabled: Boolean = true,
    val youTubeTv: Boolean = true,
    val activeTabId: String? = null,
)

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "browser_settings")

/** Non-sensitive app preferences only. Credentials and cookies are never stored here. */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsStore

    private object Keys {
        val searchEngine = stringPreferencesKey("search_engine")
        val homePage = stringPreferencesKey("home_page")
        val restoreTabs = booleanPreferencesKey("restore_tabs")
        val thirdPartyCookies = booleanPreferencesKey("third_party_cookies")
        val defaultUserAgent = stringPreferencesKey("default_user_agent")
        val autoplay = booleanPreferencesKey("autoplay")
        val cursorSpeed = intPreferencesKey("cursor_speed")
        val cursorOnStart = booleanPreferencesKey("cursor_on_start")
        val enhancedDpad = booleanPreferencesKey("enhanced_dpad")
        val pipEnabled = booleanPreferencesKey("pip_enabled")
        val darkTheme = booleanPreferencesKey("dark_theme")
        val adBlockEnabled = booleanPreferencesKey("ad_block_enabled")
        val malwareProtectionEnabled = booleanPreferencesKey("malware_protection_enabled")
        val antiTrackingEnabled = booleanPreferencesKey("anti_tracking_enabled")
        val youTubeTv = booleanPreferencesKey("youtube_tv")
        val activeTabId = stringPreferencesKey("active_tab_id")
    }

    val settings: Flow<BrowserSettings> = store.data.map { p ->
        val defaults = BrowserSettings()
        BrowserSettings(
            searchEngine = enumOr(p[Keys.searchEngine], defaults.searchEngine),
            homePage = p[Keys.homePage] ?: defaults.homePage,
            restoreTabs = p[Keys.restoreTabs] ?: defaults.restoreTabs,
            thirdPartyCookies = p[Keys.thirdPartyCookies] ?: defaults.thirdPartyCookies,
            defaultUserAgent = enumOr(p[Keys.defaultUserAgent], defaults.defaultUserAgent),
            autoplay = p[Keys.autoplay] ?: defaults.autoplay,
            cursorSpeed = (p[Keys.cursorSpeed] ?: defaults.cursorSpeed).coerceIn(1, 5),
            cursorOnStart = p[Keys.cursorOnStart] ?: defaults.cursorOnStart,
            enhancedDpad = p[Keys.enhancedDpad] ?: defaults.enhancedDpad,
            pipEnabled = p[Keys.pipEnabled] ?: defaults.pipEnabled,
            darkTheme = p[Keys.darkTheme] ?: defaults.darkTheme,
            adBlockEnabled = p[Keys.adBlockEnabled] ?: defaults.adBlockEnabled,
            malwareProtectionEnabled = p[Keys.malwareProtectionEnabled] ?: defaults.malwareProtectionEnabled,
            antiTrackingEnabled = p[Keys.antiTrackingEnabled] ?: defaults.antiTrackingEnabled,
            youTubeTv = p[Keys.youTubeTv] ?: defaults.youTubeTv,
            activeTabId = p[Keys.activeTabId],
        )
    }

    suspend fun setSearchEngine(value: SearchEngine) = store.edit { it[Keys.searchEngine] = value.name }
    suspend fun setHomePage(value: String) = store.edit { it[Keys.homePage] = value }
    suspend fun setRestoreTabs(value: Boolean) = store.edit { it[Keys.restoreTabs] = value }
    suspend fun setThirdPartyCookies(value: Boolean) = store.edit { it[Keys.thirdPartyCookies] = value }
    suspend fun setDefaultUserAgent(value: UserAgentMode) = store.edit { it[Keys.defaultUserAgent] = value.name }
    suspend fun setAutoplay(value: Boolean) = store.edit { it[Keys.autoplay] = value }
    suspend fun setCursorSpeed(value: Int) = store.edit { it[Keys.cursorSpeed] = value.coerceIn(1, 5) }
    suspend fun setCursorOnStart(value: Boolean) = store.edit { it[Keys.cursorOnStart] = value }
    suspend fun setEnhancedDpad(value: Boolean) = store.edit { it[Keys.enhancedDpad] = value }
    suspend fun setPipEnabled(value: Boolean) = store.edit { it[Keys.pipEnabled] = value }
    suspend fun setDarkTheme(value: Boolean) = store.edit { it[Keys.darkTheme] = value }
    suspend fun setAdBlockEnabled(value: Boolean) = store.edit { it[Keys.adBlockEnabled] = value }
    suspend fun setMalwareProtectionEnabled(value: Boolean) = store.edit { it[Keys.malwareProtectionEnabled] = value }
    suspend fun setAntiTrackingEnabled(value: Boolean) = store.edit { it[Keys.antiTrackingEnabled] = value }
    suspend fun setYouTubeTv(value: Boolean) = store.edit { it[Keys.youTubeTv] = value }
    suspend fun setActiveTabId(value: String?) = store.edit {
        if (value == null) it.remove(Keys.activeTabId) else it[Keys.activeTabId] = value
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback
}
