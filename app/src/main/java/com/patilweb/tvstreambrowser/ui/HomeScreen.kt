package com.patilweb.tvstreambrowser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.patilweb.tvstreambrowser.browser.Overlay
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.data.BookmarkEntity
import com.patilweb.tvstreambrowser.data.HistoryEntity
import com.patilweb.tvstreambrowser.ui.components.FocusButton
import com.patilweb.tvstreambrowser.ui.components.OverscanHorizontal
import androidx.compose.foundation.BorderStroke
import androidx.tv.material3.Border

@Composable
fun HomeScreen(
    bookmarks: List<BookmarkEntity>,
    recent: List<HistoryEntity>,
    isPrivate: Boolean,
    hasTabs: Boolean,
    onOpen: (String) -> Unit,
    onOpenAddress: () -> Unit,
    onEditShortcut: (BookmarkEntity) -> Unit,
    onAddShortcut: () -> Unit,
    onShowOverlay: (Overlay) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = OverscanHorizontal, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column {
                Text(
                    if (isPrivate) "Private tab" else "What do you want to watch?",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (isPrivate) {
                        "Pages in this tab use a separate profile. Its cookies and history are deleted when you close the last private tab."
                    } else {
                        "Sign-ins and site preferences are kept between launches. Press Menu for browser controls, Red / Y for the pointer."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                FocusButton(
                    text = "Search or type a web address",
                    icon = Icons.Default.Search,
                    onClick = onOpenAddress,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }

        item {
            Column {
                Text("Favorites", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Hold OK on a shortcut to edit or remove it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp),
                ) {
                    items(bookmarks, key = { it.id }) { bookmark ->
                        ShortcutCard(
                            title = bookmark.title,
                            subtitle = UrlUtils.siteKey(bookmark.url).orEmpty(),
                            onClick = { onOpen(bookmark.url) },
                            onLongClick = { onEditShortcut(bookmark) },
                        )
                    }
                    item(key = "add") {
                        ShortcutCard(title = "Add shortcut", subtitle = "", icon = true, onClick = onAddShortcut)
                    }
                }
            }
        }

        if (recent.isNotEmpty() && !isPrivate) {
            item {
                Column {
                    Text("Recently visited", style = MaterialTheme.typography.titleMedium)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp),
                    ) {
                        items(recent.take(10), key = { it.id }) { entry ->
                            ShortcutCard(
                                title = entry.title,
                                subtitle = UrlUtils.displayUrl(entry.url),
                                onClick = { onOpen(entry.url) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FocusButton(text = "Favorites", icon = Icons.Default.Favorite, onClick = { onShowOverlay(Overlay.BOOKMARKS) })
                FocusButton(text = "History", icon = Icons.Default.DateRange, onClick = { onShowOverlay(Overlay.HISTORY) })
                FocusButton(
                    text = if (hasTabs) "Tabs" else "New tab",
                    icon = Icons.AutoMirrored.Filled.List,
                    onClick = { onShowOverlay(Overlay.TABS) },
                )
                FocusButton(text = "Settings", icon = Icons.Default.Settings, onClick = { onShowOverlay(Overlay.SETTINGS) })
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private val avatarColors = listOf(
    Color(0xFF53FC18), Color(0xFF9146FF), Color(0xFFFF4E45), Color(0xFF1AB7EA),
    Color(0xFFFFB300), Color(0xFF26A69A), Color(0xFFEC407A), Color(0xFF7E57C2),
)

@Composable
private fun ShortcutCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    icon: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.size(width = 170.dp, height = 116.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = scheme.surface,
            contentColor = scheme.onSurface,
            focusedContainerColor = scheme.surfaceVariant,
            focusedContentColor = scheme.onSurface,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, scheme.primary), shape = RoundedCornerShape(14.dp)),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (icon) scheme.primary else avatarColors[(title.hashCode() and 0x7fffffff) % avatarColors.size],
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (icon) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = scheme.onPrimary)
                } else {
                    Text(
                        title.trim().take(1).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(150.dp),
                )
            }
        }
    }
}
