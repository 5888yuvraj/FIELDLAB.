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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.MultiDModeKind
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
fun MultiDSuperpositionContent(
  controller: MultiDSuperpositionController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val p = uiState.params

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
      .testTag("w66_multi_d_mode_content"),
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
                title = p.kind.label,
                subtitle = "2D scalar wavefield z(x, y, t)",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = "${String.format(Locale.US, "%.0f", uiState.nodalFraction * 100.0)}% Nodal",
                kind = LabStatusKind.READY,
              )
            }

            val tick = controller.canvasTick.longValue
            val posColor = accent
            val negColor = colors.warning
            val nodeColor = colors.surface
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .semantics {
                  contentDescription = "Two-dimensional wave interference and nodal pattern heatmap"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val gridN = 32
              val cellW = size.width / gridN
              val cellH = size.height / gridN
              val phase = controller.phaseRad
              for (iy in 0 until gridN) {
                val v = (iy + 0.5) / gridN
                for (ix in 0 until gridN) {
                  val u = (ix + 0.5) / gridN
                  val z = controller.engine.sample(p, u, v, phase).toFloat()
                  val cellColor = when {
                    kotlin.math.abs(z) < 0.08f -> nodeColor
                    z > 0f -> posColor.copy(alpha = (z * 0.92f).coerceIn(0.08f, 0.95f))
                    else -> negColor.copy(alpha = (-z * 0.92f).coerceIn(0.08f, 0.95f))
                  }
                  drawRect(
                    color = cellColor,
                    topLeft = Offset(ix * cellW, iy * cellH),
                    size = Size(cellW + 0.5f, cellH + 0.5f),
                  )
                }
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("Crest (+z)", style = LabTokens.typography.microLabel, color = accent)
              Text("Trough (−z)", style = LabTokens.typography.microLabel, color = colors.warning)
              Text("Nodal lines (z≈0)", style = LabTokens.typography.microLabel, color = colors.textMuted)
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "PATTERN",
            value = p.kind.shortLabel,
            unit = "",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = if (p.kind == MultiDModeKind.OBLIQUE_PLANES) "ANGLE θ" else "MODE (m,n)",
            value = if (p.kind == MultiDModeKind.OBLIQUE_PLANES) String.format(Locale.US, "%.0f", p.crossingAngleDeg) else "${p.modeM},${p.modeN}",
            unit = if (p.kind == MultiDModeKind.OBLIQUE_PLANES) "deg" else "",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("2D SUPERPOSITION REGIME", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              MultiDModeKind.entries.forEach { kind ->
                LabPresetChip(
                  label = kind.shortLabel,
                  selected = p.kind == kind,
                  accentColor = accent,
                  onClick = { controller.setKind(kind) },
                  testTag = "w66_kind_${kind.name.lowercase()}",
                )
              }
            }

            if (p.kind == MultiDModeKind.OBLIQUE_PLANES) {
              Text("Crossing angle θ = ${String.format(Locale.US, "%.0f", p.crossingAngleDeg)}°", style = LabTokens.typography.label, color = colors.textPrimary)
              Slider(value = p.crossingAngleDeg.toFloat(), onValueChange = { controller.setCrossingAngleDeg(it.toDouble()) }, valueRange = 10f..170f, modifier = Modifier.testTag("w66_angle_slider"))
            } else if (p.kind == MultiDModeKind.MEMBRANE_MODE || p.kind == MultiDModeKind.CHLADNI_MIX) {
              Text("Mode index m = ${p.modeM}", style = LabTokens.typography.label, color = colors.textPrimary)
              Slider(value = p.modeM.toFloat(), onValueChange = { controller.setModeM(it.toInt().coerceIn(1, 6)) }, valueRange = 1f..6f, steps = 4, modifier = Modifier.testTag("w66_m_slider"))
              Text("Mode index n = ${p.modeN}", style = LabTokens.typography.label, color = colors.textPrimary)
              Slider(value = p.modeN.toFloat(), onValueChange = { controller.setModeN(it.toInt().coerceIn(1, 6)) }, valueRange = 1f..6f, steps = 4, modifier = Modifier.testTag("w66_n_slider"))
            }
          }
        }

        LabEquationCard(
          label = "2D Wave Superposition & Chladni Modes (W89)",
          formula = "z(x,y,t) = Σ Aᵢ cos(kᵢ·r − ωt)  ·  sin(mπx)sin(nπy)",
          explanation = "In two dimensions, crossing plane waves form spatial interference lattices while square membranes and Chladni plates lock into curved nodal lines (z = 0) determined by mode indices (m, n).",
          assumptions = "Linear homogeneous 2D domain · unit normalized square plate [0,1]².",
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
