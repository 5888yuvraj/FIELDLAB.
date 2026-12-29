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
import androidx.compose.ui.geometry.Size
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
import com.example.physics.waves.SurfaceLiquidPreset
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlinx.coroutines.isActive

@Composable
fun SurfaceWavesContent(
  controller: SurfaceWavesController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val p = uiState.params
  val a = uiState.analysis
  val wlLogFrac = (ln(p.wavelengthMeters / 0.005) / ln(4000.0)).toFloat().coerceIn(0f, 1f)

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
      .testTag("w98_surface_waves_mode_content"),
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
                title = "Free Surface & Fluid Particle Orbits",
                subtitle = "${p.liquid.label} · kh = ${String.format(Locale.US, "%.2f", a.khProduct)}",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = String.format(Locale.US, "v_g/v_p = %.2f", a.vgOverVpRatio),
                kind = LabStatusKind.READY,
              )
            }

            val tick = controller.canvasTick.longValue
            val bedColor = colors.borderSubtle
            val orbitColor = colors.warning
            val waterFill = accent.copy(alpha = 0.16f)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(195.dp)
                .semantics {
                  contentDescription = "Animated water surface wave with subsurface elliptical fluid particle orbits flattening toward the seabed"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val surfY = 34.dp.toPx()
              val bedY = size.height - 14.dp.toPx()
              val waterH = (bedY - surfY).coerceAtLeast(1f)
              val maxR = 16.dp.toPx()

              // Draw wave profile + translucent fluid fill
              val surfPath = Path()
              val fillPath = Path()
              val nPts = 64
              for (i in 0..nPts) {
                val frac = i.toDouble() / nPts
                val x = (frac * size.width).toFloat()
                val z = cos(2.0 * PI * 2.0 * frac - controller.phaseRad).toFloat()
                val y = surfY - z * maxR
                if (i == 0) {
                  surfPath.moveTo(x, y)
                  fillPath.moveTo(x, bedY)
                  fillPath.lineTo(x, y)
                } else {
                  surfPath.lineTo(x, y)
                  fillPath.lineTo(x, y)
                }
              }
              fillPath.lineTo(size.width, bedY)
              fillPath.close()
              drawPath(fillPath, color = waterFill)
              drawPath(surfPath, color = accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
              drawLine(bedColor, Offset(0f, bedY), Offset(size.width, bedY), 2.5.dp.toPx())

              // Draw 4 depth layers of elliptical particle orbits
              val depthFracs = listOf(0.08, 0.36, 0.68, 0.96)
              val cols = 6
              depthFracs.forEach { dFrac ->
                val eqY = surfY + (dFrac * waterH).toFloat()
                val (axNorm, azNorm) = controller.engine.orbitSemiAxesNormalized(p, dFrac)
                val rx = (axNorm * maxR).toFloat().coerceAtLeast(1f)
                val rz = (azNorm * maxR).toFloat()
                for (c in 0 until cols) {
                  val xFrac = (c + 0.5) / cols
                  val eqX = (xFrac * size.width).toFloat()
                  drawOval(
                    color = orbitColor.copy(alpha = 0.28f),
                    topLeft = Offset(eqX - rx, eqY - rz.coerceAtLeast(0.5f)),
                    size = Size(rx * 2f, (rz * 2f).coerceAtLeast(1f)),
                    style = Stroke(width = 1.dp.toPx()),
                  )
                  val (dx, dz) = controller.engine.particleOffset(p, xFrac, dFrac, controller.phaseRad)
                  drawCircle(
                    color = orbitColor,
                    radius = 3.2.dp.toPx(),
                    center = Offset(eqX + dx.toFloat() * maxR, eqY - dz.toFloat() * maxR),
                  )
                }
              }
            }

            Text(a.regime.label, style = LabTokens.typography.microLabel, color = accent)
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "PHASE v_p",
            value = String.format(Locale.US, "%.2f", a.phaseVelocityMps),
            unit = "m/s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "GROUP v_g",
            value = String.format(Locale.US, "%.2f", a.groupVelocityMps),
            unit = "m/s",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "MIN λ_m",
            value = String.format(Locale.US, "%.1f", a.minSpeedWavelengthM * 100.0),
            unit = "cm",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("FLUID MEDIUM", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              SurfaceLiquidPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.shortLabel,
                  selected = p.liquid == preset,
                  accentColor = accent,
                  onClick = { controller.setLiquid(preset) },
                  testTag = "w98_liquid_${preset.name.lowercase()}",
                )
              }
            }

            val wlStr = if (p.wavelengthMeters < 0.1) {
              "${String.format(Locale.US, "%.1f", p.wavelengthMeters * 100.0)} cm"
            } else {
              "${String.format(Locale.US, "%.2f", p.wavelengthMeters)} m"
            }
            Text("Wavelength λ = $wlStr", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(
              value = wlLogFrac,
              onValueChange = { controller.setWavelengthLogFraction(it.toDouble()) },
              valueRange = 0f..1f,
              modifier = Modifier.testTag("w98_lambda_slider"),
            )

            Text("Water depth h = ${String.format(Locale.US, "%.2f", p.depthMeters)} m", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(
              value = p.depthMeters.toFloat(),
              onValueChange = { controller.setDepthMeters(it.toDouble()) },
              valueRange = 0.05f..10.0f,
              modifier = Modifier.testTag("w98_depth_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Capillary–Gravity Finite-Depth Dispersion (W98)",
          formula = "ω² = (gk + (σ/ρ)k³) tanh(kh)  ·  λ_m = 2π√(σ/ρg)",
          explanation = "Surface tension drives tiny ripples faster than long gravity waves near λ < λ_m (v_g ≈ 1.5 v_p). Long shallow waves become non-dispersive (v_g ≈ v_p = √gh) with flat horizontal seabed orbits.",
          assumptions = "Linear incompressible inviscid irrotational Airy wave theory · flat bed.",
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
