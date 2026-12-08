package com.xguard.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light monochrome palette
val LightBackground = Color(0xFFFFFFFF)
val LightOnBackground = Color(0xFF111111)
val LightSurface = Color(0xFFFFFFFF)
val LightOnSurface = Color(0xFF111111)
val LightSurfaceVariant = Color(0xFFF4F4F5)
val LightOnSurfaceVariant = Color(0xFF52525B)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFFAFAFA)
val LightSurfaceContainer = Color(0xFFF4F4F5)
val LightSurfaceContainerHigh = Color(0xFFECECEF)
val LightSurfaceContainerHighest = Color(0xFFE4E4E7)
val LightPrimary = Color(0xFF111111)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFE4E4E7)
val LightOnPrimaryContainer = Color(0xFF111111)
val LightSecondary = Color(0xFF3F3F46)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFF4F4F5)
val LightOnSecondaryContainer = Color(0xFF18181B)
val LightTertiary = Color(0xFF52525B)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFE4E4E7)
val LightOnTertiaryContainer = Color(0xFF18181B)
val LightOutline = Color(0xFFD4D4D8)
val LightOutlineVariant = Color(0xFFE4E4E7)
val LightError = Color(0xFFB91C1C)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFEE2E2)
val LightOnErrorContainer = Color(0xFF7F1D1D)

// Dark monochrome palette
val DarkBackground = Color(0xFF09090B)
val DarkOnBackground = Color(0xFFFAFAFA)
val DarkSurface = Color(0xFF09090B)
val DarkOnSurface = Color(0xFFFAFAFA)
val DarkSurfaceVariant = Color(0xFF18181B)
val DarkOnSurfaceVariant = Color(0xFFA1A1AA)
val DarkSurfaceContainerLowest = Color(0xFF09090B)
val DarkSurfaceContainerLow = Color(0xFF121215)
val DarkSurfaceContainer = Color(0xFF18181B)
val DarkSurfaceContainerHigh = Color(0xFF222226)
val DarkSurfaceContainerHighest = Color(0xFF27272A)
val DarkPrimary = Color(0xFFFAFAFA)
val DarkOnPrimary = Color(0xFF09090B)
val DarkPrimaryContainer = Color(0xFF27272A)
val DarkOnPrimaryContainer = Color(0xFFFAFAFA)
val DarkSecondary = Color(0xFFD4D4D8)
val DarkOnSecondary = Color(0xFF18181B)
val DarkSecondaryContainer = Color(0xFF27272A)
val DarkOnSecondaryContainer = Color(0xFFFAFAFA)
val DarkTertiary = Color(0xFFA1A1AA)
val DarkOnTertiary = Color(0xFF09090B)
val DarkTertiaryContainer = Color(0xFF27272A)
val DarkOnTertiaryContainer = Color(0xFFE4E4E7)
val DarkOutline = Color(0xFF3F3F46)
val DarkOutlineVariant = Color(0xFF27272A)
val DarkError = Color(0xFFF87171)
val DarkOnError = Color(0xFF450A0A)
val DarkErrorContainer = Color(0xFF7F1D1D)
val DarkOnErrorContainer = Color(0xFFFEE2E2)

val XGuardLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

val XGuardDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

@Immutable
data class XGuardStatusColors(
    val armed: Color,
    val onArmed: Color,
    val armedContainer: Color,
    val attentionRequired: Color,
    val onAttentionRequired: Color,
    val attentionRequiredContainer: Color,
    val disabled: Color,
    val onDisabled: Color,
    val disabledContainer: Color,
    val breakIn: Color,
    val onBreakIn: Color,
    val breakInContainer: Color,
)

val LightStatusColors = XGuardStatusColors(
    armed = Color(0xFF166534),
    onArmed = Color(0xFF14532D),
    armedContainer = Color(0xFFDCFCE7),
    attentionRequired = Color(0xFF92400E),
    onAttentionRequired = Color(0xFF78350F),
    attentionRequiredContainer = Color(0xFFFEF3C7),
    disabled = Color(0xFF52525B),
    onDisabled = Color(0xFF27272A),
    disabledContainer = Color(0xFFE4E4E7),
    breakIn = Color(0xFFB91C1C),
    onBreakIn = Color(0xFF7F1D1D),
    breakInContainer = Color(0xFFFEE2E2),
)

val DarkStatusColors = XGuardStatusColors(
    armed = Color(0xFF4ADE80),
    onArmed = Color(0xFFDCFCE7),
    armedContainer = Color(0xFF052E16),
    attentionRequired = Color(0xFFFBBF24),
    onAttentionRequired = Color(0xFFFEF3C7),
    attentionRequiredContainer = Color(0xFF451A03),
    disabled = Color(0xFFA1A1AA),
    onDisabled = Color(0xFFE4E4E7),
    disabledContainer = Color(0xFF27272A),
    breakIn = Color(0xFFF87171),
    onBreakIn = Color(0xFFFEE2E2),
    breakInContainer = Color(0xFF450A0A),
)
