package com.example.domain.model

data class RecoveryOptions(
    val disableSysRootOverlayModule: Boolean = true,
    val removeSysRootOverlayCompletely: Boolean = true,
    val restoreBackedUpPackages: Boolean = true,
    val wipePackageAndDalvikCache: Boolean = true,
    val enableMagiskKsuSafeMode: Boolean = false,
    val resetPackageRestrictions: Boolean = false,
    val attemptRwPartitionRestore: Boolean = false,
    val selectedPackagesToRestore: Set<String> = emptySet(),
    val targetDeviceLabel: String = "Android 17 / HyperOS 4 (A/B Dynamic Super)"
)

data class GeneratedRecoveryBundle(
    val updateBinaryScript: String,
    val updaterScriptStub: String,
    val standaloneRescueShellScript: String,
    val suggestedZipFileName: String,
    val suggestedShFileName: String
)
