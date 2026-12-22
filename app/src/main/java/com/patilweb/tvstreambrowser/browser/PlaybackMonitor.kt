package com.patilweb.tvstreambrowser.browser

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.WindowManager

/**
 * Polls the active page for playing media and keeps the screen on only while something plays.
 * Audio focus is deliberately left to WebView: Chromium requests and reacts to it itself, and a second
 * request from the app would make WebView lose focus and pause the video.
 */
class PlaybackMonitor(
    private val activity: Activity,
    private val controller: WebViewController,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    var isPlaying: Boolean = false
        private set

    private val poll = object : Runnable {
        override fun run() {
            controller.queryPlaying { playing -> if (running) update(playing) }
            if (running) handler.postDelayed(this, POLL_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        handler.post(poll)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(poll)
        update(false)
    }

    private fun update(playing: Boolean) {
        if (playing == isPlaying) return
        isPlaying = playing
        if (playing) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private companion object {
        const val POLL_MS = 3_000L
    }
}
