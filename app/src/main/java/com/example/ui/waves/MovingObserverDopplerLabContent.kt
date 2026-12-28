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
import kotlin.math.abs
import kotlinx.coroutines.isActive

@Composable
fun MovingObserverDopplerContent(
  controller: MovingObserverDopplerController,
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
      .testTag("w52_moving_observer_mode_content"),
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
                title = "Moving Observer · v_s = 0",
                subtitle = "f' = f₀ · (c ± v_o) / c",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "Uniform λ",
                kind = LabStatusKind.READY,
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
                  contentDescription = "Stationary source emitting concentric uniform-wavelength rings with a moving observer crossing them"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val cx = w * 0.24f
              val cy = h * 0.5f
              val maxR = w * 0.68f
              val phase = ((controller.engine.timeSeconds * 0.55) % 1.0).toFloat()
              val ringCount = 7
              for (i in 0 until ringCount) {
                val frac = ((i.toFloat() + phase) / ringCount)
                val r = frac * maxR
                val alpha = (0.75f * (1f - frac * 0.65f)).coerceIn(0.18f, 0.85f)
                drawCircle(
                  color = accent.copy(alpha = alpha),
                  radius = r,
                  center = Offset(cx, cy),
                  style = Stroke(width = 2.6f),
                )
              }
              drawCircle(srcColor, radius = 9f, center = Offset(cx, cy))
              // Observer travels straight toward or away from stationary source.
              val travelFrac = ((controller.engine.timeSeconds * (uiState.params.observerSpeedMps / 180.0).coerceIn(0.08, 0.7)) % 1.0).toFloat()
              val obsX = if (isApproaching) {
                w * 0.90f - travelFrac * w * 0.54f
              } else {
                w * 0.36f + travelFrac * w * 0.54f
              }
              drawCircle(obsColor, radius = 9.5f, center = Offset(obsX, cy))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("λ_front = ${String.format(Locale.US, "%.3f", uiState.analysis.frontWavelengthMeters)} m", style = LabTokens.typography.microLabel, color = accent)
              Text("= λ₀ = λ_back", style = LabTokens.typography.microLabel, color = colors.textMuted)
              Text("(no compression)", style = LabTokens.typography.microLabel, color = colors.success)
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
            value = String.format(Locale.US, "%.2f", uiState.analysis.approachRecedeAsymmetryHz),
            unit = "Hz",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("DIRECTION & OBSERVER SPEED", style = LabTokens.typography.microLabel, color = colors.textMuted)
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
                testTag = "w52_dir_approach",
              )
              LabPresetChip(
                label = "Recede",
                selected = !isApproaching,
                accentColor = colors.warning,
                onClick = { controller.setApproach(false) },
                testTag = "w52_dir_recede",
              )
              MovingObserverPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = abs(uiState.params.observerSpeedMps - preset.speedMps) < 1.0,
                  accentColor = colors.success,
                  onClick = { controller.setObserverSpeedMps(preset.speedMps) },
                  testTag = "w52_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Observer speed v_o = ${String.format(Locale.US, "%.0f", uiState.params.observerSpeedMps)} m/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.observerSpeedMps.toFloat(),
              onValueChange = { controller.setObserverSpeedMps(it.toDouble()) },
              valueRange = 0f..220f,
              modifier = Modifier.testTag("w52_vo_slider"),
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
              modifier = Modifier.testTag("w52_f0_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Moving Observer — Symmetric Shift (W73)",
          formula = "f' = f₀ · (c ± v_o) / c,   λ = λ₀ = c / f₀",
          explanation = "Unlike a moving source, a stationary source leaves every wavefront concentric and evenly spaced. The observer simply encounters crests faster when approaching (+v_o) or slower when receding (−v_o). Because v_o sits in the numerator, the frequency shift is strictly linear and symmetric (0.00 Hz asymmetry).",
          assumptions = "Stationary source (v_s = 0) · still medium (c = 343 m/s) · collinear motion.",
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
