package jp.nananek.elaws.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ElawsColors = lightColorScheme(
    primary = ElawsAccent,
    onPrimary = Color.White,
    primaryContainer = ElawsAccentSoft,
    onPrimaryContainer = ElawsAccentStrong,
    secondary = ElawsMuted,
    onSecondary = Color.White,
    secondaryContainer = ElawsSurfaceMuted,
    onSecondaryContainer = ElawsInk,
    tertiary = ElawsAccent,
    background = ElawsBg,
    onBackground = ElawsInk,
    surface = ElawsSurface,
    onSurface = ElawsInk,
    surfaceVariant = ElawsSurfaceMuted,
    onSurfaceVariant = ElawsMuted,
    outline = ElawsBorder,
    outlineVariant = ElawsBorder,
    error = ElawsDanger,
    onError = Color.White,
    errorContainer = ElawsDangerSoft,
    onErrorContainer = ElawsDanger,
)

private val ElawsShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun ElawsTheme(content: @Composable () -> Unit) {
    // The web design rules intentionally keep one light theme. Do not follow
    // the system dark theme here unless the user asks for it.
    MaterialTheme(
        colorScheme = ElawsColors,
        typography = ElawsTypography,
        shapes = ElawsShapes,
        content = content,
    )
}
