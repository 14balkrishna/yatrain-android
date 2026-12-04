package com.yatrain.app.ui.screens.local

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.yatrain.app.i18n.LocalStrings

/**
 * Mumbai local map tab. The map, journey planner, ticket hand-off and alert UI live in
 * assets/mumbai_local/index.html; this screen hosts it and supplies native capabilities
 * through [LocalMapBridge].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LocalMapScreen(modifier: Modifier = Modifier, linkParams: Map<String, String>? = null) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()
    val bridge = remember { LocalMapBridge(context.applicationContext, scope) }
    var sheetOpen by remember { mutableStateOf(false) }

    val lang = LocalStrings.current.langCode
    val langRef = remember { mutableStateOf(lang) }
    SideEffect { langRef.value = lang }
    LaunchedEffect(lang) { bridge.js("window.setMapLanguage&&window.setMapLanguage('$lang')") }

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
                settings.useWideViewPort = true                   // honour <meta viewport width=device-width>
                settings.loadWithOverviewMode = true              // scale page to fit view width
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                // No setLayerType(HARDWARE): WebView already renders on the GPU; an extra View layer
                // adds a full-screen offscreen copy every frame and slows panning.
                setBackgroundColor(if (dark) 0xFF0E1726.toInt() else 0xFFFBFCF8.toInt())
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val uri = request.url
                        if (uri.scheme == "file") return false
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        return true                                // external links open outside the map
                    }
                    override fun onPageFinished(view: WebView?, url: String?) {
                        // measure() is IIFE-scoped, unreachable as window.measure.
                        // Dispatch resize so the closure-scoped handler calls measure()
                        // with real SVG dimensions and sets needRender=true.
                        // Without useWideViewPort+this, svg.clientWidth=0 → world
                        // transform at translate(-365,-515) → entire map off-screen.
                        view?.postDelayed({
                            view.evaluateJavascript("window.dispatchEvent(new Event('resize'));", null)
                        }, 100)
                        // Safety net: re-fire only if W is still 0 at 500 ms
                        // (layout can be slower on first composition pass in Compose).
                        view?.postDelayed({
                            view.evaluateJavascript(
                                "(function(){var v=window.__YT&&window.__YT.view();if(!v||!v.W||!v.H||v.S0<=0)window.dispatchEvent(new Event('resize'));})();",
                                null
                            )
                        }, 500)
                        view?.postDelayed({
                            bridge.js("window.setMapLanguage&&window.setMapLanguage('${langRef.value}')")
                        }, 700)
                    }
                }
                // Compose can lay the WebView out at 0 height first; re-measure the map whenever the real size arrives.
                addOnLayoutChangeListener { v, l, t, r, b, oldL, oldT, oldR, oldB ->
                    if (r - l != oldR - oldL || b - t != oldB - oldT) {
                        (v as WebView).evaluateJavascript("window.dispatchEvent(new Event('resize'));", null)
                    }
                }
                addJavascriptInterface(bridge, "YatrainAndroid")
                bridge.webView = this
                // e.g. from/to (See on Map) or track_at/track_to/track_dep (Track Train from the timetable)
                val linkQuery = linkParams.orEmpty().entries.joinToString("") { (k, v) -> "&${Uri.encode(k)}=${Uri.encode(v)}" }
                loadUrl("file:///android_asset/mumbai_local/index.html?theme=${if (dark) "dark" else "light"}$linkQuery")
            }
        },
        onRelease = { it.destroy() }
    )

    BackHandler(enabled = sheetOpen) { bridge.js("window.Yatrain&&Yatrain.handleBack()") }
    DisposableEffect(Unit) { onDispose { bridge.dispose() } }
}
