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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.WaveLockMode
import com.example.physics.waves.WaveMediumComparisonBar
import com.example.physics.waves.WaveMediumPreset
import com.example.physics.waves.WaveQuantitiesCi15Facade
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
data class WaveQuantitiesCi15UiState(
  // W40
  val medium: WaveMediumPreset = WaveMediumPreset.TAUT_STRING,
  val tensionN: Double = 64.0,
  val linearDensityKgPerM: Double = 0.25,
  val waterDepthM: Double = 2.5,
  val temperatureC: Double = 20.0,
  val travelDistanceM: Double = 20.0,
  val wsTimeS: Double = 0.25,
  // W41
  val lockMode: WaveLockMode = WaveLockMode.FIXED_SPEED,
  val wfFrequencyHz: Double = 1.0,
  val wfWavelengthM: Double = 4.0,
  val wfLockedSpeedMPerS: Double = 4.0,
  val wfTimeS: Double = 0.25,
)

class WaveQuantitiesCi15ViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(WaveQuantitiesCi15UiState())
  val uiState: StateFlow<WaveQuantitiesCi15UiState> = _uiState.asStateFlow()

  fun update(transform: (WaveQuantitiesCi15UiState) -> WaveQuantitiesCi15UiState) {
    _uiState.update(transform)
  }
}

private fun fmtWq(v: Double): String = when {
  !v.isFinite() -> "—"
  abs(v) < 1e-4 -> "0"
  abs(v) >= 100.0 -> String.format(Locale.US, "%.1f", v)
  else -> String.format(Locale.US, "%.3f", v)
}

@Composable
fun WaveQuantitiesCi15Content(
  mode: OscillationsMode,
  vm: WaveQuantitiesCi15ViewModel,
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
          OscillationsMode.WAVE_SPEED -> {
            val ev = WaveQuantitiesCi15Facade.evaluateWaveSpeed(
              medium = s.medium,
              tensionN = s.tensionN,
              linearDensityKgPerM = s.linearDensityKgPerM,
              waterDepthM = s.waterDepthM,
              temperatureC = s.temperatureC,
              travelDistanceM = s.travelDistanceM,
              evalTimeS = s.wsTimeS,
            )
            LabSectionHeader(
              title = "Wave Speed (W40)",
              subtitle = "${ev.medium.label} · ${ev.medium.speedEquation}",
            )
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  LabStatusBadge(label = ev.medium.label.uppercase(Locale.US), kind = LabStatusKind.INFO)
                  LabStatusBadge(label = "v = ${fmtWq(ev.waveSpeedMPerS)} m/s", kind = LabStatusKind.READY)
                }
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.spatialProfile, accent, false)),
                  yMaxAbs = max(ev.amplitudeM * 1.3, 0.5),
                  zeroCentered = true,
                  markerX = ev.trackedCrestXM,
                  description = "Traveling wave profile showing crest advancing at medium wave speed",
                )
                MediumSpeedComparisonBars(
                  bars = ev.comparisonBars,
                  accent = accent,
                )
                Ci14MetricRow(
                  Triple("WAVE SPEED v", fmtWq(ev.waveSpeedMPerS), "m/s"),
                  Triple("TRAVEL TIME", fmtWq(ev.travelTimeS), "s (${fmtWq(ev.travelDistanceM)} m)"),
                  Triple("MAX PART. v_y", fmtWq(ev.maxParticleSpeedMPerS), "m/s"),
                  Triple("REF λ", fmtWq(ev.wavelengthM), "m"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                WaveMediumPreset.entries.forEach { preset ->
                  LabPresetChip(
                    label = preset.label,
                    selected = s.medium == preset,
                    onClick = { vm.update { it.copy(medium = preset) } },
                    accentColor = accent,
                    testTag = "w40_medium_${preset.name.lowercase(Locale.US)}",
                  )
                }
              }
              when (s.medium) {
                WaveMediumPreset.TAUT_STRING -> {
                  LabSliderRow("Tension T", s.tensionN, 5.0..250.0, "N", accent, "w40_tension_slider") { v ->
                    vm.update { it.copy(tensionN = v) }
                  }
                  LabSliderRow("Density μ", s.linearDensityKgPerM, 0.02..2.0, "kg/m", accent, "w40_mu_slider") { v ->
                    vm.update { it.copy(linearDensityKgPerM = v) }
                  }
                }
                WaveMediumPreset.SHALLOW_WATER -> {
                  LabSliderRow("Water depth h", s.waterDepthM, 0.2..20.0, "m", accent, "w40_depth_slider") { v ->
                    vm.update { it.copy(waterDepthM = v) }
                  }
                }
                WaveMediumPreset.DRY_AIR_SOUND -> {
                  LabSliderRow("Temperature T", s.temperatureC, -40.0..80.0, "°C", accent, "w40_temp_slider") { v ->
                    vm.update { it.copy(temperatureC = v) }
                  }
                }
              }
              LabSliderRow("Distance d", s.travelDistanceM, 1.0..200.0, "m", accent, "w40_distance_slider") { v ->
                vm.update { it.copy(travelDistanceM = v) }
              }
              LabSliderRow("Time t", s.wsTimeS, 0.0..3.0, "s", accent, "w40_time_slider") { v ->
                vm.update { it.copy(wsTimeS = v) }
              }
            }
          }

          OscillationsMode.WAVELENGTH_FREQUENCY -> {
            val ev = WaveQuantitiesCi15Facade.evaluateWavelengthFrequency(
              lockMode = s.lockMode,
              frequencyHz = s.wfFrequencyHz,
              wavelengthM = s.wfWavelengthM,
              lockedSpeedMPerS = s.wfLockedSpeedMPerS,
              evalTimeS = s.wfTimeS,
            )
            LabSectionHeader(
              title = "Wavelength & Frequency (W41)",
              subtitle = "${ev.lockMode.label} · v = fλ = λ/T = ω/k",
            )
            LabSurface(tone = LabSurfaceTone.CONTAINER, contentPadding = PaddingValues(spacing.xs)) {
              Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  LabStatusBadge(label = "${fmtWq(ev.cyclesInWindow)} CYCLES / 10 m", kind = LabStatusKind.INFO)
                  LabStatusBadge(label = "v = ${fmtWq(ev.waveSpeedMPerS)} m/s", kind = LabStatusKind.READY)
                }
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.spatialProfile, accent, false)),
                  yMaxAbs = max(ev.amplitudeM * 1.3, 0.5),
                  zeroCentered = true,
                  markerX = ev.trackedCrestXM,
                  description = "Spatial waveform snapshot y(x,t) over a 10 m window",
                )
                Ci14MultiCurveCanvas(
                  series = listOf(Triple(ev.inverseCurveFreqToLambda, colors.info, false)),
                  yMaxAbs = max(ev.inverseCurveFreqToLambda.maxOfOrNull { it.second } ?: 12.0, ev.wavelengthM * 1.2).coerceAtMost(22.0),
                  zeroCentered = false,
                  markerX = ev.frequencyHz,
                  markers = listOf(ev.frequencyHz to ev.wavelengthM.coerceAtMost(20.0)),
                  description = "Inverse relation wavelength lambda versus frequency f at active wave speed v",
                )
                Ci14MetricRow(
                  Triple("WAVELENGTH λ", fmtWq(ev.wavelengthM), "m"),
                  Triple("FREQUENCY f", fmtWq(ev.frequencyHz), "Hz"),
                  Triple("PERIOD T = 1/f", fmtWq(ev.periodS), "s"),
                  Triple("k = 2π/λ", fmtWq(ev.waveNumberRadPerM), "rad/m"),
                )
              }
            }
            Ci14ControlCard(meta.equation, ev.scopeNote) {
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                WaveLockMode.entries.forEach { lm ->
                  LabPresetChip(
                    label = lm.label,
                    selected = s.lockMode == lm,
                    onClick = { vm.update { it.copy(lockMode = lm) } },
                    accentColor = accent,
                    testTag = "w41_lock_${lm.name.lowercase(Locale.US)}",
                  )
                }
              }
              when (s.lockMode) {
                WaveLockMode.FIXED_SPEED -> {
                  LabSliderRow("Speed v", s.wfLockedSpeedMPerS, 1.0..10.0, "m/s", accent, "w41_speed_slider") { v ->
                    vm.update { it.copy(wfLockedSpeedMPerS = v) }
                  }
                  LabSliderRow("Frequency f", s.wfFrequencyHz, 0.25..4.0, "Hz", accent, "w41_freq_slider") { v ->
                    vm.update { it.copy(wfFrequencyHz = v) }
                  }
                }
                WaveLockMode.FIXED_WAVELENGTH -> {
                  LabSliderRow("Frequency f", s.wfFrequencyHz, 0.25..4.0, "Hz", accent, "w41_freq_slider") { v ->
                    vm.update { it.copy(wfFrequencyHz = v) }
                  }
                }
                WaveLockMode.FIXED_FREQUENCY -> {
                  LabSliderRow("Wavelength λ", s.wfWavelengthM, 0.8..10.0, "m", accent, "w41_lambda_slider") { v ->
                    vm.update { it.copy(wfWavelengthM = v) }
                  }
                }
              }
              LabSliderRow("Time t", s.wfTimeS, 0.0..4.0, "s", accent, "w41_time_slider") { v ->
                vm.update { it.copy(wfTimeS = v) }
              }
            }
          }

          else -> Unit
        }
      }
    }
  }
}

@Composable
private fun MediumSpeedComparisonBars(
  bars: List<WaveMediumComparisonBar>,
  accent: androidx.compose.ui.graphics.Color,
) {
  val colors = LabTokens.colors
  val maxSpeed = max(bars.maxOfOrNull { it.speedMPerS } ?: 1.0, 1.0)
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    bars.forEach { bar ->
      val frac = (bar.speedMPerS / maxSpeed).toFloat().coerceIn(0.02f, 1f)
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = bar.label,
          style = LabTokens.typography.bodySecondary,
          color = if (bar.isSelected) colors.textPrimary else colors.textMuted,
          modifier = Modifier.widthIn(min = 84.dp),
        )
        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(10.dp)
            .semantics { contentDescription = "${bar.label} wave speed ${fmtWq(bar.speedMPerS)} m/s" },
        ) {
          drawRect(color = colors.borderSubtle.copy(alpha = 0.35f), size = size)
          drawRect(
            color = if (bar.isSelected) accent else colors.info.copy(alpha = 0.55f),
            topLeft = Offset.Zero,
            size = Size(size.width * frac, size.height),
          )
        }
        Text(
          text = "${fmtWq(bar.speedMPerS)} m/s",
          style = LabTokens.typography.bodySecondary,
          color = if (bar.isSelected) colors.textPrimary else colors.textMuted,
        )
      }
    }
  }
}
