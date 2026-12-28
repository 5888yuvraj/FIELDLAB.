package com.example.ui.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabBorderFocused
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabOnAccent
import com.example.ui.theme.LabSurface as LabSurfaceColor
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.SpaceGroteskFontFamily

/**
 * Branch identifiers for centralized accent-color lookup.
 * Includes active labs plus calibrated extension points for future syllabus branches.
 */
enum class LabBranchId {
  ELECTROMAGNETISM,
  OSCILLATIONS_WAVES,
  ACOUSTICS,
  MECHANICS,
  OPTICS,
  THERMODYNAMICS,
  QUANTUM,
  FLUIDS,
  GRAVITATION,
  CIRCUITS,
  ENERGY_MATTER,
  MATH_FOUNDATIONS,
}

/** Semantic accent colors assigned per physics branch. */
@Immutable
data class LabBranchAccents(
  val electromagnetism: Color = LabCyan,        // #22D3EE
  val oscillationsWaves: Color = Color(0xFF38BDF8), // #38BDF8
  val acoustics: Color = LabAmberSoft,          // #FBBF24
  val mechanics: Color = LabEmerald,            // #34D399
  val optics: Color = LabViolet,                // #A78BFA
  val thermodynamics: Color = Color(0xFFFB7185),// #FB7185
  val quantum: Color = Color(0xFF818CF8),       // #818CF8
  val fluids: Color = Color(0xFF2DD4BF),        // #2DD4BF
  val gravitation: Color = LabBlue,             // #60A5FA
  val circuits: Color = Color(0xFFFACC15),      // #FACC15
  val energyMatter: Color = Color(0xFFFB923C),  // #FB923C
  val mathFoundations: Color = LabTextSecondary,// #94A3B8
) {
  fun accentFor(branch: LabBranchId): Color = when (branch) {
    LabBranchId.ELECTROMAGNETISM -> electromagnetism
    LabBranchId.OSCILLATIONS_WAVES -> oscillationsWaves
    LabBranchId.ACOUSTICS -> acoustics
    LabBranchId.MECHANICS -> mechanics
    LabBranchId.OPTICS -> optics
    LabBranchId.THERMODYNAMICS -> thermodynamics
    LabBranchId.QUANTUM -> quantum
    LabBranchId.FLUIDS -> fluids
    LabBranchId.GRAVITATION -> gravitation
    LabBranchId.CIRCUITS -> circuits
    LabBranchId.ENERGY_MATTER -> energyMatter
    LabBranchId.MATH_FOUNDATIONS -> mathFoundations
  }

  /** Subtle translucent fill derived from a branch accent for chips, badges, and highlights. */
  fun containerFor(accent: Color): Color = accent.copy(alpha = 0.16f)
}

/** Semantic color tokens for Precision Bench — Dark Scientific Instrument. */
@Immutable
data class LabColorTokens(
  val canvasBg: Color,
  val surface: Color,
  val surfaceElevated: Color,
  val surfaceContainer: Color,
  val borderSubtle: Color,
  val borderFocused: Color,
  val divider: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val textDisabled: Color,
  val onAccent: Color,
  val success: Color,
  val successContainer: Color,
  val warning: Color,
  val warningContainer: Color,
  val error: Color,
  val errorContainer: Color,
  val info: Color,
  val infoContainer: Color,
  val branches: LabBranchAccents,
)

/** Consistent 8dp-grid spacing and touch-target geometry tokens. */
@Immutable
data class LabSpacingTokens(
  val xxs: Dp = 4.dp,
  val xs: Dp = 8.dp,
  val sm: Dp = 12.dp,
  val md: Dp = 16.dp,
  val lg: Dp = 24.dp,
  val xl: Dp = 32.dp,
  val screenGutterCompact: Dp = 16.dp,
  val screenGutterExpanded: Dp = 24.dp,
  val sectionGap: Dp = 16.dp,
  val cardPadding: Dp = 16.dp,
  val cardPaddingCompact: Dp = 12.dp,
  val gridGap: Dp = 8.dp,
  val minTouchTarget: Dp = 48.dp,
)

/** Standardized corner radii and stroke widths (12dp controls/chips, 16dp cards). */
@Immutable
data class LabShapeTokens(
  val controlRadius: Dp = 12.dp,
  val cardRadius: Dp = 16.dp,
  val borderWidth: Dp = 1.dp,
  val borderWidthFocused: Dp = 1.5.dp,
  val dividerThickness: Dp = 1.dp,
  val control: RoundedCornerShape = RoundedCornerShape(12.dp),
  val chip: RoundedCornerShape = RoundedCornerShape(12.dp),
  val card: RoundedCornerShape = RoundedCornerShape(16.dp),
  val badge: RoundedCornerShape = RoundedCornerShape(999.dp),
)

/**
 * Semantic typography hierarchy built on bundled Space Grotesk and JetBrains Mono.
 * Telemetry and equation styles enable tabular numerals (`tnum`) to prevent layout jitter.
 * All styles maintain a `>= 11.sp` readability floor.
 */
@Immutable
data class LabTypographyTokens(
  val displayTitle: TextStyle = TextStyle(
    fontFamily = SpaceGroteskFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 22.sp,
    lineHeight = 28.sp,
    letterSpacing = (-0.3).sp,
  ),
  val screenTitle: TextStyle = TextStyle(
    fontFamily = SpaceGroteskFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 18.sp,
    lineHeight = 24.sp,
    letterSpacing = (-0.2).sp,
  ),
  val sectionTitle: TextStyle = TextStyle(
    fontFamily = SpaceGroteskFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 15.sp,
    lineHeight = 20.sp,
    letterSpacing = 0.sp,
  ),
  val cardTitle: TextStyle = TextStyle(
    fontFamily = SpaceGroteskFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 14.sp,
    lineHeight = 19.sp,
    letterSpacing = 0.sp,
  ),
  val body: TextStyle = TextStyle(
    fontFamily = SpaceGroteskFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 14.sp,
    lineHeight = 20.sp,
  ),
  val bodySecondary: TextStyle = TextStyle(
    fontFamily = SpaceGroteskFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 17.sp,
  ),
  val label: TextStyle = TextStyle(
    fontFamily = SpaceGroteskFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.1.sp,
  ),
  val microLabel: TextStyle = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.25.sp,
  ),
  val badge: TextStyle = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.35.sp,
  ),
  val telemetryValue: TextStyle = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 14.sp,
    lineHeight = 18.sp,
    fontFeatureSettings = "tnum",
  ),
  val telemetryCompact: TextStyle = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontFeatureSettings = "tnum",
  ),
  val equation: TextStyle = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    fontFeatureSettings = "tnum",
  ),
)

/** Complete token bundle for the Precision Bench design system. */
@Immutable
data class LabTokenSet(
  val colors: LabColorTokens,
  val spacing: LabSpacingTokens = LabSpacingTokens(),
  val shapes: LabShapeTokens = LabShapeTokens(),
  val typography: LabTypographyTokens = LabTypographyTokens(),
)

/** Default dark scientific-instrument token set matching existing FIELDLAB surfaces. */
val PrecisionBenchDarkTokens = LabTokenSet(
  colors = LabColorTokens(
    canvasBg = LabCanvasBg,
    surface = LabSurfaceColor,
    surfaceElevated = LabSurfaceElevated,
    surfaceContainer = LabSurfaceContainer,
    borderSubtle = LabBorderSubtle,
    borderFocused = LabBorderFocused,
    divider = Color(0xFF1A2740),
    textPrimary = LabTextPrimary,
    textSecondary = LabTextSecondary,
    textMuted = LabTextMuted,
    textDisabled = Color(0xFF475569),
    onAccent = LabOnAccent,
    success = LabEmerald,
    successContainer = Color(0xFF062D24),
    warning = LabAmberSoft,
    warningContainer = Color(0xFF2E2207),
    error = LabDanger,
    errorContainer = Color(0xFF330B16),
    info = Color(0xFF38BDF8),
    infoContainer = Color(0xFF082738),
    branches = LabBranchAccents(),
  ),
)

/** CompositionLocal providing active [LabTokenSet] throughout the UI hierarchy. */
val LocalLabTokens = staticCompositionLocalOf { PrecisionBenchDarkTokens }

/** Read-only accessor for the active Precision Bench design tokens. */
object LabTokens {
  val colors: LabColorTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalLabTokens.current.colors

  val spacing: LabSpacingTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalLabTokens.current.spacing

  val shapes: LabShapeTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalLabTokens.current.shapes

  val typography: LabTypographyTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalLabTokens.current.typography
}
