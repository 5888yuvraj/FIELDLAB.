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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.MusicalInstrumentModel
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

@Composable
fun MusicalInstrumentsContent(
  controller: MusicalInstrumentsController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis
  val m = uiState.model
  val supportsTension = m == MusicalInstrumentModel.GUITAR || m == MusicalInstrumentModel.TIMPANI

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w59_musical_instruments_mode_content"),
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
                title = "${m.label} · ${m.family.label}",
                subtitle = m.scalingLawSummary,
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (m.isHarmonic) "Harmonic" else "Inharmonic",
                kind = if (m.isHarmonic) LabStatusKind.READY else LabStatusKind.WARNING,
              )
            }

            // Composite waveform preview
            val dividerColor = colors.divider
            val warnColor = colors.warning
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(95.dp)
                .semantics {
                  contentDescription = "Composite waveform for selected musical instrument built from its physical partial spectrum"
                },
            ) {
              val w = size.width
              val h = size.height
              val mid = h * 0.5f
              drawLine(dividerColor, Offset(0f, mid), Offset(w, mid), strokeWidth = 1.2f)
              val path = Path()
              val steps = 140
              for (i in 0..steps) {
                val cyc = 2.0 * i / steps
                val s = controller.engine.waveformSample(a, cyc)
                val x = (i.toFloat() / steps) * w
                val y = mid - (s * h * 0.42f).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
              }
              drawPath(path, color = accent, style = Stroke(width = 2.8f))
            }

            // Overtone ratio spectrum bars
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .semantics {
                  contentDescription = "Partial spectrum showing harmonic alignment or inharmonic frequency ratios"
                },
            ) {
              val w = size.width
              val h = size.height
              val maxRatio = (a.partials.maxOfOrNull { it.ratio } ?: 6.0).coerceAtLeast(6.0)
              drawLine(dividerColor, Offset(8f, h - 10f), Offset(w - 8f, h - 10f), strokeWidth = 1.6f)
              a.partials.forEach { partial ->
                val x = 16f + ((partial.ratio / maxRatio).toFloat().coerceIn(0f, 1f)) * (w - 32f)
                val bh = (h - 22f) * partial.amplitude.toFloat().coerceIn(0.1f, 1f)
                drawRect(
                  color = if (partial.isHarmonicAligned) accent else warnColor,
                  topLeft = Offset(x - 6f, h - 10f - bh),
                  size = Size(12f, bh),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "FUNDAMENTAL",
            value = String.format(Locale.US, "%.1f", a.fundamentalHz),
            unit = "Hz",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "NEAREST NOTE",
            value = a.nearestNoteLabel,
            unit = "",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "CENTROID",
            value = String.format(Locale.US, "%.0f", a.spectralCentroidHz),
            unit = "Hz",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("INSTRUMENT FAMILIES", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              MusicalInstrumentModel.entries.forEach { item ->
                LabPresetChip(
                  label = item.label,
                  selected = m == item,
                  accentColor = accent,
                  onClick = { controller.selectModel(item) },
                  testTag = "w59_model_${item.name.lowercase()}",
                )
              }
            }

            Text(
              text = if (m == MusicalInstrumentModel.TIMPANI) {
                "Membrane radius R = ${String.format(Locale.US, "%.2f", uiState.lengthMeters)} m"
              } else {
                "Resonator length L = ${String.format(Locale.US, "%.2f", uiState.lengthMeters)} m"
              },
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = uiState.lengthMeters.toFloat(),
              onValueChange = { controller.setLengthMeters(it.toDouble()) },
              valueRange = m.minLengthMeters.toFloat()..m.maxLengthMeters.toFloat(),
              modifier = Modifier.testTag("w59_length_slider"),
            )

            if (supportsTension) {
              Text(
                text = "Tension scale T/T₀ = ${String.format(Locale.US, "%.2f", uiState.tensionMultiplier)}×",
                style = LabTokens.typography.label,
                color = colors.textPrimary,
              )
              Slider(
                value = uiState.tensionMultiplier.toFloat(),
                onValueChange = { controller.setTensionMultiplier(it.toDouble()) },
                valueRange = 0.4f..2.5f,
                modifier = Modifier.testTag("w59_tension_slider"),
              )
            }
          }
        }

        LabEquationCard(
          label = "Physics of Musical Instruments (W81)",
          formula = "String: f ∝ √T/L  ·  Pipe: f ∝ c/L  ·  Free Bar: f ∝ 1/L²",
          explanation = "Strings and air columns yield integer harmonic ratios (clear pitched tone), whereas free bars and circular drum membranes obey stiffer or 2D boundary equations with inharmonic overtones.",
          assumptions = "Idealized linear resonators · orange bars mark non-integer (inharmonic) partials.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
