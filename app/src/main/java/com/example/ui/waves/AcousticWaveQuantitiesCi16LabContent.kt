package com.example.ui.waves

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.AcousticWaveQuantitiesCi16Facade
import com.example.physics.waves.DispersionModel
import com.example.physics.waves.DispersionRegime
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import com.example.ui.mechanics.LabSliderRow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
data class AcousticWaveQuantitiesCi16UiState(
  // W70: Acoustic beats
  val beatFreq1Hz: Double = 440.0,
  val beatFreq2Hz: Double = 444.0,
  val beatAmp1: Double = 1.0,
  val beatAmp2: Double = 1.0,
  val beatPhaseDeg: Double = 0.0,
  // W84: Acoustic interference
  val intFreqHz: Double = 686.4,
  val intSeparationM: Double = 1.50,
  val intPhaseDeg: Double = 0.0,
  val intCoherent: Boolean = true,
  val intSpl0Db: Double = 70.0,
  val intProbeXM: Double = 6.0,
  val intProbeYM: Double = 0.0,
  // W96: Mechanical wave dispersion
  val dispModel: DispersionModel = DispersionModel.STIFF_STRING,
  val dispK: Double = 2.0,
  val dispAlpha: Double = 0.20,
  val dispSpeedC: Double = 2.5,
)

class AcousticWaveQuantitiesCi16ViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(AcousticWaveQuantitiesCi16UiState())
  val uiState: StateFlow<AcousticWaveQuantitiesCi16UiState> = _uiState.asStateFlow()

  fun update(transform: (AcousticWaveQuantitiesCi16UiState) -> AcousticWaveQuantitiesCi16UiState) {
    _uiState.update(transform)
  }
}

private fun fmtCi16(v: Double): String = when {
  !v.isFinite() -> "—"
  abs(v) < 1e-4 -> "0"
  abs(v) >= 100.0 -> String.format(Locale.US, "%.1f", v)
  else -> String.format(Locale.US, "%.2f", v)
}

@Composable
fun AcousticWaveQuantitiesCi16Content(
  mode: OscillationsMode,
  vm: AcousticWaveQuantitiesCi16ViewModel,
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
          OscillationsMode.ACOUSTIC_BEATS -> {
            val ev = AcousticWaveQuantitiesCi16Facade.evaluateAcousticBeats(
              frequency1Hz = s.beatFreq1Hz,
              frequency2Hz = s.beatFreq2Hz,
              amplitude1Norm = s.beatAmp1,
              amplitude2Norm = s.beatAmp2,
              phaseOffsetDeg = s.beatPhaseDeg,
            )
            LabSectionHeader(
              title = "Beats in Sound (W70)",
              subtitle = "${ev.regimeLabel} · ${ev.psychoacousticNote}",
            )
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  LabStatusBadge(
                    label = "f_beat = ${fmtCi16(ev.beatFrequencyHz)} Hz",
                    kind = if (ev.beatFrequencyHz in 0.1..15.0) LabStatusKind.READY else LabStatusKind.INFO,
                  )
                  LabStatusBadge(
                    label = "m = ${fmtCi16(ev.modulationDepth * 100.0)}%",
                    kind = LabStatusKind.INFO,
                  )
                }
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.resultantWave, accent, false),
                    Triple(ev.upperEnvelope, colors.warning, true),
                    Triple(ev.lowerEnvelope, colors.warning, true),
                  ),
                  yMaxAbs = max(ev.envelopeMaxNorm * 1.25, 0.5),
                  zeroCentered = true,
                  description = "Acoustic beat resultant pressure waveform enclosed by upper and lower amplitude envelopes",
                )
                Ci14MetricRow(
                  Triple("BEAT f_beat", fmtCi16(ev.beatFrequencyHz), "Hz"),
                  Triple("CARRIER f_avg", fmtCi16(ev.carrierFrequencyHz), "Hz"),
                  Triple("PERIOD T_beat", ev.beatPeriodS?.let { fmtCi16(it) } ?: "∞", "s"),
                  Triple("AVG λ (AIR)", fmtCi16(ev.wavelengthAvgM), "m"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                LabPresetChip(
                  label = "A4 +4 Hz",
                  selected = abs(s.beatFreq1Hz - 440.0) < 0.5 && abs(s.beatFreq2Hz - 444.0) < 0.5,
                  onClick = { vm.update { it.copy(beatFreq1Hz = 440.0, beatFreq2Hz = 444.0, beatAmp1 = 1.0, beatAmp2 = 1.0) } },
                  accentColor = accent,
                  testTag = "w70_preset_a4_4hz",
                )
                LabPresetChip(
                  label = "Tuning 1 Hz",
                  selected = abs(s.beatFreq1Hz - 440.0) < 0.5 && abs(s.beatFreq2Hz - 441.0) < 0.5,
                  onClick = { vm.update { it.copy(beatFreq1Hz = 440.0, beatFreq2Hz = 441.0, beatAmp1 = 1.0, beatAmp2 = 1.0) } },
                  accentColor = accent,
                  testTag = "w70_preset_tuning_1hz",
                )
                LabPresetChip(
                  label = "Rough 28 Hz",
                  selected = abs(s.beatFreq2Hz - s.beatFreq1Hz) > 20.0,
                  onClick = { vm.update { it.copy(beatFreq1Hz = 440.0, beatFreq2Hz = 468.0, beatAmp1 = 1.0, beatAmp2 = 1.0) } },
                  accentColor = accent,
                  testTag = "w70_preset_rough",
                )
                LabPresetChip(
                  label = "Unison",
                  selected = abs(s.beatFreq2Hz - s.beatFreq1Hz) < 0.05,
                  onClick = { vm.update { it.copy(beatFreq1Hz = 440.0, beatFreq2Hz = 440.0) } },
                  accentColor = accent,
                  testTag = "w70_preset_unison",
                )
              }
              LabSliderRow("Tone f₁", s.beatFreq1Hz, 200.0..880.0, "Hz", accent, "w70_f1_slider") { v ->
                vm.update { it.copy(beatFreq1Hz = v) }
              }
              LabSliderRow("Tone f₂", s.beatFreq2Hz, 200.0..880.0, "Hz", accent, "w70_f2_slider") { v ->
                vm.update { it.copy(beatFreq2Hz = v) }
              }
              LabSliderRow("Amplitude A₁", s.beatAmp1, 0.2..1.5, "norm", accent, "w70_a1_slider") { v ->
                vm.update { it.copy(beatAmp1 = v) }
              }
              LabSliderRow("Amplitude A₂", s.beatAmp2, 0.2..1.5, "norm", accent, "w70_a2_slider") { v ->
                vm.update { it.copy(beatAmp2 = v) }
              }
              LabSliderRow("Phase Δφ₀", s.beatPhaseDeg, -180.0..180.0, "deg", accent, "w70_phase_slider") { v ->
                vm.update { it.copy(beatPhaseDeg = v) }
              }
            }
          }

          OscillationsMode.ACOUSTIC_INTERFERENCE -> {
            val ev = AcousticWaveQuantitiesCi16Facade.evaluateAcousticInterference(
              frequencyHz = s.intFreqHz,
              separationM = s.intSeparationM,
              relativePhaseDeg = s.intPhaseDeg,
              isCoherent = s.intCoherent,
              singleSpeakerSplDb = s.intSpl0Db,
              probeXM = s.intProbeXM,
              probeYM = s.intProbeYM,
            )
            val yMax = max((ev.angleDegToSplDb.maxOfOrNull { it.second } ?: 90.0) + 5.0, ev.incoherentSplDb + 10.0)
            LabSectionHeader(
              title = "Acoustic Interference (W84)",
              subtitle = "${ev.classificationLabel} · λ = ${fmtCi16(ev.wavelengthM)} m in 20 °C air",
            )
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  LabStatusBadge(
                    label = "${ev.constructiveCount} MAX · ${ev.destructiveCount} MIN",
                    kind = LabStatusKind.READY,
                  )
                  LabStatusBadge(
                    label = "ΔL = ${String.format(Locale.US, "%+.1f", ev.interferenceGainDb)} dB",
                    kind = if (ev.interferenceGainDb >= 0.0) LabStatusKind.INFO else LabStatusKind.WARNING,
                  )
                }
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.angleDegToSplDb, accent, false),
                    Triple(ev.angleDegToIncoherentDb, colors.info, true),
                  ),
                  yMaxAbs = yMax,
                  zeroCentered = false,
                  description = "Far-field sound pressure level SPL(theta) comparing coherent interference against incoherent sum baseline",
                )
                Ci14MetricRow(
                  Triple("COH. SPL", fmtCi16(ev.coherentSplDb), "dB"),
                  Triple("INCOH. SPL", fmtCi16(ev.incoherentSplDb), "dB"),
                  Triple("PATH Δr", fmtCi16(ev.pathDifferenceM), "m"),
                  Triple("PHASE Δφ", fmtCi16(ev.phaseDifferenceDeg), "deg"),
                )
                Ci14MetricRow(
                  Triple("SPEAKER r₁", fmtCi16(ev.r1M), "m"),
                  Triple("SPEAKER r₂", fmtCi16(ev.r2M), "m"),
                  Triple("FRINGE Δy", ev.fringeSpacingM?.let { fmtCi16(it) } ?: "—", "m"),
                  Triple("FREQ f", fmtCi16(ev.frequencyHz), "Hz"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                LabPresetChip(
                  label = "Coherent",
                  selected = s.intCoherent,
                  onClick = { vm.update { it.copy(intCoherent = true) } },
                  accentColor = accent,
                  testTag = "w84_mode_coherent",
                )
                LabPresetChip(
                  label = "Incoherent",
                  selected = !s.intCoherent,
                  onClick = { vm.update { it.copy(intCoherent = false) } },
                  accentColor = accent,
                  testTag = "w84_mode_incoherent",
                )
                LabPresetChip(
                  label = "In-Phase 0°",
                  selected = abs(s.intPhaseDeg) < 1.0,
                  onClick = { vm.update { it.copy(intPhaseDeg = 0.0, intProbeYM = 0.0) } },
                  accentColor = accent,
                  testTag = "w84_preset_inphase",
                )
                LabPresetChip(
                  label = "Antiphase 180°",
                  selected = abs(abs(s.intPhaseDeg) - 180.0) < 1.0,
                  onClick = { vm.update { it.copy(intPhaseDeg = 180.0, intProbeYM = 0.0) } },
                  accentColor = accent,
                  testTag = "w84_preset_antiphase",
                )
              }
              LabSliderRow("Frequency f", s.intFreqHz, 150.0..1800.0, "Hz", accent, "w84_freq_slider") { v ->
                vm.update { it.copy(intFreqHz = v) }
              }
              LabSliderRow("Speaker spacing d", s.intSeparationM, 0.3..3.5, "m", accent, "w84_sep_slider") { v ->
                vm.update { it.copy(intSeparationM = v) }
              }
              LabSliderRow("Phase φ₀", s.intPhaseDeg, -180.0..180.0, "deg", accent, "w84_phase_slider") { v ->
                vm.update { it.copy(intPhaseDeg = v) }
              }
              LabSliderRow("Listener y", s.intProbeYM, -6.0..6.0, "m", accent, "w84_probey_slider") { v ->
                vm.update { it.copy(intProbeYM = v) }
              }
              LabSliderRow("Source SPL L₀", s.intSpl0Db, 45.0..95.0, "dB", accent, "w84_spl_slider") { v ->
                vm.update { it.copy(intSpl0Db = v) }
              }
            }
          }

          OscillationsMode.MECHANICAL_DISPERSION -> {
            val ev = AcousticWaveQuantitiesCi16Facade.evaluateMechanicalDispersion(
              model = s.dispModel,
              probeKRadPerM = s.dispK,
              stiffnessAlphaM2 = s.dispAlpha,
              baseSpeedMps = s.dispSpeedC,
            )
            val wMax = max(
              ev.omegaCurve.maxOfOrNull { it.second } ?: 10.0,
              ev.linearRefCurve.maxOfOrNull { it.second } ?: 10.0,
            ) * 1.08
            val vMax = max(
              ev.vpCurve.maxOfOrNull { abs(it.second) } ?: 6.0,
              ev.vgCurve.maxOfOrNull { abs(it.second) } ?: 6.0,
            ) * 1.15
            LabSectionHeader(
              title = "Mechanical Wave Dispersion (W96)",
              subtitle = "${ev.model.label} · ${ev.model.equation}",
            )
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  LabStatusBadge(
                    label = ev.regime.label,
                    kind = when (ev.regime) {
                      DispersionRegime.NON_DISPERSIVE -> LabStatusKind.READY
                      DispersionRegime.BACKWARD -> LabStatusKind.WARNING
                      else -> LabStatusKind.INFO
                    },
                  )
                  LabStatusBadge(
                    label = "v_g/v_p = ${fmtCi16(ev.ratioVgOverVp)}",
                    kind = LabStatusKind.READY,
                  )
                }
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.omegaCurve, accent, false),
                    Triple(ev.linearRefCurve, colors.info, true),
                  ),
                  yMaxAbs = wMax,
                  zeroCentered = false,
                  markerX = ev.probeKRadPerM,
                  markers = listOf(ev.probeKRadPerM to ev.omegaRadPerS),
                  description = "Mechanical dispersion relation omega(k) compared with nondispersive linear tangent reference",
                )
                Ci14MultiCurveCanvas(
                  series = listOf(
                    Triple(ev.vpCurve, colors.info, false),
                    Triple(ev.vgCurve, colors.warning, false),
                  ),
                  yMaxAbs = max(vMax, 1.0),
                  zeroCentered = ev.model == DispersionModel.BACKWARD_ENVELOPE,
                  markerX = ev.probeKRadPerM,
                  description = "Phase velocity v_p(k) and group velocity v_g(k) across wavenumber k",
                )
                Ci14MetricRow(
                  Triple("PHASE v_p", fmtCi16(ev.phaseVelocityMps), "m/s"),
                  Triple("GROUP v_g", fmtCi16(ev.groupVelocityMps), "m/s"),
                  Triple("CHECK Δω/Δk", fmtCi16(ev.secantGroupVelocityMps), "m/s"),
                  Triple("λ = 2π/k", fmtCi16(ev.wavelengthM), "m"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                DispersionModel.entries.forEach { m ->
                  LabPresetChip(
                    label = m.shortLabel,
                    selected = s.dispModel == m,
                    onClick = { vm.update { it.copy(dispModel = m) } },
                    accentColor = accent,
                    testTag = "w96_model_${m.name.lowercase(Locale.US)}",
                  )
                }
              }
              LabSliderRow("Wavenumber k₀", s.dispK, 0.3..5.5, "rad/m", accent, "w96_k_slider") { v ->
                vm.update { it.copy(dispK = v) }
              }
              if (s.dispModel == DispersionModel.STIFF_STRING) {
                LabSliderRow("Stiffness α", s.dispAlpha, 0.0..0.8, "m²", accent, "w96_alpha_slider") { v ->
                  vm.update { it.copy(dispAlpha = v) }
                }
              }
              if (s.dispModel != DispersionModel.DEEP_WATER && s.dispModel != DispersionModel.BACKWARD_ENVELOPE) {
                LabSliderRow("Base speed c", s.dispSpeedC, 0.8..6.0, "m/s", accent, "w96_speed_slider") { v ->
                  vm.update { it.copy(dispSpeedC = v) }
                }
              }
            }
          }

          else -> Unit
        }
      }
    }
  }
}
