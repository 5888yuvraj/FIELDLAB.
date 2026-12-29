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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.EmMediumPreset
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
import kotlinx.coroutines.isActive

@Composable
fun EmWaveFundamentalsContent(
  controller: EmWaveFundamentalsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)
  val p = uiState.params
  val a = uiState.analysis
  val (wlVal, wlUnit) = controller.engine.formatWavelength(a.wavelengthMeters)

  LaunchedEffect(controller) {
    controller.onFrameLoopStarted()
    try {
      while (isActive) {
        withFrameNanos { frameTimeNanos -> controller.onAnimationFrame(frameTimeNanos) }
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
      .testTag("w95_em_wave_mode_content"),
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
                title = "Orthogonal E ⊥ B ⊥ k Plane Wave",
                subtitle = "${p.medium.label} · n = ${String.format(Locale.US, "%.2f", a.refractiveIndex)}",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(label = a.bandLabel, kind = LabStatusKind.READY)
            }

            val tick = controller.canvasTick.longValue
            val axisColor = colors.borderSubtle
            val bColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(195.dp)
                .semantics {
                  contentDescription = "Animated electromagnetic plane wave with orthogonal electric field E, magnetic field B, and Poynting energy flux"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val midY = size.height * 0.56f
              val startX = 16.dp.toPx()
              val endX = size.width - 16.dp.toPx()
              val spanX = (endX - startX).coerceAtLeast(1f)
              val eAmp = size.height * 0.34f
              val bTiltX = size.height * 0.14f
              val bTiltY = size.height * 0.16f

              // Propagation axis x
              drawLine(axisColor, Offset(startX, midY), Offset(endX, midY), 1.4.dp.toPx())

              val ePath = Path()
              val bPath = Path()
              val nPts = 64
              for (i in 0..nPts) {
                val frac = i.toDouble() / nPts
                val (e, b, _) = controller.engine.normalizedFieldsAt(frac, controller.phaseRad)
                val x = startX + (frac * spanX).toFloat()
                val ey = midY - (e.toFloat() * eAmp)
                val bx = x + (b.toFloat() * bTiltX)
                val by = midY + (b.toFloat() * bTiltY)
                if (i == 0) {
                  ePath.moveTo(x, ey)
                  bPath.moveTo(bx, by)
                } else {
                  ePath.lineTo(x, ey)
                  bPath.lineTo(bx, by)
                }
                if (i % 4 == 0) {
                  drawLine(emAccent.copy(alpha = 0.55f), Offset(x, midY), Offset(x, ey), 1.2.dp.toPx())
                  drawLine(bColor.copy(alpha = 0.55f), Offset(x, midY), Offset(bx, by), 1.2.dp.toPx())
                }
              }
              drawPath(ePath, color = emAccent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
              drawPath(bPath, color = bColor, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("E(x,t) vertical", style = LabTokens.typography.microLabel, color = emAccent)
              Text("B(x,t) oblique (⊥ E)", style = LabTokens.typography.microLabel, color = colors.warning)
              Text("u_E = u_B equipartition", style = LabTokens.typography.microLabel, color = accent)
            }
          }
        }

        LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("POYNTING ENERGY FLUX S(x,t) = (E × B) / μ  (≥ 0, 2× FREQUENCY)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            val tick = controller.canvasTick.longValue
            val baseColor = colors.borderSubtle
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .semantics {
                  contentDescription = "Instantaneous Poynting vector energy flux wave oscillating at twice the field frequency"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val baseY = size.height - 6.dp.toPx()
              drawLine(baseColor, Offset(0f, baseY), Offset(size.width, baseY), 1.dp.toPx())
              val sPath = Path()
              val fill = Path()
              val nPts = 64
              for (i in 0..nPts) {
                val frac = i.toDouble() / nPts
                val (_, _, s) = controller.engine.normalizedFieldsAt(frac, controller.phaseRad)
                val x = (frac * size.width).toFloat()
                val y = baseY - (s.toFloat() * (size.height - 14.dp.toPx()))
                if (i == 0) {
                  sPath.moveTo(x, y)
                  fill.moveTo(x, baseY)
                  fill.lineTo(x, y)
                } else {
                  sPath.lineTo(x, y)
                  fill.lineTo(x, y)
                }
              }
              fill.lineTo(size.width, baseY)
              fill.close()
              drawPath(fill, color = accent.copy(alpha = 0.22f))
              drawPath(sPath, color = accent, style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round))
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "SPEED v",
            value = String.format(Locale.US, "%.2f", a.phaseSpeedMps / 1e8),
            unit = "×10⁸ m/s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "IMPEDANCE η",
            value = String.format(Locale.US, "%.0f", a.waveImpedanceOhm),
            unit = "Ω",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "WAVELENGTH",
            value = wlVal,
            unit = wlUnit,
            accentColor = emAccent,
            modifier = Modifier.weight(1f),
          )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "B₀ = E₀ / v",
            value = String.format(Locale.US, "%.2f", a.magneticAmplitudeTesla * 1e6),
            unit = "µT",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "IRRADIANCE I",
            value = String.format(Locale.US, "%.1f", a.timeAveragedIntensityWPerM2),
            unit = "W/m²",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "RAD. PRESS.",
            value = String.format(Locale.US, "%.2e", a.radiationPressurePa),
            unit = "Pa",
            accentColor = emAccent,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("DIELECTRIC / MAGNETIC MEDIUM", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              EmMediumPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.shortLabel,
                  selected = p.medium == preset,
                  accentColor = accent,
                  onClick = { controller.setMedium(preset) },
                  testTag = "w95_medium_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              "Electric amplitude E₀ = ${String.format(Locale.US, "%.0f", p.electricAmplitudeVPerM)} V/m",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.electricAmplitudeVPerM.toFloat(),
              onValueChange = { controller.setElectricAmplitude(it.toDouble()) },
              valueRange = 10f..1000f,
              modifier = Modifier.testTag("w95_e0_slider"),
            )

            Text(
              "Frequency exponent log₁₀(f / Hz) = ${String.format(Locale.US, "%.2f", p.log10FrequencyHz)} (${a.bandLabel})",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.log10FrequencyHz.toFloat(),
              onValueChange = { controller.setLog10Frequency(it.toDouble()) },
              valueRange = 5f..19f,
              modifier = Modifier.testTag("w95_freq_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Maxwell Plane Wave & Poynting Flux (W95)",
          formula = "v = 1/√(με),  η = √(μ/ε),  E₀/B₀ = v,  I = ½ E₀B₀/μ",
          explanation = "In lossless isotropic media, oscillating E and B fields propagate in phase perpendicular to each other and to k. Electric and magnetic average energy densities stay equal (u_E = u_B), and energy flows strictly forward via S = (E × B)/μ.",
          assumptions = "Non-dispersive linear homogeneous isotropic medium · zero conductivity (σ = 0).",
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
