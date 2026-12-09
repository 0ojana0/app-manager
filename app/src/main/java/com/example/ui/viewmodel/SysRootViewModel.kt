package com.example.ui.viewmodel

import android.app.Application
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.inventory.AppInventoryRepository
import com.example.data.root.RootShellExecutor
import com.example.data.root.SystemAppOperationPlanner
import com.example.domain.fs.HyperOsPathMapper
import com.example.domain.model.AppPathMap
import com.example.domain.model.BackupRecord
import com.example.domain.model.ExecutionMode
import com.example.domain.model.GeneratedRecoveryBundle
import com.example.domain.model.ManagedApp
import com.example.domain.model.OperationExecutionResult
import com.example.domain.model.OperationPlan
import com.example.domain.model.RecoveryOptions
import com.example.domain.model.RootEnvironment
import com.example.domain.model.SafetyReport
import com.example.domain.model.SafetyRiskTier
import com.example.domain.model.TargetSystemDestination
import com.example.domain.recovery.RecoveryScriptGenerator
import com.example.domain.recovery.RecoveryZipExporter
import com.example.domain.safety.SafetyDependencyChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

enum class AppFilter(val label: String) {
    ALL("All"),
    SYSTEM("System"),
    UPDATABLE_PROMOTE("Promotable"),
    PRIV_APP("Priv-App"),
    HYPEROS("HyperOS"),
    USER("User"),
    CRITICAL("Critical")
}

enum class AppSort(val label: String) {
    NAME("Name"),
    RISK_DESC("Highest Risk"),
    SIZE_DESC("APK Size"),
    PARTITION("Partition")
}

data class SysRootUiState(
    val rootEnv: RootEnvironment = RootEnvironment(),
    val executionMode: ExecutionMode = ExecutionMode.SYSTEMLESS_OVERLAY,
    val createBackupBeforeOps: Boolean = true,
    val isLoadingApps: Boolean = true,
    val allApps: List<ManagedApp> = emptyList(),
    val safetyReports: Map<String, SafetyReport> = emptyMap(),
    val searchQuery: String = "",
    val selectedFilter: AppFilter = AppFilter.SYSTEM,
    val sortOrder: AppSort = AppSort.NAME,
    val selectedPackageName: String? = null,
    val selectedPathMap: AppPathMap? = null,
    val isInspectingPaths: Boolean = false,
    val pendingPlan: OperationPlan? = null,
    val pendingPlanSafetyReport: SafetyReport? = null,
    val isExecutingOperation: Boolean = false,
    val latestExecutionResult: OperationExecutionResult? = null,
    val executionLogs: List<OperationExecutionResult> = emptyList(),
    val backups: List<BackupRecord> = emptyList(),
    val recoveryOptions: RecoveryOptions = RecoveryOptions(),
    val recoveryBundle: GeneratedRecoveryBundle = RecoveryScriptGenerator.generate(
        RecoveryOptions(),
        emptyList()
    ),
    val darkTheme: Boolean = true,
    val snackbarMessage: String? = null
) {
    val selectedApp: ManagedApp?
        get() = selectedPackageName?.let { pkg -> allApps.firstOrNull { it.packageName == pkg } }

    val filteredApps: List<ManagedApp>
        get() {
            val q = searchQuery.trim().lowercase()
            return allApps
                .asSequence()
                .filter { app ->
                    when (selectedFilter) {
                        AppFilter.ALL -> true
                        AppFilter.SYSTEM -> app.isSystemApp
                        AppFilter.UPDATABLE_PROMOTE -> app.canPromoteUpdate
                        AppFilter.PRIV_APP -> app.partition.isPrivileged
                        AppFilter.HYPEROS -> app.partition.isHyperOsSpecific ||
                            app.packageName.contains("miui") ||
                            app.packageName.contains("xiaomi") ||
                            app.packageName.contains("hyperos")
                        AppFilter.USER -> !app.isSystemApp
                        AppFilter.CRITICAL -> safetyReports[app.packageName]?.riskTier == SafetyRiskTier.CRITICAL_BOOTLOOP
                    }
                }
                .filter { app ->
                    q.isEmpty() ||
                        app.label.lowercase().contains(q) ||
                        app.packageName.lowercase().contains(q) ||
                        app.partition.label.lowercase().contains(q)
                }
                .let { seq ->
                    when (sortOrder) {
                        AppSort.NAME -> seq.sortedBy { it.label.lowercase() }
                        AppSort.RISK_DESC -> seq.sortedByDescending { safetyReports[it.packageName]?.riskScore ?: 0 }
                        AppSort.SIZE_DESC -> seq.sortedByDescending { it.apkSizeBytes }
                        AppSort.PARTITION -> seq.sortedWith(compareBy<ManagedApp> { it.partition.label }.thenBy { it.label.lowercase() })
                    }
                }
                .toList()
        }
}

class SysRootViewModel(application: Application) : AndroidViewModel(application) {

    private val inventoryRepo = AppInventoryRepository(application)
    private val rootExecutor = RootShellExecutor()
    private val iconCache = ConcurrentHashMap<String, Drawable?>()

    private val _uiState = MutableStateFlow(SysRootUiState())
    val uiState: StateFlow<SysRootUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun getAppIcon(packageName: String): Drawable? {
        return iconCache.getOrPut(packageName) { inventoryRepo.loadAppIcon(packageName) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }

            val env = rootExecutor.probeRootEnvironment()
            val apps = inventoryRepo.loadInstalledApps()
            val reports = withContext(Dispatchers.Default) {
                apps.associate { app ->
                    app.packageName to SafetyDependencyChecker.analyze(app, apps)
                }
            }
            val backups = if (env.isRootAvailable) {
                rootExecutor.listBackupRecordsAsRoot()
            } else {
                emptyList()
            }

            _uiState.update { state ->
                val targetLabel = "${env.osDisplay} (${if (env.hasErofsPartitions) "EROFS Super" else "Dynamic"})"
                val updatedRecOptions = state.recoveryOptions.copy(targetDeviceLabel = targetLabel)
                val updatedBundle = RecoveryScriptGenerator.generate(updatedRecOptions, backups)
                state.copy(
                    rootEnv = env,
                    isLoadingApps = false,
                    allApps = apps,
                    safetyReports = reports,
                    backups = backups,
                    recoveryOptions = updatedRecOptions,
                    recoveryBundle = updatedBundle
                )
            }

            // Re-inspect selected app if one is currently open
            _uiState.value.selectedPackageName?.let { inspectAppPaths(it) }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onFilterSelected(filter: AppFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun onSortSelected(sort: AppSort) {
        _uiState.update { it.copy(sortOrder = sort) }
    }

    fun setExecutionMode(mode: ExecutionMode) {
        _uiState.update { it.copy(executionMode = mode) }
    }

    fun setCreateBackupBeforeOps(enabled: Boolean) {
        _uiState.update { it.copy(createBackupBeforeOps = enabled) }
    }

    fun toggleTheme() {
        _uiState.update { it.copy(darkTheme = !it.darkTheme) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun inspectAppPaths(packageName: String) {
        viewModelScope.launch {
            val baseApp = _uiState.value.allApps.firstOrNull { it.packageName == packageName }
                ?: return@launch
            val primaryAbi = detectPrimaryAbi()

            // Immediately show baseline deterministic map so UI renders with zero latency
            val initialMap = HyperOsPathMapper.buildPathMap(
                app = baseApp,
                detectedUsers = listOf(0, 999),
                primaryAbi = primaryAbi
            )
            _uiState.update {
                it.copy(
                    selectedPackageName = packageName,
                    selectedPathMap = initialMap,
                    isInspectingPaths = true
                )
            }

            // If root is granted, enrich with exact hidden factory APK path (dumpsys), live user list, and stat sizes
            val env = _uiState.value.rootEnv
            if (env.isRootAvailable) {
                val users = rootExecutor.detectAndroidUsersAsRoot()
                val hiddenFactory = if (baseApp.canPromoteUpdate && baseApp.factorySourceDir == null) {
                    rootExecutor.resolveHiddenFactoryPathAsRoot(packageName)
                } else {
                    baseApp.factorySourceDir
                }

                val enrichedApp = if (hiddenFactory != null && hiddenFactory != baseApp.factorySourceDir) {
                    baseApp.copy(
                        factorySourceDir = hiddenFactory,
                        partition = HyperOsPathMapper.detectPartition(hiddenFactory)
                    )
                } else {
                    baseApp
                }

                val preliminaryMap = HyperOsPathMapper.buildPathMap(
                    app = enrichedApp,
                    detectedUsers = users,
                    primaryAbi = primaryAbi
                )
                val liveStats = rootExecutor.statPathsAsRoot(preliminaryMap.entries.map { it.path })
                val liveMap = HyperOsPathMapper.buildPathMap(
                    app = enrichedApp,
                    detectedUsers = users,
                    primaryAbi = primaryAbi,
                    pathStats = liveStats
                )

                _uiState.update { state ->
                    val updatedList = if (enrichedApp !== baseApp) {
                        state.allApps.map { if (it.packageName == packageName) enrichedApp else it }
                    } else {
                        state.allApps
                    }
                    state.copy(
                        allApps = updatedList,
                        selectedPathMap = liveMap,
                        isInspectingPaths = false
                    )
                }
            } else {
                _uiState.update { it.copy(isInspectingPaths = false) }
            }
        }
    }

    fun prepareUninstallPurge(app: ManagedApp) {
        val state = _uiState.value
        val pathMap = state.selectedPathMap?.takeIf { it.packageName == app.packageName }
            ?: HyperOsPathMapper.buildPathMap(app, primaryAbi = detectPrimaryAbi())
        val plan = SystemAppOperationPlanner.planUninstallSystemPurge(
            app = app,
            pathMap = pathMap,
            mode = state.executionMode,
            createBackupFirst = state.createBackupBeforeOps
        )
        val report = state.safetyReports[app.packageName]
            ?: SafetyDependencyChecker.analyze(app, state.allApps)
        _uiState.update { it.copy(pendingPlan = plan, pendingPlanSafetyReport = report) }
    }

    fun prepareConvertSystemToUser(app: ManagedApp) {
        val state = _uiState.value
        val pathMap = state.selectedPathMap?.takeIf { it.packageName == app.packageName }
            ?: HyperOsPathMapper.buildPathMap(app, primaryAbi = detectPrimaryAbi())
        val plan = SystemAppOperationPlanner.planConvertSystemToUser(
            app = app,
            pathMap = pathMap,
            mode = state.executionMode,
            createBackupFirst = state.createBackupBeforeOps
        )
        val report = state.safetyReports[app.packageName]
            ?: SafetyDependencyChecker.analyze(app, state.allApps)
        _uiState.update { it.copy(pendingPlan = plan, pendingPlanSafetyReport = report) }
    }

    fun prepareConvertUserToSystem(app: ManagedApp, destination: TargetSystemDestination) {
        val state = _uiState.value
        val pathMap = state.selectedPathMap?.takeIf { it.packageName == app.packageName }
            ?: HyperOsPathMapper.buildPathMap(app, primaryAbi = detectPrimaryAbi())
        val plan = SystemAppOperationPlanner.planConvertUserToSystem(
            app = app,
            pathMap = pathMap,
            destination = destination,
            mode = state.executionMode,
            createBackupFirst = state.createBackupBeforeOps
        )
        val report = state.safetyReports[app.packageName]
            ?: SafetyDependencyChecker.analyze(app, state.allApps)
        _uiState.update { it.copy(pendingPlan = plan, pendingPlanSafetyReport = report) }
    }

    fun preparePromoteUpdate(app: ManagedApp) {
        val state = _uiState.value
        val pathMap = state.selectedPathMap?.takeIf { it.packageName == app.packageName }
            ?: HyperOsPathMapper.buildPathMap(app, primaryAbi = detectPrimaryAbi())
        val plan = SystemAppOperationPlanner.planPromoteUpdateToFactory(
            app = app,
            pathMap = pathMap,
            mode = state.executionMode,
            createBackupFirst = state.createBackupBeforeOps
        )
        val report = state.safetyReports[app.packageName]
            ?: SafetyDependencyChecker.analyze(app, state.allApps)
        _uiState.update { it.copy(pendingPlan = plan, pendingPlanSafetyReport = report) }
    }

    fun dismissPendingPlan() {
        _uiState.update { it.copy(pendingPlan = null, pendingPlanSafetyReport = null) }
    }

    fun executePendingPlan() {
        val plan = _uiState.value.pendingPlan ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExecutingOperation = true, pendingPlan = null) }
            val result = rootExecutor.runSuCommand(plan.scriptPreview, timeoutSeconds = 60)
            val execRecord = OperationExecutionResult(
                timestampMs = System.currentTimeMillis(),
                operationType = plan.type,
                packageName = plan.packageName,
                success = result.isSuccess,
                exitCode = result.exitCode,
                stdout = result.stdout,
                stderr = result.stderr,
                requiresReboot = plan.requiresReboot && result.isSuccess,
                backupCreatedAt = if (result.isSuccess) plan.backupPath else null
            )
            _uiState.update { state ->
                state.copy(
                    isExecutingOperation = false,
                    latestExecutionResult = execRecord,
                    executionLogs = listOf(execRecord) + state.executionLogs
                )
            }
            if (result.isSuccess) {
                refreshAll()
            }
        }
    }

    fun dismissExecutionResult() {
        _uiState.update { it.copy(latestExecutionResult = null) }
    }

    fun updateRecoveryOptions(transform: (RecoveryOptions) -> RecoveryOptions) {
        _uiState.update { state ->
            val updated = transform(state.recoveryOptions)
            val bundle = RecoveryScriptGenerator.generate(updated, state.backups)
            state.copy(recoveryOptions = updated, recoveryBundle = bundle)
        }
    }

    fun toggleBackupPackageForRecovery(packageName: String) {
        updateRecoveryOptions { opts ->
            val next = if (packageName in opts.selectedPackagesToRestore) {
                opts.selectedPackagesToRestore - packageName
            } else {
                opts.selectedPackagesToRestore + packageName
            }
            opts.copy(selectedPackagesToRestore = next)
        }
    }

    fun exportRecoveryZipToStream(outputStream: OutputStream) {
        val bundle = _uiState.value.recoveryBundle
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                RecoveryZipExporter.writeFlashableZip(bundle, outputStream)
            }
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    showMessage("Exported flashable ZIP: ${bundle.suggestedZipFileName}")
                } else {
                    showMessage("Failed to export ZIP: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    fun exportStandaloneScriptToStream(outputStream: OutputStream) {
        val bundle = _uiState.value.recoveryBundle
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                outputStream.bufferedWriter().use { writer ->
                    writer.write(bundle.standaloneRescueShellScript)
                }
            }
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    showMessage("Exported recovery script: ${bundle.suggestedShFileName}")
                } else {
                    showMessage("Failed to export script: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    private fun detectPrimaryAbi(): String {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        return when {
            abi.startsWith("arm64") -> "arm64"
            abi.startsWith("armeabi") -> "arm"
            abi.startsWith("x86_64") -> "x86_64"
            abi.startsWith("x86") -> "x86"
            else -> "arm64"
        }
    }
}
