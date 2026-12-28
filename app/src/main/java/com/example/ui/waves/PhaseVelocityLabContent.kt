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
import com.example.physics.waves.PhaseVelocityMedium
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
fun PhaseVelocityContent(
  controller: PhaseVelocityController,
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
      .testTag("w42_phase_velocity_mode_content"),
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
                subtitle = uiState.params.medium.description,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (uiState.analysis.isSuperluminalPhase) "v_p > c_ref" else "v_p ≤ c_ref",
                kind = if (uiState.analysis.isSuperluminalPhase) LabStatusKind.WARNING else LabStatusKind.INFO,
              )
            }

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val refColor = colors.textMuted
            val probeColor = colors.warning
            val windowWidth = 12.0
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .semantics {
                  contentDescription = "Dual-lane constant-phase crest tracker comparing reference wave speed against active medium phase velocity"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val refMidY = h * 0.28f
              val activeMidY = h * 0.72f
              val ampY = h * 0.16f
              val steps = 180
              val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

              // Axis baselines
              drawLine(dividerColor, Offset(0f, refMidY), Offset(w, refMidY), strokeWidth = 1.5f)
              drawLine(dividerColor, Offset(0f, activeMidY), Offset(w, activeMidY), strokeWidth = 1.5f)

              val refPath = Path()
              val activePath = Path()
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val xM = frac * windowWidth
                val px = frac * w
                val yr = controller.engine.referenceWaveAt(xM).toFloat() * ampY
                val ya = controller.engine.waveAt(xM).toFloat() * ampY
                if (i == 0) {
                  refPath.moveTo(px, refMidY - yr)
                  activePath.moveTo(px, activeMidY - ya)
                } else {
                  refPath.lineTo(px, refMidY - yr)
                  activePath.lineTo(px, activeMidY - ya)
                }
              }
              drawPath(refPath, refColor, style = Stroke(width = 2.5f, pathEffect = dash))
              drawPath(activePath, accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

              // Constant-phase crest markers
              val refCrestX = controller.engine.wrappedCrestX(uiState.params.referenceSpeedMps, windowWidth)
              val activeCrestX = controller.engine.wrappedCrestX(uiState.analysis.phaseVelocityMps, windowWidth)
              drawCircle(refColor, radius = 8f, center = Offset(((refCrestX / windowWidth) * w).toFloat(), refMidY - ampY))
              drawCircle(accent, radius = 9f, center = Offset(((activeCrestX / windowWidth) * w).toFloat(), activeMidY - ampY))

              // Probe separation Δx vertical lines
              val x1 = 1.0
              val x2 = (x1 + uiState.params.probeDeltaXMeters).coerceAtMost(windowWidth - 0.5)
              val px1 = ((x1 / windowWidth) * w).toFloat()
              val px2 = ((x2 / windowWidth) * w).toFloat()
              drawLine(probeColor.copy(alpha = 0.7f), Offset(px1, activeMidY - ampY - 12f), Offset(px1, activeMidY + ampY + 12f), strokeWidth = 2f, pathEffect = dash)
              drawLine(probeColor.copy(alpha = 0.7f), Offset(px2, activeMidY - ampY - 12f), Offset(px2, activeMidY + ampY + 12f), strokeWidth = 2f, pathEffect = dash)
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("--- Reference crest (c_ref)", style = LabTokens.typography.microLabel, color = refColor)
              Text("● Active crest (v_p)", style = LabTokens.typography.microLabel, color = accent)
              Text("¦ Δx probes", style = LabTokens.typography.microLabel, color = probeColor)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "PHASE v_p",
            value = String.format(Locale.US, "%.2f", uiState.analysis.phaseVelocityMps),
            unit = "m/s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "WAVELENGTH λ",
            value = String.format(Locale.US, "%.2f", uiState.analysis.wavelengthMeters),
            unit = "m",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "DELAY Δt",
            value = String.format(Locale.US, "%.2f", uiState.analysis.phaseDelaySeconds),
            unit = "s",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "EFF. INDEX n",
            value = String.format(Locale.US, "%.3f", uiState.analysis.refractiveIndexEff),
            unit = "c/v_p",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "PHASE LAG Δφ",
            value = String.format(Locale.US, "%.0f", uiState.analysis.phaseDifferenceDeg),
            unit = "deg",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "GROUP v_g",
            value = String.format(Locale.US, "%.2f", uiState.analysis.groupVelocityMps),
            unit = "m/s",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("MEDIUM / REGIME", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              PhaseVelocityMedium.entries.forEach { medium ->
                LabPresetChip(
                  label = medium.shortLabel,
                  selected = uiState.params.medium == medium,
                  accentColor = accent,
                  onClick = { controller.setMedium(medium) },
                  testTag = "w42_medium_${medium.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Frequency f = ${String.format(Locale.US, "%.2f", uiState.params.frequencyHz)} Hz (T = ${String.format(Locale.US, "%.2f", uiState.analysis.periodSeconds)} s)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.frequencyHz.toFloat(),
              onValueChange = { controller.setFrequencyHz(it.toDouble()) },
              valueRange = 0.35f..1.80f,
              modifier = Modifier.testTag("w42_freq_slider"),
            )

            Text(
              text = "Probe separation Δx = ${String.format(Locale.US, "%.1f", uiState.params.probeDeltaXMeters)} m (k = ${String.format(Locale.US, "%.2f", uiState.analysis.wavenumberRadPerM)} rad/m)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.probeDeltaXMeters.toFloat(),
              onValueChange = { controller.setProbeDeltaX(it.toDouble()) },
              valueRange = 0.5f..10.0f,
              modifier = Modifier.testTag("w42_dx_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Phase Velocity (W61)",
          formula = "v_p = ω / k = λ / T = f λ,   Δt = Δx / v_p",
          explanation = "Setting the wave phase kx − ωt = constant gives the crest velocity dx/dt = ω/k. In a waveguide above cutoff, v_p exceeds c_ref without sending energy faster than c_ref because v_g = c_ref²/v_p < c_ref.",
          assumptions = "Single-frequency harmonic wave · normalized c_ref = 4.0 m/s for visual tracking.",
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
