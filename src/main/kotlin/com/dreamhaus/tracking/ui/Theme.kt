package com.dreamhaus.tracking.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AppColors {
    val Primary = Color(0xFF1E4E79)
    val PrimaryDark = Color(0xFF143654)
    val PrimarySoft = Color(0xFFE7EFF7)
    val Accent = Color(0xFF2B7A78)
    val Background = Color(0xFFF5F7FA)
    val Surface = Color(0xFFFFFFFF)
    val Sidebar = Color(0xFF15263A)
    val SidebarItemActive = Color(0xFF244363)
    val SidebarText = Color(0xFFD5E1EE)
    val Border = Color(0xFFDCE3EC)
    val TextPrimary = Color(0xFF182230)
    val TextSecondary = Color(0xFF5D6B7C)

    val WeekendBg = Color(0xFFF1F3F6)
    val HoursCellBg = Color(0xFFE6F4EA)
    val HoursCellText = Color(0xFF176037)
    val DayOffBg = Color(0xFFFFF3DC)
    val DayOffText = Color(0xFF8A5A00)
    val SickBg = Color(0xFFFDE7E9)
    val SickText = Color(0xFFA01D26)
    val AbsentBg = Color(0xFFFECACA)
    val AbsentText = Color(0xFF991B1B)
    val VacationBg = Color(0xFFBAE6FD)
    val VacationText = Color(0xFF075985)
    val EmptyMarkerBg = Color(0xFFECEFF4)
    val Danger = Color(0xFFC0392B)
    val Success = Color(0xFF1E8449)
    val Warning = Color(0xFFB7791F)
}

private val LightColors = lightColorScheme(
    primary = AppColors.Primary,
    onPrimary = Color.White,
    primaryContainer = AppColors.PrimarySoft,
    onPrimaryContainer = AppColors.PrimaryDark,
    secondary = AppColors.Accent,
    onSecondary = Color.White,
    background = AppColors.Background,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.Surface,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = Color(0xFFEEF2F6),
    onSurfaceVariant = AppColors.TextSecondary,
    outline = AppColors.Border,
    error = AppColors.Danger,
    onError = Color.White
)

@Composable
fun DreamHausTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
