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
import com.example.physics.waves.MusicalInterval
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
fun PitchFrequencyContent(
  controller: PitchFrequencyController,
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
      .testTag("w48_pitch_frequency_mode_content"),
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
                title = "${uiState.analysis.noteName} · ${String.format(Locale.US, "%.1f", uiState.analysis.frequencyHz)} Hz",
                subtitle = "${uiState.analysis.hearingRegister} · A4 = ${uiState.params.referenceA4Hz.toInt()} Hz",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "${if (uiState.analysis.centsError >= 0) "+" else ""}${String.format(Locale.US, "%.0f", uiState.analysis.centsError)}¢",
                kind = if (kotlin.math.abs(uiState.analysis.centsError) < 5.0) LabStatusKind.READY else LabStatusKind.INFO,
              )
            }

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val upperColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(165.dp)
                .semantics {
                  contentDescription = "Animated pitch waveform comparing the fundamental note against the selected musical interval upper note"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val midY = h / 2f
              val ampY = h * 0.36f
              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.5f)

              val rootPath = Path()
              val upperPath = Path()
              val steps = 180
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val px = frac * w
                val yr = controller.engine.waveAt(frac.toDouble(), uiState.analysis.frequencyHz).toFloat() * ampY
                val yu = controller.engine.waveAt(frac.toDouble(), uiState.analysis.equalTempUpperHz).toFloat() * ampY * 0.72f
                if (i == 0) {
                  rootPath.moveTo(px, midY - yr)
                  upperPath.moveTo(px, midY - yu)
                } else {
                  rootPath.lineTo(px, midY - yr)
                  upperPath.lineTo(px, midY - yu)
                }
              }
              val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
              drawPath(upperPath, upperColor, style = Stroke(width = 2.6f, pathEffect = dash))
              drawPath(rootPath, accent, style = Stroke(width = 3.6f, cap = StrokeCap.Round))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("● Root ${uiState.analysis.noteName}", style = LabTokens.typography.microLabel, color = accent)
              Text("--- ${uiState.params.interval.label} (${String.format(Locale.US, "%.1f", uiState.analysis.equalTempUpperHz)} Hz)", style = LabTokens.typography.microLabel, color = upperColor)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "NOTE",
            value = uiState.analysis.noteName,
            unit = "MIDI ${uiState.analysis.nearestMidiNote}",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "PERIOD T",
            value = String.format(Locale.US, "%.2f", uiState.analysis.periodMs),
            unit = "ms",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "12-TET vs JUST",
            value = "${if (uiState.analysis.intervalTemperamentDiffCents >= 0) "+" else ""}${String.format(Locale.US, "%.1f", uiState.analysis.intervalTemperamentDiffCents)}",
            unit = "cents",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("INTERVAL & OCTAVE", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              LabPresetChip(
                label = "−1 Oct",
                selected = false,
                accentColor = colors.success,
                onClick = { controller.shiftOctave(-1) },
                testTag = "w48_octave_down",
              )
              LabPresetChip(
                label = "+1 Oct",
                selected = false,
                accentColor = colors.success,
                onClick = { controller.shiftOctave(1) },
                testTag = "w48_octave_up",
              )
              MusicalInterval.entries.forEach { interval ->
                LabPresetChip(
                  label = "${interval.shortLabel} (${interval.ratioLabel})",
                  selected = uiState.params.interval == interval,
                  accentColor = accent,
                  onClick = { controller.setInterval(interval) },
                  testTag = "w48_interval_${interval.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Logarithmic Pitch (MIDI ${String.format(Locale.US, "%.1f", uiState.analysis.midiNumberExact)}) · Octave range ${String.format(Locale.US, "%.0f", uiState.analysis.octaveBelowHz)}–${String.format(Locale.US, "%.0f", uiState.analysis.octaveAboveHz)} Hz",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.analysis.midiNumberExact.toFloat().coerceIn(48f, 84f),
              onValueChange = { controller.setMidiFloat(it.toDouble()) },
              valueRange = 48f..84f,
              modifier = Modifier.testTag("w48_midi_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Pitch & Equal Temperament (W68)",
          formula = "f = 440 · 2^((m − 69)/12),   Δcents = 1200 log₂(f / f_ref)",
          explanation = "Human pitch perception is logarithmic: each octave doubles frequency (2:1, +1200 cents), and each equal-tempered semitone multiplies frequency by 2^(1/12) ≈ 1.0595. Notice how 12-TET differs slightly from pure Just ratios (e.g., Major 3rd ≈ +13.7¢ sharp).",
          assumptions = "12-tone equal temperament anchored at A4 = 440 Hz · pure harmonic comparison.",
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
