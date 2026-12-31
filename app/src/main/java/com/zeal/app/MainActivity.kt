package com.zeal.app

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.zeal.app.domain.shortcuts.ShortcutLauncher
import com.zeal.app.domain.shortcuts.ShortcutTarget
import com.zeal.app.permissions.HardwarePermissionsRequester
import com.zeal.app.ui.GuestKeys
import com.zeal.app.ui.navigation.Screen
import com.zeal.app.ui.navigation.bottomNavItems
import com.zeal.app.ui.screens.AboutScreen
import com.zeal.app.ui.screens.AppSettings
import com.zeal.app.ui.screens.AppShortcutsScreen
import com.zeal.app.ui.screens.CatalogScreen
import com.zeal.app.ui.screens.CreateInstanceScreen
import com.zeal.app.ui.screens.HomeScreen
import com.zeal.app.ui.screens.InstanceDetailScreen
import com.zeal.app.ui.screens.LicenseDetailScreen
import com.zeal.app.ui.screens.LicensesScreen
import com.zeal.app.ui.screens.LimitsScreen
import com.zeal.app.ui.screens.DownloadsScreen
import com.zeal.app.ui.screens.MonitorScreen
import com.zeal.app.ui.screens.ROMDetailScreen
import com.zeal.app.ui.screens.ROMsScreen
import com.zeal.app.ui.screens.GsiImportDialog
import com.zeal.app.ui.screens.RawImageImportDialog
import com.zeal.app.ui.screens.SettingsScreen
import com.zeal.app.ui.screens.VMDisplayScreen
import com.zeal.app.ui.theme.WayondroidTheme
import com.zeal.app.ui.viewmodel.AboutViewModel
import com.zeal.app.ui.viewmodel.CatalogViewModel
import com.zeal.app.ui.viewmodel.DownloadsViewModel
import com.zeal.app.ui.viewmodel.HomeViewModel
import com.zeal.app.ui.viewmodel.ROMsViewModel
import com.zeal.app.ui.viewmodel.SettingsViewModel
import com.zeal.app.ui.viewmodel.ShizukuViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var shortcutLauncher: ShortcutLauncher

    private var pendingRoute by mutableStateOf<String?>(null)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        GuestKeys.handler?.invoke(event) == true || super.dispatchKeyEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShortcutIntent(intent)
        setContent {
            val settingsVm: SettingsViewModel = hiltViewModel()
            val settings by settingsVm.settings.collectAsStateWithLifecycle()

            LaunchedEffect(settings.keepScreenOn) {
                if (settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            WayondroidTheme(dynamicColor = settings.dynamicColor) {
                HardwarePermissionsRequester(activity = this@MainActivity)
                WayondroidApp(
                    settings = settings,
                    onSettingsChange = { settingsVm.update(it) },
                    pendingRoute = pendingRoute,
                    onRouteHandled = { pendingRoute = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    // A tap on a home-screen shortcut: start the instance, open the app in it, and show the guest screen
    private fun handleShortcutIntent(intent: Intent?) {
        if (intent?.action != ShortcutTarget.ACTION_LAUNCH_APP) return
        val target = ShortcutTarget.fromExtras(
            intent.getStringExtra(ShortcutTarget.EXTRA_INSTANCE_ID),
            intent.getStringExtra(ShortcutTarget.EXTRA_PACKAGE),
        ) ?: return
        lifecycleScope.launch {
            val route = shortcutLauncher.prepare(target)
            if (route != null) {
                pendingRoute = route
            } else {
                Toast.makeText(this@MainActivity, "That instance no longer exists", Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Composable
fun WayondroidApp(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, pendingRoute: String?, onRouteHandled: () -> Unit) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    // The guest screen draws edge to edge, so the Scaffold must not reserve space for the system bars there
    val immersive = backStackEntry?.destination?.route == Screen.VMDisplay.route

    LaunchedEffect(pendingRoute) {
        val route = pendingRoute ?: return@LaunchedEffect
        navController.navigate(route) { launchSingleTop = true }
        onRouteHandled()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = if (immersive) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        bottomBar = { VineBottomNavBar(navController) },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            // Each destination owns a Scaffold+TopAppBar that already consumes its own status/nav-bar insets; without consumeWindowInsets those get reserved a second time here, which is the empty gap at the top of every screen
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            enterTransition = { fadeIn() + slideInHorizontally { it / 8 } },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() + slideOutHorizontally { it / 8 } },
        ) {
            composable(Screen.Home.route) {
                val vm: HomeViewModel = hiltViewModel()
                val uiState by vm.uiState.collectAsStateWithLifecycle()
                HomeScreen(
                    instances = uiState.instances,
                    onLaunchInstance = { instance ->
                        vm.launchInstance(instance)
                        navController.navigate(Screen.VMDisplay.createRoute(instance.id))
                    },
                    onConnectInstance = { instance ->
                        navController.navigate(Screen.VMDisplay.createRoute(instance.id))
                    },
                    onStopInstance = vm::stopInstance,
                    onRestartInstance = vm::restartInstance,
                    notice = uiState.notice,
                    onNoticeShown = vm::clearNotice,
                    onInstanceDetail = { navController.navigate(Screen.InstanceDetail.createRoute(it.id)) },
                    onDeleteInstance = vm::deleteInstance,
                    onGetAndroid = {
                        navController.navigate(Screen.Catalog.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.ROMs.route) {
                val vm: ROMsViewModel = hiltViewModel()
                val uiState by vm.uiState.collectAsStateWithLifecycle()
                val importError by vm.importError.collectAsStateWithLifecycle()
                val rawImport by vm.rawImport.collectAsStateWithLifecycle()
                val gsiImport by vm.gsiImport.collectAsStateWithLifecycle()
                RawImageImportDialog(
                    state = rawImport,
                    onPickSystem = vm::pickSystemImage,
                    onPickVendor = vm::pickVendorImage,
                    onClearVendor = vm::clearVendorImage,
                    onRemoveOriginals = vm::setRemoveOriginals,
                    onAutoVendor = vm::setRawAutoVendor,
                    onStart = vm::startRawImport,
                    onClose = vm::closeRawImport,
                )
                GsiImportDialog(
                    state = gsiImport,
                    onPickSystem = vm::pickGsiSystem,
                    onPickSaved = vm::pickSavedGsi,
                    onPickVendor = vm::pickGsiVendor,
                    onClearVendor = vm::clearGsiVendor,
                    onPickManifest = vm::pickGsiManifest,
                    onName = vm::setGsiName,
                    onAndroidVersion = vm::setGsiAndroidVersion,
                    onApiLevel = vm::setGsiApiLevel,
                    onAbis = vm::setGsiAbis,
                    onDescription = vm::setGsiDescription,
                    onAutoVendor = vm::setGsiAutoVendor,
                    onStart = vm::startGsiImport,
                    onClose = vm::closeGsiImport,
                )
                ROMsScreen(
                    uiState = uiState,
                    onRefresh = vm::refresh,
                    onAutoVendorChange = vm::setAutoVendor,
                    onDownload = vm::download,
                    onPause = vm::pause,
                    onResume = vm::resume,
                    onOpenInstalled = { navController.navigate(Screen.ROMDetail.createRoute(it.id)) },
                    onDeleteImage = vm::delete,
                    onImportRom = vm::importLocalRom,
                    onImportSystemImage = vm::openRawImport,
                    onImportGsi = vm::openGsiImport,
                    onMakeGsiBox = vm::openGsiImportFor,
                    onDownloadGsi = vm::downloadGsi,
                    onPauseGsi = vm::pauseGsi,
                    onResumeGsi = vm::resumeGsi,
                    importError = importError,
                    onImportErrorShown = vm::clearImportError,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.Catalog.route) {
                val vm: CatalogViewModel = hiltViewModel()
                val uiState by vm.uiState.collectAsStateWithLifecycle()
                val runState by vm.runState.collectAsStateWithLifecycle()
                val autoVendor by vm.autoVendor.collectAsStateWithLifecycle()
                CatalogScreen(
                    uiState = uiState,
                    runState = runState,
                    autoVendor = autoVendor,
                    onAutoVendorChange = vm::setAutoVendor,
                    onQuickRun = vm::quickRunLineage,
                    onPause = vm::pause,
                    onResume = vm::resume,
                    onCancel = vm::cancel,
                    onReload = vm::load,
                    onOpenRoms = { navController.navigate(Screen.ROMs.route) },
                    onClearError = vm::clearError,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.Monitor.route) {
                MonitorScreen(modifier = Modifier.fillMaxSize())
            }

            composable(Screen.Settings.route) {
                val shizukuVm: ShizukuViewModel = hiltViewModel()
                val shizukuStatus by shizukuVm.status.collectAsStateWithLifecycle()
                val probeState by shizukuVm.probeState.collectAsStateWithLifecycle()
                SettingsScreen(
                    settings = settings,
                    onSettingsChange = onSettingsChange,
                    onAboutClick = { navController.navigate(Screen.About.route) },
                    onLimitsClick = { navController.navigate(Screen.Limits.route) },
                    onOpenShortcuts = { navController.navigate(Screen.AppShortcuts.route) },
                    onOpenDownloads = { navController.navigate(Screen.Downloads.route) },
                    shizukuStatus = shizukuStatus,
                    onRequestShizukuPermission = shizukuVm::requestPermission,
                    probeState = probeState,
                    onRunProbe = shizukuVm::runProbe,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.Downloads.route) {
                val dlVm: DownloadsViewModel = hiltViewModel()
                val items by dlVm.items.collectAsStateWithLifecycle()
                val freeBytes by dlVm.freeBytes.collectAsStateWithLifecycle()
                DownloadsScreen(
                    items = items,
                    freeBytes = freeBytes,
                    onBack = { navController.popBackStack() },
                    onPause = dlVm::pause,
                    onResume = dlVm::resume,
                    onRetry = dlVm::retry,
                    onRemove = dlVm::remove,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.AppShortcuts.route) {
                AppShortcutsScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.Limits.route) {
                LimitsScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.About.route) {
                val vm: AboutViewModel = hiltViewModel()
                AboutScreen(
                    sections = vm.sections,
                    onBack = { navController.popBackStack() },
                    onLicenses = { navController.navigate(Screen.Licenses.route) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.Licenses.route) {
                LicensesScreen(
                    onBack = { navController.popBackStack() },
                    onLibraryClick = { navController.navigate(Screen.LicenseDetail.createRoute(it)) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.LicenseDetail.route) { back ->
                val index = back.arguments?.getString("libraryIndex")?.toIntOrNull() ?: return@composable
                LicenseDetailScreen(
                    libraryIndex = index,
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Full-screen, no bottom bar: direct view into the running guest
            composable(Screen.VMDisplay.route) { back ->
                val id = back.arguments?.getString("instanceId") ?: return@composable
                VMDisplayScreen(
                    instanceId = id,
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Screen.Settings.route) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.InstanceDetail.route) { back ->
                val id = back.arguments?.getString("instanceId") ?: return@composable
                InstanceDetailScreen(
                    instanceId = id,
                    onBack = { navController.popBackStack() },
                    onLaunch = { navController.navigate(Screen.VMDisplay.createRoute(it)) },
                    onDeleted = { navController.popBackStack() },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.ROMDetail.route) { back ->
                val id = back.arguments?.getString("romId") ?: return@composable
                ROMDetailScreen(
                    romId = id,
                    onBack = { navController.popBackStack() },
                    onCreateInstance = { navController.navigate(Screen.CreateInstance.createRoute(it)) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            composable(Screen.CreateInstance.route) { back ->
                val id = back.arguments?.getString("romId") ?: return@composable
                CreateInstanceScreen(
                    romId = id,
                    onBack = { navController.popBackStack() },
                    onCreated = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Home.route) { inclusive = true }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun VineBottomNavBar(navController: NavController) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val current = navBackStackEntry?.destination

    // Only shown on the three bottom-nav destinations
    val showBar = bottomNavItems.any { item ->
        current?.hierarchy?.any { it.route == item.screen.route } == true
    }
    if (!showBar) return

    // Expressive floating pill bar: the active destination gets a filled pill,
    // a filled icon and a bold label; the others stay quiet outlined icons.
    Surface(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(34.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            bottomNavItems.forEach { item ->
                val selected = current?.hierarchy?.any { it.route == item.screen.route } == true
                val container by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    label = "navContainer",
                )
                val content by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "navContent",
                )
                Surface(
                    onClick = {
                        navController.navigate(item.screen.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    color = container,
                    contentColor = content,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label,
                        )
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
