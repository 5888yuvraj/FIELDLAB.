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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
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
import com.example.physics.waves.InstrumentTimbrePreset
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
fun TimbreHarmonicsContent(
  controller: TimbreHarmonicsController,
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
      .testTag("w49_timbre_harmonics_mode_content"),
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
                title = uiState.params.preset.label,
                subtitle = uiState.params.preset.description,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (uiState.analysis.isHarmonicSeries) "Harmonic" else "Inharmonic",
                kind = if (uiState.analysis.isHarmonicSeries) LabStatusKind.READY else LabStatusKind.WARNING,
              )
            }

            // Steady-state waveform
            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val envColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .semantics {
                  contentDescription = "Animated synthesized waveform showing the tone color signature of the selected instrument"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val midY = h / 2f
              val peak = uiState.analysis.peakWaveAmplitude.coerceAtLeast(0.5)
              val scaleY = (h * 0.40f) / peak.toFloat()
              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.5f)
              val path = Path()
              val steps = 200
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val px = frac * w
                val y = controller.engine.steadyWaveformAt(frac * 2.0).toFloat() * scaleY
                if (i == 0) path.moveTo(px, midY - y) else path.lineTo(px, midY - y)
              }
              drawPath(path, accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
            }

            // Partial spectrum bars + Attack/Decay envelope side-by-side
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Column(modifier = Modifier.weight(1.2f)) {
                Text("PARTIAL SPECTRUM", style = LabTokens.typography.microLabel, color = colors.textMuted)
                Canvas(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .semantics { contentDescription = "Partial amplitude spectrum bars across harmonics or inharmonic overtones" },
                ) {
                  val amps = uiState.analysis.effectiveAmplitudes
                  val ratios = uiState.params.preset.partialRatios
                  val maxRatio = 7.2f
                  val barW = (size.width / 10f).coerceAtLeast(10f)
                  drawLine(dividerColor, Offset(0f, size.height - 4f), Offset(size.width, size.height - 4f), strokeWidth = 2f)
                  amps.forEachIndexed { i, amp ->
                    val x = ((ratios[i] / maxRatio).toFloat() * (size.width - barW)).coerceIn(0f, size.width - barW)
                    val barH = ((amp / 1.5) * (size.height - 10f)).toFloat().coerceAtLeast(2f)
                    val c = if (i % 2 == 0) accent else envColor
                    drawRect(c, topLeft = Offset(x, size.height - 4f - barH), size = Size(barW, barH))
                  }
                }
              }

              Column(modifier = Modifier.weight(0.8f)) {
                Text("ATTACK / DECAY", style = LabTokens.typography.microLabel, color = colors.textMuted)
                Canvas(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .semantics { contentDescription = "Instrument amplitude attack and decay envelope curve" },
                ) {
                  val path = Path()
                  val steps = 80
                  for (i in 0..steps) {
                    val t = i.toDouble() / steps
                    val env = controller.engine.envelopeAt(t).toFloat()
                    val px = t.toFloat() * size.width
                    val py = size.height - 4f - env * (size.height - 12f)
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                  }
                  drawLine(dividerColor, Offset(0f, size.height - 4f), Offset(size.width, size.height - 4f), strokeWidth = 2f)
                  drawPath(path, envColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
                }
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "CENTROID",
            value = String.format(Locale.US, "%.0f", uiState.analysis.spectralCentroidHz),
            unit = "Hz",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "BRIGHTNESS",
            value = String.format(Locale.US, "%.2f", uiState.analysis.brightnessRatio),
            unit = "× f₁",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "ATTACK",
            value = String.format(Locale.US, "%.0f", uiState.params.preset.attackMs),
            unit = "ms",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("INSTRUMENT TIMBRE", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              InstrumentTimbrePreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.shortLabel,
                  selected = uiState.params.preset == preset,
                  accentColor = accent,
                  onClick = { controller.selectPreset(preset) },
                  testTag = "w49_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Spectral brightness tilt = ${String.format(Locale.US, "%.2f", uiState.params.brightnessTilt)}× (${uiState.analysis.toneCharacter})",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.brightnessTilt.toFloat(),
              onValueChange = { controller.setBrightnessTilt(it.toDouble()) },
              valueRange = 0.2f..2.0f,
              modifier = Modifier.testTag("w49_tilt_slider"),
            )

            Text(
              text = "Fundamental pitch f₁ = ${String.format(Locale.US, "%.0f", uiState.params.fundamentalHz)} Hz",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.fundamentalHz.toFloat(),
              onValueChange = { controller.setFundamentalHz(it.toDouble()) },
              valueRange = 110f..880f,
              modifier = Modifier.testTag("w49_f1_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Timbre & Spectral Centroid (W69)",
          formula = "f_c = (Σ aₖ fₖ) / (Σ aₖ),   y(t) = E(t) Σ aₖ sin(2π rₖ f₁ t)",
          explanation = "Two notes with identical pitch f₁ and loudness sound different because of their overtone amplitudes (odd vs. even), harmonicity (integer vs. non-integer ratios like a bell), and attack/decay envelope E(t).",
          assumptions = "Six-partial additive synthesis · idealized exponential decay envelope.",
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
