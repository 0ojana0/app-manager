package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.domain.model.SafetyRiskTier

@Immutable
data class SysRootSemanticColors(
    val riskSafe: Color,
    val riskSafeBg: Color,
    val riskModerate: Color,
    val riskModerateBg: Color,
    val riskHigh: Color,
    val riskHighBg: Color,
    val riskCritical: Color,
    val riskCriticalBg: Color,
    val codeSurface: Color,
    val hairlineBorder: Color,
    val accentCyan: Color,
    val accentCyanBg: Color
) {
    fun riskForeground(tier: SafetyRiskTier): Color = when (tier) {
        SafetyRiskTier.SAFE_BLOATWARE -> riskSafe
        SafetyRiskTier.MODERATE_FEATURE_LOSS -> riskModerate
        SafetyRiskTier.HIGH_SYSTEM_INSTABILITY -> riskHigh
        SafetyRiskTier.CRITICAL_BOOTLOOP -> riskCritical
    }

    fun riskContainer(tier: SafetyRiskTier): Color = when (tier) {
        SafetyRiskTier.SAFE_BLOATWARE -> riskSafeBg
        SafetyRiskTier.MODERATE_FEATURE_LOSS -> riskModerateBg
        SafetyRiskTier.HIGH_SYSTEM_INSTABILITY -> riskHighBg
        SafetyRiskTier.CRITICAL_BOOTLOOP -> riskCriticalBg
    }
}

val LocalSysRootColors = staticCompositionLocalOf {
    SysRootSemanticColors(
        riskSafe = RiskSafe,
        riskSafeBg = RiskSafeBg,
        riskModerate = RiskModerate,
        riskModerateBg = RiskModerateBg,
        riskHigh = RiskHigh,
        riskHighBg = RiskHighBg,
        riskCritical = RiskCritical,
        riskCriticalBg = RiskCriticalBg,
        codeSurface = Color(0xFF070A0F),
        hairlineBorder = HairlineSlate,
        accentCyan = HyperCobalt,
        accentCyanBg = HyperCobaltDim
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = TerminalMint,
    onPrimary = Color(0xFF022018),
    primaryContainer = TerminalMintDim,
    onPrimaryContainer = TerminalMint,
    secondary = HyperCobalt,
    onSecondary = Color(0xFF042233),
    secondaryContainer = HyperCobaltDim,
    onSecondaryContainer = HyperCobalt,
    tertiary = HyperViolet,
    onTertiary = Color(0xFF1D1038),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = GraphiteSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CarbonSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerHighest = ElevatedCarbon,
    outline = HairlineSlate,
    outlineVariant = Color(0xFF1E2837),
    error = RiskCritical,
    onError = Color(0xFFFFFFFF),
    errorContainer = RiskCriticalBg,
    onErrorContainer = Color(0xFFFCA5A5)
)

private val LightColorScheme = lightColorScheme(
    primary = TerminalEmeraldLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = HyperCobaltLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF6D28D9),
    background = BlueprintBg,
    onBackground = TextPrimaryLight,
    surface = BlueprintSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = BlueprintSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = BlueprintOutline,
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

@Composable
fun SysRootTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) {
        SysRootSemanticColors(
            riskSafe = RiskSafe,
            riskSafeBg = RiskSafeBg,
            riskModerate = RiskModerate,
            riskModerateBg = RiskModerateBg,
            riskHigh = RiskHigh,
            riskHighBg = RiskHighBg,
            riskCritical = RiskCritical,
            riskCriticalBg = RiskCriticalBg,
            codeSurface = Color(0xFF070A0F),
            hairlineBorder = HairlineSlate,
            accentCyan = HyperCobalt,
            accentCyanBg = HyperCobaltDim
        )
    } else {
        SysRootSemanticColors(
            riskSafe = Color(0xFF059669),
            riskSafeBg = Color(0xFFD1FAE5),
            riskModerate = Color(0xFFD97706),
            riskModerateBg = Color(0xFFFEF3C7),
            riskHigh = Color(0xFFEA580C),
            riskHighBg = Color(0xFFFFEDD5),
            riskCritical = Color(0xFFDC2626),
            riskCriticalBg = Color(0xFFFEE2E2),
            codeSurface = Color(0xFFF1F5F9),
            hairlineBorder = BlueprintOutline,
            accentCyan = HyperCobaltLight,
            accentCyanBg = Color(0xFFE0F2FE)
        )
    }

    CompositionLocalProvider(LocalSysRootColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
