package com.patilweb.tvstreambrowser.browser

import com.patilweb.tvstreambrowser.data.TabEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabManagerTest {
    private var saved: List<TabEntity> = emptyList()
    private var savedActive: String? = null
    private val manager = TabManager(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) { tabs, active ->
        saved = tabs
        savedActive = active
    }

    @Test
    fun `restore selects saved active tab`() {
        manager.restore(
            listOf(TabEntity("a", "https://kick.com/", "Kick", 0), TabEntity("b", "https://twitch.tv/", "Twitch", 1)),
            activeId = "b",
            homePage = UrlUtils.HOME_URL,
        )
        assertEquals("b", manager.activeId.value)
        assertEquals(2, manager.tabs.value.size)
        assertFalse(manager.tabs.value.first().showingHome)
    }

    @Test
    fun `empty restore opens a home tab`() {
        manager.restore(emptyList(), null, UrlUtils.HOME_URL)
        assertEquals(1, manager.tabs.value.size)
        assertTrue(manager.activeTab!!.showingHome)
    }

    @Test
    fun `closing a popup returns to its opener`() {
        manager.restore(emptyList(), null, UrlUtils.HOME_URL)
        val opener = manager.activeTab!!
        manager.newTab("https://a.com/")
        val popup = manager.newTab("about:blank", openerId = opener.id)
        assertEquals(popup.id, manager.activeId.value)
        assertEquals(opener.id, manager.close(popup.id))
    }

    @Test
    fun `private tabs and secrets are never persisted`() = runBlocking {
        manager.restore(emptyList(), null, UrlUtils.HOME_URL)
        val normal = manager.activeTab!!
        manager.update(normal.id) { it.copy(url = "https://a.com/cb?code=secret&x=1", showingHome = false) }
        manager.newTab("https://private.example/", isPrivate = true)
        manager.persistNow()
        assertEquals(1, saved.size)
        assertEquals("https://a.com/cb?x=1", saved.single().url)
        assertEquals(normal.id, savedActive)
    }
}
