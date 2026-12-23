package com.lockin.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object LockColors {
    val Bg = Color(0xFF080A0E)
    val Surface = Color(0xFF11141B)
    val Surface2 = Color(0xFF171B24)
    val Surface3 = Color(0xFF202634)
    val Border = Color(0x14FFFFFF)
    val BorderStrong = Color(0x24FFFFFF)
    val Text = Color(0xFFF5F7FB)
    val TextSoft = Color(0xFFBCC4D4)
    val Muted = Color(0xFF758096)
    val Danger = Color(0xFFFF4D52)
    val DangerBg = Color(0x1EFF4D52)
    val Amber = Color(0xFFF4A931)
    val AmberBg = Color(0x1EF4A931)
    val Green = Color(0xFF25C665)
    val GreenBg = Color(0x1E25C665)
}

private val DarkPalette = darkColorScheme(
    primary = LockColors.Text,
    onPrimary = LockColors.Bg,
    secondary = LockColors.Amber,
    background = LockColors.Bg,
    onBackground = LockColors.Text,
    surface = LockColors.Surface,
    onSurface = LockColors.Text,
    error = LockColors.Danger
)

private val LockTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        letterSpacing = (-0.5).sp,
        color = LockColors.Text
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = (-0.2).sp,
        color = LockColors.Text
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = LockColors.TextSoft
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        color = LockColors.Muted
    )
)

@Composable
fun LockInTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        typography = LockTypography,
        content = content
    )
}
