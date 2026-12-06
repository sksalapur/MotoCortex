package com.motocortex

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.compose.rememberNavController
import com.motocortex.app.navigation.MotoCortexNavHost
import com.motocortex.app.navigation.Routes
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.trip.SensorFusionManager
import com.motocortex.ui.theme.MotoCortexTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Main entry point for MotoCortex.
 *
 * Configured for riding-mode HUD usage:
 * - FLAG_KEEP_SCREEN_ON — prevents display from sleeping during a ride
 * - Edge-to-edge rendering under system bars
 * - Immersive mode is managed per-screen (HUD only) to avoid
 *   interfering with system dialogs (e.g. Credential Manager)
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_DEBUG_DEMO_MODE = "debug_demo_mode"
        private const val EXTRA_DEBUG_START_ROUTE = "debug_start_route"
        private const val EXTRA_DEBUG_HUD_THEME = "debug_hud_theme"
    }

    @Inject
    lateinit var elm327Service: Elm327Service

    @Inject
    lateinit var derivedMetricsEngine: DerivedMetricsEngine

    @Inject
    lateinit var sensorFusionManager: SensorFusionManager

    private lateinit var insetsController: WindowInsetsControllerCompat

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keep screen awake while the HUD is active
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        var startRoute = Routes.HUD
        var debugHudTheme: String? = null
        if (BuildConfig.DEBUG) {
            if (intent?.getBooleanExtra(EXTRA_DEBUG_DEMO_MODE, false) == true) {
                elm327Service.startDebugDemoMode()
                derivedMetricsEngine.injectDebugDemoMetrics()
                sensorFusionManager.injectDebugDemoSensorData()
            }
            val requestedRoute = intent?.getStringExtra(EXTRA_DEBUG_START_ROUTE)
            if (!requestedRoute.isNullOrBlank()) {
                startRoute = requestedRoute
            }
            debugHudTheme = intent?.getStringExtra(EXTRA_DEBUG_HUD_THEME)
        }

        setContent {
            MotoCortexTheme {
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

    /** Hides system bars for full-screen HUD. */
    fun enterImmersiveMode() {
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** Shows system bars for Settings, Diagnostics, etc. */
    fun exitImmersiveMode() {
        insetsController.show(WindowInsetsCompat.Type.systemBars())
    }
}
