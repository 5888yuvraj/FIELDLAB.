package com.example.physics.wavepropagation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Direction of instantaneous mechanical energy transport along the 1D string axis. */
enum class WavePowerDirection(val label: String, val symbol: String) {
  LEFT_TO_RIGHT("Left → Right", "→"),
  RIGHT_TO_LEFT("Right ← Left", "←"),
  NEGLIGIBLE("Near Zero", "·"),
}

/** Integrated kinetic, potential, and total mechanical energy (`J`) across a selected cell interval. */
data class WaveIntervalEnergy(
  val startCellIndex: Int,
  val endCellIndex: Int,
  val startMeters: Double,
  val endMeters: Double,
  val kineticEnergyJoules: Double,
  val potentialEnergyJoules: Double,
  val totalEnergyJoules: Double,
)

/** Point measurement of energy transport and local energy density at a selected internal grid link. */
data class WavePowerProbeSnapshot(
  val linkIndex: Int,
  val positionMeters: Double,
  val instantaneousPowerWatts: Double,
  val direction: WavePowerDirection,
  val kineticEnergyDensityJPerM: Double,
  val potentialEnergyDensityJPerM: Double,
  val totalEnergyDensityJPerM: Double,
)

/** Summary of instantaneous, time-averaged, and cumulative transported power at a probe link. */
data class WavePowerTransportSummary(
  val probeLinkIndex: Int,
  val probePositionMeters: Double,
  val instantaneousPowerWatts: Double,
  val direction: WavePowerDirection,
  val averagePowerWatts: Double,
  val netTransportedEnergyJoules: Double,
  val windowTransportedEnergyJoules: Double,
  val observationDurationSeconds: Double,
  val observationWindowSeconds: Double,
  val sampleCount: Int,
  val isWindowTruncatedByCapacity: Boolean,
)

/**
 * Caller-owned preallocated buffers for allocation-free per-frame wave energy and power analysis.
 * All arrays have length `segmentCount = N - 1` (one entry per spatial cell / internal spring link).
 */
class WaveEnergyFieldBuffers(
  val segmentCount: Int,
) {
  init {
    require(segmentCount >= MIN_GRID_POINTS - 1) {
      "segmentCount must be >= ${MIN_GRID_POINTS - 1}, got $segmentCount"
    }
  }

  val kineticEnergyDensity: DoubleArray = DoubleArray(segmentCount)
  val potentialEnergyDensity: DoubleArray = DoubleArray(segmentCount)
  val totalEnergyDensity: DoubleArray = DoubleArray(segmentCount)
  val linkPower: DoubleArray = DoubleArray(segmentCount)
}

/**
 * Scalar summary produced by [WaveEnergyAnalysis.analyzeInto] when updating preallocated
 * [WaveEnergyFieldBuffers] without allocating per-cell arrays.
 */
data class WaveEnergySummary(
  val boundaryConditions: WaveBoundaryConditions,
  val gridPointCount: Int,
  val segmentCount: Int,
  val dx: Double,
  val energy: WaveEnergy,
  val initialTotalEnergyJoules: Double?,
  val relativeEnergyDeviation: Double?,
  val integratedKineticEnergyJoules: Double,
  val integratedPotentialEnergyJoules: Double,
  val integratedTotalEnergyJoules: Double,
  val kineticFraction: Double,
  val potentialFraction: Double,
  val maxEnergyDensityJPerM: Double,
  val maxEnergyDensityCellIndex: Int,
  val maxEnergyDensityPositionMeters: Double,
  val minLinkPowerWatts: Double,
  val maxLinkPowerWatts: Double,
  val leftBoundaryPowerWatts: Double,
  val rightBoundaryPowerWatts: Double,
  val probe: WavePowerProbeSnapshot,
) {
  val kineticPercent: Double get() = kineticFraction * 100.0
  val potentialPercent: Double get() = potentialFraction * 100.0
}

/**
 * Immutable defensively copied energy-density and discrete power-flow analysis result for an
 * instantaneous 1D stretched-string displacement and velocity state.
 *
 * Internal cell arrays are never exposed directly.
 */
class WaveEnergyAnalysisResult internal constructor(
  val summary: WaveEnergySummary,
  kineticDensity: DoubleArray,
  potentialDensity: DoubleArray,
  totalDensity: DoubleArray,
  linkPower: DoubleArray,
) {
  private val kineticDensityData: DoubleArray = kineticDensity.copyOf()
  private val potentialDensityData: DoubleArray = potentialDensity.copyOf()
  private val totalDensityData: DoubleArray = totalDensity.copyOf()
  private val linkPowerData: DoubleArray = linkPower.copyOf()

  val segmentCount: Int get() = summary.segmentCount
  val energy: WaveEnergy get() = summary.energy
  val probe: WavePowerProbeSnapshot get() = summary.probe

  fun kineticDensityAt(cellIndex: Int): Double {
    checkCellIndex(cellIndex)
    return kineticDensityData[cellIndex]
  }

  fun potentialDensityAt(cellIndex: Int): Double {
    checkCellIndex(cellIndex)
    return potentialDensityData[cellIndex]
  }

  fun totalDensityAt(cellIndex: Int): Double {
    checkCellIndex(cellIndex)
    return totalDensityData[cellIndex]
  }

  fun linkPowerAt(linkIndex: Int): Double {
    checkCellIndex(linkIndex)
    return linkPowerData[linkIndex]
  }

  fun kineticEnergyDensityCopy(): DoubleArray = kineticDensityData.copyOf()
  fun potentialEnergyDensityCopy(): DoubleArray = potentialDensityData.copyOf()
  fun totalEnergyDensityCopy(): DoubleArray = totalDensityData.copyOf()
  fun linkPowerCopy(): DoubleArray = linkPowerData.copyOf()

  /** Integrates kinetic, potential, and total energy (`J`) across inclusive cell indices. */
  fun intervalEnergy(startCellIndex: Int, endCellIndex: Int): WaveIntervalEnergy =
    WaveEnergyAnalysis.integrateCellInterval(
      dx = summary.dx,
      kineticDensity = kineticDensityData,
      potentialDensity = potentialDensityData,
      startCellIndex = startCellIndex,
      endCellIndex = endCellIndex,
    )

  /** Integrates energy (`J`) over the cells spanning physical coordinates `[startMeters, endMeters]`. */
  fun intervalEnergyMeters(startMeters: Double, endMeters: Double): WaveIntervalEnergy {
    val maxX = summary.segmentCount * summary.dx
    require(startMeters.isFinite() && endMeters.isFinite()) {
      "Interval bounds must be finite (got [$startMeters, $endMeters])"
    }
    require(startMeters >= 0.0 && endMeters <= maxX && startMeters <= endMeters) {
      "Interval [$startMeters, $endMeters] must satisfy 0 <= start <= end <= $maxX m"
    }
    val startIdx = (startMeters / summary.dx).toInt().coerceIn(0, summary.segmentCount - 1)
    val endIdx = ((endMeters / summary.dx) - 1e-12).toInt().coerceIn(startIdx, summary.segmentCount - 1)
    return intervalEnergy(startIdx, endIdx)
  }

  private fun checkCellIndex(index: Int) {
    require(index in 0 until segmentCount) {
      "cell/link index $index out of bounds for segmentCount $segmentCount"
    }
  }
}

/**
 * Bounded fixed-capacity ring buffer computing trapezoidal time-averaged power and cumulative
 * signed transported energy (`W_transported = ∫ P(t) dt`) across nonuniform simulation timesteps.
 *
 * Enforces strictly monotonic finite simulation timestamps and never divides by zero for
 * zero-duration observation windows.
 */
class WavePowerHistoryBuffer(
  val capacity: Int = DEFAULT_CAPACITY,
  initialObservationWindowSeconds: Double = DEFAULT_WINDOW_SECONDS,
) {
  init {
    require(capacity >= 2) { "capacity must be >= 2, got $capacity" }
    require(initialObservationWindowSeconds.isFinite() && initialObservationWindowSeconds > 0.0) {
      "observationWindowSeconds must be finite and > 0 s, got $initialObservationWindowSeconds"
    }
  }

  private val times = DoubleArray(capacity)
  private val powers = DoubleArray(capacity)
  private var head: Int = 0

  var size: Int = 0
    private set

  var observationWindowSeconds: Double = initialObservationWindowSeconds
    private set

  var cumulativeTransportedEnergyJoules: Double = 0.0
    private set

  var latestTimeSeconds: Double = 0.0
    private set

  var latestPowerWatts: Double = 0.0
    private set

  fun setObservationWindowSeconds(windowSeconds: Double) {
    require(windowSeconds.isFinite() && windowSeconds > 0.0) {
      "observationWindowSeconds must be finite and > 0 s, got $windowSeconds"
    }
    observationWindowSeconds = windowSeconds
  }

  fun clear() {
    head = 0
    size = 0
    cumulativeTransportedEnergyJoules = 0.0
    latestTimeSeconds = 0.0
    latestPowerWatts = 0.0
  }

  /**
   * Appends a sample `(timeSeconds, powerWatts)` enforcing finite values and strictly increasing
   * timestamps when samples already exist.
   */
  fun recordSample(timeSeconds: Double, powerWatts: Double) {
    require(timeSeconds.isFinite()) { "timeSeconds must be finite, got $timeSeconds" }
    require(powerWatts.isFinite()) { "powerWatts must be finite, got $powerWatts" }
    if (size > 0) {
      val prevTime = timeAt(size - 1)
      require(timeSeconds > prevTime) {
        "timeSeconds must be strictly monotonic ($timeSeconds <= $prevTime)"
      }
      val prevPower = powerAt(size - 1)
      val dt = timeSeconds - prevTime
      val avgP = 0.5 * (prevPower + powerWatts)
      val dW = avgP * dt
      require(dW.isFinite()) { "Trapezoidal energy increment overflowed (avgP=$avgP, dt=$dt)" }
      val nextCum = cumulativeTransportedEnergyJoules + dW
      require(nextCum.isFinite()) { "Cumulative transported energy overflowed: $nextCum" }
      cumulativeTransportedEnergyJoules = nextCum
    }

    val writeIdx = if (size < capacity) {
      val idx = (head + size) % capacity
      size++
      idx
    } else {
      val idx = head
      head = (head + 1) % capacity
      idx
    }
    times[writeIdx] = timeSeconds
    powers[writeIdx] = powerWatts
    latestTimeSeconds = timeSeconds
    latestPowerWatts = powerWatts
  }

  fun timeAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return times[(head + index) % capacity]
  }

  fun powerAt(index: Int): Double {
    check(index in 0 until size) { "Index $index out of bounds for size $size" }
    return powers[(head + index) % capacity]
  }

  /**
   * Computes time-averaged power over the trailing [observationWindowSeconds] using exact
   * trapezoidal integration with linear interpolation at the left boundary of the window.
   */
  fun summarize(
    probeLinkIndex: Int,
    probePositionMeters: Double,
    negligibleThresholdWatts: Double = WaveEnergyAnalysis.DEFAULT_NEGLIGIBLE_POWER_W,
  ): WavePowerTransportSummary {
    val direction = WaveEnergyAnalysis.classifyDirection(latestPowerWatts, negligibleThresholdWatts)
    if (size < 2) {
      return WavePowerTransportSummary(
        probeLinkIndex = probeLinkIndex,
        probePositionMeters = probePositionMeters,
        instantaneousPowerWatts = latestPowerWatts,
        direction = direction,
        averagePowerWatts = 0.0,
        netTransportedEnergyJoules = cumulativeTransportedEnergyJoules,
        windowTransportedEnergyJoules = 0.0,
        observationDurationSeconds = 0.0,
        observationWindowSeconds = observationWindowSeconds,
        sampleCount = size,
        isWindowTruncatedByCapacity = false,
      )
    }

    val oldestT = timeAt(0)
    val latestT = timeAt(size - 1)
    val span = latestT - oldestT
    if (!span.isFinite() || span <= 0.0) {
      return WavePowerTransportSummary(
        probeLinkIndex = probeLinkIndex,
        probePositionMeters = probePositionMeters,
        instantaneousPowerWatts = latestPowerWatts,
        direction = direction,
        averagePowerWatts = 0.0,
        netTransportedEnergyJoules = cumulativeTransportedEnergyJoules,
        windowTransportedEnergyJoules = 0.0,
        observationDurationSeconds = 0.0,
        observationWindowSeconds = observationWindowSeconds,
        sampleCount = size,
        isWindowTruncatedByCapacity = false,
      )
    }

    val targetStartT = latestT - observationWindowSeconds
    val windowStartT = max(oldestT, targetStartT)
    val truncatedByCapacity = size == capacity && oldestT > targetStartT

    var integral = 0.0
    for (i in 0 until size - 1) {
      val t0 = timeAt(i)
      val t1 = timeAt(i + 1)
      if (t1 <= windowStartT) continue
      val p0 = powerAt(i)
      val p1 = powerAt(i + 1)

      val segStartT: Double
      val segStartP: Double
      if (t0 < windowStartT) {
        val frac = (windowStartT - t0) / (t1 - t0)
        segStartT = windowStartT
        segStartP = p0 + frac * (p1 - p0)
      } else {
        segStartT = t0
        segStartP = p0
      }
      val dt = t1 - segStartT
      val dW = 0.5 * (segStartP + p1) * dt
      require(dW.isFinite()) { "Window trapezoidal energy increment overflowed" }
      integral += dW
      require(integral.isFinite()) { "Window trapezoidal integral overflowed" }
    }

    val duration = latestT - windowStartT
    val avgPower = if (duration > 0.0) integral / duration else 0.0
    require(avgPower.isFinite()) { "Time-averaged power overflowed: $avgPower" }

    return WavePowerTransportSummary(
      probeLinkIndex = probeLinkIndex,
      probePositionMeters = probePositionMeters,
      instantaneousPowerWatts = latestPowerWatts,
      direction = direction,
      averagePowerWatts = avgPower,
      netTransportedEnergyJoules = cumulativeTransportedEnergyJoules,
      windowTransportedEnergyJoules = integral,
      observationDurationSeconds = duration,
      observationWindowSeconds = observationWindowSeconds,
      sampleCount = size,
      isWindowTruncatedByCapacity = truncatedByCapacity,
    )
  }

  companion object {
    const val DEFAULT_CAPACITY = 480
    const val DEFAULT_WINDOW_SECONDS = 0.50
  }
}

/**
 * Pure Kotlin discrete energy-density, mechanical power-flow, and analytical reference analyzer
 * for the 1D stretched string.
 *
 * Reuses Stage 6N's exact [computeWaveEnergy] formula and endpoint kinetic weighting without
 * introducing a second wave solver.
 *
 * Sign convention:
 * - Positive link power `P_{i+1/2} = -T * ((v_i + v_{i+1}) / 2) * ((u_{i+1} - u_i) / Δx)` indicates
 *   left-to-right energy transport.
 * - Physical energy flux crossing either modeled endpoint (`x = 0` or `x = L`) is `0.0 W`.
 *
 * Zero Android, AndroidX, Compose, or AWT/Swing dependencies.
 */
object WaveEnergyAnalysis {
  const val DEFAULT_NEGLIGIBLE_POWER_W = 1e-9

  /** Maps physical string coordinate [positionMeters] in `[0, L]` to the nearest cell/link index. */
  fun linkIndexForPosition(
    parameters: WaveStringParameters,
    positionMeters: Double,
  ): Int {
    require(positionMeters.isFinite()) { "positionMeters must be finite, got $positionMeters" }
    require(positionMeters >= 0.0 && positionMeters <= parameters.lengthMeters) {
      "positionMeters ($positionMeters) must lie in [0, ${parameters.lengthMeters}]"
    }
    return ((positionMeters / parameters.dx) - 0.5).roundToInt().coerceIn(0, parameters.segmentCount - 1)
  }

  /** Physical midpoint position `x_{i+1/2} = (i + 0.5) · Δx` (`m`) for cell/link [linkIndex]. */
  fun linkPositionMeters(
    parameters: WaveStringParameters,
    linkIndex: Int,
  ): Double {
    require(linkIndex in 0 until parameters.segmentCount) {
      "linkIndex $linkIndex out of bounds for segmentCount ${parameters.segmentCount}"
    }
    return (linkIndex + 0.5) * parameters.dx
  }

  /** Classifies signed mechanical power flow direction (`W`). */
  fun classifyDirection(
    powerWatts: Double,
    negligibleThresholdWatts: Double = DEFAULT_NEGLIGIBLE_POWER_W,
  ): WavePowerDirection {
    require(powerWatts.isFinite()) { "powerWatts must be finite, got $powerWatts" }
    require(negligibleThresholdWatts.isFinite() && negligibleThresholdWatts >= 0.0) {
      "negligibleThresholdWatts must be finite and >= 0, got $negligibleThresholdWatts"
    }
    return when {
      abs(powerWatts) <= negligibleThresholdWatts -> WavePowerDirection.NEGLIGIBLE
      powerWatts > 0.0 -> WavePowerDirection.LEFT_TO_RIGHT
      else -> WavePowerDirection.RIGHT_TO_LEFT
    }
  }

  /**
   * Computes global energy (via Stage 6N [computeWaveEnergy]), spatial energy densities (`J/m`),
   * discrete link power (`W`), and probe diagnostics, returning an immutable defensive result.
   */
  fun analyze(
    parameters: WaveStringParameters,
    displacement: DoubleArray,
    velocity: DoubleArray,
    probeLinkIndex: Int = parameters.segmentCount / 2,
    initialTotalEnergyJoules: Double? = null,
    negligiblePowerThresholdWatts: Double = DEFAULT_NEGLIGIBLE_POWER_W,
  ): WaveEnergyAnalysisResult {
    val buffers = WaveEnergyFieldBuffers(parameters.segmentCount)
    val summary = analyzeInto(
      parameters = parameters,
      displacement = displacement,
      velocity = velocity,
      outBuffers = buffers,
      probeLinkIndex = probeLinkIndex,
      initialTotalEnergyJoules = initialTotalEnergyJoules,
      negligiblePowerThresholdWatts = negligiblePowerThresholdWatts,
    )
    return WaveEnergyAnalysisResult(
      summary = summary,
      kineticDensity = buffers.kineticEnergyDensity,
      potentialDensity = buffers.potentialEnergyDensity,
      totalDensity = buffers.totalEnergyDensity,
      linkPower = buffers.linkPower,
    )
  }

  /** Convenience overload analyzing an immutable Stage 6L/6N [WaveSnapshot]. */
  fun analyzeSnapshot(
    parameters: WaveStringParameters,
    snapshot: WaveSnapshot,
    probeLinkIndex: Int = parameters.segmentCount / 2,
    negligiblePowerThresholdWatts: Double = DEFAULT_NEGLIGIBLE_POWER_W,
  ): WaveEnergyAnalysisResult {
    require(snapshot.gridPointCount == parameters.gridPointCount) {
      "snapshot gridPointCount (${snapshot.gridPointCount}) must match parameters (${parameters.gridPointCount})"
    }
    require(snapshot.boundaryConditions == parameters.boundaryConditions) {
      "snapshot boundaryConditions (${snapshot.boundaryConditions.label}) must match parameters (${parameters.boundaryConditions.label})"
    }
    return analyze(
      parameters = parameters,
      displacement = snapshot.displacementCopy(),
      velocity = snapshot.velocityCopy(),
      probeLinkIndex = probeLinkIndex,
      initialTotalEnergyJoules = snapshot.initialTotalEnergy,
      negligiblePowerThresholdWatts = negligiblePowerThresholdWatts,
    )
  }

  /**
   * Allocation-free analysis writing cell energy densities (`J/m`) and discrete link power (`W`)
   * directly into caller-provided [outBuffers].
   *
   * Throws [IllegalArgumentException] on invalid dimensions, out-of-range probe index, or any
   * non-finite/overflowed intermediate result.
   */
  fun analyzeInto(
    parameters: WaveStringParameters,
    displacement: DoubleArray,
    velocity: DoubleArray,
    outBuffers: WaveEnergyFieldBuffers,
    probeLinkIndex: Int = parameters.segmentCount / 2,
    initialTotalEnergyJoules: Double? = null,
    negligiblePowerThresholdWatts: Double = DEFAULT_NEGLIGIBLE_POWER_W,
  ): WaveEnergySummary {
    val n = parameters.gridPointCount
    val seg = parameters.segmentCount
    require(displacement.size == n) {
      "displacement length (${displacement.size}) must match gridPointCount ($n)"
    }
    require(velocity.size == n) {
      "velocity length (${velocity.size}) must match gridPointCount ($n)"
    }
    require(outBuffers.segmentCount == seg) {
      "outBuffers segmentCount (${outBuffers.segmentCount}) must match parameters segmentCount ($seg)"
    }
    require(probeLinkIndex in 0 until seg) {
      "probeLinkIndex must be in 0..${seg - 1}, got $probeLinkIndex"
    }
    if (initialTotalEnergyJoules != null) {
      require(initialTotalEnergyJoules.isFinite() && initialTotalEnergyJoules >= 0.0) {
        "initialTotalEnergyJoules must be finite and >= 0, got $initialTotalEnergyJoules"
      }
    }
    require(negligiblePowerThresholdWatts.isFinite() && negligiblePowerThresholdWatts >= 0.0) {
      "negligiblePowerThresholdWatts must be finite and >= 0, got $negligiblePowerThresholdWatts"
    }

    for (i in 0 until n) {
      require(displacement[i].isFinite()) {
        "displacement at index $i must be finite, got ${displacement[i]}"
      }
      require(velocity[i].isFinite()) {
        "velocity at index $i must be finite, got ${velocity[i]}"
      }
    }

    val bc = parameters.boundaryConditions
    val dx = parameters.dx
    val mu = parameters.linearDensityKgPerM
    val tension = parameters.tensionNewtons
    val leftFixed = bc.left == WaveEndCondition.FIXED
    val rightFixed = bc.right == WaveEndCondition.FIXED
    val lastCell = seg - 1

    // Reuse Stage 6N global mechanical energy calculation directly.
    val globalEnergy = computeWaveEnergy(
      linearDensityKgPerM = mu,
      tensionNewtons = tension,
      dx = dx,
      displacement = displacement,
      velocity = velocity,
      boundaryConditions = bc,
    )
    require(globalEnergy.isFinite()) {
      "Non-finite global mechanical energy: $globalEnergy"
    }

    val quarterMu = 0.25 * mu
    val halfTension = 0.5 * tension
    val invDx = 1.0 / dx

    val eKDens = outBuffers.kineticEnergyDensity
    val ePDens = outBuffers.potentialEnergyDensity
    val eTDens = outBuffers.totalEnergyDensity
    val linkP = outBuffers.linkPower

    var sumEK = 0.0
    var sumEP = 0.0
    var maxDensity = -1.0
    var maxCellIdx = 0
    var minPower = Double.POSITIVE_INFINITY
    var maxPower = Double.NEGATIVE_INFINITY

    for (i in 0 until seg) {
      val vL = if (i == 0 && leftFixed) 0.0 else velocity[i]
      val vR = if (i == lastCell && rightFixed) 0.0 else velocity[i + 1]
      val uL = displacement[i]
      val uR = displacement[i + 1]

      val vLSq = vL * vL
      val vRSq = vR * vR
      val vSqSum = vLSq + vRSq
      require(vLSq.isFinite() && vRSq.isFinite() && vSqSum.isFinite()) {
        "Kinetic energy density overflowed at cell $i"
      }
      val eKCell = quarterMu * vSqSum
      require(eKCell.isFinite()) {
        "Non-finite kinetic energy density at cell $i: $eKCell"
      }

      val slope = (uR - uL) * invDx
      val slopeSq = slope * slope
      require(slope.isFinite() && slopeSq.isFinite()) {
        "Strain slope overflowed at cell $i"
      }
      val ePCell = halfTension * slopeSq
      require(ePCell.isFinite()) {
        "Non-finite potential energy density at cell $i: $ePCell"
      }

      val eTCell = eKCell + ePCell
      require(eTCell.isFinite()) {
        "Non-finite total energy density at cell $i: $eTCell"
      }

      val vAvg = 0.5 * (vL + vR)
      val powerCell = -tension * vAvg * slope
      require(vAvg.isFinite() && powerCell.isFinite()) {
        "Non-finite discrete link power at link $i: $powerCell"
      }
      val normalizedPower = if (powerCell == 0.0) 0.0 else powerCell

      eKDens[i] = eKCell
      ePDens[i] = ePCell
      eTDens[i] = eTCell
      linkP[i] = normalizedPower

      sumEK += eKCell * dx
      sumEP += ePCell * dx
      require(sumEK.isFinite() && sumEP.isFinite()) {
        "Integrated cell energy overflowed at cell $i"
      }

      if (eTCell > maxDensity) {
        maxDensity = eTCell
        maxCellIdx = i
      }
      if (normalizedPower < minPower) minPower = normalizedPower
      if (normalizedPower > maxPower) maxPower = normalizedPower
    }

    val integratedTotal = sumEK + sumEP
    require(integratedTotal.isFinite()) {
      "Integrated total energy overflowed: $integratedTotal"
    }

    val totalE = globalEnergy.totalEnergy
    val kineticFraction = if (totalE > 0.0) globalEnergy.kineticEnergy / totalE else 0.0
    val potentialFraction = if (totalE > 0.0) globalEnergy.potentialEnergy / totalE else 0.0

    val relDeviation = if (initialTotalEnergyJoules != null && initialTotalEnergyJoules > 0.0) {
      (totalE - initialTotalEnergyJoules) / initialTotalEnergyJoules
    } else if (initialTotalEnergyJoules != null) {
      0.0
    } else {
      null
    }

    val probeP = linkP[probeLinkIndex]
    val probeSnapshot = WavePowerProbeSnapshot(
      linkIndex = probeLinkIndex,
      positionMeters = (probeLinkIndex + 0.5) * dx,
      instantaneousPowerWatts = probeP,
      direction = classifyDirection(probeP, negligiblePowerThresholdWatts),
      kineticEnergyDensityJPerM = eKDens[probeLinkIndex],
      potentialEnergyDensityJPerM = ePDens[probeLinkIndex],
      totalEnergyDensityJPerM = eTDens[probeLinkIndex],
    )

    return WaveEnergySummary(
      boundaryConditions = bc,
      gridPointCount = n,
      segmentCount = seg,
      dx = dx,
      energy = globalEnergy,
      initialTotalEnergyJoules = initialTotalEnergyJoules,
      relativeEnergyDeviation = relDeviation,
      integratedKineticEnergyJoules = sumEK,
      integratedPotentialEnergyJoules = sumEP,
      integratedTotalEnergyJoules = integratedTotal,
      kineticFraction = kineticFraction,
      potentialFraction = potentialFraction,
      maxEnergyDensityJPerM = if (maxDensity < 0.0) 0.0 else maxDensity,
      maxEnergyDensityCellIndex = maxCellIdx,
      maxEnergyDensityPositionMeters = (maxCellIdx + 0.5) * dx,
      minLinkPowerWatts = minPower,
      maxLinkPowerWatts = maxPower,
      leftBoundaryPowerWatts = 0.0,
      rightBoundaryPowerWatts = 0.0,
      probe = probeSnapshot,
    )
  }

  /** Efficiently integrates cell energy densities (`J/m`) across inclusive cell indices. */
  fun integrateCellInterval(
    dx: Double,
    kineticDensity: DoubleArray,
    potentialDensity: DoubleArray,
    startCellIndex: Int,
    endCellIndex: Int,
  ): WaveIntervalEnergy {
    require(dx.isFinite() && dx > 0.0) { "dx must be finite and > 0, got $dx" }
    require(kineticDensity.size == potentialDensity.size && kineticDensity.isNotEmpty()) {
      "Density arrays must be non-empty and equal length"
    }
    val seg = kineticDensity.size
    require(startCellIndex in 0 until seg) {
      "startCellIndex $startCellIndex out of bounds for segmentCount $seg"
    }
    require(endCellIndex in startCellIndex until seg) {
      "endCellIndex $endCellIndex must be in $startCellIndex..${seg - 1}"
    }
    var ke = 0.0
    var pe = 0.0
    for (i in startCellIndex..endCellIndex) {
      ke += kineticDensity[i] * dx
      pe += potentialDensity[i] * dx
    }
    val total = ke + pe
    require(ke.isFinite() && pe.isFinite() && total.isFinite()) {
      "Interval energy integration overflowed"
    }
    return WaveIntervalEnergy(
      startCellIndex = startCellIndex,
      endCellIndex = endCellIndex,
      startMeters = startCellIndex * dx,
      endMeters = (endCellIndex + 1) * dx,
      kineticEnergyJoules = ke,
      potentialEnergyJoules = pe,
      totalEnergyJoules = total,
    )
  }

  /**
   * Exact continuum time-averaged power transported by a progressive sinusoidal wave
   * `u(x, t) = A cos(k x ∓ ω t)`:
   * `P̄ = ± (1/2) μ c ω² A²` (positive for [WavePropagationDirection.RIGHT], negative for [WavePropagationDirection.LEFT]).
   */
  fun travelingSinusoidalAveragePower(
    parameters: WaveStringParameters,
    amplitudeMeters: Double,
    angularFrequencyRadS: Double,
    direction: WavePropagationDirection,
  ): Double {
    require(amplitudeMeters.isFinite()) { "amplitudeMeters must be finite, got $amplitudeMeters" }
    require(angularFrequencyRadS.isFinite() && angularFrequencyRadS >= 0.0) {
      "angularFrequencyRadS must be finite and >= 0, got $angularFrequencyRadS"
    }
    val sign = if (direction == WavePropagationDirection.RIGHT) 1.0 else -1.0
    val p = sign * 0.5 * parameters.linearDensityKgPerM * parameters.waveSpeed *
      (angularFrequencyRadS * angularFrequencyRadS) * (amplitudeMeters * amplitudeMeters)
    require(p.isFinite()) { "Analytical average power overflowed: $p" }
    return p
  }

  /** Exact continuum displacement `A cos(kx ∓ ωt)` at `(positionMeters, timeSeconds)`. */
  fun travelingSinusoidalDisplacement(
    parameters: WaveStringParameters,
    amplitudeMeters: Double,
    waveNumberRadPerM: Double,
    timeSeconds: Double,
    direction: WavePropagationDirection,
    positionMeters: Double,
  ): Double {
    val omega = parameters.waveSpeed * waveNumberRadPerM
    val phase = if (direction == WavePropagationDirection.RIGHT) {
      waveNumberRadPerM * positionMeters - omega * timeSeconds
    } else {
      waveNumberRadPerM * positionMeters + omega * timeSeconds
    }
    return amplitudeMeters * cos(phase)
  }

  /** Exact continuum transverse velocity `∂u/∂t` for `A cos(kx ∓ ωt)` at `(positionMeters, timeSeconds)`. */
  fun travelingSinusoidalVelocity(
    parameters: WaveStringParameters,
    amplitudeMeters: Double,
    waveNumberRadPerM: Double,
    timeSeconds: Double,
    direction: WavePropagationDirection,
    positionMeters: Double,
  ): Double {
    val omega = parameters.waveSpeed * waveNumberRadPerM
    return if (direction == WavePropagationDirection.RIGHT) {
      amplitudeMeters * omega * sin(waveNumberRadPerM * positionMeters - omega * timeSeconds)
    } else {
      -amplitudeMeters * omega * sin(waveNumberRadPerM * positionMeters + omega * timeSeconds)
    }
  }
}
