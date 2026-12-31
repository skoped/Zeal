package com.zeal.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val ZealLightColorScheme = lightColorScheme(
    primary = ZealViolet40,
    onPrimary = Color.White,
    primaryContainer = ZealViolet90,
    onPrimaryContainer = ZealViolet10,
    secondary = ZealBerry40,
    onSecondary = Color.White,
    secondaryContainer = ZealBerry90,
    onSecondaryContainer = ZealBerry10,
    tertiary = ZealTeal40,
    onTertiary = Color.White,
    tertiaryContainer = ZealTeal90,
    onTertiaryContainer = ZealTeal10,
    error = ZealError40,
    onError = Color.White,
    errorContainer = ZealError90,
    onErrorContainer = ZealError10,
    background = ZealNeutral99,
    onBackground = ZealNeutral10,
    surface = ZealNeutral99,
    onSurface = ZealNeutral10,
    surfaceVariant = ZealNeutralVariant90,
    onSurfaceVariant = ZealNeutralVariant30,
    outline = ZealNeutralVariant50,
    outlineVariant = ZealNeutralVariant80,
    surfaceTint = ZealViolet40,
    inverseSurface = ZealNeutral20,
    inverseOnSurface = ZealNeutral95,
    inversePrimary = ZealViolet80,
    surfaceDim = Color(0xFFE3D8EC),
    surfaceBright = Color(0xFFFFF8FF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F1FF),
    surfaceContainer = Color(0xFFF2E9FA),
    surfaceContainerHigh = Color(0xFFECE2F5),
    surfaceContainerHighest = Color(0xFFE5DAEF),
)

private val ZealDarkColorScheme = darkColorScheme(
    primary = ZealViolet80,
    onPrimary = ZealViolet20,
    primaryContainer = ZealViolet30,
    onPrimaryContainer = ZealViolet90,
    secondary = ZealBerry80,
    onSecondary = ZealBerry20,
    secondaryContainer = ZealBerry30,
    onSecondaryContainer = ZealBerry90,
    tertiary = ZealTeal80,
    onTertiary = ZealTeal20,
    tertiaryContainer = ZealTeal30,
    onTertiaryContainer = ZealTeal90,
    error = ZealError80,
    onError = ZealError20,
    errorContainer = ZealError30,
    onErrorContainer = ZealError90,
    background = ZealNeutral10,
    onBackground = ZealNeutral90,
    surface = ZealNeutral10,
    onSurface = ZealNeutral90,
    surfaceVariant = ZealNeutralVariant30,
    onSurfaceVariant = ZealNeutralVariant80,
    outline = ZealNeutralVariant60,
    outlineVariant = ZealNeutralVariant30,
    surfaceTint = ZealViolet80,
    inverseSurface = ZealNeutral90,
    inverseOnSurface = ZealNeutral20,
    inversePrimary = ZealViolet40,
    surfaceDim = Color(0xFF0D0717),
    surfaceBright = Color(0xFF2A2135),
    surfaceContainerLowest = Color(0xFF0D0717),
    surfaceContainerLow = Color(0xFF1B1326),
    surfaceContainer = Color(0xFF20182B),
    surfaceContainerHigh = Color(0xFF2A2135),
    surfaceContainerHighest = Color(0xFF352C40),
)

// Expressive silhouette: large 28dp corners on cards and dialogs, pills on actions.
val ZealCardShape: Shape = RoundedCornerShape(28.dp)
val ZealHeroShape: Shape = RoundedCornerShape(36.dp)
val ZealPressedShape: Shape = RoundedCornerShape(20.dp)
val ZealButtonShape: Shape = RoundedCornerShape(50)
val ZealPillShape: Shape = RoundedCornerShape(50)
val ZealDialogShape: Shape = RoundedCornerShape(28.dp)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
    largeIncreased = RoundedCornerShape(24.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(44.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WayondroidTheme(darkTheme: Boolean = isSystemInDarkTheme(), dynamicColor: Boolean = true, content: @Composable () -> Unit) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ZealDarkColorScheme
        else -> ZealLightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ExpressiveShapes,
        typography = VineTypography,
        content = content,
    )
}
