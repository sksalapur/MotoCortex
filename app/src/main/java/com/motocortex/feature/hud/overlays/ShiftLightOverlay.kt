package com.motocortex.feature.hud.overlays

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.ui.theme.LocalCockpitColors
import kotlin.math.min
import kotlin.math.roundToInt

private enum class ShiftStage {
    IDLE,
    BUILDUP,
    SHIFT,
    REDLINE
}

/**
 * Progressive top-edge LED shift light strip across all HUD themes:
 * - `[shiftRpm - 500 .. shiftRpm)`: outside-in cyan/amber progression
 * - `[shiftRpm .. redlineRpm - 400)`: high-visibility shift flash
 * - `>= redlineRpm - 400`: rapid crimson redline strobe
 */
@Composable
fun ShiftLightOverlay(
    rpm: Double?,
    shiftRpm: Int,
    redlineRpm: Int,
    enabled: Boolean,
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val colors = LocalCockpitColors.current

    val activeRpm = if (isLive) rpm else null
    val preShiftStart = (shiftRpm - 500).coerceAtLeast(1500)
    val redlineStart = (redlineRpm - 400).coerceAtLeast(shiftRpm + 200)

    val stage = when {
        activeRpm == null || activeRpm < preShiftStart -> ShiftStage.IDLE
        activeRpm >= redlineStart -> ShiftStage.REDLINE
        activeRpm >= shiftRpm -> ShiftStage.SHIFT
        else -> ShiftStage.BUILDUP
    }

    val flashTransition = rememberInfiniteTransition(label = "shiftFlash")
    val flashAlpha by flashTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.52f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (stage == ShiftStage.REDLINE) 120 else 220),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shiftAlpha"
    )

    val ledCount = 16
    val progressFraction = if (activeRpm != null && activeRpm >= preShiftStart) {
        ((activeRpm - preShiftStart) / (shiftRpm - preShiftStart).coerceAtLeast(100))
            .coerceIn(0.0, 1.0)
            .toFloat()
    } else 0f

    val litFromEachSide = when (stage) {
        ShiftStage.IDLE -> 0
        ShiftStage.BUILDUP -> (progressFraction * (ledCount / 2f)).roundToInt().coerceAtLeast(1)
        ShiftStage.SHIFT, ShiftStage.REDLINE -> ledCount / 2
    }

    val activeGlowColor = when (stage) {
        ShiftStage.REDLINE -> colors.danger.copy(alpha = 0.28f * flashAlpha)
        ShiftStage.SHIFT -> colors.secondary.copy(alpha = 0.22f * flashAlpha)
        ShiftStage.BUILDUP -> colors.warn.copy(alpha = 0.10f)
        ShiftStage.IDLE -> Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(activeGlowColor, Color.Transparent)
                )
            )
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until ledCount) {
            val edgeDist = min(i, ledCount - 1 - i)
            val isLit = edgeDist < litFromEachSide
            val ledColor = when {
                !isLit -> colors.surfaceVariant.copy(alpha = 0.7f)
                stage == ShiftStage.REDLINE -> colors.danger
                stage == ShiftStage.SHIFT -> if (edgeDist >= 5) colors.secondary else colors.warn
                edgeDist < 3 -> colors.coldIce
                edgeDist < 6 -> colors.rpmOptimal
                else -> colors.warn
            }
            val ledAlpha = if (isLit && (stage == ShiftStage.SHIFT || stage == ShiftStage.REDLINE)) {
                flashAlpha
            } else {
                1f
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(if (stage == ShiftStage.IDLE) 4.dp else 7.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .alpha(ledAlpha)
                    .background(ledColor)
            )
        }

        if (stage == ShiftStage.SHIFT || stage == ShiftStage.REDLINE) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (stage == ShiftStage.REDLINE) "REDLINE" else "SHIFT",
                color = if (stage == ShiftStage.REDLINE) colors.danger else colors.secondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                modifier = Modifier.alpha(flashAlpha)
            )
        }
    }
}
