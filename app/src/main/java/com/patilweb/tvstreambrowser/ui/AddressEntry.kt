package com.patilweb.tvstreambrowser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.data.BookmarkEntity
import com.patilweb.tvstreambrowser.data.HistoryEntity
import com.patilweb.tvstreambrowser.ui.components.FocusButton
import com.patilweb.tvstreambrowser.ui.components.ListRow
import com.patilweb.tvstreambrowser.ui.components.OverscanHorizontal
import com.patilweb.tvstreambrowser.ui.components.TvTextField
import kotlinx.coroutines.delay

private data class Suggestion(val title: String, val url: String, val fromFavorites: Boolean)

/** Remote-friendly address/search entry with suggestions from favorites and history. */
@Composable
fun AddressEntry(
    initialUrl: String,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    searchEngineLabel: String,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initialUrl, TextRange(0, initialUrl.length))) }
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        delay(60)
        runCatching { fieldFocus.requestFocus() }
        keyboard?.show()
    }

    val query = value.text.trim()
    val suggestions = remember(query, bookmarks, history) {
        val all = bookmarks.map { Suggestion(it.title, it.url, true) } + history.map { Suggestion(it.title, it.url, false) }
        if (query.isEmpty() || query == initialUrl) {
            all.distinctBy { it.url }.take(6)
        } else {
            all.filter { it.url.contains(query, ignoreCase = true) || it.title.contains(query, ignoreCase = true) }
                .distinctBy { it.url }
                .take(7)
        }
    }

    fun submit() {
        if (value.text.isNotBlank()) onSubmit(value.text)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = OverscanHorizontal + 40.dp, vertical = 24.dp),
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "Type a web address, or search with $searchEngineLabel",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvTextField(
                        value = value,
                        onValueChange = { value = it },
                        placeholder = "e.g. kick.com",
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        onSubmit = ::submit,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(fieldFocus)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyUp &&
                                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                                ) {
                                    keyboard?.show()
                                    false
                                } else {
                                    false
                                }
                            },
                    )
                    FocusButton(text = "Go", icon = Icons.AutoMirrored.Filled.ArrowForward, onClick = ::submit)
                    FocusButton(text = "Cancel", onClick = onDismiss)
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    if (query.isNotEmpty() && query != initialUrl && !UrlUtils.looksLikeHost(query) && !UrlUtils.isWebUrl(query)) {
                        item {
                            ListRow(
                                title = "Search \"$query\"",
                                subtitle = searchEngineLabel,
                                leading = Icons.Default.Search,
                                onClick = { onSubmit(query) },
                            )
                        }
                    }
                    items(suggestions, key = { it.url }) { s ->
                        ListRow(
                            title = s.title.ifBlank { s.url },
                            subtitle = UrlUtils.displayUrl(s.url),
                            leading = if (s.fromFavorites) Icons.Default.Favorite else Icons.Default.DateRange,
                            onClick = { onSubmit(s.url) },
                        )
                    }
                }
            }
        }
    }
}
