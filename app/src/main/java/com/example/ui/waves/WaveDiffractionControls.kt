package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.DiffractionFieldRegime
import com.example.physics.waves.DiffractionGeometry
import com.example.physics.waves.DiffractionRegime
import com.example.physics.waves.RayleighResolutionStatus
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceContainer
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

/** Live SI telemetry card tailored to single-slit, double-slit, circular Airy/Rayleigh, and Fresnel validity. */
@Composable
fun WaveDiffractionMeasurementsCard(
  uiState: WaveDiffractionUiState,
  modifier: Modifier = Modifier,
) {
  val regimeColor = when (uiState.diffractionRegime) {
    DiffractionRegime.STRONG_SPREADING -> LabCoral
    DiffractionRegime.MODERATE_SPREADING -> LabAmberSoft
    DiffractionRegime.WEAK_GEOMETRIC -> LabEmerald
  }
  val fieldColor = when (uiState.fieldRegime) {
    DiffractionFieldRegime.FRAUNHOFER_FAR_FIELD -> LabEmerald
    DiffractionFieldRegime.TRANSITION -> LabAmberSoft
    DiffractionFieldRegime.FRESNEL_NEAR_FIELD -> LabCoral
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w30_measurements_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.pendulum_section_measurements),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = if (uiState.geometry == DiffractionGeometry.CIRCULAR_APERTURE) {
            uiState.rayleighStatus.label
          } else {
            uiState.diffractionRegime.label
          },
          style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
          color = if (uiState.geometry == DiffractionGeometry.CIRCULAR_APERTURE) {
            when (uiState.rayleighStatus) {
              RayleighResolutionStatus.RESOLVED -> LabEmerald
              RayleighResolutionStatus.JUST_RESOLVED -> LabAmberSoft
              RayleighResolutionStatus.UNRESOLVED -> LabCoral
            }
          } else {
            regimeColor
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      when (uiState.geometry) {
        DiffractionGeometry.DOUBLE_SLIT -> {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W30MetricTile("d / a ratio", String.format(Locale.US, "%.2f", uiState.slitRatioDToA), LabCyan, Modifier.weight(1f))
            W30MetricTile(
              "Missing m",
              if (uiState.missingOrders.isEmpty()) "None" else uiState.missingOrders.joinToString(",") { "±$it" },
              LabAmberSoft,
              Modifier.weight(1f),
            )
            W30MetricTile(
              "Fringe Δθ",
              uiState.doubleSlitFringeSpacingDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "—",
              LabEmerald,
              Modifier.weight(1f),
            )
            W30MetricTile("N_F = d²/λL", String.format(Locale.US, "%.2f", uiState.doubleSlitArrayFresnelNumber), fieldColor, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W30MetricTile(
              "Env min θ₁",
              uiState.firstMinimumAngleDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "None",
              LabCoral,
              Modifier.weight(1f),
            )
            W30MetricTile(
              "Δy ≈ λL/d",
              String.format(Locale.US, "%.2f m", uiState.doubleSlitSmallAngleFringeSpacingM),
              LabTextPrimary,
              Modifier.weight(1f),
            )
            W30MetricTile("Slit N_F", String.format(Locale.US, "%.2f", uiState.fresnelNumber), fieldColor, Modifier.weight(1f))
          }
        }
        DiffractionGeometry.CIRCULAR_APERTURE -> {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W30MetricTile(
              "θ_R (Rayleigh)",
              uiState.rayleighLimitDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "None",
              LabCoral,
              Modifier.weight(1f),
            )
            W30MetricTile("Airy 2θ₁", String.format(Locale.US, "%.1f°", uiState.airyDiscAngularDiameterDeg), LabCyan, Modifier.weight(1f))
            W30MetricTile(
              "Disc W on L",
              uiState.airyDiscScreenDiameterM?.let { String.format(Locale.US, "%.1f m", it) } ?: "Hemisphere",
              LabEmerald,
              Modifier.weight(1f),
            )
            W30MetricTile("N_F = D²/λL", String.format(Locale.US, "%.2f", uiState.fresnelNumber), fieldColor, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W30MetricTile("1.22λ/D", String.format(Locale.US, "%.1f°", uiState.rayleighSmallAngleDeg * 180.0 / Math.PI), LabTextSecondary, Modifier.weight(1f))
            W30MetricTile("Source Δθ", String.format(Locale.US, "%.1f°", uiState.sourceAngularSeparationDeg), LabAmberSoft, Modifier.weight(1f))
            W30MetricTile("Mid/Peak", String.format(Locale.US, "%.0f%%", uiState.rayleighSaddleRatio * 100.0), LabEmerald, Modifier.weight(1f))
          }
        }
        else -> {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W30MetricTile("λ / a", String.format(Locale.US, "%.2f", uiState.wavelengthToWidthRatio), LabCyan, Modifier.weight(1f))
            W30MetricTile(
              "θ₁ (1st min)",
              uiState.firstMinimumAngleDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "None",
              LabCoral,
              Modifier.weight(1f),
            )
            W30MetricTile("Central width", String.format(Locale.US, "%.1f°", uiState.centralMaxFullWidthDeg), LabEmerald, Modifier.weight(1f))
            W30MetricTile("N_F = a²/λL", String.format(Locale.US, "%.2f", uiState.fresnelNumber), fieldColor, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val screenWStr = uiState.centralMaxScreenWidthM?.let { String.format(Locale.US, "%.1f m", it) } ?: "Hemisphere"
            val minimaStr = if (uiState.accessibleMinimaOrders.isEmpty()) "0" else "±1..±${uiState.accessibleMinimaOrders.last()}"
            W30MetricTile("Width W on L", screenWStr, LabTextPrimary, Modifier.weight(1f))
            W30MetricTile("Minima m", minimaStr, LabAmberSoft, Modifier.weight(1f))
            W30MetricTile("2λ/a approx", String.format(Locale.US, "%.1f°", uiState.smallAngleCentralWidthDeg), LabTextSecondary, Modifier.weight(1f))
          }
        }
      }

      if (uiState.showComparison && uiState.geometry != DiffractionGeometry.DOUBLE_SLIT && uiState.geometry != DiffractionGeometry.CIRCULAR_APERTURE) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = LabSurfaceContainer,
          border = BorderStroke(1.dp, LabBorderSubtle),
          modifier = Modifier.fillMaxWidth().testTag("w30_comparison_strip"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = String.format(
                Locale.US,
                "vs %s (λ/a=%.2f): %.1f° → %.1f°",
                uiState.referenceOption.label,
                uiState.comparison.referenceRatio,
                uiState.comparison.referenceCentralWidthDeg,
                uiState.comparison.primaryCentralWidthDeg,
              ),
              style = MonoReadoutStyle.copy(fontSize = 10.sp),
              color = LabTextSecondary,
              modifier = Modifier.weight(1f),
            )
            Text(
              text = String.format(Locale.US, "%.2f×", uiState.comparison.widthFactor),
              style = MonoReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
              color = LabAmberSoft,
            )
          }
        }
      }
    }
  }
}

/** Interactive controls for all 5 diffraction geometries, W30+W35 presets, sliders, and comparison. */
@Composable
fun WaveDiffractionControlsCard(
  uiState: WaveDiffractionUiState,
  onSelectPreset: (WaveDiffractionPreset) -> Unit,
  onGeometryChange: (DiffractionGeometry) -> Unit,
  onWavelengthChange: (Double) -> Unit,
  onFeatureWidthChange: (Double) -> Unit,
  onSlitSeparationChange: (Double) -> Unit,
  onScreenDistanceChange: (Double) -> Unit,
  onSourceSeparationChange: (Double) -> Unit,
  onHuygensCountChange: (Int) -> Unit,
  onToggleComparison: (Boolean) -> Unit,
  onReferenceOptionChange: (DiffractionReferenceOption) -> Unit,
  onSpeedChange: (Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val r = WaveDiffractionControlRanges
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w30_controls_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.pendulum_section_parameters),
        style = MaterialTheme.typography.titleSmall,
        color = LabTextPrimary,
        fontWeight = FontWeight.SemiBold,
      )

      // 2-row geometry selector covering all 5 modes cleanly with generous labels
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
          DiffractionGeometry.SINGLE_SLIT,
          DiffractionGeometry.DOUBLE_SLIT,
          DiffractionGeometry.CIRCULAR_APERTURE,
        ).forEach { geo ->
          W30Chip(geo.label, uiState.geometry == geo, { onGeometryChange(geo) }, "w30_geo_${geo.name.lowercase()}", Modifier.weight(1f))
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(DiffractionGeometry.OBSTACLE, DiffractionGeometry.HUYGENS).forEach { geo ->
          W30Chip(geo.label, uiState.geometry == geo, { onGeometryChange(geo) }, "w30_geo_${geo.name.lowercase()}", Modifier.weight(1f))
        }
      }

      // W30 + W35 presets grid
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W30Chip(stringResource(R.string.w30_preset_narrow), false, { onSelectPreset(WaveDiffractionPreset.NARROW_SLIT) }, WaveDiffractionPreset.NARROW_SLIT.testTag, Modifier.weight(1f))
        W30Chip(stringResource(R.string.w30_preset_comparable), false, { onSelectPreset(WaveDiffractionPreset.COMPARABLE_SLIT) }, WaveDiffractionPreset.COMPARABLE_SLIT.testTag, Modifier.weight(1f))
        W30Chip(stringResource(R.string.w30_preset_wide), false, { onSelectPreset(WaveDiffractionPreset.WIDE_SLIT) }, WaveDiffractionPreset.WIDE_SLIT.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W30Chip(stringResource(R.string.w35_preset_double_slit), false, { onSelectPreset(WaveDiffractionPreset.DOUBLE_SLIT) }, WaveDiffractionPreset.DOUBLE_SLIT.testTag, Modifier.weight(1f))
        W30Chip(stringResource(R.string.w35_preset_missing_order), false, { onSelectPreset(WaveDiffractionPreset.MISSING_ORDER) }, WaveDiffractionPreset.MISSING_ORDER.testTag, Modifier.weight(1f))
        W30Chip(stringResource(R.string.w35_preset_airy), false, { onSelectPreset(WaveDiffractionPreset.CIRCULAR_AIRY) }, WaveDiffractionPreset.CIRCULAR_AIRY.testTag, Modifier.weight(1f))
        W30Chip(stringResource(R.string.w35_preset_rayleigh), false, { onSelectPreset(WaveDiffractionPreset.RAYLEIGH_LIMIT) }, WaveDiffractionPreset.RAYLEIGH_LIMIT.testTag, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        W30Chip(stringResource(R.string.w30_preset_obstacle), false, { onSelectPreset(WaveDiffractionPreset.OBSTACLE) }, WaveDiffractionPreset.OBSTACLE.testTag, Modifier.weight(1f))
        W30Chip(stringResource(R.string.w30_preset_huygens), false, { onSelectPreset(WaveDiffractionPreset.HUYGENS) }, WaveDiffractionPreset.HUYGENS.testTag, Modifier.weight(1f))
        W30Chip(stringResource(R.string.w30_preset_compare), false, { onSelectPreset(WaveDiffractionPreset.FAR_FIELD_COMPARE) }, WaveDiffractionPreset.FAR_FIELD_COMPARE.testTag, Modifier.weight(1f))
      }

      W30Slider(
        label = "Wavelength λ",
        valueText = String.format(Locale.US, "%.2f m", uiState.wavelengthM),
        value = uiState.wavelengthM.toFloat(),
        valueRange = r.MIN_WAVELENGTH_M.toFloat()..r.MAX_WAVELENGTH_M.toFloat(),
        onValueChange = { onWavelengthChange(round(it.toDouble() * 20.0) / 20.0) },
        testTag = "w30_slider_wavelength",
      )

      val widthLabel = when (uiState.geometry) {
        DiffractionGeometry.OBSTACLE -> "Obstacle width w"
        DiffractionGeometry.CIRCULAR_APERTURE -> "Aperture diameter D"
        DiffractionGeometry.DOUBLE_SLIT -> "Slit width a"
        else -> "Slit aperture a"
      }
      W30Slider(
        label = widthLabel,
        valueText = String.format(Locale.US, "%.2f m", uiState.featureWidthM),
        value = uiState.featureWidthM.toFloat(),
        valueRange = r.MIN_FEATURE_WIDTH_M.toFloat()..r.MAX_FEATURE_WIDTH_M.toFloat(),
        onValueChange = { onFeatureWidthChange(round(it.toDouble() * 20.0) / 20.0) },
        testTag = "w30_slider_width",
      )

      if (uiState.geometry == DiffractionGeometry.DOUBLE_SLIT) {
        val minSep = maxOf(r.MIN_SLIT_SEPARATION_M, uiState.featureWidthM)
        W30Slider(
          label = "Slit separation d",
          valueText = String.format(Locale.US, "%.2f m", uiState.slitSeparationM),
          value = uiState.slitSeparationM.coerceAtLeast(minSep).toFloat(),
          valueRange = minSep.toFloat()..r.MAX_SLIT_SEPARATION_M.toFloat(),
          onValueChange = { onSlitSeparationChange(round(it.toDouble() * 20.0) / 20.0) },
          testTag = "w35_slider_separation",
        )
      }

      if (uiState.geometry == DiffractionGeometry.CIRCULAR_APERTURE) {
        W30Slider(
          label = "Two-source Δθ",
          valueText = String.format(Locale.US, "%.1f°", uiState.sourceAngularSeparationDeg),
          value = uiState.sourceAngularSeparationDeg.toFloat(),
          valueRange = r.MIN_RAYLEIGH_DEG.toFloat()..r.MAX_RAYLEIGH_DEG.toFloat(),
          onValueChange = { onSourceSeparationChange(round(it.toDouble() * 2.0) / 2.0) },
          testTag = "w35_slider_rayleigh",
        )
      }

      W30Slider(
        label = "Screen distance L",
        valueText = String.format(Locale.US, "%.1f m", uiState.screenDistanceM),
        value = uiState.screenDistanceM.toFloat(),
        valueRange = r.MIN_SCREEN_DISTANCE_M.toFloat()..r.MAX_SCREEN_DISTANCE_M.toFloat(),
        onValueChange = { onScreenDistanceChange(round(it.toDouble() * 2.0) / 2.0) },
        testTag = "w30_slider_distance",
      )

      if (uiState.geometry == DiffractionGeometry.HUYGENS) {
        W30Slider(
          label = "Huygens wavelets",
          valueText = "${uiState.huygensWaveletCount}",
          value = uiState.huygensWaveletCount.toFloat(),
          valueRange = r.MIN_HUYGENS_COUNT.toFloat()..r.MAX_HUYGENS_COUNT.toFloat(),
          onValueChange = { v ->
            val odd = (v.roundToInt() / 2) * 2 + 1
            onHuygensCountChange(odd.coerceIn(r.MIN_HUYGENS_COUNT, r.MAX_HUYGENS_COUNT))
          },
          testTag = "w30_slider_huygens",
        )
      }

      if (uiState.geometry != DiffractionGeometry.DOUBLE_SLIT && uiState.geometry != DiffractionGeometry.CIRCULAR_APERTURE) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          W30Chip(
            label = if (uiState.showComparison) "Cmp ON" else "Cmp OFF",
            selected = uiState.showComparison,
            onClick = { onToggleComparison(!uiState.showComparison) },
            testTag = "w30_toggle_compare",
            modifier = Modifier.weight(1.1f),
          )
          DiffractionReferenceOption.entries.forEach { opt ->
            W30Chip(
              label = opt.label,
              selected = uiState.showComparison && uiState.referenceOption == opt,
              onClick = { onReferenceOptionChange(opt) },
              testTag = opt.testTag,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = stringResource(R.string.w20_label_speed),
          style = MaterialTheme.typography.labelSmall,
          color = LabTextSecondary,
          modifier = Modifier.padding(end = 2.dp),
        )
        listOf(0.5, 1.0, 1.5).forEach { speed ->
          W30Chip(
            label = String.format(Locale.US, "%.1f×", speed),
            selected = abs(uiState.playbackSpeed - speed) < 0.05,
            onClick = { onSpeedChange(speed) },
            testTag = "w30_speed_${speed.toString().replace('.', '_')}",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Collapsible learning card summarizing single-slit, double-slit, Airy disc, Rayleigh criterion, and Fresnel validity. */
@Composable
fun WaveDiffractionEquationsCard(
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val toggleDesc = stringResource(
    if (expanded) R.string.cd_w30_equations_collapse else R.string.cd_w30_equations_expand,
  )
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w30_equations_card"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
      Surface(
        onClick = onToggleExpanded,
        color = Color.Transparent,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .semantics { contentDescription = toggleDesc }
          .testTag("w30_equations_toggle"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.w30_section_equations),
            style = MaterialTheme.typography.titleSmall,
            color = LabTextPrimary,
            fontWeight = FontWeight.SemiBold,
          )
          Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = LabTextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (expanded) {
        Column(
          modifier = Modifier.padding(bottom = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          W30EquationRow(
            label = stringResource(R.string.w30_eq_fraunhofer_label),
            formula = "I(θ) = I₀ [sin(β)/β]²,  β = π a sin(θ) / λ",
            color = LabCyan,
          )
          W30EquationRow(
            label = stringResource(R.string.w35_eq_double_slit_label),
            formula = "I(θ) = I₀ cos²(α) sinc²(β),  α = π d sin(θ)/λ,  m_int = (d/a) m_env",
            color = LabAmberSoft,
          )
          W30EquationRow(
            label = stringResource(R.string.w35_eq_airy_label),
            formula = "I(θ) = I₀ [2 J₁(x)/x]²,  x = π D sin(θ)/λ,  sin θ_R ≈ 1.22 λ/D",
            color = LabEmerald,
          )
          Text(
            text = stringResource(R.string.w35_concepts_body),
            style = MaterialTheme.typography.bodySmall,
            color = LabTextSecondary,
            lineHeight = 18.sp,
          )
        }
      }
    }
  }
}

@Composable
private fun W30MetricTile(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 9.5.sp)
      Text(value, style = MonoReadoutStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun W30Chip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (selected) LabCyan.copy(alpha = 0.16f) else LabSurfaceContainer,
    border = BorderStroke(1.dp, if (selected) LabCyan else LabBorderSubtle),
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) LabCyan else LabTextPrimary,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun W30Slider(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary)
      Text(valueText, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = LabCyan)
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
      colors = SliderDefaults.colors(thumbColor = LabCyan, activeTrackColor = LabCyan, inactiveTrackColor = LabSurfaceElevated),
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}

@Composable
private fun W30EquationRow(
  label: String,
  formula: String,
  color: Color,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = LabSurfaceContainer,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextMuted)
      Text(formula, style = MonoReadoutStyle.copy(fontSize = 11.sp), color = color)
    }
  }
}
