package com.motocortex.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.motocortex.feature.diagnostics.DiagnosticsScreen
import com.motocortex.feature.health.EngineHealthScreen
import com.motocortex.feature.hud.HudScreen
import com.motocortex.feature.profile.GearCalibrationScreen
import com.motocortex.feature.profile.ProfileSetupWizard
import com.motocortex.feature.settings.CalibrateMountScreen
import com.motocortex.feature.settings.DevicePickerScreen
import com.motocortex.feature.settings.SettingsScreen
import com.motocortex.feature.trip.PostRideSummaryScreen
import com.motocortex.feature.trip.TripHistoryScreen
import androidx.navigation.navArgument
import com.motocortex.ui.theme.DarkBackground
import com.motocortex.ui.theme.PrimaryCyan
import com.motocortex.ui.theme.SurfaceDark
import com.motocortex.ui.theme.TextDim
import com.motocortex.ui.theme.TextSecondary

/**
 * Top-level navigation host for MotoCortex.
 *
 * Provides a bottom navigation bar with four tabs:
 * - HUD (riding dashboard)
 * - Diagnostics (DTC scanner)
 * - Trips (placeholder)
 * - Settings (real)
 *
 * The bottom nav is hidden on the HUD screen for maximum screen real estate
 * during riding. Sub-screens (DevicePicker, ProfileSetup, GearCalibration) have no bottom nav.
 */

/** Bottom nav tab definitions. */
private data class NavTab(
    val route: String,
    val label: String,
    val icon: String
)

private val navTabs = listOf(
    NavTab(Routes.HUD, "HUD", "⬡"),
    NavTab(Routes.DIAGNOSTICS, "DTCs", "⚙"),
    NavTab(Routes.TRIP, "Trips", "▶"),
    NavTab(Routes.SETTINGS, "Settings", "☰")
)

/** Routes where the bottom navigation bar is visible. */
private val bottomNavRoutes = setOf(
    Routes.HUD, Routes.DIAGNOSTICS, Routes.TRIP, Routes.SETTINGS
)

private val supportedStartRoutes = setOf(
    Routes.HUD,
    Routes.HEALTH,
    Routes.DIAGNOSTICS,
    Routes.TRIP,
    Routes.SETTINGS,
    Routes.DEVICE_PICKER,
    Routes.PROFILE_SETUP,
    Routes.GEAR_CALIBRATION,
    Routes.CALIBRATE_MOUNT
)

@Composable
fun MotoCortexNavHost(
    navController: NavHostController,
    startRoute: String = Routes.HUD,
    debugHudTheme: String? = null,
    onEnterHud: () -> Unit = {},
    onLeaveHud: () -> Unit = {}
) {
    val resolvedStartRoute = if (startRoute in supportedStartRoutes) startRoute else Routes.HUD
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomNav = currentRoute in bottomNavRoutes

    // Toggle immersive mode based on current route
    LaunchedEffect(currentRoute) {
        if (currentRoute == Routes.HUD) {
            onEnterHud()
        } else {
            onLeaveHud()
        }
    }

    Scaffold(
        containerColor = DarkBackground,
        bottomBar = {
            if (showBottomNav) {
                MotoCortexBottomNav(
                    navController = navController,
                    currentRoute = currentRoute
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = resolvedStartRoute,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.HUD) {
                HudScreen(
                    onNavigateToDevicePicker = {
                        navController.navigate(Routes.DEVICE_PICKER)
                    },
                    onNavigateToDetail = {
                        navController.navigate(Routes.HEALTH)
                    },
                    onTripEnded = { tripId ->
                        navController.navigate(Routes.postRideSummary(tripId)) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Routes.DIAGNOSTICS) {
                DiagnosticsScreen()
            }

            composable(Routes.DEVICE_PICKER) {
                DevicePickerScreen()
            }

            // Trip History screen
            composable(Routes.TRIP) {
                TripHistoryScreen(
                    onNavigateToSummary = { tripId ->
                        navController.navigate(Routes.postRideSummary(tripId))
                    }
                )
            }

            // Real Settings screen
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onNavigateToProfileSetup = {
                        navController.navigate(Routes.PROFILE_SETUP)
                    },
                    onNavigateToGearCalibration = {
                        navController.navigate(Routes.GEAR_CALIBRATION)
                    },
                    onNavigateToCalibrateMount = {
                        navController.navigate(Routes.CALIBRATE_MOUNT)
                    }
                )
            }

            // Profile Setup Wizard
            composable(Routes.PROFILE_SETUP) {
                ProfileSetupWizard(
                    onComplete = { navController.popBackStack() }
                )
            }

            // Gear Calibration
            composable(Routes.GEAR_CALIBRATION) {
                GearCalibrationScreen(
                    onComplete = { navController.popBackStack() }
                )
            }

            // Phone Mount Calibration
            composable(Routes.CALIBRATE_MOUNT) {
                CalibrateMountScreen(
                    onComplete = { navController.popBackStack() }
                )
            }

            // Post-Ride Summary (navigated automatically when trip ends)
            composable(
                route = Routes.POST_RIDE_SUMMARY,
                arguments = listOf(navArgument("tripId") { defaultValue = "" })
            ) { backStackEntry ->
                val tripId = backStackEntry.arguments?.getString("tripId") ?: ""
                PostRideSummaryScreen(
                    onDismiss = {
                        navController.popBackStack(Routes.HUD, inclusive = false)
                    }
                )
            }

            // Engine Health detail screen (from HUD FAB or swipe)
            composable(Routes.HEALTH) {
                EngineHealthScreen(
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

@Composable
private fun MotoCortexBottomNav(
    navController: NavHostController,
    currentRoute: String?
) {
    NavigationBar(
        containerColor = SurfaceDark,
        contentColor = TextSecondary
    ) {
        navTabs.forEach { tab ->
            val isSelected = currentRoute == tab.route

            NavigationBarItem(
                selected = isSelected,
                onClick = {
                    if (currentRoute != tab.route) {
                        navController.navigate(tab.route) {
                            // Pop up to HUD to avoid building up a large back stack
                            popUpTo(Routes.HUD) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = {
                    Text(
                        text = tab.icon,
                        fontSize = 18.sp,
                        color = if (isSelected) PrimaryCyan else TextDim
                    )
                },
                label = {
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) PrimaryCyan else TextDim
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = PrimaryCyan.copy(alpha = 0.12f)
                )
            )
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = TextSecondary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            androidx.compose.foundation.layout.Spacer(
                modifier = Modifier.padding(8.dp)
            )
            Text(
                text = subtitle,
                color = TextDim,
                fontSize = 14.sp
            )
        }
    }
}
