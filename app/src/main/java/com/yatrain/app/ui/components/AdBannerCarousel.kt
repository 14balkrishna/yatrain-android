package com.yatrain.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.yatrain.app.BuildConfig
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.ui.theme.AppBorder
import com.yatrain.app.ui.theme.AppMuted
import com.yatrain.app.ui.theme.AppNavy
import com.yatrain.app.ui.theme.Zinc500
import kotlinx.coroutines.delay

// Google's official test banner ID — used in debug builds so ads always render on dev devices.
// Real IDs (from secrets.properties) are used only in release builds.
private const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
private val bannerUnitIds = listOf(
    if (BuildConfig.DEBUG) TEST_BANNER_ID else BuildConfig.ADMOB_BANNER_1,
    if (BuildConfig.DEBUG) TEST_BANNER_ID else BuildConfig.ADMOB_BANNER_2,
    if (BuildConfig.DEBUG) TEST_BANNER_ID else BuildConfig.ADMOB_BANNER_3,
)

// Banner carousel: one AdView per unit, kept for the life of the strip. Nothing shows until Google sends an ad
// (no empty white box on no-fill or no network); it then rotates every 8 s between the units that have an ad.
@Composable
fun AdBannerCarousel(
    isPro: Boolean,
    modifier: Modifier = Modifier
) {
    // Yatrain is free, so `isPro` is true for everyone; ads stay on unless the user still has a paid
    // subscription from before (cached by SubscriptionManager).
    val ctx = LocalContext.current
    val subscriber = remember { ctx.getSharedPreferences("yatrain_sub", android.content.Context.MODE_PRIVATE).getBoolean("is_pro", false) }
    if (subscriber) return

    val s = LocalStrings.current
    val loaded = remember { mutableStateListOf<Int>() }          // unit indexes that have an ad, in load order
    val adViews = remember {
        bannerUnitIds.mapIndexed { i, id ->
            AdView(ctx).apply {
                setAdSize(AdSize.BANNER)
                setAdUnitId(id)
                adListener = object : com.google.android.gms.ads.AdListener() {
                    override fun onAdLoaded() {
                        if (i !in loaded) loaded.add(i)
                        if (BuildConfig.DEBUG) android.util.Log.d("YatrainAds", "loaded $i")
                    }
                    override fun onAdFailedToLoad(e: com.google.android.gms.ads.LoadAdError) {
                        if (BuildConfig.DEBUG) android.util.Log.d("YatrainAds", "failed $i ${e.code}: ${e.message}")
                    }
                }
            }
        }
    }
    DisposableEffect(Unit) {
        adViews.forEach { it.loadAd(AdRequest.Builder().build()) }
        onDispose { adViews.forEach { it.destroy() } }
    }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(8_000L); tick++ } }
    val current = if (loaded.isEmpty()) -1 else loaded[tick % loaded.size]
    val shown = current >= 0

    Column(modifier = modifier) {
        if (shown) Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Text(
                s.partnerOffers,
                fontSize     = 11.sp,
                fontWeight   = FontWeight.Bold,
                letterSpacing = 1.sp,
                color        = AppMuted
            )
            Text(s.ads, fontSize = 10.sp, color = Zinc500, fontWeight = FontWeight.Medium)
        }

        // Every AdView stays attached (0 high until it's the one showing), so each can load and refresh.
        Box(
            modifier         = Modifier
                .fillMaxWidth()
                .height(if (shown) 50.dp else 0.dp)  // AdSize.BANNER is 320×50
                .padding(horizontal = 18.dp)
                // No clip here: clipping the AdView's WebView into a layer leaves it blank on some devices.
                .background(Color.White, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            adViews.forEachIndexed { i, ad ->
                AndroidView(
                    factory  = { ad },
                    modifier = Modifier.size(320.dp, if (i == current) 50.dp else 0.dp)
                )
            }
        }

        if (loaded.size > 1) Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            loaded.forEach { idx ->
                val active = idx == current
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (active) 7.dp else 5.dp)
                        .clip(CircleShape)
                        .background(if (active) AppNavy else AppBorder)
                )
            }
        }
    }
}
