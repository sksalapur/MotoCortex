package com.motocortex

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import com.motocortex.app.DemoDataSeeder
import com.motocortex.app.navigation.MotoCortexNavHost
import com.motocortex.app.navigation.Routes
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.preferences.CockpitPreferences
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.trip.SensorFusionManager
import com.motocortex.ui.theme.CockpitTilt
import com.motocortex.ui.theme.LiquidGlassEnv
import com.motocortex.ui.theme.MotoCortexTheme
import com.motocortex.ui.theme.resolveEffectiveGlassMode
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Main entry point for MotoCortex.
 *
 * Configured for riding-mode HUD usage with FLAG_KEEP_SCREEN_ON, edge-to-edge layout,
 * per-route HUD immersive mode, and app-wide reactive [CockpitPreferences] palette theming.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_DEBUG_DEMO_MODE = "debug_demo_mode"
        private const val EXTRA_DEBUG_START_ROUTE = "debug_start_route"
        private const val EXTRA_DEBUG_HUD_THEME = "debug_hud_theme"
        private const val EXTRA_DEBUG_ANIMATE_GFX = "debug_animate_gfx"
    }

    @Inject
    lateinit var elm327Service: Elm327Service

    @Inject
    lateinit var derivedMetricsEngine: DerivedMetricsEngine

    @Inject
    lateinit var sensorFusionManager: SensorFusionManager

    @Inject
    lateinit var cockpitPreferences: CockpitPreferences

    @Inject
    lateinit var demoDataSeeder: DemoDataSeeder

    private lateinit var insetsController: WindowInsetsControllerCompat

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        var startRoute = Routes.HUD
        var debugHudTheme: String? = null
        if (BuildConfig.DEBUG) {
            debugHudTheme = intent?.getStringExtra(EXTRA_DEBUG_HUD_THEME)
            cockpitPreferences.applyDebugThemeOverride(debugHudTheme)

            if (intent?.getBooleanExtra(EXTRA_DEBUG_DEMO_MODE, false) == true) {
                val coldDemo = debugHudTheme?.contains("cold", ignoreCase = true) == true
                val shiftDemo = debugHudTheme?.contains("shift", ignoreCase = true) == true
                elm327Service.startDebugDemoMode(
                    rpmOverride = if (shiftDemo) 6350.0 else 4850.0,
                    coolantOverrideC = if (coldDemo) 42.0 else 84.0
                )
                derivedMetricsEngine.injectDebugDemoMetrics(
                    coldWarmUpDemo = coldDemo,
                    nearShiftDemo = shiftDemo
                )
                val animateGfx = intent?.getBooleanExtra(EXTRA_DEBUG_ANIMATE_GFX, false) == true
                sensorFusionManager.injectDebugDemoSensorData(animatePulse = animateGfx)
                lifecycleScope.launch {
                    demoDataSeeder.seedIfDebug()
                }
            }
            val requestedRoute = intent?.getStringExtra(EXTRA_DEBUG_START_ROUTE)
            if (!requestedRoute.isNullOrBlank()) {
                startRoute = requestedRoute
            }
        }

        setContent {
            val cockpitConfig by cockpitPreferences.config.collectAsState()
            val smoothedRoll = remember { Animatable(sensorFusionManager.sensorData.value.leanAngleDeg) }
            val smoothedPitch = remember {
                Animatable((sensorFusionManager.sensorData.value.longitudinalG * 18f).coerceIn(-25f, 25f))
            }
            var speedAboveRideThreshold by remember {
                mutableStateOf((elm327Service.telemetryState.value.speedKmh ?: 0.0) > 30.0)
            }

            // Collect streams in effects so 60 Hz IMU & OBD updates never recompose MainActivity root
            LaunchedEffect(sensorFusionManager) {
                sensorFusionManager.sensorData.collect { data ->
                    val targetRoll = data.leanAngleDeg
                    val targetPitch = (data.longitudinalG * 18f).coerceIn(-25f, 25f)
                    if (kotlin.math.abs(smoothedRoll.targetValue - targetRoll) >= 0.4f) {
                        launch { smoothedRoll.animateTo(targetRoll, animationSpec = tween(durationMillis = 100)) }
                    }
                    if (kotlin.math.abs(smoothedPitch.targetValue - targetPitch) >= 0.4f) {
                        launch { smoothedPitch.animateTo(targetPitch, animationSpec = tween(durationMillis = 100)) }
                    }
                }
            }
            LaunchedEffect(elm327Service) {
                elm327Service.telemetryState
                    .map { (it.speedKmh ?: 0.0) > 30.0 }
                    .distinctUntilChanged()
                    .collect { above -> speedAboveRideThreshold = above }
            }

            val rideSimplified = cockpitConfig.rideModeEnabled && speedAboveRideThreshold
            val effectiveGlassMode = remember(cockpitConfig.liquidGlassMode, rideSimplified) {
                resolveEffectiveGlassMode(
                    configured = cockpitConfig.liquidGlassMode,
                    rideModeEnabled = rideSimplified,
                    speedKmh = if (rideSimplified) 35.0 else 0.0
                )
            }
            val glassEnv = remember(cockpitConfig.liquidGlassMode, rideSimplified, effectiveGlassMode) {
                LiquidGlassEnv(
                    configuredMode = cockpitConfig.liquidGlassMode,
                    rideModeSimplified = rideSimplified,
                    effectiveMode = effectiveGlassMode,
                    tiltProvider = {
                        CockpitTilt(rollDeg = smoothedRoll.value, pitchDeg = smoothedPitch.value)
                    }
                )
            }

            MotoCortexTheme(
                palette = cockpitConfig.hudPalette,
                liquidGlassEnv = glassEnv
            ) {
                val navController = rememberNavController()
                MotoCortexNavHost(
                    navController = navController,
                    startRoute = startRoute,
                    debugHudTheme = debugHudTheme,
                    onEnterHud = { enterImmersiveMode() },
                    onLeaveHud = { exitImmersiveMode() }
                )
            }
        }
    }

    fun enterImmersiveMode() {
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    fun exitImmersiveMode() {
        insetsController.show(WindowInsetsCompat.Type.systemBars())
    }
}
