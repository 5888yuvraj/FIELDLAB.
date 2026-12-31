package com.example.ui.gravitation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.physics.mechanics.SolutionOrigin
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import com.example.ui.mechanics.LabSliderRow

@Composable
fun GravitationControlsPanel(
  mode: GravitationMode,
  uiState: GravitationUiState,
  accentColor: Color,
  viewModel: GravitationViewModel,
  modifier: Modifier = Modifier,
) {
  val sp = LabTokens.spacing
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(sp.xs),
  ) {
    when (mode) {
      GravitationMode.UNIVERSAL_LAW -> {
        val p = uiState.universalParams
        LabSliderRow("Mass m₁ (log₁₀)", p.m1LogKg, 1.0..14.0, "kg", accentColor, "slider_g1_m1") { v ->
          viewModel.updateUniversal { it.copy(m1LogKg = v) }
        }
        LabSliderRow("Mass m₂ (log₁₀)", p.m2LogKg, 1.0..14.0, "kg", accentColor, "slider_g1_m2") { v ->
          viewModel.updateUniversal { it.copy(m2LogKg = v) }
        }
        LabSliderRow("Separation r", p.distanceM, 1.0..50.0, "m", accentColor, "slider_g1_r") { v ->
          viewModel.updateUniversal { it.copy(distanceM = v) }
        }
      }

      GravitationMode.TWO_BODY_FORCE -> {
        val p = uiState.twoBodyParams
        LabSliderRow("Mass m₁ (log₁₀)", p.m1LogKg, 2.0..14.0, "kg", accentColor, "slider_g2_m1") { v ->
          viewModel.updateTwoBody { it.copy(m1LogKg = v) }
        }
        LabSliderRow("Mass m₂ (log₁₀)", p.m2LogKg, 2.0..14.0, "kg", accentColor, "slider_g2_m2") { v ->
          viewModel.updateTwoBody { it.copy(m2LogKg = v) }
        }
        LabSliderRow("Body 2 x₂", p.body2XM, -7.0..7.0, "m", accentColor, "slider_g2_x2") { v ->
          viewModel.updateTwoBody { it.copy(body2XM = v) }
        }
        LabSliderRow("Body 2 y₂", p.body2YM, -5.0..5.0, "m", accentColor, "slider_g2_y2") { v ->
          viewModel.updateTwoBody { it.copy(body2YM = v) }
        }
      }

      GravitationMode.GRAVITATIONAL_FIELD -> {
        val p = uiState.fieldParams
        LabSliderRow("Source M₁ (log₁₀)", p.source1LogKg, 6.0..14.0, "kg", accentColor, "slider_g3_m1") { v ->
          viewModel.updateField { it.copy(source1LogKg = v) }
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = sp.minTouchTarget),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Binary second source M₂",
            style = LabTokens.typography.label,
            color = LabTokens.colors.textPrimary,
            modifier = Modifier.weight(1f),
          )
          Switch(
            checked = p.binaryEnabled,
            onCheckedChange = { checked -> viewModel.updateField { it.copy(binaryEnabled = checked) } },
            modifier = Modifier.testTag("toggle_g3_binary"),
          )
        }
        if (p.binaryEnabled) {
          LabSliderRow("Source M₂ (log₁₀)", p.source2LogKg, 6.0..14.0, "kg", accentColor, "slider_g3_m2") { v ->
            viewModel.updateField { it.copy(source2LogKg = v) }
          }
        }
        LabSliderRow("Probe x", p.probeXM, -7.0..7.0, "m", accentColor, "slider_g3_px") { v ->
          viewModel.updateField { it.copy(probeXM = v) }
        }
        LabSliderRow("Probe y", p.probeYM, -6.0..6.0, "m", accentColor, "slider_g3_py") { v ->
          viewModel.updateField { it.copy(probeYM = v) }
        }
      }

      else -> GravitationExtendedControlsPanel(mode, uiState, accentColor, viewModel)
    }

    OutlinedButton(
      onClick = { viewModel.resetMode(mode) },
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = sp.minTouchTarget)
        .testTag("grav_reset_button"),
    ) {
      Text(stringResource(R.string.grav_reset_defaults))
    }
  }
}

@Composable
fun GravitationMeasurementsPanel(
  formattedMetrics: List<Triple<String, String, String>>,
  accentColor: Color,
  modifier: Modifier = Modifier,
) {
  val sp = LabTokens.spacing
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(sp.xs),
  ) {
    formattedMetrics.chunked(2).forEach { pair ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(sp.xs),
      ) {
        pair.forEachIndexed { idx, (label, value, unit) ->
          LabMetricTile(
            label = label,
            value = value,
            unit = unit.ifEmpty { null },
            accentColor = if (idx == 0) accentColor else LabTokens.colors.textPrimary,
            modifier = Modifier.weight(1f),
          )
        }
        if (pair.size == 1) {
          Spacer(modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
fun GravitationTheoryPanel(
  mode: GravitationMode,
  snapshot: GravitationDisplaySnapshot,
  accentColor: Color,
  modifier: Modifier = Modifier,
) {
  val sp = LabTokens.spacing
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(sp.sm),
  ) {
    LabEquationCard(
      label = "${mode.curriculumId} · ${mode.engineName}",
      formula = mode.formula,
      explanation = snapshot.interpretation.ifBlank { stringResource(mode.summaryRes) },
      assumptions = mode.assumptions,
      accentColor = accentColor,
      testTag = "grav_equation_card",
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(sp.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      LabStatusBadge(
        label = when (snapshot.origin) {
          SolutionOrigin.EXACT_ANALYTICAL -> stringResource(R.string.mech_origin_exact)
          SolutionOrigin.NUMERICAL_APPROXIMATION -> stringResource(R.string.mech_origin_numerical)
        },
        kind = LabStatusKind.INFO,
        accentOverride = accentColor,
      )
      LabStatusBadge(
        label = snapshot.regimeLabel,
        kind = LabStatusKind.ACTIVE,
        accentOverride = accentColor,
      )
    }

    if (!snapshot.edgeNote.isNullOrBlank()) {
      LabSurface(
        tone = LabSurfaceTone.CONTAINER,
        borderColor = LabTokens.colors.warning.copy(alpha = 0.45f),
        contentPadding = PaddingValues(sp.sm),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = snapshot.edgeNote,
          style = LabTokens.typography.bodySecondary,
          color = LabTokens.colors.warning,
        )
      }
    }
  }
}
