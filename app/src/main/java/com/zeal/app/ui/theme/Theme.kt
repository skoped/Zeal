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
    primary = ZealEmber40,
    onPrimary = ZealNeutral99,
    primaryContainer = ZealEmber90,
    onPrimaryContainer = ZealEmber10,
    secondary = ZealInk40,
    onSecondary = ZealNeutral99,
    secondaryContainer = ZealInk90,
    onSecondaryContainer = ZealInk10,
    tertiary = ZealTeal40,
    onTertiary = ZealNeutral99,
    tertiaryContainer = ZealTeal90,
    onTertiaryContainer = ZealTeal10,
    error = ZealError40,
    onError = ZealNeutral99,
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
    surfaceTint = ZealEmber40,
    inverseSurface = ZealNeutral20,
    inverseOnSurface = ZealNeutral95,
    inversePrimary = ZealEmber80,
    surfaceDim = ZealNeutralVariant90,
    surfaceBright = ZealNeutral99,
    surfaceContainerLowest = ZealNeutral99,
    surfaceContainerLow = ZealNeutral95,
    surfaceContainer = ZealNeutral90,
    surfaceContainerHigh = ZealNeutralVariant90,
    surfaceContainerHighest = ZealNeutralVariant80,
)

private val ZealDarkColorScheme = darkColorScheme(
    primary = ZealEmber80,
    onPrimary = ZealEmber20,
    primaryContainer = ZealEmber30,
    onPrimaryContainer = ZealEmber90,
    secondary = ZealInk80,
    onSecondary = ZealInk20,
    secondaryContainer = ZealInk30,
    onSecondaryContainer = ZealInk90,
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
    surfaceTint = ZealEmber80,
    inverseSurface = ZealNeutral90,
    inverseOnSurface = ZealNeutral20,
    inversePrimary = ZealEmber40,
    surfaceDim = ZealNeutral10,
    surfaceBright = ZealNeutral20,
    surfaceContainerLowest = Color(0xFF110D0B),
    surfaceContainerLow = Color(0xFF201B18),
    surfaceContainer = Color(0xFF261F1C),
    surfaceContainerHigh = Color(0xFF302824),
    surfaceContainerHighest = Color(0xFF3C332E),
)

// Zeal surface shape: large soft corners with one tighter "tab" corner so
// cards and hero panels have a consistent silhouette of their own.
val ZealCardShape: Shape = RoundedCornerShape(
    topStart = 26.dp,
    topEnd = 26.dp,
    bottomEnd = 26.dp,
    bottomStart = 10.dp,
)
val ZealHeroShape: Shape = RoundedCornerShape(
    topStart = 34.dp,
    topEnd = 34.dp,
    bottomEnd = 34.dp,
    bottomStart = 12.dp,
)
val ZealButtonShape: Shape = RoundedCornerShape(18.dp)
val ZealPillShape: Shape = RoundedCornerShape(50)
val ZealDialogShape: Shape = RoundedCornerShape(30.dp)

// Material 3 Expressive shape scale, aligned with the Zeal card silhouette.
private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
    largeIncreased = RoundedCornerShape(22.dp),
    extraLargeIncreased = RoundedCornerShape(30.dp),
    extraExtraLarge = RoundedCornerShape(38.dp),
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
