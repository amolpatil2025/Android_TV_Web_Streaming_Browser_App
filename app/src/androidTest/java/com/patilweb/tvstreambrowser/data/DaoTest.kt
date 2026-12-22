package com.patilweb.tvstreambrowser.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DaoTest {
    private lateinit var db: BrowserDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun bookmarksAreUniqueByUrl() = runBlocking {
        val dao = db.bookmarkDao()
        dao.insert(BookmarkEntity(title = "Kick", url = "https://kick.com/"))
        dao.insert(BookmarkEntity(title = "Kick again", url = "https://kick.com/"))
        assertEquals(1, dao.observeAll().first().size)
        val saved = dao.findByUrl("https://kick.com/")!!
        dao.delete(saved.id)
        assertNull(dao.findByUrl("https://kick.com/"))
    }

    @Test
    fun historyTouchSearchAndTrim() = runBlocking {
        val dao = db.historyDao()
        repeat(5) { dao.insert(HistoryEntity(url = "https://site$it.example/", title = "Site $it", visitedAt = it.toLong())) }
        val first = dao.findByUrl("https://site0.example/")!!
        dao.touch(first.id, "Renamed", visitedAt = 100)
        assertEquals(2, dao.findByUrl("https://site0.example/")!!.visitCount)
        assertEquals(1, dao.search("Renamed").first().size)
        dao.trim(keep = 2)
        val remaining = dao.observeRecent(10).first().map { it.url }
        assertEquals(listOf("https://site0.example/", "https://site4.example/"), remaining)
        dao.clear()
        assertEquals(0, dao.observeRecent(10).first().size)
    }

    @Test
    fun tabsReplaceAllKeepsOrder() = runBlocking {
        val dao = db.tabDao()
        dao.replaceAll(listOf(TabEntity("a", "https://a.com/", "A", 0), TabEntity("b", "https://b.com/", "B", 1)))
        dao.replaceAll(listOf(TabEntity("b", "https://b.com/", "B", 0)))
        assertEquals(listOf("b"), dao.getAll().map { it.id })
    }

    @Test
    fun siteSettingsUpsert() = runBlocking {
        val dao = db.siteSettingsDao()
        dao.upsert(SiteSettingsEntity(host = "kick.com"))
        dao.upsert(SiteSettingsEntity(host = "kick.com", zoomPercent = 150))
        assertEquals(150, dao.observeAll().first().single().zoomPercent)
        dao.delete("kick.com")
        assertEquals(0, dao.observeAll().first().size)
    }
}
