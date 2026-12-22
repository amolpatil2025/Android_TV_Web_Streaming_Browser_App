package com.patilweb.tvstreambrowser.browser

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Lightweight ad, tracker, and malware blocker backed by lists compiled from GeniusAdBlockerV3.
 * Uses O(subdomain-count) HashSet lookups so it stays fast and low-memory on Android TV.
 */
class AdBlockEngine(
    initialAdDomains: Set<String> = emptySet(),
    initialMalwareDomains: Set<String> = emptySet(),
    initialTrackingParams: Set<String> = emptySet(),
) {
    @Volatile private var adDomains: Set<String> = initialAdDomains
    @Volatile private var malwareDomains: Set<String> = initialMalwareDomains
    @Volatile private var trackingParams: Set<String> = initialTrackingParams
    @Volatile var ytAdBlockScript: String? = null
        private set

    private val _blockedCount = MutableStateFlow(0)
    val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

    fun loadAsync(context: Context, scope: CoroutineScope) {
        val assets = context.applicationContext.assets
        scope.launch(Dispatchers.IO) {
            adDomains = readLines(assets, "adblock/ad_domains.txt")
            malwareDomains = readLines(assets, "adblock/malware_domains.txt")
            trackingParams = readLines(assets, "adblock/tracking_params.txt")
            ytAdBlockScript = readYouTubeScripts(assets)
        }
    }

    fun getYtAdBlockScript(context: Context): String? {
        ytAdBlockScript?.let { return it }
        return readYouTubeScripts(context.applicationContext.assets)?.also { ytAdBlockScript = it }
    }

    fun isMalware(host: String?): Boolean = matchesDomain(host, malwareDomains)

    fun isAdOrTracker(host: String?): Boolean = matchesDomain(host, adDomains)

    fun recordBlocked() {
        _blockedCount.update { it + 1 }
    }

    /** Strips known tracking query parameters (utm_*, fbclid, gclid, etc.) while preserving the rest of the URL. */
    fun stripTrackingParams(url: String): String {
        val params = trackingParams
        if (params.isEmpty()) return url
        val qIndex = url.indexOf('?')
        if (qIndex < 0) return url
        val hashIndex = url.indexOf('#', qIndex)
        val base = url.substring(0, qIndex)
        val query = if (hashIndex >= 0) url.substring(qIndex + 1, hashIndex) else url.substring(qIndex + 1)
        val fragment = if (hashIndex >= 0) url.substring(hashIndex) else ""
        if (query.isEmpty()) return url
        var changed = false
        val kept = query.split('&').filter { part ->
            val name = part.substringBefore('=')
            val remove = name.isNotEmpty() && name in params
            if (remove) changed = true
            !remove
        }
        if (!changed) return url
        return if (kept.isEmpty()) base + fragment else "$base?${kept.joinToString("&")}$fragment"
    }

    private fun matchesDomain(rawHost: String?, set: Set<String>): Boolean {
        if (rawHost.isNullOrBlank() || set.isEmpty()) return false
        var candidate = rawHost.lowercase().trimEnd('.')
        while (true) {
            if (candidate in set) return true
            val dot = candidate.indexOf('.')
            if (dot < 0 || dot == candidate.lastIndex) return false
            candidate = candidate.substring(dot + 1)
        }
    }

    /** TV-client JSON.parse pruning first, then the GeniusAdBlocker fetch/XHR pruning, CSS and ad skipper. */
    private fun readYouTubeScripts(assets: android.content.res.AssetManager): String? = runCatching {
        listOf("adblock/yt_tv_adblock.js", "adblock/yt_adblock.js").joinToString("\n;\n") { path ->
            assets.open(path).bufferedReader().use { it.readText() }
        }
    }.getOrNull()

    private fun readLines(assets: android.content.res.AssetManager, path: String): Set<String> =
        runCatching {
            assets.open(path).bufferedReader().useLines { lines ->
                val result = HashSet<String>()
                lines.forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) result.add(trimmed)
                }
                result
            }
        }.getOrDefault(emptySet())
}
