package com.zeal.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.io.File

// Roboto Flex variable font. On Android the system ships Roboto Flex at one of
// the paths below. Display and headline styles use heavy weights with wide or
// condensed width axes; body and labels stay close to the normal width.
// If a device has no Roboto Flex file, the platform sans-serif is used.
private val RobotoFlexFile: File? = listOf(
    "/system/fonts/RobotoFlex-Regular.ttf",
    "/system/fonts/RobotoFlex.ttf",
    "/system/fonts/RobotoFlex-VF.ttf",
    "/product/fonts/RobotoFlex-Regular.ttf",
).map(::File).firstOrNull { it.isFile }

private fun flex(weight: FontWeight, width: Float): Font? {
    val file = RobotoFlexFile ?: return null
    return Font(
        file = file,
        weight = weight,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight.weight),
            FontVariation.width(width),
        ),
    )
}

private fun flexFamily(styles: List<Pair<FontWeight, Float>>): FontFamily {
    val fonts = styles.mapNotNull { (weight, width) -> flex(weight, width) }
    return if (fonts.isEmpty()) FontFamily.Default else FontFamily(fonts)
}

private val DisplayWide = flexFamily(
    listOf(
        FontWeight.Black to 120f,
        FontWeight.ExtraBold to 120f,
        FontWeight.Bold to 120f,
    ),
)
private val DisplayCondensed = flexFamily(
    listOf(
        FontWeight.Black to 78f,
        FontWeight.ExtraBold to 78f,
        FontWeight.Bold to 78f,
    ),
)
private val TitleFlex = flexFamily(
    listOf(
        FontWeight.ExtraBold to 108f,
        FontWeight.Bold to 108f,
        FontWeight.SemiBold to 108f,
    ),
)
private val BodyFlex = flexFamily(
    listOf(
        FontWeight.Bold to 100f,
        FontWeight.SemiBold to 100f,
        FontWeight.Medium to 100f,
        FontWeight.Normal to 100f,
    ),
)

val VineTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DisplayWide,
        fontWeight = FontWeight.Black,
        fontSize = 54.sp,
        lineHeight = 54.sp,
        letterSpacing = (-1.2).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = DisplayWide,
        fontWeight = FontWeight.Black,
        fontSize = 44.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.8).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = DisplayCondensed,
        fontWeight = FontWeight.Black,
        fontSize = 38.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = DisplayWide,
        fontWeight = FontWeight.Black,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = TitleFlex,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 27.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = DisplayCondensed,
        fontWeight = FontWeight.Black,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = TitleFlex,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.15.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.2.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = BodyFlex,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.5.sp,
    ),
)
