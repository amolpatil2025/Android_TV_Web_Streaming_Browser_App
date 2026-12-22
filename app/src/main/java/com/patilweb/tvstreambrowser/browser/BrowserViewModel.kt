package com.patilweb.tvstreambrowser.browser

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.patilweb.tvstreambrowser.TvBrowserApp
import com.patilweb.tvstreambrowser.data.BookmarkEntity
import com.patilweb.tvstreambrowser.data.BrowserSettings
import com.patilweb.tvstreambrowser.data.HistoryEntity
import com.patilweb.tvstreambrowser.data.SettingsRepository
import com.patilweb.tvstreambrowser.data.SiteSettingsEntity
import com.patilweb.tvstreambrowser.data.UserAgentMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Overlay { NONE, ADDRESS, TABS, BOOKMARKS, HISTORY, SETTINGS, SITE_SETTINGS }

sealed interface BrowserDialog {
    data class Permission(
        val origin: String,
        val message: String,
        val onResult: (Boolean) -> Unit,
    ) : BrowserDialog

    data class ExternalApp(val title: String, val message: String, val onConfirm: () -> Unit) : BrowserDialog

    data object ConfirmClearAll : BrowserDialog

    data class ConfirmClearSite(val url: String) : BrowserDialog

    data class EditShortcut(val bookmark: BookmarkEntity?) : BrowserDialog
}

data class UiState(
    val ready: Boolean = false,
    val overlay: Overlay = Overlay.NONE,
    val dialog: BrowserDialog? = null,
    val cursorMode: Boolean = false,
    val fullscreen: Boolean = false,
    val inPip: Boolean = false,
    val toolbarFocused: Boolean = false,
    val toolbarFocusRequest: Int = 0,
    /** Toolbar shown on request (Menu) while a full-screen web app such as YouTube TV hides it. */
    val toolbarRevealed: Boolean = false,
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as TvBrowserApp
    private val repo = app.repository
    private val settingsRepo = app.settingsRepository
    val adBlock: AdBlockEngine = app.adBlockEngine

    val settings: StateFlow<BrowserSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, BrowserSettings())

    val tabManager = TabManager(viewModelScope) { tabs, activeId ->
        repo.saveTabs(tabs)
        settingsRepo.setActiveTabId(activeId)
    }
    val tabs: StateFlow<List<TabState>> = tabManager.tabs
    val activeTabId: StateFlow<String?> = tabManager.activeId
    val activeTab: StateFlow<TabState?> = combine(tabs, activeTabId) { list, id -> list.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val bookmarks: StateFlow<List<BookmarkEntity>> =
        repo.bookmarks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recentHistory: StateFlow<List<HistoryEntity>> =
        repo.recentHistory(12).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val historyQuery = MutableStateFlow("")

    @OptIn(ExperimentalCoroutinesApi::class)
    val historyResults: StateFlow<List<HistoryEntity>> = historyQuery
        .flatMapLatest { q -> if (q.isBlank()) repo.recentHistory(300) else repo.searchHistory(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val siteSettingsMap: StateFlow<Map<String, SiteSettingsEntity>> =
        repo.siteSettings.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val isActiveBookmarked: StateFlow<Boolean> = combine(activeTab, bookmarks) { tab, list ->
        tab != null && !tab.showingHome && list.any { it.url == tab.url }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        adBlock.loadAsync(app, viewModelScope)
        viewModelScope.launch {
            val initial = settingsRepo.settings.first()
            val saved = if (initial.restoreTabs) runCatching { repo.loadTabs() }.getOrDefault(emptyList()) else emptyList()
            tabManager.restore(saved, initial.activeTabId, initial.homePage)
            _ui.update { it.copy(ready = true, cursorMode = initial.cursorOnStart) }
        }
    }

    // region UI state

    fun message(text: String) {
        _messages.tryEmit(text)
    }

    fun showOverlay(overlay: Overlay) = _ui.update { it.copy(overlay = overlay) }

    fun closeOverlay() = _ui.update { it.copy(overlay = Overlay.NONE) }

    fun showDialog(dialog: BrowserDialog) = _ui.update { it.copy(dialog = dialog) }

    fun dismissDialog() = _ui.update { it.copy(dialog = null) }

    fun setCursorMode(enabled: Boolean) = _ui.update { it.copy(cursorMode = enabled) }

    fun setFullscreen(value: Boolean) = _ui.update { it.copy(fullscreen = value) }

    fun setPip(value: Boolean) = _ui.update { it.copy(inPip = value) }

    fun setToolbarFocused(value: Boolean) {
        if (_ui.value.toolbarFocused == value) return
        _ui.update { if (value) it.copy(toolbarFocused = true) else it.copy(toolbarFocused = false, toolbarRevealed = false) }
    }

    fun requestToolbarFocus() =
        _ui.update { it.copy(toolbarFocusRequest = it.toolbarFocusRequest + 1, toolbarRevealed = true) }

    // endregion

    // region tabs

    fun updateTab(id: String, transform: (TabState) -> TabState) = tabManager.update(id, transform)

    fun tab(id: String?): TabState? = tabManager.tab(id)

    fun resolveInput(input: String): String = UrlUtils.resolveInput(input, settings.value.searchEngine)

    fun persistTabsNow() {
        viewModelScope.launch { tabManager.persistNow() }
    }

    // endregion

    // region bookmarks & history

    fun toggleBookmark(url: String, title: String) {
        if (!UrlUtils.isWebUrl(url)) return
        viewModelScope.launch {
            val added = repo.toggleBookmark(url, title)
            message(if (added) "Added to favorites" else "Removed from favorites")
        }
    }

    fun saveBookmark(id: Long?, title: String, rawUrl: String) {
        val url = resolveInput(rawUrl)
        if (!UrlUtils.isWebUrl(url)) {
            message("Enter a valid web address")
            return
        }
        viewModelScope.launch { repo.saveBookmark(id, title.trim(), url) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repo.deleteBookmark(id) }
    }

    fun recordVisit(url: String, title: String) {
        if (!UrlUtils.isWebUrl(url)) return
        viewModelScope.launch { repo.recordVisit(UrlUtils.sanitizeForStorage(url), title) }
    }

    fun updateHistoryTitle(url: String, title: String) {
        if (!UrlUtils.isWebUrl(url)) return
        viewModelScope.launch { repo.updateHistoryTitle(UrlUtils.sanitizeForStorage(url), title) }
    }

    fun deleteHistory(id: Long) {
        viewModelScope.launch { repo.deleteHistory(id) }
    }

    fun clearHistory(announce: Boolean = true) {
        viewModelScope.launch {
            repo.clearHistory()
            if (announce) message("History cleared")
        }
    }

    // endregion

    // region site settings

    /** Effective settings for a URL: stored per-site values, or defaults derived from global settings. */
    fun siteSettingsFor(url: String?): SiteSettingsEntity {
        val key = url?.let { UrlUtils.siteKey(it) } ?: ""
        return siteSettingsMap.value[key] ?: SiteSettingsEntity(
            host = key,
            userAgentMode = settings.value.defaultUserAgent,
            autoplay = settings.value.autoplay,
        )
    }

    fun hasCustomSiteSettings(url: String?): Boolean =
        url?.let { UrlUtils.siteKey(it) }?.let { siteSettingsMap.value.containsKey(it) } == true

    fun saveSiteSettings(settings: SiteSettingsEntity) {
        if (settings.host.isBlank()) return
        viewModelScope.launch { repo.saveSiteSettings(settings) }
    }

    fun resetSiteSettings(url: String) {
        val key = UrlUtils.siteKey(url) ?: return
        viewModelScope.launch { repo.resetSiteSettings(key) }
    }

    // endregion

    // region global settings

    fun updateSettings(block: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { settingsRepo.block() }
    }

    fun cycleUserAgentDefault() {
        val values = UserAgentMode.entries
        val next = values[(settings.value.defaultUserAgent.ordinal + 1) % values.size]
        updateSettings { setDefaultUserAgent(next) }
    }

    // endregion
}
