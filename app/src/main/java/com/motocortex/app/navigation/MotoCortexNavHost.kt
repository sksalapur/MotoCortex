package com.motocortex.app.navigation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.motocortex.feature.diagnostics.DiagnosticsScreen
import com.motocortex.feature.health.EngineHealthScreen
import com.motocortex.feature.hud.HudScreen
import com.motocortex.feature.performance.PerformanceLabScreen
import com.motocortex.feature.profile.GearCalibrationScreen
import com.motocortex.feature.profile.ProfileSetupWizard
import com.motocortex.feature.service.ServiceLogScreen
import com.motocortex.feature.settings.CalibrateMountScreen
import com.motocortex.feature.settings.DevicePickerScreen
import com.motocortex.feature.settings.SettingsScreen
import com.motocortex.feature.trip.PostRideSummaryScreen
import com.motocortex.feature.trip.RiderScoreScreen
import com.motocortex.feature.trip.TripHistoryScreen
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.theme.LocalCockpitColors

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val navTabs = listOf(
    NavTab(Routes.HUD, "HUD", MotoIcons.HudGauge),
    NavTab(Routes.DIAGNOSTICS, "DTCs", MotoIcons.Diagnostics),
    NavTab(Routes.TRIP, "Trips", MotoIcons.TripsRoute),
    NavTab(Routes.SETTINGS, "Settings", MotoIcons.SettingsGear)
)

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
    Routes.CALIBRATE_MOUNT,
    Routes.PERFORMANCE_LAB,
    Routes.SERVICE_LOG,
    Routes.RIDER_SCORE
)

@Composable
fun MotoCortexNavHost(
    navController: NavHostController,
    startRoute: String = Routes.HUD,
    debugHudTheme: String? = null,
    onEnterHud: () -> Unit = {},
    onLeaveHud: () -> Unit = {}
) {
    val colors = LocalCockpitColors.current
    val resolvedStartRoute = if (startRoute in supportedStartRoutes || startRoute.startsWith("post_ride_summary/")) {
        startRoute
    } else {
        Routes.HUD
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomNav = currentRoute in bottomNavRoutes

    LaunchedEffect(currentRoute) {
        if (currentRoute == Routes.HUD) {
            onEnterHud()
        } else {
            onLeaveHud()
        }
    }

    Scaffold(
        containerColor = colors.canvas,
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

            composable(Routes.TRIP) {
                TripHistoryScreen(
                    onNavigateToSummary = { tripId ->
                        navController.navigate(Routes.postRideSummary(tripId))
                    },
                    onNavigateToPerformanceLab = {
                        navController.navigate(Routes.PERFORMANCE_LAB)
                    },
                    onNavigateToServiceLog = {
                        navController.navigate(Routes.SERVICE_LOG)
                    },
                    onNavigateToRiderScore = {
                        navController.navigate(Routes.RIDER_SCORE)
                    }
                )
            }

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
                    },
                    onNavigateToServiceLog = {
                        navController.navigate(Routes.SERVICE_LOG)
                    },
                    onNavigateToPerformanceLab = {
                        navController.navigate(Routes.PERFORMANCE_LAB)
                    }
                )
            }

            composable(Routes.PROFILE_SETUP) {
                ProfileSetupWizard(
                    onComplete = { navController.popBackStack() }
                )
            }

            composable(Routes.GEAR_CALIBRATION) {
                GearCalibrationScreen(
                    onComplete = { navController.popBackStack() }
                )
            }

            composable(Routes.CALIBRATE_MOUNT) {
                CalibrateMountScreen(
                    onComplete = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.POST_RIDE_SUMMARY,
                arguments = listOf(navArgument("tripId") { defaultValue = "" })
            ) {
                PostRideSummaryScreen(
                    onDismiss = {
                        navController.popBackStack(Routes.HUD, inclusive = false)
                    },
                    onNavigateToRiderTrends = {
                        navController.navigate(Routes.RIDER_SCORE)
                    }
                )
            }

            composable(Routes.PERFORMANCE_LAB) {
                PerformanceLabScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.SERVICE_LOG) {
                ServiceLogScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.RIDER_SCORE) {
                RiderScoreScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTripSummary = { tripId ->
                        navController.navigate(Routes.postRideSummary(tripId))
                    }
                )
            }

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
    val colors = LocalCockpitColors.current
    androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = colors.hairlineBorder, thickness = 1.dp)
        NavigationBar(
            containerColor = colors.surface,
            contentColor = colors.subInk
        ) {
            navTabs.forEach { tab ->
                val isSelected = currentRoute == tab.route

                NavigationBarItem(
                    selected = isSelected,
                    onClick = {
                        if (currentRoute != tab.route) {
                            navController.navigate(tab.route) {
                                popUpTo(Routes.HUD) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (isSelected) colors.accent else colors.dimInk,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) colors.accent else colors.dimInk
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = colors.accent.copy(alpha = 0.14f)
                    )
                )
            }
        }
    }
}
