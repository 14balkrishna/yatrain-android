package com.yatrain.app.ui.screens.local

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Mumbai local map tab. The map, journey planner, ticket hand-off and alert UI live in
 * assets/mumbai_local/index.html; this screen hosts it and supplies native capabilities
 * through [LocalMapBridge].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LocalMapScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()
    val bridge = remember { LocalMapBridge(context.applicationContext, scope) }
    var sheetOpen by remember { mutableStateOf(false) }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        bridge.onLocationPermissionResult(r.values.any { it })
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        bridge.onNotificationPermissionResult(granted)
    }
    bridge.requestLocationPermission = {
        locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    bridge.requestNotificationPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else bridge.onNotificationPermissionResult(bridge.notificationsAllowed())
    }
    bridge.onSheetOpenChanged = { sheetOpen = it }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true                 // journey, filters and alerts persist in localStorage
                settings.mediaPlaybackRequiresUserGesture = false  // in-app alarm tone
                setBackgroundColor(if (dark) 0xFF0E1726.toInt() else 0xFFFBFCF8.toInt())
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val uri = request.url
                        if (uri.scheme == "file") return false
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        return true                                // external links (UTS, OSM) open outside the map
                    }
                }
                addJavascriptInterface(bridge, "YatrainAndroid")
                bridge.webView = this
                loadUrl("file:///android_asset/mumbai_local/index.html?theme=${if (dark) "dark" else "light"}")
            }
        },
        onRelease = { it.destroy() }
    )

    BackHandler(enabled = sheetOpen) { bridge.js("window.Yatrain&&Yatrain.handleBack()") }
    DisposableEffect(Unit) { onDispose { bridge.dispose() } }
}
