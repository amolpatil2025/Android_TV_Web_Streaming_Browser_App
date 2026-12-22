package com.patilweb.tvstreambrowser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.data.BookmarkEntity
import com.patilweb.tvstreambrowser.ui.components.AutoFocus
import com.patilweb.tvstreambrowser.ui.components.FocusButton
import com.patilweb.tvstreambrowser.ui.components.ListRow
import com.patilweb.tvstreambrowser.ui.components.SidePanel

@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkEntity>,
    currentUrl: String?,
    currentTitle: String,
    onOpen: (String) -> Unit,
    onToggleCurrent: (url: String, title: String) -> Unit,
    onEdit: (BookmarkEntity?) -> Unit,
    onDelete: (BookmarkEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    AutoFocus(first)
    val currentSaved = currentUrl != null && bookmarks.any { it.url == currentUrl }
    SidePanel(title = "Favorites", onClose = onDismiss, width = 640.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (currentUrl != null) {
                FocusButton(
                    text = if (currentSaved) "Remove this page" else "Add this page",
                    icon = if (currentSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    onClick = { onToggleCurrent(currentUrl, currentTitle) },
                    modifier = Modifier.focusRequester(first),
                )
            }
            FocusButton(
                text = "New shortcut",
                icon = Icons.Default.Add,
                onClick = { onEdit(null) },
                modifier = if (currentUrl == null) Modifier.focusRequester(first) else Modifier,
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(bookmarks, key = { it.id }) { bookmark ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListRow(
                        title = bookmark.title,
                        subtitle = UrlUtils.displayUrl(bookmark.url),
                        onClick = { onOpen(bookmark.url) },
                        onLongClick = { onEdit(bookmark) },
                        modifier = Modifier.weight(1f),
                    )
                    FocusButton(text = null, icon = Icons.Default.Edit, contentDescription = "Edit ${bookmark.title}", onClick = { onEdit(bookmark) })
                    FocusButton(text = null, icon = Icons.Default.Delete, contentDescription = "Delete ${bookmark.title}", onClick = { onDelete(bookmark) })
                }
            }
        }
    }
}
