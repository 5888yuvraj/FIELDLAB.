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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.EchoEnvironmentPreset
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

@Composable
fun EchoesContent(
  controller: EchoesController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w55_echoes_mode_content"),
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
                title = "Pulse-Echo Reflection Train",
                subtitle = "t = 2d / c",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.isDistinctEcho) "Distinct Echo" else "Merged w/ Direct",
                kind = if (a.isDistinctEcho) LabStatusKind.READY else LabStatusKind.WARNING,
              )
            }

            val persistColor = colors.warning
            val directColor = colors.success
            val axisColor = colors.divider
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(165.dp)
                .semantics {
                  contentDescription = "Impulse response timeline showing direct sound at t=0, auditory persistence threshold at 0.1 s, and decaying echo spikes"
                },
            ) {
              val w = size.width
              val h = size.height
              val baseY = h - 18f
              val topPad = 16f
              val maxT = (a.bounces.last().arrivalSeconds * 1.08).coerceAtLeast(0.45)

              drawLine(axisColor, Offset(12f, baseY), Offset(w - 12f, baseY), strokeWidth = 2f)

              // 0.1 s persistence threshold line
              val threshX = 24f + ((uiState.params.persistenceSeconds / maxT).toFloat() * (w - 48f)).coerceIn(0f, w - 48f)
              drawLine(
                color = persistColor,
                start = Offset(threshX, topPad),
                end = Offset(threshX, baseY),
                strokeWidth = 2.4f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
              )

              // Direct pulse at t = 0
              drawLine(directColor, Offset(24f, baseY), Offset(24f, topPad), strokeWidth = 6f)

              // Echo bounces
              a.bounces.forEach { bounce ->
                val bx = 24f + ((bounce.arrivalSeconds / maxT).toFloat() * (w - 48f)).coerceIn(0f, w - 48f)
                val bh = (baseY - topPad) * bounce.relativeAmplitude.toFloat()
                drawLine(accent, Offset(bx, baseY), Offset(bx, baseY - bh), strokeWidth = 5f)
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("Direct t=0", style = LabTokens.typography.microLabel, color = colors.success)
              Text("Persistence = 0.10 s", style = LabTokens.typography.microLabel, color = colors.warning)
              Text("Echo 1..5", style = LabTokens.typography.microLabel, color = accent)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "ECHO DELAY",
            value = String.format(Locale.US, "%.3f", a.roundTripSeconds),
            unit = "s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "MIN DIST d_min",
            value = String.format(Locale.US, "%.1f", a.minimumDistinctDistanceMeters),
            unit = "m",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "SPEED c",
            value = String.format(Locale.US, "%.0f", a.soundSpeedMps),
            unit = "m/s",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("ENVIRONMENT PRESETS", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              EchoEnvironmentPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = abs(uiState.params.reflectorDistanceMeters - preset.distanceMeters) < 0.5 &&
                    uiState.params.isUnderwaterSonar == (preset == EchoEnvironmentPreset.SONAR),
                  accentColor = accent,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w55_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Reflector distance d = ${String.format(Locale.US, "%.0f", uiState.params.reflectorDistanceMeters)} m",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.reflectorDistanceMeters.toFloat(),
              onValueChange = { controller.setDistanceMeters(it.toDouble()) },
              valueRange = 2f..320f,
              modifier = Modifier.testTag("w55_distance_slider"),
            )

            Text(
              text = "Reflection coefficient r = ${String.format(Locale.US, "%.2f", uiState.params.reflectionCoefficient)}",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.reflectionCoefficient.toFloat(),
              onValueChange = { controller.setReflectionCoeff(it.toDouble()) },
              valueRange = 0.15f..0.95f,
              modifier = Modifier.testTag("w55_reflection_slider"),
            )

            Text(
              text = "Temperature T = ${String.format(Locale.US, "%.0f", uiState.params.airTemperatureCelsius)} °C",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.airTemperatureCelsius.toFloat(),
              onValueChange = { controller.setTemperatureCelsius(it.toDouble()) },
              valueRange = -20f..45f,
              modifier = Modifier.testTag("w55_temp_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Echo Delay & Minimum Distance (W76)",
          formula = "t = 2d / c,   d_min = c · τ_p / 2 ≈ 17.2 m (air, 20 °C)",
          explanation = "Sound travels to the reflector and back (total path 2d). Because human hearing persists for ~0.10 s, reflections arriving sooner fuse into the direct sound; farther walls produce a separate audible echo.",
          assumptions = "Normal incidence · uniform temperature c(T) = 331.3 + 0.606T (air) or seawater sonar speed.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
