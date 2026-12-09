package com.example

import com.example.data.root.ShellEscaper
import com.example.data.root.SystemAppOperationPlanner
import com.example.domain.fs.HyperOsPathMapper
import com.example.domain.model.AppPartition
import com.example.domain.model.BackupRecord
import com.example.domain.model.ExecutionMode
import com.example.domain.model.FsPathCategory
import com.example.domain.model.ManagedApp
import com.example.domain.model.RecoveryOptions
import com.example.domain.model.SafetyRiskTier
import com.example.domain.model.TargetSystemDestination
import com.example.domain.recovery.RecoveryScriptGenerator
import com.example.domain.recovery.RecoveryZipExporter
import com.example.domain.safety.SafetyDependencyChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class SysRootCoreUnitTest {

    private fun sampleApp(
        pkg: String,
        isSystem: Boolean = true,
        isUpdated: Boolean = false,
        isPersistent: Boolean = false,
        sharedUserId: String? = null,
        activeSource: String = "/mi_ext/product/priv-app/MiSample/MiSample.apk",
        factorySource: String? = "/mi_ext/product/priv-app/MiSample/MiSample.apk",
        splits: List<String> = emptyList(),
        partition: AppPartition = AppPartition.MI_EXT_PRIV,
        definedPerms: List<String> = emptyList(),
        requestedPerms: List<String> = emptyList()
    ) = ManagedApp(
        packageName = pkg,
        label = "Sample $pkg",
        versionName = "4.2.1",
        versionCode = 40201L,
        isSystemApp = isSystem,
        isUpdatedSystemApp = isUpdated,
        isEnabled = true,
        isPersistent = isPersistent,
        isDebuggable = false,
        uid = 10123,
        sharedUserId = sharedUserId,
        activeSourceDir = activeSource,
        splitSourceDirs = splits,
        nativeLibraryDir = "${activeSource.substringBeforeLast('/')}/lib/arm64",
        dataDir = "/data/user/0/$pkg",
        deviceProtectedDataDir = "/data/user_de/0/$pkg",
        factorySourceDir = factorySource,
        partition = partition,
        installerPackage = "com.android.vending",
        targetSdk = 36,
        apkSizeBytes = 12_500_000L,
        requestedPermissions = requestedPerms,
        definedPermissions = definedPerms,
        exportedProviderCount = 1,
        exportedServiceCount = 2,
        sharedLibraryNames = emptyList()
    )

    @Test
    fun pathMapperDetectsHyperOsPartitionsAndMapsAllCategories() {
        assertEquals(
            AppPartition.MI_EXT_PRIV,
            HyperOsPathMapper.detectPartition("/mi_ext/product/priv-app/SecurityCenter/SecurityCenter.apk")
        )
        assertEquals(
            AppPartition.PRODUCT_DATA_APP,
            HyperOsPathMapper.detectPartition("/product/data-app/XMRemoteController/XMRemoteController.apk")
        )
        assertEquals(
            AppPartition.CUST,
            HyperOsPathMapper.detectPartition("/cust/app/customized/PartnerApp/PartnerApp.apk")
        )

        val updatedApp = sampleApp(
            pkg = "com.miui.gallery",
            isSystem = true,
            isUpdated = true,
            activeSource = "/data/app/~~abc123/com.miui.gallery-xyz789/base.apk",
            factorySource = "/product/priv-app/MiuiGallery/MiuiGallery.apk",
            splits = listOf("/data/app/~~abc123/com.miui.gallery-xyz789/split_config.arm64_v8a.apk"),
            partition = AppPartition.PRODUCT_PRIV
        )

        val map = HyperOsPathMapper.buildPathMap(
            app = updatedApp,
            detectedUsers = listOf(0, 999),
            primaryAbi = "arm64"
        )

        val categoriesPresent = map.entries.map { it.category }.toSet()
        assertEquals(FsPathCategory.entries.toSet(), categoriesPresent)
        assertTrue(map.entries.any { it.path == "/data/user/999/com.miui.gallery" })
        assertTrue(map.entries.any { it.path == "/data/user_de/999/com.miui.gallery" })
        assertTrue(map.entries.any { it.path.contains("/data/dalvik-cache/arm64/product@priv-app@MiuiGallery@MiuiGallery.apk@classes.dex") })
        assertTrue(map.entries.any { it.path.endsWith("split_config.arm64_v8a.apk") })
    }

    @Test
    fun dumpsysParserExtractsHiddenFactoryCodePath() {
        val sampleDumpsys = """
            Hidden system packages:
              Package [com.google.android.gm] (abcdef):
                codePath=/product/app/Gmail2
                resourcePath=/product/app/Gmail2
        """.trimIndent()
        assertEquals("/product/app/Gmail2", HyperOsPathMapper.extractHiddenFactoryCodePath(sampleDumpsys))
    }

    @Test
    fun safetyCheckerFlagsCriticalHyperOsAppsAndReverseDependents() {
        val findDevice = sampleApp(
            pkg = "com.xiaomi.finddevice",
            isPersistent = true,
            sharedUserId = "android.uid.system",
            definedPerms = listOf("com.xiaomi.permission.FIND_DEVICE")
        )
        val dependentApp = sampleApp(
            pkg = "com.xiaomi.account",
            sharedUserId = "android.uid.system",
            requestedPerms = listOf("com.xiaomi.permission.FIND_DEVICE")
        )
        val bloatApp = sampleApp(
            pkg = "com.miui.msa.global",
            partition = AppPartition.PRODUCT
        )

        val all = listOf(findDevice, dependentApp, bloatApp)

        val criticalReport = SafetyDependencyChecker.analyze(findDevice, all)
        assertEquals(SafetyRiskTier.CRITICAL_BOOTLOOP, criticalReport.riskTier)
        assertTrue(criticalReport.isHardGated)
        assertTrue("com.xiaomi.account" in criticalReport.dependentPackages)
        assertTrue("com.xiaomi.account" in criticalReport.sharedUidPeers)

        val bloatReport = SafetyDependencyChecker.analyze(bloatApp, all)
        assertEquals(SafetyRiskTier.SAFE_BLOATWARE, bloatReport.riskTier)
        assertFalse(bloatReport.isHardGated)
    }

    @Test
    fun shellEscaperRejectsProtectedRootsAndTraversal() {
        assertTrue(ShellEscaper.isValidPackageName("com.miui.securitycenter"))
        assertFalse(ShellEscaper.isValidPackageName("com.bad; rm -rf /"))

        var threwOnRoot = false
        try {
            ShellEscaper.requireSafeDeletablePath("/data/user/0")
        } catch (_: IllegalArgumentException) {
            threwOnRoot = true
        }
        assertTrue(threwOnRoot)
    }

    @Test
    fun operationPlannerBuildsPromoteAndConvertScriptsSafely() {
        val updatedApp = sampleApp(
            pkg = "com.miui.weather2",
            isSystem = true,
            isUpdated = true,
            activeSource = "/data/app/~~aa/com.miui.weather2-bb/base.apk",
            factorySource = "/product/priv-app/Weather/Weather.apk",
            splits = listOf("/data/app/~~aa/com.miui.weather2-bb/split_config.xxhdpi.apk"),
            partition = AppPartition.PRODUCT_PRIV
        )
        val pathMap = HyperOsPathMapper.buildPathMap(updatedApp)
        val promotePlan = SystemAppOperationPlanner.planPromoteUpdateToFactory(
            app = updatedApp,
            pathMap = pathMap,
            mode = ExecutionMode.SYSTEMLESS_OVERLAY
        )
        assertTrue(promotePlan.scriptPreview.contains("sysroot_manager_overlay"))
        assertTrue(promotePlan.scriptPreview.contains("split_config.xxhdpi.apk"))
        assertTrue(promotePlan.scriptPreview.contains("/data/system/package_cache/*"))

        val userApp = sampleApp(
            pkg = "org.example.tool",
            isSystem = false,
            activeSource = "/data/app/~~cc/org.example.tool-dd/base.apk",
            factorySource = null,
            partition = AppPartition.DATA,
            requestedPerms = listOf("android.permission.DUMP")
        )
        val toSysPlan = SystemAppOperationPlanner.planConvertUserToSystem(
            app = userApp,
            pathMap = HyperOsPathMapper.buildPathMap(userApp),
            destination = TargetSystemDestination.PRODUCT_PRIV_APP,
            mode = ExecutionMode.SYSTEMLESS_OVERLAY
        )
        assertTrue(toSysPlan.scriptPreview.contains("privapp-permissions-org.example.tool.xml"))
    }

    @Test
    fun recoveryGeneratorProducesValidFlashableZip() {
        val backups = listOf(
            BackupRecord(
                id = "20261209_com.miui.msa.global",
                packageName = "com.miui.msa.global",
                appLabel = "MSA",
                originalFactoryPath = "/product/app/MSA",
                backupDirPath = "/data/adb/sysroot_backups/20261209_com.miui.msa.global",
                timestampLabel = "20261209_051500",
                operationTag = "UNINSTALL_PURGE"
            )
        )
        val bundle = RecoveryScriptGenerator.generate(RecoveryOptions(), backups)
        assertTrue(bundle.updateBinaryScript.startsWith("#!/sbin/sh"))
        assertTrue(bundle.updateBinaryScript.contains("sysroot_manager_overlay"))
        assertTrue(bundle.updateBinaryScript.contains("package_cache"))

        val out = ByteArrayOutputStream()
        RecoveryZipExporter.writeFlashableZip(bundle, out)

        val entries = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertTrue("META-INF/com/google/android/update-binary" in entries)
        assertTrue("META-INF/com/google/android/updater-script" in entries)
        assertTrue("sysroot_rescue.sh" in entries)
        assertTrue("README_RECOVERY.txt" in entries)
    }
}
