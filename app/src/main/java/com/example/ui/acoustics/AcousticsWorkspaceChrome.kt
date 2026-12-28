package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabEquationCard
import com.example.ui.designsystem.LabMetricTile
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import java.util.Locale

/** Tabs hosted inside the shared Acoustics inspector (sheet or docked side pane). */
enum class AcousticsInspectorTab {
  CONTROLS,
  MEASUREMENTS,
  THEORY,
}

/** Read-only metric pair rendered in compact live strips and inspector grids. */
@Immutable
data class AcousticsReadoutItem(
  val label: String,
  val value: String,
  val unit: String? = null,
  val supportingText: String? = null,
  val useAccent: Boolean = false,
)

/**
 * Lightweight presentation snapshot projected strictly from the active acoustic controller state.
 * Performs no solver stepping, allocations, or duplicate physics calculations.
 */
@Immutable
data class AcousticsInspectorSnapshot(
  val experience: AcousticsExperience,
  val playbackLabel: String,
  val isRunning: Boolean,
  val isPaused: Boolean,
  val isReady: Boolean,
  val statusKind: LabStatusKind,
  val stripReadouts: List<AcousticsReadoutItem>,
  val primaryMetrics: List<AcousticsReadoutItem>,
  val detailSectionTitle: String,
  val detailMetrics: List<AcousticsReadoutItem>,
)

fun buildUniformInspectorSnapshot(uiState: AcousticUiState): AcousticsInspectorSnapshot =
  AcousticsInspectorSnapshot(
    experience = AcousticsExperience.UNIFORM_MEDIUM,
    playbackLabel = uiState.playbackState.label,
    isRunning = uiState.playbackState == AcousticPlaybackState.RUNNING,
    isPaused = uiState.playbackState == AcousticPlaybackState.PAUSED,
    isReady = uiState.playbackState == AcousticPlaybackState.READY,
    statusKind = when (uiState.playbackState) {
      AcousticPlaybackState.RUNNING -> LabStatusKind.READY
      AcousticPlaybackState.PAUSED -> LabStatusKind.WARNING
      AcousticPlaybackState.READY -> LabStatusKind.ACTIVE
    },
    stripReadouts = listOf(
      AcousticsReadoutItem("MAX |p′|", String.format(Locale.US, "%.2f", uiState.maxAbsPressurePa), "Pa", useAccent = true),
      AcousticsReadoutItem("MAX |u|", String.format(Locale.US, "%.4f", uiState.maxAbsVelocityMPerS), "m/s"),
      AcousticsReadoutItem("Z₀", String.format(Locale.US, "%.3g", uiState.characteristicImpedance), "Pa·s/m"),
    ),
    primaryMetrics = listOf(
      AcousticsReadoutItem("TIME", String.format(Locale.US, "%.4f", uiState.simulationTime), "s", supportingText = "${uiState.stepCount} steps", useAccent = true),
      AcousticsReadoutItem("CFL", String.format(Locale.US, "%.3f", uiState.lastCourantNumber), supportingText = "${uiState.lastSubsteps} substeps"),
      AcousticsReadoutItem("MAX |p′|", String.format(Locale.US, "%.2f", uiState.maxAbsPressurePa), "Pa"),
      AcousticsReadoutItem("MAX |u|", String.format(Locale.US, "%.4f", uiState.maxAbsVelocityMPerS), "m/s"),
      AcousticsReadoutItem("IMPEDANCE Z₀", String.format(Locale.US, "%.4g", uiState.characteristicImpedance), "Pa·s/m", useAccent = true),
      AcousticsReadoutItem("BULK MOD. K", String.format(Locale.US, "%.4g", uiState.bulkModulusPa), "Pa"),
      AcousticsReadoutItem("TOTAL E", String.format(Locale.US, "%.3e", uiState.energy.totalEnergy), "J"),
      AcousticsReadoutItem("DRIFT ΔE/E₀", String.format(Locale.US, "%+.3f%%", uiState.relativeEnergyDrift * 100.0)),
    ),
    detailSectionTitle = "Active Probe (#${uiState.probe.pressureCellIndex})",
    detailMetrics = listOf(
      AcousticsReadoutItem("PROBE p′", String.format(Locale.US, "%+.3f", uiState.probe.pressurePa), "Pa"),
      AcousticsReadoutItem("PROBE u", String.format(Locale.US, "%+.5f", uiState.probe.velocityMPerS), "m/s"),
      AcousticsReadoutItem("INTENSITY I", String.format(Locale.US, "%+.3g", uiState.probe.intensityWPerM2), "W/m²", useAccent = true),
      AcousticsReadoutItem("POWER P", String.format(Locale.US, "%+.3g", uiState.probe.powerWatts), "W", supportingText = uiState.probe.directionLabel),
    ),
  )

fun buildLayeredInspectorSnapshot(uiState: LayeredAcousticUiState): AcousticsInspectorSnapshot {
  val iface = uiState.interfaceAnalysis
  val modeBadge = if (uiState.analysisMode == LayeredAnalysisMode.CAUSAL_RELAXATION) "Causal K*(ω)" else "Power-law α"
  return AcousticsInspectorSnapshot(
    experience = AcousticsExperience.LAYERED_MEDIA,
    playbackLabel = uiState.playbackState.label,
    isRunning = uiState.playbackState == AcousticPlaybackState.RUNNING,
    isPaused = uiState.playbackState == AcousticPlaybackState.PAUSED,
    isReady = uiState.playbackState == AcousticPlaybackState.READY,
    statusKind = when (uiState.playbackState) {
      AcousticPlaybackState.RUNNING -> LabStatusKind.READY
      AcousticPlaybackState.PAUSED -> LabStatusKind.WARNING
      AcousticPlaybackState.READY -> LabStatusKind.ACTIVE
    },
    stripReadouts = listOf(
      AcousticsReadoutItem("MAX |p′|", String.format(Locale.US, "%.2f", uiState.maxAbsPressurePa), "Pa", useAccent = true),
      AcousticsReadoutItem("LAYERS", "${uiState.layers.size}", supportingText = "${uiState.interfaces.size} iface"),
      AcousticsReadoutItem("R_E / T_E", String.format(Locale.US, "%.2f / %.2f", iface.energyReflection, iface.energyTransmission)),
    ),
    primaryMetrics = listOf(
      AcousticsReadoutItem("TIME", String.format(Locale.US, "%.4f", uiState.simulationTime), "s", supportingText = "${uiState.stepCount} steps", useAccent = true),
      AcousticsReadoutItem("CFL", String.format(Locale.US, "%.3f", uiState.lastCourantNumber), supportingText = "${uiState.lastSubsteps} substeps"),
      AcousticsReadoutItem("MAX |p′|", String.format(Locale.US, "%.2f", uiState.maxAbsPressurePa), "Pa"),
      AcousticsReadoutItem("MAX |u|", String.format(Locale.US, "%.4f", uiState.maxAbsVelocityMPerS), "m/s"),
      AcousticsReadoutItem("TOTAL E", String.format(Locale.US, "%.3e", uiState.energy.totalEnergy), "J", useAccent = true),
      AcousticsReadoutItem("DRIFT ΔE/E₀", String.format(Locale.US, "%+.2e", uiState.relativeEnergyDrift)),
      AcousticsReadoutItem("SPEED c_max", String.format(Locale.US, "%.0f", uiState.maxSoundSpeedMPerS), "m/s"),
      AcousticsReadoutItem("MODE", modeBadge, supportingText = "${uiState.layers.size} layers"),
    ),
    detailSectionTitle = "Interface I${uiState.selectedInterfaceIndex + 1} Scattering",
    detailMetrics = listOf(
      AcousticsReadoutItem("Rₚ", String.format(Locale.US, "%+.4f", iface.pressureReflection)),
      AcousticsReadoutItem("Tₚ", String.format(Locale.US, "%+.4f", iface.pressureTransmission)),
      AcousticsReadoutItem("R_E", String.format(Locale.US, "%.4f", iface.energyReflection), useAccent = true),
      AcousticsReadoutItem("T_E", String.format(Locale.US, "%.4f", iface.energyTransmission)),
    ),
  )
}

fun buildTimeDomainInspectorSnapshot(
  uiState: LayeredTimeDomainUiState,
  probeUiState: LayeredTimeDomainProbeUiState,
): AcousticsInspectorSnapshot {
  val energy = uiState.energy
  return AcousticsInspectorSnapshot(
    experience = AcousticsExperience.LAYERED_TIME_DOMAIN,
    playbackLabel = uiState.playbackState.label,
    isRunning = uiState.playbackState == LayeredTimeDomainPlaybackState.RUNNING,
    isPaused = uiState.playbackState == LayeredTimeDomainPlaybackState.PAUSED,
    isReady = uiState.playbackState == LayeredTimeDomainPlaybackState.READY,
    statusKind = when (uiState.playbackState) {
      LayeredTimeDomainPlaybackState.RUNNING -> LabStatusKind.READY
      LayeredTimeDomainPlaybackState.PAUSED -> LabStatusKind.WARNING
      LayeredTimeDomainPlaybackState.READY -> LabStatusKind.ACTIVE
    },
    stripReadouts = listOf(
      AcousticsReadoutItem("TIME", formatSiValue(uiState.simulationTimeSeconds, "s", 4), useAccent = true),
      AcousticsReadoutItem("STEPS", "${uiState.stepCount}"),
      AcousticsReadoutItem("PROBES", "${probeUiState.probes.size}", supportingText = probeUiState.recorderState.name),
    ),
    primaryMetrics = listOf(
      AcousticsReadoutItem("TIME", formatSiValue(uiState.simulationTimeSeconds, "s", 5), supportingText = "${uiState.stepCount} steps", useAccent = true),
      AcousticsReadoutItem("CFL", String.format(Locale.US, "%.3f", uiState.lastCourantNumber), supportingText = "${uiState.lastSubsteps}/${uiState.configuration.maxInternalSubsteps}"),
      AcousticsReadoutItem("STORED E", formatSiValue(energy.storedTotalEnergy, "J", 3)),
      AcousticsReadoutItem("DISSIPATED", formatSiValue(energy.cumulativeRelaxationDissipation, "J", 3)),
      AcousticsReadoutItem("OUTFLOW", formatSiValue(energy.cumulativeBoundaryEnergyOutflow, "J", 3)),
      AcousticsReadoutItem("RESIDUAL", String.format(Locale.US, "%+.2e", energy.relativeEnergyBalanceResidual), useAccent = true),
      AcousticsReadoutItem("REGIONS", "${uiState.parameters.regionCount}", supportingText = "${uiState.parameters.interfaces.size} iface"),
      AcousticsReadoutItem("SPEED", String.format(Locale.US, "%.2fx", uiState.simulationSpeed.multiplier)),
    ),
    detailSectionTitle = "Acoustic Probes & Recorder",
    detailMetrics = listOf(
      AcousticsReadoutItem("PROBES", "${probeUiState.probes.size}", useAccent = true),
      AcousticsReadoutItem("RECORDER", probeUiState.recorderState.name),
      AcousticsReadoutItem("WORKER", probeUiState.processingStatus.workerState.name),
      AcousticsReadoutItem("UNRESOLVED", if (probeUiState.hasUnresolvedProbes) "YES" else "NONE"),
    ),
  )
}

/**
 * Compact Precision Bench workspace header for Acoustics displaying active experience identity,
 * Theory shortcut, and compact-window Inspector trigger.
 */
@Composable
fun AcousticsWorkspaceHeader(
  activeExperience: AcousticsExperience,
  playbackLabel: String,
  statusKind: LabStatusKind,
  onOpenTheory: () -> Unit,
  onOpenInspector: () -> Unit,
  showInspectorAction: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.ACOUSTICS)

  val (titleRes, subtitleRes) = when (activeExperience) {
    AcousticsExperience.UNIFORM_MEDIUM -> R.string.acoustics_exp_uniform to R.string.acoustics_sub_uniform
    AcousticsExperience.LAYERED_MEDIA -> R.string.acoustics_exp_layered to R.string.acoustics_sub_layered
    AcousticsExperience.LAYERED_TIME_DOMAIN -> R.string.acoustics_exp_layered_td to R.string.acoustics_sub_layered_td
  }

  Surface(
    color = colors.surface,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = spacing.sm, end = spacing.xxs, top = spacing.xxs, bottom = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(accent),
        )
        Spacer(modifier = Modifier.width(spacing.xs))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(titleRes),
            style = LabTokens.typography.cardTitle,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = stringResource(subtitleRes),
            style = LabTokens.typography.microLabel,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.width(spacing.xs))
        LabStatusBadge(
          label = playbackLabel,
          kind = statusKind,
          accentOverride = if (statusKind == LabStatusKind.ACTIVE) accent else null,
          showDot = false,
          testTag = "acoustics_header_status_badge",
        )
        IconButton(
          onClick = onOpenTheory,
          modifier = Modifier.testTag("acoustics_theory_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = stringResource(R.string.acoustics_action_theory),
            tint = accent,
            modifier = Modifier.size(22.dp),
          )
        }
        if (showInspectorAction) {
          IconButton(
            onClick = onOpenInspector,
            modifier = Modifier.testTag("acoustics_inspector_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Tune,
              contentDescription = stringResource(R.string.acoustics_action_inspector),
              tint = colors.textPrimary,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      }
      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
    }
  }
}

/**
 * Compact Precision Bench three-experience selector strip preserving exact existing test tags,
 * `Role.Tab` semantics, content descriptions, and `320.dp`-width legibility.
 */
@Composable
fun AcousticsExperienceStrip(
  activeExperience: AcousticsExperience,
  onSelectExperience: (AcousticsExperience) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.ACOUSTICS)

  Surface(
    color = colors.surface,
    modifier = modifier
      .fillMaxWidth()
      .testTag("acoustics_experience_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = spacing.xs, vertical = spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AcousticsSegmentTab(
          label = stringResource(R.string.acoustics_exp_uniform),
          selected = activeExperience == AcousticsExperience.UNIFORM_MEDIUM,
          accentColor = accent,
          onClick = { onSelectExperience(AcousticsExperience.UNIFORM_MEDIUM) },
          testTag = "acoustics_exp_uniform_tab",
          contentDescription = stringResource(R.string.cd_acoustics_exp_uniform),
          modifier = Modifier.weight(1f),
        )
        AcousticsSegmentTab(
          label = stringResource(R.string.acoustics_exp_layered),
          selected = activeExperience == AcousticsExperience.LAYERED_MEDIA,
          accentColor = accent,
          onClick = { onSelectExperience(AcousticsExperience.LAYERED_MEDIA) },
          testTag = "acoustics_exp_layered_tab",
          contentDescription = stringResource(R.string.cd_acoustics_exp_layered),
          modifier = Modifier.weight(1f),
        )
        AcousticsSegmentTab(
          label = stringResource(R.string.acoustics_exp_layered_td),
          selected = activeExperience == AcousticsExperience.LAYERED_TIME_DOMAIN,
          accentColor = accent,
          onClick = { onSelectExperience(AcousticsExperience.LAYERED_TIME_DOMAIN) },
          testTag = "acoustics_exp_layered_td_tab",
          contentDescription = stringResource(R.string.cd_acoustics_exp_layered_td),
          modifier = Modifier.weight(1f),
        )
      }
      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
    }
  }
}

@Composable
private fun AcousticsSegmentTab(
  label: String,
  selected: Boolean,
  accentColor: Color,
  onClick: () -> Unit,
  testTag: String,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.control,
    color = if (selected) accentColor.copy(alpha = 0.16f) else colors.surfaceContainer,
    border = BorderStroke(
      width = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
      color = if (selected) accentColor else colors.borderSubtle,
    ),
    modifier = modifier
      .heightIn(min = LabTokens.spacing.minTouchTarget)
      .semantics {
        role = Role.Tab
        this.selected = selected
        this.contentDescription = contentDescription
      }
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
      Text(
        text = label,
        style = LabTokens.typography.label.copy(
          fontSize = 11.sp,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) accentColor else colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Compact clickable telemetry bar positioned immediately below the dominant visualization.
 * Tapping opens the Inspector directly to the Measurements tab.
 */
@Composable
fun AcousticsLiveTelemetryStrip(
  readouts: List<AcousticsReadoutItem>,
  onOpenMeasurements: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.ACOUSTICS)
  val cd = stringResource(R.string.cd_acoustics_telemetry_strip)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    shape = LabTokens.shapes.control,
    borderColor = colors.borderSubtle,
    contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
    onClick = onOpenMeasurements,
    contentDescription = cd,
    testTag = "acoustics_telemetry_strip",
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      readouts.take(3).forEach { item ->
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.label,
            style = LabTokens.typography.microLabel,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = item.value,
              style = LabTokens.typography.telemetryCompact.copy(fontWeight = FontWeight.SemiBold),
              color = if (item.useAccent) accent else colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (!item.unit.isNullOrBlank()) {
              Text(
                text = item.unit,
                style = LabTokens.typography.microLabel,
                color = colors.textSecondary,
                maxLines = 1,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Shared three-tab inspector panel (Controls / Measurements / Theory) tailored to the active
 * acoustic experience. Uses a `ModalBottomSheet` on compact portrait and docks right on wide screens.
 */
@Composable
fun AcousticsInspectorPanel(
  snapshot: AcousticsInspectorSnapshot,
  activeTab: AcousticsInspectorTab,
  onSelectTab: (AcousticsInspectorTab) -> Unit,
  onSelectExperience: (AcousticsExperience) -> Unit,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onReset: () -> Unit,
  modifier: Modifier = Modifier,
  onClose: (() -> Unit)? = null,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.ACOUSTICS)

  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(colors.surface)
      .testTag("acoustics_inspector_panel"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = spacing.md, end = spacing.xs, top = spacing.xs, bottom = spacing.xxs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        modifier = Modifier.weight(1f),
      ) {
        Text(
          text = stringResource(R.string.acoustics_inspector_title),
          style = LabTokens.typography.screenTitle,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.semantics { heading() },
        )
        LabStatusBadge(
          label = snapshot.playbackLabel,
          kind = snapshot.statusKind,
          accentOverride = if (snapshot.statusKind == LabStatusKind.ACTIVE) accent else null,
          showDot = false,
        )
      }
      if (onClose != null) {
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("acoustics_inspector_close_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.acoustics_inspector_close),
            tint = colors.textSecondary,
          )
        }
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = spacing.md, vertical = spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      AcousticsInspectorTabButton(
        label = stringResource(R.string.acoustics_inspector_tab_controls),
        selected = activeTab == AcousticsInspectorTab.CONTROLS,
        accentColor = accent,
        onClick = { onSelectTab(AcousticsInspectorTab.CONTROLS) },
        testTag = "acoustics_inspector_tab_controls",
        modifier = Modifier.weight(1f),
      )
      AcousticsInspectorTabButton(
        label = stringResource(R.string.acoustics_inspector_tab_measurements),
        selected = activeTab == AcousticsInspectorTab.MEASUREMENTS,
        accentColor = accent,
        onClick = { onSelectTab(AcousticsInspectorTab.MEASUREMENTS) },
        testTag = "acoustics_inspector_tab_measurements",
        modifier = Modifier.weight(1f),
      )
      AcousticsInspectorTabButton(
        label = stringResource(R.string.acoustics_inspector_tab_theory),
        selected = activeTab == AcousticsInspectorTab.THEORY,
        accentColor = accent,
        onClick = { onSelectTab(AcousticsInspectorTab.THEORY) },
        testTag = "acoustics_inspector_tab_theory",
        modifier = Modifier.weight(1f),
      )
    }

    HorizontalDivider(thickness = LabTokens.shapes.dividerThickness, color = colors.divider)

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = spacing.md, vertical = spacing.md),
      verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
      when (activeTab) {
        AcousticsInspectorTab.CONTROLS -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("acoustics_inspector_controls_content"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
          ) {
            LabSectionHeader(title = stringResource(R.string.acoustics_insp_section_exp))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
              AcousticsExperienceOptionCard(
                title = stringResource(R.string.acoustics_exp_uniform),
                subtitle = stringResource(R.string.acoustics_sub_uniform),
                selected = snapshot.experience == AcousticsExperience.UNIFORM_MEDIUM,
                accent = accent,
                onClick = { onSelectExperience(AcousticsExperience.UNIFORM_MEDIUM) },
                testTag = "acoustics_insp_exp_uniform",
              )
              AcousticsExperienceOptionCard(
                title = stringResource(R.string.acoustics_exp_layered),
                subtitle = stringResource(R.string.acoustics_sub_layered),
                selected = snapshot.experience == AcousticsExperience.LAYERED_MEDIA,
                accent = accent,
                onClick = { onSelectExperience(AcousticsExperience.LAYERED_MEDIA) },
                testTag = "acoustics_insp_exp_layered",
              )
              AcousticsExperienceOptionCard(
                title = stringResource(R.string.acoustics_exp_layered_td),
                subtitle = stringResource(R.string.acoustics_sub_layered_td),
                selected = snapshot.experience == AcousticsExperience.LAYERED_TIME_DOMAIN,
                accent = accent,
                onClick = { onSelectExperience(AcousticsExperience.LAYERED_TIME_DOMAIN) },
                testTag = "acoustics_insp_exp_layered_td",
              )
            }

            LabSectionHeader(title = stringResource(R.string.acoustics_insp_section_transport))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
              when {
                snapshot.isReady -> {
                  Button(
                    onClick = onStart,
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = colors.onAccent),
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = spacing.minTouchTarget)
                      .testTag("acoustics_insp_start_button"),
                  ) {
                    Text(stringResource(R.string.shm_action_start), fontWeight = FontWeight.SemiBold)
                  }
                }
                snapshot.isRunning -> {
                  Button(
                    onClick = onPause,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.warning, contentColor = colors.onAccent),
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = spacing.minTouchTarget)
                      .testTag("acoustics_insp_pause_button"),
                  ) {
                    Text(stringResource(R.string.shm_action_pause), fontWeight = FontWeight.SemiBold)
                  }
                }
                else -> {
                  Button(
                    onClick = onResume,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.success, contentColor = colors.onAccent),
                    modifier = Modifier
                      .weight(1f)
                      .heightIn(min = spacing.minTouchTarget)
                      .testTag("acoustics_insp_resume_button"),
                  ) {
                    Text(stringResource(R.string.shm_action_resume), fontWeight = FontWeight.SemiBold)
                  }
                }
              }
              OutlinedButton(
                onClick = onReset,
                border = BorderStroke(LabTokens.shapes.borderWidth, colors.borderSubtle),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = spacing.minTouchTarget)
                  .testTag("acoustics_insp_reset_button"),
              ) {
                Text(stringResource(R.string.shm_action_reset), color = colors.textPrimary)
              }
            }

            LabSurface(
              tone = LabSurfaceTone.CONTAINER,
              shape = LabTokens.shapes.control,
              contentPadding = PaddingValues(spacing.sm),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = stringResource(R.string.acoustics_insp_controls_note),
                style = LabTokens.typography.bodySecondary,
                color = colors.textSecondary,
              )
            }
          }
        }

        AcousticsInspectorTab.MEASUREMENTS -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("acoustics_inspector_measurements_content"),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
          ) {
            LabSectionHeader(title = stringResource(R.string.acoustics_insp_section_live))
            snapshot.primaryMetrics.chunked(2).forEach { pair ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                pair.forEach { item ->
                  LabMetricTile(
                    label = item.label,
                    value = item.value,
                    unit = item.unit,
                    supportingText = item.supportingText,
                    accentColor = if (item.useAccent) accent else colors.textPrimary,
                    modifier = Modifier.weight(1f),
                  )
                }
                if (pair.size == 1) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }

            LabSectionHeader(title = snapshot.detailSectionTitle)
            snapshot.detailMetrics.chunked(2).forEach { pair ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
              ) {
                pair.forEach { item ->
                  LabMetricTile(
                    label = item.label,
                    value = item.value,
                    unit = item.unit,
                    supportingText = item.supportingText,
                    accentColor = if (item.useAccent) accent else colors.textPrimary,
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

        AcousticsInspectorTab.THEORY -> {
          AcousticsTheoryContent(
            experience = snapshot.experience,
            accent = accent,
          )
        }
      }
      Spacer(modifier = Modifier.height(spacing.xs))
    }
  }
}

@Composable
private fun AcousticsTheoryContent(
  experience: AcousticsExperience,
  accent: Color,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("acoustics_inspector_theory_content"),
    verticalArrangement = Arrangement.spacedBy(spacing.sm),
  ) {
    LabSectionHeader(title = stringResource(R.string.acoustics_insp_theory_eq))

    when (experience) {
      AcousticsExperience.UNIFORM_MEDIUM -> {
        LabEquationCard(
          label = "Linearized 1D Acoustics",
          formula = "∂p′/∂t = −K ∂u/∂x   ·   ∂u/∂t = −(1/ρ₀) ∂p′/∂x",
          explanation = "Staggered finite-volume leapfrog updates cell-center pressure perturbation p′ (Pa) and face-based longitudinal velocity u (m/s).",
          assumptions = "Lossless · small-amplitude linear perturbation · uniform ρ₀, c",
          accentColor = accent,
        )
        LabEquationCard(
          label = "Medium Impedance & Energy",
          formula = "K = ρ₀c²   ·   Z₀ = ρ₀c   ·   e = p′²/(2K) + ½ρ₀u²",
          explanation = "Characteristic impedance links progressive plane-wave fields via u = ±p′ / Z₀. Acoustic intensity is I = p′u and duct power is P = A·I.",
          assumptions = "SI units · air-like defaults are illustrative examples",
          accentColor = accent,
        )
        LabSectionHeader(title = stringResource(R.string.acoustics_insp_theory_boundaries))
        LabEquationCard(
          label = "End Reflection Coefficients",
          formula = "Rigid (u = 0): Rₚ = +1, Rᵤ = −1   ·   Open (p′ = 0): Rₚ = −1, Rᵤ = +1",
          explanation = "Ideal open ends enforce zero pressure perturbation via odd ghost-cell reflection without real radiation damping or end corrections.",
          accentColor = accent,
        )
      }

      AcousticsExperience.LAYERED_MEDIA -> {
        LabEquationCard(
          label = "Normal-Incidence Interface Scattering",
          formula = "Rₚ = (Z₂ − Z₁)/(Z₂ + Z₁)   ·   Tₚ = 2Z₂/(Z₂ + Z₁)",
          explanation = "At an internal impedance jump Z₁ → Z₂, pressure and normal particle velocity remain continuous across the boundary plane.",
          assumptions = "T_E = 4Z₁Z₂/(Z₁+Z₂)² · R_E + T_E = 1 for lossless interfaces",
          accentColor = accent,
        )
        LabEquationCard(
          label = "Frequency-Domain Models (e^{+jωt})",
          formula = "Power-law: α(f) = α_ref (f/f_ref)^n   ·   Causal: K*(ω)",
          explanation = "Steady-state transfer-matrix sweeps evaluate reflection |Rₚ|, transmission |Tₚ|, phase, and absorbed power fraction A_E across semi-infinite outer reference media.",
          assumptions = "Frequency-domain sweeps are separate from the lossless transient pulse duct",
          accentColor = accent,
        )
      }

      AcousticsExperience.LAYERED_TIME_DOMAIN -> {
        LabEquationCard(
          label = "Relaxation Transient Solver",
          formula = "K*(ω) memory variables   ·   e = e_K + e_P + e_mem",
          explanation = "Explicit time-domain simulation resolves pulse propagation across physical interior layers bounded by computational reference buffers, tracking kinetic, strain, relaxation memory, dissipated, and outflow energy.",
          assumptions = "CFL-guarded explicit substepping · energy balance monitored live",
          accentColor = accent,
        )
        LabSectionHeader(title = stringResource(R.string.acoustics_insp_theory_boundaries))
        LabEquationCard(
          label = "Radiating End Approximation",
          formula = "p′ ∓ Z_rad u = 0   (1st-order local impedance)",
          explanation = "Characteristic radiation boundaries absorb outgoing normal-incidence energy approximately and are distinct from exact open (p′ = 0) or rigid (u = 0) walls.",
          assumptions = "1st-order local approximation · probes sample exact un-clamped coordinates",
          accentColor = accent,
        )
      }
    }

    LabSurface(
      tone = LabSurfaceTone.CONTAINER,
      shape = LabTokens.shapes.control,
      contentPadding = PaddingValues(spacing.sm),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = stringResource(R.string.acoustics_insp_theory_note),
        style = LabTokens.typography.bodySecondary,
        color = colors.textSecondary,
      )
    }
  }
}

@Composable
private fun AcousticsExperienceOptionCard(
  title: String,
  subtitle: String,
  selected: Boolean,
  accent: Color,
  onClick: () -> Unit,
  testTag: String,
) {
  val colors = LabTokens.colors
  LabSurface(
    tone = if (selected) LabSurfaceTone.ELEVATED else LabSurfaceTone.CONTAINER,
    shape = LabTokens.shapes.control,
    borderColor = if (selected) accent else colors.borderSubtle,
    borderWidth = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
    contentPadding = PaddingValues(horizontal = LabTokens.spacing.sm, vertical = LabTokens.spacing.xs),
    onClick = onClick,
    testTag = testTag,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = LabTokens.typography.cardTitle,
          color = if (selected) accent else colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = LabTokens.typography.microLabel,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (selected) {
        Spacer(modifier = Modifier.width(LabTokens.spacing.xs))
        LabStatusBadge(
          label = "ACTIVE",
          kind = LabStatusKind.ACTIVE,
          accentOverride = accent,
          showDot = false,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AcousticsInspectorSheet(
  snapshot: AcousticsInspectorSnapshot,
  activeTab: AcousticsInspectorTab,
  onSelectTab: (AcousticsInspectorTab) -> Unit,
  onSelectExperience: (AcousticsExperience) -> Unit,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onReset: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = LabTokens.colors.surface,
    contentColor = LabTokens.colors.textPrimary,
  ) {
    AcousticsInspectorPanel(
      snapshot = snapshot,
      activeTab = activeTab,
      onSelectTab = onSelectTab,
      onSelectExperience = onSelectExperience,
      onStart = onStart,
      onPause = onPause,
      onResume = onResume,
      onReset = onReset,
      onClose = onDismiss,
    )
  }
}

@Composable
private fun AcousticsInspectorTabButton(
  label: String,
  selected: Boolean,
  accentColor: Color,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  Surface(
    onClick = onClick,
    shape = LabTokens.shapes.control,
    color = if (selected) accentColor.copy(alpha = 0.16f) else colors.surfaceContainer,
    border = BorderStroke(
      width = if (selected) LabTokens.shapes.borderWidthFocused else LabTokens.shapes.borderWidth,
      color = if (selected) accentColor else colors.borderSubtle,
    ),
    modifier = modifier
      .heightIn(min = LabTokens.spacing.minTouchTarget)
      .semantics {
        role = Role.Tab
        this.selected = selected
      }
      .testTag(testTag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = LabTokens.spacing.xs, vertical = LabTokens.spacing.xs),
    ) {
      Text(
        text = label,
        style = LabTokens.typography.label.copy(
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (selected) accentColor else colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
