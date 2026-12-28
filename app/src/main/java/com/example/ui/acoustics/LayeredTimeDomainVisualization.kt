package com.example.ui.acoustics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.physics.acoustics.LayeredRelaxationDuctParameters
import com.example.physics.acoustics.LayeredRelaxationEnergy
import com.example.physics.acoustics.LayeredRelaxationInterfaceMetadata
import com.example.physics.acoustics.LayeredRelaxationRegionMetadata
import com.example.physics.acoustics.LayeredRelaxationSnapshot
import com.example.physics.acoustics.RelaxationAcousticBoundaryConditions
import com.example.physics.acoustics.RelaxationEndCondition
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabTokens
import com.example.ui.theme.LabAmber
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LabBorderFocused
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabDanger
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.LabViolet
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

private val PhysicalInteriorAccents = listOf(LabAmber, LabViolet, LabBlue, LabEmerald)
private val ReferenceBufferAccent = LabTextSecondary
private const val MIN_PRESSURE_FLOOR_PA = 1e-6
private const val MIN_VELOCITY_FLOOR_M_PER_S = 1e-9
private const val MIN_ENERGY_DENSITY_FLOOR = 1e-12
private const val MIN_DISSIPATION_FLOOR = 1e-12
private const val MIN_POWER_FLOOR_W = 1e-12

/**
 * Presentation-only snapshot energy and boundary-flux diagnostics derived strictly from real
 * Stage 7A [LayeredRelaxationSnapshot] intensity and energy accounting values.
 */
data class LayeredTimeDomainFluxMetrics(
  val leftIntensityWPerM2: Double,
  val rightIntensityWPerM2: Double,
  val leftOutwardPowerW: Double,
  val rightOutwardPowerW: Double,
  val netOutwardPowerW: Double,
  val peakAbsInteriorIntensityWPerM2: Double,
  val cumulativeLeftOutflowJ: Double,
  val cumulativeRightOutflowJ: Double,
  val cumulativeOutflowJ: Double,
  val cumulativeDissipationJ: Double,
  val storedTotalEnergyJ: Double,
  val kineticEnergyJ: Double,
  val strainEnergyJ: Double,
  val relaxationMemoryEnergyJ: Double,
  val initialTotalEnergyJ: Double,
  val relativeBalanceResidual: Double,
  val isFinite: Boolean,
)

/**
 * Minimal immutable read-only marker model for rendering an acoustic probe overlay on the
 * layered duct visualization without duplicating coordinator, recorder, or trace state.
 */
data class LayeredTimeDomainProbeMarker(
  val id: String,
  val label: String,
  val positionMeters: Double,
  val enabled: Boolean,
  val resolutionStatus: LayeredTimeDomainProbeResolutionStatus =
    LayeredTimeDomainProbeResolutionStatus.BOUND,
  val regionIndex: Int? = null,
  val regionLabel: String? = null,
  val isReferenceBuffer: Boolean? = null,
  val isAtMaterialInterface: Boolean = false,
  val interfaceIndex: Int? = null,
  val isAtLeftDomainBoundary: Boolean = false,
  val isAtRightDomainBoundary: Boolean = false,
  val isReboundDisabled: Boolean = false,
) {
  /** True only when the probe is validly bound to the active computational domain. */
  val isBound: Boolean get() = resolutionStatus == LayeredTimeDomainProbeResolutionStatus.BOUND
}

/**
 * Pure spatial projection result mapping a valid [LayeredTimeDomainProbeMarker] onto the
 * horizontal pixel coordinate system of the layered duct canvas.
 */
data class LayeredTimeDomainProbeMarkerProjection(
  val marker: LayeredTimeDomainProbeMarker,
  val normalizedFraction: Double,
  val xPx: Float,
)

/**
 * Projects [marker] onto `[leftPx, leftPx + widthPx]` using the exact physical domain
 * `[0.0, totalLengthMeters]`.
 *
 * Strictly returns `null` for non-bound, out-of-domain, or non-finite marker positions or
 * invalid domain/canvas extents — never silently clamps invalid positions to a boundary.
 */
fun projectProbeMarkerX(
  marker: LayeredTimeDomainProbeMarker,
  totalLengthMeters: Double,
  leftPx: Float,
  widthPx: Float,
): LayeredTimeDomainProbeMarkerProjection? {
  if (!marker.isBound) return null
  val pos = marker.positionMeters
  if (!pos.isFinite() || !totalLengthMeters.isFinite() || totalLengthMeters <= 0.0) return null
  if (!leftPx.isFinite() || !widthPx.isFinite() || widthPx <= 0f) return null
  if (pos < 0.0 || pos > totalLengthMeters) return null
  val frac = pos / totalLengthMeters
  if (!frac.isFinite() || frac < 0.0 || frac > 1.0) return null
  val xPx = leftPx + frac.toFloat() * widthPx
  if (!xPx.isFinite()) return null
  return LayeredTimeDomainProbeMarkerProjection(
    marker = marker,
    normalizedFraction = frac,
    xPx = xPx,
  )
}

/**
 * Projects all safely renderable markers in input order, omitting unresolved, out-of-domain,
 * and non-finite entries without throwing or clamping.
 */
fun projectProbeMarkers(
  markers: List<LayeredTimeDomainProbeMarker>,
  totalLengthMeters: Double,
  leftPx: Float,
  widthPx: Float,
): List<LayeredTimeDomainProbeMarkerProjection> =
  markers.mapNotNull { marker ->
    projectProbeMarkerX(
      marker = marker,
      totalLengthMeters = totalLengthMeters,
      leftPx = leftPx,
      widthPx = widthPx,
    )
  }

/**
 * Immutable, defensively sanitized render bundle decoupling Compose Canvas drawing from direct
 * Stage 7A snapshot access.
 *
 * Strictly presentation-only: contains no solver references, mutators, or callbacks.
 */
data class LayeredTimeDomainPlotData(
  val totalLengthMeters: Double,
  val crossSectionAreaM2: Double,
  val boundaryConditions: RelaxationAcousticBoundaryConditions,
  val leftRadiationImpedancePaSPerM: Double,
  val rightRadiationImpedancePaSPerM: Double,
  val regions: List<LayeredRelaxationRegionMetadata>,
  val interfaces: List<LayeredRelaxationInterfaceMetadata>,
  val cellCentersM: DoubleArray,
  val facePositionsM: DoubleArray,
  val pressurePa: DoubleArray,
  val velocityMPerS: DoubleArray,
  val energyDensityJPerM3: DoubleArray,
  val dissipationRateWPerM3: DoubleArray,
  val maxAbsPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  val maxEnergyDensityJPerM3: Double,
  val maxDissipationRateWPerM3: Double,
  val fluxMetrics: LayeredTimeDomainFluxMetrics?,
  val hasInvalidSamples: Boolean,
  val unavailableReason: String? = null,
) {
  val hasRenderableFields: Boolean
    get() = unavailableReason == null &&
      totalLengthMeters.isFinite() &&
      totalLengthMeters > 0.0 &&
      cellCentersM.isNotEmpty() &&
      facePositionsM.size == cellCentersM.size + 1 &&
      pressurePa.size == cellCentersM.size &&
      velocityMPerS.size == facePositionsM.size

  val cellCount: Int get() = pressurePa.size
  val faceCount: Int get() = velocityMPerS.size

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is LayeredTimeDomainPlotData) return false
    return totalLengthMeters == other.totalLengthMeters &&
      crossSectionAreaM2 == other.crossSectionAreaM2 &&
      boundaryConditions == other.boundaryConditions &&
      leftRadiationImpedancePaSPerM == other.leftRadiationImpedancePaSPerM &&
      rightRadiationImpedancePaSPerM == other.rightRadiationImpedancePaSPerM &&
      regions == other.regions &&
      interfaces == other.interfaces &&
      cellCentersM.contentEquals(other.cellCentersM) &&
      facePositionsM.contentEquals(other.facePositionsM) &&
      pressurePa.contentEquals(other.pressurePa) &&
      velocityMPerS.contentEquals(other.velocityMPerS) &&
      energyDensityJPerM3.contentEquals(other.energyDensityJPerM3) &&
      dissipationRateWPerM3.contentEquals(other.dissipationRateWPerM3) &&
      maxAbsPressurePa == other.maxAbsPressurePa &&
      maxAbsVelocityMPerS == other.maxAbsVelocityMPerS &&
      maxEnergyDensityJPerM3 == other.maxEnergyDensityJPerM3 &&
      maxDissipationRateWPerM3 == other.maxDissipationRateWPerM3 &&
      fluxMetrics == other.fluxMetrics &&
      hasInvalidSamples == other.hasInvalidSamples &&
      unavailableReason == other.unavailableReason
  }

  override fun hashCode(): Int {
    var result = totalLengthMeters.hashCode()
    result = 31 * result + cellCentersM.contentHashCode()
    result = 31 * result + facePositionsM.contentHashCode()
    result = 31 * result + pressurePa.contentHashCode()
    result = 31 * result + velocityMPerS.contentHashCode()
    result = 31 * result + (unavailableReason?.hashCode() ?: 0)
    return result
  }
}

/**
 * Pure presentation scale helper keeping `displayGain` strictly visual while guaranteeing a
 * finite, strictly positive denominator to prevent division-by-zero or NaN Canvas coordinates.
 */
fun computeDisplayedAmplitudeScale(
  peakAbsSi: Double,
  floorSi: Double,
  displayGain: Double,
): Double {
  val safeFloor = if (floorSi.isFinite() && floorSi > 0.0) floorSi else 1e-6
  val safePeak = if (peakAbsSi.isFinite() && peakAbsSi >= 0.0) max(peakAbsSi, safeFloor) else safeFloor
  val safeGain = if (displayGain.isFinite() && displayGain > 0.0) displayGain else 1.0
  val scaled = safePeak / safeGain
  return if (scaled.isFinite() && scaled > 0.0) scaled else safeFloor
}

/**
 * Formats an SI scalar value safely for readouts without throwing or printing raw `NaN`/`Infinity`.
 */
fun formatSiValue(value: Double, unit: String, decimals: Int = 2): String {
  if (!value.isFinite()) return "— $unit"
  val absV = abs(value)
  return if (absV > 0.0 && (absV < 1e-3 || absV >= 1e5)) {
    String.format(Locale.US, "%.2e %s", value, unit)
  } else {
    String.format(Locale.US, "%.${decimals}f %s", value, unit)
  }
}

/**
 * Builds an immutable, defensively sanitized [LayeredTimeDomainPlotData] from the supplied
 * Stage 7B-R2.2 configuration and Stage 7A [snapshot] without mutating either input.
 */
fun buildLayeredTimeDomainPlotData(
  configuration: LayeredTimeDomainConfiguration,
  snapshot: LayeredRelaxationSnapshot?,
): LayeredTimeDomainPlotData {
  val params: LayeredRelaxationDuctParameters = configuration.parameters
  val totalLength = params.totalComputationalLengthMeters
  val area = params.crossSectionAreaM2

  if (snapshot == null) {
    return emptyPlotData(
      params = params,
      reason = "Snapshot unavailable — awaiting valid solver state.",
    )
  }
  if (!totalLength.isFinite() || totalLength <= 0.0 || params.regions.isEmpty()) {
    return emptyPlotData(
      params = params,
      reason = "Domain geometry is empty or non-finite.",
    )
  }
  if (snapshot.cellCount <= 0 ||
    snapshot.faceCount != snapshot.cellCount + 1 ||
    snapshot.cellCount != params.cellCount ||
    snapshot.faceCount != params.faceCount ||
    snapshot.boundaryConditions != params.boundaryConditions ||
    snapshot.regions.size != params.regionCount
  ) {
    return emptyPlotData(
      params = params,
      reason = "Snapshot dimensions or boundary conditions do not match active configuration.",
    )
  }

  val pressure = snapshot.pressureCopy()
  val velocity = snapshot.velocityCopy()
  val energyDensity = snapshot.energyDensityCopy()
  val dissipationRate = snapshot.dissipationRateDensityCopy()
  val intensity = snapshot.intensityCopy()
  val cellCenters = snapshot.cellCentersCopy()
  val facePositions = snapshot.facePositionsCopy()

  if (pressure.size != snapshot.cellCount ||
    cellCenters.size != snapshot.cellCount ||
    energyDensity.size != snapshot.cellCount ||
    dissipationRate.size != snapshot.cellCount ||
    velocity.size != snapshot.faceCount ||
    facePositions.size != snapshot.faceCount ||
    intensity.size != snapshot.faceCount
  ) {
    return emptyPlotData(
      params = params,
      reason = "Snapshot field arrays have inconsistent lengths.",
    )
  }

  var hasInvalid = false
  var maxAbsP = 0.0
  var maxEnergyD = 0.0
  var maxDissip = 0.0
  for (i in pressure.indices) {
    val p = pressure[i]
    val cx = cellCenters[i]
    val ed = energyDensity[i]
    val dr = dissipationRate[i]
    if (!p.isFinite() || !cx.isFinite()) {
      hasInvalid = true
    } else {
      val ap = abs(p)
      if (ap > maxAbsP) maxAbsP = ap
    }
    if (!ed.isFinite() || ed < 0.0) {
      hasInvalid = true
    } else if (ed > maxEnergyD) {
      maxEnergyD = ed
    }
    if (!dr.isFinite() || dr < 0.0) {
      hasInvalid = true
    } else if (dr > maxDissip) {
      maxDissip = dr
    }
  }

  var maxAbsU = 0.0
  var peakInteriorIntensity = 0.0
  for (j in velocity.indices) {
    val u = velocity[j]
    val fx = facePositions[j]
    val inten = intensity[j]
    if (!u.isFinite() || !fx.isFinite()) {
      hasInvalid = true
    } else {
      val au = abs(u)
      if (au > maxAbsU) maxAbsU = au
    }
    if (!inten.isFinite()) {
      hasInvalid = true
    } else if (j in 1 until velocity.lastIndex) {
      val ai = abs(inten)
      if (ai > peakInteriorIntensity) peakInteriorIntensity = ai
    }
  }

  val energy: LayeredRelaxationEnergy = snapshot.energy
  val safeArea = if (area.isFinite() && area > 0.0) area else Double.NaN
  val leftI = intensity.first()
  val rightI = intensity.last()
  val leftOutPower = -leftI * safeArea
  val rightOutPower = rightI * safeArea
  val netOutPower = (rightI - leftI) * safeArea
  val fluxFinite = leftI.isFinite() &&
    rightI.isFinite() &&
    leftOutPower.isFinite() &&
    rightOutPower.isFinite() &&
    netOutPower.isFinite() &&
    peakInteriorIntensity.isFinite() &&
    energy.isFinite() &&
    energy.relativeEnergyBalanceResidual.isFinite()
  if (!fluxFinite) hasInvalid = true

  val fluxMetrics = LayeredTimeDomainFluxMetrics(
    leftIntensityWPerM2 = leftI,
    rightIntensityWPerM2 = rightI,
    leftOutwardPowerW = leftOutPower,
    rightOutwardPowerW = rightOutPower,
    netOutwardPowerW = netOutPower,
    peakAbsInteriorIntensityWPerM2 = peakInteriorIntensity,
    cumulativeLeftOutflowJ = energy.leftBoundaryEnergyOutflow,
    cumulativeRightOutflowJ = energy.rightBoundaryEnergyOutflow,
    cumulativeOutflowJ = energy.cumulativeBoundaryEnergyOutflow,
    cumulativeDissipationJ = energy.cumulativeRelaxationDissipation,
    storedTotalEnergyJ = energy.storedTotalEnergy,
    kineticEnergyJ = energy.kineticEnergy,
    strainEnergyJ = energy.strainEnergy,
    relaxationMemoryEnergyJ = energy.relaxationMemoryEnergy,
    initialTotalEnergyJ = energy.initialTotalEnergy,
    relativeBalanceResidual = energy.relativeEnergyBalanceResidual,
    isFinite = fluxFinite,
  )

  return LayeredTimeDomainPlotData(
    totalLengthMeters = totalLength,
    crossSectionAreaM2 = area,
    boundaryConditions = snapshot.boundaryConditions,
    leftRadiationImpedancePaSPerM = snapshot.leftRadiationImpedancePaSPerM,
    rightRadiationImpedancePaSPerM = snapshot.rightRadiationImpedancePaSPerM,
    regions = snapshot.regions.toList(),
    interfaces = snapshot.interfaces.toList(),
    cellCentersM = cellCenters,
    facePositionsM = facePositions,
    pressurePa = pressure,
    velocityMPerS = velocity,
    energyDensityJPerM3 = energyDensity,
    dissipationRateWPerM3 = dissipationRate,
    maxAbsPressurePa = maxAbsP,
    maxAbsVelocityMPerS = maxAbsU,
    maxEnergyDensityJPerM3 = maxEnergyD,
    maxDissipationRateWPerM3 = maxDissip,
    fluxMetrics = fluxMetrics,
    hasInvalidSamples = hasInvalid,
    unavailableReason = null,
  )
}

private fun emptyPlotData(
  params: LayeredRelaxationDuctParameters,
  reason: String,
): LayeredTimeDomainPlotData = LayeredTimeDomainPlotData(
  totalLengthMeters = params.totalComputationalLengthMeters,
  crossSectionAreaM2 = params.crossSectionAreaM2,
  boundaryConditions = params.boundaryConditions,
  leftRadiationImpedancePaSPerM = params.leftRadiationImpedancePaSPerM,
  rightRadiationImpedancePaSPerM = params.rightRadiationImpedancePaSPerM,
  regions = params.regions.toList(),
  interfaces = params.interfaces.toList(),
  cellCentersM = DoubleArray(0),
  facePositionsM = DoubleArray(0),
  pressurePa = DoubleArray(0),
  velocityMPerS = DoubleArray(0),
  energyDensityJPerM3 = DoubleArray(0),
  dissipationRateWPerM3 = DoubleArray(0),
  maxAbsPressurePa = 0.0,
  maxAbsVelocityMPerS = 0.0,
  maxEnergyDensityJPerM3 = 0.0,
  maxDissipationRateWPerM3 = 0.0,
  fluxMetrics = null,
  hasInvalidSamples = false,
  unavailableReason = reason,
)

/**
 * Standalone, stateless Compose visualization for the Layered Time-Domain Acoustic Laboratory.
 *
 * Strictly read-only rendering: contains no animation loops, frame callbacks, engine stepping,
 * playback controls, region editors, or state mutation.
 */
@Composable
fun LayeredTimeDomainVisualization(
  uiState: LayeredTimeDomainUiState,
  snapshot: LayeredRelaxationSnapshot?,
  modifier: Modifier = Modifier,
  probeMarkers: List<LayeredTimeDomainProbeMarker> = emptyList(),
) {
  val plotData = remember(uiState.configuration, snapshot) {
    buildLayeredTimeDomainPlotData(
      configuration = uiState.configuration,
      snapshot = snapshot,
    )
  }
  LayeredTimeDomainVisualizationContent(
    data = plotData,
    selectedRegionIndex = uiState.selectedRegionIndex,
    displaySettings = uiState.displaySettings,
    simulationTimeSeconds = snapshot?.timeSeconds ?: uiState.simulationTimeSeconds,
    stepCount = snapshot?.stepCount ?: uiState.stepCount,
    playbackLabel = uiState.playbackState.label,
    modifier = modifier,
    probeMarkers = probeMarkers,
  )
}

/**
 * Stateless inner rendering entry point accepting pre-sanitized [LayeredTimeDomainPlotData].
 */
@Composable
fun LayeredTimeDomainVisualizationContent(
  data: LayeredTimeDomainPlotData,
  selectedRegionIndex: Int,
  displaySettings: LayeredTimeDomainDisplaySettings,
  simulationTimeSeconds: Double,
  stepCount: Long,
  playbackLabel: String,
  modifier: Modifier = Modifier,
  probeMarkers: List<LayeredTimeDomainProbeMarker> = emptyList(),
) {
  val safeGain = remember(displaySettings.displayGain) {
    if (displaySettings.displayGain.isFinite() && displaySettings.displayGain > 0.0) {
      displaySettings.displayGain
    } else {
      1.0
    }
  }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .testTag("layered_td_visualization"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    HeaderStatusStrip(
      simulationTimeSeconds = simulationTimeSeconds,
      stepCount = stepCount,
      playbackLabel = playbackLabel,
      boundaryConditions = data.boundaryConditions,
      displayGain = safeGain,
    )

    if (data.unavailableReason != null) {
      DataWarningBanner(
        message = data.unavailableReason,
        isError = true,
      )
    } else if (data.hasInvalidSamples) {
      DataWarningBanner(
        message = "Some snapshot values were non-finite or negative and were omitted from plotted traces.",
        isError = false,
      )
    }

    LayeredTimeDomainDuctCard(
      data = data,
      selectedRegionIndex = selectedRegionIndex,
      displaySettings = displaySettings,
      safeDisplayGain = safeGain,
      probeMarkers = probeMarkers,
    )

    LayeredTimeDomainPressurePlotCard(
      data = data,
      displaySettings = displaySettings,
      safeDisplayGain = safeGain,
    )

    LayeredTimeDomainVelocityPlotCard(
      data = data,
      displaySettings = displaySettings,
      safeDisplayGain = safeGain,
    )

    LayeredTimeDomainEnergyFluxCard(data = data)
  }
}

@Composable
private fun HeaderStatusStrip(
  simulationTimeSeconds: Double,
  stepCount: Long,
  playbackLabel: String,
  boundaryConditions: RelaxationAcousticBoundaryConditions,
  displayGain: Double,
) {
  Surface(
    color = LabSurfaceElevated,
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("layered_td_header"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Layered Time-Domain Field",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$playbackLabel • step $stepCount • ${boundaryConditions.label}",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Column(horizontalAlignment = Alignment.End) {
        Text(
          text = "t = ${formatSiValue(simulationTimeSeconds, "s", decimals = 5)}",
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabTokens.colors.branches.accentFor(LabBranchId.ACOUSTICS),
        )
        Text(
          text = String.format(Locale.US, "gain %.2f× (visual only)", displayGain),
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
          modifier = Modifier.testTag("layered_td_gain_badge"),
        )
      }
    }
  }
}

@Composable
private fun DataWarningBanner(
  message: String,
  isError: Boolean,
) {
  val accent = if (isError) LabDanger else LabAmber
  Surface(
    color = accent.copy(alpha = 0.12f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
    modifier = Modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {}
      .testTag("layered_td_data_warning"),
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodySmall,
      color = LabTextPrimary,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayeredTimeDomainDuctCard(
  data: LayeredTimeDomainPlotData,
  selectedRegionIndex: Int,
  displaySettings: LayeredTimeDomainDisplaySettings,
  safeDisplayGain: Double,
  modifier: Modifier = Modifier,
  probeMarkers: List<LayeredTimeDomainProbeMarker> = emptyList(),
) {
  val boundaryDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) }
  val ifaceDash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 5f)) }
  val probeDisabledDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 4f)) }
  val diamondPath = remember { Path() }
  val regionAccentMap = remember(data.regions) { buildRegionAccentColors(data.regions) }
  val renderedProbeCount = remember(probeMarkers, data.totalLengthMeters) {
    probeMarkers.count { m ->
      projectProbeMarkerX(m, data.totalLengthMeters, leftPx = 0f, widthPx = 1f) != null
    }
  }
  val reboundDisabledCount = remember(probeMarkers, data.totalLengthMeters) {
    probeMarkers.count { m ->
      m.isReboundDisabled && !m.enabled && m.isBound &&
        projectProbeMarkerX(m, data.totalLengthMeters, leftPx = 0f, widthPx = 1f) != null
    }
  }
  val ductContentDescription = remember(
    data,
    safeDisplayGain,
    probeMarkers,
    renderedProbeCount,
    reboundDisabledCount,
  ) {
    buildString {
      append("Layered acoustic duct geometry with ")
      append(data.regions.count { it.isReferenceBuffer })
      append(" hatched computational reference buffers and ")
      append(data.regions.count { !it.isReferenceBuffer })
      append(" solid physical interior layers. ")
      append("Left boundary: ")
      append(boundaryTypeLabel(data.boundaryConditions.left))
      append(". Right boundary: ")
      append(boundaryTypeLabel(data.boundaryConditions.right))
      append(". Domain length ")
      append(formatSiValue(data.totalLengthMeters, "m"))
      append(". Display gain ")
      append(String.format(Locale.US, "%.2f", safeDisplayGain))
      append("x visual only.")
      if (probeMarkers.isNotEmpty()) {
        val skippedCount = probeMarkers.size - renderedProbeCount
        append(" ")
        append(renderedProbeCount)
        append(" probe marker(s) overlaid on duct")
        if (reboundDisabledCount > 0) {
          append(", ")
          append(reboundDisabledCount)
          append(" rebound but disabled")
        }
        if (skippedCount > 0) {
          append(", ")
          append(skippedCount)
          append(" unresolved or out-of-domain probe(s) omitted")
        }
        append(".")
      }
    }
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("layered_td_duct_card"),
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
          text = "Layered Duct Geometry",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = "L = ${formatSiValue(data.totalLengthMeters, "m")} • ${data.cellCount} cells",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextSecondary,
        )
      }

      // Boundary type badges (explicitly qualifying characteristic radiation as approximate).
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BoundaryChip(
          side = "Left x=0",
          condition = data.boundaryConditions.left,
          radiationImpedance = data.leftRadiationImpedancePaSPerM,
          modifier = Modifier.testTag("layered_td_boundary_left"),
        )
        BoundaryChip(
          side = "Right x=${formatSiValue(data.totalLengthMeters, "m", 2)}",
          condition = data.boundaryConditions.right,
          radiationImpedance = data.rightRadiationImpedancePaSPerM,
          modifier = Modifier.testTag("layered_td_boundary_right"),
        )
      }

      if (data.boundaryConditions.hasRadiatingEnd) {
        Text(
          text = "Characteristic radiation is a 1st-order local impedance approximation (not mathematically exact).",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
          color = LabAmber,
          modifier = Modifier.testTag("layered_td_boundary_approx_note"),
        )
      }

      // Region type legend: hatched computational buffers vs solid physical layers.
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        data.regions.forEachIndexed { idx, region ->
          val accent = regionAccentMap.getOrElse(idx) { LabAmber }
          val isSelected = idx == selectedRegionIndex
          RegionLegendChip(
            region = region,
            accent = accent,
            isSelected = isSelected,
            modifier = Modifier.testTag("layered_td_region_chip_${region.regionIndex}"),
          )
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(164.dp)
          .semantics { contentDescription = ductContentDescription }
          .testTag("layered_td_duct_canvas"),
      ) {
        drawRect(color = LabCanvasBg, size = size)
        val totalLen = data.totalLengthMeters
        if (!totalLen.isFinite() || totalLen <= 0.0) return@Canvas

        val padX = 28.dp.toPx()
        val ductTop = 24.dp.toPx()
        val ductBottom = size.height - 32.dp.toPx()
        val ductHeight = (ductBottom - ductTop).coerceAtLeast(16f)
        val ductWidth = (size.width - 2f * padX).coerceAtLeast(16f)
        val ductMidY = ductTop + ductHeight * 0.5f

        fun xForMeters(xM: Double): Float {
          if (!xM.isFinite()) return padX
          return padX + ((xM / totalLen).coerceIn(0.0, 1.0)).toFloat() * ductWidth
        }

        // 1. Region fills: diagonal hatching for computational reference buffers, solid tint for physical interior layers.
        data.regions.forEachIndexed { idx, region ->
          val x0 = xForMeters(region.startMeters)
          val x1 = xForMeters(region.endMeters)
          val widthPx = (x1 - x0).coerceAtLeast(0f)
          if (widthPx <= 0f) return@forEachIndexed
          val accent = regionAccentMap.getOrElse(idx) { LabAmber }

          if (region.isReferenceBuffer) {
            drawRect(
              color = ReferenceBufferAccent.copy(alpha = 0.05f),
              topLeft = Offset(x0, ductTop),
              size = Size(widthPx, ductHeight),
            )
            drawDiagonalHatching(
              left = x0,
              top = ductTop,
              width = widthPx,
              height = ductHeight,
              color = ReferenceBufferAccent.copy(alpha = 0.28f),
              spacingPx = 10.dp.toPx(),
              strokeWidthPx = 1.dp.toPx(),
            )
            drawRect(
              color = ReferenceBufferAccent.copy(alpha = 0.45f),
              topLeft = Offset(x0, ductTop - 6.dp.toPx()),
              size = Size(widthPx, 3.dp.toPx()),
            )
          } else {
            drawRect(
              color = accent.copy(alpha = 0.16f),
              topLeft = Offset(x0, ductTop),
              size = Size(widthPx, ductHeight),
            )
            drawRect(
              color = accent.copy(alpha = 0.90f),
              topLeft = Offset(x0, ductTop - 6.dp.toPx()),
              size = Size(widthPx, 4.dp.toPx()),
            )
          }

          if (region.regionIndex == selectedRegionIndex) {
            drawRect(
              color = LabBorderFocused.copy(alpha = 0.70f),
              topLeft = Offset(x0, ductTop),
              size = Size(widthPx, ductHeight),
              style = Stroke(width = 1.5.dp.toPx()),
            )
          }
        }

        // 2. Live staggered cell-center pressure heatmap using exact face interval geometry.
        if (data.hasRenderableFields) {
          val pScale = computeDisplayedAmplitudeScale(
            peakAbsSi = data.maxAbsPressurePa,
            floorSi = MIN_PRESSURE_FLOOR_PA,
            displayGain = safeDisplayGain,
          )
          for (i in 0 until data.cellCount) {
            val pVal = data.pressurePa[i]
            val fL = data.facePositionsM[i]
            val fR = data.facePositionsM[i + 1]
            if (!pVal.isFinite() || !fL.isFinite() || !fR.isFinite()) continue
            val xL = xForMeters(fL)
            val xR = xForMeters(fR)
            val cellW = (xR - xL).coerceAtLeast(0.5f)
            val normP = (pVal / pScale).coerceIn(-1.0, 1.0).toFloat()
            val alpha = abs(normP) * 0.72f
            if (alpha > 0.01f) {
              val color = if (normP >= 0f) LabCoral.copy(alpha = alpha) else LabCyan.copy(alpha = alpha)
              drawRect(
                color = color,
                topLeft = Offset(xL, ductTop),
                size = Size(cellW + 0.5f, ductHeight),
              )
            }
          }

          // Optional energy density overlay (bottom bar band inside duct).
          if (displaySettings.showEnergyDensityOverlay) {
            val eScale = computeDisplayedAmplitudeScale(
              peakAbsSi = data.maxEnergyDensityJPerM3,
              floorSi = MIN_ENERGY_DENSITY_FLOOR,
              displayGain = safeDisplayGain,
            )
            val bandH = ductHeight * 0.24f
            for (i in 0 until data.cellCount) {
              val eVal = data.energyDensityJPerM3[i]
              val fL = data.facePositionsM[i]
              val fR = data.facePositionsM[i + 1]
              if (!eVal.isFinite() || eVal <= 0.0 || !fL.isFinite() || !fR.isFinite()) continue
              val xL = xForMeters(fL)
              val xR = xForMeters(fR)
              val frac = (eVal / eScale).coerceIn(0.0, 1.0).toFloat()
              if (frac > 0.01f) {
                drawRect(
                  color = LabAmber.copy(alpha = 0.55f),
                  topLeft = Offset(xL, ductBottom - frac * bandH),
                  size = Size((xR - xL).coerceAtLeast(0.5f), frac * bandH),
                )
              }
            }
          }

          // Optional relaxation dissipation overlay (top bar band inside duct).
          if (displaySettings.showDissipationOverlay) {
            val dScale = computeDisplayedAmplitudeScale(
              peakAbsSi = data.maxDissipationRateWPerM3,
              floorSi = MIN_DISSIPATION_FLOOR,
              displayGain = safeDisplayGain,
            )
            val bandH = ductHeight * 0.22f
            for (i in 0 until data.cellCount) {
              val dVal = data.dissipationRateWPerM3[i]
              val fL = data.facePositionsM[i]
              val fR = data.facePositionsM[i + 1]
              if (!dVal.isFinite() || dVal <= 0.0 || !fL.isFinite() || !fR.isFinite()) continue
              val xL = xForMeters(fL)
              val xR = xForMeters(fR)
              val frac = (dVal / dScale).coerceIn(0.0, 1.0).toFloat()
              if (frac > 0.01f) {
                drawRect(
                  color = LabDanger.copy(alpha = 0.55f),
                  topLeft = Offset(xL, ductTop),
                  size = Size((xR - xL).coerceAtLeast(0.5f), frac * bandH),
                )
              }
            }
          }
        }

        // Centerline.
        drawLine(
          color = LabBorderSubtle,
          start = Offset(padX, ductMidY),
          end = Offset(padX + ductWidth, ductMidY),
          strokeWidth = 1.dp.toPx(),
          pathEffect = boundaryDash,
        )

        // 3. Staggered face-velocity arrows at exact face positions.
        if (data.hasRenderableFields && displaySettings.showVelocityArrows) {
          val uScale = computeDisplayedAmplitudeScale(
            peakAbsSi = data.maxAbsVelocityMPerS,
            floorSi = MIN_VELOCITY_FLOOR_M_PER_S,
            displayGain = safeDisplayGain,
          )
          val stride = max(1, data.cellCount / 18)
          val maxArrowPx = 18.dp.toPx()
          for (j in 0 until data.faceCount step stride) {
            val uVal = data.velocityMPerS[j]
            val fxM = data.facePositionsM[j]
            if (!uVal.isFinite() || !fxM.isFinite()) continue
            val normU = (uVal / uScale).coerceIn(-1.0, 1.0).toFloat()
            if (abs(normU) < 0.05f) continue
            val fx = xForMeters(fxM)
            val endX = (fx + normU * maxArrowPx).coerceIn(padX, padX + ductWidth)
            val color = if (normU > 0f) LabEmerald else LabAmber
            drawLine(
              color = color,
              start = Offset(fx, ductMidY),
              end = Offset(endX, ductMidY),
              strokeWidth = 2.dp.toPx(),
              cap = StrokeCap.Round,
            )
            val dir = if (normU > 0f) 1f else -1f
            val head = 4.dp.toPx()
            drawLine(color, Offset(endX, ductMidY), Offset(endX - dir * head, ductMidY - head * 0.7f), 1.8.dp.toPx())
            drawLine(color, Offset(endX, ductMidY), Offset(endX - dir * head, ductMidY + head * 0.7f), 1.8.dp.toPx())
          }
        }

        // 4. Exact layer-interface markers.
        if (displaySettings.showInterfaceMarkers) {
          data.interfaces.forEach { iface ->
            if (!iface.positionMeters.isFinite()) return@forEach
            val ix = xForMeters(iface.positionMeters)
            drawLine(
              color = LabTextPrimary,
              start = Offset(ix, ductTop - 8.dp.toPx()),
              end = Offset(ix, ductBottom + 6.dp.toPx()),
              strokeWidth = 2.dp.toPx(),
              pathEffect = ifaceDash,
            )
            drawCircle(
              color = LabTextPrimary,
              radius = 3.dp.toPx(),
              center = Offset(ix, ductBottom + 8.dp.toPx()),
            )
          }
        }

        // 5. Duct horizontal walls.
        drawLine(LabTextSecondary, Offset(padX, ductTop), Offset(padX + ductWidth, ductTop), 2.dp.toPx())
        drawLine(LabTextSecondary, Offset(padX, ductBottom), Offset(padX + ductWidth, ductBottom), 2.dp.toPx())

        // 6. Distinct endpoint boundary symbols (left & right).
        drawBoundaryMarker(
          x = padX,
          top = ductTop,
          bottom = ductBottom,
          isLeft = true,
          condition = data.boundaryConditions.left,
          dashEffect = boundaryDash,
        )
        drawBoundaryMarker(
          x = padX + ductWidth,
          top = ductTop,
          bottom = ductBottom,
          isLeft = false,
          condition = data.boundaryConditions.right,
          dashEffect = boundaryDash,
        )

        // 7. Coordinate ruler ticks.
        val rulerY = ductBottom + 16.dp.toPx()
        drawLine(LabTextMuted, Offset(padX, rulerY), Offset(padX + ductWidth, rulerY), 1.dp.toPx())
        drawLine(LabTextMuted, Offset(padX, rulerY - 4.dp.toPx()), Offset(padX, rulerY + 4.dp.toPx()), 1.dp.toPx())
        drawLine(LabTextMuted, Offset(padX + ductWidth, rulerY - 4.dp.toPx()), Offset(padX + ductWidth, rulerY + 4.dp.toPx()), 1.dp.toPx())
        data.interfaces.forEach { iface ->
          if (!iface.positionMeters.isFinite()) return@forEach
          val ix = xForMeters(iface.positionMeters)
          drawLine(LabTextPrimary, Offset(ix, rulerY - 3.dp.toPx()), Offset(ix, rulerY + 3.dp.toPx()), 1.2.dp.toPx())
        }

        // 8. Optional read-only acoustic probe markers (strictly un-clamped exact coordinates).
        if (probeMarkers.isNotEmpty()) {
          val projected = projectProbeMarkers(
            markers = probeMarkers,
            totalLengthMeters = totalLen,
            leftPx = padX,
            widthPx = ductWidth,
          )
          val pinTopY = ductTop - 13.dp.toPx()
          val stemBottomY = ductBottom + 10.dp.toPx()
          val markerRadiusPx = 4.5.dp.toPx()
          val strokePx = 1.6.dp.toPx()
          projected.forEach { proj ->
            drawProbeMarkerOnDuct(
              projection = proj,
              pinTopY = pinTopY,
              stemBottomY = stemBottomY,
              radiusPx = markerRadiusPx,
              strokePx = strokePx,
              disabledDash = probeDisabledDash,
              diamondPath = diamondPath,
            )
          }
        }
      }

      // Exact interface coordinate summary row.
      if (data.interfaces.isNotEmpty()) {
        val ifaceSummary = data.interfaces.joinToString("  •  ") {
          "x${it.interfaceIndex + 1} = ${formatSiValue(it.positionMeters, "m")}"
        }
        Text(
          text = "Interfaces: $ifaceSummary",
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabTextPrimary,
          modifier = Modifier.testTag("layered_td_interfaces_row"),
        )
      }

      // Read-only probe marker legend strip (omitted completely when probeMarkers is empty).
      if (probeMarkers.isNotEmpty()) {
        FlowRow(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("layered_td_probe_overlay_legend"),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          probeMarkers.forEach { marker ->
            key(marker.id) {
              val isProjected = projectProbeMarkerX(
                marker = marker,
                totalLengthMeters = data.totalLengthMeters,
                leftPx = 0f,
                widthPx = 1f,
              ) != null
              ProbeMarkerChip(
                marker = marker,
                isProjected = isProjected,
                modifier = Modifier.testTag("layered_td_probe_marker_${marker.id}"),
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "0 m → ${formatSiValue(data.totalLengthMeters, "m")}",
          style = MonoReadoutStyle.copy(fontSize = 9.sp),
          color = LabTextMuted,
        )
        Text(
          text = "Hatched: Ref. Buffer • Solid: Physical • +u→ (green) / ←−u (amber)",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
          color = LabTextSecondary,
          textAlign = TextAlign.End,
          modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
      }
    }
  }
}

@Composable
private fun BoundaryChip(
  side: String,
  condition: RelaxationEndCondition,
  radiationImpedance: Double,
  modifier: Modifier = Modifier,
) {
  val accent = when (condition) {
    RelaxationEndCondition.RIGID_CLOSED -> LabTextPrimary
    RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> LabCyan
    RelaxationEndCondition.RADIATING_CHARACTERISTIC -> LabAmber
  }
  val label = when (condition) {
    RelaxationEndCondition.RIGID_CLOSED -> "Rigid (u = 0)"
    RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> "Open (p′ = 0)"
    RelaxationEndCondition.RADIATING_CHARACTERISTIC ->
      "Radiating ~approx. (Z=${formatSiValue(radiationImpedance, "Pa·s/m", 0)})"
  }
  Surface(
    color = accent.copy(alpha = 0.12f),
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    modifier = modifier.semantics {
      contentDescription = "$side boundary: $label"
    },
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
      Text(
        text = side,
        style = MonoReadoutStyle.copy(fontSize = 8.sp),
        color = LabTextMuted,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
        color = accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun RegionLegendChip(
  region: LayeredRelaxationRegionMetadata,
  accent: Color,
  isSelected: Boolean,
  modifier: Modifier = Modifier,
) {
  val kindLabel = if (region.isReferenceBuffer) "Computational Buffer" else "Physical Layer"
  val lengthLabel = if (region.isReferenceBuffer) {
    "buf ${formatSiValue(region.lengthMeters, "m")}"
  } else {
    "d = ${formatSiValue(region.lengthMeters, "m")}"
  }
  val borderColor = if (isSelected) LabBorderFocused else accent.copy(alpha = 0.45f)
  val bgColor = if (region.isReferenceBuffer) ReferenceBufferAccent.copy(alpha = 0.08f) else accent.copy(alpha = 0.14f)
  val desc = buildString {
    append("Region ")
    append(region.regionIndex + 1)
    append(": ")
    append(region.label)
    append(", ")
    append(kindLabel)
    append(", length ")
    append(formatSiValue(region.lengthMeters, "m"))
    append(", dx ")
    append(formatSiValue(region.dxMeters, "m", 4))
    append(", rho ")
    append(formatSiValue(region.material.densityKgPerM3, "kg/m³"))
    append(", c0 ")
    append(formatSiValue(region.material.relaxedSoundSpeedMPerS, "m/s", 0))
  }

  Surface(
    color = bgColor,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
    modifier = modifier.semantics { contentDescription = desc },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      // Swatch visually matching hatched computational buffer vs solid physical layer.
      Canvas(modifier = Modifier.size(12.dp)) {
        if (region.isReferenceBuffer) {
          drawRect(color = ReferenceBufferAccent.copy(alpha = 0.12f), size = size)
          drawDiagonalHatching(
            left = 0f,
            top = 0f,
            width = size.width,
            height = size.height,
            color = ReferenceBufferAccent.copy(alpha = 0.75f),
            spacingPx = 4.dp.toPx(),
            strokeWidthPx = 1.dp.toPx(),
          )
          drawRect(
            color = ReferenceBufferAccent.copy(alpha = 0.7f),
            size = size,
            style = Stroke(width = 1.dp.toPx()),
          )
        } else {
          drawRect(color = accent.copy(alpha = 0.85f), size = size)
        }
      }
      Column {
        Text(
          text = "${region.label} (${if (region.isReferenceBuffer) "Ref. Buffer" else "Physical"})",
          style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
          ),
          color = if (region.isReferenceBuffer) LabTextSecondary else accent,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$lengthLabel • Δx=${formatSiValue(region.dxMeters, "m", 3)}",
          style = MonoReadoutStyle.copy(fontSize = 8.sp),
          color = LabTextMuted,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
fun LayeredTimeDomainPressurePlotCard(
  data: LayeredTimeDomainPlotData,
  displaySettings: LayeredTimeDomainDisplaySettings,
  safeDisplayGain: Double,
  modifier: Modifier = Modifier,
) {
  val visualScalePa = remember(data.maxAbsPressurePa, safeDisplayGain) {
    computeDisplayedAmplitudeScale(
      peakAbsSi = data.maxAbsPressurePa,
      floorSi = MIN_PRESSURE_FLOOR_PA,
      displayGain = safeDisplayGain,
    )
  }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) }
  val peakText = "max |p′| = ${formatSiValue(data.maxAbsPressurePa, "Pa")}"
  val scaleText = "±${formatSiValue(visualScalePa, "Pa")} visual"
  val plotDescription =
    "Pressure perturbation p′(x) plot in Pascals versus position x in meters. $peakText. Vertical display scale $scaleText using gain ${String.format(Locale.US, "%.2f", safeDisplayGain)}x visual only."

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("layered_td_pressure_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Pressure Perturbation p′(x) [Pa]",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = peakText,
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabCoral,
          modifier = Modifier.testTag("layered_td_pressure_peak"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Vertical SI axis labels.
        Column(
          modifier = Modifier
            .width(62.dp)
            .height(128.dp)
            .padding(end = 4.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End,
        ) {
          Text(
            text = "+${formatSiValue(visualScalePa, "Pa", 1)}",
            style = MonoReadoutStyle.copy(fontSize = 8.sp),
            color = LabTextMuted,
            modifier = Modifier.testTag("layered_td_pressure_scale"),
          )
          Text(
            text = "0 Pa",
            style = MonoReadoutStyle.copy(fontSize = 8.sp),
            color = LabTextMuted,
          )
          Text(
            text = "−${formatSiValue(visualScalePa, "Pa", 1)}",
            style = MonoReadoutStyle.copy(fontSize = 8.sp),
            color = LabTextMuted,
          )
        }

        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(128.dp)
            .semantics { contentDescription = plotDescription }
            .testTag("layered_td_pressure_canvas"),
        ) {
          drawRect(color = LabCanvasBg, size = size)
          val totalLen = data.totalLengthMeters
          if (!totalLen.isFinite() || totalLen <= 0.0) return@Canvas
          val padY = 8.dp.toPx()
          val w = size.width.coerceAtLeast(10f)
          val h = (size.height - 2f * padY).coerceAtLeast(10f)
          val midY = padY + h * 0.5f

          drawPlotBackdrop(
            data = data,
            w = w,
            top = padY,
            height = h,
            showInterfaces = displaySettings.showInterfaceMarkers,
            dashEffect = dash,
          )
          drawLine(LabBorderSubtle, Offset(0f, midY), Offset(w, midY), 1.dp.toPx())

          if (data.hasRenderableFields) {
            drawSafeSeriesPath(
              positionsM = data.cellCentersM,
              values = data.pressurePa,
              totalLengthMeters = totalLen,
              scale = visualScalePa,
              w = w,
              midY = midY,
              halfAmplitudePx = h * 0.46f,
              color = LabCoral,
              strokeWidthPx = 2.dp.toPx(),
            )
          }

          if (data.boundaryConditions.left == RelaxationEndCondition.OPEN_PRESSURE_RELEASE) {
            drawCircle(LabCyan, radius = 4.dp.toPx(), center = Offset(4.dp.toPx(), midY), style = Stroke(1.8.dp.toPx()))
          }
          if (data.boundaryConditions.right == RelaxationEndCondition.OPEN_PRESSURE_RELEASE) {
            drawCircle(LabCyan, radius = 4.dp.toPx(), center = Offset(w - 4.dp.toPx(), midY), style = Stroke(1.8.dp.toPx()))
          }
        }
      }

      AxisFooterRow(
        totalLengthMeters = data.totalLengthMeters,
        legend = "Cell centers (${data.cellCount}) • Display gain scales amplitude only",
      )
    }
  }
}

@Composable
fun LayeredTimeDomainVelocityPlotCard(
  data: LayeredTimeDomainPlotData,
  displaySettings: LayeredTimeDomainDisplaySettings,
  safeDisplayGain: Double,
  modifier: Modifier = Modifier,
) {
  val visualScaleU = remember(data.maxAbsVelocityMPerS, safeDisplayGain) {
    computeDisplayedAmplitudeScale(
      peakAbsSi = data.maxAbsVelocityMPerS,
      floorSi = MIN_VELOCITY_FLOOR_M_PER_S,
      displayGain = safeDisplayGain,
    )
  }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) }
  val peakText = "max |u| = ${formatSiValue(data.maxAbsVelocityMPerS, "m/s", 4)}"
  val scaleText = "±${formatSiValue(visualScaleU, "m/s", 3)} visual"
  val plotDescription =
    "Particle velocity u(x) plot in meters per second versus position x in meters on staggered faces. $peakText. Vertical display scale $scaleText using gain ${String.format(Locale.US, "%.2f", safeDisplayGain)}x visual only."

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .testTag("layered_td_velocity_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Particle Velocity u(x) [m/s]",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = peakText,
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = LabEmerald,
          modifier = Modifier.testTag("layered_td_velocity_peak"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .width(62.dp)
            .height(128.dp)
            .padding(end = 4.dp),
          verticalArrangement = Arrangement.SpaceBetween,
          horizontalAlignment = Alignment.End,
        ) {
          Text(
            text = "+${formatSiValue(visualScaleU, "m/s", 3)}",
            style = MonoReadoutStyle.copy(fontSize = 8.sp),
            color = LabTextMuted,
            modifier = Modifier.testTag("layered_td_velocity_scale"),
          )
          Text(
            text = "0 m/s",
            style = MonoReadoutStyle.copy(fontSize = 8.sp),
            color = LabTextMuted,
          )
          Text(
            text = "−${formatSiValue(visualScaleU, "m/s", 3)}",
            style = MonoReadoutStyle.copy(fontSize = 8.sp),
            color = LabTextMuted,
          )
        }

        Canvas(
          modifier = Modifier
            .weight(1f)
            .height(128.dp)
            .semantics { contentDescription = plotDescription }
            .testTag("layered_td_velocity_canvas"),
        ) {
          drawRect(color = LabCanvasBg, size = size)
          val totalLen = data.totalLengthMeters
          if (!totalLen.isFinite() || totalLen <= 0.0) return@Canvas
          val padY = 8.dp.toPx()
          val w = size.width.coerceAtLeast(10f)
          val h = (size.height - 2f * padY).coerceAtLeast(10f)
          val midY = padY + h * 0.5f

          drawPlotBackdrop(
            data = data,
            w = w,
            top = padY,
            height = h,
            showInterfaces = displaySettings.showInterfaceMarkers,
            dashEffect = dash,
          )
          drawLine(LabBorderSubtle, Offset(0f, midY), Offset(w, midY), 1.dp.toPx())

          if (data.hasRenderableFields) {
            drawSafeSeriesPath(
              positionsM = data.facePositionsM,
              values = data.velocityMPerS,
              totalLengthMeters = totalLen,
              scale = visualScaleU,
              w = w,
              midY = midY,
              halfAmplitudePx = h * 0.46f,
              color = LabEmerald,
              strokeWidthPx = 2.dp.toPx(),
            )
          }

          if (data.boundaryConditions.left == RelaxationEndCondition.RIGID_CLOSED) {
            drawCircle(LabAmber, radius = 4.dp.toPx(), center = Offset(4.dp.toPx(), midY))
          }
          if (data.boundaryConditions.right == RelaxationEndCondition.RIGID_CLOSED) {
            drawCircle(LabAmber, radius = 4.dp.toPx(), center = Offset(w - 4.dp.toPx(), midY))
          }
        }
      }

      AxisFooterRow(
        totalLengthMeters = data.totalLengthMeters,
        legend = "Staggered faces (${data.faceCount}) • +u rightward / −u leftward",
      )
    }
  }
}

@Composable
private fun AxisFooterRow(
  totalLengthMeters: Double,
  legend: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Spacer(modifier = Modifier.width(62.dp))
    Row(
      modifier = Modifier.weight(1f),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("x = 0 m", style = MonoReadoutStyle.copy(fontSize = 8.sp), color = LabTextMuted)
      Text(
        text = legend,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
        color = LabTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 6.dp),
      )
      Text(
        text = formatSiValue(totalLengthMeters, "m"),
        style = MonoReadoutStyle.copy(fontSize = 8.sp),
        color = LabTextMuted,
      )
    }
  }
}

@Composable
fun LayeredTimeDomainEnergyFluxCard(
  data: LayeredTimeDomainPlotData,
  modifier: Modifier = Modifier,
) {
  val flux = data.fluxMetrics
  val netOutText = if (flux != null && flux.isFinite) {
    formatSiValue(flux.netOutwardPowerW, "W", 3)
  } else {
    "— W"
  }
  val fluxDesc = if (flux != null && flux.isFinite) {
    "Net outward boundary energy flux $netOutText. Left outward power ${formatSiValue(flux.leftOutwardPowerW, "W", 3)}. Right outward power ${formatSiValue(flux.rightOutwardPowerW, "W", 3)}. Cumulative outflow ${formatSiValue(flux.cumulativeOutflowJ, "J", 4)}. Dissipation ${formatSiValue(flux.cumulativeDissipationJ, "J", 4)}."
  } else {
    "Net energy flux unavailable."
  }

  Surface(
    color = LabTokens.colors.surface,
    shape = LabTokens.shapes.card,
    border = BorderStroke(1.dp, LabTokens.colors.borderSubtle),
    modifier = modifier
      .fillMaxWidth()
      .semantics { contentDescription = fluxDesc }
      .testTag("layered_td_energy_flux_card"),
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
          text = "Net Energy Flux & Accounting",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = LabTextPrimary,
        )
        Text(
          text = "Φ_net,out = $netOutText",
          style = MonoReadoutStyle.copy(fontSize = 11.sp),
          color = LabCyan,
          modifier = Modifier.testTag("layered_td_net_flux_value"),
        )
      }

      // Bidirectional flux gauge comparing left vs right outward boundary power.
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(22.dp),
      ) {
        Canvas(
          modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .testTag("layered_td_net_flux_bar"),
        ) {
          drawRect(color = LabCanvasBg, size = size)
          val midX = size.width * 0.5f
          val barH = size.height - 6.dp.toPx()
          val topY = 3.dp.toPx()

          if (flux != null && flux.isFinite) {
            val scaleW = max(
              max(abs(flux.leftOutwardPowerW), abs(flux.rightOutwardPowerW)),
              max(abs(flux.peakAbsInteriorIntensityWPerM2 * data.crossSectionAreaM2), MIN_POWER_FLOOR_W),
            )
            if (scaleW.isFinite() && scaleW > 0.0) {
              val leftFrac = (flux.leftOutwardPowerW / scaleW).coerceIn(0.0, 1.0).toFloat()
              val rightFrac = (flux.rightOutwardPowerW / scaleW).coerceIn(0.0, 1.0).toFloat()
              if (leftFrac > 0.005f) {
                val wPx = leftFrac * (midX - 4.dp.toPx())
                drawRect(
                  color = LabAmber.copy(alpha = 0.85f),
                  topLeft = Offset(midX - wPx, topY),
                  size = Size(wPx, barH),
                )
              }
              if (rightFrac > 0.005f) {
                val wPx = rightFrac * (midX - 4.dp.toPx())
                drawRect(
                  color = LabEmerald.copy(alpha = 0.85f),
                  topLeft = Offset(midX, topY),
                  size = Size(wPx, barH),
                )
              }
            }
          }
          drawLine(LabTextMuted, Offset(midX, 0f), Offset(midX, size.height), 1.5.dp.toPx())
        }
      }

      if (flux != null && flux.isFinite) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "← Left out: ${formatSiValue(flux.leftOutwardPowerW, "W", 3)} (${formatSiValue(flux.leftIntensityWPerM2, "W/m²", 2)})",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabAmber,
          )
          Text(
            text = "Right out: ${formatSiValue(flux.rightOutwardPowerW, "W", 3)} (${formatSiValue(flux.rightIntensityWPerM2, "W/m²", 2)}) →",
            style = MonoReadoutStyle.copy(fontSize = 9.sp),
            color = LabEmerald,
            textAlign = TextAlign.End,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          MetricItem("Stored E", formatSiValue(flux.storedTotalEnergyJ, "J", 4), LabTextPrimary)
          MetricItem("Q_relax", formatSiValue(flux.cumulativeDissipationJ, "J", 4), LabCoral)
          MetricItem("E_out,tot", formatSiValue(flux.cumulativeOutflowJ, "J", 4), LabCyan)
          MetricItem("Residual", String.format(Locale.US, "%.2e", flux.relativeBalanceResidual), LabTextSecondary)
        }
        Text(
          text = "E_kin=${formatSiValue(flux.kineticEnergyJ, "J", 4)} • E_strain=${formatSiValue(flux.strainEnergyJ, "J", 4)} • E_mem=${formatSiValue(flux.relaxationMemoryEnergyJ, "J", 4)} • A=${formatSiValue(data.crossSectionAreaM2, "m²", 3)}",
          style = MonoReadoutStyle.copy(fontSize = 8.sp),
          color = LabTextMuted,
        )
      } else {
        Text(
          text = "Boundary flux and energy accounting unavailable until a valid finite snapshot is supplied.",
          style = MaterialTheme.typography.bodySmall,
          color = LabTextMuted,
        )
      }
    }
  }
}

@Composable
private fun MetricItem(
  label: String,
  value: String,
  color: Color,
) {
  Column {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
      color = LabTextMuted,
    )
    Text(
      text = value,
      style = MonoReadoutStyle.copy(fontSize = 10.sp),
      color = color,
    )
  }
}

private fun buildRegionAccentColors(
  regions: List<LayeredRelaxationRegionMetadata>,
): List<Color> {
  var physicalCounter = 0
  return regions.map { region ->
    if (region.isReferenceBuffer) {
      ReferenceBufferAccent
    } else {
      val color = PhysicalInteriorAccents[physicalCounter % PhysicalInteriorAccents.size]
      physicalCounter++
      color
    }
  }
}

private fun boundaryTypeLabel(condition: RelaxationEndCondition): String = when (condition) {
  RelaxationEndCondition.RIGID_CLOSED -> "Rigid (u=0)"
  RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> "Open (p'=0)"
  RelaxationEndCondition.RADIATING_CHARACTERISTIC -> "Radiating (approx.)"
}

private fun DrawScope.drawDiagonalHatching(
  left: Float,
  top: Float,
  width: Float,
  height: Float,
  color: Color,
  spacingPx: Float,
  strokeWidthPx: Float,
) {
  if (width <= 0f || height <= 0f || spacingPx <= 1f) return
  clipRect(left = left, top = top, right = left + width, bottom = top + height) {
    val startOffset = -height
    var x = startOffset
    while (x <= width + height) {
      drawLine(
        color = color,
        start = Offset(left + x, top + height),
        end = Offset(left + x + height, top),
        strokeWidth = strokeWidthPx,
      )
      x += spacingPx
    }
  }
}

private fun DrawScope.drawBoundaryMarker(
  x: Float,
  top: Float,
  bottom: Float,
  isLeft: Boolean,
  condition: RelaxationEndCondition,
  dashEffect: PathEffect,
) {
  val height = bottom - top
  val wallW = 11.dp.toPx()
  when (condition) {
    RelaxationEndCondition.RIGID_CLOSED -> {
      val rectLeft = if (isLeft) x - wallW else x
      drawRect(
        color = LabTextSecondary.copy(alpha = 0.22f),
        topLeft = Offset(rectLeft, top - 3.dp.toPx()),
        size = Size(wallW, height + 6.dp.toPx()),
      )
      drawDiagonalHatching(
        left = rectLeft,
        top = top - 3.dp.toPx(),
        width = wallW,
        height = height + 6.dp.toPx(),
        color = LabTextPrimary.copy(alpha = 0.60f),
        spacingPx = 6.dp.toPx(),
        strokeWidthPx = 1.2.dp.toPx(),
      )
      drawLine(LabTextPrimary, Offset(x, top - 4.dp.toPx()), Offset(x, bottom + 4.dp.toPx()), 3.dp.toPx())
    }

    RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> {
      drawLine(LabCyan, Offset(x, top), Offset(x, bottom), 2.dp.toPx(), pathEffect = dashEffect)
      drawCircle(LabCyan, radius = 4.dp.toPx(), center = Offset(x, top), style = Stroke(1.8.dp.toPx()))
      drawCircle(LabCyan, radius = 4.dp.toPx(), center = Offset(x, bottom), style = Stroke(1.8.dp.toPx()))
    }

    RelaxationEndCondition.RADIATING_CHARACTERISTIC -> {
      // Sawtooth/chevron outward wave marker signifying approximate local-impedance radiation.
      drawLine(LabAmber, Offset(x, top), Offset(x, bottom), 2.dp.toPx(), pathEffect = dashEffect)
      val dir = if (isLeft) -1f else 1f
      val chevronCount = 3
      val stepY = height / (chevronCount + 1)
      val chevW = 6.dp.toPx()
      val chevH = 5.dp.toPx()
      for (k in 1..chevronCount) {
        val cy = top + k * stepY
        val tipX = x + dir * (chevW + 6.dp.toPx())
        drawLine(LabAmber, Offset(x + dir * 2.dp.toPx(), cy), Offset(tipX, cy), 1.6.dp.toPx())
        drawLine(LabAmber, Offset(tipX, cy), Offset(tipX - dir * chevW * 0.7f, cy - chevH), 1.6.dp.toPx())
        drawLine(LabAmber, Offset(tipX, cy), Offset(tipX - dir * chevW * 0.7f, cy + chevH), 1.6.dp.toPx())
      }
    }
  }
}

private fun DrawScope.drawPlotBackdrop(
  data: LayeredTimeDomainPlotData,
  w: Float,
  top: Float,
  height: Float,
  showInterfaces: Boolean,
  dashEffect: PathEffect,
) {
  val totalLen = data.totalLengthMeters
  if (!totalLen.isFinite() || totalLen <= 0.0) return
  data.regions.forEach { region ->
    if (!region.isReferenceBuffer) return@forEach
    val x0 = ((region.startMeters / totalLen).coerceIn(0.0, 1.0)).toFloat() * w
    val x1 = ((region.endMeters / totalLen).coerceIn(0.0, 1.0)).toFloat() * w
    drawDiagonalHatching(
      left = x0,
      top = top,
      width = (x1 - x0).coerceAtLeast(0f),
      height = height,
      color = ReferenceBufferAccent.copy(alpha = 0.14f),
      spacingPx = 12.dp.toPx(),
      strokeWidthPx = 1.dp.toPx(),
    )
  }
  if (showInterfaces) {
    data.interfaces.forEach { iface ->
      if (!iface.positionMeters.isFinite()) return@forEach
      val ix = ((iface.positionMeters / totalLen).coerceIn(0.0, 1.0)).toFloat() * w
      drawLine(
        color = LabTextMuted.copy(alpha = 0.75f),
        start = Offset(ix, top),
        end = Offset(ix, top + height),
        strokeWidth = 1.2.dp.toPx(),
        pathEffect = dashEffect,
      )
    }
  }
}

private fun DrawScope.drawSafeSeriesPath(
  positionsM: DoubleArray,
  values: DoubleArray,
  totalLengthMeters: Double,
  scale: Double,
  w: Float,
  midY: Float,
  halfAmplitudePx: Float,
  color: Color,
  strokeWidthPx: Float,
) {
  if (!totalLengthMeters.isFinite() || totalLengthMeters <= 0.0 || !scale.isFinite() || scale <= 0.0) return
  val count = minOf(positionsM.size, values.size)
  if (count == 0) return

  val path = Path()
  var hasOpenSegment = false
  var drawnSegments = 0
  for (i in 0 until count) {
    val xm = positionsM[i]
    val v = values[i]
    if (!xm.isFinite() || !v.isFinite()) {
      hasOpenSegment = false
      continue
    }
    val x = ((xm / totalLengthMeters).coerceIn(0.0, 1.0)).toFloat() * w
    val norm = (v / scale).coerceIn(-1.0, 1.0).toFloat()
    val y = midY - norm * halfAmplitudePx
    if (!x.isFinite() || !y.isFinite()) {
      hasOpenSegment = false
      continue
    }
    if (!hasOpenSegment) {
      path.moveTo(x, y)
      hasOpenSegment = true
    } else {
      path.lineTo(x, y)
      drawnSegments++
    }
  }
  if (drawnSegments > 0) {
    drawPath(
      path = path,
      color = color,
      style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
    )
  }
}

private fun DrawScope.drawProbeMarkerOnDuct(
  projection: LayeredTimeDomainProbeMarkerProjection,
  pinTopY: Float,
  stemBottomY: Float,
  radiusPx: Float,
  strokePx: Float,
  disabledDash: PathEffect,
  diamondPath: Path,
) {
  val m = projection.marker
  val x = projection.xPx
  val isReboundDisabled = m.isReboundDisabled && !m.enabled && m.isBound
  val accent = when {
    isReboundDisabled -> LabAmber
    !m.enabled -> LabTextMuted
    m.isAtMaterialInterface -> LabAmber
    m.isReferenceBuffer == true -> LabTextPrimary
    else -> LabCyan
  }
  val isBoundary = m.isAtLeftDomainBoundary || m.isAtRightDomainBoundary

  // Vertical stem aligned strictly at true projected x coordinate.
  drawLine(
    color = accent.copy(
      alpha = when {
        m.enabled -> 0.9f
        isReboundDisabled -> 0.7f
        else -> 0.55f
      },
    ),
    start = Offset(x, pinTopY + radiusPx),
    end = Offset(x, stemBottomY),
    strokeWidth = strokePx,
    pathEffect = if (m.enabled) null else disabledDash,
  )

  val center = Offset(x, pinTopY)
  if (isBoundary) {
    drawCircle(
      color = LabCanvasBg,
      radius = radiusPx + 2.dp.toPx(),
      center = center,
    )
    drawCircle(
      color = accent.copy(
        alpha = when {
          m.enabled -> 0.85f
          isReboundDisabled -> 0.6f
          else -> 0.45f
        },
      ),
      radius = radiusPx + 2.dp.toPx(),
      center = center,
      style = Stroke(width = 1.dp.toPx()),
    )
  }

  when {
    m.isAtMaterialInterface -> {
      diamondPath.reset()
      val r = radiusPx + 1.dp.toPx()
      diamondPath.moveTo(x, pinTopY - r)
      diamondPath.lineTo(x + r, pinTopY)
      diamondPath.lineTo(x, pinTopY + r)
      diamondPath.lineTo(x - r, pinTopY)
      diamondPath.close()
      if (m.enabled) {
        drawPath(path = diamondPath, color = accent)
        drawPath(path = diamondPath, color = LabCanvasBg, style = Stroke(width = 1.dp.toPx()))
      } else {
        drawPath(path = diamondPath, color = LabCanvasBg)
        drawPath(path = diamondPath, color = accent, style = Stroke(width = strokePx))
      }
    }

    m.isReferenceBuffer == true -> {
      val side = radiusPx * 1.8f
      val topLeft = Offset(x - side * 0.5f, pinTopY - side * 0.5f)
      val boxSize = Size(side, side)
      if (m.enabled) {
        drawRect(color = accent, topLeft = topLeft, size = boxSize)
        drawRect(color = LabCanvasBg, topLeft = topLeft, size = boxSize, style = Stroke(width = 1.dp.toPx()))
      } else {
        drawRect(color = LabCanvasBg, topLeft = topLeft, size = boxSize)
        drawRect(color = accent, topLeft = topLeft, size = boxSize, style = Stroke(width = strokePx))
      }
    }

    else -> {
      if (m.enabled) {
        drawCircle(color = accent, radius = radiusPx, center = center)
        drawCircle(color = LabCanvasBg, radius = radiusPx, center = center, style = Stroke(width = 1.dp.toPx()))
      } else {
        drawCircle(color = LabCanvasBg, radius = radiusPx, center = center)
        drawCircle(color = accent, radius = radiusPx, center = center, style = Stroke(width = strokePx))
      }
    }
  }
}

@Composable
private fun ProbeMarkerChip(
  marker: LayeredTimeDomainProbeMarker,
  isProjected: Boolean,
  modifier: Modifier = Modifier,
) {
  val isReboundDisabled =
    marker.isReboundDisabled && !marker.enabled && marker.isBound && isProjected
  val accent = when {
    !marker.isBound || !isProjected -> LabDanger
    isReboundDisabled -> LabAmber
    !marker.enabled -> LabTextMuted
    marker.isAtMaterialInterface -> LabAmber
    marker.isReferenceBuffer == true -> LabTextPrimary
    else -> LabCyan
  }
  val positionText = if (marker.positionMeters.isFinite()) {
    formatSiValue(marker.positionMeters, "m", 3)
  } else {
    "invalid m"
  }
  val kindSummary = when {
    marker.isAtMaterialInterface -> "Interface #${marker.interfaceIndex ?: "?"}"
    marker.isAtLeftDomainBoundary -> "Left boundary"
    marker.isAtRightDomainBoundary -> "Right boundary"
    marker.isReferenceBuffer == true -> "Ref. Buffer"
    marker.isReferenceBuffer == false -> "Physical"
    else -> marker.resolutionStatus.name
  }
  val desc = buildString {
    append("Probe ${marker.label}, id ${marker.id}, ")
    if (marker.positionMeters.isFinite()) {
      append("position $positionText")
    } else {
      append("non-finite position")
    }
    append(
      when {
        isReboundDisabled -> ", rebound but disabled, enable explicitly to record"
        marker.enabled -> ", enabled"
        else -> ", disabled"
      },
    )
    append(", status ${marker.resolutionStatus.name}")
    if (marker.regionIndex != null) {
      append(", region ${marker.regionIndex}")
      marker.regionLabel?.let { append(" $it") }
    }
    when (marker.isReferenceBuffer) {
      true -> append(", reference buffer")
      false -> append(", physical layer")
      null -> Unit
    }
    if (marker.isAtMaterialInterface) {
      append(", exact material interface ${marker.interfaceIndex ?: ""}".trimEnd())
    }
    if (marker.isAtLeftDomainBoundary) append(", left domain boundary")
    if (marker.isAtRightDomainBoundary) append(", right domain boundary")
    if (!isProjected) append(", not plotted on duct")
  }

  Surface(
    color = accent.copy(alpha = 0.12f),
    shape = RoundedCornerShape(6.dp),
    border = BorderStroke(
      1.dp,
      accent.copy(alpha = if ((marker.enabled || isReboundDisabled) && isProjected) 0.55f else 0.35f),
    ),
    modifier = modifier.semantics(mergeDescendants = true) {
      contentDescription = desc
    },
  ) {
    Text(
      text = buildString {
        append(marker.label)
        append(" (")
        append(marker.id)
        append(") • ")
        append(positionText)
        append(" • ")
        append(kindSummary)
        if (isReboundDisabled) {
          append(" • REBOUND • OFF")
        } else if (!marker.enabled) {
          append(" • OFF")
        }
        if (!isProjected) append(" • OMITTED")
      },
      style = MonoReadoutStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Medium),
      color = accent,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
    )
  }
}
