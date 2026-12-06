package com.motocortex.app.navigation

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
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
import com.motocortex.ui.theme.LiquidGlassBox
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.liquidGlass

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
    val cfg = LocalConfiguration.current
    val isLandscape = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val dockHeight = if (isLandscape) 48.dp else 58.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, colors.canvas.copy(alpha = 0.85f))
                )
            )
            .navigationBarsPadding()
            .padding(
                horizontal = if (isLandscape) 48.dp else 18.dp,
                vertical = if (isLandscape) 4.dp else 8.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(dockHeight),
            cornerRadius = 28.dp,
            borderColor = colors.accent.copy(alpha = if (colors.isDaylight) 0.40f else 0.35f),
            backdropBlur = true
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dockHeight)
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                navTabs.forEach { tab ->
                    val isSelected = currentRoute == tab.route
                    val scale by animateFloatAsState(
                        targetValue = if (isSelected) 1.07f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = 0.68f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "dockScale_${tab.route}"
                    )
                    val interaction = remember { MutableInteractionSource() }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(dockHeight - 10.dp)
                            .padding(horizontal = 2.dp)
                            .scale(scale)
                            .then(
                                if (isSelected) {
                                    Modifier.liquidGlass(
                                        cornerRadius = 22.dp,
                                        borderColor = colors.accent.copy(alpha = 0.55f),
                                        tintColor = colors.accent,
                                        surfaceAlpha = if (colors.isDaylight) 0.90f else 0.24f,
                                        enableGlow = true
                                    )
                                } else {
                                    Modifier.clip(RoundedCornerShape(22.dp))
                                }
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null
                            ) {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HUD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLandscape) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (isSelected) colors.accent else colors.dimInk,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = tab.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.accent else colors.dimInk
                                )
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (isSelected) colors.accent else colors.dimInk,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = tab.label,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.accent else colors.dimInk
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
