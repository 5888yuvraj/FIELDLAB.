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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.MachRegime
import com.example.physics.waves.SonicBoomPreset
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
import kotlin.math.abs
import kotlin.math.tan
import kotlinx.coroutines.isActive

@Composable
fun SonicBoomContent(
  controller: SonicBoomController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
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
      .testTag("w54_sonic_boom_mode_content"),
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
                title = "Mach Cone & Shock Envelope",
                subtitle = "sin(α) = c / v_s = 1 / M",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = a.regime.label,
                kind = when (a.regime) {
                  MachRegime.SUBSONIC -> LabStatusKind.INFO
                  MachRegime.TRANSONIC -> LabStatusKind.WARNING
                  MachRegime.SUPERSONIC -> LabStatusKind.ERROR
                },
              )
            }

            val tick = controller.canvasTick.longValue
            val shockColor = colors.error
            val srcColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(185.dp)
                .semantics {
                  contentDescription = "Wavefront envelope rings showing Mach cone tangent shock lines when aircraft speed exceeds Mach 1"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val cy = h * 0.5f
              val scale = w * 0.45f
              val (srcNorm, rings) = controller.engine.wavefrontEnvelopeSnapshot()
              val noseX = w * 0.5f + (srcNorm * scale).toFloat()

              rings.forEachIndexed { idx, (cxNorm, rNorm) ->
                val alpha = (0.20f + 0.55f * ((idx + 1f) / rings.size)).coerceIn(0.18f, 0.78f)
                drawCircle(
                  color = accent.copy(alpha = alpha),
                  radius = (rNorm * scale).toFloat(),
                  center = Offset(w * 0.5f + (cxNorm * scale).toFloat(), cy),
                  style = Stroke(width = 2.1f),
                )
              }

              // Draw Mach cone tangent rays when supersonic.
              a.machHalfAngleDeg?.let { angleDeg ->
                val slope = tan(angleDeg * PI / 180.0).toFloat()
                val backLen = w
                drawLine(
                  color = shockColor,
                  start = Offset(noseX, cy),
                  end = Offset(noseX - backLen, cy - backLen * slope),
                  strokeWidth = 3.8f,
                )
                drawLine(
                  color = shockColor,
                  start = Offset(noseX, cy),
                  end = Offset(noseX - backLen, cy + backLen * slope),
                  strokeWidth = 3.8f,
                )
              }
              drawCircle(srcColor, radius = 8.5f, center = Offset(noseX, cy))
            }

            // N-wave pressure signature preview
            val dividerColor = colors.divider
            val waveColor = if (a.hasMachCone) colors.error else colors.textMuted
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .semantics {
                  contentDescription = "N-wave acoustic overpressure signature showing bow shock and tail shock"
                },
            ) {
              val w = size.width
              val h = size.height
              val mid = h * 0.5f
              drawLine(dividerColor, Offset(0f, mid), Offset(w, mid), strokeWidth = 1.2f)
              val path = Path()
              val amp = (h * 0.38f) * (if (a.hasMachCone) 1f else 0.2f)
              val steps = 120
              for (i in 0..steps) {
                val u = -1.0 + 2.0 * i / steps
                val p = controller.engine.nWavePressure(u)
                val x = (i.toFloat() / steps) * w
                val y = mid - (p * amp).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
              }
              drawPath(path, color = waveColor, style = Stroke(width = 2.6f))
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "CONE ANGLE α",
            value = a.machHalfAngleDeg?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
            unit = if (a.hasMachCone) "deg" else "",
            accentColor = if (a.hasMachCone) colors.error else colors.textMuted,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "BOOM DELAY",
            value = a.boomDelaySeconds?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
            unit = if (a.hasMachCone) "s" else "",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "SPEED",
            value = String.format(Locale.US, "%.0f", a.sourceSpeedMps),
            unit = "m/s",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("FLIGHT PRESETS", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              SonicBoomPreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = abs(uiState.params.machNumber - preset.mach) < 0.03,
                  accentColor = accent,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w54_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Mach number M = ${String.format(Locale.US, "%.2f", uiState.params.machNumber)}",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.machNumber.toFloat(),
              onValueChange = { controller.setMachNumber(it.toDouble()) },
              valueRange = 0.5f..3.6f,
              modifier = Modifier.testTag("w54_mach_slider"),
            )

            Text(
              text = "Altitude h = ${String.format(Locale.US, "%.0f", uiState.params.altitudeMeters)} m",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.altitudeMeters.toFloat(),
              onValueChange = { controller.setAltitudeMeters(it.toDouble()) },
              valueRange = 500f..18_000f,
              modifier = Modifier.testTag("w54_altitude_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Mach Cone & Sonic Boom Delay (W75)",
          formula = "sin(α) = 1 / M,   Δt = h √(M² − 1) / v_s",
          explanation = "Above Mach 1, spherical pressure waves pile up constructively along a conical shock front trailing the aircraft. The sharp N-wave pressure jump causes the audible double-thump boom after the aircraft has already passed overhead.",
          assumptions = "Steady level flight · uniform sound speed c = 340 m/s · ideal weak shock envelope.",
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
