package com.patilweb.tvstreambrowser.browser

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Hosts the view WebView hands us in [WebChromeClient.onShowCustomView] (HTML5 element fullscreen) in a
 * dedicated full-window container above the browser UI.
 */
class FullscreenVideoController(
    private val activity: Activity,
    private val container: FrameLayout,
    private val cursor: RemoteCursorController,
    private val onChanged: (Boolean) -> Unit,
) {
    private var customView: View? = null
    private var callback: WebChromeClient.CustomViewCallback? = null

    val isActive: Boolean get() = customView != null

    fun show(view: View, cb: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            cb.onCustomViewHidden()
            return
        }
        customView = view
        callback = cb
        (view.parent as? ViewGroup)?.removeView(view)
        container.addView(view, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        container.visibility = View.VISIBLE
        cursor.attachTo(container) { customView }
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.requestFocus()
        hideSystemBars(activity)
        onChanged(true)
    }

    /** Called from WebChromeClient.onHideCustomView, or internally after [exit]. */
    fun hide() {
        val view = customView ?: return
        customView = null
        callback = null
        container.removeView(view)
        container.visibility = View.GONE
        cursor.detachFrom(container)
        onChanged(false)
    }

    /** User-initiated exit (Back key): tell the page, then tear down. */
    fun exit() {
        val cb = callback
        hide()
        cb?.onCustomViewHidden()
    }

    companion object {
        /** The browser is always immersive on TV; re-applied when entering video fullscreen. */
        fun hideSystemBars(activity: Activity) {
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
