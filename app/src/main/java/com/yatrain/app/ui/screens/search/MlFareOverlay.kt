package com.yatrain.app.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.ui.theme.AppNavy
import com.yatrain.app.ui.theme.AppOrange
import com.yatrain.app.ui.theme.LedFontFamily

private enum class FareClassOv { SECOND, FIRST, AC }

@Composable
fun MlFareOverlay(
    from:    MlStation,
    to:      MlStation,
    onBack:  () -> Unit,
    onClose: () -> Unit
) {
    val s      = LocalStrings.current
    val result = remember(from.code, to.code) { calculateMlFare(from, to) }

    var selectedClass by remember { mutableStateOf(FareClassOv.SECOND) }
    var passengers    by remember { mutableStateOf(1) }

    val baseFares = result?.let {
        when (selectedClass) {
            FareClassOv.SECOND -> it.second
            FareClassOv.FIRST  -> it.first
            FareClassOv.AC     -> it.ac
        }
    }
    val className = when (selectedClass) {
        FareClassOv.SECOND -> s.mlFare2ndClass
        FareClassOv.FIRST  -> s.mlFare1stClass
        FareClassOv.AC     -> s.mlFareAcLocal
    }

    val cardBg     = Color.White.copy(alpha = 0.08f)
    val dimText    = Color.White.copy(alpha = 0.55f)
    val chipSelBg  = Color.White.copy(alpha = 0.20f)
    val chipIdleBg = Color.White.copy(alpha = 0.08f)
    val ctrlBg     = Color.White.copy(alpha = 0.12f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppNavy)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 40.dp)
    ) {
        // ── Header ───────────────────────────────────────────────────────────
        Row(
            modifier          = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ctrlBg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication        = null
                    ) { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(20.dp))
            }

            Spacer(Modifier.width(12.dp))

            Text(
                s.mlCheckFares,
                fontFamily = LedFontFamily,
                fontSize   = 22.sp,
                fontWeight = FontWeight.Bold,
                color      = Color.White,
                modifier   = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ctrlBg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication        = null
                    ) { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, "Close", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── Route + distance ─────────────────────────────────────────────────
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(from.name, fontFamily = LedFontFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("  →  ",   fontFamily = LedFontFamily, fontSize = 13.sp, color = Color.White.copy(0.45f))
            Text(to.name,   fontFamily = LedFontFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }

        if (result != null) {
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "~${"%.1f".format(result.distanceKm)} km",
                    fontFamily = LedFontFamily,
                    fontSize   = 13.sp,
                    color      = dimText
                )
                if (result.isCidco) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(Color(0xFF0077B6).copy(0.30f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(s.mlFareCidcoZone, fontFamily = LedFontFamily, fontSize = 11.sp, color = Color(0xFF90CAF9))
                    }
                }
            }
        }

        // ── Legal disclaimer — upfront ────────────────────────────────────────
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFF57C00).copy(alpha = 0.18f))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                "⚠  ${s.mlFareApprox}",
                fontFamily = LedFontFamily,
                fontSize   = 12.sp,
                color      = Color(0xFFFFB74D),
                lineHeight = 17.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        // ── Passenger counter ─────────────────────────────────────────────────
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cardBg)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                s.passengers,
                fontFamily = LedFontFamily,
                fontSize   = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color      = Color.White
            )
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (passengers > 1) ctrlBg else Color.White.copy(0.04f))
                        .clickable(
                            enabled           = passengers > 1,
                            interactionSource = remember { MutableInteractionSource() },
                            indication        = null
                        ) { passengers-- },
                    contentAlignment = Alignment.Center
                ) {
                    Text("−", fontFamily = LedFontFamily, fontSize = 20.sp, color = if (passengers > 1) Color.White else Color.White.copy(0.25f))
                }
                Text(
                    "$passengers",
                    fontFamily = LedFontFamily,
                    fontSize   = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color      = Color.White
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (passengers < 9) ctrlBg else Color.White.copy(0.04f))
                        .clickable(
                            enabled           = passengers < 9,
                            interactionSource = remember { MutableInteractionSource() },
                            indication        = null
                        ) { passengers++ },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", fontFamily = LedFontFamily, fontSize = 20.sp, color = if (passengers < 9) Color.White else Color.White.copy(0.25f))
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // ── Class selector ────────────────────────────────────────────────────
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                FareClassOv.SECOND to s.mlFare2ndClass,
                FareClassOv.FIRST  to s.mlFare1stClass,
                FareClassOv.AC     to s.mlFareAcLocal
            ).forEach { (cls, label) ->
                val isSel = selectedClass == cls
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) chipSelBg else chipIdleBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication        = null
                        ) { selectedClass = cls }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontFamily = LedFontFamily,
                        fontSize   = 13.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                        color      = if (isSel) Color.White else Color.White.copy(0.5f)
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (baseFares != null) {
            // ── Fare cards (single + return scale with passengers; monthly/quarterly are per person) ──
            FareTicketCard(
                title      = "${s.mlFareSingle} · $className",
                perPerson  = baseFares.single,
                passengers = passengers,
                isPass     = false,
                cardBg     = cardBg,
                dimText    = dimText
            )
            Spacer(Modifier.height(10.dp))
            FareTicketCard(
                title      = "${s.mlFareReturn} · $className",
                perPerson  = baseFares.ret,
                passengers = passengers,
                isPass     = false,
                cardBg     = cardBg,
                dimText    = dimText
            )
            Spacer(Modifier.height(10.dp))
            FareTicketCard(
                title      = "${s.mlFareMonthly} · $className",
                perPerson  = baseFares.monthly,
                passengers = passengers,
                isPass     = true,
                cardBg     = cardBg,
                dimText    = dimText
            )
            Spacer(Modifier.height(10.dp))
            FareTicketCard(
                title      = "${s.mlFareQuarterly} · $className",
                perPerson  = baseFares.quarterly,
                passengers = passengers,
                isPass     = true,
                cardBg     = cardBg,
                dimText    = dimText
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    s.mlFareUnavailable,
                    fontFamily = LedFontFamily,
                    fontSize   = 14.sp,
                    color      = Color.White.copy(0.55f)
                )
            }
        }
    }
}

/**
 * @param isPass  true for monthly/quarterly passes — these are per-person regardless of group size,
 *                so show "per person" note instead of a multiplied total.
 */
@Composable
private fun FareTicketCard(
    title:      String,
    perPerson:  Int,
    passengers: Int,
    isPass:     Boolean,
    cardBg:     Color,
    dimText:    Color
) {
    val s          = LocalStrings.current
    val total      = perPerson * passengers
    val showBreak  = passengers > 1

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column {
            Text(
                title,
                fontFamily = LedFontFamily,
                fontSize   = 15.sp,
                fontWeight = FontWeight.Bold,
                color      = Color.White
            )
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(Modifier.height(10.dp))

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically
            ) {
                Column {
                    Text(s.fareLabel, fontFamily = LedFontFamily, fontSize = 14.sp, color = dimText)
                    if (showBreak) {
                        if (isPass) {
                            Text(
                                s.mlFarePerPerson,
                                fontFamily = LedFontFamily,
                                fontSize   = 11.sp,
                                color      = dimText.copy(alpha = 0.65f)
                            )
                        } else {
                            Text(
                                "₹$perPerson × $passengers",
                                fontFamily = LedFontFamily,
                                fontSize   = 11.sp,
                                color      = dimText.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (isPass) "₹$perPerson" else "₹$total",
                        fontFamily = LedFontFamily,
                        fontSize   = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color      = AppOrange
                    )
                    if (showBreak && !isPass) {
                        Text(
                            s.mlTotal,
                            fontFamily = LedFontFamily,
                            fontSize   = 11.sp,
                            color      = dimText.copy(alpha = 0.65f)
                        )
                    }
                    if (showBreak && isPass) {
                        Text(
                            "× $passengers = ₹$total",
                            fontFamily = LedFontFamily,
                            fontSize   = 11.sp,
                            color      = dimText.copy(alpha = 0.75f)
                        )
                    }
                }
            }
        }
    }
}
