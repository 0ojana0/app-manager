package com.example.domain.fs

import com.example.domain.model.FsPathCategory

data class BlueprintPathItem(
    val pattern: String,
    val partitionType: String,
    val selinuxLabel: String,
    val notes: String,
    val hyperOs4Specific: Boolean = false
)

data class BlueprintSection(
    val category: FsPathCategory,
    val subtitle: String,
    val items: List<BlueprintPathItem>
)

/**
 * Authoritative Android 17 (API 37) + Xiaomi HyperOS 4 filesystem map reference
 * shown in the Path Map inspector tab.
 */
object HyperOsFsBlueprint {

    val sections: List<BlueprintSection> = listOf(
        BlueprintSection(
            category = FsPathCategory.FACTORY_APK,
            subtitle = "Read-only EROFS/F2FS dynamic super partitions holding factory prebuilt APKs",
            items = listOf(
                BlueprintPathItem(
                    pattern = "/system/app/<AppDir>/<App>.apk\n/system/priv-app/<AppDir>/<App>.apk",
                    partitionType = "EROFS (RO)",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "Core AOSP & framework APKs. priv-app requires privapp-permissions XML allowlist."
                ),
                BlueprintPathItem(
                    pattern = "/system_ext/app/<AppDir>/\n/system_ext/priv-app/<AppDir>/",
                    partitionType = "EROFS (RO)",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "SoC & HyperOS SystemUI / framework extensions tightly coupled with /system."
                ),
                BlueprintPathItem(
                    pattern = "/product/app/<AppDir>/\n/product/priv-app/<AppDir>/",
                    partitionType = "EROFS (RO)",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "GMS (Google Play, Velvet, Gboard) and primary Xiaomi HyperOS preinstalled apps."
                ),
                BlueprintPathItem(
                    pattern = "/mi_ext/product/app/<AppDir>/\n/mi_ext/product/priv-app/<AppDir>/\n/mi_ext/product/data-app/<AppDir>/",
                    partitionType = "EROFS (RO)",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "Xiaomi HyperOS 4 regional & SKU extension partition. Holds GetApps, regional services, and HyperOS core apps.",
                    hyperOs4Specific = true
                ),
                BlueprintPathItem(
                    pattern = "/product/data-app/<AppDir>/\n/cust/app/customized/<AppDir>/",
                    partitionType = "EROFS (RO)",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "HyperOS removable preload staging directories copied to /data/app on first boot or factory reset.",
                    hyperOs4Specific = true
                ),
                BlueprintPathItem(
                    pattern = "/vendor/app/<AppDir>/\n/vendor/priv-app/<AppDir>/\n/odm/app/<AppDir>/",
                    partitionType = "EROFS (RO)",
                    selinuxLabel = "u:object_r:vendor_app_file:s0",
                    notes = "Hardware HAL, Qualcomm/MediaTek modem, camera, and ODM vendor services."
                )
            )
        ),
        BlueprintSection(
            category = FsPathCategory.STORE_UPDATE,
            subtitle = "Randomized /data/app containers for Google Play, Xiaomi GetApps, or sideloaded updates",
            items = listOf(
                BlueprintPathItem(
                    pattern = "/data/app/~~<rand16A>/<pkg>-<rand16B>/base.apk",
                    partitionType = "F2FS (RW)",
                    selinuxLabel = "u:object_r:apk_data_file:s0",
                    notes = "Shadows factory system APK when FLAG_UPDATED_SYSTEM_APP is set. Must be promoted to factory dir or purged on full uninstall."
                ),
                BlueprintPathItem(
                    pattern = "/data/app/~~<rand16A>/<pkg>-<rand16B>/split_config.*.apk",
                    partitionType = "F2FS (RW)",
                    selinuxLabel = "u:object_r:apk_data_file:s0",
                    notes = "ABI, density, language, and Play Feature Delivery split APKs. Must be copied alongside base.apk during update promotion."
                ),
                BlueprintPathItem(
                    pattern = "/data/app/~~<rand16A>/<pkg>-<rand16B>/base.dm\n/data/app/~~<rand16A>/<pkg>-<rand16B>/base.fsv_sig",
                    partitionType = "F2FS (RW)",
                    selinuxLabel = "u:object_r:apk_data_file:s0",
                    notes = "Cloud Dex Metadata (.dm) and Android 14–17 fs-verity cryptographic signatures."
                )
            )
        ),
        BlueprintSection(
            category = FsPathCategory.NATIVE_LIBS,
            subtitle = "Native JNI .so binaries for arm64-v8a / armeabi-v7a",
            items = listOf(
                BlueprintPathItem(
                    pattern = "<factoryAppDir>/lib/arm64/*.so\n<dataAppDir>/lib/arm64/*.so",
                    partitionType = "EROFS / F2FS",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "Extracted native libraries (unless extractNativeLibs=false embeds uncompressed page-aligned .so inside APK). Must preserve 0644 permissions when promoting updates."
                ),
                BlueprintPathItem(
                    pattern = "/data/data/<pkg>/lib -> /data/app/~~.../<pkg>-.../lib/arm64",
                    partitionType = "F2FS Symlink",
                    selinuxLabel = "u:object_r:app_data_file:s0",
                    notes = "Legacy native library symlink recreated by installd on package scan."
                )
            )
        ),
        BlueprintSection(
            category = FsPathCategory.OAT_DEX_ART,
            subtitle = "ART ahead-of-time compiled binaries, verified DEX, and JIT PGO profiles",
            items = listOf(
                BlueprintPathItem(
                    pattern = "<appDir>/oat/arm64/<name>.{odex,vdex,art}",
                    partitionType = "EROFS / F2FS",
                    selinuxLabel = "u:object_r:dalvikcache_data_file:s0",
                    notes = "Co-located AOT artifacts. Stale .odex/.vdex after replacing an APK causes immediate crash or bootloop."
                ),
                BlueprintPathItem(
                    pattern = "/data/dalvik-cache/arm64/<mangled_path>@classes.{dex,vdex,art}",
                    partitionType = "F2FS (RW)",
                    selinuxLabel = "u:object_r:dalvikcache_data_file:s0",
                    notes = "Global ART cache for system APKs recompiled by bg-dexopt/artd (slashes replaced with '@')."
                ),
                BlueprintPathItem(
                    pattern = "/data/misc/profiles/ref/<pkg>/primary.prof\n/data/misc/profiles/cur/<userId>/<pkg>/primary.prof",
                    partitionType = "F2FS (RW)",
                    selinuxLabel = "u:object_r:user_profile_data_file:s0",
                    notes = "Android 14–17 artd reference and per-user current JIT profiles."
                )
            )
        ),
        BlueprintSection(
            category = FsPathCategory.USER_DATA,
            subtitle = "Credential-Encrypted (CE), Device-Encrypted (DE), HyperOS Dual Apps (999), and Scoped Media",
            items = listOf(
                BlueprintPathItem(
                    pattern = "/data/user/<userId>/<pkg>/\n/data/data/<pkg>/ (User 0 symlink)",
                    partitionType = "F2FS FBE-CE",
                    selinuxLabel = "u:object_r:app_data_file:s0",
                    notes = "Databases, SharedPreferences, files, and internal app state (unlocked after first user unlock)."
                ),
                BlueprintPathItem(
                    pattern = "/data/user_de/<userId>/<pkg>/",
                    partitionType = "F2FS FBE-DE",
                    selinuxLabel = "u:object_r:app_data_file:s0",
                    notes = "Direct Boot storage available before screen unlock (critical for alarms, telecom, SystemUI, HyperOS widgets)."
                ),
                BlueprintPathItem(
                    pattern = "/data/user/999/<pkg>/\n/data/user_de/999/<pkg>/\n/data/media/999/Android/data/<pkg>/",
                    partitionType = "F2FS (XSpace)",
                    selinuxLabel = "u:object_r:app_data_file:s0",
                    notes = "HyperOS 4 Dual Apps (XSpace) isolated user 999 profile. Standard uninstalls often leave orphan 999 artifacts behind.",
                    hyperOs4Specific = true
                ),
                BlueprintPathItem(
                    pattern = "/data/media/<userId>/Android/{data,obb,media}/<pkg>/",
                    partitionType = "F2FS / FUSE",
                    selinuxLabel = "u:object_r:media_rw_data_file:s0",
                    notes = "Underlying physical paths for /storage/emulated/<userId>/Android/{data,obb,media}/<pkg>."
                )
            )
        ),
        BlueprintSection(
            category = FsPathCategory.CACHE,
            subtitle = "Runtime caches, GPU/Vulkan shader caches, and PackageManager parse cache",
            items = listOf(
                BlueprintPathItem(
                    pattern = "/data/user/<userId>/<pkg>/{cache,code_cache}/\n/data/user_de/<userId>/<pkg>/{cache,code_cache}/",
                    partitionType = "F2FS (RW)",
                    selinuxLabel = "u:object_r:app_data_file:s0",
                    notes = "Includes Skia/Vulkan GPU shader caches and WebView caches."
                ),
                BlueprintPathItem(
                    pattern = "/data/media/<userId>/Android/data/<pkg>/cache/",
                    partitionType = "F2FS / FUSE",
                    selinuxLabel = "u:object_r:media_rw_data_file:s0",
                    notes = "External scoped storage cache directory."
                ),
                BlueprintPathItem(
                    pattern = "/data/system/package_cache/<fingerprint>/*",
                    partitionType = "F2FS (RW)",
                    selinuxLabel = "u:object_r:system_data_file:s0",
                    notes = "Android 17 PackageManager binary manifest parse cache. Always purge after promoting or removing system APKs to avoid HyperOS bootloops!",
                    hyperOs4Specific = true
                )
            )
        ),
        BlueprintSection(
            category = FsPathCategory.CONFIG_OVERLAY,
            subtitle = "Privileged permission allowlists, RRO overlays, and Magisk/KernelSU systemless modules",
            items = listOf(
                BlueprintPathItem(
                    pattern = "/data/adb/modules/sysroot_manager_overlay/system/...",
                    partitionType = "OverlayFS / Bind",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "Magisk / KernelSU / APatch systemless overlay mount. Uses .replace or char 0:0 whiteout to safely hide EROFS system apps without touching super partition.",
                    hyperOs4Specific = true
                ),
                BlueprintPathItem(
                    pattern = "/{system,product,system_ext,mi_ext/product}/etc/permissions/privapp-permissions-*.xml",
                    partitionType = "EROFS / Overlay",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "Required allowlist for signature|privileged permissions on Android 9–17. Missing entries for priv-app cause instant bootloop."
                ),
                BlueprintPathItem(
                    pattern = "/{product,system_ext,mi_ext/product,vendor}/overlay/*\n/data/resource-cache/",
                    partitionType = "EROFS / F2FS",
                    selinuxLabel = "u:object_r:system_file:s0",
                    notes = "Runtime Resource Overlays (RRO) and compiled .idmap files."
                )
            )
        )
    )
}
