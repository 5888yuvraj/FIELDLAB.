package com.example.physics.thermal

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10

/** Accent role mapped to centralized Precision Bench `LabTokens` in the UI layer. */
enum class ThermalSeriesTone {
  PRIMARY,
  SECONDARY,
  TERTIARY,
  WARNING,
  SUCCESS,
  MUTED,
}

/** A single plottable polyline (with optional area fill or dashed line) on a 2D scientific chart. */
data class ThermalSeries(
  val label: String,
  val xs: FloatArray,
  val ys: FloatArray,
  val tone: ThermalSeriesTone = ThermalSeriesTone.PRIMARY,
  val dashed: Boolean = false,
  val fillToBottom: Boolean = false,
  val strokeWidthDp: Float = 2.2f,
)

/** Vertical reference line annotating a physical landmark (e.g. `v_p`, `T_c`, `λ_peak`, `r_c`). */
data class ThermalVerticalMarker(
  val x: Float,
  val label: String,
  val tone: ThermalSeriesTone = ThermalSeriesTone.WARNING,
)

/** Horizontal reference line annotating a physical threshold (e.g. `Z = 1`, `ε = η_C`, `σ = 0`). */
data class ThermalHorizontalMarker(
  val y: Float,
  val label: String,
  val tone: ThermalSeriesTone = ThermalSeriesTone.MUTED,
)

/** Highlighted closed region (used for P–V thermodynamic cycle loops). */
data class ThermalClosedLoop(
  val xs: FloatArray,
  val ys: FloatArray,
  val label: String,
  val tone: ThermalSeriesTone = ThermalSeriesTone.PRIMARY,
)

/** Bar comparison item (used for entropy/potentials/Maxwell residual/probability charts). */
data class ThermalBarItem(
  val label: String,
  val value: Float,
  val valueText: String,
  val tone: ThermalSeriesTone = ThermalSeriesTone.PRIMARY,
)

/** Visualization payload rendered by the responsive Thermal Canvas stage. */
sealed interface ThermalVisualPayload {
  val caption: String

  data class LineChart(
    val xLabel: String,
    val yLabel: String,
    val series: List<ThermalSeries>,
    val verticalMarkers: List<ThermalVerticalMarker> = emptyList(),
    val horizontalMarkers: List<ThermalHorizontalMarker> = emptyList(),
    val closedLoop: ThermalClosedLoop? = null,
    val xMinOverride: Float? = null,
    val xMaxOverride: Float? = null,
    val yMinOverride: Float? = null,
    val yMaxOverride: Float? = null,
    override val caption: String = "",
  ) : ThermalVisualPayload

  data class BarChart(
    val yLabel: String,
    val bars: List<ThermalBarItem>,
    val includeZeroBaseline: Boolean = true,
    override val caption: String = "",
  ) : ThermalVisualPayload

  data class SpinLattice2D(
    val size: Int,
    val spins: IntArray, // +1 or -1 row-major
    val isLatticeGas: Boolean,
    val headline: String,
    override val caption: String = "",
  ) : ThermalVisualPayload
}

/** Single formatted SI readout tile or measurement row. */
data class ThermalMetric(
  val label: String,
  val value: String,
  val unit: String = "",
  val highlight: Boolean = false,
)

/** Complete pure-Kotlin evaluation result for one Thermal Physics concept mode. */
data class ThermalEvalOutput(
  val primaryMetrics: List<ThermalMetric>,
  val detailMetrics: List<ThermalMetric>,
  val visual: ThermalVisualPayload,
  val equationReadout: String,
  val note: String? = null,
  val errorMessage: String? = null,
)

/** Locale-stable numeric formatters for coherent SI readouts without UI jitter. */
object ThermalFmt {
  fun fixed(value: Double, decimals: Int = 2): String {
    if (!value.isFinite()) return "—"
    return String.format(Locale.US, "%.${decimals}f", value)
  }

  fun sci(value: Double, decimals: Int = 2): String {
    if (!value.isFinite()) return "—"
    if (value == 0.0) return "0"
    val mag = abs(value)
    return if (mag >= 1e-2 && mag < 1e4) {
      String.format(Locale.US, "%.${decimals}f", value)
    } else {
      val exp = kotlin.math.floor(log10(mag)).toInt()
      val mantissa = value / Math.pow(10.0, exp.toDouble())
      String.format(Locale.US, "%.${decimals}f×10^%d", mantissa, exp)
    }
  }

  fun siEnergy(joules: Double): String = when {
    !joules.isFinite() -> "—"
    abs(joules) >= 1e6 -> "${fixed(joules / 1e6, 2)} MJ"
    abs(joules) >= 1e3 -> "${fixed(joules / 1e3, 2)} kJ"
    abs(joules) >= 1.0 -> "${fixed(joules, 2)} J"
    abs(joules) >= 1e-3 -> "${fixed(joules * 1e3, 2)} mJ"
    else -> "${sci(joules, 2)} J"
  }

  fun siPower(watts: Double): String = when {
    !watts.isFinite() -> "—"
    abs(watts) >= 1e6 -> "${fixed(watts / 1e6, 2)} MW"
    abs(watts) >= 1e3 -> "${fixed(watts / 1e3, 2)} kW"
    abs(watts) >= 1.0 -> "${fixed(watts, 2)} W"
    else -> "${sci(watts, 2)} W"
  }

  fun siPressure(pascals: Double): String = when {
    !pascals.isFinite() -> "—"
    abs(pascals) >= 1e6 -> "${fixed(pascals / 1e6, 2)} MPa"
    abs(pascals) >= 1e3 -> "${fixed(pascals / 1e3, 2)} kPa"
    else -> "${fixed(pascals, 1)} Pa"
  }

  fun errorOutput(message: String): ThermalEvalOutput = ThermalEvalOutput(
    primaryMetrics = listOf(
      ThermalMetric("Status", "Invalid", highlight = true),
      ThermalMetric("Action", "Adjust input"),
      ThermalMetric("Model", "Checked SI"),
    ),
    detailMetrics = emptyList(),
    visual = ThermalVisualPayload.BarChart(
      yLabel = "Error",
      bars = emptyList(),
      caption = message,
    ),
    equationReadout = message,
    errorMessage = message,
  )
}
