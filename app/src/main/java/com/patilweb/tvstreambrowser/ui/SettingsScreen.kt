package com.patilweb.tvstreambrowser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.patilweb.tvstreambrowser.BuildConfig
import com.patilweb.tvstreambrowser.browser.BrowserDialog
import com.patilweb.tvstreambrowser.browser.BrowserViewModel
import com.patilweb.tvstreambrowser.browser.SearchEngine
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.browser.WebCapabilities
import com.patilweb.tvstreambrowser.ui.components.AutoFocus
import com.patilweb.tvstreambrowser.ui.components.ListRow
import com.patilweb.tvstreambrowser.ui.components.SectionHeader
import com.patilweb.tvstreambrowser.ui.components.SidePanel

private fun onOff(value: Boolean) = if (value) "On" else "Off"

@Composable
fun SettingsScreen(vm: BrowserViewModel, onDismiss: () -> Unit) {
    val settings by vm.settings.collectAsState()
    val activeTab by vm.activeTab.collectAsState()
    val context = LocalContext.current
    val webViewVersion = remember { WebCapabilities.webViewVersion(context) }
    val widevine = remember { WebCapabilities.widevineStatus() }
    val pipSupported = remember { WebCapabilities.pictureInPicture(context) }
    val first = remember { FocusRequester() }
    AutoFocus(first)

    SidePanel(title = "Settings", onClose = onDismiss, width = 680.dp) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { SectionHeader("General") }
            item {
                ListRow(
                    title = "Search engine",
                    value = settings.searchEngine.label,
                    modifier = Modifier.focusRequester(first),
                    onClick = {
                        val values = SearchEngine.entries
                        vm.updateSettings { setSearchEngine(values[(settings.searchEngine.ordinal + 1) % values.size]) }
                    },
                )
            }
            item {
                val currentUrl = activeTab?.takeUnless { it.showingHome }?.url?.takeIf { UrlUtils.isWebUrl(it) }
                ListRow(
                    title = "Home page for new tabs",
                    value = if (settings.homePage == UrlUtils.HOME_URL) "Start page" else UrlUtils.displayUrl(settings.homePage).take(28),
                    subtitle = if (settings.homePage == UrlUtils.HOME_URL && currentUrl != null) {
                        "Select to use the current page instead"
                    } else {
                        "Select to use the start page"
                    },
                    onClick = {
                        val next = if (settings.homePage == UrlUtils.HOME_URL && currentUrl != null) currentUrl else UrlUtils.HOME_URL
                        vm.updateSettings { setHomePage(next) }
                    },
                )
            }
            item {
                ListRow(
                    title = "Restore tabs on launch",
                    value = onOff(settings.restoreTabs),
                    onClick = { vm.updateSettings { setRestoreTabs(!settings.restoreTabs) } },
                )
            }
            item {
                ListRow(
                    title = "Theme",
                    value = if (settings.darkTheme) "Dark" else "Light",
                    onClick = { vm.updateSettings { setDarkTheme(!settings.darkTheme) } },
                )
            }

            item { SectionHeader("Browsing") }
            item {
                ListRow(
                    title = "Default site mode",
                    subtitle = "Site settings override this. Reload pages to apply.",
                    value = settings.defaultUserAgent.label,
                    onClick = { vm.cycleUserAgentDefault() },
                )
            }
            item {
                ListRow(
                    title = "Autoplay media",
                    subtitle = "Lets videos start without a click, when the site allows",
                    value = onOff(settings.autoplay),
                    onClick = { vm.updateSettings { setAutoplay(!settings.autoplay) } },
                )
            }
            item {
                ListRow(
                    title = "Third-party cookies",
                    subtitle = "Many embedded players and sign-in pages need these",
                    value = onOff(settings.thirdPartyCookies),
                    onClick = { vm.updateSettings { setThirdPartyCookies(!settings.thirdPartyCookies) } },
                )
            }
            item {
                ListRow(
                    title = "YouTube TV interface",
                    subtitle = "Open YouTube links in the remote-friendly TV layout (youtube.com/tv)",
                    value = onOff(settings.youTubeTv),
                    onClick = { vm.updateSettings { setYouTubeTv(!settings.youTubeTv) } },
                )
            }
            item {
                ListRow(
                    title = "Enhanced D-pad navigation",
                    subtitle = "Arrow keys move between links and buttons on pages",
                    value = onOff(settings.enhancedDpad),
                    onClick = { vm.updateSettings { setEnhancedDpad(!settings.enhancedDpad) } },
                )
            }

            item { SectionHeader("Remote") }
            item {
                ListRow(
                    title = "Pointer speed",
                    value = "${settings.cursorSpeed} / 5",
                    onClick = { vm.updateSettings { setCursorSpeed(settings.cursorSpeed % 5 + 1) } },
                )
            }
            item {
                ListRow(
                    title = "Start in pointer mode",
                    value = onOff(settings.cursorOnStart),
                    onClick = { vm.updateSettings { setCursorOnStart(!settings.cursorOnStart) } },
                )
            }
            item {
                ListRow(
                    title = "Picture-in-picture when pressing Home",
                    value = if (pipSupported) onOff(settings.pipEnabled) else "Not supported on this TV",
                    onClick = { if (pipSupported) vm.updateSettings { setPipEnabled(!settings.pipEnabled) } },
                )
            }
            item {
                ListRow(
                    title = "Remote shortcuts",
                    subtitle = "Menu / X: browser controls · Red / Y: pointer on/off · Back: previous page · " +
                        "Play/Pause, FF, Rewind: page video · In pointer mode hold OK to long-press",
                    onClick = {},
                )
            }

            item { SectionHeader("Security & Ad Blocker") }
            item {
                val blockedCount by vm.adBlock.blockedCount.collectAsState()
                ListRow(
                    title = "Ad & tracker blocker",
                    subtitle = "Blocks known ad and tracking domains · $blockedCount blocked this session",
                    value = onOff(settings.adBlockEnabled),
                    onClick = { vm.updateSettings { setAdBlockEnabled(!settings.adBlockEnabled) } },
                )
            }
            item {
                ListRow(
                    title = "Malware & phishing shield",
                    subtitle = "Blocks known malicious and phishing domains",
                    value = onOff(settings.malwareProtectionEnabled),
                    onClick = { vm.updateSettings { setMalwareProtectionEnabled(!settings.malwareProtectionEnabled) } },
                )
            }
            item {
                ListRow(
                    title = "Anti-tracking URL cleaner",
                    subtitle = "Removes tracking parameters (utm_*, fbclid, gclid) from links",
                    value = onOff(settings.antiTrackingEnabled),
                    onClick = { vm.updateSettings { setAntiTrackingEnabled(!settings.antiTrackingEnabled) } },
                )
            }

            item { SectionHeader("Privacy") }
            item {
                ListRow(
                    title = "Clear all browsing data",
                    subtitle = "Cookies, site storage, cache and history. Signs you out of websites.",
                    onClick = { vm.showDialog(BrowserDialog.ConfirmClearAll) },
                )
            }

            item { SectionHeader("About & compatibility") }
            item { ListRow(title = "App version", value = BuildConfig.VERSION_NAME, onClick = {}) }
            item { ListRow(title = "Web engine", subtitle = webViewVersion, onClick = {}) }
            item { ListRow(title = "Widevine DRM", value = widevine, onClick = {}) }
            item {
                ListRow(
                    title = "Private tabs",
                    value = if (WebCapabilities.multiProfile) "Supported" else "Not supported",
                    onClick = {},
                )
            }
            item {
                ListRow(
                    title = "About the engine",
                    subtitle = "This browser uses Android System WebView, which is based on Chromium but is not full Chrome. " +
                        "Some sites, codecs or DRM-protected services may not play here; use \"Open in another browser\" " +
                        "from Site settings when that happens.",
                    onClick = {},
                )
            }
        }
    }
}
