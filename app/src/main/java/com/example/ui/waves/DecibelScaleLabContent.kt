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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.DecibelQuantityKind
import com.example.physics.waves.DecibelScaleEngine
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
fun DecibelScaleContent(
  controller: DecibelScaleController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w47_decibel_scale_mode_content"),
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
                title = uiState.params.kind.label,
                subtitle = uiState.params.kind.formula,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = uiState.analysis.nearestLandmark.label,
                kind = if (uiState.params.levelDb >= 120.0) LabStatusKind.ERROR else LabStatusKind.INFO,
              )
            }

            // Logarithmic acoustic ladder (-20 -> 140 dB)
            Text("DECIBEL REFERENCE LADDER (−20 → 140 dB)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            val dividerColor = colors.divider
            val warnColor = colors.warning
            val errColor = colors.error
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .semantics {
                  contentDescription = "Logarithmic decibel ladder showing primary level, combined level, and pain threshold marker"
                },
            ) {
              val w = size.width
              val h = size.height
              val barY = h * 0.30f
              val barH = h * 0.38f

              fun xFor(db: Double): Float = (((db + 20.0) / 160.0) * w).toFloat().coerceIn(0f, w)

              drawRect(dividerColor.copy(alpha = 0.45f), topLeft = Offset(0f, barY), size = Size(w, barH))
              val mainX = xFor(uiState.params.levelDb)
              val mainColor = if (uiState.params.levelDb >= 130.0) errColor else accent
              drawRect(mainColor, topLeft = Offset(0f, barY), size = Size(mainX, barH))

              // Landmark ticks
              DecibelScaleEngine.LANDMARKS.forEach { lm ->
                val lx = xFor(lm.levelDb)
                drawLine(dividerColor, Offset(lx, barY - 6f), Offset(lx, barY + barH + 6f), strokeWidth = 2f)
              }

              // Pain threshold at 130 dB
              val painX = xFor(130.0)
              drawLine(errColor, Offset(painX, 2f), Offset(painX, h - 2f), strokeWidth = 3f)

              // Combined incoherent sum marker
              val sumX = xFor(uiState.analysis.combinedIncoherentDb)
              drawCircle(warnColor, radius = 8f, center = Offset(sumX, barY + barH / 2f))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("█ L₁ level", style = LabTokens.typography.microLabel, color = accent)
              Text("● L₁ ⊕ L₂ sum (${String.format(Locale.US, "%.1f", uiState.analysis.combinedIncoherentDb)} dB)", style = LabTokens.typography.microLabel, color = warnColor)
              Text("│ 130 dB pain", style = LabTokens.typography.microLabel, color = errColor)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "LEVEL L₁",
            value = String.format(Locale.US, "%.1f", uiState.params.levelDb),
            unit = uiState.params.kind.unitLabel,
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "POWER RATIO",
            value = formatRatio(uiState.analysis.equivalentPowerRatio),
            unit = "× I₀",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "AMP. RATIO",
            value = formatRatio(uiState.analysis.equivalentAmplitudeRatio),
            unit = "× p₀",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "L₁ ⊕ L₂ SUM",
            value = String.format(Locale.US, "%.2f", uiState.analysis.combinedIncoherentDb),
            unit = "dB",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "GAIN OVER MAX",
            value = "+${String.format(Locale.US, "%.2f", uiState.analysis.additionGainOverMaxDb)}",
            unit = "dB",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "ACTIVE RATIO",
            value = formatRatio(uiState.analysis.primaryRatio),
            unit = "× ref",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("QUANTITY CONVENTION", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
              DecibelQuantityKind.entries.forEach { kind ->
                LabPresetChip(
                  label = kind.shortLabel,
                  selected = uiState.params.kind == kind,
                  accentColor = accent,
                  onClick = { controller.setKind(kind) },
                  testTag = "w47_kind_${kind.name.lowercase()}",
                )
              }
            }

            Text("QUICK dB STEPS", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              listOf(-10.0, -3.0, 3.0, 6.0, 10.0, 20.0).forEach { step ->
                val sign = if (step > 0) "+" else ""
                LabPresetChip(
                  label = "$sign${step.toInt()} dB",
                  selected = false,
                  accentColor = colors.warning,
                  onClick = { controller.applyStepDelta(step) },
                  testTag = "w47_step_${if (step > 0) "p" else "m"}${kotlin.math.abs(step).toInt()}",
                )
              }
            }

            Text(
              text = "Primary level L₁ = ${String.format(Locale.US, "%.1f", uiState.params.levelDb)} dB",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.levelDb.toFloat(),
              onValueChange = { controller.setLevelDb(it.toDouble()) },
              valueRange = -20f..140f,
              modifier = Modifier.testTag("w47_l1_slider"),
            )

            Text(
              text = "Secondary incoherent level L₂ = ${String.format(Locale.US, "%.1f", uiState.params.secondaryLevelDb)} dB",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.secondaryLevelDb.toFloat(),
              onValueChange = { controller.setSecondaryLevelDb(it.toDouble()) },
              valueRange = 0f..140f,
              modifier = Modifier.testTag("w47_l2_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Decibel Scale Rules (W67)",
          formula = "L_P = 10 log₁₀(P/P₀),   L_p = 20 log₁₀(p/p₀),   L₁⊕L₂ = 10 log₁₀(10^(L₁/10)+10^(L₂/10))",
          explanation = "Because intensity scales as pressure squared (I ∝ p²), both rules yield identical dB numbers when references match. Remember: +3 dB doubles power, +6 dB doubles pressure, +10 dB multiplies power by 10×, and +20 dB multiplies pressure by 10×.",
          assumptions = "Logarithmic ratio scale · incoherent addition assumes uncorrelated phases.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}

private fun formatRatio(ratio: Double): String = when {
  ratio >= 1e6 || (ratio > 0.0 && ratio < 1e-2) -> String.format(Locale.US, "%.1e", ratio)
  ratio >= 100.0 -> String.format(Locale.US, "%.0f", ratio)
  else -> String.format(Locale.US, "%.2f", ratio)
}
