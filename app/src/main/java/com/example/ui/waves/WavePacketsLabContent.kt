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
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlinx.coroutines.isActive

@Composable
fun WavePacketsContent(
  controller: WavePacketsController,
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
      .testTag("w40_wave_packets_mode_content"),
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
              title = "Gaussian Wave Packet ψ(x, t)",
              subtitle = "t = ${String.format(Locale.US, "%.2f", uiState.timeSeconds)} s · spread ×${String.format(Locale.US, "%.2f", uiState.metrics.spreadRatio)}",
            )

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val envColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .semantics { contentDescription = "Localized Gaussian wave packet with dashed envelope and carrier wave" },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val midY = h / 2f
              val scaleY = h * 0.40f
              val xMin = -5.0
              val xMax = 11.0
              val steps = 200

              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 2f)

              val upperEnv = Path()
              val lowerEnv = Path()
              val wave = Path()
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val xM = xMin + frac * (xMax - xMin)
                val px = frac * w
                val env = controller.engine.envelopeAt(xM).toFloat() * scaleY
                val y = controller.engine.displacementAt(xM).toFloat() * scaleY
                if (i == 0) {
                  upperEnv.moveTo(px, midY - env)
                  lowerEnv.moveTo(px, midY + env)
                  wave.moveTo(px, midY - y)
                } else {
                  upperEnv.lineTo(px, midY - env)
                  lowerEnv.lineTo(px, midY + env)
                  wave.lineTo(px, midY - y)
                }
              }
              val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
              drawPath(upperEnv, envColor, style = Stroke(width = 2.5f, pathEffect = dash))
              drawPath(lowerEnv, envColor, style = Stroke(width = 2.5f, pathEffect = dash))
              drawPath(wave, accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
            }

            // k-space spectrum
            Text("WAVENUMBER SPECTRUM |Ψ(k)|", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .semantics { contentDescription = "Gaussian wavenumber spectrum centered at k0 showing inverse width tradeoff" },
            ) {
              val kMin = 0.0
              val kMax = 14.0
              val steps = 120
              val spec = Path()
              drawLine(dividerColor, Offset(0f, size.height - 4f), Offset(size.width, size.height - 4f), strokeWidth = 2f)
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val k = kMin + frac * (kMax - kMin)
                val amp = controller.engine.spectralAmplitudeAt(k).toFloat()
                val py = (size.height - 4f) - amp * (size.height - 14f)
                if (i == 0) spec.moveTo(frac * size.width, py) else spec.lineTo(frac * size.width, py)
              }
              drawPath(spec, envColor, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "σ_x(t)",
            value = String.format(Locale.US, "%.2f", uiState.metrics.currentSigmaXMeters),
            unit = "m",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "σ_k",
            value = String.format(Locale.US, "%.2f", uiState.metrics.sigmaKRadPerM),
            unit = "rad/m",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "σ_x · σ_k",
            value = String.format(Locale.US, "%.2f", uiState.metrics.currentUncertaintyProduct),
            unit = "≥ 0.50",
            accentColor = colors.success,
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
              WavePacketsPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = uiState.params == preset.params,
                  accentColor = accent,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w40_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Spectral width σ_k = ${String.format(Locale.US, "%.2f", uiState.params.spectralWidthK)} rad/m (initial σ_x0 = ${String.format(Locale.US, "%.2f", uiState.metrics.initialSigmaXMeters)} m)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.spectralWidthK.toFloat(),
              onValueChange = { controller.setSpectralWidthK(it.toDouble()) },
              valueRange = 0.25f..1.80f,
              modifier = Modifier.testTag("w40_sigmak_slider"),
            )

            Text(
              text = "Carrier wavenumber k₀ = ${String.format(Locale.US, "%.1f", uiState.params.carrierKRadPerM)} rad/m",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.carrierKRadPerM.toFloat(),
              onValueChange = { controller.setCarrierK(it.toDouble()) },
              valueRange = 2f..12f,
            )

            Text(
              text = "Dispersion β₂ = d²ω/dk² = ${String.format(Locale.US, "%.2f", uiState.params.gvdBeta2)} m²/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.gvdBeta2.toFloat(),
              onValueChange = { controller.setGvdBeta2(it.toDouble()) },
              valueRange = -0.60f..0.60f,
            )
          }
        }

        LabEquationCard(
          label = "Wave Packets & Bandwidth (W59)",
          formula = "σ_x(0) · σ_k = ½,   σ_x(t) = σ_x0 √(1 + (β₂ t / 2σ_x0²)²)",
          explanation = "Localizing a pulse in space requires a broad range of wavenumbers Δk. Non-zero group-velocity dispersion β₂ causes different k-components to travel at different speeds, chirping and broadening the packet over time.",
          assumptions = "Exact Gaussian envelope · RMS width convention (FWHM = 2.355 σ).",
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
