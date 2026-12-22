package com.patilweb.tvstreambrowser

import android.app.PictureInPictureParams
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.patilweb.tvstreambrowser.browser.BrowserScreen
import com.patilweb.tvstreambrowser.browser.BrowserViewModel
import com.patilweb.tvstreambrowser.browser.FullscreenVideoController
import com.patilweb.tvstreambrowser.browser.Overlay
import com.patilweb.tvstreambrowser.browser.PageScripts.MediaCommand
import com.patilweb.tvstreambrowser.browser.PlaybackMonitor
import com.patilweb.tvstreambrowser.browser.RemoteCursorController
import com.patilweb.tvstreambrowser.browser.UiState
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.browser.WebCapabilities
import com.patilweb.tvstreambrowser.browser.WebViewController
import com.patilweb.tvstreambrowser.ui.theme.BrowserTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: BrowserViewModel by viewModels()
    private lateinit var cursor: RemoteCursorController
    private lateinit var fullscreen: FullscreenVideoController
    private lateinit var controller: WebViewController
    private lateinit var playback: PlaybackMonitor
    private var lastExitBackPress = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FullscreenVideoController.hideSystemBars(this)

        val root = FrameLayout(this)
        val composeView = ComposeView(this)
        val fullscreenContainer = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
        }
        root.addView(composeView, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        root.addView(fullscreenContainer, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        setContentView(root)

        cursor = RemoteCursorController(this)
        fullscreen = FullscreenVideoController(this, fullscreenContainer, cursor) { active ->
            vm.setFullscreen(active)
            if (!active) root.post { controller.focusWeb() }
        }
        controller = WebViewController(this, vm, cursor, fullscreen)
        playback = PlaybackMonitor(this, controller)

        composeView.setContent {
            val settings by vm.settings.collectAsState()
            BrowserTheme(darkTheme = settings.darkTheme) {
                BrowserScreen(
                    vm = vm,
                    controller = controller,
                    onCloseOverlay = ::closeOverlay,
                    onToggleCursor = ::toggleCursor,
                )
            }
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = handleBack()
            },
        )

        lifecycleScope.launch {
            vm.activeTab
                .map { tab -> tab?.let { Triple(it.id, it.showingHome, it.error == null) } }
                .distinctUntilChanged()
                .collect { controller.syncActive(vm.activeTab.value) }
        }
        lifecycleScope.launch {
            vm.ui.map { it.cursorMode }.distinctUntilChanged().collect { cursor.enabled = it }
        }
        lifecycleScope.launch {
            vm.settings.collect { settings ->
                cursor.speedLevel = settings.cursorSpeed
                controller.onSettingsChanged(settings)
            }
        }
        handleViewIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
    }

    private fun handleViewIntent(intent: Intent?) {
        val url = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        if (!UrlUtils.isWebUrl(url)) return
        lifecycleScope.launch {
            vm.ui.first { it.ready }
            val active = vm.activeTab.value
            if (active != null && active.showingHome) controller.load(active.id, url) else controller.newTab(url)
        }
    }

    // region keys

    // Lint resolves this override to androidx.core's @RestrictTo ComponentActivity copy; it is Activity's public API.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val ui = vm.ui.value
        if (ui.dialog == null) {
            val shortcut = shortcutFor(event)
            if (shortcut != null) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) shortcut()
                return true
            }
        }
        if (cursorApplies(ui) && cursor.handleKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun shortcutFor(event: KeyEvent): (() -> Unit)? {
        val code = event.keyCode
        if (event.isCtrlPressed && code == KeyEvent.KEYCODE_L) return { vm.showOverlay(Overlay.ADDRESS) }
        return when (code) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_START -> ::toggleControls
            KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_F2 -> ::toggleCursor
            KeyEvent.KEYCODE_F5, KeyEvent.KEYCODE_REFRESH -> controller::reload
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
            -> if (pageHandlesMediaKeys()) null else mediaShortcut(code)
            else -> null
        }
    }

    /** YouTube TV implements the remote's media keys itself, with on-screen feedback. */
    private fun pageHandlesMediaKeys(): Boolean {
        val tab = vm.activeTab.value ?: return false
        return !tab.showingHome && UrlUtils.isYouTubeTv(tab.url) && controller.webHasFocus()
    }

    private fun mediaShortcut(code: Int): (() -> Unit)? {
        return when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> media(MediaCommand.TOGGLE, code)
            KeyEvent.KEYCODE_MEDIA_PLAY -> media(MediaCommand.PLAY, code)
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> media(MediaCommand.PAUSE, code)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> media(MediaCommand.FORWARD, code)
            KeyEvent.KEYCODE_MEDIA_REWIND -> media(MediaCommand.REWIND, code)
            else -> null
        }
    }

    private fun media(command: MediaCommand, keyCode: Int): () -> Unit = { controller.mediaCommand(command, keyCode) }

    private fun cursorApplies(ui: UiState): Boolean {
        if (!ui.cursorMode || ui.overlay != Overlay.NONE || ui.dialog != null) return false
        if (fullscreen.isActive) return true
        val tab = vm.activeTab.value ?: return false
        return !tab.showingHome && tab.error == null && controller.webHasFocus()
    }

    private fun toggleControls() {
        val ui = vm.ui.value
        when {
            fullscreen.isActive -> fullscreen.exit()
            ui.overlay != Overlay.NONE -> closeOverlay()
            ui.toolbarFocused && controller.focusWeb() -> Unit
            else -> vm.requestToolbarFocus()
        }
    }

    private fun toggleCursor() {
        val enable = !vm.ui.value.cursorMode
        vm.setCursorMode(enable)
        vm.message(
            if (enable) "Pointer ON: arrows move, OK clicks, hold OK to long-press, push past an edge to scroll"
            else "Pointer OFF",
        )
        if (enable) controller.focusWeb()
    }

    private fun handleBack() {
        val ui = vm.ui.value
        val tab = vm.activeTab.value
        when {
            fullscreen.isActive -> fullscreen.exit()
            ui.overlay != Overlay.NONE -> closeOverlay()
            tab == null -> finish()
            !tab.showingHome && controller.canGoBack(tab.id) -> controller.goBack()
            !tab.showingHome && tab.openerId != null && vm.tab(tab.openerId) != null -> controller.closeTab(tab.id)
            !tab.showingHome -> controller.showHome()
            !ui.toolbarFocused -> vm.requestToolbarFocus()
            else -> {
                val now = SystemClock.uptimeMillis()
                if (now - lastExitBackPress < 2_500) {
                    finish()
                } else {
                    lastExitBackPress = now
                    vm.message("Press Back again to exit")
                }
            }
        }
    }

    private fun closeOverlay() {
        vm.closeOverlay()
        window.decorView.post {
            val tab = vm.activeTab.value
            val webVisible = tab != null && !tab.showingHome && tab.error == null
            if (!(webVisible && controller.focusWeb())) vm.requestToolbarFocus()
        }
    }

    // endregion

    // region lifecycle

    override fun onStart() {
        super.onStart()
        controller.onStart()
        playback.start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || currentFocus != null || fullscreen.isActive) return
        // After launch/resume nothing may hold focus; give it to the page (or the toolbar) so the remote works.
        window.decorView.post {
            if (currentFocus != null || vm.ui.value.overlay != Overlay.NONE) return@post
            val tab = vm.activeTab.value
            val webVisible = tab != null && !tab.showingHome && tab.error == null
            if (!(webVisible && controller.focusWeb())) vm.requestToolbarFocus()
        }
    }

    override fun onPause() {
        super.onPause()
        controller.flushCookies()
    }

    override fun onStop() {
        super.onStop()
        val inPip = isInPictureInPictureMode
        controller.onStop(inPip)
        if (!inPip) playback.stop()
        vm.persistTabsNow()
    }

    override fun onDestroy() {
        playback.stop()
        controller.destroy()
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) controller.trimMemory()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!vm.settings.value.pipEnabled || !playback.isPlaying || !WebCapabilities.pictureInPicture(this)) return
        runCatching {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        vm.setPip(isInPictureInPictureMode)
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            // PiP window was dismissed: stop playback like a normal background transition.
            controller.onStop(inPictureInPicture = false)
            playback.stop()
        }
    }

    // endregion
}
