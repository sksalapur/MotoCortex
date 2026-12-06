package com.motocortex

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.motocortex.ui.theme.MotoCortexTheme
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
                sensorFusionManager.injectDebugDemoSensorData()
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
            MotoCortexTheme(palette = cockpitConfig.hudPalette) {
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
