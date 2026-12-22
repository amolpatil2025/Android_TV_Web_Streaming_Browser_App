package com.patilweb.tvstreambrowser.browser

import com.patilweb.tvstreambrowser.data.TabEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class PageError(val url: String, val title: String, val description: String, val kind: Kind) {
    enum class Kind { NETWORK, SSL, CRASH }
}

data class TabState(
    val id: String,
    val url: String,
    val title: String,
    val isPrivate: Boolean = false,
    val showingHome: Boolean = url == UrlUtils.HOME_URL,
    val progress: Int = 100,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val error: PageError? = null,
    val openerId: String? = null,
)

/**
 * Owns the ordered tab list and active tab. Non-private tabs are persisted (URL + title only) with a short
 * debounce so the session can be restored after process death.
 */
class TabManager(
    private val scope: CoroutineScope,
    private val persistTabs: suspend (List<TabEntity>, activeId: String?) -> Unit,
) {
    private val _tabs = MutableStateFlow<List<TabState>>(emptyList())
    val tabs: StateFlow<List<TabState>> = _tabs.asStateFlow()

    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    private var persistJob: Job? = null

    fun tab(id: String?): TabState? = id?.let { key -> _tabs.value.firstOrNull { it.id == key } }

    val activeTab: TabState? get() = tab(_activeId.value)

    fun restore(saved: List<TabEntity>, activeId: String?, homePage: String) {
        val restored = saved.map { TabState(id = it.id, url = it.url, title = it.title) }
        if (restored.isEmpty()) {
            newTab(homePage)
        } else {
            _tabs.value = restored
            _activeId.value = restored.firstOrNull { it.id == activeId }?.id ?: restored.first().id
        }
    }

    fun newTab(url: String, isPrivate: Boolean = false, openerId: String? = null, select: Boolean = true): TabState {
        val tab = TabState(
            id = UUID.randomUUID().toString(),
            url = url,
            title = if (url == UrlUtils.HOME_URL) "Start page" else UrlUtils.displayUrl(url).ifEmpty { "New tab" },
            isPrivate = isPrivate,
            openerId = openerId,
        )
        _tabs.update { list ->
            val openerIndex = list.indexOfFirst { it.id == openerId }
            if (openerIndex >= 0) list.toMutableList().apply { add(openerIndex + 1, tab) } else list + tab
        }
        if (select) _activeId.value = tab.id
        schedulePersist()
        return tab
    }

    /** Removes a tab and returns the id of the tab that becomes active (null if none remain). */
    fun close(id: String): String? {
        val list = _tabs.value
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return _activeId.value
        val closing = list[index]
        val remaining = list.filterNot { it.id == id }
        _tabs.value = remaining
        if (_activeId.value == id) {
            val opener = remaining.firstOrNull { it.id == closing.openerId }
            _activeId.value = opener?.id ?: remaining.getOrNull(index.coerceAtMost(remaining.size - 1))?.id
        }
        schedulePersist()
        return _activeId.value
    }

    fun select(id: String) {
        if (_tabs.value.any { it.id == id }) {
            _activeId.value = id
            schedulePersist()
        }
    }

    fun update(id: String, transform: (TabState) -> TabState) {
        var persistRelevant = false
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id != id) {
                    tab
                } else {
                    val updated = transform(tab)
                    if (updated.url != tab.url || updated.title != tab.title) persistRelevant = true
                    updated
                }
            }
        }
        if (persistRelevant) schedulePersist()
    }

    fun hasPrivateTabs(): Boolean = _tabs.value.any { it.isPrivate }

    fun schedulePersist() {
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(400)
            persistNow()
        }
    }

    suspend fun persistNow() {
        val entities = _tabs.value.filterNot { it.isPrivate }.mapIndexed { index, tab ->
            val url = when {
                tab.showingHome -> UrlUtils.HOME_URL
                UrlUtils.isWebUrl(tab.url) -> UrlUtils.sanitizeForStorage(tab.url)
                else -> UrlUtils.HOME_URL
            }
            TabEntity(id = tab.id, url = url, title = tab.title, position = index)
        }
        val active = activeTab?.takeUnless { it.isPrivate }?.id ?: entities.firstOrNull()?.id
        persistTabs(entities, active)
    }
}
