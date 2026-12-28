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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.SoundSourcePreset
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
import kotlinx.coroutines.isActive

@Composable
fun SoundIntensityContent(
  controller: SoundIntensityController,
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
      .testTag("w45_sound_intensity_mode_content"),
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
                title = uiState.analysis.hearingCategory,
                subtitle = "I = P / (4πr²)  ·  L = 10 log₁₀(I / I₀)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "${String.format(Locale.US, "%.1f", uiState.analysis.totalLevelDb)} dB",
                kind = when {
                  uiState.analysis.exceedsPainThreshold -> LabStatusKind.ERROR
                  uiState.analysis.totalLevelDb >= 85.0 -> LabStatusKind.WARNING
                  else -> LabStatusKind.INFO
                },
              )
            }

            val tick = controller.canvasTick.longValue
            val dividerColor = colors.divider
            val warnColor = colors.warning
            val errColor = colors.error
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .semantics {
                  contentDescription = "Spherical wavefront spreading rings and listener distance marker demonstrating inverse-square intensity attenuation"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val w = size.width
              val h = size.height
              val center = Offset(w * 0.16f, h * 0.5f)
              val maxR = w * 0.78f
              val phase = ((controller.engine.timeSeconds * 0.65) % 1.0).toFloat()

              for (ring in 0 until 5) {
                val frac = ((ring / 5f) + phase / 5f) % 1f
                val radius = (frac * maxR).coerceAtLeast(6f)
                val alpha = (1f - frac).coerceIn(0.08f, 0.85f)
                drawCircle(
                  color = accent.copy(alpha = alpha * 0.8f),
                  radius = radius,
                  center = center,
                  style = Stroke(width = 3f),
                )
              }
              drawCircle(accent, radius = 9f, center = center)

              // Listener marker mapped smoothly from 0.5..40 m
              val distFrac = ((uiState.params.distanceMeters - 0.5) / 39.5).toFloat().coerceIn(0.04f, 0.96f)
              val listener = Offset(center.x + distFrac * (maxR - 12f), center.y)
              drawLine(dividerColor, center, listener, strokeWidth = 2f)
              drawCircle(warnColor, radius = 9f, center = listener)
            }

            // Logarithmic dB scale meter (0..140 dB)
            Text("DECIBEL LEVEL METER (0 → 140 dB · 130 dB PAIN THRESHOLD)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .semantics { contentDescription = "Logarithmic decibel bar meter from 0 to 140 decibels" },
            ) {
              val h = size.height
              val fillFrac = (uiState.analysis.totalLevelDb / 140.0).toFloat().coerceIn(0f, 1f)
              val fillColor = when {
                uiState.analysis.exceedsPainThreshold -> errColor
                uiState.analysis.totalLevelDb >= 85.0 -> warnColor
                else -> accent
              }
              drawRect(dividerColor.copy(alpha = 0.5f), topLeft = Offset.Zero, size = Size(size.width, h * 0.6f))
              drawRect(fillColor, topLeft = Offset.Zero, size = Size(size.width * fillFrac, h * 0.6f))
              val painX = size.width * (130f / 140f)
              drawLine(errColor, Offset(painX, 0f), Offset(painX, h), strokeWidth = 3f)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "LEVEL L_I",
            value = String.format(Locale.US, "%.1f", uiState.analysis.totalLevelDb),
            unit = "dB",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "INTENSITY I",
            value = String.format(Locale.US, "%.1e", uiState.analysis.totalIntensityWPerM2),
            unit = "W/m²",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "LOUDNESS*",
            value = String.format(Locale.US, "%.1f", uiState.analysis.perceivedLoudnessSones),
            unit = "sones",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("SOUND SOURCE PRESET", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              SoundSourcePreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.shortLabel,
                  selected = uiState.activePreset == preset,
                  accentColor = accent,
                  onClick = { controller.selectPreset(preset) },
                  testTag = "w45_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text("IDENTICAL INCOHERENT SOURCES (+${String.format(Locale.US, "%.1f", uiState.analysis.multiSourceGainDb)} dB)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
              listOf(1, 2, 4, 10).forEach { count ->
                LabPresetChip(
                  label = "${count}×",
                  selected = uiState.params.sourceCount == count,
                  accentColor = accent,
                  onClick = { controller.setSourceCount(count) },
                  testTag = "w45_sources_$count",
                )
              }
            }

            Text(
              text = "Source power P = ${String.format(Locale.US, "%.2e", uiState.params.sourcePowerWatts)} W",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = log10(uiState.params.sourcePowerWatts).toFloat().coerceIn(-9f, 4f),
              onValueChange = { controller.setPowerLog10(it.toDouble()) },
              valueRange = -9f..4f,
              modifier = Modifier.testTag("w45_power_slider"),
            )

            Text(
              text = "Distance r = ${String.format(Locale.US, "%.1f", uiState.params.distanceMeters)} m · at 2r: ${String.format(Locale.US, "%.1f", uiState.analysis.levelAtDoubleDistanceDb)} dB (−6.0 dB)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.params.distanceMeters.toFloat(),
              onValueChange = { controller.setDistanceMeters(it.toDouble()) },
              valueRange = 0.5f..40.0f,
              modifier = Modifier.testTag("w45_distance_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Sound Intensity & Loudness (W65)",
          formula = "I = P / (4πr²),   L_I = 10 log₁₀(I / 10⁻¹²),   S ≈ 2^((L − 40)/10)",
          explanation = "Doubling distance in a free field quarters intensity (−6.02 dB). Doubling identical incoherent sources doubles intensity (+3.01 dB). *Perceived loudness in sones uses the +10 dB ≈ 2× psychoacoustic rule of thumb at 1 kHz.",
          assumptions = "Lossless isotropic point source · incoherent summation · 1 kHz loudness approximation.",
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
