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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.PeriodicCrystalPreset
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
fun PeriodicMediaContent(
  controller: PeriodicMediaController,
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
      .testTag("w99_periodic_media_mode_content"),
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
              title = "Bragg Reflectance & Band Gaps",
              subtitle = "Exact 1D Transfer-Matrix Method (N = ${p.cellCount} cells)",
              modifier = Modifier.weight(1f),
            )
            LabStatusBadge(
              label = if (a.probe.inBandGap) "Stopband" else "Passband",
              kind = if (a.probe.inBandGap) LabStatusKind.WARNING else LabStatusKind.READY,
            )
          }

          val gapFill = colors.error.copy(alpha = 0.16f)
          val gridColor = colors.borderSubtle
          val markerColor = colors.warning
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(175.dp)
              .semantics {
                contentDescription = "Reflectance spectrum versus normalized frequency showing shaded Bragg band-gap stopbands"
              },
          ) {
            val pts = a.spectrum
            if (pts.isEmpty()) return@Canvas
            val omMax = 1.0f
            // Shade stopbands where |0.5 Tr(M_cell)| > 1
            val segW = size.width / pts.size
            pts.forEachIndexed { idx, s ->
              if (s.inBandGap) {
                drawRect(
                  color = gapFill,
                  topLeft = Offset(idx * segW, 0f),
                  size = Size(segW + 0.8f, size.height),
                )
              }
            }
            drawLine(gridColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)))

            val rPath = Path()
            pts.forEachIndexed { idx, s ->
              val x = (s.omegaNorm.toFloat() / omMax).coerceIn(0f, 1f) * size.width
              val y = size.height * (1f - s.reflectance.toFloat().coerceIn(0f, 1f))
              if (idx == 0) rPath.moveTo(x, y) else rPath.lineTo(x, y)
            }
            drawPath(rPath, color = accent, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))

            val px = (p.normalizedFreqOmega.toFloat() / omMax).coerceIn(0f, 1f) * size.width
            drawLine(markerColor, Offset(px, 0f), Offset(px, size.height), 1.6.dp.toPx())
            val py = size.height * (1f - a.probe.reflectance.toFloat().coerceIn(0f, 1f))
            drawCircle(markerColor, radius = 5.dp.toPx(), center = Offset(px, py))
          }

          Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text("Curve: R(Ω)", style = LabTokens.typography.microLabel, color = accent)
            Text("Shaded: Band gap (|½Tr|>1)", style = LabTokens.typography.microLabel, color = colors.error)
            Text("Ω_B = ${String.format(Locale.US, "%.2f", a.braggQuarterWaveOmega)}", style = LabTokens.typography.microLabel, color = colors.warning)
          }
        }
      }

      LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("PERIODIC STACK GEOMETRY (${p.cellCount} UNIT CELLS)", style = LabTokens.typography.microLabel, color = colors.textMuted)
          val layer2Color = colors.borderSubtle
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(34.dp)
              .semantics {
                contentDescription = "Cross section of alternating high-index and low-index periodic layers"
              },
          ) {
            val cellW = size.width / p.cellCount
            val w1 = cellW * p.dutyFraction1.toFloat()
            val w2 = cellW - w1
            for (i in 0 until p.cellCount) {
              val x0 = i * cellW
              drawRect(accent.copy(alpha = 0.72f), Offset(x0, 2f), Size(w1, size.height - 4f))
              drawRect(layer2Color.copy(alpha = 0.55f), Offset(x0 + w1, 2f), Size(w2, size.height - 4f))
            }
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        LabMetricTile(
          label = "REFLECTANCE R",
          value = String.format(Locale.US, "%.1f", a.probe.reflectance * 100.0),
          unit = "%",
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "TRANSMIT. T",
          value = String.format(Locale.US, "%.1f", a.probe.transmittance * 100.0),
          unit = "%",
          accentColor = colors.warning,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = if (a.probe.inBandGap) "DECAY κΛ" else "BLOCH qΛ/π",
          value = if (a.probe.inBandGap) {
            String.format(Locale.US, "%.2f", a.probe.evanescentDecayPerCell)
          } else {
            String.format(Locale.US, "%.2f", a.probe.blochPhaseOverPi ?: 0.0)
          },
          unit = "",
          accentColor = if (a.probe.inBandGap) colors.error else accent,
          modifier = Modifier.weight(1f),
        )
      }

      LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("PERIODIC CRYSTAL PRESET", style = LabTokens.typography.microLabel, color = colors.textMuted)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            PeriodicCrystalPreset.entries.forEach { preset ->
              LabPresetChip(
                label = preset.shortLabel,
                selected = uiState.activePreset == preset,
                accentColor = accent,
                onClick = { controller.selectPreset(preset) },
                testTag = "w99_preset_${preset.name.lowercase()}",
              )
            }
          }

          Text("Normalized frequency Ω = ${String.format(Locale.US, "%.2f", p.normalizedFreqOmega)}", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = p.normalizedFreqOmega.toFloat(), onValueChange = { controller.setProbeOmega(it.toDouble()) }, valueRange = 0.02f..1.0f, modifier = Modifier.testTag("w99_omega_slider"))

          Text("Unit cells N = ${p.cellCount}", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = p.cellCount.toFloat(), onValueChange = { controller.setCellCount(it.toInt().coerceIn(1, 16)) }, valueRange = 1f..16f, steps = 14, modifier = Modifier.testTag("w99_cells_slider"))

          Text("Layer 1 index n₁ = ${String.format(Locale.US, "%.2f", p.index1)}  ·  Fill d₁/Λ = ${String.format(Locale.US, "%.2f", p.dutyFraction1)}", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = p.index1.toFloat(), onValueChange = { controller.setIndex1(it.toDouble()) }, valueRange = 1.0f..4.0f, modifier = Modifier.testTag("w99_n1_slider"))
          Slider(value = p.dutyFraction1.toFloat(), onValueChange = { controller.setDutyFraction1(it.toDouble()) }, valueRange = 0.15f..0.85f, modifier = Modifier.testTag("w99_duty_slider"))
        }
      }

      LabEquationCard(
        label = "Floquet–Bloch Transfer Matrix (W99)",
        formula = "cos(qΛ) = ½ Tr(M₁M₂)  ·  R + T = 1",
        explanation = "Constructive interference of partial reflections inside a periodic stack opens forbidden frequency stopbands (|½ Tr(M)| > 1), where fields decay evanescently as e^{−κΛ} per cell and reflectance approaches 100% as N grows.",
        assumptions = "Exact lossless 1D binary stack at normal incidence · ambient impedance Z₀ = 1.",
        accentColor = accent,
        collapsible = true,
        expanded = uiState.isEquationsExpanded,
        onToggleExpanded = { controller.toggleEquationsExpanded() },
      )
    }
  }
}
