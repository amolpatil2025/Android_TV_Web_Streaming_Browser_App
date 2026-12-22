package com.patilweb.tvstreambrowser.browser

import java.net.URLEncoder

enum class SearchEngine(val label: String, private val template: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s");

    fun searchUrl(query: String): String = template.replace("%s", URLEncoder.encode(query, "UTF-8"))
}

/** How a navigation to a URL should be treated. */
enum class UrlAction {
    /** Ordinary http(s) page: load in the WebView. */
    LOAD,

    /** Android `intent:` URI: needs sanitising and confirmation before launching anything. */
    INTENT,

    /** Other app schemes (market:, mailto:, ...): only with explicit user confirmation. */
    EXTERNAL,

    /** Dangerous or local schemes (javascript:, file:, content:, data:, ...): never navigated. */
    BLOCK,
}

/** Pure-Kotlin URL helpers (no android.net.Uri) so they can be unit tested on the JVM. */
object UrlUtils {
    /** Internal marker for the native start page; never loaded into a WebView. */
    const val HOME_URL = "about:home"

    private val blockedSchemes = setOf(
        "javascript", "file", "content", "data", "blob", "filesystem", "chrome", "chrome-extension",
        "view-source", "about", "ws", "wss", "jar",
    )
    private val ipv4 = Regex("""^(\d{1,3})(\.\d{1,3}){3}$""")
    private val hostLabel = Regex("""^[\p{L}\p{N}]([\p{L}\p{N}-]{0,62}[\p{L}\p{N}])?$""")
    private val schemeRegex = Regex("""^([a-zA-Z][a-zA-Z0-9+.\-]*):""")

    /** Turns address-bar input into a URL: explicit http(s) URLs, bare hosts (upgraded to https), or a search. */
    fun resolveInput(raw: String, engine: SearchEngine): String {
        val input = raw.trim()
        if (input.isEmpty() || input.equals(HOME_URL, ignoreCase = true)) return HOME_URL
        val hasSpace = input.any { it.isWhitespace() }
        val lower = input.lowercase()
        if (!hasSpace && (lower.startsWith("https://") || lower.startsWith("http://"))) return input
        if (!hasSpace && !lower.contains("://") && looksLikeHost(input)) return "https://$input"
        return engine.searchUrl(input)
    }

    fun looksLikeHost(input: String): Boolean {
        val authority = input.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@')) return false
        val host = authority.substringBefore(':')
        val port = authority.substringAfter(':', "")
        if (port.isNotEmpty() && (port.toIntOrNull() == null || port.toInt() !in 1..65535)) return false
        if (host.equals("localhost", ignoreCase = true)) return true
        if (ipv4.matches(host)) return host.split('.').all { it.toInt() in 0..255 }
        val labels = host.split('.')
        if (labels.size < 2) return false
        if (!labels.all { hostLabel.matches(it) }) return false
        val tld = labels.last()
        return tld.length >= 2 && tld.all { it.isLetter() }
    }

    fun scheme(url: String): String? = schemeRegex.find(url.trim())?.groupValues?.get(1)?.lowercase()

    fun classify(url: String): UrlAction {
        val trimmed = url.trim()
        if (trimmed.equals("about:blank", ignoreCase = true)) return UrlAction.LOAD
        return when (val s = scheme(trimmed)) {
            null -> UrlAction.BLOCK
            "http", "https" -> UrlAction.LOAD
            "intent" -> UrlAction.INTENT
            in blockedSchemes -> UrlAction.BLOCK
            else -> if (s.startsWith("android-")) UrlAction.BLOCK else UrlAction.EXTERNAL
        }
    }

    /** Lower-case host of an http(s) URL, or null. */
    fun host(url: String): String? {
        val s = scheme(url) ?: return null
        if (s != "http" && s != "https") return null
        val afterScheme = url.trim().substringAfter("://", "")
        val authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@')
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']') + "]"
        } else {
            authority.substringBefore(':')
        }
        return host.lowercase().trimEnd('.').ifEmpty { null }
    }

    /** Key used for per-site settings: host without a leading "www.". */
    fun siteKey(url: String): String? = host(url)?.removePrefix("www.")

    fun isSecure(url: String): Boolean = scheme(url) == "https"

    fun isWebUrl(url: String): Boolean = scheme(url).let { it == "http" || it == "https" }

    private val youTubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com")
    private val youTubeVideoId = Regex("""^[A-Za-z0-9_-]{6,}$""")

    /** The TV ("leanback") YouTube interface at youtube.com/tv, which is built for remotes. */
    fun isYouTubeTv(url: String?): Boolean {
        if (url == null) return false
        val host = host(url) ?: return false
        if (host !in youTubeHosts) return false
        val path = url.substringAfter("://").substringAfter('/', "").substringBefore('#').substringBefore('?')
        return path == "tv" || path.startsWith("tv/")
    }

    /**
     * Maps an ordinary YouTube link (home, watch, youtu.be, shorts) to the TV interface, or null if the URL is
     * not a YouTube page that the TV interface can show (e.g. already /tv, account or studio pages).
     */
    fun youTubeTvUrl(url: String): String? {
        val host = host(url) ?: return null
        if (isYouTubeTv(url)) return null
        val afterHost = url.substringAfter("://").substringAfter('/', "")
        val path = afterHost.substringBefore('#').substringBefore('?').trimEnd('/')
        val query = afterHost.substringAfter('?', "").substringBefore('#')
        fun param(name: String) = query.split('&').firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")
        val videoId = when {
            host == "youtu.be" -> path.substringBefore('/')
            host !in youTubeHosts -> return null
            path == "watch" -> param("v")
            path.startsWith("shorts/") || path.startsWith("live/") || path.startsWith("embed/") -> path.substringAfter('/')
            path.isEmpty() -> null
            path == "feed/subscriptions" || path == "results" || path.startsWith("@") ||
                path.startsWith("channel/") || path.startsWith("c/") || path == "playlist" -> null
            else -> return null
        }
        return if (videoId != null && youTubeVideoId.matches(videoId)) {
            "https://www.youtube.com/tv#/watch?v=$videoId"
        } else {
            "https://www.youtube.com/tv"
        }
    }

    /** WebView's own pages (e.g. chrome-error://chromewebdata/), which must not replace the tab's real URL. */
    fun isInternalPage(url: String?): Boolean =
        url != null && !isWebUrl(url) && !url.equals("about:blank", ignoreCase = true)

    /** Compact form for the address bar, e.g. "kick.com/xqc". */
    fun displayUrl(url: String): String {
        if (url == HOME_URL) return ""
        return url.removePrefix("https://").removePrefix("http://").removePrefix("www.").removeSuffix("/")
    }

    private val sensitiveParam = Regex(
        "^(code|state|token|access_token|id_token|refresh_token|auth|authorization|session|sessionid|sid|" +
            "password|passwd|pwd|secret|key|api_key|apikey|sig|signature|otp|ticket|jwt|saml\\w*)$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * URL safe to persist in history/tabs: drops the fragment and query parameters that commonly carry
     * credentials (OAuth codes, tokens, signatures).
     */
    fun sanitizeForStorage(url: String): String {
        val noFragment = url.substringBefore('#')
        val query = noFragment.substringAfter('?', "")
        if (query.isEmpty()) return noFragment
        val base = noFragment.substringBefore('?')
        val kept = query.split('&').filter { part ->
            val name = part.substringBefore('=')
            name.isNotEmpty() && !sensitiveParam.matches(name)
        }
        return if (kept.isEmpty()) base else base + "?" + kept.joinToString("&")
    }

    /** Candidate cookie domains for a host: the host itself and each parent domain with at least two labels. */
    fun cookieDomains(host: String): List<String> {
        val labels = host.removePrefix(".").split('.')
        if (labels.size < 2 || ipv4.matches(host)) return listOf(host)
        return (0..labels.size - 2).map { labels.drop(it).joinToString(".") }
    }
}

object UserAgents {
    private val chromeVersion = Regex("""Chrome/(\d+)""")

    /** Desktop Chrome on Linux, matching the installed WebView's Chromium major version. */
    fun desktop(defaultUserAgent: String): String {
        val major = chromeVersion.find(defaultUserAgent)?.groupValues?.get(1) ?: "120"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
    }

    /** Smart-TV user agent; youtube.com/tv only serves its TV interface to TV browsers. */
    fun tv(defaultUserAgent: String): String {
        val major = chromeVersion.find(defaultUserAgent)?.groupValues?.get(1) ?: "120"
        return "Mozilla/5.0 (SMART-TV; LINUX; Tizen 8.0) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "$major.0.0.0/8.0 TV Safari/537.36"
    }

    /** The WebView's own user agent, ensuring the "Mobile" token that phone layouts key off. */
    fun mobile(defaultUserAgent: String): String =
        if (defaultUserAgent.contains(" Mobile ")) {
            defaultUserAgent
        } else {
            defaultUserAgent.replace(" Safari/", " Mobile Safari/")
        }
}
