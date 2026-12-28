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
import com.example.physics.waves.ShockGasPreset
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
fun GasShockWavesContent(
  controller: GasShockWavesController,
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
      .testTag("w64_gas_shock_mode_content"),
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
                title = "Rankine–Hugoniot Normal Shock",
                subtitle = "M₁ = ${String.format(Locale.US, "%.2f", a.upstreamMach)} → M₂ = ${String.format(Locale.US, "%.2f", a.downstreamMach)}",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.isWeakAcousticLimit) "Acoustic Limit" else "Strong Jump",
                kind = if (a.isWeakAcousticLimit) LabStatusKind.READY else LabStatusKind.ERROR,
              )
            }

            val axisColor = colors.divider
            val rhoColor = colors.success
            val pColor = colors.error
            val markerColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(155.dp)
                .semantics {
                  contentDescription = "Normal shock pressure and density ratio curves versus upstream Mach number"
                },
            ) {
              val w = size.width
              val h = size.height
              val pad = 16f
              drawLine(axisColor, Offset(pad, h - pad), Offset(w - pad, h - pad), strokeWidth = 1.6f)
              drawLine(axisColor, Offset(pad, pad), Offset(pad, h - pad), strokeWidth = 1.6f)

              val rhoPath = Path()
              val pPath = Path()
              val mMax = 8.0
              val steps = 56
              for (i in 0..steps) {
                val m = 1.0 + (mMax - 1.0) * i / steps
                val res = controller.engine.analyze(p.copy(upstreamMach = m))
                val x = pad + (i.toFloat() / steps) * (w - 2 * pad)
                val yRho = (h - pad) - ((res.densityRatioRho2Rho1 / 8.0).toFloat().coerceIn(0f, 1f)) * (h - 2 * pad)
                val yP = (h - pad) - ((res.pressureRatioP2P1 / 75.0).toFloat().coerceIn(0f, 1f)) * (h - 2 * pad)
                if (i == 0) {
                  rhoPath.moveTo(x, yRho); pPath.moveTo(x, yP)
                } else {
                  rhoPath.lineTo(x, yRho); pPath.lineTo(x, yP)
                }
              }
              drawPath(rhoPath, color = rhoColor, style = Stroke(width = 3f))
              drawPath(pPath, color = pColor, style = Stroke(width = 3f))

              val mx = pad + (((p.upstreamMach - 1.0) / (mMax - 1.0)).toFloat().coerceIn(0f, 1f)) * (w - 2 * pad)
              drawLine(markerColor, Offset(mx, pad), Offset(mx, h - pad), strokeWidth = 2.4f)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("p₂/p₁ (scales ~M₁²)", style = LabTokens.typography.microLabel, color = colors.error)
              Text("ρ₂/ρ₁ → ${String.format(Locale.US, "%.1f", a.maxDensityRatioLimit)} limit", style = LabTokens.typography.microLabel, color = colors.success)
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "p₂ / p₁",
            value = String.format(Locale.US, "%.2f", a.pressureRatioP2P1),
            unit = "×",
            accentColor = colors.error,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "ρ₂ / ρ₁",
            value = String.format(Locale.US, "%.2f", a.densityRatioRho2Rho1),
            unit = "×",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "T₂ / T₁",
            value = String.format(Locale.US, "%.2f", a.temperatureRatioT2T1),
            unit = "×",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("IDEAL GAS γ & UPSTREAM MACH", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              ShockGasPreset.entries.forEach { gas ->
                LabPresetChip(
                  label = gas.label,
                  selected = p.gas == gas,
                  accentColor = accent,
                  onClick = { controller.setGas(gas) },
                  testTag = "w64_gas_${gas.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Upstream Mach M₁ = ${String.format(Locale.US, "%.2f", p.upstreamMach)}  (p₀₂/p₀₁ = ${String.format(Locale.US, "%.3f", a.stagnationPressureRatioP02P01)}, Δs/R = ${String.format(Locale.US, "%.3f", a.entropyJumpOverR)})",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.upstreamMach.toFloat(),
              onValueChange = { controller.setUpstreamMach(it.toDouble()) },
              valueRange = 1.0f..8.0f,
              modifier = Modifier.testTag("w64_mach_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Normal Shock Conservation Laws (W87)",
          formula = "p₂/p₁ = 1 + 2γ(M₁²−1)/(γ+1),   ρ₂/ρ₁ → (γ+1)/(γ−1)",
          explanation = "Across a stationary shock wave, supersonic gas decelerates abruptly to subsonic speed (M₂ < 1). Pressure and temperature climb sharply while density saturates at (γ+1)/(γ−1) (6× for air), and entropy strictly rises (Δs > 0).",
          assumptions = "Calorically perfect ideal gas · steady 1D adiabatic normal shock · zero body forces.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
