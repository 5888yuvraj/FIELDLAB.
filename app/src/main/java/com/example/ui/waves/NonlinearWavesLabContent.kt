package com.example.ui.waves

import androidx.compose.foundation.Canvas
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
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun NonlinearWavesContent(
  controller: NonlinearWavesController,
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
      .testTag("w67_nonlinear_mode_content"),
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
              title = "Wave Steepening & Shock Formation",
              subtitle = "Inviscid Burgers characteristic evolution",
              modifier = Modifier.weight(1f),
            )
            LabStatusBadge(
              label = if (a.isNearShock) "Near Shock" else "σ = ${String.format(Locale.US, "%.2f", a.steepeningSigma)}",
              kind = if (a.isNearShock) LabStatusKind.WARNING else LabStatusKind.READY,
            )
          }

          val gridColor = colors.borderSubtle
          val linearColor = colors.textMuted
          val waveColor = if (a.isNearShock) colors.error else accent
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(175.dp)
              .semantics {
                contentDescription = "Comparison of initial sinusoidal wave and steepened nonlinear wave profile"
              },
          ) {
            val midY = size.height / 2f
            val ampPx = (size.height * 0.40f) / 2.0f
            drawLine(gridColor, Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())

            val linearPath = Path()
            val n = uiState.profile.size
            for (i in 0 until n) {
              val x = size.width * i / (n - 1).coerceAtLeast(1)
              val phase = 2.0 * PI * i / n
              val y = midY - (p.amplitudeU0 * sin(phase)).toFloat() * ampPx
              if (i == 0) linearPath.moveTo(x, y) else linearPath.lineTo(x, y)
            }
            drawPath(
              linearPath,
              color = linearColor.copy(alpha = 0.6f),
              style = Stroke(
                width = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
              ),
            )

            val steepPath = Path()
            uiState.profile.forEachIndexed { i, u ->
              val x = size.width * i / (n - 1).coerceAtLeast(1)
              val y = midY - u.toFloat() * ampPx
              if (i == 0) steepPath.moveTo(x, y) else steepPath.lineTo(x, y)
            }
            drawPath(
              steepPath,
              color = waveColor,
              style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text("Dashed: linear t = 0", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Text("Solid: nonlinear profile", style = LabTokens.typography.microLabel, color = waveColor)
          }
        }
      }

      LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text("HARMONIC DISTORTION SPECTRUM (RELATIVE TO f₁)", style = LabTokens.typography.microLabel, color = colors.textMuted)
          val h2Color = colors.warning
          val h3Color = colors.error
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(74.dp)
              .semantics {
                contentDescription = "Harmonic growth bar chart for fundamental, second harmonic, and third harmonic"
              },
          ) {
            val values = listOf(1.0f to accent, a.harmonic2Ratio.toFloat() to h2Color, a.harmonic3Ratio.toFloat() to h3Color)
            val barW = (size.width / values.size) * 0.45f
            values.forEachIndexed { idx, (ratio, col) ->
              val cx = size.width * (idx + 0.5f) / values.size
              val h = (ratio.coerceIn(0f, 1f)) * (size.height - 10f)
              drawRect(
                color = col,
                topLeft = Offset(cx - barW / 2f, size.height - h),
                size = Size(barW, h.coerceAtLeast(3f)),
              )
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            Text("f₁: 100%", style = LabTokens.typography.microLabel, color = accent)
            Text("2f₁: ${String.format(Locale.US, "%.0f", a.harmonic2Ratio * 100.0)}%", style = LabTokens.typography.microLabel, color = colors.warning)
            Text("3f₁: ${String.format(Locale.US, "%.0f", a.harmonic3Ratio * 100.0)}%", style = LabTokens.typography.microLabel, color = colors.error)
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        LabMetricTile(
          label = "BREAKING t_b",
          value = String.format(Locale.US, "%.2f", a.breakingTimeSeconds),
          unit = "s",
          accentColor = accent,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "MAX |∂u/∂x|",
          value = String.format(Locale.US, "%.2f", a.maxForwardSlope),
          unit = "",
          accentColor = if (a.isNearShock) colors.error else colors.warning,
          modifier = Modifier.weight(1f),
        )
        LabMetricTile(
          label = "2f₁ / f₁",
          value = String.format(Locale.US, "%.0f", a.harmonic2Ratio * 100.0),
          unit = "%",
          accentColor = colors.warning,
          modifier = Modifier.weight(1f),
        )
      }

      LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
          Text(
            "Evolution fraction σ = t / t_b = ${String.format(Locale.US, "%.2f", p.steepeningSigma)}",
            style = LabTokens.typography.label,
            color = colors.textPrimary,
          )
          Slider(
            value = p.steepeningSigma.toFloat(),
            onValueChange = { controller.setSteepeningSigma(it.toDouble()) },
            valueRange = 0f..0.99f,
            modifier = Modifier.testTag("w67_sigma_slider"),
          )

          Text(
            "Nonlinearity β = ${String.format(Locale.US, "%.2f", p.nonlinearityBeta)}",
            style = LabTokens.typography.label,
            color = colors.textPrimary,
          )
          Slider(
            value = p.nonlinearityBeta.toFloat(),
            onValueChange = { controller.setBeta(it.toDouble()) },
            valueRange = 0.3f..3.0f,
            modifier = Modifier.testTag("w67_beta_slider"),
          )

          Text(
            "Initial amplitude u₀ = ${String.format(Locale.US, "%.2f", p.amplitudeU0)}",
            style = LabTokens.typography.label,
            color = colors.textPrimary,
          )
          Slider(
            value = p.amplitudeU0.toFloat(),
            onValueChange = { controller.setAmplitudeU0(it.toDouble()) },
            valueRange = 0.4f..2.0f,
            modifier = Modifier.testTag("w67_u0_slider"),
          )
        }
      }

      LabEquationCard(
        label = "Inviscid Burgers Steepening (W90)",
        formula = "u_t + (c₀ + βu) u_x = 0  ·  t_b = 1 / (β k u₀)",
        explanation = "Wave crests propagate faster than troughs when β > 0. Forward faces steepen toward a vertical gradient at the breaking time t_b while energy cascades into higher harmonics (2f₁, 3f₁).",
        assumptions = "1D nondispersive, inviscid pre-shock evolution · characteristic solution x = ξ + (σ/k)sin(kξ).",
        accentColor = accent,
        collapsible = true,
        expanded = uiState.isEquationsExpanded,
        onToggleExpanded = { controller.toggleEquationsExpanded() },
      )
    }
  }
}
