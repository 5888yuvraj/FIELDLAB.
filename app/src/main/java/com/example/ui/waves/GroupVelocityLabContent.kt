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
import com.example.physics.waves.DispersionModel
import com.example.physics.waves.DispersionRegime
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
fun GroupVelocityContent(
  controller: GroupVelocityController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)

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
      .testTag("w41_group_velocity_mode_content"),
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
                title = uiState.params.model.label,
                subtitle = uiState.params.model.equation,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = when (uiState.analysis.regime) {
                  DispersionRegime.NON_DISPERSIVE -> "v_g = v_p"
                  DispersionRegime.NORMAL -> "v_g < v_p"
                  DispersionRegime.ANOMALOUS -> "v_g > v_p"
                  DispersionRegime.BACKWARD -> "v_g < 0"
                },
                kind = when (uiState.analysis.regime) {
                  DispersionRegime.NON_DISPERSIVE -> LabStatusKind.READY
                  DispersionRegime.NORMAL -> LabStatusKind.INFO
                  DispersionRegime.ANOMALOUS -> LabStatusKind.WARNING
                  DispersionRegime.BACKWARD -> LabStatusKind.ERROR
                },
              )
            }

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val vpColor = colors.success
            val vgColor = colors.warning
            val windowWidth = 28.0
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .semantics { contentDescription = "Animated two-wave group comparing carrier crest velocity vp with envelope velocity vg" },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val midY = h / 2f
              val scaleY = h * 0.36f
              val steps = 200

              drawLine(dividerColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 2f)

              val upperEnv = Path()
              val lowerEnv = Path()
              val wave = Path()
              for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val xM = frac * windowWidth
                val px = frac * w
                val env = kotlin.math.abs(controller.engine.envelopeAt(xM)).toFloat() * scaleY
                val y = controller.engine.waveGroupAt(xM).toFloat() * scaleY
                if (i == 0) {
                  upperEnv.moveTo(px, midY - env)
                  lowerEnv.moveTo(px, midY + env)
                  wave.moveTo(px, midY - y)
                } else {
                  upperEnv.lineTo(px, midY - env)
                  lowerEnv.lineTo(px, midY + env)
                  wave.lineTo(px, midY - y)
                }
              }
              val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
              drawPath(upperEnv, vgColor, style = Stroke(width = 2.5f, pathEffect = dash))
              drawPath(lowerEnv, vgColor, style = Stroke(width = 2.5f, pathEffect = dash))
              drawPath(wave, accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

              // Tracked carrier crest marker (v_p) and envelope peak marker (v_g)
              val xP = controller.engine.wrappedMarkerX(uiState.analysis.phaseVelocityMps, 0.0, windowWidth)
              val xG = controller.engine.wrappedMarkerX(uiState.analysis.groupVelocityMps, 0.0, windowWidth)
              drawCircle(vpColor, radius = 9f, center = Offset(((xP / windowWidth) * w).toFloat(), midY - scaleY - 6f))
              drawCircle(vgColor, radius = 9f, center = Offset(((xG / windowWidth) * w).toFloat(), midY + scaleY + 6f))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("● Carrier crest (v_p)", style = LabTokens.typography.microLabel, color = vpColor)
              Text("● Envelope peak (v_g)", style = LabTokens.typography.microLabel, color = vgColor)
            }

            // Dispersion curve ω(k) showing secant slope vs tangent slope
            Text("DISPERSION CURVE ω(k)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .semantics { contentDescription = "Dispersion relation plot of angular frequency versus wavenumber" },
            ) {
              val kMax = 6.2
              val omegaSamples = (1..80).map { controller.engine.omegaAt(it * kMax / 80.0) }
              val maxOmega = (omegaSamples.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
              val curve = Path()
              omegaSamples.forEachIndexed { idx, om ->
                val x = ((idx + 1) / 80f) * size.width
                val y = size.height - ((om / maxOmega) * (size.height - 12f)).toFloat() - 4f
                if (idx == 0) curve.moveTo(x, y) else curve.lineTo(x, y)
              }
              drawLine(dividerColor, Offset(0f, size.height - 4f), Offset(size.width, size.height - 4f), strokeWidth = 2f)
              drawPath(curve, accent, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

              val k0 = uiState.params.wavenumberK
              val om0 = uiState.analysis.omegaRadPerS
              val p0 = Offset(((k0 / kMax) * size.width).toFloat(), size.height - ((om0 / maxOmega) * (size.height - 12f)).toFloat() - 4f)
              // Chord from origin showing v_p = ω/k
              drawLine(vpColor.copy(alpha = 0.8f), Offset(0f, size.height - 4f), p0, strokeWidth = 2.5f)
              // Dot at operating point
              drawCircle(vgColor, radius = 8f, center = p0)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "PHASE v_p",
            value = String.format(Locale.US, "%.2f", uiState.analysis.phaseVelocityMps),
            unit = "m/s",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "GROUP v_g",
            value = String.format(Locale.US, "%.2f", uiState.analysis.groupVelocityMps),
            unit = "m/s",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "Δω / Δk",
            value = String.format(Locale.US, "%.2f", uiState.analysis.secantGroupVelocityMps),
            unit = "m/s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("DISPERSION MODEL", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              DispersionModel.entries.forEach { model ->
                LabPresetChip(
                  label = model.shortLabel,
                  selected = uiState.params.model == model,
                  accentColor = accent,
                  onClick = { controller.setModel(model) },
                  testTag = "w41_model_${model.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Wavenumber k₀ = ${String.format(Locale.US, "%.2f", uiState.params.wavenumberK)} rad/m (λ = ${String.format(Locale.US, "%.2f", uiState.analysis.wavelengthMeters)} m)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.wavenumberK.toFloat(),
              onValueChange = { controller.setWavenumberK(it.toDouble()) },
              valueRange = 0.6f..(if (uiState.params.model == DispersionModel.BACKWARD_ENVELOPE) 4.8f else 6.0f),
              modifier = Modifier.testTag("w41_k_slider"),
            )

            Text(
              text = "Pair half-spread Δk = ${String.format(Locale.US, "%.2f", uiState.params.deltaK)} rad/m · v_g/v_p = ${String.format(Locale.US, "%.2f", uiState.analysis.ratioVgOverVp)}",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.deltaK.toFloat(),
              onValueChange = { controller.setDeltaK(it.toDouble()) },
              valueRange = 0.08f..0.70f,
            )
          }
        }

        LabEquationCard(
          label = "Phase vs. Group Velocity (W60)",
          formula = "v_p = ω(k) / k,   v_g = dω / dk ≈ Δω / Δk",
          explanation = "Individual crests move at the secant slope v_p from the origin to ω(k₀). The wave envelope (and energy transport in transparent media) moves at the local tangent slope v_g = dω/dk.",
          assumptions = "Two-wave beat analogy · weakly dispersive lossless band.",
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
