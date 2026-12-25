package com.bl4ckswordsman.nekoyume.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

// Brand seed color — calm teal-blue representing relaxation and focus.
val SeedColor = Color(0xFF006A6B)

// Material 3 tonal palette — Light scheme (contrast-verified against M3 guidelines).
internal val LightPrimary = Color(0xFF006A6B)
internal val LightOnPrimary = Color(0xFFFFFFFF)
internal val LightPrimaryContainer = Color(0xFF9CF1F2)
internal val LightOnPrimaryContainer = Color(0xFF002020)
internal val LightSecondary = Color(0xFF4A6363)
internal val LightOnSecondary = Color(0xFFFFFFFF)
internal val LightSecondaryContainer = Color(0xFFCCE8E7)
internal val LightOnSecondaryContainer = Color(0xFF051F1F)
internal val LightTertiary = Color(0xFF4B607C)
internal val LightOnTertiary = Color(0xFFFFFFFF)
internal val LightTertiaryContainer = Color(0xFFD3E4FF)
internal val LightOnTertiaryContainer = Color(0xFF041C35)
internal val LightBackground = Color(0xFFF4FBFB)
internal val LightOnBackground = Color(0xFF161D1D)
internal val LightSurface = Color(0xFFF4FBFB)
internal val LightOnSurface = Color(0xFF161D1D)
internal val LightSurfaceVariant = Color(0xFFDAE5E4)
internal val LightOnSurfaceVariant = Color(0xFF3F4948)
internal val LightOutline = Color(0xFF6F7979)
internal val LightOutlineVariant = Color(0xFFBEC9C8)
internal val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
internal val LightSurfaceContainerLow = Color(0xFFEFF5F4)
internal val LightSurfaceContainer = Color(0xFFE9EFEF)
internal val LightSurfaceContainerHigh = Color(0xFFE3E9E9)
internal val LightSurfaceContainerHighest = Color(0xFFDDE4E3)

// Material 3 tonal palette — Dark scheme.
internal val DarkPrimary = Color(0xFF80D4D5)
internal val DarkOnPrimary = Color(0xFF003737)
internal val DarkPrimaryContainer = Color(0xFF004F50)
internal val DarkOnPrimaryContainer = Color(0xFF9CF1F2)
internal val DarkSecondary = Color(0xFFB0CCCB)
internal val DarkOnSecondary = Color(0xFF1B3535)
internal val DarkSecondaryContainer = Color(0xFF324B4B)
internal val DarkOnSecondaryContainer = Color(0xFFCCE8E7)
internal val DarkTertiary = Color(0xFFB3C8E8)
internal val DarkOnTertiary = Color(0xFF1C314B)
internal val DarkTertiaryContainer = Color(0xFF334863)
internal val DarkOnTertiaryContainer = Color(0xFFD3E4FF)
internal val DarkBackground = Color(0xFF0E1515)
internal val DarkOnBackground = Color(0xFFDDE4E3)
internal val DarkSurface = Color(0xFF0E1515)
internal val DarkOnSurface = Color(0xFFDDE4E3)
internal val DarkSurfaceVariant = Color(0xFF3F4948)
internal val DarkOnSurfaceVariant = Color(0xFFBEC9C8)
internal val DarkOutline = Color(0xFF889392)
internal val DarkOutlineVariant = Color(0xFF3F4948)
internal val DarkSurfaceContainerLowest = Color(0xFF090F0F)
internal val DarkSurfaceContainerLow = Color(0xFF161D1D)
internal val DarkSurfaceContainer = Color(0xFF1A2121)
internal val DarkSurfaceContainerHigh = Color(0xFF252B2B)
internal val DarkSurfaceContainerHighest = Color(0xFF2F3636)

/**
 * Single semantic color extension for playback-specific visuals not covered by standard M3 roles.
 */
object AppColorsExtension {
    val playingState = Color(0xFF2E7D32)
    val pausedState = Color(0xFF757575)
    val soundWave = Color(0xFF00838F)
    val relaxationTint = Color(0xFF80CBC4)
}

val ColorScheme.appColors: AppColorsExtension
    get() = AppColorsExtension
