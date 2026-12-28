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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.BarrierMaterial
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
import kotlin.math.log10
import kotlin.math.pow

@Composable
fun SoundInsulationContent(
  controller: SoundInsulationController,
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
      .testTag("w62_sound_insulation_mode_content"),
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
                title = "Mass Law & Weak-Link Composite Wall",
                subtitle = "TL = 20 log₁₀(m·f) − 47 dB",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.weakLinkPenaltyDb >= 6.0) "Leak Penalty!" else "Sealed Wall",
                kind = if (a.weakLinkPenaltyDb >= 6.0) LabStatusKind.WARNING else LabStatusKind.READY,
              )
            }

            val axisColor = colors.divider
            val leakColor = colors.error
            val markerColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(155.dp)
                .semantics {
                  contentDescription = "Sound transmission loss curve versus frequency comparing solid Mass Law wall against composite wall with opening"
                },
            ) {
              val w = size.width
              val h = size.height
              val pad = 16f
              val maxTl = 75.0
              val logMin = log10(63.0)
              val logMax = log10(8000.0)
              drawLine(axisColor, Offset(pad, h - pad), Offset(w - pad, h - pad), strokeWidth = 1.6f)
              drawLine(axisColor, Offset(pad, pad), Offset(pad, h - pad), strokeWidth = 1.6f)

              val solidPath = Path()
              val compPath = Path()
              val steps = 56
              for (i in 0..steps) {
                val frac = i.toDouble() / steps
                val f = 10.0.pow(logMin + (logMax - logMin) * frac)
                val res = controller.engine.analyzeInsulation(p.copy(frequencyHz = f))
                val x = pad + frac.toFloat() * (w - 2 * pad)
                val ySolid = (h - pad) - ((res.wallMassLawTlDb / maxTl).toFloat().coerceIn(0f, 1f)) * (h - 2 * pad)
                val yComp = (h - pad) - ((res.compositeTlDb / maxTl).toFloat().coerceIn(0f, 1f)) * (h - 2 * pad)
                if (i == 0) {
                  solidPath.moveTo(x, ySolid); compPath.moveTo(x, yComp)
                } else {
                  solidPath.lineTo(x, ySolid); compPath.lineTo(x, yComp)
                }
              }
              drawPath(solidPath, color = accent, style = Stroke(width = 3f))
              drawPath(compPath, color = leakColor, style = Stroke(width = 2.8f))

              val curFrac = ((log10(p.frequencyHz) - logMin) / (logMax - logMin)).toFloat().coerceIn(0f, 1f)
              val mx = pad + curFrac * (w - 2 * pad)
              drawLine(markerColor, Offset(mx, pad), Offset(mx, h - pad), strokeWidth = 2.2f)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("Solid Mass Law", style = LabTokens.typography.microLabel, color = accent)
              Text("Composite w/ Opening", style = LabTokens.typography.microLabel, color = colors.error)
              Text("Selected f", style = LabTokens.typography.microLabel, color = colors.warning)
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "SOLID TL",
            value = String.format(Locale.US, "%.1f", a.wallMassLawTlDb),
            unit = "dB",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "COMPOSITE TL",
            value = String.format(Locale.US, "%.1f", a.compositeTlDb),
            unit = "dB",
            accentColor = colors.error,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "INSIDE (85 dB)",
            value = String.format(Locale.US, "%.1f", a.insideLevelDb),
            unit = "dB",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("BARRIER MATERIAL", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              BarrierMaterial.entries.forEach { mat ->
                LabPresetChip(
                  label = mat.label,
                  selected = p.material == mat,
                  accentColor = accent,
                  onClick = { controller.setMaterial(mat) },
                  testTag = "w62_mat_${mat.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Frequency f = ${String.format(Locale.US, "%.0f", p.frequencyHz)} Hz",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.frequencyHz.toFloat(),
              onValueChange = { controller.setFrequencyHz(it.toDouble()) },
              valueRange = 63f..4000f,
              modifier = Modifier.testTag("w62_freq_slider"),
            )

            Text(
              text = "Opening / leak area = ${String.format(Locale.US, "%.1f", p.openingAreaFraction * 100.0)}% (TL = ${String.format(Locale.US, "%.0f", p.openingTlDb)} dB, penalty −${String.format(Locale.US, "%.1f", a.weakLinkPenaltyDb)} dB)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.openingAreaFraction.toFloat(),
              onValueChange = { controller.setOpeningAreaFraction(it.toDouble()) },
              valueRange = 0f..0.30f,
              modifier = Modifier.testTag("w62_leak_slider"),
            )

            Text(
              text = "Opening insulation TL_gap = ${String.format(Locale.US, "%.0f", p.openingTlDb)} dB",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.openingTlDb.toFloat(),
              onValueChange = { controller.setOpeningTlDb(it.toDouble()) },
              valueRange = 0f..40f,
              modifier = Modifier.testTag("w62_gap_tl_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Mass Law & Composite Insulation (W85)",
          formula = "TL = 20 log₁₀(m f) − 47,   τ_eff = Σ (Sᵢ / S) · 10^(−TLᵢ/10)",
          explanation = "Doubling wall mass or frequency adds +6 dB to ideal Mass Law transmission loss. Even a 2% unsealed gap or light window dominates transmitted energy and slashes a heavy brick wall's real insulation.",
          assumptions = "Random-incidence diffuse field · ignores coincidence dip & structural flanking paths.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
