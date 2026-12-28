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
import com.example.physics.waves.NodesAntinodesParameters
import com.example.physics.waves.StandingBoundaryCondition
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
fun NodesAntinodesContent(
  controller: NodesAntinodesController,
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
      .testTag("w37_nodes_antinodes_mode_content"),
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
        // Visualization canvas
        LabSurface(
          tone = LabSurfaceTone.BASE,
          contentPadding = PaddingValues(spacing.sm),
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              LabSectionHeader(
                title = "Standing Wave Profile",
                subtitle = "${uiState.params.boundary.label} · n = ${uiState.analysis.harmonicNumber}",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = when {
                  uiState.probe.isAtNode -> "NODE"
                  uiState.probe.isAtAntinode -> "ANTINODE"
                  else -> "φ = ${uiState.probe.lobePhaseDeg.toInt()}°"
                },
                kind = when {
                  uiState.probe.isAtNode -> LabStatusKind.ERROR
                  uiState.probe.isAtAntinode -> LabStatusKind.READY
                  else -> LabStatusKind.INFO
                },
              )
            }

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val envColor = colors.textMuted
            val nodeColor = colors.error
            val antiColor = colors.success
            val probeColor = colors.warning
            val canvasCd = "Standing wave showing ${uiState.analysis.nodePositionsMeters.size} nodes and ${uiState.analysis.antinodePositionsMeters.size} antinodes"

            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .semantics { contentDescription = canvasCd },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val midY = h / 2f
              val scaleY = h * 0.39f
              val lengthM = uiState.params.lengthMeters
              val ampMax = uiState.params.amplitudeMeters.coerceAtLeast(0.1)

              // Equilibrium line
              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 2f)

              // Dashed ±envelope
              val upperEnv = Path()
              val lowerEnv = Path()
              val steps = 120
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val x = frac * w
                val env = (controller.engine.envelopeAt(frac * lengthM) / ampMax).toFloat() * scaleY
                if (i == 0) {
                  upperEnv.moveTo(x, midY - env)
                  lowerEnv.moveTo(x, midY + env)
                } else {
                  upperEnv.lineTo(x, midY - env)
                  lowerEnv.lineTo(x, midY + env)
                }
              }
              val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
              drawPath(upperEnv, envColor, style = Stroke(width = 2f, pathEffect = dash))
              drawPath(lowerEnv, envColor, style = Stroke(width = 2f, pathEffect = dash))

              // Active displacement wave
              val wavePath = Path()
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val x = frac * w
                val yNorm = (controller.engine.displacementAt(frac * lengthM) / ampMax).toFloat()
                val py = midY - yNorm * scaleY
                if (i == 0) wavePath.moveTo(x, py) else wavePath.lineTo(x, py)
              }
              drawPath(wavePath, accent, style = Stroke(width = 4.5f, cap = StrokeCap.Round))

              // Node markers (zero crossings)
              uiState.analysis.nodePositionsMeters.forEach { nx ->
                val px = ((nx / lengthM) * w).toFloat()
                drawCircle(color = nodeColor, radius = 8f, center = Offset(px, midY))
              }
              // Antinode markers (peaks of envelope)
              uiState.analysis.antinodePositionsMeters.forEach { ax ->
                val px = ((ax / lengthM) * w).toFloat()
                drawCircle(color = antiColor, radius = 6f, center = Offset(px, midY - scaleY))
                drawCircle(color = antiColor, radius = 6f, center = Offset(px, midY + scaleY))
              }

              // Probe vertical line and live bead
              val probeX = (uiState.params.probeFraction * w).toFloat()
              val probeYNorm = (controller.engine.displacementAt(uiState.params.probeFraction * lengthM) / ampMax).toFloat()
              drawLine(
                color = probeColor.copy(alpha = 0.7f),
                start = Offset(probeX, 8f),
                end = Offset(probeX, h - 8f),
                strokeWidth = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
              )
              drawCircle(color = probeColor, radius = 10f, center = Offset(probeX, midY - probeYNorm * scaleY))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("● Nodes (${uiState.analysis.nodePositionsMeters.size})", style = LabTokens.typography.microLabel, color = nodeColor)
              Text("● Antinodes (${uiState.analysis.antinodePositionsMeters.size})", style = LabTokens.typography.microLabel, color = antiColor)
              Text("● Probe", style = LabTokens.typography.microLabel, color = probeColor)
            }
          }
        }

        // Live metrics
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "NODE–NODE",
            value = String.format(Locale.US, "%.2f", uiState.analysis.nodeToNodeSpacingMeters),
            unit = "m (λ/2)",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "NODE–ANTI",
            value = String.format(Locale.US, "%.2f", uiState.analysis.nodeToAntinodeSpacingMeters),
            unit = "m (λ/4)",
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "PROBE |A|",
            value = String.format(Locale.US, "%.2f", uiState.probe.envelopeAmplitudeMeters),
            unit = "m",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        // Controls
        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("BOUNDARY CONDITION", style = LabTokens.typography.microLabel, color = colors.textMuted)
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
                  testTag = "w37_bc_${bc.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Mode order m = ${uiState.params.orderIndex} (harmonic n = ${uiState.analysis.harmonicNumber}, f = ${String.format(Locale.US, "%.2f", uiState.analysis.frequencyHz)} Hz)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.orderIndex.toFloat(),
              onValueChange = { controller.setOrderIndex(it.toInt().coerceIn(1, NodesAntinodesParameters.MAX_ORDER_INDEX)) },
              valueRange = 1f..NodesAntinodesParameters.MAX_ORDER_INDEX.toFloat(),
              steps = NodesAntinodesParameters.MAX_ORDER_INDEX - 2,
              modifier = Modifier.testTag("w37_order_slider"),
            )

            Text(
              text = "Probe x = ${String.format(Locale.US, "%.2f", uiState.probe.xMeters)} m · v_y = ${String.format(Locale.US, "%.2f", uiState.probe.velocityMps)} m/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.probeFraction.toFloat(),
              onValueChange = { controller.setProbeFraction(it.toDouble()) },
              valueRange = 0f..1f,
              modifier = Modifier.testTag("w37_probe_slider"),
            )

            Text(
              text = "Wave speed v = ${String.format(Locale.US, "%.1f", uiState.params.waveSpeedMps)} m/s",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.waveSpeedMps.toFloat(),
              onValueChange = { controller.setWaveSpeed(it.toDouble()) },
              valueRange = 1f..10f,
            )
          }
        }

        LabEquationCard(
          label = "Nodes & Antinodes (W56)",
          formula = "Δx_NN = λ/2,   Δx_NA = λ/4,   y(x,t) = A φ_n(x) cos(ωt)",
          explanation = "Nodes stay permanently at zero displacement; antinodes oscillate between ±A. Adjacent lobes separated by a node oscillate exactly 180° out of phase.",
          assumptions = "1D ideal uniform medium · Fixed–Free allows odd harmonics n = 2m−1 only.",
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
