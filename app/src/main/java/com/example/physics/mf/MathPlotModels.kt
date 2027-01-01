package com.example.physics.mf

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round

/** A single plottable polyline series for [MathVisualPayload.LineChart]. */
data class MathSeries(
  val label: String,
  val xs: List<Double>,
  val ys: List<Double>,
  val colorRole: MathColorRole = MathColorRole.PRIMARY,
  val dashed: Boolean = false,
  val fillToZero: Boolean = false,
)

/** Semantic color roles mapped to LabTokens inside the UI Canvas renderer. */
enum class MathColorRole {
  PRIMARY,
  SECONDARY,
  TERTIARY,
  WARNING,
  ERROR,
  MUTED,
}

/** Optional marker overlaid on line charts, Argand diagrams, or vector plots. */
data class MathMarker(
  val x: Double,
  val y: Double,
  val label: String = "",
  val colorRole: MathColorRole = MathColorRole.WARNING,
)

/** Optional curve overlay (e.g., closed loop C for Green's theorem or polar circle). */
data class MathCurveOverlay(
  val xs: List<Double>,
  val ys: List<Double>,
  val colorRole: MathColorRole = MathColorRole.WARNING,
  val label: String = "",
)

/** Single bar entry for [MathVisualPayload.BarChart]. */
data class MathBar(
  val label: String,
  val value: Double,
  val colorRole: MathColorRole = MathColorRole.PRIMARY,
)

/** Sealed visual payload rendered by the Precision Bench Canvas in `MathScreen`. */
sealed interface MathVisualPayload {
  /** Standard 2D Cartesian curve/function/trajectory plot with NaN/Inf segment breaking. */
  data class LineChart(
    val title: String,
    val xLabel: String,
    val yLabel: String,
    val series: List<MathSeries>,
    val markers: List<MathMarker> = emptyList(),
    val xMinOverride: Double? = null,
    val xMaxOverride: Double? = null,
    val yMinOverride: Double? = null,
    val yMaxOverride: Double? = null,
  ) : MathVisualPayload

  /** 2D quiver / vector field plot with optional curve or point overlays. */
  data class VectorField2DPlot(
    val title: String,
    val xLabel: String,
    val yLabel: String,
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
    val gridN: Int,
    /** Flattened row-major (`iy * gridN + ix`) vector components. */
    val xs: DoubleArray,
    val ys: DoubleArray,
    val u: DoubleArray,
    val v: DoubleArray,
    val overlays: List<MathCurveOverlay> = emptyList(),
    val vectors: List<NamedVector2D> = emptyList(),
    val equalAspect: Boolean = true,
  ) : MathVisualPayload

  /** 2D scalar field / PDE / heatmap grid (`iy * nx + ix`, row-major). */
  data class ScalarHeatmap2D(
    val title: String,
    val xLabel: String,
    val yLabel: String,
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
    val nx: Int,
    val ny: Int,
    val values: DoubleArray,
    val diverging: Boolean = true,
    val overlay: MathCurveOverlay? = null,
    val unitLabel: String = "",
  ) : MathVisualPayload

  /** Zero-baseline-safe bar chart for discrete distributions, spectra, and comparisons. */
  data class BarChart(
    val title: String,
    val xLabel: String,
    val yLabel: String,
    val bars: List<MathBar>,
  ) : MathVisualPayload

  /** Complex plane (Argand) diagram with unit circle, vectors, and pole/zero markers. */
  data class ArgandPlot(
    val title: String,
    val vectors: List<NamedVector2D> = emptyList(),
    val poles: List<MathMarker> = emptyList(),
    val zeros: List<MathMarker> = emptyList(),
    val curveXs: List<Double> = emptyList(),
    val curveYs: List<Double> = emptyList(),
    val showUnitCircle: Boolean = true,
  ) : MathVisualPayload

  /** Formatted numeric grid for matrices, eigendecompositions, and tensors. */
  data class MatrixView(
    val title: String,
    val subtitle: String,
    val rowLabels: List<String>,
    val colLabels: List<String>,
    val values: List<List<Double>>,
    val secondaryTitle: String? = null,
    val secondaryRowLabels: List<String> = emptyList(),
    val secondaryColLabels: List<String> = emptyList(),
    val secondaryValues: List<List<Double>> = emptyList(),
  ) : MathVisualPayload
}

/** Named 2D vector drawn from origin or specified tail. */
data class NamedVector2D(
  val label: String,
  val x0: Double = 0.0,
  val y0: Double = 0.0,
  val dx: Double,
  val dy: Double,
  val colorRole: MathColorRole = MathColorRole.PRIMARY,
)

/** Key quantitative readout displayed in the 3-tile readout strip or Data tab. */
data class MathMetric(
  val label: String,
  val value: String,
  val unit: String = "",
)

/** Unified evaluation result emitted by every MF1–MF55 facade mode. */
data class MathEvalOutput(
  val equationReadout: String,
  val primaryMetrics: List<MathMetric>,
  val detailMetrics: List<MathMetric>,
  val visual: MathVisualPayload,
  val secondaryVisual: MathVisualPayload? = null,
  val note: String? = null,
  val errorMessage: String? = null,
  val theorySummary: String,
  val assumptions: String,
)

/** Locale-independent compact scientific formatting helpers. */
object MathFmt {
  fun num(value: Double, decimals: Int = 3): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "+∞" else "−∞"
    val clean = if (value == 0.0) 0.0 else value
    val absVal = abs(clean)
    return if (absVal != 0.0 && (absVal >= 1e5 || absVal < 1e-3)) {
      String.format(Locale.US, "%.${decimals}e", clean)
    } else {
      String.format(Locale.US, "%.${decimals}f", clean)
    }
  }

  fun fixed(value: Double, decimals: Int = 2): String {
    if (!value.isFinite()) return num(value, decimals)
    val clean = if (value == 0.0) 0.0 else value
    return String.format(Locale.US, "%.${decimals}f", clean)
  }

  fun sci(value: Double, decimals: Int = 3): String {
    if (!value.isFinite()) return num(value, decimals)
    val clean = if (value == 0.0) 0.0 else value
    return String.format(Locale.US, "%.${decimals}e", clean)
  }

  fun signed(value: Double, decimals: Int = 3): String {
    if (!value.isFinite()) return num(value, decimals)
    val clean = if (value == 0.0) 0.0 else value
    val text = num(abs(clean), decimals)
    return if (clean < 0.0) "−$text" else "+$text"
  }

  fun complex(re: Double, im: Double, decimals: Int = 3): String {
    if (!re.isFinite() || !im.isFinite()) return "${num(re, decimals)} + ${num(im, decimals)}i"
    val cleanRe = if (abs(re) < 1e-12) 0.0 else re
    val cleanIm = if (abs(im) < 1e-12) 0.0 else im
    val sign = if (cleanIm < 0.0) "−" else "+"
    return "${num(cleanRe, decimals)} $sign ${num(abs(cleanIm), decimals)}i"
  }

  /** Rounds [value] to [sigFigs] significant figures (1..12) using IEEE-754 decimal scaling. */
  fun roundSigFigs(value: Double, sigFigs: Int): Double {
    if (!value.isFinite() || value == 0.0) return value
    val n = sigFigs.coerceIn(1, 12)
    val exponent = floor(log10(abs(value)))
    val scale = 10.0.pow(n - 1 - exponent)
    return round(value * scale) / scale
  }

  /** Formats [value] showing exactly [sigFigs] significant digits without dropping trailing zeros. */
  fun formatSigFigs(value: Double, sigFigs: Int): String {
    if (!value.isFinite()) return num(value)
    if (value == 0.0) {
      val n = sigFigs.coerceIn(1, 12)
      return if (n == 1) "0" else "0." + "0".repeat(n - 1)
    }
    val n = sigFigs.coerceIn(1, 12)
    val rounded = roundSigFigs(value, n)
    val exp = floor(log10(abs(rounded))).toInt()
    return if (exp >= n || exp < -3) {
      String.format(Locale.US, "%.${(n - 1).coerceAtLeast(0)}e", rounded)
    } else {
      val decimals = (n - 1 - exp).coerceAtLeast(0)
      String.format(Locale.US, "%.${decimals}f", rounded)
    }
  }
}
