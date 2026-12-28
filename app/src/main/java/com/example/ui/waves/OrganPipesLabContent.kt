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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.OrganPipeType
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
fun OrganPipesContent(
  controller: OrganPipesController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis
  val p = uiState.params
  val selectedHarmonic = a.harmonics.getOrElse(p.selectedHarmonicIndex) { a.harmonics.first() }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w58_organ_pipes_mode_content"),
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
                title = "${p.pipeType.label} · ${selectedHarmonic.label}",
                subtitle = if (p.pipeType.allowsEvenHarmonics) "All harmonics (n = 1, 2, 3…)" else "Odd harmonics only (n = 1, 3, 5…)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "${String.format(Locale.US, "%.1f", selectedHarmonic.frequencyHz)} Hz",
                kind = LabStatusKind.INFO,
              )
            }

            // Pipe displacement & pressure standing wave diagram
            val wallColor = colors.divider
            val pressureColor = colors.warning
            val closedColor = colors.success
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(125.dp)
                .semantics {
                  contentDescription = "Organ pipe cross section showing displacement and pressure standing wave profiles in spatial quadrature"
                },
            ) {
              val w = size.width
              val h = size.height
              val pad = 18f
              val mid = h * 0.5f
              val span = w - 2 * pad
              val amp = h * 0.34f
              drawLine(wallColor, Offset(pad, 14f), Offset(pad + span, 14f), strokeWidth = 2.6f)
              drawLine(wallColor, Offset(pad, h - 14f), Offset(pad + span, h - 14f), strokeWidth = 2.6f)
              if (p.pipeType == OrganPipeType.CLOSED_OPEN) {
                drawLine(closedColor, Offset(pad, 14f), Offset(pad, h - 14f), strokeWidth = 7f)
              }

              val dispPath = Path()
              val presPath = Path()
              val steps = 80
              for (i in 0..steps) {
                val u = i.toDouble() / steps
                val s = controller.engine.displacementProfile(p.pipeType, selectedHarmonic.harmonicNumber, u)
                val pr = controller.engine.pressureProfile(p.pipeType, selectedHarmonic.harmonicNumber, u)
                val x = pad + (u * span).toFloat()
                val ys = mid - (s * amp).toFloat()
                val yp = mid - (pr * amp).toFloat()
                if (i == 0) {
                  dispPath.moveTo(x, ys); presPath.moveTo(x, yp)
                } else {
                  dispPath.lineTo(x, ys); presPath.lineTo(x, yp)
                }
              }
              drawPath(dispPath, color = accent, style = Stroke(width = 3.2f))
              drawPath(presPath, color = pressureColor, style = Stroke(width = 2.4f))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("Displacement s(x)", style = LabTokens.typography.microLabel, color = accent)
              Text("Pressure Δp(x)", style = LabTokens.typography.microLabel, color = colors.warning)
              if (p.pipeType == OrganPipeType.CLOSED_OPEN) {
                Text("Closed end", style = LabTokens.typography.microLabel, color = colors.success)
              }
            }

            // Harmonic spectrum bar chart (H1..H8 showing missing evens in closed-open)
            val barColor = colors.textMuted.copy(alpha = 0.25f)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .semantics {
                  contentDescription = "Bar chart of allowed harmonic frequencies up to H11 showing missing even harmonics in closed-open pipes"
                },
            ) {
              val w = size.width
              val h = size.height
              val maxN = 11
              val slotW = w / maxN
              for (n in 1..maxN) {
                val match = a.harmonics.find { it.harmonicNumber == n }
                val barW = slotW * 0.6f
                val left = (n - 1) * slotW + slotW * 0.2f
                if (match != null) {
                  val bh = (h - 10f) * match.relativeAmplitude.toFloat().coerceIn(0.18f, 1f)
                  drawRect(
                    color = if (n == selectedHarmonic.harmonicNumber) pressureColor else accent,
                    topLeft = Offset(left, h - 6f - bh),
                    size = Size(barW, bh),
                  )
                } else {
                  drawRect(
                    color = barColor,
                    topLeft = Offset(left, h - 10f),
                    size = Size(barW, 4f),
                  )
                }
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "FUNDAMENTAL",
            value = String.format(Locale.US, "%.1f", a.fundamentalHz),
            unit = "Hz",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = if (p.pipeType == OrganPipeType.OPEN_OPEN) "IF CLOSED" else "IF OPEN",
            value = String.format(Locale.US, "%.1f", a.counterpartFundamentalHz),
            unit = "Hz",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "f_open / f_closed",
            value = String.format(Locale.US, "%.2f", a.frequencyRatioOpenToClosed),
            unit = "×",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("PIPE TYPE & MODE", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              OrganPipeType.entries.forEach { type ->
                LabPresetChip(
                  label = type.shortLabel,
                  selected = p.pipeType == type,
                  accentColor = accent,
                  onClick = { controller.setPipeType(type) },
                  testTag = "w58_type_${type.name.lowercase()}",
                )
              }
              a.harmonics.forEachIndexed { idx, harm ->
                LabPresetChip(
                  label = harm.label,
                  selected = p.selectedHarmonicIndex == idx,
                  accentColor = colors.warning,
                  onClick = { controller.setSelectedHarmonicIndex(idx) },
                  testTag = "w58_mode_${harm.harmonicNumber}",
                )
              }
            }

            Text(
              text = "Pipe length L = ${String.format(Locale.US, "%.2f", p.pipeLengthMeters)} m (L_eff = ${String.format(Locale.US, "%.2f", a.effectiveLengthMeters)} m)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.pipeLengthMeters.toFloat(),
              onValueChange = { controller.setPipeLengthMeters(it.toDouble()) },
              valueRange = 0.20f..2.00f,
              modifier = Modifier.testTag("w58_length_slider"),
            )

            Text(
              text = "Pipe radius r = ${String.format(Locale.US, "%.1f", p.pipeRadiusMeters * 100.0)} cm",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.pipeRadiusMeters.toFloat(),
              onValueChange = { controller.setPipeRadiusMeters(it.toDouble()) },
              valueRange = 0.005f..0.08f,
              modifier = Modifier.testTag("w58_radius_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Open vs. Closed Organ Pipes (W79)",
          formula = "Open: f_n = n c / 2(L+2e)   ·   Closed: f_n = n c / 4(L+e) (n odd)",
          explanation = "Closing one end forces a displacement node (pressure antinode) there, halving the fundamental frequency (one octave lower, ignoring end-correction shift) and suppressing all even harmonics.",
          assumptions = "Uniform cylindrical bore · c = 343 m/s · end correction e = 0.6r per open end.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
