package com.patilweb.tvstreambrowser

import android.app.Application
import com.patilweb.tvstreambrowser.browser.AdBlockEngine
import com.patilweb.tvstreambrowser.data.BrowserDatabase
import com.patilweb.tvstreambrowser.data.BrowserRepository
import com.patilweb.tvstreambrowser.data.SettingsRepository

class TvBrowserApp : Application() {
    val database: BrowserDatabase by lazy { BrowserDatabase.create(this) }
    val repository: BrowserRepository by lazy { BrowserRepository(database) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val adBlockEngine: AdBlockEngine by lazy { AdBlockEngine() }
}
