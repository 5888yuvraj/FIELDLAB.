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
import com.example.physics.waves.RelativeDopplerCase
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
fun BothMovingDopplerContent(
  controller: BothMovingDopplerController,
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
      .testTag("w53_both_moving_mode_content"),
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
                title = "Source & Observer Both Moving",
                subtitle = uiState.params.motionCase.label,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (uiState.analysis.frameAsymmetryHz > 0.05) "Medium-dependent" else "Equal speeds",
                kind = if (uiState.analysis.frameAsymmetryHz > 0.05) LabStatusKind.WARNING else LabStatusKind.INFO,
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
                  contentDescription = "Both source and observer moving along a line with expanding acoustic wavefront rings"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val cy = h * 0.5f
              val scale = w * 0.44f
              val (srcNorm, obsNorm, rings) = controller.engine.snapshot()
              rings.forEachIndexed { idx, (cxNorm, rNorm) ->
                val alpha = (0.25f + 0.65f * ((idx + 1f) / rings.size)).coerceIn(0.2f, 0.9f)
                drawCircle(
                  color = accent.copy(alpha = alpha),
                  radius = (rNorm * scale).toFloat(),
                  center = Offset(w * 0.5f + (cxNorm * scale).toFloat(), cy),
                  style = Stroke(width = 2.6f),
                )
              }
              drawCircle(srcColor, radius = 9.5f, center = Offset(w * 0.5f + (srcNorm * scale).toFloat(), cy))
              drawCircle(obsColor, radius = 9.5f, center = Offset(w * 0.5f + (obsNorm * scale).toFloat(), cy))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("Source = ${String.format(Locale.US, "%+.0f", uiState.analysis.signedSourceMps)} m/s", style = LabTokens.typography.microLabel, color = colors.warning)
              Text("Observer = ${String.format(Locale.US, "%+.0f", uiState.analysis.signedObserverMps)} m/s", style = LabTokens.typography.microLabel, color = colors.success)
              Text("λ_dir = ${String.format(Locale.US, "%.2f", uiState.analysis.wavelengthInDirectionMeters)} m", style = LabTokens.typography.microLabel, color = accent)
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
            label = "IF SWAPPED",
            value = String.format(Locale.US, "%.1f", uiState.analysis.swappedSpeedFrequencyHz),
            unit = "Hz",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "Δ FRAME",
            value = String.format(Locale.US, "%.1f", uiState.analysis.frameAsymmetryHz),
            unit = "Hz",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("RELATIVE MOTION CASE", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              RelativeDopplerCase.entries.forEach { motionCase ->
                LabPresetChip(
                  label = motionCase.shortLabel,
                  selected = uiState.params.motionCase == motionCase,
                  accentColor = accent,
                  onClick = { controller.setMotionCase(motionCase) },
                  testTag = "w53_case_${motionCase.name.lowercase()}",
                )
              }
              LabPresetChip(
                label = "Swap v_s ↔ v_o",
                selected = false,
                accentColor = colors.warning,
                onClick = { controller.swapSpeeds() },
                testTag = "w53_swap_speeds",
              )
            }

            Text(
              text = "Source speed v_s = ${String.format(Locale.US, "%.0f", uiState.params.sourceSpeedMps)} m/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.sourceSpeedMps.toFloat(),
              onValueChange = { controller.setSourceSpeedMps(it.toDouble()) },
              valueRange = 0f..260f,
              modifier = Modifier.testTag("w53_vs_slider"),
            )

            Text(
              text = "Observer speed v_o = ${String.format(Locale.US, "%.0f", uiState.params.observerSpeedMps)} m/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.observerSpeedMps.toFloat(),
              onValueChange = { controller.setObserverSpeedMps(it.toDouble()) },
              valueRange = 0f..220f,
              modifier = Modifier.testTag("w53_vo_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Two-Body Medium-Dependent Doppler (W74)",
          formula = "f' = f₀ · (c ± v_o) / (c ∓ v_s)",
          explanation = "Sound propagates through air, a physical rest frame. Unlike light in vacuum, only knowing the relative closing speed (v_s + v_o) is NOT enough: swapping source and observer speeds yields a different observed pitch (Δ Frame > 0).",
          assumptions = "Still medium (c = 343 m/s) · collinear motion · subsonic source v_s < c.",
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
