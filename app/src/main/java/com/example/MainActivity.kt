package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ui.GeoScattoViewModel
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.PhotoDetailScreen
import com.example.ui.theme.GeoScattoTheme
import com.example.widget.GeoScattoWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

@Serializable
data object MapRoute

@Serializable
data object CameraRoute

@Serializable
data object GalleryRoute

@Serializable
data class PhotoDetailRoute(val photoUri: String)

private data class TopLevelNavItem(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    private val widgetDestinationRequest = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as GeoScattoApp).container
        widgetDestinationRequest.value = intent?.getStringExtra(GeoScattoWidgetProvider.EXTRA_START_DESTINATION)

        setContent {
            GeoScattoTheme {
                val viewModel: GeoScattoViewModel = viewModel(
                    factory = GeoScattoViewModel.Factory(appContainer)
                )
                val pendingDest by widgetDestinationRequest.collectAsStateWithLifecycle()
                GeoScattoRoot(
                    viewModel = viewModel,
                    pendingDestination = pendingDest,
                    onConsumeDestination = { widgetDestinationRequest.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetDestinationRequest.value = intent.getStringExtra(GeoScattoWidgetProvider.EXTRA_START_DESTINATION)
    }
}

@Composable
fun GeoScattoRoot(
    viewModel: GeoScattoViewModel,
    pendingDestination: String? = null,
    onConsumeDestination: () -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }

    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        viewModel.onDriveAuthorizationResult(
            data = activityResult.data,
            resultCode = activityResult.resultCode,
            activity = context.findActivity()
        )
    }

    LaunchedEffect(Unit) {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) {
            viewModel.onLocationPermissionResult(true)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.driveAuthConsentPending.collect { pendingIntent ->
            driveConsentLauncher.launch(
                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val navItems = remember {
        listOf(
            TopLevelNavItem(
                route = MapRoute,
                labelRes = R.string.nav_map,
                selectedIcon = Icons.Filled.Map,
                unselectedIcon = Icons.Outlined.Map,
                testTag = "nav_map"
            ),
            TopLevelNavItem(
                route = CameraRoute,
                labelRes = R.string.nav_camera,
                selectedIcon = Icons.Filled.CameraAlt,
                unselectedIcon = Icons.Outlined.CameraAlt,
                testTag = "nav_camera"
            ),
            TopLevelNavItem(
                route = GalleryRoute,
                labelRes = R.string.nav_gallery,
                selectedIcon = Icons.Filled.PhotoLibrary,
                unselectedIcon = Icons.Outlined.PhotoLibrary,
                testTag = "nav_gallery"
            )
        )
    }

    val isDetailScreen = currentDestination?.hasRoute<PhotoDetailRoute>() == true

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(pendingDestination) {
        if (pendingDestination != null) {
            val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (fine || coarse) {
                viewModel.onLocationPermissionResult(true)
                viewModel.refreshRealLocation()
            }
        }
        when (pendingDestination) {
            GeoScattoWidgetProvider.DEST_CAMERA -> {
                navigateTopLevel(CameraRoute)
                onConsumeDestination()
            }
            GeoScattoWidgetProvider.DEST_MAP -> {
                navigateTopLevel(MapRoute)
                onConsumeDestination()
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useRail && !isDetailScreen) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        navItems.forEach { item ->
                            val selected = when (item.route) {
                                MapRoute -> currentDestination?.hasRoute<MapRoute>() == true
                                CameraRoute -> currentDestination?.hasRoute<CameraRoute>() == true
                                GalleryRoute -> currentDestination?.hasRoute<GalleryRoute>() == true
                                else -> false
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag)
                            )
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
                if (useRail && !isDetailScreen) {
                    NavigationRail {
                        navItems.forEach { item ->
                            val selected = when (item.route) {
                                MapRoute -> currentDestination?.hasRoute<MapRoute>() == true
                                CameraRoute -> currentDestination?.hasRoute<CameraRoute>() == true
                                GalleryRoute -> currentDestination?.hasRoute<GalleryRoute>() == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = MapRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<MapRoute> {
                        MapScreen(
                            viewModel = viewModel,
                            onNavigateToCamera = { navigateTopLevel(CameraRoute) },
                            onOpenPhotoDetail = { photoUri ->
                                navController.navigate(PhotoDetailRoute(photoUri))
                            }
                        )
                    }
                    composable<CameraRoute> {
                        CameraScreen(
                            viewModel = viewModel,
                            onOpenPhotoDetail = { photoUri ->
                                navController.navigate(PhotoDetailRoute(photoUri))
                            }
                        )
                    }
                    composable<GalleryRoute> {
                        GalleryScreen(
                            viewModel = viewModel,
                            onOpenPhotoDetail = { photoUri ->
                                navController.navigate(PhotoDetailRoute(photoUri))
                            },
                            onNavigateToCamera = { navigateTopLevel(CameraRoute) }
                        )
                    }
                    composable<PhotoDetailRoute> { backStack ->
                        val args = backStack.toRoute<PhotoDetailRoute>()
                        PhotoDetailScreen(
                            photoUriString = args.photoUri,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onShowOnMap = { point ->
                                viewModel.centerCameraOn(point, zoom = 16.5)
                                navController.popBackStack()
                                navigateTopLevel(MapRoute)
                            }
                        )
                    }
                }
            }
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
