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
fun DopplerEffectContent(
  controller: DopplerEffectController,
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
      .testTag("w50_doppler_effect_mode_content"),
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
                title = "Doppler Shift · ${uiState.params.motionMode.label}",
                subtitle = "f' = f₀ (c + v_o,r) / (c − v_s,r)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "${if (uiState.analysis.frequencyShiftHz >= 0) "+" else ""}${String.format(Locale.US, "%.0f", uiState.analysis.frequencyShiftHz)} Hz",
                kind = if (uiState.analysis.frequencyShiftHz >= 0) LabStatusKind.INFO else LabStatusKind.WARNING,
              )
            }

            val tick = controller.canvasTick.longValue
            val obsColor = colors.success
            val srcColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(185.dp)
                .semantics {
                  contentDescription = "Animated concentric wavefront rings compressed ahead of a moving acoustic source relative to an observer"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val cy = h * 0.5f
              val scale = w * 0.45f
              val (srcXNorm, rings) = controller.engine.wavefrontSnapshot()
              rings.forEachIndexed { idx, (cxNorm, rNorm) ->
                val alpha = (0.25f + 0.65f * ((idx + 1f) / rings.size)).coerceIn(0.2f, 0.9f)
                drawCircle(
                  color = accent.copy(alpha = alpha),
                  radius = (rNorm * scale).toFloat(),
                  center = Offset(w * 0.5f + (cxNorm * scale).toFloat(), cy),
                  style = Stroke(width = 2.6f),
                )
              }
              drawCircle(srcColor, radius = 9f, center = Offset(w * 0.5f + (srcXNorm * scale).toFloat(), cy))
              drawCircle(obsColor, radius = 9f, center = Offset(w * 0.86f, cy))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("● Source (f₀ = ${uiState.params.sourceFrequencyHz.toInt()} Hz)", style = LabTokens.typography.microLabel, color = srcColor)
              Text("● Observer (f' = ${String.format(Locale.US, "%.1f", uiState.analysis.observedFrequencyHz)} Hz)", style = LabTokens.typography.microLabel, color = obsColor)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "OBSERVED f'",
            value = String.format(Locale.US, "%.1f", uiState.analysis.observedFrequencyHz),
            unit = "Hz",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "RATIO f'/f₀",
            value = String.format(Locale.US, "%.3f", uiState.analysis.frequencyRatio),
            unit = "×",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "MACH M_s",
            value = String.format(Locale.US, "%.2f", uiState.analysis.sourceMach),
            unit = "v_s/c",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("RELATIVE MOTION GEOMETRY", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              DopplerMotionMode.entries.forEach { mode ->
                LabPresetChip(
                  label = mode.shortLabel,
                  selected = uiState.params.motionMode == mode,
                  accentColor = accent,
                  onClick = { controller.setMotionMode(mode) },
                  testTag = "w50_mode_${mode.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Source speed v_s = ${String.format(Locale.US, "%.0f", uiState.params.sourceSpeedMps)} m/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.sourceSpeedMps.toFloat(),
              onValueChange = { controller.setSourceSpeedMps(it.toDouble()) },
              valueRange = 0f..280f,
              modifier = Modifier.testTag("w50_vs_slider"),
            )

            Text(
              text = "Observer speed v_o = ${String.format(Locale.US, "%.0f", uiState.params.observerSpeedMps)} m/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.observerSpeedMps.toFloat(),
              onValueChange = { controller.setObserverSpeedMps(it.toDouble()) },
              valueRange = 0f..180f,
              modifier = Modifier.testTag("w50_vo_slider"),
            )

            if (uiState.params.motionMode == DopplerMotionMode.PASSING_ANGLE) {
              Text(
                text = "Line-of-sight angle θ = ${String.format(Locale.US, "%.0f", uiState.params.lineOfSightAngleDeg)}° (radial v_s cos θ)",
                style = LabTokens.typography.label,
                color = colors.textPrimary,
              )
              Slider(
                value = uiState.params.lineOfSightAngleDeg.toFloat(),
                onValueChange = { controller.setAngleDeg(it.toDouble()) },
                valueRange = 0f..180f,
                modifier = Modifier.testTag("w50_angle_slider"),
              )
            }
          }
        }

        LabEquationCard(
          label = "Classical Acoustic Doppler Effect (W71)",
          formula = "f' = f₀ · (c + v_o cos θ) / (c − v_s cos θ)",
          explanation = "Relative motion changes the rate at which wavefront crests reach the observer. At θ = 90° (purely transverse passage), the instantaneous radial Doppler shift vanishes.",
          assumptions = "Non-relativistic acoustics in still air (c = 343 m/s) · subsonic v_s < c.",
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
