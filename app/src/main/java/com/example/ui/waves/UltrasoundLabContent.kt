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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.physics.waves.UltrasoundMedium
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

private data class UltrasoundInterfacePreset(
  val label: String,
  val m1: UltrasoundMedium,
  val m2: UltrasoundMedium,
  val tag: String,
)

private val ULTRASOUND_PRESETS = listOf(
  UltrasoundInterfacePreset("Air → Tissue", UltrasoundMedium.AIR, UltrasoundMedium.SOFT_TISSUE, "air_tissue"),
  UltrasoundInterfacePreset("Gel → Tissue", UltrasoundMedium.GEL_COUPLER, UltrasoundMedium.SOFT_TISSUE, "gel_tissue"),
  UltrasoundInterfacePreset("Tissue → Blood", UltrasoundMedium.SOFT_TISSUE, UltrasoundMedium.BLOOD, "tissue_blood"),
  UltrasoundInterfacePreset("Tissue → Bone", UltrasoundMedium.SOFT_TISSUE, UltrasoundMedium.BONE, "tissue_bone"),
  UltrasoundInterfacePreset("Water → Steel", UltrasoundMedium.WATER, UltrasoundMedium.STEEL, "water_steel"),
)

@Composable
fun UltrasoundContent(
  controller: UltrasoundController,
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
      .testTag("w60_ultrasound_mode_content"),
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
                title = "Pulse-Echo A-Scan · ${p.medium1.label} → ${p.medium2.label}",
                subtitle = "R = ((Z₂ − Z₁)/(Z₂ + Z₁))²",
                modifier = Modifier.weight(1f),
              )
              LabStatusBadge(
                label = if (a.isAirGapBlocked) "99.9% Blocked!" else "Imaging Ready",
                kind = if (a.isAirGapBlocked) LabStatusKind.ERROR else LabStatusKind.READY,
              )
            }

            val axisColor = colors.divider
            val pulseColor = if (a.isAirGapBlocked) colors.error else accent
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .semantics {
                  contentDescription = "Ultrasound A-scan pulse-echo trace showing transducer bang and reflected echo pulse from interface depth"
                },
            ) {
              val w = size.width
              val h = size.height
              val mid = h * 0.56f
              val maxDepth = 20.0
              drawLine(axisColor, Offset(12f, mid), Offset(w - 12f, mid), strokeWidth = 1.4f)
              val path = Path()
              val steps = 180
              for (i in 0..steps) {
                val depth = maxDepth * i / steps
                val s = controller.engine.aScanSignalAt(depth, p, a)
                val x = 12f + (i.toFloat() / steps) * (w - 24f)
                val y = mid - (s * h * 0.42f).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
              }
              drawPath(path, color = pulseColor, style = Stroke(width = 2.6f))
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
              Text("Z₁ = ${String.format(Locale.US, "%.4f", p.medium1.impedanceMRayl)} MRayl", style = LabTokens.typography.microLabel, color = colors.textMuted)
              Text("Z₂ = ${String.format(Locale.US, "%.2f", p.medium2.impedanceMRayl)} MRayl", style = LabTokens.typography.microLabel, color = colors.textMuted)
              Text("T = ${String.format(Locale.US, "%.1f", a.transmissionFraction * 100.0)}%", style = LabTokens.typography.microLabel, color = colors.success)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
          LabMetricTile(
            label = "REFLECTION R",
            value = String.format(Locale.US, "%.1f", a.reflectionFraction * 100.0),
            unit = "%",
            accentColor = if (a.isAirGapBlocked) colors.error else accent,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "RESOLUTION",
            value = String.format(Locale.US, "%.2f", a.axialResolutionMm),
            unit = "mm",
            accentColor = colors.success,
            modifier = Modifier.weight(1f),
          )
          LabMetricTile(
            label = "ECHO TIME",
            value = String.format(Locale.US, "%.1f", a.roundTripEchoMicros),
            unit = "μs",
            accentColor = colors.warning,
            modifier = Modifier.weight(1f),
          )
        }

        LabSurface(tone = LabSurfaceTone.ELEVATED, contentPadding = PaddingValues(spacing.sm)) {
          Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text("ACOUSTIC INTERFACES", style = LabTokens.typography.microLabel, color = colors.textMuted)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              ULTRASOUND_PRESETS.forEach { preset ->
                LabPresetChip(
                  label = preset.label,
                  selected = p.medium1 == preset.m1 && p.medium2 == preset.m2,
                  accentColor = accent,
                  onClick = { controller.setInterface(preset.m1, preset.m2) },
                  testTag = "w60_preset_${preset.tag}",
                )
              }
            }

            Text(
              text = "Frequency f = ${String.format(Locale.US, "%.1f", p.frequencyMHz)} MHz (λ = ${String.format(Locale.US, "%.2f", a.wavelengthMm)} mm)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.frequencyMHz.toFloat(),
              onValueChange = { controller.setFrequencyMHz(it.toDouble()) },
              valueRange = 0.5f..18f,
              modifier = Modifier.testTag("w60_freq_slider"),
            )

            Text(
              text = "Interface depth d = ${String.format(Locale.US, "%.1f", p.depthCm)} cm (2-way loss = ${String.format(Locale.US, "%.1f", a.roundTripAttenuationDb)} dB)",
              style = LabTokens.typography.label,
              color = colors.textPrimary,
            )
            Slider(
              value = p.depthCm.toFloat(),
              onValueChange = { controller.setDepthCm(it.toDouble()) },
              valueRange = 1f..20f,
              modifier = Modifier.testTag("w60_depth_slider"),
            )
          }
        }

        LabEquationCard(
          label = "Ultrasound Impedance & Resolution (W82)",
          formula = "R = ((Z₂ − Z₁)/(Z₂ + Z₁))²,   Δz ≈ λ/2,   d = ct/2",
          explanation = "Higher frequency sharpens axial resolution (smaller λ) but increases tissue attenuation exponentially. Air-to-tissue reflects >99.9% of energy, which is why coupling gel matches soft tissue impedance.",
          assumptions = "Normal incidence · homogeneous first medium · 2-way attenuation 2 α₀ f d.",
          accentColor = accent,
          collapsible = true,
          expanded = uiState.isEquationsExpanded,
          onToggleExpanded = { controller.toggleEquationsExpanded() },
        )
      }
    }
  }
}
