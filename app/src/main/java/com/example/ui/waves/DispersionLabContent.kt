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
import androidx.compose.ui.graphics.Color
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
import com.example.physics.waves.DispersionMaterial
import com.example.physics.waves.DispersionParameters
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
import kotlin.math.sin
import kotlinx.coroutines.isActive

@Composable
fun DispersionContent(
  controller: DispersionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val redColor = Color(0xFFEF4444)
  val greenColor = Color(0xFF22C55E)
  val violetColor = Color(0xFFA855F7)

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
      .testTag("w43_dispersion_mode_content"),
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
                title = uiState.params.material.label,
                subtitle = "Cauchy dispersion: n(λ) = A + B/λ²",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = uiState.analysis.abbeNumber?.let { "V_d ${String.format(Locale.US, "%.1f", it)}" } ?: "Non-disp.",
                kind = if (uiState.analysis.abbeNumber == null) LabStatusKind.READY else LabStatusKind.INFO,
              )
            }

            // Chromatic refraction fan
            val dividerColor = colors.divider
            val whiteBeam = colors.textPrimary
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(155.dp)
                .semantics {
                  contentDescription = "Chromatic refraction fan separating white light into red, green, and violet rays inside the selected medium"
                },
            ) {
              val w = size.width
              val h = size.height
              val interfaceY = h * 0.42f
              val hit = Offset(w * 0.44f, interfaceY)
              val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

              // Material slab tint below interface
              drawRect(
                color = accent.copy(alpha = 0.08f),
                topLeft = Offset(0f, interfaceY),
                size = androidx.compose.ui.geometry.Size(w, h - interfaceY),
              )
              drawLine(dividerColor, Offset(0f, interfaceY), Offset(w, interfaceY), strokeWidth = 2.5f)
              drawLine(dividerColor, Offset(hit.x, 8f), Offset(hit.x, h - 8f), strokeWidth = 1.5f, pathEffect = dash)

              // Incident white beam
              val incRad = uiState.params.incidentAngleDeg * PI / 180.0
              val incLen = h * 0.48f
              val startPt = Offset(
                hit.x - (incLen * sin(incRad)).toFloat(),
                hit.y - (incLen * cos(incRad)).toFloat(),
              )
              drawLine(whiteBeam, startPt, hit, strokeWidth = 4.5f, cap = StrokeCap.Round)

              // Refracted R, G, V rays
              val rayLen = h * 0.65f
              listOf(
                uiState.analysis.redState to redColor,
                uiState.analysis.greenState to greenColor,
                uiState.analysis.violetState to violetColor,
              ).forEach { (state, color) ->
                val rad = state.refractedAngleDeg * PI / 180.0
                val endPt = Offset(
                  hit.x + (rayLen * sin(rad)).toFloat(),
                  hit.y + (rayLen * cos(rad)).toFloat(),
                )
                drawLine(color, hit, endPt, strokeWidth = 3.5f, cap = StrokeCap.Round)
              }
            }

            // Animated R/G/V phase-velocity race inside medium
            Text("WAVELENGTH SPEED RACE INSIDE MEDIUM (v_p = c / n(λ))", style = LabTokens.typography.microLabel, color = colors.textMuted)
            val tick = controller.canvasTick.longValue
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .semantics {
                  contentDescription = "Animated crest race comparing red, green, and violet phase speeds inside the dispersive material"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val lanes = listOf(
                DispersionParameters.LAMBDA_RED_NM to redColor,
                DispersionParameters.LAMBDA_GREEN_NM to greenColor,
                DispersionParameters.LAMBDA_VIOLET_NM to violetColor,
              )
              lanes.forEachIndexed { idx, (lambdaNm, color) ->
                val cy = h * ((idx + 0.5f) / 3f)
                drawLine(dividerColor.copy(alpha = 0.6f), Offset(0f, cy), Offset(w, cy), strokeWidth = 1.5f)
                val pos = controller.engine.normalizedCrestPosition(lambdaNm)
                drawCircle(color, radius = 8f, center = Offset((pos * w).toFloat(), cy))
              }
            }

            // Cauchy curve n(λ)
            Text("REFRACTIVE INDEX CURVE n(λ)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .semantics { contentDescription = "Cauchy dispersion curve plotting refractive index versus wavelength from 400 to 700 nm" },
            ) {
              val samples = (0..60).map { 400.0 + it * 5.0 }
              val nVals = samples.map { controller.engine.refractiveIndexAt(it) }
              val minN = (nVals.minOrNull() ?: 1.4) - 0.015
              val maxN = (nVals.maxOrNull() ?: 1.6) + 0.015
              val span = (maxN - minN).coerceAtLeast(0.03)
              val curve = Path()
              nVals.forEachIndexed { i, n ->
                val x = (i / 60f) * size.width
                val y = size.height - (((n - minN) / span) * (size.height - 12f)).toFloat() - 6f
                if (i == 0) curve.moveTo(x, y) else curve.lineTo(x, y)
              }
              drawPath(curve, accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

              val probeX = (((uiState.params.probeWavelengthNm - 400.0) / 300.0) * size.width).toFloat()
              val probeY = size.height - (((uiState.analysis.probeState.refractiveIndex - minN) / span) * (size.height - 12f)).toFloat() - 6f
              drawCircle(colors.warning, radius = 8f, center = Offset(probeX, probeY))
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "FAN Δθ (R−V)",
            value = String.format(Locale.US, "%.2f", uiState.analysis.angularSpreadDeg),
            unit = "deg",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "n(PROBE)",
            value = String.format(Locale.US, "%.4f", uiState.analysis.probeState.refractiveIndex),
            unit = "n",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "GROUP n_g",
            value = String.format(Locale.US, "%.4f", uiState.analysis.probeState.groupIndex),
            unit = "n_g",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("OPTICAL MATERIAL", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              DispersionMaterial.entries.forEach { material ->
                LabPresetChip(
                  label = material.shortLabel,
                  selected = uiState.params.material == material,
                  accentColor = accent,
                  onClick = { controller.setMaterial(material) },
                  testTag = "w43_mat_${material.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Incident angle θ₁ = ${String.format(Locale.US, "%.0f", uiState.params.incidentAngleDeg)}° (R ${String.format(Locale.US, "%.1f", uiState.analysis.redState.refractedAngleDeg)}° · V ${String.format(Locale.US, "%.1f", uiState.analysis.violetState.refractedAngleDeg)}°)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.incidentAngleDeg.toFloat(),
              onValueChange = { controller.setIncidentAngleDeg(it.toDouble()) },
              valueRange = 5f..80f,
              modifier = Modifier.testTag("w43_angle_slider"),
            )

            Text(
              text = "Probe wavelength λ = ${String.format(Locale.US, "%.0f", uiState.params.probeWavelengthNm)} nm (v_p = ${String.format(Locale.US, "%.3f", uiState.analysis.probeState.phaseVelocityMps / 1e8)}×10⁸ m/s)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.probeWavelengthNm.toFloat(),
              onValueChange = { controller.setProbeWavelengthNm(it.toDouble()) },
              valueRange = 400f..700f,
              modifier = Modifier.testTag("w43_lambda_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Chromatic Dispersion (W62)",
          formula = "n(λ) = A + B/λ²,   n_g = n − λ dn/dλ,   V_d = (n_d − 1)/(n_F − n_C)",
          explanation = "In normal dispersion (dn/dλ < 0), shorter violet wavelengths see a larger refractive index, travel more slowly, and refract more strongly toward the normal than red light. Lower Abbe number V_d means stronger dispersion.",
          assumptions = "Transparent dielectric Cauchy model (400–700 nm) · air incidence n₁ = 1.00.",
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
