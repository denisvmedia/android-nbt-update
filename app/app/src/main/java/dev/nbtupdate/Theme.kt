package dev.nbtupdate

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Cool slate with the amber of a dashboard at night. Amber means "in progress", green "confirmed", red "stopped".
private val Day = lightColorScheme(
    primary = Color(0xFF17405C), onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E4F0), onPrimaryContainer = Color(0xFF0C2C42),
    secondary = Color(0xFF8A4B00), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE6C4), onSecondaryContainer = Color(0xFF4F2C00),
    tertiary = Color(0xFF0F6B49), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD2F0E1), onTertiaryContainer = Color(0xFF08442D),
    error = Color(0xFFA83222), onError = Color.White,
    errorContainer = Color(0xFFFCDDD7), onErrorContainer = Color(0xFF6D190D),
    background = Color(0xFFEDF1F4), onBackground = Color(0xFF14202B),
    surface = Color(0xFFEDF1F4), onSurface = Color(0xFF14202B),
    surfaceVariant = Color(0xFFDFE6EB), onSurfaceVariant = Color(0xFF4E5D6A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8FAFB),
    surfaceContainer = Color(0xFFF3F6F8), surfaceContainerHigh = Color(0xFFE6ECF0),
    surfaceContainerHighest = Color(0xFFDFE6EB),
    outline = Color(0xFF6B7B88), outlineVariant = Color(0xFFCBD5DC),
    inverseSurface = Color(0xFF14212C), inverseOnSurface = Color(0xFFE6EDF2), inversePrimary = Color(0xFFFFB155),
)

private val Night = darkColorScheme(
    primary = Color(0xFFFFB155), onPrimary = Color(0xFF3A2000),
    primaryContainer = Color(0xFF5A3600), onPrimaryContainer = Color(0xFFFFDDB3),
    secondary = Color(0xFFFFB155), onSecondary = Color(0xFF3A2000),
    secondaryContainer = Color(0xFF45300F), onSecondaryContainer = Color(0xFFFFDDB3),
    tertiary = Color(0xFF6FD6A4), onTertiary = Color(0xFF00391F),
    tertiaryContainer = Color(0xFF17402E), onTertiaryContainer = Color(0xFFB6EFD2),
    error = Color(0xFFFF9C8A), onError = Color(0xFF561108),
    errorContainer = Color(0xFF50231B), onErrorContainer = Color(0xFFFFD9D1),
    background = Color(0xFF0E141A), onBackground = Color(0xFFE6EDF2),
    surface = Color(0xFF0E141A), onSurface = Color(0xFFE6EDF2),
    surfaceVariant = Color(0xFF26323D), onSurfaceVariant = Color(0xFFA3B3C0),
    surfaceContainerLowest = Color(0xFF17202A), surfaceContainerLow = Color(0xFF17202A),
    surfaceContainer = Color(0xFF1B2530), surfaceContainerHigh = Color(0xFF212D38),
    surfaceContainerHighest = Color(0xFF2A3743),
    outline = Color(0xFF7E909E), outlineVariant = Color(0xFF33424F),
    inverseSurface = Color(0xFF2A3743), inverseOnSurface = Color(0xFFE6EDF2), inversePrimary = Color(0xFFFFB155),
)

/** The instrument panel keeps its colors in both themes, as a real one does. */
object Panel {
    val back = Color(0xFF14212C)
    val ink = Color(0xFFE6EDF2)
    val muted = Color(0xFF9BADBB)
    val idle = Color(0xFF44545F)
    val tile = Color(0xFF21313E)
    val amber = Color(0xFFFFB155)
    val green = Color(0xFF6FD6A4)
    val red = Color(0xFFFF8A75)
}

/** Brighter than [Day]'s secondary, which has to stay readable as text. */
@Composable
fun progressColor() = if (MaterialTheme.colorScheme.background == Day.background) Color(0xFFD07A12) else Panel.amber

private val Type = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        headlineMedium = headlineMedium.copy(
            fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 33.sp, letterSpacing = (-0.3).sp,
        ),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.1.sp),
        labelLarge = labelLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    )
}

@Composable
fun AppTheme(night: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (night) Night else Day,
    typography = Type,
    shapes = Shapes(
        small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(26.dp),
    ),
    content = content,
)
