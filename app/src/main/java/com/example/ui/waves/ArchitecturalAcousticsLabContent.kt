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
import com.example.physics.waves.ArchitecturalRoomPreset
import com.example.physics.waves.RoomModeKind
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
fun ArchitecturalAcousticsContent(
  controller: ArchitecturalAcousticsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis
  val p = uiState.params

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w63_arch_acoustics_mode_content"),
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
                title = "Room Eigenmodes & Schroeder Crossover",
                subtitle = "f = (c/2)√((nₓ/L)² + (nᵧ/W)² + (n_z/H)²)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.degeneratePairsCount >= 3) "Stacked Modes!" else "Well Distributed",
                kind = if (a.degeneratePairsCount >= 3) LabStatusKind.ERROR else LabStatusKind.READY,
              )
            }

            val axisColor = colors.divider
            val tangentialColor = colors.warning
            val obliqueColor = colors.textMuted
            val schColor = colors.success
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .semantics {
                  contentDescription = "Low-frequency room eigenmode stick spectrum color coded by axial, tangential, and oblique modes with Schroeder frequency marker"
                },
            ) {
              val w = size.width
              val h = size.height
              val pad = 16f
              val maxF = (a.lowestModes.maxOfOrNull { it.frequencyHz } ?: 120.0).coerceAtLeast(a.schroederFrequencyHz * 0.4).coerceAtLeast(60.0) * 1.08
              drawLine(axisColor, Offset(pad, h - pad), Offset(w - pad, h - pad), strokeWidth = 1.6f)

              a.lowestModes.forEach { mode ->
                val x = pad + ((mode.frequencyHz / maxF).toFloat().coerceIn(0f, 1f)) * (w - 2 * pad)
                val barColor = when (mode.kind) {
                  RoomModeKind.AXIAL -> accent
                  RoomModeKind.TANGENTIAL -> tangentialColor
                  RoomModeKind.OBLIQUE -> obliqueColor
                }
                val heightFrac = when (mode.kind) {
                  RoomModeKind.AXIAL -> 0.88f
                  RoomModeKind.TANGENTIAL -> 0.56f
                  RoomModeKind.OBLIQUE -> 0.34f
                }
                drawLine(barColor, Offset(x, h - pad), Offset(x, h - pad - (h - 2 * pad) * heightFrac), strokeWidth = 5f)
              }

              if (a.schroederFrequencyHz <= maxF) {
                val sx = pad + ((a.schroederFrequencyHz / maxF).toFloat().coerceIn(0f, 1f)) * (w - 2 * pad)
                drawLine(
                  color = schColor,
                  start = Offset(sx, pad),
                  end = Offset(sx, h - pad),
                  strokeWidth = 2.6f,
                  pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                )
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("Axial", style = LabTokens.typography.microLabel, color = accent)
              Text("Tangential", style = LabTokens.typography.microLabel, color = colors.warning)
              Text("Oblique", style = LabTokens.typography.microLabel, color = colors.textMuted)
              Text("f_S = ${String.format(Locale.US, "%.0f", a.schroederFrequencyHz)} Hz", style = LabTokens.typography.microLabel, color = colors.success)
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "SCHROEDER f_S",
            value = String.format(Locale.US, "%.0f", a.schroederFrequencyHz),
            unit = "Hz",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "CRITICAL DIST.",
            value = String.format(Locale.US, "%.2f", a.criticalDistanceM),
            unit = "m",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "D/R RATIO",
            value = String.format(Locale.US, "%+.1f", a.directMinusReverbDb),
            unit = "dB",
            accentColor = if (a.inDirectField) accent else colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("ROOM PROPORTION PRESETS", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              ArchitecturalRoomPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = abs(p.lengthM - preset.lengthM) < 0.1 && abs(p.widthM - preset.widthM) < 0.1,
                  accentColor = accent,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w63_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text("Length L = ${String.format(Locale.US, "%.1f", p.lengthM)} m (V = ${String.format(Locale.US, "%.0f", a.volumeM3)} m³)", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.lengthM.toFloat(), onValueChange = { controller.setLengthM(it.toDouble()) }, valueRange = 2.5f..45f, modifier = Modifier.testTag("w63_length_slider"))

            Text("Width W = ${String.format(Locale.US, "%.1f", p.widthM)} m", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.widthM.toFloat(), onValueChange = { controller.setWidthM(it.toDouble()) }, valueRange = 2.5f..28f, modifier = Modifier.testTag("w63_width_slider"))

            Text("Listener distance r = ${String.format(Locale.US, "%.1f", p.listenerDistanceM)} m (${if (a.inDirectField) "Direct field" else "Reverberant field"})", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.listenerDistanceM.toFloat(), onValueChange = { controller.setListenerDistanceM(it.toDouble()) }, valueRange = 0.5f..22f, modifier = Modifier.testTag("w63_listener_slider"))
          }
        }

        LabEquationCard(
          label = "Room Modes & Critical Distance (W86)",
          formula = "f_S ≈ 2000√(RT₆₀/V),   d_c = 0.057√(Q V / RT₆₀)",
          explanation = "Below f_S, discrete standing-wave modes cause uneven bass booms—especially in cubic rooms where L=W=H stacks modes together. Beyond d_c, diffuse reflections overwhelm direct sound.",
          assumptions = "Rigid rectangular enclosure · c = 343 m/s · omnidirectional/low-Q source.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
