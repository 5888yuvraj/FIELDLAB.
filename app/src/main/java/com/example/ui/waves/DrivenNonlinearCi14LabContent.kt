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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
data class DrivenNonlinearCi14UiState(
  // W29
  val resZeta: Double = 0.25,
  val resForce: Double = 16.0,
  // W30
  val phZeta: Double = 0.25,
  val phRatio: Double = 1.0,
  // W31
  val impB: Double = 2.0,
  val impOmega: Double = 4.0,
  // W32
  val paramRatio: Double = 2.0,
  val paramH: Double = 0.35,
  val paramZeta: Double = 0.02,
  // W33
  val nlBeta: Double = 2.0,
  val nlAmp: Double = 1.1,
  // W34
  val duffKind: DuffingKindPreset = DuffingKindPreset.HARDENING,
  val duffGamma: Double = 0.45,
  val duffOmega: Double = 1.25,
  // W35
  val chaosGamma: Double = 0.39,
)

class DrivenNonlinearCi14ViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(DrivenNonlinearCi14UiState())
  val uiState: StateFlow<DrivenNonlinearCi14UiState> = _uiState.asStateFlow()

  fun update(transform: (DrivenNonlinearCi14UiState) -> DrivenNonlinearCi14UiState) {
    _uiState.update(transform)
  }
}

private fun fmtDn(v: Double): String = when {
  !v.isFinite() -> "—"
  abs(v) < 1e-4 -> "0"
  else -> String.format(Locale.US, "%.3f", v)
}

@Composable
fun DrivenNonlinearCi14Content(
  mode: OscillationsMode,
  vm: DrivenNonlinearCi14ViewModel,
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
          OscillationsMode.RESONANCE_CURVES -> {
            val ev = DrivenNonlinearCi14Facade.evaluateResonanceCurves(forceAmplitudeN = s.resForce, zeta = s.resZeta)
            LabSectionHeader(title = "Resonance Curves (W29)", subtitle = "Normalized response A(ω) / (F₀/k) across damping ratios")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.primaryCurve, accent, false),
                    Triple(ev.lowDampCurve, colors.warning, true),
                    Triple(ev.highDampCurve, colors.info, true),
                  ),
                  yMaxAbs = max(ev.primaryCurve.maxOfOrNull { it.second } ?: 3.0, 3.8),
                  zeroCentered = false,
                  markerX = (ev.resonanceOmegaRadPerS ?: 0.0) / ev.omega0RadPerS,
                  description = "Resonance amplitude curves comparing active, low, and high damping",
                )
                Ci14MetricRow(
                  Triple("ω_r", ev.resonanceOmegaRadPerS?.let { fmtDn(it) } ?: "DC (0)", "rad/s"),
                  Triple("PEAK AMP", ev.peakAmplitudeM?.let { fmtDn(it) } ?: fmtDn(ev.staticAmplitudeM), "m"),
                  Triple("BANDWIDTH", fmtDn(ev.bandwidthDeltaOmega), "rad/s"),
                  Triple("STATIC F₀/k", fmtDn(ev.staticAmplitudeM), "m"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Damping ratio ζ", s.resZeta, 0.1..1.2, "", accent, "w29_zeta_slider") { v -> vm.update { it.copy(resZeta = v) } }
              LabSliderRow("Force F₀", s.resForce, 4.0..48.0, "N", accent, "w29_force_slider") { v -> vm.update { it.copy(resForce = v) } }
            }
          }

          OscillationsMode.FORCED_PHASE_DIFFERENCE -> {
            val ev = DrivenNonlinearCi14Facade.evaluateForcedPhaseDifference(zeta = s.phZeta, driveRatio = s.phRatio)
            LabSectionHeader(title = "Phase Difference (W30)", subtitle = ev.regimeLabel)
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.ratioToPhaseDegCurve, accent, false)),
                  yMaxAbs = 185.0,
                  zeroCentered = false,
                  markerX = ev.driveRatio,
                  description = "Phase lag δ in degrees versus frequency ratio ω/ω₀",
                )
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.timeToForceNorm, colors.warning, true),
                    Triple(ev.timeToDispNorm, colors.info, false),
                  ),
                  yMaxAbs = 1.25,
                  zeroCentered = true,
                  description = "Normalized driving force and lagging steady-state displacement",
                )
                Ci14MetricRow(
                  Triple("PHASE LAG δ", "${fmtDn(ev.phaseLagDeg)}°", ""),
                  Triple("RATIO ω/ω₀", fmtDn(ev.driveRatio), ""),
                  Triple("AMPLITUDE", fmtDn(ev.amplitudeM), "m"),
                  Triple("ζ", fmtDn(ev.zeta), ""),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Drive ω/ω₀", s.phRatio, 0.2..2.4, "", accent, "w30_ratio_slider") { v -> vm.update { it.copy(phRatio = v) } }
              LabSliderRow("Damping ratio ζ", s.phZeta, 0.08..1.2, "", accent, "w30_zeta_slider") { v -> vm.update { it.copy(phZeta = v) } }
            }
          }

          OscillationsMode.MECHANICAL_IMPEDANCE -> {
            val ev = DrivenNonlinearCi14Facade.evaluateMechanicalImpedance(dampingB = s.impB, driveOmegaRadPerS = s.impOmega)
            LabSectionHeader(title = "Mechanical Impedance (W31)", subtitle = "Z(ω) = b + i(mω − k/ω)  [N·s/m]")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.ratioToImpedanceMag, accent, false),
                    Triple(ev.ratioToAvgPower, colors.success, true),
                  ),
                  yMaxAbs = max(ev.ratioToImpedanceMag.maxOfOrNull { it.second } ?: 20.0, ev.ratioToAvgPower.maxOfOrNull { it.second } ?: 20.0) * 1.05,
                  zeroCentered = false,
                  markerX = ev.driveOmegaRadPerS / 4.0,
                  description = "Impedance magnitude and average absorbed power versus frequency ratio",
                )
                Ci14MetricRow(
                  Triple("|Z(ω)|", fmtDn(ev.impedanceMag), "N·s/m"),
                  Triple("PHASE φ_Z", "${fmtDn(ev.impedancePhaseDeg)}°", ""),
                  Triple("VEL AMP v", fmtDn(ev.velocityAmpMPerS), "m/s"),
                  Triple("AVG POWER", fmtDn(ev.avgPowerW), "W"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Drive ω", s.impOmega, 1.2..10.0, "rad/s", accent, "w31_omega_slider") { v -> vm.update { it.copy(impOmega = v) } }
              LabSliderRow("Resistance b", s.impB, 0.6..12.0, "N·s/m", accent, "w31_b_slider") { v -> vm.update { it.copy(impB = v) } }
            }
          }

          OscillationsMode.PARAMETRIC_RESONANCE -> {
            val ev = DrivenNonlinearCi14Facade.evaluateParametricResonance(pumpRatio = s.paramRatio, modulationDepthH = s.paramH, dampingZeta = s.paramZeta)
            LabSectionHeader(title = "Parametric Resonance (W32)", subtitle = "Damped Mathieu equation + Floquet stability tongue")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                LabStatusBadge(
                  label = if (ev.isUnstable) "UNSTABLE TONGUE (|Tr| > 1+det)" else "STABLE BOUNDED",
                  kind = if (ev.isUnstable) LabStatusKind.ERROR else LabStatusKind.READY,
                )
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.timeToX, if (ev.isUnstable) colors.error else accent, false)),
                  yMaxAbs = max(ev.timeToX.maxOfOrNull { abs(it.second) } ?: 1.0, 0.6) * 1.1,
                  zeroCentered = true,
                  description = "Mathieu parametric oscillator displacement response",
                )
                // Compact Ince–Strutt instability tongue map
                Canvas(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .semantics { contentDescription = "Floquet stability map across pump ratio and modulation depth" },
                ) {
                  val cols = 15; val rows = 9
                  val cw = size.width / cols; val ch = size.height / rows
                  ev.stabilityGrid.forEachIndexed { idx, (pr, hVal, unst) ->
                    val c = idx / rows; val r = idx % rows
                    drawRect(
                      color = if (unst) colors.error.copy(alpha = 0.55f) else colors.info.copy(alpha = 0.16f),
                      topLeft = Offset(c * cw, size.height - (r + 1) * ch),
                      size = Size(cw - 1f, ch - 1f),
                    )
                    if (abs(pr - ev.pumpRatio) < 0.12 && abs(hVal - ev.modulationDepthH) < 0.08) {
                      drawCircle(colors.warning, 5f, Offset((c + 0.5f) * cw, size.height - (r + 0.5f) * ch))
                    }
                  }
                }
                Ci14MetricRow(
                  Triple("ω_p / ω₀", fmtDn(ev.pumpRatio), ""),
                  Triple("MOD DEPTH h", fmtDn(ev.modulationDepthH), ""),
                  Triple("Tr(M)", fmtDn(ev.monodromyTrace), ""),
                  Triple("GROWTH ×", fmtDn(ev.maxGrowthFactor), ""),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Pump ω_p/ω₀", s.paramRatio, 0.8..2.7, "", accent, "w32_ratio_slider") { v -> vm.update { it.copy(paramRatio = v) } }
              LabSliderRow("Modulation h", s.paramH, 0.0..0.85, "", accent, "w32_h_slider") { v -> vm.update { it.copy(paramH = v) } }
              LabSliderRow("Damping ζ", s.paramZeta, 0.0..0.18, "", accent, "w32_zeta_slider") { v -> vm.update { it.copy(paramZeta = v) } }
            }
          }

          OscillationsMode.NONLINEAR_OSCILLATIONS -> {
            val ev = DrivenNonlinearCi14Facade.evaluateNonlinearOscillation(betaCubic = s.nlBeta, amplitudeM = s.nlAmp)
            LabSectionHeader(title = "Nonlinear Oscillations (W33)", subtitle = "Amplitude-dependent period T(A) vs linear T₀")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.timeToXNonlinear, accent, false),
                    Triple(ev.timeToXLinear, colors.warning, true),
                  ),
                  yMaxAbs = max(ev.amplitudeM * 1.25, 1.0),
                  zeroCentered = true,
                  description = "Anharmonic nonlinear oscillator versus linear SHM reference",
                )
                Ci14MetricRow(
                  Triple("T(NONLIN)", fmtDn(ev.estimatedNonlinearPeriodS), "s"),
                  Triple("T₀ (LIN)", fmtDn(ev.linearPeriodS), "s"),
                  Triple("T / T₀", fmtDn(ev.periodRatio), ""),
                  Triple("E DRIFT", fmtDn(ev.energyDriftRel), "rel"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              LabSliderRow("Amplitude A", s.nlAmp, 0.2..1.7, "m", accent, "w33_amp_slider") { v -> vm.update { it.copy(nlAmp = v) } }
              LabSliderRow("Cubic β", s.nlBeta, -1.2..6.0, "", accent, "w33_beta_slider") { v -> vm.update { it.copy(nlBeta = v) } }
            }
          }

          OscillationsMode.DUFFING_OSCILLATOR -> {
            val ev = DrivenNonlinearCi14Facade.evaluateDuffingOscillator(s.duffKind, driveGamma = s.duffGamma, driveOmega = s.duffOmega)
            LabSectionHeader(title = "Duffing Oscillator (W34)", subtitle = ev.kind.label)
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Ci14PhasePortraitCanvas(ev.phasePortrait, accent, "Duffing phase portrait (x, v)")
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.potentialCurve, colors.info, false)),
                  yMaxAbs = max(ev.potentialCurve.maxOfOrNull { abs(it.second) } ?: 1.0, 1.0) * 1.1,
                  zeroCentered = true,
                  description = "Duffing potential well U(x)",
                )
                Ci14MetricRow(
                  Triple("PEAK |x|", fmtDn(ev.peakDisplacement), ""),
                  Triple("RMS x", fmtDn(ev.rmsDisplacement), ""),
                  Triple("DRIVE γ", fmtDn(ev.driveGamma), ""),
                  Triple("DRIVE ω", fmtDn(ev.driveOmega), "rad/s"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                DuffingKindPreset.entries.forEach { preset ->
                  LabPresetChip(preset.label, s.duffKind == preset, { vm.update { it.copy(duffKind = preset) } }, accentColor = accent, testTag = "w34_kind_${preset.name.lowercase(Locale.US)}")
                }
              }
              LabSliderRow("Drive γ", s.duffGamma, 0.1..1.0, "", accent, "w34_gamma_slider") { v -> vm.update { it.copy(duffGamma = v) } }
              LabSliderRow("Drive ω", s.duffOmega, 0.5..2.5, "rad/s", accent, "w34_omega_slider") { v -> vm.update { it.copy(duffOmega = v) } }
            }
          }

          OscillationsMode.CHAOTIC_OSCILLATIONS -> {
            val ev = DrivenNonlinearCi14Facade.evaluateChaoticOscillator(driveGamma = s.chaosGamma)
            LabSectionHeader(title = "Chaotic Oscillations (W35)", subtitle = "Double-well Duffing · Poincaré section & sensitivity")
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                LabStatusBadge(
                  label = ev.regimeLabel,
                  kind = if (ev.regimeLabel.startsWith("SENSITIVE")) LabStatusKind.WARNING else LabStatusKind.INFO,
                )
                Ci14PhasePortraitCanvas(ev.trajectoryPoints, accent, "Double-well Duffing trajectory and Poincaré points", poincare = ev.poincarePoints)
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.divergenceCurve, colors.warning, false)),
                  yMaxAbs = 5.0,
                  zeroCentered = true,
                  description = "Log10 separation of twin trajectories starting Δx₀ = 1e-4 apart",
                )
                Ci14MetricRow(
                  Triple("DRIVE γ", fmtDn(ev.driveGamma), ""),
                  Triple("POINCARÉ PTS", "${ev.poincarePoints.size}", ""),
                  Triple("log₁₀|Δx|_end", fmtDn(ev.finalLogSeparation), ""),
                  Triple("DRIVE ω", fmtDn(ev.driveOmega), "rad/s"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                LabPresetChip("Periodic (γ=0.22)", abs(s.chaosGamma - 0.22) < 0.02, { vm.update { it.copy(chaosGamma = 0.22) } }, accentColor = accent, testTag = "w35_periodic")
                LabPresetChip("Chaotic (γ=0.39)", abs(s.chaosGamma - 0.39) < 0.02, { vm.update { it.copy(chaosGamma = 0.39) } }, accentColor = accent, testTag = "w35_chaotic")
              }
              LabSliderRow("Drive γ", s.chaosGamma, 0.18..0.52, "", accent, "w35_gamma_slider") { v -> vm.update { it.copy(chaosGamma = v) } }
            }
          }

          else -> Unit
        }
      }
    }
  }
}

@Composable
private fun Ci14PhasePortraitCanvas(
  pts: List<Pair<Double, Double>>,
  lineColor: Color,
  description: String,
  poincare: List<Pair<Double, Double>> = emptyList(),
) {
  val colors = LabTokens.colors
  val maxX = max(pts.maxOfOrNull { abs(it.first) } ?: 1.5, 1.0) * 1.1
  val maxV = max(pts.maxOfOrNull { abs(it.second) } ?: 1.5, 1.0) * 1.1
  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(210.dp)
      .semantics { contentDescription = description },
  ) {
    val cx = size.width * 0.5f; val cy = size.height * 0.5f
    val rx = size.width * 0.44f; val ry = size.height * 0.44f
    drawLine(colors.borderSubtle, Offset(18f, cy), Offset(size.width - 18f, cy), 1.4f)
    drawLine(colors.borderSubtle, Offset(cx, 18f), Offset(cx, size.height - 18f), 1.4f)
    if (pts.size >= 2) {
      val path = Path().apply {
        moveTo(cx + (pts[0].first / maxX).toFloat() * rx, cy - (pts[0].second / maxV).toFloat() * ry)
        for (i in 1 until pts.size) {
          lineTo(cx + (pts[i].first / maxX).toFloat() * rx, cy - (pts[i].second / maxV).toFloat() * ry)
        }
      }
      drawPath(path, lineColor, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
    }
    poincare.forEach { (x, v) ->
      drawCircle(colors.warning, radius = 4.2f, center = Offset(cx + (x / maxX).toFloat() * rx, cy - (v / maxV).toFloat() * ry))
    }
  }
}
