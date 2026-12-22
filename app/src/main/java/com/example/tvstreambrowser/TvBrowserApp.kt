package com.example.tvstreambrowser

import android.app.Application
import com.example.tvstreambrowser.data.BrowserDatabase
import com.example.tvstreambrowser.data.BrowserRepository
import com.example.tvstreambrowser.data.SettingsRepository

class TvBrowserApp : Application() {
    val database: BrowserDatabase by lazy { BrowserDatabase.create(this) }
    val repository: BrowserRepository by lazy { BrowserRepository(database) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
}
