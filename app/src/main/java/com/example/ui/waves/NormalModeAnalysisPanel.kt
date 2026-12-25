package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.NormalMode
import com.example.physics.waves.NormalModeAnalysis
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabCyanContainer
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

/**
 * Expandable **Normal Modes & Modal Analysis** panel driven strictly by Stage 6F
 * [NormalModeAnalysis] results. Never computes eigenvalues or eigenvectors in Compose.
 */
@Composable
fun NormalModeAnalysisPanel(
  normalModes: NormalModeAnalysis,
  couplingNPerM: Double,
  excitationMode: CoupledExcitationMode,
  modeExcitationAmplitudeM: Double,
  isExpanded: Boolean,
  onToggleExpanded: () -> Unit,
  onModeAmplitudeChange: (Double) -> Unit,
  onInitMode1: () -> Unit,
  onInitMode2: () -> Unit,
  onInitGeneral: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("coupled_normal_modes_panel"),
  ) {
    Column {
      Surface(
        onClick = onToggleExpanded,
        color = LabSurfaceElevated.copy(alpha = 0.7f),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("coupled_normal_modes_toggle"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.coupled_modes_panel_title),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
          )
          Icon(
            imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = stringResource(
              if (isExpanded) R.string.cd_coupled_modes_collapse else R.string.cd_coupled_modes_expand,
            ),
            tint = LabTextSecondary,
          )
        }
      }

      if (isExpanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = stringResource(R.string.coupled_modes_explanation),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
          )

          ModeDetailCard(
            mode = normalModes.mode1,
            modeNumber = 1,
            subtitle = "Lower-frequency normal mode",
            couplingNPerM = couplingNPerM,
            isActive = excitationMode == CoupledExcitationMode.MODE_1,
            testTag = "coupled_mode1_card",
          )

          ModeDetailCard(
            mode = normalModes.mode2,
            modeNumber = 2,
            subtitle = "Higher-frequency normal mode",
            couplingNPerM = couplingNPerM,
            isActive = excitationMode == CoupledExcitationMode.MODE_2,
            testTag = "coupled_mode2_card",
          )

          // Pure normal-mode excitation controls
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = LabSurfaceContainer,
            border = BorderStroke(1.dp, LabBorderSubtle.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = stringResource(R.string.coupled_mode_amp_label),
                  style = MaterialTheme.typography.bodySmall,
                  color = LabTextSecondary,
                )
                Text(
                  text = String.format(Locale.US, "%.2f m", modeExcitationAmplitudeM),
                  style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                  color = LabViolet,
                )
              }
              Slider(
                value = modeExcitationAmplitudeM.toFloat().coerceIn(
                  CoupledControlRanges.MIN_MODE_AMPLITUDE_M.toFloat(),
                  CoupledControlRanges.MAX_MODE_AMPLITUDE_M.toFloat(),
                ),
                onValueChange = { onModeAmplitudeChange(round(it.toDouble() / 0.05) * 0.05) },
                valueRange = CoupledControlRanges.MIN_MODE_AMPLITUDE_M.toFloat()..CoupledControlRanges.MAX_MODE_AMPLITUDE_M.toFloat(),
                colors = SliderDefaults.colors(
                  thumbColor = LabViolet,
                  activeTrackColor = LabViolet,
                  inactiveTrackColor = LabSurfaceElevated,
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .semantics { contentDescription = "Mode excitation amplitude" }
                  .testTag("coupled_mode_amp_slider"),
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ModeActionButton(
                  label = stringResource(R.string.coupled_init_mode1),
                  selected = excitationMode == CoupledExcitationMode.MODE_1,
                  onClick = onInitMode1,
                  testTag = "coupled_init_mode1_button",
                  modifier = Modifier.weight(1f),
                )
                ModeActionButton(
                  label = stringResource(R.string.coupled_init_mode2),
                  selected = excitationMode == CoupledExcitationMode.MODE_2,
                  onClick = onInitMode2,
                  testTag = "coupled_init_mode2_button",
                  modifier = Modifier.weight(1f),
                )
              }

              ModeActionButton(
                label = stringResource(R.string.coupled_init_general),
                selected = excitationMode == CoupledExcitationMode.GENERAL,
                onClick = onInitGeneral,
                testTag = "coupled_init_general_button",
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ModeDetailCard(
  mode: NormalMode,
  modeNumber: Int,
  subtitle: String,
  couplingNPerM: Double,
  isActive: Boolean,
  testTag: String,
) {
  val accent = if (modeNumber == 1) LabCyan else LabViolet
  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) }
  val directionDesc = describeModeShape(mode, couplingNPerM)

  Surface(
    shape = RoundedCornerShape(10.dp),
    color = if (isActive) accent.copy(alpha = 0.12f) else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (isActive) accent else LabBorderSubtle),
    modifier = Modifier
      .fillMaxWidth()
      .testTag(testTag),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = "Mode $modeNumber",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
            color = LabTextMuted,
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = String.format(Locale.US, "ω%d = %.3f rad/s", modeNumber, mode.angularFrequency),
            style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = LabTextPrimary,
            modifier = Modifier.testTag("coupled_mode${modeNumber}_omega"),
          )
          Text(
            text = String.format(Locale.US, "f%d = %.3f Hz", modeNumber, mode.frequencyHz),
            style = MonoReadoutStyle.copy(fontSize = 10.sp),
            color = LabTextSecondary,
          )
        }
      }

      Text(
        text = String.format(
          Locale.US,
          "φ%d = (%+.3f, %+.3f)  [u = (%+.3f, %+.3f)]",
          modeNumber,
          mode.eigenvector1,
          mode.eigenvector2,
          mode.massNormalizedVector1,
          mode.massNormalizedVector2,
        ),
        style = MonoReadoutStyle.copy(fontSize = 9.sp),
        color = LabTextSecondary,
        modifier = Modifier.testTag("coupled_mode${modeNumber}_eigenvector"),
      )

      Text(
        text = directionDesc,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
        color = accent,
      )

      // Visual mode-shape sketch strictly proportional to Stage 6F physical eigenvector (φ₁, φ₂)
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(34.dp)
          .background(LabCanvasBg, RoundedCornerShape(6.dp))
          .semantics { contentDescription = "Mode $modeNumber shape diagram" },
      ) {
        val w = size.width
        val cy = size.height * 0.5f
        val eq1 = w * 0.32f
        val eq2 = w * 0.68f
        val maxShift = w * 0.14f
        val maxPhi = max(1e-12, max(abs(mode.eigenvector1), abs(mode.eigenvector2)))
        val dx1 = (mode.eigenvector1 / maxPhi).toFloat() * maxShift
        val dx2 = (mode.eigenvector2 / maxPhi).toFloat() * maxShift

        drawLine(LabTextMuted.copy(alpha = 0.5f), Offset(eq1, 4f), Offset(eq1, size.height - 4f), strokeWidth = 1f, pathEffect = dashEffect)
        drawLine(LabTextMuted.copy(alpha = 0.5f), Offset(eq2, 4f), Offset(eq2, size.height - 4f), strokeWidth = 1f, pathEffect = dashEffect)

        drawLine(LabCyan, Offset(eq1, cy), Offset(eq1 + dx1, cy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(LabCoral, Offset(eq2, cy), Offset(eq2 + dx2, cy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)

        drawCircle(LabCyan, radius = 5.5.dp.toPx(), center = Offset(eq1 + dx1, cy))
        drawCircle(LabCoral, radius = 5.5.dp.toPx(), center = Offset(eq2 + dx2, cy))
      }
    }
  }
}

@Composable
private fun ModeActionButton(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(9.dp),
    color = if (selected) LabCyanContainer else LabSurfaceElevated,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(
          fontSize = 11.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) LabCyan else LabTextSecondary,
      )
    }
  }
}

/**
 * Describes actual eigenvector relative direction and amplitude ratio honestly for symmetric,
 * asymmetric, and uncoupled systems without mislabeling asymmetric modes.
 */
private fun describeModeShape(mode: NormalMode, couplingNPerM: Double): String {
  val p1 = mode.eigenvector1
  val p2 = mode.eigenvector2
  val abs1 = abs(p1)
  val abs2 = abs(p2)
  val maxAbs = max(abs1, abs2)

  if (couplingNPerM == 0.0 || abs1 < 1e-6 * maxAbs || abs2 < 1e-6 * maxAbs) {
    return if (abs1 >= abs2) {
      "Uncoupled/localized motion: primarily mass 1 moves."
    } else {
      "Uncoupled/localized motion: primarily mass 2 moves."
    }
  }

  val sameDir = (p1 > 0.0 && p2 > 0.0) || (p1 < 0.0 && p2 < 0.0)
  val ratioDiff = abs(abs1 - abs2) / maxAbs
  return if (ratioDiff < 1e-3) {
    if (sameDir) "In-phase: equal-amplitude same-direction motion (φ₂/φ₁ = +1.00)."
    else "Out-of-phase: equal-amplitude opposite-direction motion (φ₂/φ₁ = −1.00)."
  } else {
    val ratio = p2 / p1
    val dirLabel = if (sameDir) "Same direction" else "Opposite direction"
    String.format(Locale.US, "%s (asymmetric amplitudes, φ₂/φ₁ = %+.2f).", dirLabel, ratio)
  }
}
