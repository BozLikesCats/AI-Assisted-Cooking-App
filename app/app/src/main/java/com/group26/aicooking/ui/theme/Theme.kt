package com.group26.aicooking.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Palette = lightColorScheme(
    primary = Color(0xFF245A42), onPrimary = Color.White,
    primaryContainer = Color(0xFFE1EDDE), onPrimaryContainer = Color(0xFF183E2C),
    secondary = Color(0xFF9B3F25), secondaryContainer = Color(0xFFF1E6D4),
    background = Color(0xFFFAF8F2), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEDF0E7), onSurface = Color(0xFF202B25), onBackground = Color(0xFF202B25),
    onSurfaceVariant = Color(0xFF526057), outlineVariant = Color(0xFFDDE3D8), error = Color(0xFFB3261E),
)

@Composable
fun CookingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Palette,
        typography = Typography(
            headlineLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp),
            headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp),
            titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp),
            titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
            bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        ),
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(20.dp)),
        content = content,
    )
}
