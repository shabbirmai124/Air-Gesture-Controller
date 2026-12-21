package com.example

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.engine.GestureType
import com.example.ui.AirGestureUiState
import com.example.ui.GestureViewModel
import com.example.ui.components.AirPointerOverlay
import com.example.ui.screens.LabScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.TrackScreen
import com.example.ui.screens.TuneScreen
import com.example.ui.theme.AirGestureTheme
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SurfaceHigh
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.serialization.Serializable

@Serializable data object TrackRoute
@Serializable data object LabRoute
@Serializable data object MapRoute
@Serializable data object TuneRoute

private data class NavDestinationItem(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AirGestureTheme {
                val vm: GestureViewModel = viewModel()
                val uiState by vm.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(uiState.windowBrightness) {
                    val b = uiState.windowBrightness ?: return@LaunchedEffect
                    val lp = window.attributes
                    lp.screenBrightness = b.coerceIn(0.05f, 1.0f)
                    window.attributes = lp
                }

                LaunchedEffect(uiState.config.screenPrivacySecure) {
                    if (uiState.config.screenPrivacySecure) {
                        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                AirGestureAppShell(
                    uiState = uiState,
                    viewModel = vm,
                    onEnterPip = ::enterPipSafely
                )
            }
        }
    }

    private fun enterPipSafely() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(9, 16))
                .build()
            enterPictureInPictureMode(params)
        }
    }
}

@Composable
private fun AirGestureAppShell(
    uiState: AirGestureUiState,
    viewModel: GestureViewModel,
    onEnterPip: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val items = listOf(
        NavDestinationItem(TrackRoute, R.string.nav_track, Icons.Rounded.Videocam, Icons.Outlined.Videocam, "nav_track"),
        NavDestinationItem(LabRoute, R.string.nav_lab, Icons.Rounded.Science, Icons.Outlined.Science, "nav_lab"),
        NavDestinationItem(MapRoute, R.string.nav_map, Icons.Rounded.GridView, Icons.Outlined.GridView, "nav_map"),
        NavDestinationItem(TuneRoute, R.string.nav_tune, Icons.Rounded.Tune, Icons.Outlined.Tune, "nav_tune")
    )

    fun navigateTo(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val isExpanded = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!isExpanded) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                        NavigationBar(
                            containerColor = SlateSurface,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            items.forEach { item ->
                                val selected = currentDest?.hasRoute(item.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTo(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(item.labelRes),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = TextPrimary,
                                        selectedTextColor = TextPrimary,
                                        indicatorColor = SurfaceHigh,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted
                                    ),
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = SlateSurface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        items.forEach { item ->
                            val selected = currentDest?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(item.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = TextPrimary,
                                    selectedTextColor = TextPrimary,
                                    indicatorColor = SurfaceHigh,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(HairlineBorder)
                    )
                }

                NavHost(
                    navController = navController,
                    startDestination = TrackRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<TrackRoute> {
                        TrackScreen(
                            uiState = uiState,
                            viewModel = viewModel,
                            isExpandedLayout = isExpanded,
                            onNavigateToLab = { navigateTo(LabRoute) },
                            onNavigateToMap = { navigateTo(MapRoute) },
                            onEnterPip = onEnterPip
                        )
                    }
                    composable<LabRoute> {
                        LabScreen(
                            uiState = uiState,
                            viewModel = viewModel,
                            isExpandedLayout = isExpanded
                        )
                    }
                    composable<MapRoute> {
                        MapScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                    }
                    composable<TuneRoute> {
                        TuneScreen(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                    }
                }
            }
        }

        val activePtrFrame = if (uiState.isLabActive || uiState.useSimInTrack) {
            uiState.latestSimFrame
        } else {
            uiState.latestCameraFrame
        }
        AirPointerOverlay(
            visible = uiState.isIndexPointerVisible,
            pointerX = uiState.screenPointerX,
            pointerY = uiState.screenPointerY,
            dwellProgress = uiState.screenPointerDwellProgress,
            isPointingPose = activePtrFrame?.stableGesture == GestureType.POINT ||
                activePtrFrame?.stableGesture == GestureType.FINGER_GUN,
            isClicking = activePtrFrame?.isPinchLatched == true,
            clickEventId = uiState.screenPointerClickEventId,
            lastClickLabel = uiState.screenPointerLastClickLabel
        )
    }
}
