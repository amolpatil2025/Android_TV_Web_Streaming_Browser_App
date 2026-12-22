package com.patilweb.tvstreambrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsTest {
    private val google = SearchEngine.GOOGLE

    @Test
    fun `bare hosts are upgraded to https`() {
        assertEquals("https://kick.com", UrlUtils.resolveInput("kick.com", google))
        assertEquals("https://kick.com/xqc", UrlUtils.resolveInput("  kick.com/xqc ", google))
        assertEquals("https://192.168.1.10:8080/", UrlUtils.resolveInput("192.168.1.10:8080/", google))
        assertEquals("https://localhost:3000", UrlUtils.resolveInput("localhost:3000", google))
    }

    @Test
    fun `explicit http and https urls are kept`() {
        assertEquals("http://example.com/a?b=1", UrlUtils.resolveInput("http://example.com/a?b=1", google))
        assertEquals("https://www.twitch.tv/", UrlUtils.resolveInput("https://www.twitch.tv/", google))
    }

    @Test
    fun `everything else becomes a search`() {
        assertEquals("https://www.google.com/search?q=kick+streams", UrlUtils.resolveInput("kick streams", google))
        assertEquals("https://www.google.com/search?q=hello", UrlUtils.resolveInput("hello", google))
        assertEquals("https://duckduckgo.com/?q=a%26b", UrlUtils.resolveInput("a&b", SearchEngine.DUCKDUCKGO))
        assertEquals(
            "https://www.google.com/search?q=javascript%3Aalert%281%29",
            UrlUtils.resolveInput("javascript:alert(1)", google),
        )
        assertEquals("https://www.google.com/search?q=1.5", UrlUtils.resolveInput("1.5", google))
    }

    @Test
    fun `empty input goes home`() {
        assertEquals(UrlUtils.HOME_URL, UrlUtils.resolveInput("   ", google))
    }

    @Test
    fun `dangerous schemes are blocked`() {
        listOf(
            "javascript:alert(1)", "JavaScript:alert(1)", "file:///sdcard/x.html", "content://com.x/y",
            "data:text/html,hi", "about:config", "chrome://flags", "view-source:https://a.com", "nonsense",
        ).forEach { assertEquals(it, UrlAction.BLOCK, UrlUtils.classify(it)) }
    }

    @Test
    fun `web, intent and app schemes are classified`() {
        assertEquals(UrlAction.LOAD, UrlUtils.classify("https://kick.com"))
        assertEquals(UrlAction.LOAD, UrlUtils.classify("HTTP://kick.com"))
        assertEquals(UrlAction.LOAD, UrlUtils.classify("about:blank"))
        assertEquals(UrlAction.INTENT, UrlUtils.classify("intent://scan/#Intent;scheme=zxing;end"))
        assertEquals(UrlAction.EXTERNAL, UrlUtils.classify("market://details?id=x"))
        assertEquals(UrlAction.EXTERNAL, UrlUtils.classify("mailto:a@b.com"))
    }

    @Test
    fun `host parsing`() {
        assertEquals("kick.com", UrlUtils.host("https://kick.com/xqc?x=1"))
        assertEquals("www.twitch.tv", UrlUtils.host("https://user:pw@WWW.Twitch.tv:443/videos"))
        assertEquals("twitch.tv", UrlUtils.siteKey("https://www.twitch.tv/"))
        assertNull(UrlUtils.host("javascript:alert(1)"))
        assertNull(UrlUtils.host("https:///nohost"))
    }

    @Test
    fun `display url is compact`() {
        assertEquals("kick.com/xqc", UrlUtils.displayUrl("https://www.kick.com/xqc/"))
        assertEquals("", UrlUtils.displayUrl(UrlUtils.HOME_URL))
    }

    @Test
    fun `credentials are stripped before storage`() {
        assertEquals(
            "https://kick.com/callback?lang=en",
            UrlUtils.sanitizeForStorage("https://kick.com/callback?code=abc123&state=xyz&lang=en#access_token=t"),
        )
        assertEquals("https://a.com/p", UrlUtils.sanitizeForStorage("https://a.com/p?token=1&SIG=2"))
        assertEquals("https://a.com/watch?v=42", UrlUtils.sanitizeForStorage("https://a.com/watch?v=42"))
    }

    @Test
    fun `youtube links map to the tv interface`() {
        assertEquals("https://www.youtube.com/tv", UrlUtils.youTubeTvUrl("https://www.youtube.com/"))
        assertEquals("https://www.youtube.com/tv", UrlUtils.youTubeTvUrl("https://m.youtube.com"))
        assertEquals(
            "https://www.youtube.com/tv#/watch?v=dQw4w9WgXcQ",
            UrlUtils.youTubeTvUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10"),
        )
        assertEquals("https://www.youtube.com/tv#/watch?v=dQw4w9WgXcQ", UrlUtils.youTubeTvUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("https://www.youtube.com/tv#/watch?v=abcDEF12345", UrlUtils.youTubeTvUrl("https://youtube.com/shorts/abcDEF12345"))
        assertEquals(null, UrlUtils.youTubeTvUrl("https://www.youtube.com/tv#/browse"))
        assertEquals(null, UrlUtils.youTubeTvUrl("https://www.youtube.com/account"))
        assertEquals(null, UrlUtils.youTubeTvUrl("https://music.youtube.com/"))
        assertEquals(null, UrlUtils.youTubeTvUrl("https://kick.com/"))
        assertTrue(UrlUtils.isYouTubeTv("https://www.youtube.com/tv#/watch?v=x"))
        assertTrue(UrlUtils.isYouTubeTv("https://www.youtube.com/tv?env_x=1"))
        assertFalse(UrlUtils.isYouTubeTv("https://www.youtube.com/tvshows"))
    }

    @Test
    fun `webview error pages are internal`() {
        assertTrue(UrlUtils.isInternalPage("chrome-error://chromewebdata/"))
        assertTrue(UrlUtils.isInternalPage("data:text/html,x"))
        assertFalse(UrlUtils.isInternalPage("about:blank"))
        assertFalse(UrlUtils.isInternalPage("https://kick.com/"))
        assertFalse(UrlUtils.isInternalPage(null))
    }

    @Test
    fun `cookie domains walk up to the registrable level`() {
        assertEquals(listOf("www.kick.com", "kick.com"), UrlUtils.cookieDomains("www.kick.com"))
        assertEquals(listOf("kick.com"), UrlUtils.cookieDomains("kick.com"))
    }

    @Test
    fun `looksLikeHost rejects non hosts`() {
        assertFalse(UrlUtils.looksLikeHost("hello"))
        assertFalse(UrlUtils.looksLikeHost("a.1"))
        assertFalse(UrlUtils.looksLikeHost("user@evil.com"))
        assertFalse(UrlUtils.looksLikeHost("999.1.1.1"))
        assertTrue(UrlUtils.looksLikeHost("sub.example.co.uk/path"))
    }
}

class UserAgentsTest {
    private val webView =
        "Mozilla/5.0 (Linux; Android 10; MiTV-MOOQ1 Build/QP1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Version/4.0 Chrome/159.0.8154.107 Safari/537.36"

    @Test
    fun `desktop ua matches chromium major and drops android tokens`() {
        val ua = UserAgents.desktop(webView)
        assertTrue(ua.contains("Chrome/159.0.0.0"))
        assertFalse(ua.contains("Android"))
        assertFalse(ua.contains("; wv"))
    }

    @Test
    fun `mobile ua adds the Mobile token only once`() {
        val ua = UserAgents.mobile(webView)
        assertTrue(ua.contains(" Mobile Safari/"))
        assertEquals(ua, UserAgents.mobile(ua))
    }
}
