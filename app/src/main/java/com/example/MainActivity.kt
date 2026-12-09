package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.domain.model.ExecutionMode
import com.example.domain.safety.SafetyDependencyChecker
import com.example.ui.components.ExecutionResultDialog
import com.example.ui.components.OperationConfirmationDialog
import com.example.ui.screens.AppDetailScreen
import com.example.ui.screens.AppListScreen
import com.example.ui.screens.FsReferenceScreen
import com.example.ui.screens.RecoveryGeneratorScreen
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.SysRootTheme
import com.example.ui.viewmodel.SysRootViewModel

private const val ROUTE_APPS = "apps"
private const val ROUTE_APP_DETAIL = "app_detail/{packageName}"
private const val ROUTE_PATH_MAP = "path_map"
private const val ROUTE_RESCUE = "rescue"

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topLevelDestinations = listOf(
    TopLevelDestination(
        route = ROUTE_APPS,
        labelRes = R.string.nav_apps,
        selectedIcon = Icons.Filled.Apps,
        unselectedIcon = Icons.Outlined.Apps,
        testTag = "nav_tab_apps"
    ),
    TopLevelDestination(
        route = ROUTE_PATH_MAP,
        labelRes = R.string.nav_path_map,
        selectedIcon = Icons.Filled.FolderCopy,
        unselectedIcon = Icons.Outlined.FolderCopy,
        testTag = "nav_tab_path_map"
    ),
    TopLevelDestination(
        route = ROUTE_RESCUE,
        labelRes = R.string.nav_rescue,
        selectedIcon = Icons.Filled.Healing,
        unselectedIcon = Icons.Outlined.Healing,
        testTag = "nav_tab_rescue"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val viewModel: SysRootViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            SysRootTheme(darkTheme = uiState.darkTheme) {
                SysRootAppShell(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SysRootAppShell(viewModel: SysRootViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_APPS
    val isDetailRoute = currentRoute.startsWith("app_detail/")

    // SAF exporters for real flashable .zip and standalone .sh recovery scripts
    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { out ->
                viewModel.exportRecoveryZipToStream(out)
            }
        }
    }

    val exportShLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/x-shellscript")
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { out ->
                viewModel.exportStandaloneScriptToStream(out)
            }
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.showMessage("Copied $label to clipboard")
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Global Safety-Gated Confirmation Dialog
    uiState.pendingPlan?.let { plan ->
        OperationConfirmationDialog(
            plan = plan,
            safetyReport = uiState.pendingPlanSafetyReport,
            isRootAvailable = uiState.rootEnv.isRootAvailable,
            onConfirmExecute = { viewModel.executePendingPlan() },
            onCopyScript = { script -> copyToClipboard("shell plan", script) },
            onOpenRecoveryGenerator = { navigateTopLevel(ROUTE_RESCUE) },
            onDismiss = { viewModel.dismissPendingPlan() }
        )
    }

    // Global Execution Output Dialog
    uiState.latestExecutionResult?.let { result ->
        ExecutionResultDialog(
            result = result,
            onDismiss = { viewModel.dismissExecutionResult() }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (!isDetailRoute) {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                                    modifier = Modifier.padding(start = 8.dp)
                                ) {
                                    Text(
                                        text = "A17 • HOS4",
                                        style = MonoBadgeStyle,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.toggleTheme() },
                                modifier = Modifier.testTag("toggle_theme_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                    contentDescription = "Toggle theme"
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                }
            },
            bottomBar = {
                if (!useNavigationRail && !isDetailRoute) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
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
                if (useNavigationRail && !isDetailRoute) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_APPS
                    ) {
                        composable(ROUTE_APPS) {
                            AppListScreen(
                                uiState = uiState,
                                loadIcon = { viewModel.getAppIcon(it) },
                                onSearchChanged = viewModel::onSearchQueryChanged,
                                onFilterSelected = viewModel::onFilterSelected,
                                onSortSelected = viewModel::onSortSelected,
                                onRefresh = viewModel::refreshAll,
                                onToggleExecutionMode = {
                                    val next = if (uiState.executionMode == ExecutionMode.SYSTEMLESS_OVERLAY) {
                                        ExecutionMode.DIRECT_RW_MOUNT
                                    } else {
                                        ExecutionMode.SYSTEMLESS_OVERLAY
                                    }
                                    viewModel.setExecutionMode(next)
                                },
                                onAppClick = { app ->
                                    viewModel.inspectAppPaths(app.packageName)
                                    navController.navigate("app_detail/${Uri.encode(app.packageName)}")
                                }
                            )
                        }

                        composable(
                            route = ROUTE_APP_DETAIL,
                            arguments = listOf(navArgument("packageName") { type = NavType.StringType })
                        ) { entry ->
                            val pkgName = entry.arguments?.getString("packageName").orEmpty()
                            val app = uiState.allApps.firstOrNull { it.packageName == pkgName }

                            LaunchedEffect(pkgName) {
                                if (uiState.selectedPackageName != pkgName) {
                                    viewModel.inspectAppPaths(pkgName)
                                }
                            }

                            if (app != null) {
                                val report = uiState.safetyReports[app.packageName]
                                    ?: SafetyDependencyChecker.analyze(app, uiState.allApps)
                                AppDetailScreen(
                                    app = app,
                                    pathMap = uiState.selectedPathMap?.takeIf { it.packageName == app.packageName },
                                    safetyReport = report,
                                    isInspectingPaths = uiState.isInspectingPaths,
                                    createBackupBeforeOps = uiState.createBackupBeforeOps,
                                    drawable = remember(app.packageName) { viewModel.getAppIcon(app.packageName) },
                                    onBack = { navController.popBackStack() },
                                    onToggleBackupBeforeOps = viewModel::setCreateBackupBeforeOps,
                                    onUninstallPurge = { viewModel.prepareUninstallPurge(app) },
                                    onConvertToUser = { viewModel.prepareConvertSystemToUser(app) },
                                    onConvertToSystem = { dest -> viewModel.prepareConvertUserToSystem(app, dest) },
                                    onPromoteUpdate = { viewModel.preparePromoteUpdate(app) },
                                    onOpenRescueGenerator = { navigateTopLevel(ROUTE_RESCUE) },
                                    onCopyPath = { p -> copyToClipboard("path", p) }
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Package not found: $pkgName")
                                }
                            }
                        }

                        composable(ROUTE_PATH_MAP) {
                            FsReferenceScreen(
                                mountInfos = uiState.rootEnv.mountInfos,
                                onCopyPath = { p -> copyToClipboard("path pattern", p) }
                            )
                        }

                        composable(ROUTE_RESCUE) {
                            RecoveryGeneratorScreen(
                                options = uiState.recoveryOptions,
                                bundle = uiState.recoveryBundle,
                                backups = uiState.backups,
                                executionLogs = uiState.executionLogs,
                                onUpdateOptions = viewModel::updateRecoveryOptions,
                                onToggleBackupPackage = viewModel::toggleBackupPackageForRecovery,
                                onExportFlashableZip = {
                                    exportZipLauncher.launch(uiState.recoveryBundle.suggestedZipFileName)
                                },
                                onExportStandaloneSh = {
                                    exportShLauncher.launch(uiState.recoveryBundle.suggestedShFileName)
                                },
                                onCopyScript = { script -> copyToClipboard("recovery script", script) }
                            )
                        }
                    }

                    if (uiState.isExecutingOperation) {
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
