package com.example.domain.safety

import com.example.domain.model.AppPartition
import com.example.domain.model.ManagedApp
import com.example.domain.model.SafetyReport
import com.example.domain.model.SafetyRiskTier
import com.example.domain.model.SafetyWarning

/**
 * Safety & dependency checker designed for Android 17 (API 37) and Xiaomi HyperOS 4.
 * Combines curated bootloop trigger intelligence with live reverse-dependency graph inspection
 * (sharedUserId peers, persistent daemons, exported IPC providers/services, and permission consumers).
 */
object SafetyDependencyChecker {

    private data class KnownRule(
        val tier: SafetyRiskTier,
        val reason: String
    )

    private val knownPackages: Map<String, KnownRule> = mapOf(
        // === CRITICAL BOOTLOOP TRIGGERS (Android Core) ===
        "android" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Core Android Framework (framework-res). Deleting bricks the OS immediately."),
        "com.android.systemui" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "SystemUI status bar, lockscreen, and navigation shell. Deleting causes permanent black-screen bootloop."),
        "com.android.settings" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Core OS Settings & setup wizard host. Removing breaks system configuration and permissions."),
        "com.android.providers.settings" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "SettingsProvider database (global/secure/system tables). Deleting causes instant bootloop."),
        "com.android.phone" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Telephony/RIL radio daemon sharing android.uid.phone. Removing causes baseband crash loop."),
        "com.android.shell" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "ADB & shell UID bridge. Required by system diagnostics and bugreportd."),
        "com.android.se" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Secure Element service needed for hardware keystore and modem auth."),
        "com.android.networkstack" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Mainline NetworkStack (DHCP/IPv6/Wi-Fi). Removing breaks all networking and may crash system_server."),
        "com.google.android.networkstack" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Google Mainline NetworkStack. Removing breaks Wi-Fi/cellular stack."),
        "com.android.permissioncontroller" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Runtime permission controller. Removing crashes ActivityManager on boot."),
        "com.google.android.permissioncontroller" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Google Mainline PermissionController. Required at boot."),
        "com.android.ext.services" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Core Android ExtServices (notification ranking & autofill). Required by system_server."),
        "com.google.android.ext.services" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Mainline ExtServices. Required by system_server."),
        "com.android.packageinstaller" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Core APK package installer UI."),
        "com.google.android.packageinstaller" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Google PackageInstaller. Required to install or update any app."),
        "com.android.keychain" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "System credential & TLS certificate KeyChain."),
        "com.android.webview" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "System WebView engine required by captive portals, Settings, and apps."),
        "com.google.android.webview" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Android System WebView provider. Removing crashes hundreds of apps."),

        // === CRITICAL BOOTLOOP TRIGGERS (HyperOS 4 / Xiaomi Specific!) ===
        "com.xiaomi.finddevice" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HYPEROS BOOTLOOP TRAP: Xiaomi Find Device is hard-verified by HyperOS boot daemon. Removing causes guaranteed immediate bootloop!"),
        "com.miui.securitycenter" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HYPEROS BOOTLOOP TRAP: HyperOS Security Center owns AppOps, autostart, battery saver, and permission guard. Removing triggers SystemUI crash/bootloop!"),
        "com.miui.core" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS Core framework SDK shared by almost all Xiaomi system apps."),
        "com.miui.rom" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS ROM framework resources and overlays."),
        "com.miui.system" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS System resources (miuisystem). Required at boot."),
        "com.miui.hyperos.core" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS 4 Core service broker and Interconnect runtime."),
        "com.miui.home" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS System Launcher & Recents gesture provider. Removing without a replacement breaks gesture navigation and recents."),
        "com.miui.packageinstaller" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS Package Installer. Removing breaks APK installation unless replaced by AOSP PackageInstaller."),
        "com.xiaomi.xmsf" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Xiaomi Service Framework (MiPush/IPC broker). Removing causes repeated force-closes across HyperOS services."),
        "com.xiaomi.account" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "Xiaomi Account authenticator linked to Find Device & bootloader verification."),
        "com.miui.powerkeeper" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS thermal & display refresh-rate daemon. Removing can hang lockscreen or break 120Hz/LTPO scaling."),
        "com.miui.guardprovider" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS Security Guard provider called by SecurityCenter."),
        "com.miui.notification" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS Notification Shade bridge."),
        "com.xiaomi.misettings" to KnownRule(SafetyRiskTier.CRITICAL_BOOTLOOP, "HyperOS Display/Refresh Rate/Dolby settings extension."),

        // === HIGH SYSTEM INSTABILITY ===
        "com.google.android.gms" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Google Play Services. Removing breaks Play Store, FCM push, SafetyNet/Play Integrity, and location APIs."),
        "com.google.android.gsf" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Google Services Framework. Required by Google Play Services."),
        "com.android.vending" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Google Play Store. Required for app licensing and automatic updates."),
        "com.android.bluetooth" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Bluetooth stack service. Removing disables all Bluetooth audio and peripherals."),
        "com.android.nfc" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "NFC & contactless payment stack."),
        "com.android.providers.telephony" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "SMS/MMS and APN database provider. Removing breaks cellular data & messaging."),
        "com.android.providers.media.module" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Scoped Storage FUSE MediaProvider. Removing breaks gallery, file access, and camera saves."),
        "com.google.android.providers.media.module" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Google Mainline MediaProvider (FUSE storage). Removing breaks storage access."),
        "com.android.providers.contacts" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Contacts & Call Log storage provider."),
        "com.miui.cloudservice" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "Xiaomi Cloud sync & Find Device companion. Disabling is safer than purging."),
        "com.miui.gallery" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "HyperOS Gallery integrated with HyperOS Camera preview and photo editor."),
        "com.miui.miwallpaper" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "HyperOS Super Wallpaper & Lockscreen engine. Removing can blank the lockscreen."),
        "com.xiaomi.mirror" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "HyperOS Interconnect / Xiaomi+ screen mirroring daemon."),
        "com.miui.aod" to KnownRule(SafetyRiskTier.HIGH_SYSTEM_INSTABILITY, "HyperOS Always-On Display & Lockscreen clock provider."),

        // === MODERATE FEATURE LOSS ===
        "com.miui.weather2" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "HyperOS Weather app and lockscreen weather widget data source."),
        "com.miui.notes" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "HyperOS Notes app."),
        "com.miui.calculator" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "HyperOS Calculator."),
        "com.miui.screenrecorder" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "Built-in HyperOS Screen Recorder."),
        "com.xiaomi.scanner" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "Built-in QR/Document Scanner."),
        "com.miui.backup" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "Local HyperOS Backup & Restore utility."),
        "com.miui.compass" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "Built-in Compass utility."),
        "com.miui.cleanmaster" to KnownRule(SafetyRiskTier.MODERATE_FEATURE_LOSS, "HyperOS Cleaner plugin invoked from Security Center."),

        // === SAFE REMOVABLE BLOATWARE / TELEMETRY ===
        "com.miui.msa.global" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "MIUI/HyperOS System Ads (MSA) ad-serving daemon. Safe to remove."),
        "com.miui.analytics" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Xiaomi background telemetry & analytics daemon. Safe to remove."),
        "com.xiaomi.mipicks" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Xiaomi GetApps promotional store. Safe to remove if using Play Store."),
        "com.miui.daemon" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Xiaomi diagnostic telemetry collector. Safe to remove."),
        "com.miui.yellowpage" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Caller ID yellow pages promotional module. Safe to remove."),
        "com.miui.miservice" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Xiaomi Services & Feedback app. Safe to remove."),
        "com.xiaomi.glgm" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Xiaomi Games promotional center. Safe to remove."),
        "com.xiaomi.joyose" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Game turbo cloud config & ad helper (note: may affect Game Turbo FPS profiles)."),
        "com.miui.hybrid" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Quick Apps instant-app runtime. Safe to remove."),
        "com.facebook.system" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Meta/Facebook preload installer stub. Safe to remove."),
        "com.facebook.appmanager" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Meta/Facebook preload update manager. Safe to remove."),
        "com.facebook.services" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Meta/Facebook preload background service. Safe to remove."),
        "com.google.android.videos" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Google TV / Movies preload. Safe to remove."),
        "com.google.android.apps.tachyon" to KnownRule(SafetyRiskTier.SAFE_BLOATWARE, "Google Meet preload. Safe to remove.")
    )

    fun analyze(target: ManagedApp, allInstalledApps: List<ManagedApp>): SafetyReport {
        val warnings = mutableListOf<SafetyWarning>()
        var score = 0

        // 1. Check curated Android 17 / HyperOS 4 knowledge base
        val known = knownPackages[target.packageName]
        if (known != null) {
            warnings += SafetyWarning(
                code = "KNOWN_PACKAGE_RULE",
                title = "HyperOS 4 / Android 17 Database Match",
                detail = known.reason,
                severity = known.tier
            )
            score = maxOf(
                score,
                when (known.tier) {
                    SafetyRiskTier.CRITICAL_BOOTLOOP -> 95
                    SafetyRiskTier.HIGH_SYSTEM_INSTABILITY -> 75
                    SafetyRiskTier.MODERATE_FEATURE_LOSS -> 45
                    SafetyRiskTier.SAFE_BLOATWARE -> 10
                }
            )
        }

        // 2. Persistent boot daemon check
        if (target.isPersistent) {
            warnings += SafetyWarning(
                code = "FLAG_PERSISTENT",
                title = "Persistent Boot-Time OS Daemon",
                detail = "Declares android:persistent=true. ActivityManager starts this process automatically during boot and restarts it on crash.",
                severity = SafetyRiskTier.CRITICAL_BOOTLOOP
            )
            score = maxOf(score, 88)
        }

        // 3. Shared UID peer analysis
        val sharedUidPeers = if (!target.sharedUserId.isNullOrBlank()) {
            allInstalledApps
                .filter { it.packageName != target.packageName && it.sharedUserId == target.sharedUserId }
                .map { it.packageName }
                .sorted()
        } else {
            emptyList()
        }

        if (!target.sharedUserId.isNullOrBlank()) {
            val isCoreSystemUid = target.sharedUserId in setOf(
                "android.uid.system",
                "android.uid.phone",
                "android.uid.systemui",
                "android.uid.bluetooth",
                "android.uid.nfc"
            )
            val sev = if (isCoreSystemUid) SafetyRiskTier.CRITICAL_BOOTLOOP else SafetyRiskTier.HIGH_SYSTEM_INSTABILITY
            warnings += SafetyWarning(
                code = "SHARED_UID",
                title = "Shared Linux UID (${target.sharedUserId})",
                detail = "Shares sandbox & data privileges with ${sharedUidPeers.size} other package(s). Removing a shared-UID member can break IPC and UID reconciliation on boot.",
                severity = sev
            )
            score = maxOf(score, if (isCoreSystemUid) 85 else 65)
        }

        // 4. Reverse permission & IPC dependency scan across all installed apps
        val definedPerms = target.definedPermissions.toSet()
        val dependentPackages = mutableSetOf<String>()
        if (definedPerms.isNotEmpty()) {
            allInstalledApps.forEach { other ->
                if (other.packageName != target.packageName) {
                    if (other.requestedPermissions.any { it in definedPerms }) {
                        dependentPackages += other.packageName
                    }
                }
            }
        }
        // Also check shared library references pointing to this package's APK/dir
        val targetFolder = target.appFolderName
        allInstalledApps.forEach { other ->
            if (other.packageName != target.packageName) {
                if (other.sharedLibraryNames.any { lib ->
                        lib.contains(target.packageName, ignoreCase = true) ||
                            (targetFolder.length >= 5 && lib.contains("/$targetFolder/", ignoreCase = true))
                    }
                ) {
                    dependentPackages += other.packageName
                }
            }
        }

        if (dependentPackages.isNotEmpty()) {
            val sev = if (dependentPackages.size >= 5) {
                SafetyRiskTier.HIGH_SYSTEM_INSTABILITY
            } else {
                SafetyRiskTier.MODERATE_FEATURE_LOSS
            }
            warnings += SafetyWarning(
                code = "REVERSE_DEPENDENCIES",
                title = "${dependentPackages.size} Installed Package(s) Reference This App",
                detail = "Other packages consume custom permissions or shared libraries defined by ${target.packageName}.",
                severity = sev
            )
            score = maxOf(score, if (dependentPackages.size >= 5) 72 else 48)
        }

        // 5. Privileged partition & exported providers check
        if (target.partition == AppPartition.APEX) {
            warnings += SafetyWarning(
                code = "APEX_MODULE",
                title = "Android Mainline APEX Container",
                detail = "APEX modules are verified by apexd during early init. Removing an APEX package causes dm-verity/init boot failure.",
                severity = SafetyRiskTier.CRITICAL_BOOTLOOP
            )
            score = maxOf(score, 96)
        } else if (target.partition.isPrivileged && known?.tier != SafetyRiskTier.SAFE_BLOATWARE) {
            warnings += SafetyWarning(
                code = "PRIV_APP_PARTITION",
                title = "Privileged System Partition (/${target.partition.label})",
                detail = "Grants signature|privileged permissions. Verify no system services rely on its ${target.exportedProviderCount} exported provider(s) and ${target.exportedServiceCount} service(s).",
                severity = SafetyRiskTier.MODERATE_FEATURE_LOSS
            )
            score = maxOf(score, 45)
        } else if (target.partition == AppPartition.VENDOR || target.partition == AppPartition.ODM) {
            warnings += SafetyWarning(
                code = "VENDOR_HAL_APP",
                title = "Vendor / Hardware Partition (/${target.partition.label})",
                detail = "Hardware-specific vendor package. Removing may break camera HAL, modem, or sensor calibration.",
                severity = SafetyRiskTier.HIGH_SYSTEM_INSTABILITY
            )
            score = maxOf(score, 68)
        }

        // 6. Exported providers warning for unknown system packages
        if (target.isSystemApp && target.exportedProviderCount >= 3 && known?.tier != SafetyRiskTier.SAFE_BLOATWARE) {
            warnings += SafetyWarning(
                code = "EXPORTED_PROVIDERS",
                title = "Exposes ${target.exportedProviderCount} Exported ContentProviders",
                detail = "Multiple system/user apps may query its ContentProviders for configuration or data.",
                severity = SafetyRiskTier.MODERATE_FEATURE_LOSS
            )
            score = maxOf(score, 52)
        }

        // 7. User apps baseline
        if (!target.isSystemApp && score == 0) {
            score = 8
        }

        // Determine final tier
        val finalTier = when {
            known?.tier == SafetyRiskTier.CRITICAL_BOOTLOOP || score >= 82 -> SafetyRiskTier.CRITICAL_BOOTLOOP
            known?.tier == SafetyRiskTier.SAFE_BLOATWARE && score < 60 -> SafetyRiskTier.SAFE_BLOATWARE
            score >= 62 -> SafetyRiskTier.HIGH_SYSTEM_INSTABILITY
            score >= 35 -> SafetyRiskTier.MODERATE_FEATURE_LOSS
            else -> SafetyRiskTier.SAFE_BLOATWARE
        }

        return SafetyReport(
            packageName = target.packageName,
            riskTier = finalTier,
            riskScore = score.coerceIn(0, 100),
            isHardGated = finalTier == SafetyRiskTier.CRITICAL_BOOTLOOP,
            warnings = warnings.sortedBy { it.severity.ordinal },
            dependentPackages = dependentPackages.sorted(),
            sharedUidPeers = sharedUidPeers,
            knownCategoryNote = known?.reason
        )
    }
}
