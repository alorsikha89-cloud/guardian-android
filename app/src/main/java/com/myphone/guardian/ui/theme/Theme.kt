package com.myphone.guardian.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GuardianGreen = Color(0xFF2E7D32)
val GuardianGreenLight = Color(0xFFE8F5E9)
val ChocolateDark = Color(0xFF5D4037)
val ChocolateLight = Color(0xFF8D6E63)
val ChocolateCream = Color(0xFFFFF8E1)

val RiskCriticalRed = Color(0xFFD32F2F)
val RiskCriticalBg = Color(0xFFFFEBEE)
val RiskHighOrange = Color(0xFFE65100)
val RiskHighBg = Color(0xFFFFF3E0)
val RiskMediumAmber = Color(0xFFF9A825)
val RiskMediumBg = Color(0xFFFFFDE7)
val RiskLowGreen = Color(0xFF2E7D32)
val RiskLowBg = Color(0xFFE8F5E9)

private val LightColors = lightColorScheme(
    primary = GuardianGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9),
    onPrimaryContainer = Color(0xFF1B5E20),
    secondary = ChocolateDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7CCC8),
    onSecondaryContainer = Color(0xFF3E2723),
    tertiary = ChocolateLight,
    background = Color(0xFFFAF9F7),
    surface = Color.White,
    surfaceVariant = Color(0xFFF3EFEA),
    error = RiskCriticalRed
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF003912),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFFBCAAA4),
    onSecondary = Color(0xFF3E2723),
    secondaryContainer = Color(0xFF4E342E),
    onSecondaryContainer = Color(0xFFD7CCC8),
    tertiary = ChocolateLight,
    background = Color(0xFF141210),
    surface = Color(0xFF1D1A18),
    surfaceVariant = Color(0xFF2B2522),
    error = Color(0xFFEF9A9A)
)

@Composable
fun GuardianTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}
