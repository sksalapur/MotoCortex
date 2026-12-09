package com.motocortex.app.navigation

import android.content.res.Configuration
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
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
import com.motocortex.ui.components.FlatSelectionPill
import com.motocortex.ui.components.GlassPillMotion
import com.motocortex.ui.components.GlassSelectionPill
import com.motocortex.ui.components.MotoIcons
import com.motocortex.ui.components.PILL_GROW_HEIGHT
import com.motocortex.ui.components.pillPlacement
import com.motocortex.ui.theme.LiquidGlassMode
import com.motocortex.ui.theme.LocalAppBackdrop
import com.motocortex.ui.theme.LocalBottomDockClearance
import com.motocortex.ui.theme.LocalCockpitColors
import com.motocortex.ui.theme.LocalGlassExport
import com.motocortex.ui.theme.LocalLiquidGlassEnv
import com.motocortex.ui.theme.backdrop.Backdrop
import com.motocortex.ui.theme.backdrop.backdrops.emptyBackdrop
import com.motocortex.ui.theme.backdrop.backdrops.layerBackdrop
import com.motocortex.ui.theme.backdrop.backdrops.rememberLayerBackdrop
import com.motocortex.ui.theme.isGlassSupported
import com.motocortex.ui.theme.liquidGlassBackdrop
import kotlin.math.roundToInt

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
    val glassEnv = LocalLiquidGlassEnv.current
    val cfg = LocalConfiguration.current
    val isLandscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE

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

    val dockHeight = if (isLandscape) 48.dp else 58.dp
    val dockVerticalPad = if (isLandscape) 6.dp else 10.dp
    val navBarBottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockClearance = if (showBottomNav) dockHeight + dockVerticalPad * 2 + navBarBottomPad else 0.dp

    val useLayerCapture = glassEnv.effectiveMode != LiquidGlassMode.OFF && isGlassSupported()
    val backdropDraw: ContentDrawScope.() -> Unit = remember(colors.canvas) {
        {
            drawRect(colors.canvas)
            drawContent()
        }
    }
    val appBackdrop = rememberLayerBackdrop(onDraw = backdropDraw)
    val activeBackdrop: Backdrop = if (useLayerCapture) appBackdrop else emptyBackdrop()

    val safeSides = if (showBottomNav) {
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    } else {
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    }

    CompositionLocalProvider(
        LocalAppBackdrop provides activeBackdrop,
        LocalBottomDockClearance provides dockClearance
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
        ) {
            // Recorded full-screen content layer so scrolling lists & artwork pass cleanly
            // beneath the floating glass dock without any opaque bottom scrim.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (useLayerCapture) Modifier.layerBackdrop(appBackdrop) else Modifier)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = resolvedStartRoute,
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(safeSides))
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
                        DevicePickerScreen(
                            onBack = { navController.popBackStack() }
                        )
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

            if (showBottomNav) {
                MotoCortexBottomNav(
                    navController = navController,
                    currentRoute = currentRoute,
                    appBackdrop = activeBackdrop,
                    isLandscape = isLandscape,
                    dockHeight = dockHeight,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

private val DockGlassSpring: AnimationSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 400f)

@Composable
private fun MotoCortexBottomNav(
    navController: NavHostController,
    currentRoute: String?,
    appBackdrop: Backdrop,
    isLandscape: Boolean,
    dockHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val colors = LocalCockpitColors.current
    val glassEnv = LocalLiquidGlassEnv.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val haptics = LocalHapticFeedback.current
    val isRtl = layoutDirection == LayoutDirection.Rtl

    val selectedTabIndex = navTabs.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val currentSelectedTabIndex by rememberUpdatedState(selectedTabIndex)
    val currentNavigateToTab by rememberUpdatedState { idx: Int ->
        val target = navTabs.getOrNull(idx) ?: return@rememberUpdatedState
        if (currentRoute != target.route) {
            navController.navigate(target.route) {
                popUpTo(Routes.HUD) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val pill = remember { GlassPillMotion(coroutineScope, selectedTabIndex) }
    pill.reduceMotion = glassEnv.effectiveMode == LiquidGlassMode.OFF

    val glassPill = glassEnv.effectiveMode != LiquidGlassMode.OFF && isGlassSupported()
    val barGlass = rememberLayerBackdrop()
    val tabRow = rememberLayerBackdrop()

    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var lastHapticTab by remember { mutableIntStateOf(selectedTabIndex) }

    val tabCount = navTabs.size
    val tabSpacing = 4.dp
    val contentPadding = PaddingValues(4.dp)
    val tabSpacingPx = with(density) { tabSpacing.toPx() }
    val tabWidthPx = if (rowSize.width > 0 && tabCount > 0) {
        (rowSize.width - tabSpacingPx * (tabCount - 1)) / tabCount
    } else {
        0f
    }
    val tabStepPx = if (rowSize.width > 0 && tabCount > 0) {
        (rowSize.width + tabSpacingPx) / tabCount
    } else {
        0f
    }
    pill.stepDp = tabStepPx / density.density

    val currentTabStepPx by rememberUpdatedState(tabStepPx)
    val currentIsRtl by rememberUpdatedState(isRtl)

    val padLeftPx = with(density) { contentPadding.calculateLeftPadding(layoutDirection).toPx() }
    val padTopPx = with(density) { contentPadding.calculateTopPadding().toPx() }
    val padBottomPx = with(density) { contentPadding.calculateBottomPadding().toPx() }
    val rowHeightPx = rowSize.height.toFloat()
    val restSize = Size(tabWidthPx, rowHeightPx)
    val liftedHeightPx = rowHeightPx + padTopPx + padBottomPx + with(density) { PILL_GROW_HEIGHT.toPx() }
    val liftedSize = if (rowHeightPx > 0f) {
        Size(liftedHeightPx * tabWidthPx / rowHeightPx, liftedHeightPx)
    } else {
        restSize
    }
    val pillCenterInRow: (Float) -> Offset = { position ->
        val x = position * tabStepPx + tabWidthPx / 2f
        Offset(if (isRtl) rowSize.width - x else x, rowHeightPx / 2f)
    }
    val showPill = tabWidthPx > 0f

    LaunchedEffect(selectedTabIndex) {
        pill.animateTo(selectedTabIndex)
        lastHapticTab = selectedTabIndex
    }

    val barShape = remember { RoundedCornerShape(percent = 50) }
    val indicatorColor = if (colors.isDaylight) {
        lerp(Color.White, colors.accent, 0.16f).copy(alpha = 0.72f)
    } else {
        lerp(Color.White, colors.accent, 0.38f).copy(alpha = 0.18f)
    }
    val unselectedContentColor = if (colors.isDaylight) {
        colors.ink.copy(alpha = 0.65f)
    } else {
        Color.White.copy(alpha = 0.72f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                horizontal = if (isLandscape) 32.dp else 18.dp,
                vertical = if (isLandscape) 6.dp else 10.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        // Unclipped outer host allows the lifted lens pill to extend past the dock capsule's edges.
        Box(
            modifier = Modifier
                .widthIn(max = if (isLandscape) 520.dp else 440.dp)
                .fillMaxWidth()
                .height(dockHeight)
        ) {
            CompositionLocalProvider(LocalGlassExport provides barGlass) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .liquidGlassBackdrop(
                            shape = barShape,
                            backdrop = appBackdrop,
                            surfaceAlpha = if (colors.isDaylight) 0.56f else 0.44f,
                            borderColor = if (colors.isDaylight) {
                                Color.White.copy(alpha = 0.72f)
                            } else {
                                colors.accent.copy(alpha = 0.24f)
                            }
                        )
                        .padding(contentPadding)
                ) {
                    if (showPill && (!glassPill || pill.isFlat)) {
                        FlatSelectionPill(
                            color = indicatorColor,
                            modifier = Modifier
                                .matchParentSize()
                                .pillPlacement(
                                    center = { pillCenterInRow(pill.position) },
                                    size = { pill.liveSize(restSize, liftedSize) }
                                )
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(tabSpacing),
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { rowSize = it }
                            .then(if (glassPill) Modifier.layerBackdrop(tabRow) else Modifier)
                            .pointerInput(tabCount) {
                                var totalDrag = 0f
                                var dragStartIndex = currentSelectedTabIndex
                                var direction = 1f
                                var step = 0f
                                var holding = false
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        step = currentTabStepPx
                                        holding = step > 0f
                                        if (!holding) return@detectHorizontalDragGestures
                                        direction = if (currentIsRtl) -1f else 1f
                                        totalDrag = 0f
                                        dragStartIndex = currentSelectedTabIndex
                                        pill.startDrag()
                                    },
                                    onDragCancel = {
                                        if (holding) pill.release(currentSelectedTabIndex)
                                        holding = false
                                    },
                                    onDragEnd = {
                                        if (!holding) return@detectHorizontalDragGestures
                                        holding = false
                                        val absoluteIndexFloat = (dragStartIndex + totalDrag / step)
                                            .coerceIn(0f, navTabs.lastIndex.toFloat())
                                        val newIndex = absoluteIndexFloat.roundToInt()
                                        pill.release(newIndex)
                                        if (newIndex != currentSelectedTabIndex) {
                                            currentNavigateToTab(newIndex)
                                        }
                                    },
                                    onHorizontalDrag = { _, delta ->
                                        if (!holding) return@detectHorizontalDragGestures
                                        totalDrag += delta * direction
                                        val absoluteIndexFloat = (dragStartIndex + totalDrag / step)
                                            .coerceIn(0f, navTabs.lastIndex.toFloat())
                                        pill.dragTo(absoluteIndexFloat)

                                        val approxTab = absoluteIndexFloat.roundToInt()
                                        if (approxTab != lastHapticTab) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            lastHapticTab = approxTab
                                        }
                                    }
                                )
                            }
                    ) {
                        navTabs.forEachIndexed { idx, tab ->
                            val isSelected = idx == selectedTabIndex
                            val iconScale by animateFloatAsState(
                                targetValue = if (isSelected) 1.08f else 1f,
                                animationSpec = DockGlassSpring,
                                label = "dockTabScale_${tab.route}"
                            )
                            val interaction = remember { MutableInteractionSource() }
                            val contentTint = if (isSelected) colors.accent else unselectedContentColor

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(barShape)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null
                                    ) {
                                        currentNavigateToTab(idx)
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
                                            tint = contentTint,
                                            modifier = Modifier
                                                .size(17.dp)
                                                .graphicsLayer {
                                                    scaleX = iconScale
                                                    scaleY = iconScale
                                                }
                                        )
                                        Text(
                                            text = tab.label,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = contentTint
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
                                            tint = contentTint,
                                            modifier = Modifier
                                                .size(19.dp)
                                                .graphicsLayer {
                                                    scaleX = iconScale
                                                    scaleY = iconScale
                                                }
                                        )
                                        Text(
                                            text = tab.label,
                                            fontSize = 10.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = contentTint
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (glassPill && showPill && !pill.isFlat) {
                GlassSelectionPill(
                    motion = pill,
                    fillColor = indicatorColor,
                    page = appBackdrop,
                    barGlass = barGlass,
                    tabRow = tabRow,
                    modifier = Modifier
                        .matchParentSize()
                        .pillPlacement(
                            center = { pillCenterInRow(pill.position) + Offset(padLeftPx, padTopPx) },
                            size = { pill.liveSize(restSize, liftedSize) }
                        )
                )
            }
        }
    }
}
