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
import androidx.compose.runtime.getValue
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
import com.example.physics.waves.WaveTurbulenceRegime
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

@Composable
fun WaveTurbulenceContent(
  controller: WaveTurbulenceController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val p = uiState.params
  val a = uiState.analysis

  // No running loop required, kept purely deterministic & lifecycle-safe.
  DisposableEffect(controller) { onDispose {} }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w70_turbulence_mode_content"),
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
              title = p.regime.label,
              subtitle = "Log–log energy cascade spectrum E(k)",
              modifier = Modifier.weight(1f),
            )
            LabStatusBadge(
              label = p.regime.slopeFormula,
              kind = LabStatusKind.READY,
            )
          }

          val gridColor = colors.borderSubtle
          val forceColor = colors.warning
          val dispColor = colors.error
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(175.dp)
              .semantics {
                contentDescription = "Log-log plot of wave turbulence energy spectrum with forcing, inertial range, and dissipation cutoff"
              },
          ) {
            val pts = a.points
            if (pts.isEmpty()) return@Canvas
            val logKMin = 0.0 // log10(1)
            val logKMax = 2.0 // log10(100)
            val logEMin = -6.0
            val logEMax = 0.0

            // Forcing & dissipation guide lines
            val kfX = ((log10(p.forcingK) - logKMin) / (logKMax - logKMin)).toFloat() * size.width
            val kdX = ((log10(p.dissipationK) - logKMin) / (logKMax - logKMin)).toFloat() * size.width
            drawLine(
              color = forceColor.copy(alpha = 0.7f),
              start = Offset(kfX, 0f),
              end = Offset(kfX, size.height),
              strokeWidth = 1.4.dp.toPx(),
              pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
            )
            drawLine(
              color = dispColor.copy(alpha = 0.7f),
              start = Offset(kdX, 0f),
              end = Offset(kdX, size.height),
              strokeWidth = 1.4.dp.toPx(),
              pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
            )
            // Subtle horizontal grid
            for (g in 1..3) {
              val gy = size.height * g / 4f
              drawLine(gridColor.copy(alpha = 0.45f), Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx())
            }

            val specPath = Path()
            pts.forEachIndexed { idx, pt ->
              val lx = ((log10(pt.k) - logKMin) / (logKMax - logKMin)).toFloat().coerceIn(0f, 1f) * size.width
              val le = log10(pt.energy.coerceAtLeast(1e-7)).coerceIn(logEMin, logEMax)
              val ly = ((logEMax - le) / (logEMax - logEMin)).toFloat() * (size.height - 12f) + 6f
              if (idx == 0) specPath.moveTo(lx, ly) else specPath.lineTo(lx, ly)
            }
            drawPath(specPath, color = accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
          }

          Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text("Forcing k_f = ${String.format(Locale.US, "%.0f", p.forcingK)}", style = LabTokens.typography.microLabel, color = colors.warning)
            Text("Inertial window (${String.format(Locale.US, "%.2f", a.inertialDecadeWidth)} dec)", style = LabTokens.typography.microLabel, color = accent)
            Text("Dissipation k_d = ${String.format(Locale.US, "%.0f", p.dissipationK)}", style = LabTokens.typography.microLabel, color = colors.error)
          }
        }
      }

      LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("SYNTHESIZED MULTI-SCALE WAVEFIELD η(x)", style = LabTokens.typography.microLabel, color = colors.textMuted)
          val gridColor = colors.borderSubtle
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(92.dp)
              .semantics {
                contentDescription = "Deterministic multi-scale wave surface synthesized from the turbulent energy spectrum"
              },
          ) {
            val midY = size.height / 2f
            drawLine(gridColor, Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())
            val path = Path()
            val n = uiState.fieldSample.size
            uiState.fieldSample.forEachIndexed { idx, v ->
              val x = size.width * idx / (n - 1).coerceAtLeast(1)
              val y = midY - v.toFloat() * (size.height * 0.42f)
              if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = accent, style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round))
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        LabMetricTile(
          label = "SLOPE α",
          value = "−${String.format(Locale.US, "%.2f", a.slopeExponent)}",
          unit = "",
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "INERTIAL",
          value = String.format(Locale.US, "%.2f", a.inertialDecadeWidth),
          unit = "dec",
          accentColor = colors.warning,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "TOTAL E",
          value = String.format(Locale.US, "%.2f", a.totalEnergy),
          unit = "",
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
      }

      LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("TURBULENCE CASCADE REGIME", style = LabTokens.typography.microLabel, color = colors.textMuted)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            WaveTurbulenceRegime.entries.forEach { reg ->
              LabPresetChip(
                label = reg.label,
                selected = p.regime == reg,
                accentColor = accent,
                onClick = { controller.setRegime(reg) },
                testTag = "w70_regime_${reg.name.lowercase()}",
              )
            }
          }

          Text("Forcing wavenumber k_f = ${String.format(Locale.US, "%.0f", p.forcingK)}", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = p.forcingK.toFloat(), onValueChange = { controller.setForcingK(it.toDouble()) }, valueRange = 1f..40f, modifier = Modifier.testTag("w70_kf_slider"))

          Text("Dissipation cutoff k_d = ${String.format(Locale.US, "%.0f", p.dissipationK)}", style = LabTokens.typography.label, color = colors.textPrimary)
          Slider(value = p.dissipationK.toFloat(), onValueChange = { controller.setDissipationK(it.toDouble()) }, valueRange = 10f..95f, modifier = Modifier.testTag("w70_kd_slider"))
        }
      }

      LabEquationCard(
        label = "Kolmogorov–Zakharov Cascade (W93)",
        formula = "E(k) = (1 − e^{−(k/k_f)³}) · k^{−α} · e^{−(k/k_d)²}",
        explanation = "In weak wave turbulence, resonant nonlinear interactions transfer energy across scales from forcing (k_f) through a self-similar power-law inertial range to dissipation (k_d). Different wave dispersion laws yield distinct universal exponents α.",
        assumptions = "Deterministic multi-mode spectral synthesis · steady isotropic inertial cascade.",
        accentColor = accent,
        collapsible = true,
        expanded = uiState.isEquationsExpanded,
        onToggleExpanded = { controller.toggleEquationsExpanded() },
      )
    }
  }
}
