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

// Product direction: pale yellow remains the app's primary visual identity.
// Feature screens should use these theme colors for their surfaces and actions.
private val Palette = lightColorScheme(
    // Keep text accents readable; pale yellow fills use primaryContainer.
    primary = Color(0xFF756021), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFF0B8), onPrimaryContainer = Color(0xFF443511),
    inversePrimary = Color(0xFFE8CF7A),
    secondary = Color(0xFF6B6546), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEE7CA), onSecondaryContainer = Color(0xFF3E3926),
    tertiary = Color(0xFF815A31), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF9E5C9), onTertiaryContainer = Color(0xFF4B3218),
    background = Color(0xFFFFFBEB), onBackground = Color(0xFF342E1F),
    surface = Color(0xFFFFFEF8), onSurface = Color(0xFF342E1F),
    surfaceVariant = Color(0xFFF5ECCE), onSurfaceVariant = Color(0xFF665D42),
    surfaceTint = Color(0xFF756021),
    inverseSurface = Color(0xFF383222), inverseOnSurface = Color(0xFFFFF6D9),
    surfaceBright = Color(0xFFFFFEF8), surfaceDim = Color(0xFFE4DCC1),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFDF3),
    surfaceContainer = Color(0xFFFFF8E0), surfaceContainerHigh = Color(0xFFFFF3CF),
    surfaceContainerHighest = Color(0xFFF3E7BE),
    outline = Color(0xFF82764F), outlineVariant = Color(0xFFE1D5AE),
    error = Color(0xFFB3261E),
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
