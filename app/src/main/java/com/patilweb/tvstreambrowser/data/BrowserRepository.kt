package com.patilweb.tvstreambrowser.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BrowserRepository(private val db: BrowserDatabase) {
    private val bookmarkDao = db.bookmarkDao()
    private val historyDao = db.historyDao()
    private val tabDao = db.tabDao()
    private val siteDao = db.siteSettingsDao()

    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()

    val siteSettings: Flow<Map<String, SiteSettingsEntity>> =
        siteDao.observeAll().map { list -> list.associateBy { it.host } }

    fun recentHistory(limit: Int): Flow<List<HistoryEntity>> = historyDao.observeRecent(limit)

    fun searchHistory(query: String): Flow<List<HistoryEntity>> = historyDao.search(query)

    /** Returns true when the page is now bookmarked. */
    suspend fun toggleBookmark(url: String, title: String): Boolean {
        val existing = bookmarkDao.findByUrl(url)
        return if (existing != null) {
            bookmarkDao.delete(existing.id)
            false
        } else {
            bookmarkDao.insert(BookmarkEntity(title = title.ifBlank { url }, url = url, position = bookmarkDao.maxPosition() + 1))
            true
        }
    }

    suspend fun saveBookmark(id: Long?, title: String, url: String) {
        if (id == null) {
            bookmarkDao.insert(BookmarkEntity(title = title.ifBlank { url }, url = url, position = bookmarkDao.maxPosition() + 1))
        } else {
            val current = bookmarkDao.findByUrl(url)
            if (current != null && current.id != id) bookmarkDao.delete(current.id)
            bookmarkDao.update(BookmarkEntity(id = id, title = title.ifBlank { url }, url = url, position = current?.position ?: 0))
        }
    }

    suspend fun deleteBookmark(id: Long) = bookmarkDao.delete(id)

    suspend fun recordVisit(url: String, title: String) {
        val now = System.currentTimeMillis()
        val existing = historyDao.findByUrl(url)
        if (existing != null) {
            historyDao.touch(existing.id, title.ifBlank { existing.title }, now)
        } else {
            historyDao.insert(HistoryEntity(url = url, title = title.ifBlank { url }, visitedAt = now))
            historyDao.trim(MAX_HISTORY)
        }
    }

    suspend fun updateHistoryTitle(url: String, title: String) {
        if (title.isNotBlank()) historyDao.updateTitle(url, title)
    }

    suspend fun deleteHistory(id: Long) = historyDao.delete(id)

    suspend fun clearHistory() = historyDao.clear()

    suspend fun loadTabs(): List<TabEntity> = tabDao.getAll()

    suspend fun saveTabs(tabs: List<TabEntity>) = tabDao.replaceAll(tabs)

    suspend fun saveSiteSettings(settings: SiteSettingsEntity) = siteDao.upsert(settings)

    suspend fun resetSiteSettings(host: String) = siteDao.delete(host)

    private companion object {
        const val MAX_HISTORY = 2000
    }
}
