package com.motocortex.feature.hud

import android.media.ToneGenerator
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motocortex.core.model.AlertEvent
import com.motocortex.domain.alerts.AlertEngine
import com.motocortex.domain.alerts.AlertPriority
import com.motocortex.ui.theme.StatusAmber
import com.motocortex.ui.theme.StatusGreen
import com.motocortex.ui.theme.StatusRed
import com.motocortex.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

/**
 * Alert banner system for the HUD screen.
 *
 * Displays alerts from the [AlertEngine] with visual styling based on priority:
 * - CRITICAL: Full-width red banner, stays until tapped to dismiss, plays beep
 * - ADVISORY: Amber pill, auto-dismisses after 10 seconds
 * - INFORMATIONAL: Green badge, auto-dismisses after 3 seconds
 */
@Composable
fun AlertBanner(
    alertFlow: SharedFlow<AlertEvent>,
    modifier: Modifier = Modifier
) {
    var currentAlert by remember { mutableStateOf<AlertEvent?>(null) }

    // Collect alerts from the engine
    LaunchedEffect(alertFlow) {
        alertFlow.collect { event ->
            currentAlert = event
        }
    }

    // Auto-dismiss logic based on priority
    LaunchedEffect(currentAlert) {
        val alert = currentAlert ?: return@LaunchedEffect
        when (alert.priority) {
            AlertPriority.ADVISORY -> {
                delay(10_000)
                if (currentAlert == alert) currentAlert = null
            }
            AlertPriority.INFORMATIONAL -> {
                delay(3_000)
                if (currentAlert == alert) currentAlert = null
            }
            AlertPriority.CRITICAL -> {
                // Critical alerts stay until manually dismissed
            }
        }
    }

    // Play beep for critical alerts
    LaunchedEffect(currentAlert) {
        val alert = currentAlert ?: return@LaunchedEffect
        if (alert.priority == AlertPriority.CRITICAL) {
            try {
                val toneGen = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                toneGen.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500)
                delay(600)
                toneGen.release()
            } catch (_: Exception) {
                // ToneGenerator may fail on some devices — non-fatal
            }
        }
    }

    AnimatedVisibility(
        visible = currentAlert != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        currentAlert?.let { alert ->
            when (alert.priority) {
                AlertPriority.CRITICAL -> CriticalBanner(
                    alert = alert,
                    onDismiss = { currentAlert = null }
                )
                AlertPriority.ADVISORY -> AdvisoryPill(alert = alert)
                AlertPriority.INFORMATIONAL -> InfoBadge(alert = alert)
            }
        }
    }
}

@Composable
private fun CriticalBanner(alert: AlertEvent, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(StatusRed, RoundedCornerShape(8.dp))
            .clickable { onDismiss() }
            .padding(12.dp)
    ) {
        Column {
            Text(
                text = "⚠ ${alert.title}",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = alert.message,
                color = TextPrimary.copy(alpha = 0.9f),
                fontSize = 12.sp
            )
            Text(
                text = "Tap to dismiss",
                color = TextPrimary.copy(alpha = 0.5f),
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun AdvisoryPill(alert: AlertEvent) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StatusAmber.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(StatusAmber)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = alert.title,
                color = StatusAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = alert.message,
                color = StatusAmber.copy(alpha = 0.8f),
                fontSize = 11.sp,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun InfoBadge(alert: AlertEvent) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StatusGreen.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "✓",
            color = StatusGreen,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = alert.title,
            color = StatusGreen,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
