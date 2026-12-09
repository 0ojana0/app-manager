package com.example.domain.model

enum class SafetyRiskTier(
    val label: String,
    val shortLabel: String,
    val recommendation: String
) {
    CRITICAL_BOOTLOOP(
        label = "CRITICAL — BOOTLOOP RISK",
        shortLabel = "CRITICAL",
        recommendation = "Do NOT uninstall. Removing this package will likely cause a bootloop or brick HyperOS / Android SystemUI."
    ),
    HIGH_SYSTEM_INSTABILITY(
        label = "HIGH — SYSTEM INSTABILITY",
        shortLabel = "HIGH RISK",
        recommendation = "Removing this package breaks major OS subsystems, radios, Play Services, or core IPC dependencies."
    ),
    MODERATE_FEATURE_LOSS(
        label = "MODERATE — FEATURE LOSS",
        shortLabel = "MODERATE",
        recommendation = "Safe to disable or convert, but uninstalling removes built-in OEM utilities or companion features."
    ),
    SAFE_BLOATWARE(
        label = "SAFE — REMOVABLE / PRELOAD",
        shortLabel = "SAFE",
        recommendation = "Known telemetry, promotional preload, or standalone app with no detected critical reverse dependencies."
    )
}

data class SafetyWarning(
    val code: String,
    val title: String,
    val detail: String,
    val severity: SafetyRiskTier
)

data class SafetyReport(
    val packageName: String,
    val riskTier: SafetyRiskTier,
    val riskScore: Int, // 0..100
    val isHardGated: Boolean,
    val warnings: List<SafetyWarning>,
    val dependentPackages: List<String>,
    val sharedUidPeers: List<String>,
    val knownCategoryNote: String?
)
