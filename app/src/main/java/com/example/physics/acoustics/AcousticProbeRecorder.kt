package com.example.physics.acoustics

import kotlin.math.abs
import kotlin.math.max

/**
 * Spatial geometry validator and staggered-grid interpolator for acoustic probes.
 */
object AcousticProbeInterpolator {

  private const val RELATIVE_BOUNDARY_TOLERANCE = 1e-12

  fun resolveGeometry(
    config: AcousticProbeConfig,
    cellCenters: DoubleArray,
    facePositions: DoubleArray,
    regions: List<LayeredRelaxationRegionMetadata>,
    interfaces: List<LayeredRelaxationInterfaceMetadata>,
    boundaryConditions: RelaxationAcousticBoundaryConditions,
  ): ResolvedAcousticProbeGeometry {
    require(cellCenters.isNotEmpty()) { "cellCenters must not be empty" }
    require(facePositions.size == cellCenters.size + 1) {
      "facePositions size (${facePositions.size}) must equal cellCenters size + 1 (${cellCenters.size + 1})"
    }
    require(regions.isNotEmpty()) { "regions must not be empty" }

    val x = config.positionMeters
    val domainMin = facePositions.first()
    val domainMax = facePositions.last()
    require(domainMin.isFinite() && domainMax.isFinite() && domainMax > domainMin) {
      "Invalid domain bounds [$domainMin, $domainMax]"
    }
    require(x.isFinite() && x >= domainMin && x <= domainMax) {
      "Probe '${config.id}' positionMeters ($x m) must lie within [$domainMin, $domainMax] m."
    }

    val tol = RELATIVE_BOUNDARY_TOLERANCE * max(1.0, abs(domainMax - domainMin))
    val atLeft = abs(x - domainMin) <= tol
    val atRight = abs(x - domainMax) <= tol
    val matchedInterface = if (atLeft || atRight) {
      null
    } else {
      interfaces.firstOrNull { abs(x - it.positionMeters) <= tol }
    }

    val region = when {
      matchedInterface != null -> regions[matchedInterface.rightRegionIndex]
      atLeft -> regions.first()
      atRight -> regions.last()
      else -> regions.firstOrNull { x >= it.startMeters - tol && x <= it.endMeters + tol }
        ?: regions.last()
    }

    val localCoord = normalizeZero(
      when {
        atLeft -> 0.0
        atRight -> region.endMeters - region.startMeters
        matchedInterface != null -> 0.0
        else -> (x - region.startMeters).coerceIn(0.0, max(0.0, region.endMeters - region.startMeters))
      },
    )

    val pressureLeftCell: Int
    val pressureRightCell: Int
    val pressureRightWeight: Double
    val pressureBoundaryRule: AcousticBoundaryPressureRule
    val pressureLeftDx: Double
    val pressureRightDx: Double

    when {
      atLeft -> {
        pressureLeftCell = 0
        pressureRightCell = 0
        pressureRightWeight = 0.0
        pressureBoundaryRule = boundaryRuleFor(boundaryConditions.left)
        pressureLeftDx = 0.0
        pressureRightDx = 0.0
      }
      atRight -> {
        val lastCell = cellCenters.lastIndex
        pressureLeftCell = lastCell
        pressureRightCell = lastCell
        pressureRightWeight = 0.0
        pressureBoundaryRule = boundaryRuleFor(boundaryConditions.right)
        pressureLeftDx = 0.0
        pressureRightDx = 0.0
      }
      matchedInterface != null -> {
        val faceIdx = matchedInterface.faceIndex
        require(faceIdx in 1 until cellCenters.size) {
          "Material interface ${matchedInterface.interfaceIndex} face index ($faceIdx) must lie within 1..${cellCenters.lastIndex}"
        }
        val dxL = facePositions[faceIdx] - facePositions[faceIdx - 1]
        val dxR = facePositions[faceIdx + 1] - facePositions[faceIdx]
        val dxSum = dxL + dxR
        require(dxL.isFinite() && dxR.isFinite() && dxL > 0.0 && dxR > 0.0 && dxSum > 0.0) {
          "Invalid adjacent cell widths at interface ${matchedInterface.interfaceIndex}: dxL=$dxL, dxR=$dxR"
        }
        pressureLeftCell = faceIdx - 1
        pressureRightCell = faceIdx
        pressureRightWeight = (dxL / dxSum).coerceIn(0.0, 1.0)
        pressureBoundaryRule = AcousticBoundaryPressureRule.INTERFACE_DISTANCE_WEIGHTED
        pressureLeftDx = dxL
        pressureRightDx = dxR
      }
      else -> {
        val (lCell, rCell, wRight) = bracket(cellCenters, x)
        pressureLeftCell = lCell
        pressureRightCell = rCell
        pressureRightWeight = wRight
        pressureBoundaryRule = AcousticBoundaryPressureRule.INTERIOR_LINEAR
        pressureLeftDx = 0.0
        pressureRightDx = 0.0
      }
    }

    val velocityLeftFace: Int
    val velocityRightFace: Int
    val velocityRightWeight: Double
    when {
      atLeft -> {
        velocityLeftFace = 0
        velocityRightFace = 0
        velocityRightWeight = 0.0
      }
      atRight -> {
        val lastFace = facePositions.lastIndex
        velocityLeftFace = lastFace
        velocityRightFace = lastFace
        velocityRightWeight = 0.0
      }
      matchedInterface != null -> {
        val faceIdx = matchedInterface.faceIndex
        velocityLeftFace = faceIdx
        velocityRightFace = faceIdx
        velocityRightWeight = 0.0
      }
      else -> {
        val (lFace, rFace, wRight) = bracket(facePositions, x)
        velocityLeftFace = lFace
        velocityRightFace = rFace
        velocityRightWeight = wRight
      }
    }

    val location = AcousticProbeLocation(
      positionMeters = x,
      regionIndex = region.regionIndex,
      regionLabel = region.label,
      isReferenceBuffer = region.isReferenceBuffer,
      isAtMaterialInterface = matchedInterface != null,
      interfaceIndex = matchedInterface?.interfaceIndex,
      isAtLeftDomainBoundary = atLeft,
      isAtRightDomainBoundary = atRight,
      localCoordinateInRegionMeters = localCoord,
    )

    return ResolvedAcousticProbeGeometry(
      location = location,
      pressureLeftCellIndex = pressureLeftCell,
      pressureRightCellIndex = pressureRightCell,
      pressureRightWeight = pressureRightWeight,
      velocityLeftFaceIndex = velocityLeftFace,
      velocityRightFaceIndex = velocityRightFace,
      velocityRightWeight = velocityRightWeight,
      pressureBoundaryRule = pressureBoundaryRule,
      pressureLeftDxMeters = pressureLeftDx,
      pressureRightDxMeters = pressureRightDx,
    )
  }

  /**
   * Evaluates acoustic pressure (Pa) at [resolved] from [snapshot], honoring boundary and
   * nonuniform material-interface face rules from Stage 7A.
   */
  fun interpolatePressure(
    resolved: ResolvedAcousticProbeGeometry,
    snapshot: LayeredRelaxationSnapshot,
  ): Double {
    val loc = resolved.location
    val p = when {
      loc.isAtLeftDomainBoundary -> when (resolved.pressureBoundaryRule) {
        AcousticBoundaryPressureRule.RIGID_ZERO_GRADIENT -> snapshot.pressureAt(0)
        AcousticBoundaryPressureRule.OPEN_ZERO_PRESSURE -> 0.0
        AcousticBoundaryPressureRule.RADIATING_CHARACTERISTIC_FACE ->
          -snapshot.leftRadiationImpedancePaSPerM * snapshot.velocityAt(0)
        AcousticBoundaryPressureRule.INTERIOR_LINEAR,
        AcousticBoundaryPressureRule.INTERFACE_DISTANCE_WEIGHTED,
        -> linearInterpolate(
          snapshot.pressureAt(resolved.pressureLeftCellIndex),
          snapshot.pressureAt(resolved.pressureRightCellIndex),
          resolved.pressureRightWeight,
        )
      }
      loc.isAtRightDomainBoundary -> when (resolved.pressureBoundaryRule) {
        AcousticBoundaryPressureRule.RIGID_ZERO_GRADIENT ->
          snapshot.pressureAt(snapshot.cellCount - 1)
        AcousticBoundaryPressureRule.OPEN_ZERO_PRESSURE -> 0.0
        AcousticBoundaryPressureRule.RADIATING_CHARACTERISTIC_FACE ->
          snapshot.rightRadiationImpedancePaSPerM * snapshot.velocityAt(snapshot.cellCount)
        AcousticBoundaryPressureRule.INTERIOR_LINEAR,
        AcousticBoundaryPressureRule.INTERFACE_DISTANCE_WEIGHTED,
        -> linearInterpolate(
          snapshot.pressureAt(resolved.pressureLeftCellIndex),
          snapshot.pressureAt(resolved.pressureRightCellIndex),
          resolved.pressureRightWeight,
        )
      }
      resolved.pressureBoundaryRule == AcousticBoundaryPressureRule.INTERFACE_DISTANCE_WEIGHTED &&
        resolved.pressureLeftDxMeters > 0.0 &&
        resolved.pressureRightDxMeters > 0.0 -> {
        val pLeft = snapshot.pressureAt(resolved.pressureLeftCellIndex)
        val pRight = snapshot.pressureAt(resolved.pressureRightCellIndex)
        val dxL = resolved.pressureLeftDxMeters
        val dxR = resolved.pressureRightDxMeters
        (dxR * pLeft + dxL * pRight) / (dxL + dxR)
      }
      else -> linearInterpolate(
        snapshot.pressureAt(resolved.pressureLeftCellIndex),
        snapshot.pressureAt(resolved.pressureRightCellIndex),
        resolved.pressureRightWeight,
      )
    }
    return normalizeZero(p)
  }

  /**
   * Evaluates staggered-face particle velocity (m/s) at [resolved] from [snapshot].
   */
  fun interpolateVelocity(
    resolved: ResolvedAcousticProbeGeometry,
    snapshot: LayeredRelaxationSnapshot,
  ): Double {
    val uLeft = snapshot.velocityAt(resolved.velocityLeftFaceIndex)
    val uRight = snapshot.velocityAt(resolved.velocityRightFaceIndex)
    val u = if (resolved.velocityLeftFaceIndex == resolved.velocityRightFaceIndex) {
      uLeft
    } else {
      linearInterpolate(uLeft, uRight, resolved.velocityRightWeight)
    }
    return normalizeZero(u)
  }

  /**
   * Samples interpolated `(pressurePa, velocityMPerS, intensityWPerM2)` from [snapshot].
   */
  fun sample(
    resolved: ResolvedAcousticProbeGeometry,
    snapshot: LayeredRelaxationSnapshot,
  ): Triple<Double, Double, Double> {
    val p = interpolatePressure(resolved, snapshot)
    val u = interpolateVelocity(resolved, snapshot)
    val intensity = normalizeZero(p * u)
    return Triple(p, u, intensity)
  }

  private fun boundaryRuleFor(endCondition: RelaxationEndCondition): AcousticBoundaryPressureRule =
    when (endCondition) {
      RelaxationEndCondition.RIGID_CLOSED -> AcousticBoundaryPressureRule.RIGID_ZERO_GRADIENT
      RelaxationEndCondition.OPEN_PRESSURE_RELEASE -> AcousticBoundaryPressureRule.OPEN_ZERO_PRESSURE
      RelaxationEndCondition.RADIATING_CHARACTERISTIC ->
        AcousticBoundaryPressureRule.RADIATING_CHARACTERISTIC_FACE
    }

  private fun linearInterpolate(leftValue: Double, rightValue: Double, weightRight: Double): Double =
    (1.0 - weightRight) * leftValue + weightRight * rightValue

  private fun normalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value

  private fun bracket(positions: DoubleArray, x: Double): Triple<Int, Int, Double> {
    val last = positions.size - 1
    if (last <= 0 || x <= positions[0]) {
      return Triple(0, 0, 0.0)
    }
    if (x >= positions[last]) {
      return Triple(last, last, 0.0)
    }

    var lo = 0
    var hi = last
    while (lo + 1 < hi) {
      val mid = (lo + hi) ushr 1
      if (positions[mid] <= x) {
        lo = mid
      } else {
        hi = mid
      }
    }
    val span = positions[hi] - positions[lo]
    val weight = if (span > 0.0) ((x - positions[lo]) / span).coerceIn(0.0, 1.0) else 0.0
    return Triple(lo, hi, weight)
  }
}

/**
 * Pure-Kotlin fixed-capacity ring-buffer recorder for spatial acoustic probes.
 *
 * When bound to [parameters], probes are validated and interpolated against that domain's exact
 * staggered grid, material interfaces, and boundary conditions. When [parameters] is `null`, the
 * recorder operates unbound for raw-measurement ring-buffer tests and rejects [record] snapshots
 * explicitly without fabricating domain geometry.
 */
class AcousticProbeRecorder(
  val sampleCapacityPerProbe: Int,
  initialMinSampleIntervalSeconds: Double = 0.0,
  initialProbes: List<AcousticProbeConfig> = emptyList(),
  private val parameters: LayeredRelaxationDuctParameters? = null,
) {
  private class ProbeBuffer(
    var config: AcousticProbeConfig,
    var resolved: ResolvedAcousticProbeGeometry?,
    capacity: Int,
  ) {
    private val times = DoubleArray(capacity)
    private val pressures = DoubleArray(capacity)
    private val velocities = DoubleArray(capacity)
    private val intensities = DoubleArray(capacity)
    private var writeIndex: Int = 0
    var sampleCount: Int = 0
      private set
    var totalRecordedCount: Long = 0L
      private set
    var overwrittenCount: Long = 0L
      private set

    fun append(t: Double, p: Double, u: Double, intensity: Double) {
      times[writeIndex] = t
      pressures[writeIndex] = p
      velocities[writeIndex] = u
      intensities[writeIndex] = intensity
      if (sampleCount < times.size) {
        sampleCount += 1
      } else {
        overwrittenCount += 1L
      }
      totalRecordedCount += 1L
      writeIndex = (writeIndex + 1) % times.size
    }

    fun clear() {
      writeIndex = 0
      sampleCount = 0
      totalRecordedCount = 0L
      overwrittenCount = 0L
    }

    fun exportTrace(): AcousticProbeTrace {
      val orderedTimes = DoubleArray(sampleCount)
      val orderedPressures = DoubleArray(sampleCount)
      val orderedVelocities = DoubleArray(sampleCount)
      val orderedIntensities = DoubleArray(sampleCount)
      val start = if (sampleCount < times.size) 0 else writeIndex
      for (i in 0 until sampleCount) {
        val idx = (start + i) % times.size
        orderedTimes[i] = times[idx]
        orderedPressures[i] = pressures[idx]
        orderedVelocities[i] = velocities[idx]
        orderedIntensities[i] = intensities[idx]
      }
      return AcousticProbeTrace(
        probe = config,
        location = resolved?.location,
        capacity = times.size,
        totalRecordedCount = totalRecordedCount,
        overwrittenCount = overwrittenCount,
        timesSeconds = orderedTimes,
        pressuresPa = orderedPressures,
        velocitiesMPerS = orderedVelocities,
        intensitiesWPerM2 = orderedIntensities,
      )
    }
  }

  private val cellCenters: DoubleArray? = parameters?.cellCentersCopy()
  private val facePositions: DoubleArray? = parameters?.facePositionsCopy()
  private val buffers = LinkedHashMap<String, ProbeBuffer>()

  val probeCount: Int
    get() = buffers.size

  var state: AcousticRecorderState = AcousticRecorderState.STOPPED
    private set

  var minSampleIntervalSeconds: Double = initialMinSampleIntervalSeconds
    private set

  var lastRecordedTimeSeconds: Double? = null
    private set

  var lastRecordedStepCount: Long? = null
    private set

  init {
    require(sampleCapacityPerProbe >= 1) {
      "sampleCapacityPerProbe must be >= 1, got $sampleCapacityPerProbe"
    }
    require(initialMinSampleIntervalSeconds.isFinite() && initialMinSampleIntervalSeconds >= 0.0) {
      "initialMinSampleIntervalSeconds must be finite and >= 0, got $initialMinSampleIntervalSeconds"
    }
    for (probe in initialProbes) {
      addProbe(probe)
    }
  }

  fun addProbe(config: AcousticProbeConfig) {
    require(!buffers.containsKey(config.id)) { "Probe id '${config.id}' already exists." }
    val resolved = resolveIfBound(config)
    buffers[config.id] = ProbeBuffer(config, resolved, sampleCapacityPerProbe)
  }

  fun removeProbe(probeId: String): Boolean = buffers.remove(probeId) != null

  fun replaceProbe(newConfig: AcousticProbeConfig) {
    val existing = buffers[newConfig.id]
      ?: throw IllegalArgumentException("Probe id '${newConfig.id}' not found.")
    val resolved = resolveIfBound(newConfig)
    val moved = existing.config.positionMeters != newConfig.positionMeters
    existing.config = newConfig
    existing.resolved = resolved
    if (moved) {
      existing.clear()
    }
  }

  fun setProbeEnabled(probeId: String, enabled: Boolean) {
    val existing = buffers[probeId]
      ?: throw IllegalArgumentException("Probe id '$probeId' not found.")
    existing.config = existing.config.copy(enabled = enabled)
  }

  fun setMinSampleInterval(intervalSeconds: Double) {
    require(intervalSeconds.isFinite() && intervalSeconds >= 0.0) {
      "minSampleIntervalSeconds must be finite and >= 0, got $intervalSeconds"
    }
    minSampleIntervalSeconds = intervalSeconds
  }

  fun start() {
    state = AcousticRecorderState.RECORDING
  }

  fun pause() {
    if (state == AcousticRecorderState.RECORDING) {
      state = AcousticRecorderState.PAUSED
    }
  }

  fun resume() {
    state = AcousticRecorderState.RECORDING
  }

  fun stop() {
    state = AcousticRecorderState.STOPPED
  }

  fun reset() {
    for (buffer in buffers.values) {
      buffer.clear()
    }
    lastRecordedTimeSeconds = null
    lastRecordedStepCount = null
  }

  fun probeConfigs(): List<AcousticProbeConfig> = buffers.values.map { it.config }

  fun probeLocation(probeId: String): AcousticProbeLocation? = buffers[probeId]?.resolved?.location

  fun sampleCount(probeId: String): Int = buffers[probeId]?.sampleCount ?: 0

  fun totalRecordedCount(probeId: String): Long = buffers[probeId]?.totalRecordedCount ?: 0L

  fun overwrittenCount(probeId: String): Long = buffers[probeId]?.overwrittenCount ?: 0L

  fun exportTrace(probeId: String): AcousticProbeTrace {
    val buffer = buffers[probeId]
      ?: throw IllegalArgumentException("Probe id '$probeId' not found.")
    return buffer.exportTrace()
  }

  fun exportAllTraces(): List<AcousticProbeTrace> = buffers.values.map { it.exportTrace() }

  fun record(snapshot: LayeredRelaxationSnapshot): AcousticRecordResult {
    if (state != AcousticRecorderState.RECORDING) {
      return AcousticRecordResult(
        status = AcousticRecordStatus.IGNORED_NOT_RECORDING,
        message = "Recorder is ${state.name}.",
      )
    }

    val boundParameters = parameters
      ?: return AcousticRecordResult(
        status = AcousticRecordStatus.REJECTED_INVALID_INPUT,
        message = "Recorder is not bound to domain parameters; cannot sample simulation snapshots.",
      )

    if (snapshot.cellCount != boundParameters.cellCount || snapshot.faceCount != boundParameters.faceCount) {
      return AcousticRecordResult(
        status = AcousticRecordStatus.REJECTED_INVALID_INPUT,
        message = "Snapshot grid (${snapshot.cellCount}/${snapshot.faceCount}) does not match " +
          "bound parameters (${boundParameters.cellCount}/${boundParameters.faceCount}).",
      )
    }

    val activeBuffers = buffers.values.filter { it.config.enabled }
    val gateResult = validateTimeAndActiveProbes(snapshot.timeSeconds, activeBuffers)
    if (gateResult != null) {
      return gateResult
    }

    val t = snapshot.timeSeconds
    val sampled = ArrayList<Triple<Double, Double, Double>>(activeBuffers.size)
    for (buffer in activeBuffers) {
      val resolved = buffer.resolved
        ?: return AcousticRecordResult(
          status = AcousticRecordStatus.REJECTED_INVALID_INPUT,
          message = "Probe '${buffer.config.id}' has no resolved geometry.",
        )
      val sample = AcousticProbeInterpolator.sample(resolved, snapshot)
      if (!sample.first.isFinite() || !sample.second.isFinite() || !sample.third.isFinite()) {
        return AcousticRecordResult(
          status = AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT,
          message = "Non-finite measurement encountered for probe '${buffer.config.id}' at t=$t s.",
        )
      }
      sampled.add(sample)
    }

    return commitSamples(activeBuffers, sampled, t, snapshot.stepCount)
  }

  /**
   * Injects pre-evaluated raw `(pressurePa, velocityMPerS)` arrays for deterministic unit tests
   * exercising ring-buffer ordering, overwrite counters, timestamp gating, and atomic rejection.
   */
  internal fun recordRawMeasurementsForTest(
    timeSeconds: Double,
    stepCount: Long,
    pressuresPa: DoubleArray,
    velocitiesMPerS: DoubleArray,
  ): AcousticRecordResult {
    if (state != AcousticRecorderState.RECORDING) {
      return AcousticRecordResult(
        status = AcousticRecordStatus.IGNORED_NOT_RECORDING,
        message = "Recorder is ${state.name}.",
      )
    }

    val activeBuffers = buffers.values.filter { it.config.enabled }
    val gateResult = validateTimeAndActiveProbes(timeSeconds, activeBuffers)
    if (gateResult != null) {
      return gateResult
    }

    if (pressuresPa.size != activeBuffers.size || velocitiesMPerS.size != activeBuffers.size) {
      return AcousticRecordResult(
        status = AcousticRecordStatus.REJECTED_INVALID_INPUT,
        message = "Measurement array sizes (${pressuresPa.size}/${velocitiesMPerS.size}) " +
          "must match active probe count (${activeBuffers.size}).",
      )
    }

    val sampled = ArrayList<Triple<Double, Double, Double>>(activeBuffers.size)
    for (i in activeBuffers.indices) {
      val p = pressuresPa[i]
      val u = velocitiesMPerS[i]
      val intensity = if (p * u == 0.0) 0.0 else p * u
      if (!p.isFinite() || !u.isFinite() || !intensity.isFinite()) {
        return AcousticRecordResult(
          status = AcousticRecordStatus.REJECTED_NON_FINITE_MEASUREMENT,
          message = "Non-finite measurement encountered for probe '${activeBuffers[i].config.id}' at t=$timeSeconds s.",
        )
      }
      sampled.add(Triple(p, u, intensity))
    }

    return commitSamples(activeBuffers, sampled, timeSeconds, stepCount)
  }

  private fun validateTimeAndActiveProbes(
    t: Double,
    activeBuffers: List<ProbeBuffer>,
  ): AcousticRecordResult? {
    if (!t.isFinite()) {
      return AcousticRecordResult(
        status = AcousticRecordStatus.REJECTED_INVALID_INPUT,
        message = "Snapshot timeSeconds must be finite, got $t.",
      )
    }

    if (activeBuffers.isEmpty()) {
      return AcousticRecordResult(
        status = AcousticRecordStatus.IGNORED_NO_ACTIVE_PROBES,
        message = "No enabled probes are registered.",
      )
    }

    val lastTime = lastRecordedTimeSeconds
    if (lastTime != null) {
      when {
        t == lastTime -> {
          return AcousticRecordResult(
            status = AcousticRecordStatus.REJECTED_STALE_TIMESTAMP,
            message = "Duplicate snapshot timestamp t=$t s.",
          )
        }
        t < lastTime -> {
          return AcousticRecordResult(
            status = AcousticRecordStatus.REJECTED_NON_MONOTONIC_TIMESTAMP,
            message = "Non-monotonic snapshot timestamp t=$t s < last $lastTime s.",
          )
        }
        minSampleIntervalSeconds > 0.0 -> {
          val dt = t - lastTime
          val tol = 1e-15 * max(1.0, minSampleIntervalSeconds)
          if (dt + tol < minSampleIntervalSeconds) {
            return AcousticRecordResult(
              status = AcousticRecordStatus.SKIPPED_MIN_INTERVAL,
              message = "Elapsed dt=$dt s is below minimum interval $minSampleIntervalSeconds s.",
            )
          }
        }
      }
    }
    return null
  }

  private fun commitSamples(
    activeBuffers: List<ProbeBuffer>,
    sampled: List<Triple<Double, Double, Double>>,
    timeSeconds: Double,
    stepCount: Long,
  ): AcousticRecordResult {
    for (i in activeBuffers.indices) {
      val (p, u, intensity) = sampled[i]
      activeBuffers[i].append(timeSeconds, p, u, intensity)
    }
    lastRecordedTimeSeconds = timeSeconds
    lastRecordedStepCount = stepCount
    return AcousticRecordResult(
      status = AcousticRecordStatus.RECORDED,
      recordedProbeCount = activeBuffers.size,
    )
  }

  private fun resolveIfBound(config: AcousticProbeConfig): ResolvedAcousticProbeGeometry? {
    val boundParameters = parameters ?: return null
    val centers = cellCenters ?: return null
    val faces = facePositions ?: return null
    return AcousticProbeInterpolator.resolveGeometry(
      config = config,
      cellCenters = centers,
      facePositions = faces,
      regions = boundParameters.regions,
      interfaces = boundParameters.interfaces,
      boundaryConditions = boundParameters.boundaryConditions,
    )
  }
}
