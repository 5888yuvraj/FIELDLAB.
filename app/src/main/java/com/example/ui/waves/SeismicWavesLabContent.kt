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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.example.physics.waves.SeismicMediumPreset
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

@Composable
fun SeismicWavesContent(
  controller: SeismicWavesController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val p = uiState.params
  val a = uiState.analysis

  Box(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w97_seismic_mode_content"),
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
              title = "Synthetic Seismogram (P, S, Rayleigh)",
              subtitle = "${p.medium.label} · ν = ${String.format(Locale.US, "%.2f", a.poissonRatio)}",
              modifier = Modifier.weight(1f),
            )
            LabStatusBadge(
              label = "Δt = ${String.format(Locale.US, "%.1f", a.sMinusPDelaySeconds)} s",
              kind = LabStatusKind.READY,
            )
          }

          val axisColor = colors.borderSubtle
          val pColor = colors.info
          val sColor = colors.warning
          val rColor = colors.error
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(175.dp)
              .semantics {
                contentDescription = "Synthetic seismogram showing P-wave, S-wave, and Rayleigh surface wave arrivals over time"
              },
          ) {
            val midY = size.height / 2f
            drawLine(axisColor, Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())

            fun drawArrivalMarker(tSec: Double, col: androidx.compose.ui.graphics.Color) {
              val x = ((tSec / uiState.tEndSeconds).toFloat().coerceIn(0f, 1f)) * size.width
              drawLine(
                color = col.copy(alpha = 0.7f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
              )
            }
            drawArrivalMarker(a.pArrivalSeconds, pColor)
            drawArrivalMarker(a.sArrivalSeconds, sColor)
            drawArrivalMarker(a.rayleighArrivalSeconds, rColor)

            val path = Path()
            val n = uiState.seismogram.size
            uiState.seismogram.forEachIndexed { i, amp ->
              val x = size.width * i / (n - 1).coerceAtLeast(1)
              val y = midY - amp.toFloat() * (size.height * 0.40f)
              if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = accent, style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round))
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("P: ${String.format(Locale.US, "%.1f", a.pArrivalSeconds)} s", style = LabTokens.typography.microLabel, color = colors.info)
            Text("S: ${String.format(Locale.US, "%.1f", a.sArrivalSeconds)} s", style = LabTokens.typography.microLabel, color = colors.warning)
            Text("Rayleigh: ${String.format(Locale.US, "%.1f", a.rayleighArrivalSeconds)} s", style = LabTokens.typography.microLabel, color = colors.error)
          }
        }
      }

      LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("TRAVEL–TIME CURVES & EPICENTER DISTANCE", style = LabTokens.typography.microLabel, color = colors.textMuted)
          val axisColor = colors.borderSubtle
          val pColor = colors.info
          val sColor = colors.warning
          val rColor = colors.error
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(108.dp)
              .semantics {
                contentDescription = "Travel-time curves plotting P, S, and Rayleigh arrival times versus epicentral distance"
              },
          ) {
            val dMax = 800.0
            val tMax = dMax / a.rayleighSpeedKmPerS
            drawLine(axisColor, Offset(0f, size.height - 2f), Offset(size.width, size.height - 2f), 1.dp.toPx())
            listOf(a.pWaveSpeedKmPerS to pColor, a.sWaveSpeedKmPerS to sColor, a.rayleighSpeedKmPerS to rColor).forEach { (spd, col) ->
              val tEnd = dMax / spd
              val yEnd = size.height - ((tEnd / tMax).toFloat().coerceIn(0f, 1f)) * (size.height - 8f)
              drawLine(col, Offset(0f, size.height - 2f), Offset(size.width, yEnd), 2.dp.toPx())
            }
            val dx = ((p.distanceKm / dMax).toFloat().coerceIn(0f, 1f)) * size.width
            drawLine(accent.copy(alpha = 0.8f), Offset(dx, 0f), Offset(dx, size.height), 1.6.dp.toPx())
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        LabMetricTile(
          label = "v_P (COMP.)",
          value = String.format(Locale.US, "%.2f", a.pWaveSpeedKmPerS),
          unit = "km/s",
          accentColor = colors.info,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "v_S (SHEAR)",
          value = String.format(Locale.US, "%.2f", a.sWaveSpeedKmPerS),
          unit = "km/s",
          accentColor = colors.warning,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "v_R (RAYL.)",
          value = String.format(Locale.US, "%.2f", a.rayleighSpeedKmPerS),
          unit = "km/s",
          accentColor = colors.error,
          modifier = Modifier.weight(1f),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        LabMetricTile(
          label = "v_P / v_S",
          value = String.format(Locale.US, "%.2f", a.vpVsRatio),
          unit = "",
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "v_R / v_S",
          value = String.format(Locale.US, "%.3f", a.rayleighOverSRatio),
          unit = "",
          accentColor = colors.error,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "EST. DIST.",
          value = String.format(Locale.US, "%.0f", a.inferredDistanceKm),
          unit = "km",
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
      }

      LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("CRUST / MANTLE MEDIUM", style = LabTokens.typography.microLabel, color = colors.textMuted)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            SeismicMediumPreset.entries.forEach { preset ->
              LabPresetChip(
                label = preset.shortLabel,
                selected = p.medium == preset,
                accentColor = accent,
                onClick = { controller.setMedium(preset) },
                testTag = "w97_medium_${preset.name.lowercase()}",
              )
            }
          }

          Text("Epicentral distance d = ${String.format(Locale.US, "%.0f", p.distanceKm)} km", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = p.distanceKm.toFloat(), onValueChange = { controller.setDistanceKm(it.toDouble()) }, valueRange = 20f..800f, modifier = Modifier.testTag("w97_distance_slider"))

          Text("Focal depth z = ${String.format(Locale.US, "%.0f", p.focalDepthKm)} km (surface weight ${String.format(Locale.US, "%.0f", a.surfaceWaveWeight * 100.0)}%)", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = p.focalDepthKm.toFloat(), onValueChange = { controller.setFocalDepthKm(it.toDouble()) }, valueRange = 1f..180f, modifier = Modifier.testTag("w97_depth_slider"))
        }
      }

      LabEquationCard(
        label = "Elastic Body & Rayleigh Surface Waves (W97)",
        formula = "v_P = √((K+4μ/3)/ρ),  v_S = √(μ/ρ),  d = Δt / (v_S⁻¹ − v_P⁻¹)",
        explanation = "Compressional P-waves arrive first, followed by transverse S-waves and slower, higher-amplitude Rayleigh surface waves governed by the exact cubic secular equation. Shallow quakes strongly excite surface waves; deeper foci suppress them.",
        assumptions = "Isotropic homogeneous elastic half-space · exact numerical Rayleigh root.",
        accentColor = accent,
        collapsible = true,
        expanded = uiState.isEquationsExpanded,
        onToggleExpanded = { controller.toggleEquationsExpanded() },
      )
    }
  }
}
