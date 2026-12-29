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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val VineLightColorScheme = lightColorScheme(
    primary = VineGreen40,
    onPrimary = VineNeutral99,
    primaryContainer = VineGreen90,
    onPrimaryContainer = VineGreen10,
    secondary = VineBrown40,
    onSecondary = VineNeutral99,
    secondaryContainer = VineBrown90,
    onSecondaryContainer = VineBrown10,
    tertiary = VineTeal40,
    onTertiary = VineNeutral99,
    tertiaryContainer = VineTeal90,
    onTertiaryContainer = VineTeal10,
    error = VineError40,
    onError = VineNeutral99,
    errorContainer = VineError90,
    onErrorContainer = VineError10,
    background = VineNeutral99,
    onBackground = VineNeutral10,
    surface = VineNeutral99,
    onSurface = VineNeutral10,
    surfaceVariant = VineNeutralVariant90,
    onSurfaceVariant = VineNeutralVariant30,
    outline = VineNeutralVariant50,
    outlineVariant = VineNeutralVariant80,
    surfaceTint = VineGreen40,
    inverseSurface = VineNeutral20,
    inverseOnSurface = VineNeutral95,
    inversePrimary = VineGreen80,
    surfaceDim = VineNeutralVariant90,
    surfaceBright = VineNeutral99,
    surfaceContainerLowest = VineNeutral99,
    surfaceContainerLow = VineNeutral95,
    surfaceContainer = VineNeutral90,
    surfaceContainerHigh = VineNeutralVariant90,
    surfaceContainerHighest = VineNeutralVariant80,
)

private val VineDarkColorScheme = darkColorScheme(
    primary = VineGreen80,
    onPrimary = VineGreen20,
    primaryContainer = VineGreen30,
    onPrimaryContainer = VineGreen90,
    secondary = VineBrown80,
    onSecondary = VineBrown20,
    secondaryContainer = VineBrown30,
    onSecondaryContainer = VineBrown90,
    tertiary = VineTeal80,
    onTertiary = VineTeal20,
    tertiaryContainer = VineTeal30,
    onTertiaryContainer = VineTeal90,
    error = VineError80,
    onError = VineError20,
    errorContainer = VineError30,
    onErrorContainer = VineError90,
    background = VineNeutral10,
    onBackground = VineNeutral90,
    surface = VineNeutral10,
    onSurface = VineNeutral90,
    surfaceVariant = VineNeutralVariant30,
    onSurfaceVariant = VineNeutralVariant80,
    outline = VineNeutralVariant60,
    outlineVariant = VineNeutralVariant30,
    surfaceTint = VineGreen80,
    inverseSurface = VineNeutral90,
    inverseOnSurface = VineNeutral20,
    inversePrimary = VineGreen40,
    surfaceDim = VineNeutral10,
    surfaceBright = VineNeutral20,
    surfaceContainerLowest = VineNeutral10,
    surfaceContainerLow = VineNeutral20,
    surfaceContainer = VineNeutral20,
    surfaceContainerHigh = VineNeutralVariant30,
    surfaceContainerHighest = VineNeutralVariant30,
)

// Material 3 Expressive shape scale: softer small pieces and more rounded large surfaces.
private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLargeIncreased = RoundedCornerShape(28.dp),
    extraExtraLarge = RoundedCornerShape(40.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WayondroidTheme(darkTheme: Boolean = isSystemInDarkTheme(), dynamicColor: Boolean = true, content: @Composable () -> Unit) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> VineDarkColorScheme
        else -> VineLightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // enableEdgeToEdge() in MainActivity already makes the bars transparent, only icon appearance is set here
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
