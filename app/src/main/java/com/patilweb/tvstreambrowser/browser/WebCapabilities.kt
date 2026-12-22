package com.patilweb.tvstreambrowser.browser

import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaDrm
import android.os.Build
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.UUID

/** Runtime detection of WebView / device capabilities so features degrade gracefully. */
object WebCapabilities {
    private val WIDEVINE_UUID: UUID = UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")

    val multiProfile: Boolean by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }

    val documentStartScript: Boolean by lazy {
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }

    fun webViewVersion(context: Context): String =
        WebViewCompat.getCurrentWebViewPackage(context)?.let { "${it.packageName} ${it.versionName}" } ?: "Unknown"

    fun pictureInPicture(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun widevineStatus(): String {
        if (!MediaDrm.isCryptoSchemeSupported(WIDEVINE_UUID)) return "Not available on this device"
        return try {
            val drm = MediaDrm(WIDEVINE_UUID)
            val level = runCatching { drm.getPropertyString("securityLevel") }.getOrDefault("unknown level")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close() else @Suppress("DEPRECATION") drm.release()
            "Available ($level)"
        } catch (e: Exception) {
            "Available (level unknown)"
        }
    }
}
