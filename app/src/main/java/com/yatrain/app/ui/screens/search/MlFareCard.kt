package com.yatrain.app.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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

private enum class FareClass { SECOND, FIRST, AC }

@Composable
fun MlFareCard(
    from: MlStation,
    to:   MlStation,
    modifier: Modifier = Modifier,
    /** Real rail distance of the journey (e.g. via Dadar and Kurla); null = straight along one line. */
    distanceKm: Double? = null
) {
    val s      = LocalStrings.current
    val result = remember(from.code, to.code, distanceKm) {
        distanceKm?.takeIf { it > 0.0 }?.let { calculateMlFareByDistance(from, to, it) } ?: calculateMlFare(from, to)
    } ?: return

    var selected by remember { mutableStateOf(FareClass.SECOND) }

    val fares = when (selected) {
        FareClass.SECOND -> result.second
        FareClass.FIRST  -> result.first
        FareClass.AC     -> result.ac
    }

    val surfaceBg = Color(0xFFF5F7FA)
    val chipBg    = AppNavy
    val chipText  = Color.White
    val dimText   = Color(0xFF6B7280)
    val valueText = AppNavy

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(surfaceBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── Header: label + distance ────────────────────────────────────────
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Text(
                s.mlFareHeader,
                fontFamily    = LedFontFamily,
                fontSize      = 13.sp,
                fontWeight    = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color         = AppOrange
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment     = Alignment.CenterVertically
            ) {
                if (result.isCidco) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(Color(0xFF0077B6).copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            s.mlFareCidcoZone,
                            fontFamily = LedFontFamily,
                            fontSize   = 11.sp,
                            color      = Color(0xFF0077B6)
                        )
                    }
                }
                Text(
                    "~${"%.1f".format(result.distanceKm)} km",
                    fontFamily = LedFontFamily,
                    fontSize   = 13.sp,
                    color      = dimText
                )
            }
        }

        // ── Class selector ──────────────────────────────────────────────────
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                FareClass.SECOND to s.mlFare2ndClass,
                FareClass.FIRST  to s.mlFare1stClass,
                FareClass.AC     to s.mlFareAcLocal
            ).forEach { (cls, label) ->
                val isSelected = selected == cls
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) chipBg else Color.White)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication        = null
                        ) { selected = cls }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontFamily = LedFontFamily,
                        fontSize   = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color      = if (isSelected) chipText else dimText
                    )
                }
            }
        }

        // ── Fare grid ───────────────────────────────────────────────────────
        HorizontalDivider(color = Color(0xFFE5E7EB))

        Row(modifier = Modifier.fillMaxWidth()) {
            FareCell(label = s.mlFareSingle,    amount = fares.single,    modifier = Modifier.weight(1f))
            FareCell(label = s.mlFareReturn,    amount = fares.ret,       modifier = Modifier.weight(1f))
            FareCell(label = s.mlFareMonthly,   amount = fares.monthly,   modifier = Modifier.weight(1f))
            FareCell(label = s.mlFareQuarterly, amount = fares.quarterly, modifier = Modifier.weight(1f))
        }

        HorizontalDivider(color = Color(0xFFE5E7EB))

        // ── Disclaimer ──────────────────────────────────────────────────────
        Text(
            s.mlFareApprox,
            fontFamily = LedFontFamily,
            fontSize   = 10.sp,
            color      = dimText,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun FareCell(label: String, amount: Int, modifier: Modifier = Modifier) {
    Column(
        modifier            = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            "₹$amount",
            fontFamily = LedFontFamily,
            fontSize   = 18.sp,
            fontWeight = FontWeight.Bold,
            color      = AppNavy
        )
        Text(
            label,
            fontFamily = LedFontFamily,
            fontSize   = 10.sp,
            color      = Color(0xFF9CA3AF)
        )
    }
}
