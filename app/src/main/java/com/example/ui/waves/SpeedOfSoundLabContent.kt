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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.SoundMediumPreset
import com.example.physics.waves.SpeedOfSoundParameters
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
fun SpeedOfSoundContent(
  controller: SpeedOfSoundController,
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
      .testTag("w44_speed_of_sound_mode_content"),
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
                title = "${uiState.params.medium.label} (${uiState.params.medium.state.label})",
                subtitle = uiState.analysis.formulaText,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "${String.format(Locale.US, "%.2f", uiState.analysis.ratioVsAir20C)}× Air",
                kind = LabStatusKind.INFO,
              )
            }

            // Animated acoustic pulse race vs Dry Air 20 °C reference
            Text("PULSE TRANSIT RACE OVER d = ${String.format(Locale.US, "%.0f", uiState.params.distanceMeters)} m", style = LabTokens.typography.microLabel, color = colors.textMuted)
            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val refColor = colors.textMuted
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .semantics {
                  contentDescription = "Animated acoustic pulse wavefront race comparing the selected medium against dry air at 20 degrees Celsius"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val activeY = h * 0.32f
              val refY = h * 0.72f
              val activeFrac = controller.engine.raceFraction(uiState.analysis.speedMps).toFloat()
              val refFrac = controller.engine.raceFraction(SpeedOfSoundParameters.STANDARD_AIR_20C_MPS).toFloat()

              drawLine(dividerColor, Offset(0f, activeY), Offset(w, activeY), strokeWidth = 3f, cap = StrokeCap.Round)
              drawLine(accent, Offset(0f, activeY), Offset(w * activeFrac, activeY), strokeWidth = 6f, cap = StrokeCap.Round)
              drawCircle(accent, radius = 9f, center = Offset(w * activeFrac, activeY))

              drawLine(dividerColor, Offset(0f, refY), Offset(w, refY), strokeWidth = 3f, cap = StrokeCap.Round)
              drawLine(refColor, Offset(0f, refY), Offset(w * refFrac, refY), strokeWidth = 5f, cap = StrokeCap.Round)
              drawCircle(refColor, radius = 8f, center = Offset(w * refFrac, refY))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("● ${uiState.params.medium.shortLabel}", style = LabTokens.typography.microLabel, color = accent)
              Text("● Dry Air 20 °C (343 m/s)", style = LabTokens.typography.microLabel, color = refColor)
            }

            // Cross-medium comparison bar chart
            Text("CROSS-MEDIUM COMPARISON (m/s)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            val allSpeeds = SoundMediumPreset.entries.map { it to controller.engine.speedForMedium(it, uiState.params.temperatureC) }
            val maxSpeed = (allSpeeds.maxOfOrNull { it.second } ?: 6500.0).coerceAtLeast(1000.0)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .semantics { contentDescription = "Horizontal bar chart comparing speed of sound across gases, liquids, and solids" },
            ) {
              val barCount = allSpeeds.size
              val slotH = size.height / barCount
              val barH = slotH * 0.56f
              allSpeeds.forEachIndexed { idx, (preset, spd) ->
                val y = idx * slotH + (slotH - barH) / 2f
                val frac = (spd / maxSpeed).toFloat().coerceIn(0.02f, 1f)
                val barColor = if (preset == uiState.params.medium) accent else dividerColor
                drawRect(barColor, topLeft = Offset(0f, y), size = Size(size.width * frac, barH))
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "SPEED c",
            value = String.format(Locale.US, "%.0f", uiState.analysis.speedMps),
            unit = "m/s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "TRANSIT t",
            value = String.format(Locale.US, "%.3f", uiState.analysis.transitTimeSeconds),
            unit = "s",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "WAVELENGTH λ",
            value = String.format(Locale.US, "%.2f", uiState.analysis.wavelengthMeters),
            unit = "m",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("MEDIUM PRESET", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              SoundMediumPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.shortLabel,
                  selected = uiState.params.medium == preset,
                  accentColor = accent,
                  onClick = { controller.setMedium(preset) },
                  testTag = "w44_medium_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Temperature T = ${String.format(Locale.US, "%.0f", uiState.params.temperatureC)} °C (${String.format(Locale.US, "%.1f", uiState.analysis.temperatureKelvin)} K)" +
                (uiState.analysis.linearAirApproxMps?.let { " · approx ${String.format(Locale.US, "%.1f", it)} m/s" } ?: ""),
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.temperatureC.toFloat(),
              onValueChange = { controller.setTemperatureC(it.toDouble()) },
              valueRange = -40f..80f,
              modifier = Modifier.testTag("w44_temp_slider"),
            )

            Text(
              text = "Frequency f = ${String.format(Locale.US, "%.0f", uiState.params.frequencyHz)} Hz" +
                (uiState.analysis.shearSpeedMps?.let { " · Shear c_S = ${String.format(Locale.US, "%.0f", it)} m/s" } ?: ""),
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.frequencyHz.toFloat(),
              onValueChange = { controller.setFrequencyHz(it.toDouble()) },
              valueRange = 100f..2000f,
              modifier = Modifier.testTag("w44_freq_slider"),
            )

            Text(
              text = "Distance d = ${String.format(Locale.US, "%.0f", uiState.params.distanceMeters)} m · ρ = ${String.format(Locale.US, "%.2f", uiState.analysis.densityKgPerM3)} kg/m³",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.distanceMeters.toFloat(),
              onValueChange = { controller.setDistanceMeters(it.toDouble()) },
              valueRange = 100f..2000f,
              modifier = Modifier.testTag("w44_dist_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Speed of Sound (W64)",
          formula = "Gas: √(γRT/M)   ·   Liquid: √(B/ρ)   ·   Solid: √((B + 4G/3)/ρ)",
          explanation = "Stiffer media transmit compressional waves faster while higher inertia (density or molar mass) slows them down. In dry air near 20 °C, c ≈ 331.3 + 0.606·T_C m/s.",
          assumptions = "Ideal gas at 1 atm · linear water thermal slope near 20 °C · isotropic bulk solids.",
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
