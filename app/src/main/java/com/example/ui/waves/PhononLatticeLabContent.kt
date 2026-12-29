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
import com.example.physics.waves.PhononBranch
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
fun PhononLatticeContent(
  controller: PhononLatticeController,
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
      .testTag("w100_phonon_lattice_mode_content"),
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
                title = "Brillouin Zone Phonon Dispersion",
                subtitle = if (a.isMonatomicLimit) "Monatomic limit (gap closed)" else "Diatomic chain · q ∈ [−π/a, π/a]",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.isMonatomicLimit) "Gap = 0" else "Δω = ${String.format(Locale.US, "%.2f", a.gapWidth)}",
                kind = if (a.isMonatomicLimit) LabStatusKind.INFO else LabStatusKind.READY,
              )
            }

            val gapFill = colors.error.copy(alpha = 0.14f)
            val gridColor = colors.borderSubtle
            val optColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .semantics {
                  contentDescription = "First Brillouin zone phonon dispersion curves showing acoustic branch, optical branch, and forbidden frequency gap"
                },
            ) {
              val wMax = (a.opticalMaxOmega * 1.15).coerceAtLeast(1.8)
              val yGapTop = size.height * (1f - (a.gapUpperEdge / wMax).toFloat().coerceIn(0f, 1f))
              val yGapBot = size.height * (1f - (a.gapLowerEdge / wMax).toFloat().coerceIn(0f, 1f))
              if (a.gapWidth > 1e-3) {
                drawRect(gapFill, Offset(0f, yGapTop), Size(size.width, (yGapBot - yGapTop).coerceAtLeast(1f)))
              }
              drawLine(gridColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1.dp.toPx())

              val acPath = Path()
              val opPath = Path()
              val nPts = 72
              for (i in 0..nPts) {
                val qNorm = -1.0 + 2.0 * i / nPts
                val (wAc, wOp) = controller.engine.omegaBranches(p, qNorm)
                val x = size.width * i / nPts
                val yAc = size.height * (1f - (wAc / wMax).toFloat().coerceIn(0f, 1f))
                val yOp = size.height * (1f - (wOp / wMax).toFloat().coerceIn(0f, 1f))
                if (i == 0) {
                  acPath.moveTo(x, yAc)
                  opPath.moveTo(x, yOp)
                } else {
                  acPath.lineTo(x, yAc)
                  opPath.lineTo(x, yOp)
                }
              }
              drawPath(acPath, color = accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
              drawPath(opPath, color = optColor, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))

              val qx = ((p.qOverPi + 1.0) * 0.5).toFloat().coerceIn(0f, 1f) * size.width
              val activeY = size.height * (1f - (a.activeOmega / wMax).toFloat().coerceIn(0f, 1f))
              val dotColor = if (p.branch == PhononBranch.ACOUSTIC) accent else optColor
              drawLine(dotColor.copy(alpha = 0.5f), Offset(qx, 0f), Offset(qx, size.height), 1.3.dp.toPx())
              drawCircle(dotColor, radius = 5.5.dp.toPx(), center = Offset(qx, activeY))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
              Text("ω₋ Acoustic", style = LabTokens.typography.microLabel, color = accent)
              Text("ω₊ Optical", style = LabTokens.typography.microLabel, color = colors.warning)
              Text("Shaded: Forbidden gap", style = LabTokens.typography.microLabel, color = colors.error)
            }
          }
        }

        LabSurface(tone = LabSurfaceTone.BASE, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
              "LIVE 1D DIATOMIC LATTICE (${if (a.amplitudeRatioU2OverU1 >= 0) "IN-PHASE" else "OUT-OF-PHASE"} MOTION)",
              style = LabTokens.typography.microLabel,
              color = colors.textMuted,
            )
            val tick = controller.canvasTick.longValue
            val springColor = colors.borderSubtle
            val m2Color = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .semantics {
                  contentDescription = "Animated 1D crystal chain of alternating heavy and light atoms connected by springs"
                },
            ) {
              @Suppress("UNUSED_EXPRESSION")
              tick
              val cells = 7
              val cellW = (size.width - 32.dp.toPx()) / cells
              val startX = 16.dp.toPx() + cellW * 0.25f
              val cy = size.height / 2f
              val dispPx = (cellW * 0.20f)
              val positions = ArrayList<Pair<Float, Boolean>>(cells * 2)
              for (n in 0 until cells) {
                val (u1, u2) = controller.engine.atomDisplacement(p, n, controller.phaseRad)
                val x1 = startX + n * cellW + (u1.toFloat() * dispPx)
                val x2 = startX + (n + 0.5f) * cellW + (u2.toFloat() * dispPx)
                positions.add(x1 to true)
                positions.add(x2 to false)
              }
              for (i in 0 until positions.size - 1) {
                drawLine(springColor, Offset(positions[i].first, cy), Offset(positions[i + 1].first, cy), 1.6.dp.toPx())
              }
              positions.forEach { (x, isM1) ->
                val rad = if (isM1) 9.dp.toPx() else 6.dp.toPx()
                drawCircle(if (isM1) accent else m2Color, radius = rad, center = Offset(x, cy))
              }
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
          LabMetricTile(
            label = "ACTIVE ω",
            value = String.format(Locale.US, "%.2f", a.activeOmega),
            unit = "rad/s",
            accentColor = if (p.branch == PhononBranch.ACOUSTIC) accent else colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "GROUP v_g",
            value = String.format(Locale.US, "%+.2f", a.groupVelocity),
            unit = "a/s",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "u₂ / u₁",
            value = String.format(Locale.US, "%+.2f", a.amplitudeRatioU2OverU1),
            unit = "",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("PHONON BRANCH", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              PhononBranch.entries.forEach { b ->
                LabPresetChip(
                  label = b.label,
                  selected = p.branch == b,
                  accentColor = if (b == PhononBranch.ACOUSTIC) accent else colors.warning,
                  onClick = { controller.setBranch(b) },
                  testTag = "w100_branch_${b.name.lowercase()}",
                )
              }
            }

            Text("Wavevector q·a / π = ${String.format(Locale.US, "%+.2f", p.qOverPi)}", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.qOverPi.toFloat(), onValueChange = { controller.setQOverPi(it.toDouble()) }, valueRange = -1.0f..1.0f, modifier = Modifier.testTag("w100_q_slider"))

            Text("Mass M₁ = ${String.format(Locale.US, "%.2f", p.mass1)}  ·  Mass M₂ = ${String.format(Locale.US, "%.2f", p.mass2)}", style = LabTokens.typography.label, color = colors.textPrimary)
            Slider(value = p.mass1.toFloat(), onValueChange = { controller.setMass1(it.toDouble()) }, valueRange = 0.5f..5.0f, modifier = Modifier.testTag("w100_m1_slider"))
            Slider(value = p.mass2.toFloat(), onValueChange = { controller.setMass2(it.toDouble()) }, valueRange = 0.5f..5.0f, modifier = Modifier.testTag("w100_m2_slider"))
          }
        }

        LabEquationCard(
          label = "Diatomic Chain Phonon Dispersion (W100)",
          formula = "ω±² = K(M₁⁻¹+M₂⁻¹) ± K√((M₁⁻¹+M₂⁻¹)² − 4 sin²(qa/2)/(M₁M₂))",
          explanation = "A two-atom basis splits lattice vibrations into a low-frequency acoustic branch (atoms move together) and a high-frequency optical branch (atoms oppose each other), separated by a forbidden frequency gap from √(2K/M₁) to √(2K/M₂).",
          assumptions = "Harmonic nearest-neighbor springs (K = 1, a = 1) · 1D periodic chain.",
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
