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
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.SoundPressureMedium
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
import java.util.Locale
import kotlinx.coroutines.isActive

@Composable
fun SoundPressureContent(
  controller: SoundPressureController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w46_sound_pressure_mode_content"),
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
        LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              LabSectionHeader(
                title = uiState.params.medium.label,
                subtitle = "p_ref = ${String.format(Locale.US, "%.0f", uiState.params.medium.refPressurePa * 1e6)} µPa  ·  Z = ${String.format(Locale.US, "%.0f", uiState.analysis.acousticImpedanceRayl)} Rayl",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "${String.format(Locale.US, "%.0f", uiState.analysis.splDb)} dB SPL",
                kind = if (uiState.analysis.splDb >= 120.0) LabStatusKind.WARNING else LabStatusKind.INFO,
              )
            }

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val dispColor = colors.success
            val pColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .semantics {
                  contentDescription = "Synchronized longitudinal particle compression column and overlaid acoustic pressure versus displacement waveforms showing 90 degree quadrature"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val waveSpan = 2.0 // 2 wavelengths across canvas

              // Top lane: longitudinal particle compression / rarefaction
              val colTop = 10f
              val colHeight = h * 0.28f
              val cols = 28
              val rows = 4
              val dispShiftMax = (w / cols) * 0.72f
              for (c in 0 until cols) {
                val baseFrac = (c + 0.5) / cols
                val wlX = baseFrac * waveSpan
                val sNorm = controller.engine.normalizedDisplacementAt(wlX).toFloat()
                val pNorm = controller.engine.normalizedPressureAt(wlX).toFloat()
                val dotColor = if (pNorm >= 0f) {
                  pColor.copy(alpha = (0.35f + 0.65f * pNorm))
                } else {
                  accent.copy(alpha = (0.35f + 0.45f * (-pNorm)))
                }
                for (r in 0 until rows) {
                  val x = (baseFrac.toFloat() * w) + sNorm * dispShiftMax
                  val y = colTop + ((r + 0.5f) / rows) * colHeight
                  drawCircle(dotColor, radius = 4.2f, center = Offset(x, y))
                }
              }

              // Bottom lane: overlaid Δp(x,t) and s(x,t) waves showing 90° quadrature
              val midY = h * 0.68f
              val ampY = h * 0.24f
              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.5f)

              val pPath = Path()
              val sPath = Path()
              val steps = 180
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val wlX = frac * waveSpan
                val px = frac * w
                val py = midY - controller.engine.normalizedPressureAt(wlX).toFloat() * ampY
                val sy = midY - controller.engine.normalizedDisplacementAt(wlX).toFloat() * ampY
                if (i == 0) {
                  pPath.moveTo(px, py)
                  sPath.moveTo(px, sy)
                } else {
                  pPath.lineTo(px, py)
                  sPath.lineTo(px, sy)
                }
              }
              val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
              drawPath(sPath, dispColor, style = Stroke(width = 2.8f, pathEffect = dash))
              drawPath(pPath, pColor, style = Stroke(width = 3.8f, cap = StrokeCap.Round))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("● Acoustic pressure Δp (in phase w/ u)", style = LabTokens.typography.microLabel, color = pColor)
              Text("--- Displacement s (90° shift)", style = LabTokens.typography.microLabel, color = dispColor)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "p_rms",
            value = formatPressure(uiState.analysis.pRmsPa),
            unit = "Pa",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "p_peak",
            value = formatPressure(uiState.analysis.pPeakPa),
            unit = "Pa",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "v_max",
            value = String.format(Locale.US, "%.2e", uiState.analysis.particleVelocityPeakMps),
            unit = "m/s",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("MEDIUM & SPL PRESET", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              SoundPressureMedium.entries.forEach { medium ->
                LabPresetChip(
                  label = medium.shortLabel,
                  selected = uiState.params.medium == medium,
                  accentColor = accent,
                  onClick = { controller.setMedium(medium) },
                  testTag = "w46_medium_${medium.name.lowercase()}",
                )
              }
              SoundPressurePreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = kotlin.math.abs(uiState.params.splDb - preset.splDb) < 0.5,
                  accentColor = colors.warning,
                  onClick = { controller.setSplDb(preset.splDb) },
                  testTag = "w46_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "SPL = ${String.format(Locale.US, "%.1f", uiState.params.splDb)} dB · p_peak/p_atm = ${String.format(Locale.US, "%.2e", uiState.analysis.overpressureFractionOfAtm)}",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.splDb.toFloat(),
              onValueChange = { controller.setSplDb(it.toDouble()) },
              valueRange = 20f..140f,
              modifier = Modifier.testTag("w46_spl_slider"),
            )

            Text(
              text = "Frequency f = ${String.format(Locale.US, "%.0f", uiState.params.frequencyHz)} Hz · s_max = ${String.format(Locale.US, "%.2e", uiState.analysis.particleDisplacementPeakM)} m",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.frequencyHz.toFloat(),
              onValueChange = { controller.setFrequencyHz(it.toDouble()) },
              valueRange = 100f..2000f,
              modifier = Modifier.testTag("w46_freq_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Sound Pressure & Quadrature (W66)",
          formula = "p_max = Z v_max = ρ c ω s_max,   L_p = 20 log₁₀(p_rms / p_ref)",
          explanation = "Compressions (Δp > 0) occur where particles crowd together from both sides—so pressure maxima coincide with zero displacement (90° quadrature with s) and peak forward particle velocity u.",
          assumptions = "Plane progressive harmonic wave · small-amplitude linear acoustics (|Δp| ≪ p₀).",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}

private fun formatPressure(pa: Double): String =
  if (pa >= 0.1) String.format(Locale.US, "%.2f", pa)
  else String.format(Locale.US, "%.2e", pa)
