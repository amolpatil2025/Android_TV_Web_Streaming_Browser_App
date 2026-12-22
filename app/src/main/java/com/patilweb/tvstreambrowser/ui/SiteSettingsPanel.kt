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
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.patilweb.tvstreambrowser.browser.BrowserViewModel
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.data.PopupPolicy
import com.patilweb.tvstreambrowser.data.UserAgentMode
import com.patilweb.tvstreambrowser.ui.components.AutoFocus
import com.patilweb.tvstreambrowser.ui.components.ListRow
import com.patilweb.tvstreambrowser.ui.components.SectionHeader
import com.patilweb.tvstreambrowser.ui.components.SidePanel

private val zoomSteps = listOf(50, 67, 75, 90, 100, 110, 125, 150, 175, 200)

@Composable
fun SiteSettingsPanel(
    url: String,
    certificateError: Boolean,
    vm: BrowserViewModel,
    onReload: () -> Unit,
    onClearSiteData: () -> Unit,
    onOpenElsewhere: () -> Unit,
    onDismiss: () -> Unit,
) {
    val stored by vm.siteSettingsMap.collectAsState()
    val host = UrlUtils.siteKey(url).orEmpty()
    val site = stored[host] ?: vm.siteSettingsFor(url)
    val first = remember { FocusRequester() }
    AutoFocus(first)

    fun zoom(delta: Int) {
        val index = zoomSteps.indexOfFirst { it >= site.zoomPercent }.takeIf { it >= 0 } ?: zoomSteps.lastIndex
        val next = zoomSteps[(index + delta).coerceIn(0, zoomSteps.lastIndex)]
        vm.saveSiteSettings(site.copy(zoomPercent = next))
    }

    SidePanel(title = "Site settings", onClose = onDismiss, width = 640.dp) {
        Text(
            host + when {
                certificateError -> "  ·  certificate error, page blocked"
                UrlUtils.isSecure(url) -> "  ·  secure connection"
                else -> "  ·  not secure (http)"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { SectionHeader("Preferences for this site") }
            item {
                ListRow(
                    title = "Site mode",
                    subtitle = "Desktop mode shows the full desktop site. Reload to apply.",
                    value = site.userAgentMode.label,
                    modifier = Modifier.focusRequester(first),
                    onClick = {
                        val values = UserAgentMode.entries
                        vm.saveSiteSettings(site.copy(userAgentMode = values[(site.userAgentMode.ordinal + 1) % values.size]))
                    },
                )
            }
            item { ListRow(title = "Zoom in", value = "${site.zoomPercent}%", onClick = { zoom(+1) }) }
            item { ListRow(title = "Zoom out", value = "${site.zoomPercent}%", subtitle = "Zoom applies on reload", onClick = { zoom(-1) }) }
            item {
                ListRow(
                    title = "Pop-ups and new windows",
                    subtitle = "Some sign-in flows open a pop-up",
                    value = site.popupPolicy.label,
                    onClick = {
                        val values = PopupPolicy.entries
                        vm.saveSiteSettings(site.copy(popupPolicy = values[(site.popupPolicy.ordinal + 1) % values.size]))
                    },
                )
            }
            item {
                ListRow(
                    title = "Autoplay",
                    value = if (site.autoplay) "Allowed" else "Needs a click",
                    onClick = { vm.saveSiteSettings(site.copy(autoplay = !site.autoplay)) },
                )
            }
            item {
                ListRow(
                    title = "Start in pointer mode on this site",
                    value = if (site.cursorByDefault) "On" else "Off",
                    onClick = { vm.saveSiteSettings(site.copy(cursorByDefault = !site.cursorByDefault)) },
                )
            }

            item { SectionHeader("Actions") }
            item { ListRow(title = "Reload page to apply changes", onClick = onReload) }
            item {
                ListRow(
                    title = "Open in another browser",
                    subtitle = "Use this if the site's player or DRM doesn't work in this browser",
                    onClick = onOpenElsewhere,
                )
            }
            item {
                ListRow(
                    title = "Clear data for this site",
                    subtitle = "Removes this site's cookies and storage (signs you out of it)",
                    onClick = onClearSiteData,
                )
            }
            if (stored.containsKey(host)) {
                item { ListRow(title = "Reset site preferences", onClick = { vm.resetSiteSettings(url) }) }
            }
        }
    }
}
