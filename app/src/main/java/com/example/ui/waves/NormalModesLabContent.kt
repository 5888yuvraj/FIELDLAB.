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
import kotlinx.coroutines.isActive

@Composable
fun NormalModesContent(
  controller: NormalModesController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val modePalette = listOf(
    accent,
    colors.success,
    colors.warning,
    colors.error,
    colors.branches.accentFor(LabBranchId.QUANTUM),
  )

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
      .testTag("w38_normal_modes_mode_content"),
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
        // Superposition canvas
        LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            LabSectionHeader(
              title = "Normal-Mode Superposition",
              subtitle = "${uiState.params.boundary.label} · f₁ = ${String.format(Locale.US, "%.2f", uiState.summary.fundamentalFrequencyHz)} Hz",
            )

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val primaryColor = colors.textPrimary
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .semantics { contentDescription = "Normal mode superposition waveform across five quantized eigenmodes" },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val midY = h / 2f
              val scaleY = h * 0.34f
              val lengthM = uiState.params.lengthMeters
              val steps = 120

              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 2f)

              if (uiState.showComponents) {
                uiState.summary.modes.forEachIndexed { idx, mode ->
                  if (mode.amplitudeMeters > 0.005) {
                    val p = Path()
                    for (i in 0..steps) {
                      val frac = i.toFloat() / steps
                      val y = controller.engine.modeDisplacementAt(mode.orderIndex, frac * lengthM).toFloat()
                      val py = midY - y * scaleY
                      if (i == 0) p.moveTo(frac * w, py) else p.lineTo(frac * w, py)
                    }
                    drawPath(p, modePalette[idx].copy(alpha = 0.55f), style = Stroke(width = 2.5f))
                  }
                }
              }

              val totalPath = Path()
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val y = controller.engine.totalDisplacementAt(frac * lengthM).toFloat()
                val py = midY - y * scaleY
                if (i == 0) totalPath.moveTo(frac * w, py) else totalPath.lineTo(frac * w, py)
              }
              drawPath(totalPath, primaryColor, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
            }

            // Orthogonal energy bar chart
            Text("MODAL ENERGY DISTRIBUTION (E = Σ E_m)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .semantics { contentDescription = "Bar chart of energy fraction stored in each normal mode" },
            ) {
              val modes = uiState.summary.modes
              val slotW = size.width / modes.size
              val maxFrac = modes.maxOfOrNull { it.energyFraction }?.coerceAtLeast(0.05) ?: 1.0
              modes.forEachIndexed { idx, mode ->
                val barH = ((mode.energyFraction / maxFrac) * (size.height - 8f)).toFloat()
                drawRect(
                  color = modePalette[idx],
                  topLeft = Offset(idx * slotW + slotW * 0.18f, size.height - barH),
                  size = Size(slotW * 0.64f, barH),
                )
              }
            }
          }
        }

        // Live energy metrics
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "TOTAL E",
            value = String.format(Locale.US, "%.2f", uiState.summary.totalEnergyJoules),
            unit = "J",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "KINETIC",
            value = String.format(Locale.US, "%.2f", uiState.summary.totalKineticJoules),
            unit = "J",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "POTENTIAL",
            value = String.format(Locale.US, "%.2f", uiState.summary.totalPotentialJoules),
            unit = "J",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        // Controls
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
                  testTag = "w38_bc_${bc.name.lowercase()}",
                )
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              NormalModesPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = uiState.params.modalAmplitudesMeters == preset.amplitudes,
                  accentColor = colors.success,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w38_preset_${preset.name.lowercase()}",
                )
              }
              LabPresetChip(
                label = if (uiState.showComponents) "Hide Modes" else "Show Modes",
                selected = uiState.showComponents,
                accentColor = colors.warning,
                onClick = { controller.toggleShowComponents() },
              )
            }

            uiState.summary.modes.forEachIndexed { idx, mode ->
              Text(
                text = "m=${mode.orderIndex} (n=${mode.harmonicNumber}) · f=${String.format(Locale.US, "%.2f", mode.frequencyHz)} Hz · c=${String.format(Locale.US, "%.2f", mode.amplitudeMeters)} m · ${String.format(Locale.US, "%.0f", mode.energyFraction * 100)}%",
                style = LabTokens.typography.microLabel,
                color = modePalette[idx],
              )
              Slider(
                value = mode.amplitudeMeters.toFloat(),
                onValueChange = { controller.setModeAmplitude(mode.orderIndex, it.toDouble()) },
                valueRange = 0f..0.9f,
              )
            }
          }
        }

        LabEquationCard(
          label = "Normal Modes (W57)",
          formula = "y(x,t) = Σ c_m φ_m(x) cos(ω_m t),   E_m = ¼ μ L ω_m² c_m²",
          explanation = "Each normal mode oscillates independently at its own eigenfrequency ω_m. Because eigenfunctions are orthogonal over [0, L], total mechanical energy is the exact sum of individual mode energies.",
          assumptions = "Ideal lossless 1D medium · linear superposition · modes 1–5.",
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
