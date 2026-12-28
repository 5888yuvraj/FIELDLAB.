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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.InfrasoundSourcePreset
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
fun InfrasoundContent(
  controller: InfrasoundController,
) {
  val uiState by controller.uiState.collectAsStateWithLifecycle()
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val a = uiState.analysis
  val p = uiState.params

  Column(
    modifier = Modifier
      .fillMaxSize()
      .testTag("w61_infrasound_mode_content"),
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
                title = "Infrasound Scale & Diffraction",
                subtitle = "f < 20 Hz · λ = c / f",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.diffractionRatioLambdaOverD >= 1.0) "Bends Around" else "Partial Shadow",
                kind = if (a.diffractionRatioLambdaOverD >= 1.0) LabStatusKind.READY else LabStatusKind.WARNING,
              )
            }

            // Visual diffraction comparison: wavelength vs obstacle size D
            val obstacleColor = colors.warning
            val waveColor = accent
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .semantics {
                  contentDescription = "Diagram comparing infrasound wavelength spacing against obstacle height to illustrate diffraction"
                },
            ) {
              val w = size.width
              val h = size.height
              val cy = h * 0.5f
              val scalePxPerM = (w * 0.25f) / maxOf(a.wavelengthMeters, p.obstacleSizeMeters).toFloat().coerceAtLeast(1f)
              val waveSpacingPx = (a.wavelengthMeters.toFloat() * scalePxPerM).coerceIn(22f, w * 0.42f)
              val obsH = (p.obstacleSizeMeters.toFloat() * scalePxPerM).coerceIn(14f, h * 0.72f)
              val obsX = w * 0.48f

              // Incoming plane wavefronts
              var x = obsX - waveSpacingPx
              while (x > 12f) {
                drawLine(waveColor.copy(alpha = 0.7f), Offset(x, 14f), Offset(x, h - 14f), strokeWidth = 3f)
                x -= waveSpacingPx
              }
              // Obstacle block
              drawRect(
                color = obstacleColor,
                topLeft = Offset(obsX - 10f, cy - obsH * 0.5f),
                size = Size(20f, obsH),
              )
              // Diffracted circular arcs beyond obstacle when λ/D is significant
              var r = waveSpacingPx
              while (obsX + r < w + 20f) {
                drawCircle(
                  color = waveColor.copy(alpha = (0.75f - r / w * 0.5f).coerceIn(0.2f, 0.8f)),
                  radius = r,
                  center = Offset(obsX + 10f, cy),
                  style = Stroke(width = 2.8f),
                )
                r += waveSpacingPx
              }
            }

            uiState.selectedPreset?.let { preset ->
              Text(preset.description, style = LabTokens.typography.microLabel, color = colors.textMuted)
            } ?: Text(a.diffractionRegime, style = LabTokens.typography.microLabel, color = colors.textMuted)
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "WAVELENGTH λ",
            value = String.format(Locale.US, "%.1f", a.wavelengthMeters),
            unit = "m",
            accentColor = accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "λ / D RATIO",
            value = String.format(Locale.US, "%.2f", a.diffractionRatioLambdaOverD),
            unit = "×",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "10 dB RANGE",
            value = if (a.rangeFor10DbLossKm >= 1000.0) String.format(Locale.US, "%.0f", a.rangeFor10DbLossKm) else String.format(Locale.US, "%.1f", a.rangeFor10DbLossKm),
            unit = "km",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("NATURAL & ENGINEERED SOURCES", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              InfrasoundSourcePreset.entries.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = uiState.selectedPreset == preset,
                  accentColor = accent,
                  onClick = { controller.applyPreset(preset) },
                  testTag = "w61_preset_${preset.name.lowercase()}",
                )
              }
            }

            Text(
              text = "Frequency f = ${String.format(Locale.US, "%.1f", p.frequencyHz)} Hz  (α ≈ ${String.format(Locale.US, "%.2e", a.attenuationDbPerKm)} dB/km vs. ${String.format(Locale.US, "%.1f", a.audibleCompareAttenuationDbPerKm)} dB/km @ 2 kHz)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.frequencyHz.toFloat(),
              onValueChange = { controller.setFrequencyHz(it.toDouble()) },
              valueRange = 0.1f..20f,
              modifier = Modifier.testTag("w61_freq_slider"),
            )

            Text(
              text = "Obstacle size D = ${String.format(Locale.US, "%.0f", p.obstacleSizeMeters)} m",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.obstacleSizeMeters.toFloat(),
              onValueChange = { controller.setObstacleSizeMeters(it.toDouble()) },
              valueRange = 5f..1500f,
              modifier = Modifier.testTag("w61_obstacle_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Infrasound Long-Range Propagation (W83)",
          formula = "λ = c / f,   α_classical ∝ f²,   diffraction when λ ≳ D",
          explanation = "Below 20 Hz, wavelengths span tens to thousands of meters—easily bending around buildings and ridges—while classical viscous/thermal absorption drops by orders of magnitude compared with audible sound.",
          assumptions = "Educational dry-air Stokes–Kirchhoff trend (c = 343 m/s) · ignores wind/temperature ducting.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
