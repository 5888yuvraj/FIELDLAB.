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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.DopplerMotionMode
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
fun MovingSourceDopplerContent(
  controller: MovingSourceDopplerController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val isApproaching = uiState.params.motionMode == DopplerMotionMode.APPROACHING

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
      .testTag("w51_moving_source_mode_content"),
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
                title = "Moving Source · v_o = 0",
                subtitle = "f' = f₀ · c / (c ∓ v_s)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (isApproaching) "Compressed λ" else "Stretched λ",
                kind = if (isApproaching) LabStatusKind.INFO else LabStatusKind.WARNING,
              )
            }

            val tick = controller.canvasTick.longValue
            val srcColor = colors.warning
            val obsColor = colors.success
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .semantics {
                  contentDescription = "Moving source emitting wavefront rings showing compressed wavelength ahead and stretched wavelength behind"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val cy = h * 0.5f
              val scale = w * 0.44f
              val (srcXNorm, rings) = controller.engine.wavefrontSnapshot()
              rings.forEachIndexed { idx, (cxNorm, rNorm) ->
                val alpha = (0.28f + 0.62f * ((idx + 1f) / rings.size)).coerceIn(0.2f, 0.9f)
                drawCircle(
                  color = accent.copy(alpha = alpha),
                  radius = (rNorm * scale).toFloat(),
                  center = Offset(w * 0.5f + (cxNorm * scale).toFloat(), cy),
                  style = Stroke(width = 2.8f),
                )
              }
              drawCircle(srcColor, radius = 9f, center = Offset(w * 0.5f + (srcXNorm * scale).toFloat(), cy))
              // Stationary observer placed ahead when approaching or behind when receding.
              val obsX = if (isApproaching) w * 0.88f else w * 0.12f
              drawCircle(obsColor, radius = 9f, center = Offset(obsX, cy))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("λ_front = ${String.format(Locale.US, "%.2f", uiState.analysis.frontWavelengthMeters)} m", style = LabTokens.typography.microLabel, color = accent)
              Text("λ₀ = ${String.format(Locale.US, "%.2f", uiState.analysis.emittedWavelengthMeters)} m", style = LabTokens.typography.microLabel, color = colors.textMuted)
              Text("λ_back = ${String.format(Locale.US, "%.2f", uiState.analysis.backWavelengthMeters)} m", style = LabTokens.typography.microLabel, color = colors.warning)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "APPROACH f₊",
            value = String.format(Locale.US, "%.1f", uiState.analysis.approachFrequencyHz),
            unit = "Hz",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "RECEDE f₋",
            value = String.format(Locale.US, "%.1f", uiState.analysis.recedeFrequencyHz),
            unit = "Hz",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "ASYMMETRY",
            value = "+${String.format(Locale.US, "%.1f", uiState.analysis.approachRecedeAsymmetryHz)}",
            unit = "Hz",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("DIRECTION & SPEED PRESETS", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              LabPresetChip(
                label = "Approach",
                selected = isApproaching,
                accentColor = accent,
                onClick = { controller.setApproach(true) },
                testTag = "w51_dir_approach",
              )
              LabPresetChip(
                label = "Recede",
                selected = !isApproaching,
                accentColor = colors.warning,
                onClick = { controller.setApproach(false) },
                testTag = "w51_dir_recede",
              )
              MovingSourcePreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = kotlin.math.abs(uiState.params.sourceSpeedMps - preset.speedMps) < 1.0,
                  accentColor = colors.success,
                  onClick = { controller.setSourceSpeedMps(preset.speedMps) },
                  testTag = "w51_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Source speed v_s = ${String.format(Locale.US, "%.0f", uiState.params.sourceSpeedMps)} m/s (M = ${String.format(Locale.US, "%.2f", uiState.analysis.sourceMach)})",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.sourceSpeedMps.toFloat(),
              onValueChange = { controller.setSourceSpeedMps(it.toDouble()) },
              valueRange = 0f..310f,
              modifier = Modifier.testTag("w51_vs_slider"),
            )

            Text(
              text = "Source frequency f₀ = ${String.format(Locale.US, "%.0f", uiState.params.sourceFrequencyHz)} Hz",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.sourceFrequencyHz.toFloat(),
              onValueChange = { controller.setSourceFrequencyHz(it.toDouble()) },
              valueRange = 200f..1000f,
              modifier = Modifier.testTag("w51_f0_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Moving Source Wavelength Shift (W72)",
          formula = "λ_front = (c − v_s)/f₀,   λ_back = (c + v_s)/f₀,   f' = f₀ · c/(c ∓ v_s)",
          explanation = "A moving source physically compresses wavefronts in front and stretches them behind. Because v_s appears in the denominator, the upward pitch jump on approach is always strictly larger than the downward drop when receding at the same speed.",
          assumptions = "Stationary observer (v_o = 0) · still medium (c = 343 m/s) · subsonic v_s < c.",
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
