package com.patilweb.tvstreambrowser.browser

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import java.io.ByteArrayInputStream
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.patilweb.tvstreambrowser.MainActivity
import com.patilweb.tvstreambrowser.data.BrowserSettings
import com.patilweb.tvstreambrowser.data.PopupPolicy
import com.patilweb.tvstreambrowser.data.UserAgentMode
import java.net.URISyntaxException
import kotlin.math.roundToInt

/**
 * Owns the WebView instances (one per loaded tab) for the lifetime of the activity, so Compose
 * recomposition never recreates them. The active tab's WebView is shown inside [host].
 */
class WebViewController(
    private val activity: ComponentActivity,
    private val vm: BrowserViewModel,
    private val cursor: RemoteCursorController,
    private val fullscreen: FullscreenVideoController,
) {
    val host: FrameLayout = FrameLayout(activity).apply {
        setBackgroundColor(Color.BLACK)
        descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    }

    private val handler = Handler(Looper.getMainLooper())
    private val webViews = LinkedHashMap<String, WebView>()
    private val lastUsed = HashMap<String, Long>()
    private val scriptHandlers = HashMap<String, ScriptHandler>()
    private val ytAdBlockHandlers = HashMap<String, ScriptHandler>()
    private val grantedProtectedMedia = HashSet<String>()
    private var attachedId: String? = null
    private var pendingPermission: PermissionRequest? = null
    private val density = activity.resources.displayMetrics.density
    private val defaultUserAgent: String by lazy { WebSettings.getDefaultUserAgent(activity) }
    private var appliedSettings: BrowserSettings? = null

    /** Each live WebView can cost hundreds of MB on video sites; TVs with ~2 GB RAM get fewer. */
    private val maxLiveWebViews: Int = run {
        val am = activity.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (am.isLowRamDevice || info.totalMem < 3L * 1024 * 1024 * 1024) 2 else 3
    }

    init {
        cursor.attachTo(host) { activeWebView }
        deletePrivateProfileIfUnused()
    }

    /** WebView of the active tab, if it is currently attached. */
    val activeWebView: WebView?
        get() = attachedId?.let { webViews[it] }?.takeIf { it.parent === host }

    // region tab <-> WebView binding

    fun syncActive(tab: TabState?) {
        if (tab == null) {
            detachCurrent()
            return
        }
        var wv = webViews[tab.id]
        if (wv == null && !tab.showingHome && tab.error == null && UrlUtils.isWebUrl(tab.url)) {
            wv = createWebView(tab)
            loadInto(wv, tab.url)
        }
        if (attachedId != tab.id || (wv != null && wv.parent !== host)) {
            detachCurrent()
            attachedId = tab.id
            if (wv != null) {
                (wv.parent as? ViewGroup)?.removeView(wv)
                host.addView(wv, 0, matchParent())
                wv.onResume()
            }
            cursor.bringToFront()
        }
        lastUsed[tab.id] = System.currentTimeMillis()
    }

    private fun detachCurrent() {
        val id = attachedId ?: return
        webViews[id]?.let { wv ->
            if (wv.parent === host) {
                pauseMedia(wv)
                wv.onPause()
                host.removeView(wv)
            }
        }
        attachedId = null
    }

    private fun attachIfActive(tabId: String) {
        if (vm.activeTabId.value == tabId) syncActive(vm.tab(tabId))
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(tab: TabState): WebView {
        val usePrivateProfile = tab.isPrivate && WebCapabilities.multiProfile
        if (usePrivateProfile) ProfileStore.getInstance().getOrCreateProfile(PRIVATE_PROFILE)
        val wv = WebView(activity)
        if (usePrivateProfile) WebViewCompat.setProfile(wv, PRIVATE_PROFILE)

        wv.layoutParams = matchParent()
        wv.isFocusable = true
        wv.isFocusableInTouchMode = true
        with(wv.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = !vm.settings.value.autoplay
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(wv.settings, true)
        }
        val cookies = cookieManagerFor(tab.isPrivate)
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(wv, vm.settings.value.thirdPartyCookies)

        wv.webViewClient = Client(tab.id)
        wv.webChromeClient = Chrome(tab.id)
        wv.setDownloadListener { url, _, _, mimeType, _ ->
            confirmExternal(url, "This link is a file download (${mimeType.ifBlank { "unknown type" }}). Downloads aren't supported here. Open it with another app?")
        }
        if (vm.settings.value.enhancedDpad) installSpatialNavigation(tab.id, wv)
        if (vm.settings.value.adBlockEnabled) installYouTubeAdBlock(tab.id, wv)

        webViews[tab.id] = wv
        lastUsed[tab.id] = System.currentTimeMillis()
        trimLiveWebViews(keepId = tab.id)
        return wv
    }

    private fun installSpatialNavigation(tabId: String, wv: WebView) {
        if (!WebCapabilities.documentStartScript || scriptHandlers.containsKey(tabId)) return
        runCatching { WebViewCompat.addDocumentStartJavaScript(wv, PageScripts.SPATIAL_NAVIGATION, setOf("*")) }
            .onSuccess { scriptHandlers[tabId] = it }
    }

    private fun installYouTubeAdBlock(tabId: String, wv: WebView) {
        if (!WebCapabilities.documentStartScript || ytAdBlockHandlers.containsKey(tabId)) return
        val script = vm.adBlock.getYtAdBlockScript(activity) ?: return
        runCatching {
            WebViewCompat.addDocumentStartJavaScript(wv, script, setOf("https://*.youtube.com", "https://youtube.com"))
        }.onSuccess { ytAdBlockHandlers[tabId] = it }
    }

    /** Destroys least-recently-used background WebViews; their tabs reload from URL when reopened. */
    private fun trimLiveWebViews(keepId: String?, limit: Int = maxLiveWebViews) {
        while (webViews.size > limit) {
            val victim = webViews.keys
                .filter { it != keepId && it != attachedId }
                .minByOrNull { lastUsed[it] ?: 0L } ?: return
            webViews.remove(victim)?.let(::destroyWebView)
            scriptHandlers.remove(victim)
            ytAdBlockHandlers.remove(victim)
            vm.updateTab(victim) { it.copy(isLoading = false, progress = 100) }
        }
    }

    fun trimMemory() = trimLiveWebViews(keepId = attachedId, limit = 1)

    private fun destroyWebView(wv: WebView) {
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.onPause()
        wv.webChromeClient = null
        wv.destroy()
    }

    // endregion

    // region navigation

    fun navigate(input: String) {
        val id = vm.activeTabId.value ?: return
        load(id, vm.resolveInput(input))
    }

    private fun forTv(url: String): String =
        if (vm.settings.value.youTubeTv) UrlUtils.youTubeTvUrl(url) ?: url else url

    fun load(tabId: String, requestedUrl: String) {
        val tab = vm.tab(tabId) ?: return
        val url = forTv(requestedUrl)
        if (url == UrlUtils.HOME_URL) {
            showHome()
            return
        }
        when (UrlUtils.classify(url)) {
            UrlAction.LOAD -> Unit
            UrlAction.INTENT -> return handleIntentUrl(tabId, url, userInitiated = true)
            UrlAction.EXTERNAL -> return confirmExternal(url)
            UrlAction.BLOCK -> return vm.message("This kind of address can't be opened for security reasons")
        }
        val wv = webViews[tabId] ?: createWebView(tab)
        vm.updateTab(tabId) { it.copy(showingHome = false, url = url, error = null, isLoading = true, progress = 5) }
        loadInto(wv, url)
        attachIfActive(tabId)
        if (tabId == vm.activeTabId.value) handler.post { focusWeb() }
    }

    private fun loadInto(wv: WebView, requestedUrl: String) {
        val url = forTv(requestedUrl)
        applySiteSettings(wv, url)
        wv.loadUrl(url)
    }

    fun canGoBack(tabId: String): Boolean = webViews[tabId]?.canGoBack() == true

    fun goBack() {
        activeWebView?.takeIf { it.canGoBack() }?.goBack()
    }

    fun goForward() {
        activeWebView?.takeIf { it.canGoForward() }?.goForward()
    }

    fun reload() {
        val tab = vm.activeTab.value ?: return
        val error = tab.error
        when {
            error != null -> load(tab.id, error.url)
            tab.showingHome -> Unit
            webViews[tab.id] != null -> webViews[tab.id]?.reload()
            else -> load(tab.id, tab.url)
        }
    }

    fun stop() {
        val tab = vm.activeTab.value ?: return
        webViews[tab.id]?.stopLoading()
        vm.updateTab(tab.id) { it.copy(isLoading = false, progress = 100) }
    }

    fun showHome() {
        val tab = vm.activeTab.value ?: return
        activeWebView?.let(::pauseMedia)
        vm.updateTab(tab.id) { it.copy(showingHome = true, error = null, isLoading = false, progress = 100) }
    }

    /** From the start page, return to the page still loaded underneath it (if any). */
    fun returnFromHome(): Boolean {
        val tab = vm.activeTab.value ?: return false
        val url = webViews[tab.id]?.url ?: return false
        if (!tab.showingHome || !UrlUtils.isWebUrl(url)) return false
        vm.updateTab(tab.id) { it.copy(showingHome = false, url = url) }
        handler.post { focusWeb() }
        return true
    }

    fun focusWeb(): Boolean {
        val wv = activeWebView ?: return false
        if (!host.isShown) return false
        return wv.requestFocus(View.FOCUS_DOWN)
    }

    fun webHasFocus(): Boolean = activeWebView?.hasFocus() == true

    fun canGoBackActive(): Boolean = activeWebView?.canGoBack() == true

    // endregion

    // region tabs

    fun newTab(url: String = vm.settings.value.homePage, private: Boolean = false) {
        if (vm.tabs.value.size >= MAX_TABS) {
            vm.message("Tab limit reached ($MAX_TABS). Close a tab to open another.")
            return
        }
        if (private && !WebCapabilities.multiProfile) {
            vm.message("Private tabs need a newer Android System WebView on this TV")
            return
        }
        val tab = vm.tabManager.newTab(UrlUtils.HOME_URL, isPrivate = private)
        if (url != UrlUtils.HOME_URL) load(tab.id, url)
    }

    fun selectTab(id: String) = vm.tabManager.select(id)

    fun closeTab(id: String) {
        val wasPrivate = vm.tab(id)?.isPrivate == true
        if (attachedId == id) detachCurrent()
        webViews.remove(id)?.let(::destroyWebView)
        scriptHandlers.remove(id)
        ytAdBlockHandlers.remove(id)
        lastUsed.remove(id)
        if (vm.tabManager.close(id) == null) vm.tabManager.newTab(UrlUtils.HOME_URL)
        if (wasPrivate && !vm.tabManager.hasPrivateTabs()) handler.postDelayed({ deletePrivateProfileIfUnused() }, 1_000)
    }

    fun closeAllTabs() {
        vm.tabs.value.map { it.id }.forEach(::closeTab)
    }

    // endregion

    // region media & lifecycle

    fun mediaCommand(command: PageScripts.MediaCommand, keyCode: Int) {
        val wv = activeWebView ?: return
        wv.evaluateJavascript(PageScripts.mediaCommand(command)) { result ->
            if (result != "true") {
                // No main-frame <video> (e.g. a cross-origin embedded player): let the page see the key.
                wv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                wv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
    }

    fun pauseMedia(wv: WebView) = wv.evaluateJavascript(PageScripts.PAUSE_ALL, null)

    fun pauseAllMedia() = webViews.values.forEach(::pauseMedia)

    fun queryPlaying(callback: (Boolean) -> Unit) {
        val wv = activeWebView
        if (wv == null || vm.activeTab.value?.showingHome == true) {
            callback(false)
            return
        }
        wv.evaluateJavascript(PageScripts.IS_PLAYING) { callback(it == "true") }
    }

    fun onStart() {
        webViews.values.firstOrNull()?.resumeTimers()
        activeWebView?.onResume()
    }

    fun onStop(inPictureInPicture: Boolean) {
        flushCookies()
        if (inPictureInPicture) return
        pauseAllMedia()
        activeWebView?.onPause()
        webViews.values.firstOrNull()?.pauseTimers()
    }

    fun flushCookies() {
        CookieManager.getInstance().flush()
    }

    fun onSettingsChanged(settings: BrowserSettings) {
        val previous = appliedSettings
        appliedSettings = settings
        if (previous == null) return
        if (previous.thirdPartyCookies != settings.thirdPartyCookies) {
            webViews.forEach { (id, wv) ->
                cookieManagerFor(vm.tab(id)?.isPrivate == true).setAcceptThirdPartyCookies(wv, settings.thirdPartyCookies)
            }
        }
        if (previous.enhancedDpad != settings.enhancedDpad) {
            if (settings.enhancedDpad) {
                webViews.forEach { (id, wv) -> installSpatialNavigation(id, wv) }
            } else {
                scriptHandlers.values.forEach { it.remove() }
                scriptHandlers.clear()
            }
        }
        if (previous.adBlockEnabled != settings.adBlockEnabled) {
            if (settings.adBlockEnabled) {
                webViews.forEach { (id, wv) -> installYouTubeAdBlock(id, wv) }
            } else {
                ytAdBlockHandlers.values.forEach { it.remove() }
                ytAdBlockHandlers.clear()
            }
        }
    }

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        flushCookies()
        webViews.values.forEach(::destroyWebView)
        webViews.clear()
        attachedId = null
    }

    // endregion

    // region privacy

    fun clearAllBrowsingData() {
        val cookies = CookieManager.getInstance()
        cookies.removeAllCookies { cookies.flush() }
        WebStorage.getInstance().deleteAllData()
        if (webViews.isEmpty()) {
            WebView(activity).apply {
                clearCache(true)
                destroy()
            }
        } else {
            webViews.values.forEach {
                it.clearCache(true)
                it.clearHistory()
                it.clearFormData()
            }
        }
        WebViewDatabase.getInstance(activity).clearHttpAuthUsernamePassword()
        grantedProtectedMedia.clear()
        vm.clearHistory(announce = false)
        vm.message("All browsing data cleared. You are now signed out of websites.")
        activeWebView?.reload()
    }

    /**
     * Best-effort per-site clearing. Android exposes per-origin storage deletion, but cookies can only be
     * expired by name for the paths/domains we can address, and the HTTP cache is not per-site.
     */
    fun clearSiteData(url: String) {
        val host = UrlUtils.host(url) ?: return
        val bare = host.removePrefix("www.")
        val hosts = linkedSetOf(host, bare, "www.$bare")
        val storage = WebStorage.getInstance()
        hosts.forEach { h -> listOf("https", "http").forEach { s -> storage.deleteOrigin("$s://$h") } }

        val cookies = CookieManager.getInstance()
        val domains = UrlUtils.cookieDomains(host)
        hosts.forEach { h ->
            listOf("https", "http").forEach { scheme ->
                val cookieUrl = "$scheme://$h/"
                val secure = if (scheme == "https") "; Secure" else ""
                cookies.getCookie(cookieUrl)
                    ?.split(';')
                    ?.map { it.substringBefore('=').trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    ?.forEach { name ->
                        cookies.setCookie(cookieUrl, "$name=; Max-Age=0; Path=/$secure")
                        domains.forEach { d -> cookies.setCookie(cookieUrl, "$name=; Max-Age=0; Path=/; Domain=$d$secure") }
                    }
            }
        }
        cookies.flush()
        grantedProtectedMedia.removeAll { UrlUtils.siteKey(it) == bare }
        vm.message("Cleared cookies and storage for $bare. Cached files remain; use Clear all browsing data to remove everything.")
        if (activeWebView?.url?.let(UrlUtils::siteKey) == bare) activeWebView?.reload()
    }

    private fun cookieManagerFor(isPrivate: Boolean): CookieManager =
        if (isPrivate && WebCapabilities.multiProfile) {
            ProfileStore.getInstance().getOrCreateProfile(PRIVATE_PROFILE).cookieManager
        } else {
            CookieManager.getInstance()
        }

    private fun deletePrivateProfileIfUnused() {
        if (!WebCapabilities.multiProfile || vm.tabManager.hasPrivateTabs()) return
        runCatching { ProfileStore.getInstance().deleteProfile(PRIVATE_PROFILE) }
    }

    // endregion

    // region external apps

    fun openInOtherBrowser(url: String) {
        if (!UrlUtils.isWebUrl(url)) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        val others = activity.packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != activity.packageName }
        if (others.isEmpty()) {
            vm.message("No other browser is installed on this TV")
            return
        }
        val chooser = Intent.createChooser(intent, "Open with").putExtra(
            Intent.EXTRA_EXCLUDE_COMPONENTS,
            arrayOf(ComponentName(activity, MainActivity::class.java)),
        )
        if (!launch(chooser)) vm.message("Couldn't open another browser")
    }

    fun confirmExternal(url: String, message: String = "This link wants to open another app:\n${url.take(120)}") {
        vm.showDialog(
            BrowserDialog.ExternalApp("Open in another app?", message) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
                if (!launch(intent)) vm.message("No installed app can open this link")
            },
        )
    }

    private fun handleIntentUrl(tabId: String, url: String, userInitiated: Boolean) {
        val intent = try {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
        } catch (e: URISyntaxException) {
            vm.message("Invalid app link")
            return
        }
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        intent.flags = intent.flags and (
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            ).inv()
        val fallback = intent.getStringExtra("browser_fallback_url")?.takeIf { UrlUtils.isWebUrl(it) }
        if (!userInitiated) {
            if (fallback != null) load(tabId, fallback) else vm.message("Blocked an automatic redirect to another app")
            return
        }
        val target = intent.`package` ?: "another app"
        vm.showDialog(
            BrowserDialog.ExternalApp("Open in another app?", "This page wants to open $target.") {
                if (!launch(intent)) {
                    if (fallback != null) load(tabId, fallback) else vm.message("That app isn't installed")
                }
            },
        )
    }

    private fun launch(intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    // endregion

    /** Applies per-site settings. Returns true when the user agent changed (needs a fresh navigation). */
    private fun applySiteSettings(wv: WebView, url: String): Boolean {
        if (!UrlUtils.isWebUrl(url)) return false
        val site = vm.siteSettingsFor(url)
        val ua = if (vm.settings.value.youTubeTv && UrlUtils.isYouTubeTv(url)) UserAgents.tv(defaultUserAgent) else when (site.userAgentMode) {
            UserAgentMode.DEFAULT -> defaultUserAgent
            UserAgentMode.MOBILE -> UserAgents.mobile(defaultUserAgent)
            UserAgentMode.DESKTOP -> UserAgents.desktop(defaultUserAgent)
        }
        val changed = wv.settings.userAgentString != ua
        if (changed) wv.settings.userAgentString = ua
        wv.settings.mediaPlaybackRequiresUserGesture = !site.autoplay
        wv.setInitialScale(if (site.zoomPercent == 100) 0 else (site.zoomPercent * density).roundToInt())
        return changed
    }

    private fun isMainDocument(tabId: String, view: WebView, url: String?): Boolean {
        if (url == null) return false
        return url == vm.tab(tabId)?.url || url == view.url || url == view.originalUrl
    }

    private inner class Client(private val tabId: String) : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val host = request.url?.host ?: return null
            val settings = vm.settings.value
            val blocked = (settings.malwareProtectionEnabled && vm.adBlock.isMalware(host)) ||
                (settings.adBlockEnabled && !request.isForMainFrame && vm.adBlock.isAdOrTracker(host))
            if (!blocked) return null
            vm.adBlock.recordBlocked()
            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            return when (UrlUtils.classify(url)) {
                UrlAction.LOAD -> {
                    val settings = vm.settings.value
                    val host = request.url?.host
                    if (request.isForMainFrame && settings.malwareProtectionEnabled && vm.adBlock.isMalware(host)) {
                        vm.adBlock.recordBlocked()
                        vm.updateTab(tabId) {
                            it.copy(
                                url = url,
                                title = UrlUtils.displayUrl(url),
                                isLoading = false,
                                error = PageError(
                                    url = url,
                                    title = "Blocked unsafe site",
                                    description = "This site is on the malware and phishing blocklist, so it was not loaded.",
                                    kind = PageError.Kind.SSL,
                                ),
                            )
                        }
                        return true
                    }
                    val isMainGet = request.isForMainFrame && request.method.equals("GET", ignoreCase = true)
                    val cleaned = if (isMainGet && settings.antiTrackingEnabled) vm.adBlock.stripTrackingParams(url) else url
                    val targetUrl = if (isMainGet) forTv(cleaned) else cleaned
                    val uaChanged = request.isForMainFrame && request.method.equals("GET", ignoreCase = true) && applySiteSettings(view, targetUrl)
                    if (targetUrl != url || uaChanged) {
                        view.loadUrl(targetUrl)
                        true
                    } else {
                        false
                    }
                }

                UrlAction.INTENT -> {
                    if (request.isForMainFrame) handleIntentUrl(tabId, url, request.hasGesture())
                    true
                }

                UrlAction.EXTERNAL -> {
                    if (request.isForMainFrame && request.hasGesture()) {
                        confirmExternal(url)
                    } else if (request.isForMainFrame) {
                        vm.message("Blocked an automatic redirect to another app")
                    }
                    true
                }

                UrlAction.BLOCK -> {
                    if (request.isForMainFrame) {
                        vm.message("Blocked an unsafe link")
                        true
                    } else {
                        // Let Chromium apply its own rules to sub-frames (e.g. about:srcdoc); never local files.
                        UrlUtils.scheme(url) in setOf("file", "content", "javascript")
                    }
                }
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (UrlUtils.isInternalPage(url)) return
            applySiteSettings(view, url)
            vm.updateTab(tabId) { it.copy(url = url, isLoading = true, error = null) }
            if (tabId == attachedId && UrlUtils.isWebUrl(url) && vm.siteSettingsFor(url).cursorByDefault) {
                vm.setCursorMode(true)
            }
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (UrlUtils.isInternalPage(url)) {
                vm.updateTab(tabId) { it.copy(isLoading = false, progress = 100, canGoBack = view.canGoBack()) }
                return
            }
            vm.updateTab(tabId) {
                it.copy(
                    url = url,
                    title = view.title?.takeIf { t -> t.isNotBlank() && t != url } ?: it.title,
                    isLoading = false,
                    progress = 100,
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward(),
                )
            }
            if (vm.settings.value.enhancedDpad && !scriptHandlers.containsKey(tabId)) {
                view.evaluateJavascript(PageScripts.SPATIAL_NAVIGATION, null)
            }
            if (vm.settings.value.adBlockEnabled && !ytAdBlockHandlers.containsKey(tabId)) {
                val host = UrlUtils.host(url)
                if (host == "youtube.com" || host?.endsWith(".youtube.com") == true) {
                    vm.adBlock.ytAdBlockScript?.let { view.evaluateJavascript(it, null) }
                }
            }
            cookieManagerFor(vm.tab(tabId)?.isPrivate == true).flush()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (UrlUtils.isInternalPage(url)) return
            vm.updateTab(tabId) { it.copy(url = url, canGoBack = view.canGoBack(), canGoForward = view.canGoForward()) }
            val tab = vm.tab(tabId) ?: return
            if (!tab.isPrivate && !isReload) vm.recordVisit(url, view.title.orEmpty())
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            if (error.errorCode == ERROR_UNSUPPORTED_SCHEME) return
            val url = request.url.toString()
            vm.updateTab(tabId) {
                it.copy(
                    url = url,
                    title = UrlUtils.displayUrl(url),
                    isLoading = false,
                    error = PageError(url, "Can't open this page", describeNetworkError(error), PageError.Kind.NETWORK),
                )
            }
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            // Never proceed past certificate errors.
            handler.cancel()
            if (!isMainDocument(tabId, view, error.url)) return
            val reason = when (error.primaryError) {
                SslError.SSL_EXPIRED -> "The site's security certificate has expired."
                SslError.SSL_IDMISMATCH -> "The security certificate belongs to a different site."
                SslError.SSL_NOTYETVALID -> "The security certificate is not valid yet. Check the TV's date and time."
                SslError.SSL_DATE_INVALID -> "The certificate date is invalid. Check the TV's date and time."
                SslError.SSL_UNTRUSTED -> "The certificate is not issued by a trusted authority."
                else -> "The site's security certificate is invalid."
            }
            vm.updateTab(tabId) {
                it.copy(isLoading = false, title = UrlUtils.displayUrl(error.url), error = PageError(error.url, "Connection isn't secure", "$reason Your data could be at risk, so this page was not loaded.", PageError.Kind.SSL))
            }
        }

        @RequiresApi(Build.VERSION_CODES.O)
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            val url = vm.tab(tabId)?.url?.takeIf { UrlUtils.isWebUrl(it) } ?: view.url.orEmpty()
            if (webViews[tabId] === view) {
                webViews.remove(tabId)
                scriptHandlers.remove(tabId)
                ytAdBlockHandlers.remove(tabId)
            }
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
            val title = if (detail.didCrash()) "This page crashed" else "This page was closed to free memory"
            vm.updateTab(tabId) {
                it.copy(isLoading = false, error = PageError(url, title, "Select Reload to load it again.", PageError.Kind.CRASH))
            }
            return true
        }
    }

    private fun describeNetworkError(error: WebResourceError): String = when (error.errorCode) {
        WebViewClient.ERROR_HOST_LOOKUP -> "The address couldn't be found. Check the spelling or your internet connection."
        WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT -> "The site didn't respond. Check your connection and try again."
        WebViewClient.ERROR_TOO_MANY_REQUESTS -> "The site is receiving too many requests. Try again later."
        else -> error.description?.toString()?.ifBlank { null } ?: "Something went wrong loading this page."
    }

    private inner class Chrome(private val tabId: String) : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            vm.updateTab(tabId) { it.copy(progress = newProgress) }
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            if (title.isNullOrBlank() || UrlUtils.isInternalPage(view.url) || vm.tab(tabId)?.error != null) return
            vm.updateTab(tabId) { it.copy(title = title) }
            val tab = vm.tab(tabId)
            val url = view.url
            if (tab != null && !tab.isPrivate && url != null) vm.updateHistoryTitle(url, title)
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            fullscreen.show(view, callback)
        }

        override fun onHideCustomView() {
            fullscreen.hide()
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            val opener = vm.tab(tabId) ?: return false
            val allowed = when (vm.siteSettingsFor(view.url).popupPolicy) {
                PopupPolicy.BLOCK -> false
                PopupPolicy.USER_GESTURE -> isUserGesture
                PopupPolicy.ALLOW -> true
            }
            if (!allowed) {
                vm.message("Pop-up blocked. You can allow pop-ups in Site settings.")
                return false
            }
            if (vm.tabs.value.size >= MAX_TABS) {
                vm.message("Pop-up blocked: tab limit ($MAX_TABS) reached")
                return false
            }
            val child = vm.tabManager.newTab("about:blank", isPrivate = opener.isPrivate, openerId = tabId, select = true)
            vm.updateTab(child.id) { it.copy(title = "New window", showingHome = false) }
            val childView = createWebView(child)
            (resultMsg.obj as WebView.WebViewTransport).webView = childView
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            webViews.entries.firstOrNull { it.value === window }?.key?.let(::closeTab)
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val origin = request.origin.toString()
            val drm = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
            val site = UrlUtils.siteKey(origin) ?: origin
            if (request.resources.isNotEmpty() && request.resources.all { it == drm }) {
                if (origin in grantedProtectedMedia) {
                    request.grant(arrayOf(drm))
                    return
                }
                pendingPermission = request
                vm.showDialog(
                    BrowserDialog.Permission(
                        origin = site,
                        message = "$site wants to play protected (DRM) content using this TV's licensed DRM system. " +
                            "Allow for this session?",
                    ) { allow ->
                        pendingPermission = null
                        if (allow) {
                            grantedProtectedMedia += origin
                            request.grant(arrayOf(drm))
                        } else {
                            request.deny()
                        }
                    },
                )
            } else {
                request.deny()
                vm.message("Blocked $site from using the camera or microphone")
            }
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) {
            if (pendingPermission === request) {
                pendingPermission = null
                vm.dismissDialog()
            }
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
            callback.invoke(origin, false, false)
        }

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean {
            vm.message("File uploads aren't supported on TV")
            filePathCallback.onReceiveValue(null)
            return true
        }

        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        // Page console output can contain personal data; never forward it to logcat.
        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
    }

    private fun matchParent() = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

    companion object {
        const val MAX_TABS = 8
        private const val PRIVATE_PROFILE = "private_browsing"
    }
}
