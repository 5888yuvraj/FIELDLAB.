package com.example.ui.waves

import androidx.compose.foundation.Canvas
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
fun SolitonsContent(
  controller: SolitonsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val p = uiState.params
  val a = uiState.analysis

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
      .testTag("w68_solitons_mode_content"),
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
                title = "Elastic Two-Soliton Collision",
                subtitle = "Exact Hirota 2-soliton solution u(x, t)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (abs(p.timeSeconds) < 0.28) "Colliding" else "t = ${String.format(Locale.US, "%+.2f", p.timeSeconds)} s",
                kind = if (abs(p.timeSeconds) < 0.28) LabStatusKind.WARNING else LabStatusKind.READY,
              )
            }

            val tick = controller.canvasTick.longValue
            val gridColor = colors.borderSubtle
            val fillColor = accent.copy(alpha = 0.2f)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .semantics {
                  contentDescription = "Animated profile of two KdV solitons colliding elastically and emerging unchanged"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val baseline = size.height - 20.dp.toPx()
              drawLine(gridColor, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
              val samples = controller.engine.sampleTwoSoliton(p, xMin = -10.0, xMax = 10.0, count = 128)
              val maxScale = (maxOf(a.amplitude1, a.amplitude2) * 1.15).coerceAtLeast(3.0).toFloat()
              val pxPerUnit = (baseline - 14.dp.toPx()) / maxScale

              val strokePath = Path()
              val fillPath = Path()
              samples.forEachIndexed { idx, u ->
                val x = size.width * idx / (samples.size - 1)
                val y = baseline - u.toFloat().coerceAtLeast(0f) * pxPerUnit
                if (idx == 0) {
                  strokePath.moveTo(x, y)
                  fillPath.moveTo(x, baseline)
                  fillPath.lineTo(x, y)
                } else {
                  strokePath.lineTo(x, y)
                  fillPath.lineTo(x, y)
                }
              }
              fillPath.lineTo(size.width, baseline)
              fillPath.close()
              drawPath(fillPath, color = fillColor)
              drawPath(strokePath, color = accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
            }

            Text(
              "Taller solitons travel faster (c = 2A) and undergo a forward phase shift Δx₁ = +${String.format(Locale.US, "%.2f", a.phaseShift1)} while emerging intact.",
              style = LabTokens.typography.microLabel,
              color = colors.textMuted,
            )
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "AMP A₁ / A₂",
            value = "${String.format(Locale.US, "%.1f", a.amplitude1)}/${String.format(Locale.US, "%.1f", a.amplitude2)}",
            unit = "",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "SPEED c₁ / c₂",
            value = "${String.format(Locale.US, "%.1f", a.speed1)}/${String.format(Locale.US, "%.1f", a.speed2)}",
            unit = "",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "SHIFT Δx₁",
            value = String.format(Locale.US, "%+.2f", a.phaseShift1),
            unit = "",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("Time t = ${String.format(Locale.US, "%+.2f", p.timeSeconds)} s", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(
              value = p.timeSeconds.toFloat(),
              onValueChange = { controller.setTimeSeconds(it.toDouble()) },
              valueRange = -2.0f..2.0f,
              modifier = Modifier.testTag("w68_time_slider"),
            )

            Text("Fast soliton wavenumber k₁ = ${String.format(Locale.US, "%.2f", p.k1)}", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(
              value = p.k1.toFloat(),
              onValueChange = { controller.setK1(it.toDouble()) },
              valueRange = 0.6f..1.8f,
              modifier = Modifier.testTag("w68_k1_slider"),
            )

            Text("Slow soliton wavenumber k₂ = ${String.format(Locale.US, "%.2f", p.k2)}", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(
              value = p.k2.toFloat(),
              onValueChange = { controller.setK2(it.toDouble()) },
              valueRange = 0.4f..1.4f,
              modifier = Modifier.testTag("w68_k2_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Hirota 2-Soliton Solution (W91)",
          formula = "u(x,t) = 2 ∂²/∂x² ln(1 + e^{η₁} + e^{η₂} + A₁₂ e^{η₁+η₂})",
          explanation = "Solitary waves balance nonlinear steepening against dispersion. When a fast tall soliton overtakes a slow short one, both retain their original amplitudes and velocities with only a phase shift.",
          assumptions = "Integrable KdV normalization u_t + 6 u u_x + u_{xxx} = 0 · A₁₂ = ((k₁−k₂)/(k₁+k₂))².",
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
