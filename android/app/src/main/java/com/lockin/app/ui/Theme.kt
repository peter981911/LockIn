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
    val Bg = Color(0xFF090B0F)
    val Surface = Color(0xFF12151C)
    val Surface2 = Color(0xFF191D27)
    val Surface3 = Color(0xFF222735)
    val Border = Color(0x18FFFFFF)
    val BorderStrong = Color(0x28FFFFFF)
    val Text = Color(0xFFF4F6FA)
    val TextSoft = Color(0xFFB8C0CF)
    val Muted = Color(0xFF7C879B)
    val Danger = Color(0xFFFF4F52)
    val DangerBg = Color(0x20FF4F52)
    val Amber = Color(0xFFF5A623)
    val AmberBg = Color(0x20F5A623)
    val Green = Color(0xFF22C55E)
    val GreenBg = Color(0x2022C55E)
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
        letterSpacing = (-0.4).sp,
        color = LockColors.Text
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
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
        fontWeight = FontWeight.SemiBold,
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
