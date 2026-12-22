package com.patilweb.tvstreambrowser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.patilweb.tvstreambrowser.browser.TabState
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.browser.WebViewController
import com.patilweb.tvstreambrowser.ui.components.AutoFocus
import com.patilweb.tvstreambrowser.ui.components.FocusButton
import com.patilweb.tvstreambrowser.ui.components.ListRow
import com.patilweb.tvstreambrowser.ui.components.SidePanel

@Composable
fun TabSwitcher(
    tabs: List<TabState>,
    activeId: String?,
    privateSupported: Boolean,
    onSelect: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (private: Boolean) -> Unit,
    onCloseAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activeFocus = remember { FocusRequester() }
    AutoFocus(activeFocus)
    SidePanel(title = "Tabs (${tabs.size}/${WebViewController.MAX_TABS})", onClose = onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FocusButton(text = "New tab", icon = Icons.Default.Add, onClick = { onNewTab(false) })
            if (privateSupported) {
                FocusButton(text = "New private tab", icon = Icons.Default.Lock, onClick = { onNewTab(true) })
            }
            FocusButton(text = "Close all", onClick = onCloseAll)
        }
        if (!privateSupported) {
            Text(
                "Private tabs need Android System WebView with multi-profile support.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(tabs, key = { it.id }) { tab ->
                val isActive = tab.id == activeId
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListRow(
                        title = (if (isActive) "▶ " else "") + tab.title.ifBlank { "Untitled" },
                        subtitle = if (tab.showingHome) "Start page" else UrlUtils.displayUrl(tab.url),
                        leading = when {
                            tab.isPrivate -> Icons.Default.Lock
                            tab.showingHome -> Icons.Default.Home
                            else -> null
                        },
                        highlighted = isActive,
                        onClick = { onSelect(tab.id) },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (isActive) Modifier.focusRequester(activeFocus) else Modifier),
                    )
                    FocusButton(
                        text = null,
                        icon = Icons.Default.Close,
                        contentDescription = "Close tab ${tab.title}",
                        onClick = { onCloseTab(tab.id) },
                    )
                }
            }
        }
    }
}
