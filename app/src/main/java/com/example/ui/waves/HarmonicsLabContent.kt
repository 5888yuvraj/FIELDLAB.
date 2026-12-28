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
import com.example.physics.waves.StandingBoundaryCondition
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.PI
import kotlinx.coroutines.isActive

@Composable
fun HarmonicsContent(
  controller: HarmonicsController,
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
      .testTag("w39_harmonics_mode_content"),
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
            LabSectionHeader(
              title = "Harmonic Synthesis & Spectrum",
              subtitle = "${uiState.params.boundary.label} · f₁ = ${String.format(Locale.US, "%.0f", uiState.params.fundamentalHz)} Hz" +
                if (!uiState.params.boundary.supportsEvenHarmonics) " (even harmonics forbidden)" else "",
            )

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val primaryColor = colors.textPrimary
            val f1Color = colors.success.copy(alpha = 0.65f)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .semantics { contentDescription = "Synthesized periodic waveform combining allowed harmonics up to H8" },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val midY = h / 2f
              val maxAmp = uiState.analysis.peakEstimate.coerceAtLeast(1.0).toFloat()
              val scaleY = (h * 0.40f) / maxAmp
              val steps = 160

              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 2f)

              // Fundamental dashed guide
              val f1Path = Path()
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val theta = frac * 4.0 * PI // 2 fundamental cycles
                val y = controller.engine.harmonicWaveAt(1, theta).toFloat()
                val py = midY - y * scaleY
                if (i == 0) f1Path.moveTo(frac * w, py) else f1Path.lineTo(frac * w, py)
              }
              drawPath(f1Path, f1Color, style = Stroke(width = 2.5f))

              // Composite waveform
              val sumPath = Path()
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val theta = frac * 4.0 * PI
                val y = controller.engine.compositeWaveAt(theta).toFloat()
                val py = midY - y * scaleY
                if (i == 0) sumPath.moveTo(frac * w, py) else sumPath.lineTo(frac * w, py)
              }
              drawPath(sumPath, primaryColor, style = Stroke(width = 4.2f, cap = StrokeCap.Round))
            }

            Text("HARMONIC SPECTRUM (H1–H8)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            val mutedBar = colors.borderSubtle
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .semantics { contentDescription = "Bar spectrum of harmonic amplitudes H1 through H8" },
            ) {
              val partials = uiState.analysis.partials
              val slotW = size.width / partials.size
              partials.forEachIndexed { idx, p ->
                val x = idx * slotW + slotW * 0.16f
                val bw = slotW * 0.68f
                if (!p.isAllowedByBoundary) {
                  drawRect(mutedBar, Offset(x, size.height - 6f), Size(bw, 6f))
                } else {
                  val bh = (p.effectiveWeight.coerceIn(0.0, 1.0) * (size.height - 10f)).toFloat()
                  drawRect(
                    color = if (p.harmonicNumber == 1) colors.success else accent,
                    topLeft = Offset(x, size.height - bh),
                    size = Size(bw, bh),
                  )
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
            label = "RMS AMP",
            value = String.format(Locale.US, "%.2f", uiState.analysis.rmsAmplitude),
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "THD",
            value = uiState.analysis.thdRatio?.let { String.format(Locale.US, "%.0f%%", it * 100) } ?: "—",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "CENTROID",
            value = String.format(Locale.US, "%.0f", uiState.analysis.spectralCentroidHz),
            unit = "Hz",
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              StandingBoundaryCondition.entries.forEach { bc ->
                LabPresetChip(
                  label = bc.shortLabel,
                  selected = uiState.params.boundary == bc,
                  accentColor = accent,
                  onClick = { controller.setBoundary(bc) },
                  testTag = "w39_bc_${bc.name.lowercase()}",
                )
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              HarmonicsPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = uiState.params.weights == preset.weights,
                  accentColor = colors.success,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w39_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Fundamental f₁ = ${String.format(Locale.US, "%.0f", uiState.params.fundamentalHz)} Hz",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.fundamentalHz.toFloat(),
              onValueChange = { controller.setFundamentalHz(it.toDouble()) },
              valueRange = 55f..440f,
            )

            uiState.analysis.partials.forEach { partial ->
              val label = when {
                !partial.isAllowedByBoundary -> "H${partial.harmonicNumber} (${String.format(Locale.US, "%.0f", partial.frequencyHz)} Hz) — forbidden by boundary"
                partial.overtoneIndex == 0 -> "H1 Fundamental (${String.format(Locale.US, "%.0f", partial.frequencyHz)} Hz): ${String.format(Locale.US, "%.2f", partial.effectiveWeight)}"
                else -> "H${partial.harmonicNumber} · Overtone #${partial.overtoneIndex} (${String.format(Locale.US, "%.0f", partial.frequencyHz)} Hz): ${String.format(Locale.US, "%.2f", partial.effectiveWeight)}"
              }
              Text(
                text = label,
                style = LabTokens.typography.microLabel,
                color = if (partial.isAllowedByBoundary) colors.textSecondary else colors.textMuted,
              )
              Slider(
                value = partial.requestedWeight.toFloat(),
                onValueChange = { controller.setHarmonicWeight(partial.harmonicNumber, it.toDouble()) },
                valueRange = 0f..1f,
                enabled = partial.isAllowedByBoundary,
              )
            }
          }
        }

        LabEquationCard(
          label = "Harmonics & Overtones (W58)",
          formula = "f_n = n f₁,   y(θ) = Σ c_n sin(nθ),   THD = √(Σ_{n≥2} c_n²) / c₁",
          explanation = "Harmonics are integer multiples of the fundamental f₁. Fixed–Free (closed–open) resonators suppress all even harmonics, so the 1st overtone is H3 (3f₁) instead of H2 (2f₁).",
          assumptions = "Ideal periodic harmonic series up to H8 · zero phase shifts.",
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
