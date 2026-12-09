package com.example.domain.fs

import com.example.domain.model.AppPartition
import com.example.domain.model.AppPathMap
import com.example.domain.model.FsPathCategory
import com.example.domain.model.FsPathEntry
import com.example.domain.model.ManagedApp
import com.example.domain.model.PathPresence
import java.io.File

/**
 * Exhaustive Android 17 (API 37) & Xiaomi HyperOS 4 filesystem path mapper for system & user apps.
 *
 * Maps:
 * 1. Factory partition APKs across /system, /system_ext, /product, /product/data-app, /vendor, /odm,
 *    /mi_ext/product, /mi_ext/system, /cust
 * 2. Play Store / GetApps / third-party updated APKs in /data/app/~~<hash1>/<pkg>-<hash2>/
 *    including split APKs, .dm profiles, and .fsv_sig fs-verity signatures
 * 3. Native libraries (.so) in factory dir, update dir, and /data/data/<pkg>/lib
 * 4. OAT / DEX / VDEX / ART artifacts + /data/dalvik-cache + /data/misc/profiles/{ref,cur}
 * 5. CE & DE user data across multi-user IDs (including HyperOS Dual Apps XSpace user 999) + external media/obb
 * 6. Internal/External caches + /data/system/package_cache
 * 7. Priv-app permissions XML, sysconfig, RRO overlays, and Magisk/KernelSU systemless module paths
 */
object HyperOsPathMapper {

    const val OVERLAY_MODULE_DIR = "/data/adb/modules/sysroot_manager_overlay"
    const val BACKUP_ROOT_DIR = "/data/adb/sysroot_backups"

    private val factoryPartitionSearchPrefixes = listOf(
        "/system/priv-app",
        "/system/app",
        "/system_ext/priv-app",
        "/system_ext/app",
        "/product/priv-app",
        "/product/app",
        "/product/data-app",
        "/mi_ext/product/priv-app",
        "/mi_ext/product/app",
        "/mi_ext/product/data-app",
        "/mi_ext/system/priv-app",
        "/mi_ext/system/app",
        "/vendor/priv-app",
        "/vendor/app",
        "/odm/priv-app",
        "/odm/app",
        "/cust/priv-app",
        "/cust/app",
        "/cust/app/customized"
    )

    fun detectPartition(path: String?): AppPartition {
        if (path.isNullOrBlank()) return AppPartition.UNKNOWN
        val normalized = path.removePrefix("/system/system")
        return when {
            normalized.startsWith("/mi_ext/product/priv-app") ||
                normalized.startsWith("/mi_ext/system/priv-app") -> AppPartition.MI_EXT_PRIV
            normalized.startsWith("/mi_ext/") -> AppPartition.MI_EXT
            normalized.startsWith("/product/priv-app") ||
                normalized.startsWith("/system/product/priv-app") -> AppPartition.PRODUCT_PRIV
            normalized.startsWith("/product/data-app") ||
                normalized.startsWith("/system/product/data-app") -> AppPartition.PRODUCT_DATA_APP
            normalized.startsWith("/product/") ||
                normalized.startsWith("/system/product/") -> AppPartition.PRODUCT
            normalized.startsWith("/system_ext/priv-app") ||
                normalized.startsWith("/system/system_ext/priv-app") -> AppPartition.SYSTEM_EXT_PRIV
            normalized.startsWith("/system_ext/") ||
                normalized.startsWith("/system/system_ext/") -> AppPartition.SYSTEM_EXT
            normalized.startsWith("/vendor/") ||
                normalized.startsWith("/system/vendor/") -> AppPartition.VENDOR
            normalized.startsWith("/odm/") -> AppPartition.ODM
            normalized.startsWith("/cust/") -> AppPartition.CUST
            normalized.startsWith("/apex/") -> AppPartition.APEX
            normalized.startsWith("/system/priv-app") -> AppPartition.SYSTEM_PRIV
            normalized.startsWith("/system/") -> AppPartition.SYSTEM
            normalized.startsWith("/data/app") -> AppPartition.DATA
            else -> AppPartition.UNKNOWN
        }
    }

    /**
     * Parses `dumpsys package <pkg>` output to extract the hidden factory system APK path
     * when a system app has been updated via Google Play, GetApps, or sideloading.
     */
    fun extractHiddenFactoryCodePath(dumpsysOutput: String): String? {
        if (dumpsysOutput.isBlank()) return null
        val lines = dumpsysOutput.lines()
        var inHiddenSection = false
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.startsWith("Hidden system packages:", ignoreCase = true)) {
                inHiddenSection = true
                continue
            }
            if (inHiddenSection) {
                if (line.startsWith("codePath=")) {
                    val codePath = line.removePrefix("codePath=").trim()
                    if (codePath.startsWith("/")) return codePath
                }
                if (line.startsWith("resourcePath=")) {
                    val resPath = line.removePrefix("resourcePath=").trim()
                    if (resPath.startsWith("/")) return resPath
                }
            }
        }
        return null
    }

    /**
     * Computes Android ART dalvik-cache mangled filename prefix for any APK path.
     * Example: /product/priv-app/Velvet/Velvet.apk -> product@priv-app@Velvet@Velvet.apk
     */
    fun manglePathForDalvikCache(apkPath: String): String {
        return apkPath.trimStart('/').replace('/', '@')
    }

    /**
     * Maps a real system partition path into the equivalent Magisk / KernelSU systemless overlay path.
     * In Magisk/KSU modules, /product, /system_ext, /vendor, /odm, /mi_ext are mirrored under $MODPATH/system/<partition>/...
     */
    fun toSystemlessOverlayPath(absoluteSystemPath: String): String {
        val clean = absoluteSystemPath.trimEnd('/')
        return when {
            clean.startsWith("/system/") -> "$OVERLAY_MODULE_DIR$clean"
            clean.startsWith("/product/") ||
                clean.startsWith("/system_ext/") ||
                clean.startsWith("/vendor/") ||
                clean.startsWith("/odm/") ||
                clean.startsWith("/mi_ext/") ||
                clean.startsWith("/cust/") -> "$OVERLAY_MODULE_DIR/system$clean"
            else -> "$OVERLAY_MODULE_DIR/system/${clean.trimStart('/')}"
        }
    }

    /**
     * Builds the full, categorized Android 17 (HyperOS 4) filesystem path map for a given app.
     * Accepts optional root-probed presence/size metadata (path -> Pair(PathPresence, sizeBytes))
     * and detected user IDs (e.g., [0, 999] when HyperOS Dual Apps is active).
     */
    fun buildPathMap(
        app: ManagedApp,
        detectedUsers: List<Int> = listOf(0, 999),
        primaryAbi: String = "arm64",
        rootDiscoveredExtraPaths: Map<FsPathCategory, List<String>> = emptyMap(),
        pathStats: Map<String, Pair<PathPresence, Long>> = emptyMap()
    ): AppPathMap {
        val entries = LinkedHashMap<String, FsPathEntry>()

        fun addEntry(
            path: String,
            category: FsPathCategory,
            description: String,
            isRemovable: Boolean = true,
            isRo: Boolean = false,
            selinuxContext: String? = null
        ) {
            val normalized = path.trim()
            if (normalized.isEmpty()) return
            if (entries.containsKey(normalized)) return

            val stat = pathStats[normalized] ?: probeUnprivilegedLocalFs(normalized)
            entries[normalized] = FsPathEntry(
                path = normalized,
                category = category,
                description = description,
                presence = stat.first,
                sizeBytes = stat.second,
                isRemovableOnUninstall = isRemovable,
                isPartitionReadOnly = isRo,
                selinuxContext = selinuxContext
            )
        }

        val isUpdateInData = app.activeSourceDir.startsWith("/data/app")
        val resolvedFactoryApk = when {
            !isUpdateInData && app.isSystemApp -> app.activeSourceDir
            !app.factorySourceDir.isNullOrBlank() -> app.factorySourceDir
            else -> null
        }
        val factoryDir = resolvedFactoryApk?.let { p ->
            if (p.endsWith(".apk")) p.substringBeforeLast('/') else p
        }

        val updateApk = if (isUpdateInData) app.activeSourceDir else null
        val updateDir = updateApk?.substringBeforeLast('/')

        // 1. FACTORY SYSTEM APK & PARTITION
        if (factoryDir != null) {
            addEntry(
                path = factoryDir,
                category = FsPathCategory.FACTORY_APK,
                description = "Factory system app directory on /${app.partition.label} partition",
                isRemovable = true,
                isRo = true,
                selinuxContext = "u:object_r:system_file:s0"
            )
            if (resolvedFactoryApk.endsWith(".apk")) {
                addEntry(
                    path = resolvedFactoryApk,
                    category = FsPathCategory.FACTORY_APK,
                    description = "Prebuilt factory base APK (shadowed if updated via store)",
                    isRemovable = true,
                    isRo = true,
                    selinuxContext = "u:object_r:system_file:s0"
                )
            }
        } else if (app.isSystemApp) {
            // System app updated in /data/app whose hidden factory path requires root dumpsys to pinpoint
            addEntry(
                path = "/product/priv-app/${app.appFolderName}/${app.appFolderName}.apk",
                category = FsPathCategory.FACTORY_APK,
                description = "Expected factory APK slot (run root scan to resolve exact hidden system partition)",
                isRemovable = true,
                isRo = true,
                selinuxContext = "u:object_r:system_file:s0"
            )
        }

        // 2. STORE UPDATE APK & SPLITS (/data/app/~~<hash1>/<pkg>-<hash2>/)
        if (updateDir != null) {
            addEntry(
                path = updateDir,
                category = FsPathCategory.STORE_UPDATE,
                description = if (app.isUpdatedSystemApp) {
                    "Store update container (/data/app/~~hash/) overlaying factory system APK"
                } else {
                    "User app installation container (/data/app/~~hash/)"
                },
                isRemovable = true,
                isRo = false,
                selinuxContext = "u:object_r:apk_data_file:s0"
            )
            addEntry(
                path = updateApk,
                category = FsPathCategory.STORE_UPDATE,
                description = "Active base.apk installed by ${app.installerPackage ?: "package installer"}",
                isRemovable = true,
                isRo = false,
                selinuxContext = "u:object_r:apk_data_file:s0"
            )
            app.splitSourceDirs.forEach { splitPath ->
                addEntry(
                    path = splitPath,
                    category = FsPathCategory.STORE_UPDATE,
                    description = "Play Store / App Bundle split APK (${splitPath.substringAfterLast('/')})",
                    isRemovable = true,
                    isRo = false,
                    selinuxContext = "u:object_r:apk_data_file:s0"
                )
            }
            addEntry(
                path = "$updateDir/base.dm",
                category = FsPathCategory.STORE_UPDATE,
                description = "Dex Metadata (.dm) cloud profile companion installed with update",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "$updateDir/base.fsv_sig",
                category = FsPathCategory.STORE_UPDATE,
                description = "Android 14–17 fs-verity cryptographic signature for APK integrity",
                isRemovable = true,
                isRo = false
            )
        }

        // 3. NATIVE LIBRARIES (.so)
        if (!app.nativeLibraryDir.isNullOrBlank()) {
            addEntry(
                path = app.nativeLibraryDir,
                category = FsPathCategory.NATIVE_LIBS,
                description = "Active extracted native shared libraries (.so) directory",
                isRemovable = true,
                isRo = app.nativeLibraryDir.startsWith("/system") ||
                    app.nativeLibraryDir.startsWith("/product") ||
                    app.nativeLibraryDir.startsWith("/system_ext") ||
                    app.nativeLibraryDir.startsWith("/mi_ext")
            )
        }
        if (factoryDir != null) {
            addEntry(
                path = "$factoryDir/lib/$primaryAbi",
                category = FsPathCategory.NATIVE_LIBS,
                description = "Factory system native libraries ($primaryAbi ABI)",
                isRemovable = true,
                isRo = true
            )
        }
        if (updateDir != null) {
            addEntry(
                path = "$updateDir/lib/$primaryAbi",
                category = FsPathCategory.NATIVE_LIBS,
                description = "Updated native libraries ($primaryAbi ABI) inside /data/app container",
                isRemovable = true,
                isRo = false
            )
        }
        addEntry(
            path = "/data/data/${app.packageName}/lib",
            category = FsPathCategory.NATIVE_LIBS,
            description = "Legacy native library symlink inside app data directory",
            isRemovable = true,
            isRo = false
        )

        // 4. OAT / DEX / VDEX / ART & PROFILES
        if (factoryDir != null) {
            val apkStem = resolvedFactoryApk?.substringAfterLast('/')?.removeSuffix(".apk")
                ?: app.appFolderName
            addEntry(
                path = "$factoryDir/oat/$primaryAbi/$apkStem.odex",
                category = FsPathCategory.OAT_DEX_ART,
                description = "Pre-optimized factory AOT machine code (.odex)",
                isRemovable = true,
                isRo = true
            )
            addEntry(
                path = "$factoryDir/oat/$primaryAbi/$apkStem.vdex",
                category = FsPathCategory.OAT_DEX_ART,
                description = "Verified DEX bytecode container (.vdex)",
                isRemovable = true,
                isRo = true
            )
            addEntry(
                path = "$factoryDir/oat/$primaryAbi/$apkStem.art",
                category = FsPathCategory.OAT_DEX_ART,
                description = "Prebuilt ART heap image (.art)",
                isRemovable = true,
                isRo = true
            )
            if (resolvedFactoryApk != null && resolvedFactoryApk.endsWith(".apk")) {
                val mangled = manglePathForDalvikCache(resolvedFactoryApk)
                addEntry(
                    path = "/data/dalvik-cache/$primaryAbi/$mangled@classes.dex",
                    category = FsPathCategory.OAT_DEX_ART,
                    description = "Recompiled system app dex2oat cache in /data/dalvik-cache",
                    isRemovable = true,
                    isRo = false
                )
                addEntry(
                    path = "/data/dalvik-cache/$primaryAbi/$mangled@classes.vdex",
                    category = FsPathCategory.OAT_DEX_ART,
                    description = "Recompiled system app verified DEX in /data/dalvik-cache",
                    isRemovable = true,
                    isRo = false
                )
            }
        }
        if (updateDir != null) {
            addEntry(
                path = "$updateDir/oat/$primaryAbi/base.odex",
                category = FsPathCategory.OAT_DEX_ART,
                description = "ART compiled OAT artifact for store update (base.odex)",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "$updateDir/oat/$primaryAbi/base.vdex",
                category = FsPathCategory.OAT_DEX_ART,
                description = "ART verified DEX for store update (base.vdex)",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "$updateDir/oat/$primaryAbi/base.art",
                category = FsPathCategory.OAT_DEX_ART,
                description = "ART boot/app image for store update (base.art)",
                isRemovable = true,
                isRo = false
            )
        }
        addEntry(
            path = "/data/misc/profiles/ref/${app.packageName}/primary.prof",
            category = FsPathCategory.OAT_DEX_ART,
            description = "Android 14–17 artd merged reference JIT/PGO profile",
            isRemovable = true,
            isRo = false
        )
        detectedUsers.distinct().sorted().forEach { userId ->
            val userLabel = if (userId == 999) "HyperOS Dual Apps (XSpace User 999)" else "User $userId"
            addEntry(
                path = "/data/misc/profiles/cur/$userId/${app.packageName}/primary.prof",
                category = FsPathCategory.OAT_DEX_ART,
                description = "Current JIT profile ($userLabel)",
                isRemovable = true,
                isRo = false
            )
        }

        // 5. USER DATA (CE, DE, MULTI-USER, HYPEROS XSPACE 999, EXTERNAL MEDIA & OBB)
        addEntry(
            path = "/data/data/${app.packageName}",
            category = FsPathCategory.USER_DATA,
            description = "Primary user 0 Credential-Encrypted (CE) symlink -> /data/user/0/${app.packageName}",
            isRemovable = true,
            isRo = false,
            selinuxContext = "u:object_r:app_data_file:s0"
        )
        detectedUsers.distinct().sorted().forEach { userId ->
            val userTag = when (userId) {
                0 -> "Primary User 0"
                999 -> "HyperOS Dual Apps / XSpace (User 999)"
                else -> "Secondary / Work Profile (User $userId)"
            }
            addEntry(
                path = "/data/user/$userId/${app.packageName}",
                category = FsPathCategory.USER_DATA,
                description = "Credential-Encrypted (CE) private data — $userTag",
                isRemovable = true,
                isRo = false,
                selinuxContext = "u:object_r:app_data_file:s0"
            )
            addEntry(
                path = "/data/user_de/$userId/${app.packageName}",
                category = FsPathCategory.USER_DATA,
                description = "Device-Encrypted (DE) Direct Boot data — $userTag",
                isRemovable = true,
                isRo = false,
                selinuxContext = "u:object_r:app_data_file:s0"
            )
            addEntry(
                path = "/data/media/$userId/Android/data/${app.packageName}",
                category = FsPathCategory.USER_DATA,
                description = "Scoped external storage data (/sdcard/Android/data) — $userTag",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "/data/media/$userId/Android/obb/${app.packageName}",
                category = FsPathCategory.USER_DATA,
                description = "External OBB expansion assets — $userTag",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "/data/media/$userId/Android/media/${app.packageName}",
                category = FsPathCategory.USER_DATA,
                description = "External shared media folder — $userTag",
                isRemovable = true,
                isRo = false
            )
        }

        // 6. CACHES & PACKAGE PARSE CACHE
        detectedUsers.distinct().sorted().forEach { userId ->
            val userTag = if (userId == 999) "Dual App 999" else "User $userId"
            addEntry(
                path = "/data/user/$userId/${app.packageName}/cache",
                category = FsPathCategory.CACHE,
                description = "Internal CE app cache — $userTag",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "/data/user/$userId/${app.packageName}/code_cache",
                category = FsPathCategory.CACHE,
                description = "Internal JIT / Skia / Vulkan shader code_cache — $userTag",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "/data/user_de/$userId/${app.packageName}/cache",
                category = FsPathCategory.CACHE,
                description = "Direct Boot DE cache — $userTag",
                isRemovable = true,
                isRo = false
            )
            addEntry(
                path = "/data/media/$userId/Android/data/${app.packageName}/cache",
                category = FsPathCategory.CACHE,
                description = "External storage cache — $userTag",
                isRemovable = true,
                isRo = false
            )
        }
        addEntry(
            path = "/data/system/package_cache",
            category = FsPathCategory.CACHE,
            description = "Android 17 PackageManager parsed manifest cache (must be flushed after system APK edits on HyperOS 4)",
            isRemovable = false,
            isRo = false
        )

        // 7. PERMISSIONS XML, RRO OVERLAYS & SYSTEMLESS OVERLAYS
        if (factoryDir != null) {
            addEntry(
                path = toSystemlessOverlayPath(factoryDir),
                category = FsPathCategory.CONFIG_OVERLAY,
                description = "Magisk / KernelSU systemless overlay mirror (whiteout or promoted APK target)",
                isRemovable = true,
                isRo = false
            )
        }
        if (app.partition.isPrivileged || app.isSystemApp) {
            val etcRoot = when (app.partition) {
                AppPartition.PRODUCT, AppPartition.PRODUCT_PRIV, AppPartition.PRODUCT_DATA_APP -> "/product/etc"
                AppPartition.SYSTEM_EXT, AppPartition.SYSTEM_EXT_PRIV -> "/system_ext/etc"
                AppPartition.MI_EXT, AppPartition.MI_EXT_PRIV -> "/mi_ext/product/etc"
                AppPartition.VENDOR -> "/vendor/etc"
                else -> "/system/etc"
            }
            addEntry(
                path = "$etcRoot/permissions/privapp-permissions-${app.packageName}.xml",
                category = FsPathCategory.CONFIG_OVERLAY,
                description = "Privileged permission allowlist XML (prevents Android 17 priv-app bootloop)",
                isRemovable = true,
                isRo = true
            )
        }
        addEntry(
            path = "/data/system/users/0/package-restrictions.xml",
            category = FsPathCategory.CONFIG_OVERLAY,
            description = "Per-user enabled/disabled/stopped state registry (reference only — modified via pm)",
            isRemovable = false,
            isRo = false
        )

        // Merge any additional root-discovered files (e.g., extra splits, RRO overlays, custom mi_ext paths)
        rootDiscoveredExtraPaths.forEach { (category, paths) ->
            paths.forEach { discovered ->
                addEntry(
                    path = discovered,
                    category = category,
                    description = "Live root-discovered filesystem artifact",
                    isRemovable = true,
                    isRo = isSystemPartitionPath(discovered)
                )
            }
        }

        val entryList = entries.values.toList()
        val measuredBytes = entryList.filter { it.sizeBytes > 0 }.sumOf { it.sizeBytes }

        return AppPathMap(
            packageName = app.packageName,
            factoryApkPath = resolvedFactoryApk,
            factoryAppDir = factoryDir,
            updateApkPath = updateApk,
            updateAppDir = updateDir,
            splitApkPaths = app.splitSourceDirs,
            primaryAbi = primaryAbi,
            detectedUsers = detectedUsers.distinct().sorted(),
            entries = entryList,
            totalMeasuredBytes = measuredBytes
        )
    }

    fun isSystemPartitionPath(path: String): Boolean {
        return factoryPartitionSearchPrefixes.any { path.startsWith(it) } ||
            path.startsWith("/system/") ||
            path.startsWith("/product/") ||
            path.startsWith("/system_ext/") ||
            path.startsWith("/vendor/") ||
            path.startsWith("/odm/") ||
            path.startsWith("/mi_ext/") ||
            path.startsWith("/cust/")
    }

    private fun probeUnprivilegedLocalFs(path: String): Pair<PathPresence, Long> {
        return try {
            val f = File(path)
            when {
                !f.exists() -> {
                    // Protected /data/user, /data/misc, /data/adb are unreadable without root
                    if (path.startsWith("/data/user") ||
                        path.startsWith("/data/data") ||
                        path.startsWith("/data/misc") ||
                        path.startsWith("/data/dalvik-cache") ||
                        path.startsWith("/data/system") ||
                        path.startsWith("/data/adb") ||
                        path.startsWith("/data/media")
                    ) {
                        PathPresence.ROOT_REQUIRED to -1L
                    } else {
                        PathPresence.EXPECTED_ABSENT to -1L
                    }
                }
                f.isDirectory -> PathPresence.EXISTS_DIR to -1L
                else -> PathPresence.EXISTS_FILE to f.length()
            }
        } catch (_: SecurityException) {
            PathPresence.ROOT_REQUIRED to -1L
        } catch (_: Throwable) {
            PathPresence.ROOT_REQUIRED to -1L
        }
    }
}
