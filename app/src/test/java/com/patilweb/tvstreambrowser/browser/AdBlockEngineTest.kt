package com.patilweb.tvstreambrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockEngineTest {
    private val engine = AdBlockEngine(
        initialAdDomains = setOf("doubleclick.net", "ads.example.com"),
        initialMalwareDomains = setOf("evil-malware.org"),
        initialTrackingParams = setOf("utm_source", "fbclid", "gclid"),
    )

    @Test
    fun `matches exact and subdomains for ads and malware`() {
        assertTrue(engine.isAdOrTracker("doubleclick.net"))
        assertTrue(engine.isAdOrTracker("pubads.g.doubleclick.net"))
        assertTrue(engine.isAdOrTracker("ADS.EXAMPLE.COM."))
        assertFalse(engine.isAdOrTracker("example.com"))
        assertFalse(engine.isAdOrTracker("kick.com"))

        assertTrue(engine.isMalware("evil-malware.org"))
        assertTrue(engine.isMalware("dl.evil-malware.org"))
        assertFalse(engine.isMalware("not-evil-malware.org"))
    }

    @Test
    fun `strips tracking parameters while keeping functional ones`() {
        assertEquals(
            "https://kick.com/xqc?lang=en#chat",
            engine.stripTrackingParams("https://kick.com/xqc?utm_source=twitter&lang=en&fbclid=123#chat"),
        )
        assertEquals(
            "https://kick.com/xqc",
            engine.stripTrackingParams("https://kick.com/xqc?gclid=abc"),
        )
        assertEquals(
            "https://kick.com/xqc?v=1",
            engine.stripTrackingParams("https://kick.com/xqc?v=1"),
        )
    }
}
