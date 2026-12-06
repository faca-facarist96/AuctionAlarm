package ch.auctionalarm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Gold = Color(0xFFE8B04B)
val Silver = Color(0xFFC8CCD2)
val Copper = Color(0xFFD08A55)
val Muted = Color(0xFF9A9088)
val Positive = Color(0xFF6BD48A)

private val scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF1A1208),
    primaryContainer = Color(0xFF4A3712),
    onPrimaryContainer = Color(0xFFFFE0A3),
    secondary = Color(0xFFB9A27A),
    onSecondary = Color(0xFF1A1208),
    secondaryContainer = Color(0xFF3A3124),
    onSecondaryContainer = Color(0xFFEFDFC2),
    background = Color(0xFF12100D),
    onBackground = Color(0xFFEDE6DD),
    surface = Color(0xFF12100D),
    onSurface = Color(0xFFEDE6DD),
    surfaceVariant = Color(0xFF2A241D),
    onSurfaceVariant = Color(0xFFCFC4B6),
    surfaceContainer = Color(0xFF1C1814),
    surfaceContainerHigh = Color(0xFF241F1A),
    surfaceContainerHighest = Color(0xFF2E2821),
    surfaceContainerLow = Color(0xFF181511),
    outline = Color(0xFF6E6355),
    outlineVariant = Color(0xFF3A332B),
    error = Color(0xFFFF8A80),
)

@Composable
fun AuctionTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}

/** WoW item quality colours. */
fun qualityColor(quality: String?): Color = when (quality?.uppercase()) {
    "POOR" -> Color(0xFF9D9D9D)
    "UNCOMMON" -> Color(0xFF3DDC3D)
    "RARE" -> Color(0xFF3D9BFF)
    "EPIC" -> Color(0xFFB45CF5)
    "LEGENDARY" -> Color(0xFFFF8000)
    "ARTIFACT" -> Color(0xFFE6CC80)
    "HEIRLOOM" -> Color(0xFF00CCFF)
    else -> Color(0xFFEDE6DD)
}
