package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.example.ui.designsystem.LocalLabTokens
import com.example.ui.designsystem.PrecisionBenchDarkTokens

private val LabDarkColorScheme = darkColorScheme(
  primary = LabCyan,
  onPrimary = LabOnAccent,
  primaryContainer = LabCyanContainer,
  onPrimaryContainer = LabCyan,
  secondary = LabEmerald,
  onSecondary = LabOnAccent,
  tertiary = LabAmber,
  onTertiary = LabOnAccent,
  background = LabCanvasBg,
  onBackground = LabTextPrimary,
  surface = LabSurface,
  onSurface = LabTextPrimary,
  surfaceVariant = LabSurfaceElevated,
  onSurfaceVariant = LabTextSecondary,
  outline = LabBorderSubtle,
  outlineVariant = LabSurfaceContainer,
  error = LabDanger,
  onError = LabTextPrimary,
)

private val LabShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(18.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun FieldLabTheme(content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalLabTokens provides PrecisionBenchDarkTokens) {
    MaterialTheme(
      colorScheme = LabDarkColorScheme,
      typography = LabTypography,
      shapes = LabShapes,
      content = content,
    )
  }
}
