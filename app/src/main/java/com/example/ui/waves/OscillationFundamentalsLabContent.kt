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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

@Immutable
data class OscillationFundamentalsUiState(
  // W1
  val periodicWaveform: PeriodicWaveformPreset = PeriodicWaveformPreset.TRIANGLE,
  val periodicAmplitude: Double = 1.0,
  val periodicPeriodS: Double = 2.0,
  // W2
  val restoringKind: RestoringKindPreset = RestoringKindPreset.HARDENING,
  val oscillatoryAmpM: Double = 1.0,
  val oscillatoryOmega: Double = 3.14,
  // W3
  val apfAmplitudeM: Double = 1.2,
  val apfPeriodS: Double = 2.0,
  // W4
  val phaseOmega: Double = 3.14,
  val phase1Rad: Double = 0.0,
  val phase2Rad: Double = PI / 2.0,
  // W6-W9 (shared SHM state driven via OscillationEngine)
  val shmMassKg: Double = 1.0,
  val shmSpringK: Double = 16.0,
  val shmAmplitudeM: Double = 1.0,
  val shmPhaseRad: Double = 0.0,
  val shmEvalTimeS: Double = 0.35,
)

class OscillationFundamentalsViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(OscillationFundamentalsUiState())
  val uiState: StateFlow<OscillationFundamentalsUiState> = _uiState.asStateFlow()

  fun update(transform: (OscillationFundamentalsUiState) -> OscillationFundamentalsUiState) {
    _uiState.update(transform)
  }
}

private val OscDash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

private fun fmtOsc(v: Double): String = when {
  !v.isFinite() -> "—"
  abs(v) < 1e-4 -> "0"
  else -> String.format(Locale.US, "%.3f", v)
}

/**
 * Shared interactive Canvas + controls lab for **`W1–W4`** and **`W6–W9`**, strictly backed by
 * [OscillationFundamentalsFacade] (which reuses [OscillationEngine] and [ShmParameters]).
 * **`W5` (`OscillationsMode.SHM`)** remains untouched.
 */
@Composable
fun OscillationFundamentalsContent(
  mode: OscillationsMode,
  vm: OscillationFundamentalsViewModel,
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
        .weight(1f)
        .fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = spacing.sm, vertical = spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
      ) {
        when (mode) {
          OscillationsMode.PERIODIC_MOTION -> {
            val e = OscillationFundamentalsFacade.evaluatePeriodicMotion(s.periodicWaveform, s.periodicAmplitude, s.periodicPeriodS)
            OscPlotCard(
              title = "Periodic Motion — ${e.waveform.label}",
              subtitle = "T = ${fmtOsc(e.periodS)} s · f = ${fmtOsc(e.frequencyHz)} Hz · ω = ${fmtOsc(e.angularFrequencyRadPerS)} rad/s",
              badge = if (e.isSimpleHarmonic) "SHM" else "NON-SHM",
              badgeKind = if (e.isSimpleHarmonic) LabStatusKind.READY else LabStatusKind.WARNING,
              curve1 = e.timeCurveToX,
              color1 = accent,
              xMax = e.periodS * 3.0,
              yLimit = max(e.amplitude * 1.25, 1.0),
              markersX = e.cycleMarkersS,
              contentDesc = "Periodic waveform plot",
              testTag = "w1_periodic_canvas",
            )
            OscMetricRow(
              Triple("Period T", fmtOsc(e.periodS), "s"),
              Triple("Frequency f", fmtOsc(e.frequencyHz), "Hz"),
              Triple("ω = 2πf", fmtOsc(e.angularFrequencyRadPerS), "rad/s"),
              Triple("Amplitude", fmtOsc(e.amplitude), ""),
            )
            OscControlCard(meta.equation, e.scopeNote) {
              Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PeriodicWaveformPreset.entries.forEach { wf ->
                  LabPresetChip(label = wf.label, selected = s.periodicWaveform == wf, accentColor = accent, onClick = { vm.update { it.copy(periodicWaveform = wf) } })
                }
              }
              LabSliderRow("Amplitude A", s.periodicAmplitude, 0.2..3.0, "", accent, "slider_w1_a") { v -> vm.update { it.copy(periodicAmplitude = v) } }
              LabSliderRow("Period T", s.periodicPeriodS, 0.5..5.0, "s", accent, "slider_w1_t") { v -> vm.update { it.copy(periodicPeriodS = v) } }
            }
          }

          OscillationsMode.OSCILLATORY_MOTION -> {
            val e = OscillationFundamentalsFacade.evaluateOscillatoryMotion(s.restoringKind, s.oscillatoryAmpM, s.oscillatoryOmega)
            OscPlotCard(
              title = "Oscillatory Motion — ${e.kind.label}",
              subtitle = "Restoring force about x = 0 · ${if (e.isIdealShm) "Constant period" else "Amplitude-dependent period"}",
              badge = if (e.isIdealShm) "LINEAR SHM" else "ANHARMONIC",
              badgeKind = if (e.isIdealShm) LabStatusKind.READY else LabStatusKind.WARNING,
              curve1 = e.timeCurveToX,
              color1 = accent,
              xMax = 6.0,
              yLimit = max(e.amplitudeM * 1.4, 1.0),
              contentDesc = "Oscillatory motion plot",
              testTag = "w2_oscillatory_canvas",
            )
            OscMetricRow(
              Triple("x(t)", fmtOsc(e.currentDisplacementM), "m"),
              Triple("a(x)", fmtOsc(e.restoringForcePerKg), "m/s²"),
              Triple("Amplitude", fmtOsc(e.amplitudeM), "m"),
              Triple("Base ω₀", fmtOsc(e.baseOmegaRadPerS), "rad/s"),
            )
            OscControlCard(meta.equation, e.scopeNote) {
              Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RestoringKindPreset.entries.forEach { rk ->
                  LabPresetChip(label = rk.label, selected = s.restoringKind == rk, accentColor = accent, onClick = { vm.update { it.copy(restoringKind = rk) } })
                }
              }
              LabSliderRow("Amplitude A", s.oscillatoryAmpM, 0.3..2.0, "m", accent, "slider_w2_a") { v -> vm.update { it.copy(oscillatoryAmpM = v) } }
              LabSliderRow("Base ω₀", s.oscillatoryOmega, 1.0..6.0, "rad/s", accent, "slider_w2_w") { v -> vm.update { it.copy(oscillatoryOmega = v) } }
            }
          }

          OscillationsMode.AMPLITUDE_PERIOD_FREQUENCY -> {
            val e = OscillationFundamentalsFacade.evaluateAmpPeriodFreq(s.apfAmplitudeM, s.apfPeriodS)
            OscPlotCard(
              title = "Amplitude, Period & Frequency",
              subtitle = "A = ${fmtOsc(e.amplitudeM)} m · T = ${fmtOsc(e.periodS)} s (${e.periodMs.toInt()} ms)",
              badge = "f = 1/T",
              badgeKind = LabStatusKind.READY,
              curve1 = e.timeCurveToX,
              color1 = accent,
              xMax = 6.0,
              yLimit = max(e.amplitudeM * 1.25, 1.0),
              markersX = listOf(0.0, e.periodS, 2.0 * e.periodS).filter { it <= 6.0 },
              contentDesc = "Amplitude period frequency plot",
              testTag = "w3_apf_canvas",
            )
            OscMetricRow(
              Triple("Amplitude A", fmtOsc(e.amplitudeM), "m"),
              Triple("Period T", fmtOsc(e.periodS), "s"),
              Triple("Frequency f", fmtOsc(e.frequencyHz), "Hz"),
              Triple("Angular ω", fmtOsc(e.angularFrequencyRadPerS), "rad/s"),
            )
            OscControlCard(meta.equation, e.scopeNote) {
              LabSliderRow("Amplitude A", s.apfAmplitudeM, 0.2..3.0, "m", accent, "slider_w3_a") { v -> vm.update { it.copy(apfAmplitudeM = v) } }
              LabSliderRow("Period T", s.apfPeriodS, 0.4..5.0, "s", accent, "slider_w3_t") { v -> vm.update { it.copy(apfPeriodS = v) } }
            }
          }

          OscillationsMode.ANGULAR_FREQUENCY_PHASE -> {
            val e = OscillationFundamentalsFacade.evaluateAngularFreqPhase(s.phaseOmega, s.phase1Rad, s.phase2Rad)
            OscPlotCard(
              title = "Angular Frequency & Phase",
              subtitle = "Wrapped Δφ = ${String.format(Locale.US, "%.1f", e.wrappedPhaseDiffDeg)}° (${fmtOsc(e.wrappedPhaseDiffRad)} rad)",
              badge = e.leadLagLabel,
              badgeKind = LabStatusKind.READY,
              curve1 = e.wave1Points,
              color1 = accent,
              curve2 = e.wave2Points,
              color2 = colors.warning,
              xMax = e.wave1Points.last().first,
              yLimit = 1.35,
              contentDesc = "Phase comparison plot",
              testTag = "w4_phase_canvas",
            )
            OscMetricRow(
              Triple("ω", fmtOsc(e.angularFrequencyRadPerS), "rad/s"),
              Triple("Period T", fmtOsc(e.periodS), "s"),
              Triple("Δφ raw", fmtOsc(e.phaseDiffRad), "rad"),
              Triple("Δφ wrapped", String.format(Locale.US, "%.1f", e.wrappedPhaseDiffDeg), "°"),
            )
            OscControlCard(meta.equation, e.scopeNote) {
              LabSliderRow("Angular ω", s.phaseOmega, 1.0..8.0, "rad/s", accent, "slider_w4_w") { v -> vm.update { it.copy(phaseOmega = v) } }
              LabSliderRow("Phase φ₁", s.phase1Rad, -PI..PI, "rad", accent, "slider_w4_p1") { v -> vm.update { it.copy(phase1Rad = v) } }
              LabSliderRow("Phase φ₂", s.phase2Rad, -PI..PI, "rad", accent, "slider_w4_p2") { v -> vm.update { it.copy(phase2Rad = v) } }
            }
          }

          OscillationsMode.SHM_DISPLACEMENT,
          OscillationsMode.SHM_VELOCITY,
          OscillationsMode.SHM_ACCELERATION,
          OscillationsMode.SHM_FORCE,
          -> {
            val e = OscillationFundamentalsFacade.evaluateShmKinematics(s.shmMassKg, s.shmSpringK, s.shmAmplitudeM, s.shmPhaseRad, s.shmEvalTimeS)
            val tMax = e.timeToX.last().first
            when (mode) {
              OscillationsMode.SHM_DISPLACEMENT -> {
                OscPlotCard("Displacement x(t) = A cos(ωt + φ)", "Extreme ±${fmtOsc(e.amplitudeM)} m · T = ${fmtOsc(e.periodS)} s", "SHM x(t)", LabStatusKind.READY, e.timeToX, accent, xMax = tMax, yLimit = max(e.amplitudeM * 1.3, 0.5), evalPoint = e.evalTimeS to e.displacementM, contentDesc = "SHM displacement", testTag = "w6_disp_canvas")
                OscMetricRow(Triple("x(t)", fmtOsc(e.displacementM), "m"), Triple("Amplitude A", fmtOsc(e.amplitudeM), "m"), Triple("ω = √(k/m)", fmtOsc(e.omegaRadPerS), "rad/s"), Triple("Period T", fmtOsc(e.periodS), "s"))
              }
              OscillationsMode.SHM_VELOCITY -> {
                OscPlotCard("Velocity v(t) = −Aω sin(ωt + φ)", "Leads x(t) by −π/2 (v = 0 at extremes)", "SHM v(t)", LabStatusKind.READY, e.timeToV, colors.success, xMax = tMax, yLimit = max(e.maxSpeedMPerS * 1.3, 0.5), evalPoint = e.evalTimeS to e.velocityMPerS, contentDesc = "SHM velocity", testTag = "w7_vel_canvas")
                OscMetricRow(Triple("v(t)", fmtOsc(e.velocityMPerS), "m/s"), Triple("v_max = Aω", fmtOsc(e.maxSpeedMPerS), "m/s"), Triple("|v| identity", fmtOsc(e.speedIdentityCheckMPerS), "m/s"), Triple("x(t)", fmtOsc(e.displacementM), "m"))
              }
              OscillationsMode.SHM_ACCELERATION -> {
                OscPlotCard("Acceleration a(t) = −ω² x(t)", "Strictly antiphase (π) with displacement x(t)", "SHM a(t)", LabStatusKind.READY, e.timeToA, colors.error, curve2 = e.timeToX.map { it.first to (it.second * e.omegaRadPerS * e.omegaRadPerS * 0.5) }, color2 = accent.copy(alpha = 0.55f), xMax = tMax, yLimit = max(e.maxAccelerationMPerS2 * 1.3, 1.0), evalPoint = e.evalTimeS to e.accelerationMPerS2, contentDesc = "SHM acceleration", testTag = "w8_acc_canvas")
                OscMetricRow(Triple("a(t)", fmtOsc(e.accelerationMPerS2), "m/s²"), Triple("a_max = Aω²", fmtOsc(e.maxAccelerationMPerS2), "m/s²"), Triple("−ω²x check", fmtOsc(-e.omegaRadPerS * e.omegaRadPerS * e.displacementM), "m/s²"), Triple("x(t)", fmtOsc(e.displacementM), "m"))
              }
              else -> {
                OscPlotCard("Restoring Force F(x) = −kx", "Linear Hooke slope −k = −${fmtOsc(e.springConstantNPerM)} N/m", "HOOKE LAW", LabStatusKind.READY, e.xToForceLine, colors.warning, xMin = -e.amplitudeM * 1.15, xMax = e.amplitudeM * 1.15, yLimit = max(e.maxForceN * 1.25, 1.0), evalPoint = e.displacementM to e.restoringForceN, contentDesc = "SHM Hooke force", testTag = "w9_force_canvas")
                OscMetricRow(Triple("F(t)", fmtOsc(e.restoringForceN), "N"), Triple("F_max = kA", fmtOsc(e.maxForceN), "N"), Triple("Spring k", fmtOsc(e.springConstantNPerM), "N/m"), Triple("Mass m", fmtOsc(e.massKg), "kg"))
              }
            }
            OscControlCard(meta.equation, e.scopeNote) {
              LabSliderRow("Amplitude A", s.shmAmplitudeM, 0.2..2.0, "m", accent, "slider_shm_a") { v -> vm.update { it.copy(shmAmplitudeM = v) } }
              LabSliderRow("Spring k", s.shmSpringK, 2.0..60.0, "N/m", accent, "slider_shm_k") { v -> vm.update { it.copy(shmSpringK = v) } }
              LabSliderRow("Mass m", s.shmMassKg, 0.3..5.0, "kg", accent, "slider_shm_m") { v -> vm.update { it.copy(shmMassKg = v) } }
              LabSliderRow("Phase φ", s.shmPhaseRad, -PI..PI, "rad", accent, "slider_shm_phi") { v -> vm.update { it.copy(shmPhaseRad = v) } }
              LabSliderRow("Time t", s.shmEvalTimeS, 0.0..tMax, "s", accent, "slider_shm_t") { v -> vm.update { it.copy(shmEvalTimeS = v) } }
            }
          }

          else -> Unit
        }
      }
    }
  }
}

@Composable
private fun OscPlotCard(
  title: String,
  subtitle: String,
  badge: String,
  badgeKind: LabStatusKind,
  curve1: List<Pair<Double, Double>>,
  color1: Color,
  curve2: List<Pair<Double, Double>>? = null,
  color2: Color = Color.Yellow,
  xMin: Double = 0.0,
  xMax: Double,
  yLimit: Double,
  markersX: List<Double> = emptyList(),
  evalPoint: Pair<Double, Double>? = null,
  contentDesc: String,
  testTag: String,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        LabSectionHeader(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
        LabStatusBadge(label = badge, kind = badgeKind)
      }
      val axisColor = colors.divider
      val dotColor = colors.warning
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(175.dp)
          .semantics { contentDescription = contentDesc }
          .testTag(testTag),
      ) {
        val padX = 14f; val padY = 14f
        val w = size.width - 2f * padX
        val h = size.height - 2f * padY
        val dx = (xMax - xMin).coerceAtLeast(1e-6)
        val midY = padY + h * 0.5f
        drawLine(axisColor, Offset(padX, midY), Offset(padX + w, midY), 1.4f, pathEffect = OscDash)
        markersX.forEach { mx ->
          val px = padX + ((mx - xMin) / dx * w).toFloat()
          if (px in padX..(padX + w)) {
            drawLine(axisColor.copy(alpha = 0.65f), Offset(px, padY), Offset(px, padY + h), 1.2f, pathEffect = OscDash)
          }
        }
        fun plot(pts: List<Pair<Double, Double>>, c: Color, sw: Float) {
          if (pts.size < 2) return
          val p = Path()
          pts.forEachIndexed { i, (x, y) ->
            val px = padX + ((x - xMin) / dx * w).toFloat().coerceIn(0f, w)
            val py = midY - (y / yLimit * (h * 0.46f)).toFloat().coerceIn(-h * 0.49f, h * 0.49f)
            if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
          }
          drawPath(p, c, style = Stroke(sw, cap = StrokeCap.Round))
        }
        curve2?.let { plot(it, color2, 2.2f) }
        plot(curve1, color1, 3f)
        evalPoint?.let { (ex, ey) ->
          val px = padX + ((ex - xMin) / dx * w).toFloat().coerceIn(0f, w)
          val py = midY - (ey / yLimit * (h * 0.46f)).toFloat().coerceIn(-h * 0.49f, h * 0.49f)
          drawCircle(dotColor, 7f, Offset(px, py))
        }
      }
    }
  }
}

@Composable
private fun OscMetricRow(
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
private fun OscControlCard(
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
