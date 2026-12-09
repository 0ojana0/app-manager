package com.example.domain.model

enum class AppPartition(val label: String, val mountRoot: String, val isSystemPartition: Boolean) {
    SYSTEM("system", "/system", true),
    SYSTEM_PRIV("system/priv-app", "/system", true),
    SYSTEM_EXT("system_ext", "/system_ext", true),
    SYSTEM_EXT_PRIV("system_ext/priv-app", "/system_ext", true),
    PRODUCT("product", "/product", true),
    PRODUCT_PRIV("product/priv-app", "/product", true),
    PRODUCT_DATA_APP("product/data-app", "/product", true),
    MI_EXT("mi_ext", "/mi_ext", true),
    MI_EXT_PRIV("mi_ext/priv-app", "/mi_ext", true),
    VENDOR("vendor", "/vendor", true),
    ODM("odm", "/odm", true),
    CUST("cust", "/cust", true),
    APEX("apex", "/apex", true),
    DATA("data/app", "/data", false),
    UNKNOWN("unknown", "/", false);

    val isPrivileged: Boolean
        get() = this == SYSTEM_PRIV ||
            this == SYSTEM_EXT_PRIV ||
            this == PRODUCT_PRIV ||
            this == MI_EXT_PRIV

    val isHyperOsSpecific: Boolean
        get() = this == MI_EXT || this == MI_EXT_PRIV || this == PRODUCT_DATA_APP || this == CUST
}

enum class ExecutionMode(val label: String, val shortDescription: String) {
    SYSTEMLESS_OVERLAY(
        label = "Systemless Overlay (Magisk/KSU)",
        shortDescription = "Safe for read-only EROFS super partitions on Android 17 / HyperOS 4 via /data/adb/modules/sysroot_manager_overlay"
    ),
    DIRECT_RW_MOUNT(
        label = "Direct Partition RW Mount",
        shortDescription = "Remounts dynamic partitions RW directly; requires RW-patched super image or custom ROM"
    )
}

enum class TargetSystemDestination(val label: String, val relativeSystemPath: String, val isPrivileged: Boolean) {
    SYSTEM_APP("/system/app", "system/app", false),
    SYSTEM_PRIV_APP("/system/priv-app", "system/priv-app", true),
    PRODUCT_APP("/product/app", "system/product/app", false),
    PRODUCT_PRIV_APP("/product/priv-app", "system/product/priv-app", true),
    SYSTEM_EXT_PRIV_APP("/system_ext/priv-app", "system/system_ext/priv-app", true),
    MI_EXT_PRODUCT_APP("/mi_ext/product/app", "system/mi_ext/product/app", false)
}

enum class FsPathCategory(val title: String, val shortTag: String) {
    FACTORY_APK("Factory System APK & Partition", "FACTORY"),
    STORE_UPDATE("Store Update APK & Splits (/data/app)", "UPDATE"),
    NATIVE_LIBS("Native Libraries (.so & ABI)", "LIBS"),
    OAT_DEX_ART("OAT / DEX / VDEX / ART Profiles", "OAT/ART"),
    USER_DATA("User Data (CE, DE, Dual-App 999, Media)", "DATA"),
    CACHE("App & Package Parse Caches", "CACHE"),
    CONFIG_OVERLAY("Permissions XML, RRO & Systemless Overlays", "CONFIG")
}

enum class PathPresence(val label: String) {
    EXISTS_FILE("FILE"),
    EXISTS_DIR("DIR"),
    EXISTS_SYMLINK("LINK"),
    EXPECTED_ABSENT("ABSENT"),
    ROOT_REQUIRED("ROOT REQ")
}

data class FsPathEntry(
    val path: String,
    val category: FsPathCategory,
    val description: String,
    val presence: PathPresence = PathPresence.ROOT_REQUIRED,
    val sizeBytes: Long = -1L,
    val isRemovableOnUninstall: Boolean = true,
    val isPartitionReadOnly: Boolean = false,
    val selinuxContext: String? = null
)

data class AppPathMap(
    val packageName: String,
    val factoryApkPath: String?,
    val factoryAppDir: String?,
    val updateApkPath: String?,
    val updateAppDir: String?,
    val splitApkPaths: List<String>,
    val primaryAbi: String,
    val detectedUsers: List<Int>,
    val entries: List<FsPathEntry>,
    val totalMeasuredBytes: Long
)

data class ManagedApp(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean,
    val isEnabled: Boolean,
    val isPersistent: Boolean,
    val isDebuggable: Boolean,
    val uid: Int,
    val sharedUserId: String?,
    val activeSourceDir: String,
    val splitSourceDirs: List<String>,
    val nativeLibraryDir: String?,
    val dataDir: String,
    val deviceProtectedDataDir: String?,
    val factorySourceDir: String?,
    val partition: AppPartition,
    val installerPackage: String?,
    val targetSdk: Int,
    val apkSizeBytes: Long,
    val requestedPermissions: List<String>,
    val definedPermissions: List<String>,
    val exportedProviderCount: Int,
    val exportedServiceCount: Int,
    val sharedLibraryNames: List<String>
) {
    val canPromoteUpdate: Boolean
        get() = isSystemApp && isUpdatedSystemApp && activeSourceDir.startsWith("/data/app")

    val appFolderName: String
        get() {
            val base = factorySourceDir ?: activeSourceDir
            val parent = base.substringBeforeLast('/', "")
            val name = parent.substringAfterLast('/', "")
            return if (name.isBlank() || name.contains("~~") || name.startsWith(packageName)) {
                packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            } else {
                name
            }
        }
}

data class PartitionMountInfo(
    val mountPoint: String,
    val fsType: String,
    val isReadOnly: Boolean,
    val blockDevice: String
)

data class RootEnvironment(
    val isChecked: Boolean = false,
    val isRootAvailable: Boolean = false,
    val rootManager: String = "None",
    val suPath: String? = null,
    val uid: String = "unprivileged",
    val selinuxMode: String = "Unknown",
    val androidVersion: String = android.os.Build.VERSION.RELEASE ?: "Unknown",
    val sdkInt: Int = android.os.Build.VERSION.SDK_INT,
    val osDisplay: String = android.os.Build.DISPLAY ?: "Unknown",
    val activeSlot: String = "",
    val hasErofsPartitions: Boolean = true,
    val overlayModuleInstalled: Boolean = false,
    val mountInfos: List<PartitionMountInfo> = emptyList(),
    val diagnosticNote: String = ""
)

enum class OperationType(val title: String) {
    UNINSTALL_SYSTEM_PURGE("Uninstall System App & Purge All Files"),
    CONVERT_SYSTEM_TO_USER("Convert System App → User App"),
    CONVERT_USER_TO_SYSTEM("Convert User App → System App"),
    PROMOTE_UPDATE_TO_FACTORY("Promote Store Update → Factory System App")
}

data class OperationPlan(
    val type: OperationType,
    val packageName: String,
    val appLabel: String,
    val executionMode: ExecutionMode,
    val summary: String,
    val commands: List<String>,
    val scriptPreview: String,
    val requiresReboot: Boolean,
    val backupPath: String?,
    val affectedPathsCount: Int
)

data class OperationExecutionResult(
    val timestampMs: Long,
    val operationType: OperationType,
    val packageName: String,
    val success: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val requiresReboot: Boolean,
    val backupCreatedAt: String? = null
)

data class BackupRecord(
    val id: String,
    val packageName: String,
    val appLabel: String,
    val originalFactoryPath: String,
    val backupDirPath: String,
    val timestampLabel: String,
    val operationTag: String
)
