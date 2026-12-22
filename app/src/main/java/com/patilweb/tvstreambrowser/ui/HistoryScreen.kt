package com.patilweb.tvstreambrowser.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.patilweb.tvstreambrowser.browser.BrowserViewModel
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.ui.components.AutoFocus
import com.patilweb.tvstreambrowser.ui.components.FocusButton
import com.patilweb.tvstreambrowser.ui.components.ListRow
import com.patilweb.tvstreambrowser.ui.components.SidePanel
import com.patilweb.tvstreambrowser.ui.components.TvTextField

@Composable
fun HistoryScreen(vm: BrowserViewModel, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    val results by vm.historyResults.collectAsState()
    val currentQuery by vm.historyQuery.collectAsState()
    var query by remember { mutableStateOf(TextFieldValue(currentQuery)) }
    var confirmClear by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    AutoFocus(first)

    SidePanel(title = "History", onClose = onDismiss, width = 680.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvTextField(
                value = query,
                onValueChange = {
                    query = it
                    vm.historyQuery.value = it.text
                },
                placeholder = "Search history",
                modifier = Modifier.weight(1f),
            )
            FocusButton(
                text = if (confirmClear) "Press again to clear" else "Clear history",
                icon = Icons.Default.Delete,
                modifier = Modifier.focusRequester(first),
                onClick = {
                    if (confirmClear) {
                        vm.clearHistory()
                        confirmClear = false
                    } else {
                        confirmClear = true
                    }
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        if (results.isEmpty()) {
            Text(
                if (currentQuery.isBlank()) "No history yet." else "No matches.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(results, key = { it.id }) { entry ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListRow(
                        title = entry.title.ifBlank { entry.url },
                        subtitle = UrlUtils.displayUrl(entry.url) + "  ·  " +
                            DateUtils.getRelativeTimeSpanString(entry.visitedAt),
                        onClick = { onOpen(entry.url) },
                        modifier = Modifier.weight(1f),
                    )
                    FocusButton(
                        text = null,
                        icon = Icons.Default.Close,
                        contentDescription = "Remove from history",
                        onClick = { vm.deleteHistory(entry.id) },
                    )
                }
            }
        }
    }
}