package com.example.data.inventory

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.domain.fs.HyperOsPathMapper
import com.example.domain.model.AppPartition
import com.example.domain.model.ManagedApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Enumerates all real installed system and user apps via Android PackageManager.
 */
class AppInventoryRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    @Suppress("DEPRECATION")
    suspend fun loadInstalledApps(): List<ManagedApp> = withContext(Dispatchers.IO) {
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_SERVICES or
            PackageManager.MATCH_DISABLED_COMPONENTS

        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getInstalledPackages(flags)
        }

        packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            mapToManagedApp(pkgInfo, appInfo)
        }.sortedWith(
            compareByDescending<ManagedApp> { it.canPromoteUpdate }
                .thenByDescending { it.isSystemApp }
                .thenBy { it.label.lowercase() }
        )
    }

    fun loadAppIcon(packageName: String): Drawable? {
        return try {
            pm.getApplicationIcon(packageName)
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun mapToManagedApp(pkgInfo: PackageInfo, appInfo: ApplicationInfo): ManagedApp {
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val isPersistent = (appInfo.flags and ApplicationInfo.FLAG_PERSISTENT) != 0
        val isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val activeSource = appInfo.sourceDir.orEmpty()
        val splits = appInfo.splitSourceDirs?.toList().orEmpty()
        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
            .getOrDefault(pkgInfo.packageName)
            .ifBlank { pkgInfo.packageName }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }

        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkgInfo.packageName).installingPackageName
            } else {
                pm.getInstallerPackageName(pkgInfo.packageName)
            }
        }.getOrNull()

        val apkSize = runCatching {
            val baseLen = File(activeSource).length()
            val splitsLen = splits.sumOf { File(it).length() }
            baseLen + splitsLen
        }.getOrDefault(0L)

        val partition = if (isUpdatedSystem && activeSource.startsWith("/data/app")) {
            // Updated system apps live in /data/app currently, factory copy is shadowed on system partition
            AppPartition.PRODUCT_PRIV
        } else {
            HyperOsPathMapper.detectPartition(activeSource)
        }

        val factoryPath = if (isSystem && !activeSource.startsWith("/data/app")) activeSource else null

        val exportedProviders = pkgInfo.providers?.count { it.exported } ?: 0
        val exportedServices = pkgInfo.services?.count { it.exported } ?: 0
        val sharedLibs = appInfo.sharedLibraryFiles?.toList().orEmpty()

        return ManagedApp(
            packageName = pkgInfo.packageName,
            label = label,
            versionName = pkgInfo.versionName ?: "—",
            versionCode = versionCode,
            isSystemApp = isSystem,
            isUpdatedSystemApp = isUpdatedSystem,
            isEnabled = appInfo.enabled,
            isPersistent = isPersistent,
            isDebuggable = isDebuggable,
            uid = appInfo.uid,
            sharedUserId = pkgInfo.sharedUserId,
            activeSourceDir = activeSource,
            splitSourceDirs = splits,
            nativeLibraryDir = appInfo.nativeLibraryDir,
            dataDir = appInfo.dataDir ?: "/data/user/0/${pkgInfo.packageName}",
            deviceProtectedDataDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appInfo.deviceProtectedDataDir
            } else null,
            factorySourceDir = factoryPath,
            partition = partition,
            installerPackage = installer,
            targetSdk = appInfo.targetSdkVersion,
            apkSizeBytes = apkSize,
            requestedPermissions = pkgInfo.requestedPermissions?.toList().orEmpty(),
            definedPermissions = pkgInfo.permissions?.map { it.name }.orEmpty(),
            exportedProviderCount = exportedProviders,
            exportedServiceCount = exportedServices,
            sharedLibraryNames = sharedLibs
        )
    }
}
