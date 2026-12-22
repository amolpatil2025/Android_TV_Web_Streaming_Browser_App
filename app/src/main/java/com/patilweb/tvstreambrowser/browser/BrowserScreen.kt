package com.patilweb.tvstreambrowser.browser

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.patilweb.tvstreambrowser.ui.AddressEntry
import com.patilweb.tvstreambrowser.ui.BookmarksScreen
import com.patilweb.tvstreambrowser.ui.BrowserDialogs
import com.patilweb.tvstreambrowser.ui.HistoryScreen
import com.patilweb.tvstreambrowser.ui.HomeScreen
import com.patilweb.tvstreambrowser.ui.SettingsScreen
import com.patilweb.tvstreambrowser.ui.SiteSettingsPanel
import com.patilweb.tvstreambrowser.ui.TabSwitcher
import com.patilweb.tvstreambrowser.ui.components.AutoFocus
import com.patilweb.tvstreambrowser.ui.components.FocusButton
import com.patilweb.tvstreambrowser.ui.components.OverscanHorizontal
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
fun BrowserScreen(
    vm: BrowserViewModel,
    controller: WebViewController,
    onCloseOverlay: () -> Unit,
    onToggleCursor: () -> Unit,
) {
    val ui by vm.ui.collectAsState()
    val tab by vm.activeTab.collectAsState()
    val tabs by vm.tabs.collectAsState()
    val bookmarks by vm.bookmarks.collectAsState()
    val recent by vm.recentHistory.collectAsState()
    val bookmarked by vm.isActiveBookmarked.collectAsState()

    val current = tab
    val webVisible = current != null && !current.showingHome && current.error == null
    val immersive = webVisible && ui.overlay == Overlay.NONE && UrlUtils.isYouTubeTv(current?.url)

    Surface(
        modifier = Modifier.fillMaxSize(),
        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!ui.inPip && ui.ready && (!immersive || ui.toolbarFocused || ui.toolbarRevealed)) {
                BrowserToolbar(
                    vm = vm,
                    controller = controller,
                    tab = current,
                    ui = ui,
                    webVisible = webVisible,
                    bookmarked = bookmarked,
                    tabCount = tabs.size,
                    onToggleCursor = onToggleCursor,
                )
                val progress = current?.takeIf { it.isLoading && !it.showingHome }?.progress
                Box(Modifier.fillMaxWidth().height(3.dp)) {
                    if (progress != null) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress.coerceIn(5, 100) / 100f)
                                .height(3.dp)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { _ -> controller.host.also { (it.parent as? ViewGroup)?.removeView(it) } },
                    modifier = Modifier.fillMaxSize(),
                    update = { it.visibility = if (webVisible) View.VISIBLE else View.INVISIBLE },
                )
                if (ui.ready && current != null && current.showingHome && !ui.inPip) {
                    HomeScreen(
                        bookmarks = bookmarks,
                        recent = recent,
                        isPrivate = current.isPrivate,
                        hasTabs = tabs.size > 1,
                        onOpen = { url -> controller.load(current.id, url) },
                        onOpenAddress = { vm.showOverlay(Overlay.ADDRESS) },
                        onEditShortcut = { vm.showDialog(BrowserDialog.EditShortcut(it)) },
                        onAddShortcut = { vm.showDialog(BrowserDialog.EditShortcut(null)) },
                        onShowOverlay = vm::showOverlay,
                    )
                }
                val error = current?.error
                if (error != null && !ui.inPip) {
                    ErrorPanel(
                        error = error,
                        onRetry = controller::reload,
                        onOpenElsewhere = { controller.openInOtherBrowser(error.url) },
                        onHome = controller::showHome,
                    )
                }
            }
        }

        if (!ui.inPip) {
            when (ui.overlay) {
                Overlay.NONE -> Unit
                Overlay.ADDRESS -> AddressEntry(
                    initialUrl = current?.takeUnless { it.showingHome }?.url.orEmpty(),
                    bookmarks = bookmarks,
                    history = recent,
                    searchEngineLabel = vm.settings.value.searchEngine.label,
                    onSubmit = { input ->
                        controller.navigate(input)
                        onCloseOverlay()
                    },
                    onDismiss = onCloseOverlay,
                )

                Overlay.TABS -> TabSwitcher(
                    tabs = tabs,
                    activeId = current?.id,
                    privateSupported = WebCapabilities.multiProfile,
                    onSelect = {
                        controller.selectTab(it)
                        onCloseOverlay()
                    },
                    onCloseTab = controller::closeTab,
                    onNewTab = { private ->
                        controller.newTab(private = private)
                        onCloseOverlay()
                    },
                    onCloseAll = {
                        controller.closeAllTabs()
                        onCloseOverlay()
                    },
                    onDismiss = onCloseOverlay,
                )

                Overlay.BOOKMARKS -> BookmarksScreen(
                    bookmarks = bookmarks,
                    currentUrl = current?.takeIf { webVisible }?.url,
                    currentTitle = current?.title.orEmpty(),
                    onOpen = { url ->
                        controller.navigate(url)
                        onCloseOverlay()
                    },
                    onToggleCurrent = { url, title -> vm.toggleBookmark(url, title) },
                    onEdit = { vm.showDialog(BrowserDialog.EditShortcut(it)) },
                    onDelete = { vm.deleteBookmark(it.id) },
                    onDismiss = onCloseOverlay,
                )

                Overlay.HISTORY -> HistoryScreen(
                    vm = vm,
                    onOpen = { url ->
                        controller.navigate(url)
                        onCloseOverlay()
                    },
                    onDismiss = onCloseOverlay,
                )

                Overlay.SETTINGS -> SettingsScreen(vm = vm, onDismiss = onCloseOverlay)

                Overlay.SITE_SETTINGS -> {
                    val url = current?.url
                    if (url != null && UrlUtils.isWebUrl(url)) {
                        SiteSettingsPanel(
                            url = url,
                            certificateError = current?.error?.kind == PageError.Kind.SSL,
                            vm = vm,
                            onReload = {
                                controller.reload()
                                onCloseOverlay()
                            },
                            onClearSiteData = { vm.showDialog(BrowserDialog.ConfirmClearSite(url)) },
                            onOpenElsewhere = { controller.openInOtherBrowser(url) },
                            onDismiss = onCloseOverlay,
                        )
                    } else {
                        LaunchedEffect(Unit) { onCloseOverlay() }
                    }
                }
            }

            ui.dialog?.let { dialog -> BrowserDialogs(dialog = dialog, vm = vm, controller = controller) }
            MessageHost(vm)
        }
    }
}

@Composable
private fun BrowserToolbar(
    vm: BrowserViewModel,
    controller: WebViewController,
    tab: TabState?,
    ui: UiState,
    webVisible: Boolean,
    bookmarked: Boolean,
    tabCount: Int,
    onToggleCursor: () -> Unit,
) {
    val addressRequester = remember { FocusRequester() }
    LaunchedEffect(ui.toolbarFocusRequest) {
        if (ui.toolbarFocusRequest > 0) runCatching { addressRequester.requestFocus() }
    }
    if (tab?.showingHome == true && ui.overlay == Overlay.NONE && ui.dialog == null) {
        AutoFocus(addressRequester, key = tab.id)
    }
    val iconPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = OverscanHorizontal, vertical = 10.dp)
            .onFocusChanged { vm.setToolbarFocused(it.hasFocus) }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && webVisible) {
                    controller.focusWeb()
                } else {
                    false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val onPage = tab != null && !tab.showingHome
        FocusButton(
            text = null,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            enabled = onPage && tab?.canGoBack == true,
            contentPadding = iconPadding,
            onClick = controller::goBack,
        )
        FocusButton(
            text = null,
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = "Forward",
            enabled = onPage && tab?.canGoForward == true,
            contentPadding = iconPadding,
            onClick = controller::goForward,
        )
        if (tab?.isLoading == true && onPage) {
            FocusButton(text = null, icon = Icons.Default.Close, contentDescription = "Stop", contentPadding = iconPadding, onClick = controller::stop)
        } else {
            FocusButton(
                text = null,
                icon = Icons.Default.Refresh,
                contentDescription = "Reload",
                enabled = onPage,
                contentPadding = iconPadding,
                onClick = controller::reload,
            )
        }
        FocusButton(text = null, icon = Icons.Default.Home, contentDescription = "Start page", contentPadding = iconPadding, onClick = controller::showHome)
        AddressBar(
            tab = tab,
            modifier = Modifier
                .weight(1f)
                .focusRequester(addressRequester),
            onClick = { vm.showOverlay(Overlay.ADDRESS) },
        )
        FocusButton(
            text = null,
            icon = if (bookmarked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            contentDescription = if (bookmarked) "Remove from favorites" else "Add to favorites",
            enabled = webVisible,
            contentPadding = iconPadding,
            onClick = { tab?.let { vm.toggleBookmark(it.url, it.title) } },
            onLongClick = { vm.showOverlay(Overlay.BOOKMARKS) },
        )
        FocusButton(
            text = tabCount.toString(),
            icon = Icons.AutoMirrored.Filled.List,
            contentDescription = "Tabs ($tabCount open)",
            contentPadding = iconPadding,
            onClick = { vm.showOverlay(Overlay.TABS) },
        )
        FocusButton(
            text = if (ui.cursorMode) "Pointer on" else "Pointer",
            selected = ui.cursorMode,
            contentPadding = iconPadding,
            onClick = onToggleCursor,
        )
        FocusButton(
            text = null,
            icon = Icons.Default.Info,
            contentDescription = "Site settings",
            enabled = webVisible || tab?.error != null,
            contentPadding = iconPadding,
            onClick = { vm.showOverlay(Overlay.SITE_SETTINGS) },
        )
        FocusButton(
            text = null,
            icon = Icons.Default.Settings,
            contentDescription = "Settings",
            contentPadding = iconPadding,
            onClick = { vm.showOverlay(Overlay.SETTINGS) },
        )
    }
}

@Composable
private fun AddressBar(tab: TabState?, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val url = tab?.takeUnless { it.showingHome }?.url.orEmpty()
    val icon = when {
        url.isEmpty() -> Icons.Default.Search
        UrlUtils.isSecure(url) && tab?.error?.kind != PageError.Kind.SSL -> Icons.Default.Lock
        else -> Icons.Default.Warning
    }
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = scheme.surfaceVariant,
            contentColor = scheme.onSurface,
            focusedContainerColor = scheme.surfaceVariant,
            focusedContentColor = scheme.onSurface,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, scheme.primary), shape = RoundedCornerShape(22.dp)),
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = when (icon) {
                    Icons.Default.Lock -> "Secure connection"
                    Icons.Default.Warning -> "Not secure"
                    else -> null
                },
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(10.dp))
            if (tab?.isPrivate == true) {
                Text(
                    "Private",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            Text(
                text = if (url.isEmpty()) "Search or type a web address" else UrlUtils.displayUrl(url),
                style = MaterialTheme.typography.bodyLarge,
                color = if (url.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ErrorPanel(error: PageError, onRetry: () -> Unit, onOpenElsewhere: () -> Unit, onHome: () -> Unit) {
    val retry = remember { FocusRequester() }
    AutoFocus(retry, key = error)
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 640.dp).padding(24.dp),
        ) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text(error.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(error.description, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                UrlUtils.displayUrl(error.url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FocusButton(
                    text = if (error.kind == PageError.Kind.SSL) "Try again" else "Reload",
                    icon = Icons.Default.Refresh,
                    onClick = onRetry,
                    modifier = Modifier.focusRequester(retry),
                )
                if (error.kind != PageError.Kind.SSL) {
                    FocusButton(text = "Open in another browser", onClick = onOpenElsewhere)
                }
                FocusButton(text = "Start page", icon = Icons.Default.Home, onClick = onHome)
            }
        }
    }
}

@Composable
private fun MessageHost(vm: BrowserViewModel) {
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm) {
        vm.messages.collectLatest {
            message = it
            delay(3_500)
            message = null
        }
    }
    val text = message ?: return
    Box(
        Modifier
            .fillMaxSize()
            .padding(bottom = 36.dp, start = OverscanHorizontal, end = OverscanHorizontal),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            colors = SurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }
}
