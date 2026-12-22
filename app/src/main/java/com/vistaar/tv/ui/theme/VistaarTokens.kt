package com.vistaar.tv.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vistaar.tv.R

/** Design tokens from ANDROID_GUIDE.md -- colour, type, spacing/radius and motion. Values here are the
 * source of truth over the artboards (the guide itself says so); layout fidelity still comes from each screen's
 * own artboard. */
object N {
    val bg = Color(0xFF07080A)
    val surface1 = Color(0xFF111318)
    val surface2 = Color(0xFF16191F)
    val surface3 = Color(0xFF20242C)
    val textPrimary = Color(0xFFF5F6F8)
    val textSecondary = Color(0xFFA3A9B4)
    val textTertiary = Color(0xFF7E8592)
    val accent = Color(0xFF5AA9FF)
    val accentGradientStart = Color(0xFF9CD0FF)
    val accentGradientEnd = Color(0xFF2F7BFF)
    val live = Color(0xFFE5262F)
    val warn = Color(0xFFF2B544)
    val outline = Color(0x29FFFFFF) // rgba(255,255,255,0.16)
    val divider = Color(0x0FFFFFFF) // rgba(255,255,255,0.06)
    val primaryButtonFill = Color(0xFFF5F6F8)
    val primaryButtonText = Color(0xFF07080A)
}

object Spacing { val x4 = 4; val x8 = 8; val x12 = 12; val x16 = 16; val x20 = 20; val x24 = 24; val x32 = 32; val x40 = 40 }

object Radius { val chip = 20; val control = 16; val cardRail = 14; val cardHero = 22; val sheet = 28 }

/** CubicBezierEasing(0.2, 0, 0, 1) -- "emphasised decel", used for every motion spec unless noted. */
val EmphasizedDecel = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private val geist = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
)
val geistMono = FontFamily(
    Font(R.font.geist_mono_regular, FontWeight.Normal),
    Font(R.font.geist_mono_medium, FontWeight.Medium),
)

val VistaarTypography = Typography(
    displayLarge = TextStyle(fontFamily = geist, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.02).em),
    headlineLarge = TextStyle(fontFamily = geist, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.02).em),
    titleLarge = TextStyle(fontFamily = geist, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.01).em),
    titleMedium = TextStyle(fontFamily = geist, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontFamily = geist, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = geist, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontFamily = geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = geist, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = geist, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.08.em),
)
// Mono (channel numbers, times, scores): apply geistMono + VistaarTypography.bodySmall.copy(fontFamily = geistMono)
