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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.KdvRegime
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
fun KdvEquationContent(
  controller: KdvEquationController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis
  val regimeColor = when (uiState.regime) {
    KdvRegime.BALANCED_KDV -> accent
    KdvRegime.NONLINEAR_ONLY -> colors.error
    KdvRegime.DISPERSION_ONLY -> colors.warning
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w69_kdv_mode_content"),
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
              title = uiState.regime.label,
              subtitle = a.dominantBalanceLabel,
              modifier = Modifier.weight(1f),
            )
            LabStatusBadge(
              label = "Ur = ${String.format(Locale.US, "%.2f", a.ursellNumber)}",
              kind = if (uiState.regime == KdvRegime.BALANCED_KDV) LabStatusKind.READY else LabStatusKind.INFO,
            )
          }

          val gridColor = colors.borderSubtle
          val fillColor = regimeColor.copy(alpha = 0.16f)
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(185.dp)
              .semantics {
                contentDescription = "KdV wave profile comparing balanced soliton, steepening-only, and dispersion-only regimes"
              },
          ) {
            val baseY = size.height * 0.78f
            drawLine(gridColor, Offset(0f, baseY), Offset(size.width, baseY), 1.dp.toPx())
            val samples = uiState.profile
            val scaleY = ((size.height * 0.65f) / uiState.amplitude.coerceAtLeast(0.8)).toFloat()
            val strokePath = Path()
            val fillPath = Path()
            samples.forEachIndexed { idx, u ->
              val x = size.width * idx / (samples.size - 1).coerceAtLeast(1)
              val y = baseY - u.toFloat() * scaleY
              if (idx == 0) {
                strokePath.moveTo(x, y)
                fillPath.moveTo(x, baseY)
                fillPath.lineTo(x, y)
              } else {
                strokePath.lineTo(x, y)
                fillPath.lineTo(x, y)
              }
            }
            fillPath.lineTo(size.width, baseY)
            fillPath.close()
            drawPath(fillPath, color = fillColor)
            drawPath(strokePath, color = regimeColor, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        LabMetricTile(
          label = "MASS I₁ = ∫u dx",
          value = String.format(Locale.US, "%.2f", a.massInvariantI1),
          unit = "",
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "MOM. I₂ = ∫u² dx",
          value = String.format(Locale.US, "%.2f", a.momentumInvariantI2),
          unit = "",
          accentColor = regimeColor,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "URSELL Ur",
          value = String.format(Locale.US, "%.2f", a.ursellNumber),
          unit = "",
          accentColor = colors.warning,
          modifier = Modifier.weight(1f),
        )
      }

      LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("KdV BALANCE REGIME", style = LabTokens.typography.microLabel, color = colors.textMuted)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            KdvRegime.entries.forEach { reg ->
              LabPresetChip(
                label = reg.shortLabel,
                selected = uiState.regime == reg,
                accentColor = regimeColor,
                onClick = { controller.setRegime(reg) },
                testTag = "w69_regime_${reg.name.lowercase()}",
              )
            }
          }

          Text("Amplitude A = ${String.format(Locale.US, "%.2f", uiState.amplitude)}", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = uiState.amplitude.toFloat(), onValueChange = { controller.setAmplitude(it.toDouble()) }, valueRange = 0.5f..2.8f, modifier = Modifier.testTag("w69_amp_slider"))

          Text("Pulse width w = ${String.format(Locale.US, "%.2f", uiState.width)}", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = uiState.width.toFloat(), onValueChange = { controller.setWidth(it.toDouble()) }, valueRange = 0.6f..2.0f, modifier = Modifier.testTag("w69_width_slider"))

          Text("Evolution time t = ${String.format(Locale.US, "%.2f", uiState.timeSeconds)} s", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = uiState.timeSeconds.toFloat(), onValueChange = { controller.setTimeSeconds(it.toDouble()) }, valueRange = 0f..3.0f, modifier = Modifier.testTag("w69_time_slider"))
        }
      }

      LabEquationCard(
        label = "Korteweg–de Vries Equation (W92)",
        formula = "u_t + 6 u u_x + u_{xxx} = 0  ·  Ur = A L² / h³",
        explanation = "KdV combines weak quadratic steepening (6uu_x) with weak cubic dispersion (u_{xxx}). Removing dispersion yields shock steepening; removing nonlinearity causes dispersive Airy spreading; balancing them preserves solitons and invariants I₁, I₂.",
        assumptions = "Shallow-water unidirectional weak-nonlinearity model · depth normalized h = 1.",
        accentColor = accent,
        collapsible = true,
        expanded = uiState.isEquationsExpanded,
        onToggleExpanded = { controller.toggleEquationsExpanded() },
      )
    }
  }
}
