package com.example.ui.waves

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.*
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import com.example.ui.mechanics.LabSliderRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

@Immutable
data class OscillationSystemsCi14UiState(
  // W10
  val eMass: Double = 1.0,
  val eK: Double = 16.0,
  val eAmp: Double = 1.0,
  val eTime: Double = 0.25,
  // W11
  val springArrangement: SpringArrangementPreset = SpringArrangementPreset.PARALLEL,
  val msMass: Double = 1.5,
  val msK1: Double = 12.0,
  val msK2: Double = 24.0,
  val msTime: Double = 0.35,
  // W12
  val vsMass: Double = 1.2,
  val vsK: Double = 24.0,
  val vsAmp: Double = 0.25,
  val vsGravity: Double = 9.81,
  val vsTime: Double = 0.30,
  // W22–W24
  val underZeta: Double = 0.18,
  val underV0: Double = 0.0,
  val critV0: Double = 0.0,
  val overZeta: Double = 1.8,
  val overV0: Double = 0.0,
  // W25
  val logDecZeta: Double = 0.12,
  // W26
  val qZeta: Double = 0.08,
  // W39
  val pwAmp: Double = 0.8,
  val pwLambda: Double = 4.0,
  val pwFreq: Double = 0.5,
  val pwDir: WavePropagationDirection = WavePropagationDirection.RIGHT,
  val pwTime: Double = 0.4,
  val pwProbe2X: Double = 2.5,
)

class OscillationSystemsCi14ViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(OscillationSystemsCi14UiState())
  val uiState: StateFlow<OscillationSystemsCi14UiState> = _uiState.asStateFlow()

  fun update(transform: (OscillationSystemsCi14UiState) -> OscillationSystemsCi14UiState) {
    _uiState.update(transform)
  }
}

private val SysDash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
private fun fmtSys(v: Double): String = when {
  !v.isFinite() -> "—"
  abs(v) < 1e-4 -> "0"
  else -> String.format(Locale.US, "%.3f", v)
}

@Composable
fun OscillationSystemsCi14Content(
  mode: OscillationsMode,
  vm: OscillationSystemsCi14ViewModel,
) {
  val s by vm.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val meta = modeMetaFor(mode)

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag(meta.contentTestTag),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState()),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 760.dp)
          .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
      ) {
        when (mode) {
          OscillationsMode.SHM_ENERGY -> {
            val ev = OscillationSystemsCi14Facade.evaluateShmEnergy(s.eMass, s.eK, s.eAmp, s.eTime)
            LabSectionHeader(title = "Energy in SHM (W10)", subtitle = "K(t) + U(t) = E = ½kA²")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.timeToKE, colors.info, false),
                    Triple(ev.timeToPE, accent, false),
                    Triple(ev.timeToTE, colors.success, true),
                  ),
                  yMaxAbs = ev.maxEnergyJ * 1.15,
                  zeroCentered = false,
                  markerX = ev.evalTimeS,
                  description = "Kinetic, potential, and conserved total energy versus time",
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                  LabMetricTile(label = "K(t)", value = fmtSys(ev.kineticEnergyJ), unit = "J", modifier = Modifier.weight(1f))
                  LabMetricTile(label = "U(t)", value = fmtSys(ev.potentialEnergyJ), unit = "J", modifier = Modifier.weight(1f))
                  LabMetricTile(label = "TOTAL E", value = fmtSys(ev.totalEnergyJ), unit = "J", modifier = Modifier.weight(1f))
                }
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Amplitude A", s.eAmp, 0.2..2.0, "m", accent, "w10_amp_slider") { v -> vm.update { it.copy(eAmp = v) } }
              LabSliderRow("Spring k", s.eK, 4.0..60.0, "N/m", accent, "w10_k_slider") { v -> vm.update { it.copy(eK = v) } }
              LabSliderRow("Time t", s.eTime, 0.0..3.0, "s", accent, "w10_time_slider") { v -> vm.update { it.copy(eTime = v) } }
            }
          }

          OscillationsMode.MASS_SPRING_SYSTEMS -> {
            val ev = OscillationSystemsCi14Facade.evaluateMassSpringSystem(s.springArrangement, s.msMass, s.msK1, s.msK2, evalTimeS = s.msTime)
            LabSectionHeader(title = "Mass-Spring Systems (W11)", subtitle = "Single, series & parallel effective stiffness")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.timeToX, accent, false)),
                  yMaxAbs = ev.amplitudeM * 1.25,
                  zeroCentered = true,
                  markerX = ev.evalTimeS,
                  description = "Mass-spring displacement response over time",
                )
                Ci14MetricRow(
                  Triple("k_eff", fmtSys(ev.effectiveK), "N/m"),
                  Triple("ω₀", fmtSys(ev.omegaRadPerS), "rad/s"),
                  Triple("PERIOD T", fmtSys(ev.periodS), "s"),
                  Triple("FREQ f", fmtSys(ev.frequencyHz), "Hz"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                SpringArrangementPreset.entries.forEach { preset ->
                  LabPresetChip(label = preset.label, selected = s.springArrangement == preset, onClick = { vm.update { it.copy(springArrangement = preset) } }, accentColor = accent, testTag = "w11_preset_${preset.name.lowercase(Locale.US)}")
                }
              }
              LabSliderRow("Mass m", s.msMass, 0.3..6.0, "kg", accent, "w11_mass_slider") { v -> vm.update { it.copy(msMass = v) } }
              LabSliderRow("Spring k₁", s.msK1, 4.0..60.0, "N/m", accent, "w11_k1_slider") { v -> vm.update { it.copy(msK1 = v) } }
              if (s.springArrangement != SpringArrangementPreset.SINGLE) {
                LabSliderRow("Spring k₂", s.msK2, 4.0..60.0, "N/m", accent, "w11_k2_slider") { v -> vm.update { it.copy(msK2 = v) } }
              }
            }
          }

          OscillationsMode.VERTICAL_SPRING -> {
            val ev = OscillationSystemsCi14Facade.evaluateVerticalSpring(s.vsMass, s.vsK, s.vsAmp, s.vsGravity, s.vsTime)
            LabSectionHeader(title = "Vertical Spring (W12)", subtitle = "Static sag x_eq = mg/k with unchanged period")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                val yMax = max(ev.staticExtensionM + ev.amplitudeM + 0.1, 0.5)
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.timeToTotalExt, accent, false),
                    Triple(listOf(0.0 to ev.staticExtensionM, (ev.timeToTotalExt.lastOrNull()?.first ?: 3.0) to ev.staticExtensionM), colors.warning, true),
                  ),
                  yMaxAbs = yMax,
                  zeroCentered = false,
                  markerX = ev.evalTimeS,
                  description = "Vertical spring extension oscillating about static equilibrium",
                )
                Ci14MetricRow(
                  Triple("STATIC SAG", fmtSys(ev.staticExtensionM), "m"),
                  Triple("PERIOD T", fmtSys(ev.periodS), "s"),
                  Triple("NET FORCE", fmtSys(ev.netForceN), "N"),
                  Triple("TOTAL EXT", fmtSys(ev.totalExtensionM), "m"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Mass m", s.vsMass, 0.3..5.0, "kg", accent, "w12_mass_slider") { v -> vm.update { it.copy(vsMass = v) } }
              LabSliderRow("Spring k", s.vsK, 8.0..80.0, "N/m", accent, "w12_k_slider") { v -> vm.update { it.copy(vsK = v) } }
              LabSliderRow("Gravity g", s.vsGravity, 1.6..24.8, "m/s²", accent, "w12_g_slider") { v -> vm.update { it.copy(vsGravity = v) } }
            }
          }

          OscillationsMode.UNDERDAMPED_OSCILLATIONS -> {
            val ev = OscillationSystemsCi14Facade.evaluateDampedRegime(DampingRegime.UNDERDAMPED, zetaInput = s.underZeta, initialVelMPerS = s.underV0)
            DampedRegimeSection("Underdamped Oscillations (W22)", ev, accent, meta.equation) {
              LabSliderRow("Damping ratio ζ", s.underZeta, 0.03..0.85, "", accent, "w22_zeta_slider") { v -> vm.update { it.copy(underZeta = v) } }
              LabSliderRow("Initial v₀", s.underV0, -4.0..4.0, "m/s", accent, "w22_v0_slider") { v -> vm.update { it.copy(underV0 = v) } }
            }
          }

          OscillationsMode.CRITICALLY_DAMPED_MOTION -> {
            val ev = OscillationSystemsCi14Facade.evaluateDampedRegime(DampingRegime.CRITICALLY_DAMPED, zetaInput = 1.0, initialVelMPerS = s.critV0)
            DampedRegimeSection("Critically Damped Motion (W23)", ev, accent, meta.equation) {
              LabSliderRow("Initial v₀", s.critV0, -6.0..4.0, "m/s", accent, "w23_v0_slider") { v -> vm.update { it.copy(critV0 = v) } }
            }
          }

          OscillationsMode.OVERDAMPED_MOTION -> {
            val ev = OscillationSystemsCi14Facade.evaluateDampedRegime(DampingRegime.OVERDAMPED, zetaInput = s.overZeta, initialVelMPerS = s.overV0)
            DampedRegimeSection("Overdamped Motion (W24)", ev, accent, meta.equation) {
              LabSliderRow("Damping ratio ζ", s.overZeta, 1.1..3.8, "", accent, "w24_zeta_slider") { v -> vm.update { it.copy(overZeta = v) } }
              LabSliderRow("Initial v₀", s.overV0, -6.0..4.0, "m/s", accent, "w24_v0_slider") { v -> vm.update { it.copy(overV0 = v) } }
            }
          }

          OscillationsMode.LOGARITHMIC_DECREMENT -> {
            val ev = OscillationSystemsCi14Facade.evaluateLogDecrement(zeta = s.logDecZeta)
            LabSectionHeader(title = "Logarithmic Decrement (W25)", subtitle = "δ = ln(xₙ/xₙ₊₁) = 2πζ/√(1−ζ²)")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.curveX, accent, false),
                    Triple(ev.curveEnvPos, colors.warning, true),
                    Triple(ev.curveEnvNeg, colors.warning, true),
                  ),
                  yMaxAbs = 1.25,
                  zeroCentered = true,
                  markers = ev.peakPoints,
                  description = "Underdamped decay with logarithmic decrement peak markers",
                )
                Ci14MetricRow(
                  Triple("LOG DEC δ", fmtSys(ev.logDecrementDelta), ""),
                  Triple("ζ (EXACT)", fmtSys(ev.zeta), ""),
                  Triple("ζ (RECOVERED)", fmtSys(ev.recoveredZetaFromPeaks), ""),
                  Triple("HALF-AMP CYC", fmtSys(ev.cyclesToHalfAmp), "cyc"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Damping ratio ζ", s.logDecZeta, 0.03..0.60, "", accent, "w25_zeta_slider") { v -> vm.update { it.copy(logDecZeta = v) } }
            }
          }

          OscillationsMode.QUALITY_FACTOR -> {
            val ev = OscillationSystemsCi14Facade.evaluateQualityFactor(zeta = s.qZeta)
            LabSectionHeader(title = "Quality Factor Q (W26)", subtitle = "Q = ω₀/(2γ) = 1/(2ζ),  Δω = ω₀/Q")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.amplitudeDecayCurve, accent, false)),
                  yMaxAbs = 1.15,
                  zeroCentered = true,
                  description = "Free-decay ring-down governed by quality factor Q",
                )
                Ci14MetricRow(
                  Triple("Q FACTOR", fmtSys(ev.qualityFactorQ), ""),
                  Triple("BANDWIDTH Δω", fmtSys(ev.bandwidthDeltaOmega), "rad/s"),
                  Triple("ENERGY LOSS", "${fmtSys(ev.fractionalEnergyLossPerCycle * 100)}%", "/cyc"),
                  Triple("ζ", fmtSys(ev.zeta), ""),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Damping ratio ζ", s.qZeta, 0.025..0.55, "", accent, "w26_zeta_slider") { v -> vm.update { it.copy(qZeta = v) } }
            }
          }

          OscillationsMode.PROGRESSIVE_WAVES -> {
            val ev = OscillationSystemsCi14Facade.evaluateProgressiveWave(s.pwAmp, s.pwLambda, s.pwFreq, s.pwDir, s.pwTime, probe2XM = s.pwProbe2X)
            LabSectionHeader(title = "Progressive Waves (W39)", subtitle = "y(x,t) = A sin(kx ∓ ωt) via WavePropagationEngine")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  LabStatusBadge(label = if (s.pwDir == WavePropagationDirection.RIGHT) "+x TRAVELING" else "−x TRAVELING", kind = LabStatusKind.INFO)
                  LabStatusBadge(label = "v = ${fmtSys(ev.waveSpeedMPerS)} m/s", kind = LabStatusKind.READY)
                }
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.spatialProfile, accent, false)),
                  yMaxAbs = max(ev.amplitudeM * 1.25, 0.5),
                  zeroCentered = true,
                  markerX = ev.trackedCrestXM,
                  markers = listOf(ev.probe1XM to ev.probe1YM, ev.probe2XM to ev.probe2YM),
                  description = "Progressive traveling wave spatial profile with tracked crest and two probes",
                )
                Ci14MetricRow(
                  Triple("k = 2π/λ", fmtSys(ev.waveNumberRadPerM), "rad/m"),
                  Triple("ω = 2πf", fmtSys(ev.angularFrequencyRadPerS), "rad/s"),
                  Triple("MAX PART. v", fmtSys(ev.maxParticleSpeedMPerS), "m/s"),
                  Triple("Δφ (PROBE)", fmtSys(ev.wrappedPhaseDiffRad), "rad"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                LabPresetChip("+x (kx − ωt)", s.pwDir == WavePropagationDirection.RIGHT, { vm.update { it.copy(pwDir = WavePropagationDirection.RIGHT) } }, accentColor = accent, testTag = "w39_dir_right")
                LabPresetChip("−x (kx + ωt)", s.pwDir == WavePropagationDirection.LEFT, { vm.update { it.copy(pwDir = WavePropagationDirection.LEFT) } }, accentColor = accent, testTag = "w39_dir_left")
              }
              LabSliderRow("Wavelength λ", s.pwLambda, 1.2..8.0, "m", accent, "w39_lambda_slider") { v -> vm.update { it.copy(pwLambda = v) } }
              LabSliderRow("Frequency f", s.pwFreq, 0.2..2.0, "Hz", accent, "w39_freq_slider") { v -> vm.update { it.copy(pwFreq = v) } }
              LabSliderRow("Time t", s.pwTime, 0.0..5.0, "s", accent, "w39_time_slider") { v -> vm.update { it.copy(pwTime = v) } }
              LabSliderRow("Probe 2 x₂", s.pwProbe2X, 1.2..9.0, "m", accent, "w39_probe2_slider") { v -> vm.update { it.copy(pwProbe2X = v) } }
            }
          }

          else -> Unit
        }
      }
    }
  }
}

@Composable
private fun DampedRegimeSection(
  title: String,
  ev: DampedRegimeEval,
  accent: Color,
  equation: String,
  controls: @Composable () -> Unit,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  LabSectionHeader(title = title, subtitle = "${ev.regime.label} · ${ev.companionLabel} reference")
  LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      val series = buildList {
        add(Triple(ev.curveMain, accent, false))
        add(Triple(ev.curveRefCompanion, colors.info, true))
        if (ev.regime != DampingRegime.CRITICALLY_DAMPED) {
          add(Triple(ev.curveRefCritical, colors.success, true))
        } else {
          add(Triple(ev.curveEnvPos, colors.warning, true))
        }
      }
      Ci14MultiCurveCanvas(series = series, yMaxAbs = 1.45, zeroCentered = true, description = "$title displacement comparison")
      Ci14MetricRow(
        Triple("ζ", fmtSys(ev.zeta), ""),
        Triple("γ = b/2m", fmtSys(ev.gammaPerS), "s⁻¹"),
        if (ev.regime == DampingRegime.UNDERDAMPED) Triple("ω_d", fmtSys(ev.omegaDRadPerS), "rad/s")
        else Triple("ROOT r₁", fmtSys(ev.slowRootPerS ?: 0.0), "s⁻¹"),
        if (ev.regime == DampingRegime.OVERDAMPED) Triple("ROOT r₂", fmtSys(ev.fastRootPerS ?: 0.0), "s⁻¹")
        else Triple("ω₀", fmtSys(ev.omega0RadPerS), "rad/s"),
      )
    }
  }
  Ci14ControlCard(equation, ev.scopeNote, controls)
}

@Composable
internal fun Ci14MultiCurveCanvas(
  series: List<Triple<List<Pair<Double, Double>>, Color, Boolean>>,
  yMaxAbs: Double,
  zeroCentered: Boolean,
  markerX: Double? = null,
  markers: List<Pair<Double, Double>> = emptyList(),
  description: String,
) {
  val colors = LabTokens.colors
  val safeY = max(yMaxAbs, 1e-3)
  val xMin = series.firstOrNull()?.first?.minOfOrNull { it.first } ?: 0.0
  val xMax = series.firstOrNull()?.first?.maxOfOrNull { it.first } ?: 1.0
  val xSpan = max(xMax - xMin, 1e-3)

  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(210.dp)
      .semantics { contentDescription = description },
  ) {
    val pad = 22f
    val w = size.width - 2f * pad
    val h = size.height - 2f * pad
    val y0 = if (zeroCentered) pad + h * 0.5f else pad + h
    fun tx(x: Double) = pad + (((x - xMin) / xSpan).toFloat().coerceIn(0f, 1f)) * w
    fun ty(y: Double): Float {
      val f = if (zeroCentered) 0.5f - (y / (2.0 * safeY)).toFloat() else 1f - (y / safeY).toFloat()
      return pad + f.coerceIn(0f, 1f) * h
    }

    drawLine(colors.borderSubtle, Offset(pad, y0), Offset(pad + w, y0), 1.5f)
    drawLine(colors.borderSubtle, Offset(pad, pad), Offset(pad, pad + h), 1.2f)

    markerX?.let { mx ->
      val px = tx(mx)
      drawLine(colors.warning, Offset(px, pad), Offset(px, pad + h), 2f, pathEffect = SysDash)
    }

    series.forEach { (pts, color, dashed) ->
      if (pts.size < 2) return@forEach
      val path = Path().apply {
        moveTo(tx(pts[0].first), ty(pts[0].second))
        for (i in 1 until pts.size) lineTo(tx(pts[i].first), ty(pts[i].second))
      }
      drawPath(
        path = path,
        color = color,
        style = Stroke(width = if (dashed) 2.2f else 3.2f, cap = StrokeCap.Round, pathEffect = if (dashed) SysDash else null),
      )
    }

    markers.forEach { (mx, my) ->
      drawCircle(colors.warning, radius = 6.5f, center = Offset(tx(mx), ty(my)))
    }
  }
}

@Composable
internal fun Ci14MetricRow(
  m1: Triple<String, String, String>,
  m2: Triple<String, String, String>,
  m3: Triple<String, String, String>,
  m4: Triple<String, String, String>,
) {
  val spacing = LabTokens.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabMetricTile(label = m1.first, value = m1.second, unit = m1.third, modifier = Modifier.weight(1f))
      LabMetricTile(label = m2.first, value = m2.second, unit = m2.third, modifier = Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
      LabMetricTile(label = m3.first, value = m3.second, unit = m3.third, modifier = Modifier.weight(1f))
      LabMetricTile(label = m4.first, value = m4.second, unit = m4.third, modifier = Modifier.weight(1f))
    }
  }
}

@Composable
internal fun Ci14ControlCard(
  equation: String,
  note: String,
  controls: @Composable () -> Unit,
) {
  val spacing = LabTokens.spacing
  val colors = LabTokens.colors
  LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      controls()
      LabEquationCard(label = "KEY EQUATION", formula = equation)
      Text(text = note, style = LabTokens.typography.bodySecondary, color = colors.textMuted)
    }
  }
}
