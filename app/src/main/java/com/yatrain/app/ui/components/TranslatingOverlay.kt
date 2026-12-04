package com.yatrain.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.i18n.languageByCode
import com.yatrain.app.ui.theme.AppBorder
import com.yatrain.app.ui.theme.AppNavy
import com.yatrain.app.ui.theme.AppOrange
import kotlinx.coroutines.delay

@Composable
fun TranslatingOverlay(targetLangCode: String?) {
    val targetLang = targetLangCode?.let { languageByCode(it) }
    val word = "TRANSLATING"

    // Single progress drives all letter appearances: 0.0 → word.length
    // Each letter fades in as progress crosses its index
    val letterProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        letterProgress.animateTo(
            word.length.toFloat(),
            tween(word.length * 75, easing = LinearEasing)
        )
    }

    // Three pulsing dots with phase offset via StartOffset
    val inf = rememberInfiniteTransition(label = "xlOverlay")
    val dot0 by inf.animateFloat(
        0.2f, 1f,
        infiniteRepeatable(
            tween(600, easing = LinearEasing), RepeatMode.Reverse,
            StartOffset(0, StartOffsetType.FastForward)
        ), label = "d0"
    )
    val dot1 by inf.animateFloat(
        0.2f, 1f,
        infiniteRepeatable(
            tween(600, easing = LinearEasing), RepeatMode.Reverse,
            StartOffset(200, StartOffsetType.FastForward)
        ), label = "d1"
    )
    val dot2 by inf.animateFloat(
        0.2f, 1f,
        infiniteRepeatable(
            tween(600, easing = LinearEasing), RepeatMode.Reverse,
            StartOffset(400, StartOffsetType.FastForward)
        ), label = "d2"
    )

    // Progress bar sweeping left → right
    val sweep by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "sweep"
    )

    // Language chip fades in after letters appear
    var langVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(680L)
        langVisible = true
    }
    val langAlpha by animateFloatAsState(
        targetValue    = if (langVisible) 1f else 0f,
        animationSpec  = tween<Float>(400),
        label          = "langAlpha"
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {

            // ── Staggered "TRANSLATING" letters ──────────────────────────────
            // Each letter's alpha/dy is derived from the shared letterProgress.
            Row(horizontalArrangement = Arrangement.Center) {
                word.forEachIndexed { i, c ->
                    val p = (letterProgress.value - i).coerceIn(0f, 1f)
                    Text(
                        c.toString(),
                        fontSize      = 22.sp,
                        fontWeight    = FontWeight.Bold,
                        letterSpacing = 4.sp,
                        color         = AppNavy,
                        modifier      = Modifier.graphicsLayer {
                            alpha        = p
                            translationY = (1f - p) * 28f
                        }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // ── Three bouncing dots ──────────────────────────────────────────
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment     = Alignment.CenterVertically
            ) {
                listOf(dot0, dot1, dot2).forEach { a ->
                    Box(
                        Modifier
                            .size(7.dp)
                            .graphicsLayer { alpha = a }
                            .clip(CircleShape)
                            .background(AppOrange)
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            // ── Language transition chip ─────────────────────────────────────
            if (targetLang != null) {
                Row(
                    modifier              = Modifier.graphicsLayer { alpha = langAlpha },
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (targetLang.code != "en") {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AppNavy.copy(alpha = 0.08f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                "EN",
                                fontSize   = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color      = AppNavy
                            )
                        }
                        Icon(
                            Icons.Outlined.ArrowForward, null,
                            tint     = AppOrange,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AppOrange.copy(alpha = 0.1f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            targetLang.nativeName,
                            fontSize   = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color      = AppOrange
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp))

            // ── Sweeping progress bar ────────────────────────────────────────
            Box(
                Modifier
                    .width(160.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(AppBorder)
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(sweep)
                        .clip(RoundedCornerShape(50))
                        .background(AppOrange)
                )
            }
        }
    }
}
