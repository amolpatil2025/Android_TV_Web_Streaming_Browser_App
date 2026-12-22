package com.patilweb.tvstreambrowser.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class UserAgentMode(val label: String) {
    DEFAULT("Default (WebView)"),
    MOBILE("Mobile"),
    DESKTOP("Desktop"),
}

enum class PopupPolicy(val label: String) {
    BLOCK("Block all"),
    USER_GESTURE("Allow when I click"),
    ALLOW("Always allow"),
}

/** Per-site preferences keyed by host without a leading "www.". */
@Entity(tableName = "site_settings")
data class SiteSettingsEntity(
    @PrimaryKey val host: String,
    val userAgentMode: UserAgentMode = UserAgentMode.DEFAULT,
    val zoomPercent: Int = 100,
    val popupPolicy: PopupPolicy = PopupPolicy.USER_GESTURE,
    val autoplay: Boolean = true,
    val cursorByDefault: Boolean = false,
)
