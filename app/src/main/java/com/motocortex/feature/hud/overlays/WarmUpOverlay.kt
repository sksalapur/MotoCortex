package com.motocortex.feature.hud.overlays

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.tabular

/**
 * Cold-engine warm-up banner shown across all HUD themes when coolant temperature
 * is below `profile.warmUpTempC`. Escalates cleanly if the rider revs cold > 4500 RPM.
 */
@Composable
fun WarmUpOverlay(
    visible: Boolean,
    coolantTempC: Double?,
    warmUpTargetC: Double,
    isColdRevving: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    AnimatedVisibility(
        visible = visible && coolantTempC != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val temp = coolantTempC ?: 0.0
        val fraction = ((temp - 20.0) / (warmUpTargetC - 20.0).coerceAtLeast(10.0))
            .coerceIn(0.05, 1.0)
            .toFloat()
        val accent = if (isColdRevving) colors.warn else colors.coldIce

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = accent.copy(alpha = 0.14f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isColdRevving) "COLD REVVING — EASE OFF" else "ENGINE WARMING UP",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                    }
                    Text(
                        text = "${temp.toInt()}° / ${warmUpTargetC.toInt()}°C • <4500 RPM",
                        color = colors.ink,
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold).tabular()
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent)
                    )
                }
            }
        }
    }
}
