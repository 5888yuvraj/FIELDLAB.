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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import kotlinx.coroutines.isActive

@Composable
fun CoupledWaveSystemsContent(
  controller: CoupledWaveSystemsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val p = uiState.params
  val a = uiState.analysis

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos ->
          controller.onAnimationFrame(frameTimeNanos)
        }
      }
    } finally {
      controller.onFrameLoopStopped()
    }
  }

  DisposableEffect(lifecycleOwner, controller) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        controller.onVisibilityLost()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      controller.onFrameLoopStopped()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w71_coupled_waves_mode_content"),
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
                title = "Dispersion & Avoided Crossing",
                subtitle = "Coupled normal-mode branches ω±(k)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "Δω = ${String.format(Locale.US, "%.2f", a.gapDeltaOmega)}",
                kind = if (a.hybridizationFactor > 0.7) LabStatusKind.READY else LabStatusKind.INFO,
              )
            }

            val gridColor = colors.borderSubtle
            val mutedColor = colors.textMuted
            val upperColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .semantics {
                  contentDescription = "Dispersion relation showing uncoupled lines and coupled avoided crossing branches omega plus and omega minus"
                },
            ) {
              val kMin = 0.5
              val kMax = 4.5
              val wMax = 9.5
              val n = 60

              // Uncoupled dashed references
              drawLine(
                color = mutedColor.copy(alpha = 0.45f),
                start = Offset(0f, size.height * (1f - ((p.speed1 * kMin) / wMax).toFloat().coerceIn(0f, 1f))),
                end = Offset(size.width, size.height * (1f - ((p.speed1 * kMax) / wMax).toFloat().coerceIn(0f, 1f))),
                strokeWidth = 1.3.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
              )
              drawLine(
                color = mutedColor.copy(alpha = 0.45f),
                start = Offset(0f, size.height * (1f - ((p.speed2 * kMin) / wMax).toFloat().coerceIn(0f, 1f))),
                end = Offset(size.width, size.height * (1f - ((p.speed2 * kMax) / wMax).toFloat().coerceIn(0f, 1f))),
                strokeWidth = 1.3.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)),
              )

              val lowPath = Path()
              val highPath = Path()
              for (i in 0 until n) {
                val k = kMin + (kMax - kMin) * i / (n - 1)
                val (wL, wU) = controller.engine.omegaBranches(p, k)
                val x = size.width * i / (n - 1)
                val yL = size.height * (1f - (wL / wMax).toFloat().coerceIn(0f, 1f))
                val yU = size.height * (1f - (wU / wMax).toFloat().coerceIn(0f, 1f))
                if (i == 0) {
                  lowPath.moveTo(x, yL)
                  highPath.moveTo(x, yU)
                } else {
                  lowPath.lineTo(x, yL)
                  highPath.lineTo(x, yU)
                }
              }
              drawPath(lowPath, color = accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
              drawPath(highPath, color = upperColor, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))

              // Active k marker
              val kx = (((p.waveNumberK - kMin) / (kMax - kMin)).toFloat().coerceIn(0f, 1f)) * size.width
              drawLine(gridColor, Offset(kx, 0f), Offset(kx, size.height), 1.4.dp.toPx())
              val yLNow = size.height * (1f - (a.omegaLower / wMax).toFloat().coerceIn(0f, 1f))
              val yUNow = size.height * (1f - (a.omegaUpper / wMax).toFloat().coerceIn(0f, 1f))
              drawCircle(accent, radius = 5.dp.toPx(), center = Offset(kx, yLNow))
              drawCircle(upperColor, radius = 5.dp.toPx(), center = Offset(kx, yUNow))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("ω−(k) lower branch", style = LabTokens.typography.microLabel, color = accent)
              Text("ω+(k) upper branch", style = LabTokens.typography.microLabel, color = colors.warning)
              Text("Dashed: uncoupled", style = LabTokens.typography.microLabel, color = colors.textMuted)
            }
          }
        }

        LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("LIVE ENERGY EXCHANGE (E_A + E_B = 1.00)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            val tick = controller.canvasTick.longValue
            val trackColor = colors.borderSubtle
            val barBColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                  contentDescription = "Animated energy bars showing periodic beating between coupled waveguides A and B"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val (eA, eB) = controller.engine.coupledEnergiesAt(p, controller.timeSeconds)
              val halfH = size.height * 0.36f
              drawRect(trackColor.copy(alpha = 0.3f), Offset(0f, 0f), Size(size.width, halfH))
              drawRect(accent, Offset(0f, 0f), Size(size.width * eA.toFloat().coerceIn(0f, 1f), halfH))
              val y2 = size.height - halfH
              drawRect(trackColor.copy(alpha = 0.3f), Offset(0f, y2), Size(size.width, halfH))
              drawRect(barBColor, Offset(0f, y2), Size(size.width * eB.toFloat().coerceIn(0f, 1f), halfH))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Mode A: ${String.format(Locale.US, "%.0f", uiState.energyA * 100.0)}%", style = LabTokens.typography.microLabel, color = accent)
              Text("Hybridization: ${String.format(Locale.US, "%.0f", a.hybridizationFactor * 100.0)}%", style = LabTokens.typography.microLabel, color = colors.textMuted)
              Text("Mode B: ${String.format(Locale.US, "%.0f", uiState.energyB * 100.0)}%", style = LabTokens.typography.microLabel, color = colors.warning)
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "ω− / ω+",
            value = "${String.format(Locale.US, "%.2f", a.omegaLower)}/${String.format(Locale.US, "%.2f", a.omegaUpper)}",
            unit = "",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "BEAT PERIOD",
            value = a.beatPeriodSeconds?.let { String.format(Locale.US, "%.2f", it) } ?: "∞",
            unit = if (a.beatPeriodSeconds != null) "s" else "",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("Coupling strength κ = ${String.format(Locale.US, "%.2f", p.couplingStrength)}", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.couplingStrength.toFloat(), onValueChange = { controller.setCouplingStrength(it.toDouble()) }, valueRange = 0f..2.5f, modifier = Modifier.testTag("w71_kappa_slider"))

            Text("Mode 2 speed v₂ = ${String.format(Locale.US, "%.2f", p.speed2)}", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.speed2.toFloat(), onValueChange = { controller.setSpeed2(it.toDouble()) }, valueRange = 0.6f..2.0f, modifier = Modifier.testTag("w71_speed2_slider"))

            Text("Wavenumber k = ${String.format(Locale.US, "%.2f", p.waveNumberK)}", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.waveNumberK.toFloat(), onValueChange = { controller.setWaveNumberK(it.toDouble()) }, valueRange = 0.5f..4.5f, modifier = Modifier.testTag("w71_k_slider"))
          }
        }

        LabEquationCard(
          label = "Coupled Wave Eigenmodes (W94)",
          formula = "ω±² = ½(ω₁² + ω₂² + 2κ) ± ½√((ω₁² − ω₂²)² + 4κ²)",
          explanation = "Linear coupling splits degenerate wave modes into symmetric (ω−) and antisymmetric (ω+) branches separated by an avoided-crossing gap Δω. Energy initialized in mode A periodically beats into mode B at efficiency 4κ²/(Δω₀² + 4κ²).",
          assumptions = "Two lossless linearly coupled 1D wave modes · fixed v₁ = 1.0.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }

    ShmPlaybackBar(
      playbackState = uiState.playbackState,
      onStart = { controller.start() },
      onPause = { controller.pause() },
      onResume = { controller.resume() },
      onReset = { controller.reset() },
    )
  }
}
