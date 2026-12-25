package com.example.physics.wavepropagation

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import kotlin.math.ceil

/** Resultant displacement extrema `(min, max)` across the 1D string in metres. */
data class WaveDisplacementExtrema(
  val minMeters: Double,
  val maxMeters: Double,
)

/**
 * Immutable snapshot of [WaveInterferenceEngine] state capturing the resultant string field,
 * every independent component field, and resultant mechanical energy computed directly from the
 * resultant state (preserving quadratic cross terms).
 */
class WaveInterferenceSnapshot internal constructor(
  val timeSeconds: Double,
  val stepCount: Long,
  val componentCount: Int,
  val gridPointCount: Int,
  val dx: Double,
  val waveSpeed: Double,
  val boundaryConditions: WaveBoundaryConditions,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val resultantEnergy: WaveEnergy,
  val initialResultantTotalEnergy: Double,
  val minResultantDisplacement: Double,
  val maxResultantDisplacement: Double,
  resultantDisplacement: DoubleArray,
  resultantVelocity: DoubleArray,
  componentDisplacements: Array<DoubleArray>,
  componentVelocities: Array<DoubleArray>,
  componentEnergies: Array<WaveEnergy>,
) {
  private val resultantU: DoubleArray = resultantDisplacement.copyOf()
  private val resultantV: DoubleArray = resultantVelocity.copyOf()
  private val compU: Array<DoubleArray> = Array(componentDisplacements.size) { componentDisplacements[it].copyOf() }
  private val compV: Array<DoubleArray> = Array(componentVelocities.size) { componentVelocities[it].copyOf() }
  private val compE: Array<WaveEnergy> = componentEnergies.copyOf()

  fun resultantDisplacementAt(index: Int): Double {
    require(index in 0 until gridPointCount) { "index $index out of bounds for $gridPointCount" }
    return resultantU[index]
  }

  fun resultantVelocityAt(index: Int): Double {
    require(index in 0 until gridPointCount) { "index $index out of bounds for $gridPointCount" }
    return resultantV[index]
  }

  fun componentDisplacementAt(componentIndex: Int, nodeIndex: Int): Double {
    require(componentIndex in 0 until componentCount) { "componentIndex $componentIndex out of bounds" }
    require(nodeIndex in 0 until gridPointCount) { "nodeIndex $nodeIndex out of bounds" }
    return compU[componentIndex][nodeIndex]
  }

  fun componentVelocityAt(componentIndex: Int, nodeIndex: Int): Double {
    require(componentIndex in 0 until componentCount) { "componentIndex $componentIndex out of bounds" }
    require(nodeIndex in 0 until gridPointCount) { "nodeIndex $nodeIndex out of bounds" }
    return compV[componentIndex][nodeIndex]
  }

  fun componentEnergy(componentIndex: Int): WaveEnergy {
    require(componentIndex in 0 until componentCount) { "componentIndex $componentIndex out of bounds" }
    return compE[componentIndex]
  }

  fun resultantDisplacementCopy(): DoubleArray = resultantU.copyOf()
  fun resultantVelocityCopy(): DoubleArray = resultantV.copyOf()

  fun componentDisplacementCopy(componentIndex: Int): DoubleArray {
    require(componentIndex in 0 until componentCount) { "componentIndex $componentIndex out of bounds" }
    return compU[componentIndex].copyOf()
  }

  fun componentVelocityCopy(componentIndex: Int): DoubleArray {
    require(componentIndex in 0 until componentCount) { "componentIndex $componentIndex out of bounds" }
    return compV[componentIndex].copyOf()
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is WaveInterferenceSnapshot) return false
    if (timeSeconds != other.timeSeconds ||
      stepCount != other.stepCount ||
      componentCount != other.componentCount ||
      gridPointCount != other.gridPointCount ||
      dx != other.dx ||
      waveSpeed != other.waveSpeed ||
      boundaryConditions != other.boundaryConditions ||
      lastCourantNumber != other.lastCourantNumber ||
      lastSubsteps != other.lastSubsteps ||
      resultantEnergy != other.resultantEnergy ||
      initialResultantTotalEnergy != other.initialResultantTotalEnergy ||
      minResultantDisplacement != other.minResultantDisplacement ||
      maxResultantDisplacement != other.maxResultantDisplacement ||
      !resultantU.contentEquals(other.resultantU) ||
      !resultantV.contentEquals(other.resultantV) ||
      !compE.contentEquals(other.compE)
    ) return false
    for (j in 0 until componentCount) {
      if (!compU[j].contentEquals(other.compU[j])) return false
      if (!compV[j].contentEquals(other.compV[j])) return false
    }
    return true
  }

  override fun hashCode(): Int {
    var result = timeSeconds.hashCode()
    result = 31 * result + stepCount.hashCode()
    result = 31 * result + componentCount
    result = 31 * result + gridPointCount
    result = 31 * result + boundaryConditions.hashCode()
    result = 31 * result + resultantEnergy.hashCode()
    result = 31 * result + resultantU.contentHashCode()
    result = 31 * result + resultantV.contentHashCode()
    return result
  }
}

/**
 * Coordinating engine running `2..4` independent Stage 6L/6N [WaveEquationEngine] component
 * simulations alongside one resultant [WaveEquationEngine] initialized from their algebraic sum.
 *
 * Guarantees strict group synchronization:
 * - Every engine uses identical [WaveStringParameters], [WaveBoundaryConditions], CFL limits, and
 *   accepted timestep `dt`.
 * - Pre-validation rejects invalid `dt` or substep overflow without touching any member engine.
 * - If any member engine rejects a step during group execution, all members are reset together
 *   to the configured initial state and [lastGroupResetOccurred] / [lastWarningMessage] are set.
 * - Zero heap allocations occur inside [step].
 *
 * Pure Kotlin: zero Android, AndroidX, or Compose dependencies.
 */
class WaveInterferenceEngine(
  val parameters: WaveStringParameters,
  componentInitialStates: List<WaveInitialState>,
  val maxCourantNumber: Double = MAX_COURANT_NUMBER,
  val maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
) {
  private val componentEngines: Array<WaveEquationEngine>
  private val resultantEngine: WaveEquationEngine

  /** Active endpoint boundary conditions shared by all components and resultant. */
  val boundaryConditions: WaveBoundaryConditions = parameters.boundaryConditions

  /** Number of independent wave components (`2..4`). */
  val componentCount: Int = componentInitialStates.size

  /** Total spatial grid points `N`. */
  val gridPointCount: Int = parameters.gridPointCount

  /** Uniform spatial grid spacing `Δx` (`m`). */
  val dx: Double = parameters.dx

  /** Transverse wave speed `c = sqrt(T / μ)` (`m/s`). */
  val waveSpeed: Double = parameters.waveSpeed

  /** Initial total mechanical energy of the resultant field (`J`). */
  val initialResultantTotalEnergy: Double

  /** True if the most recent rejected [step] triggered a synchronized group reset. */
  var lastGroupResetOccurred: Boolean = false
    private set

  /** Human-readable warning from the most recent rejected [step], or `null` after success/reset. */
  var lastWarningMessage: String? = null
    private set

  init {
    require(maxCourantNumber.isFinite() && maxCourantNumber > 0.0 && maxCourantNumber <= MAX_COURANT_NUMBER) {
      "maxCourantNumber must be finite and in (0, $MAX_COURANT_NUMBER], got $maxCourantNumber"
    }
    require(maxInternalSubsteps >= 1) {
      "maxInternalSubsteps must be >= 1, got $maxInternalSubsteps"
    }

    val combinedInitial = WaveSuperposition.combine(parameters, componentInitialStates)
    componentEngines = Array(componentInitialStates.size) { idx ->
      WaveEquationEngine(
        parameters = parameters,
        initialState = componentInitialStates[idx],
        maxCourantNumber = maxCourantNumber,
        maxInternalSubsteps = maxInternalSubsteps,
      )
    }
    resultantEngine = WaveEquationEngine(
      parameters = parameters,
      initialState = combinedInitial,
      maxCourantNumber = maxCourantNumber,
      maxInternalSubsteps = maxInternalSubsteps,
    )
    initialResultantTotalEnergy = resultantEngine.initialTotalEnergy
  }

  /** Synchronized simulation time (`s`). */
  val simulationTime: Double get() = resultantEngine.simulationTime

  /** Synchronized accepted outer step count. */
  val stepCount: Long get() = resultantEngine.stepCount

  /** Courant number used on the most recently accepted step. */
  val lastCourantNumber: Double get() = resultantEngine.lastCourantNumber

  /** Internal Velocity Verlet substeps used on the most recently accepted step. */
  val lastSubsteps: Int get() = resultantEngine.lastSubsteps

  fun resultantDisplacementAt(index: Int): Double = resultantEngine.displacementAt(index)
  fun resultantVelocityAt(index: Int): Double = resultantEngine.velocityAt(index)

  fun componentDisplacementAt(componentIndex: Int, nodeIndex: Int): Double {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].displacementAt(nodeIndex)
  }

  fun componentVelocityAt(componentIndex: Int, nodeIndex: Int): Double {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].velocityAt(nodeIndex)
  }

  fun copyResultantDisplacementInto(target: DoubleArray) {
    resultantEngine.copyDisplacementInto(target)
  }

  fun copyResultantVelocityInto(target: DoubleArray) {
    resultantEngine.copyVelocityInto(target)
  }

  fun copyComponentDisplacementInto(componentIndex: Int, target: DoubleArray) {
    checkComponentIndex(componentIndex)
    componentEngines[componentIndex].copyDisplacementInto(target)
  }

  fun copyComponentVelocityInto(componentIndex: Int, target: DoubleArray) {
    checkComponentIndex(componentIndex)
    componentEngines[componentIndex].copyVelocityInto(target)
  }

  fun resultantDisplacementCopy(): DoubleArray = resultantEngine.displacementCopy()
  fun resultantVelocityCopy(): DoubleArray = resultantEngine.velocityCopy()

  fun componentDisplacementCopy(componentIndex: Int): DoubleArray {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].displacementCopy()
  }

  fun componentVelocityCopy(componentIndex: Int): DoubleArray {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].velocityCopy()
  }

  /**
   * Computes mechanical energy directly from the **resultant** displacement and velocity field
   * (using Stage 6N half-cell weights). Never sums individual component energies.
   */
  fun resultantEnergy(): WaveEnergy = resultantEngine.energy()

  /** Mechanical energy of an individual component engine (`J`). */
  fun componentEnergy(componentIndex: Int): WaveEnergy {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].energy()
  }

  fun componentSimulationTime(componentIndex: Int): Double {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].simulationTime
  }

  fun componentStepCount(componentIndex: Int): Long {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].stepCount
  }

  fun componentLastCourantNumber(componentIndex: Int): Double {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].lastCourantNumber
  }

  fun componentLastSubsteps(componentIndex: Int): Int {
    checkComponentIndex(componentIndex)
    return componentEngines[componentIndex].lastSubsteps
  }

  /** Computes the actual minimum and maximum resultant displacement across all grid points (`m`). */
  fun resultantExtrema(): WaveDisplacementExtrema {
    var minVal = resultantEngine.displacementAt(0)
    var maxVal = minVal
    for (i in 1 until gridPointCount) {
      val v = resultantEngine.displacementAt(i)
      if (v < minVal) minVal = v
      if (v > maxVal) maxVal = v
    }
    return WaveDisplacementExtrema(minMeters = minVal, maxMeters = maxVal)
  }

  /**
   * Advances every component engine and the resultant engine synchronously by [dt] seconds.
   *
   * Zero heap allocations inside this method.
   *
   * If [dt] fails pre-validation (non-positive, non-finite, or exceeding CFL / 256-substep cap),
   * returns `false` without mutating any engine. If any member engine unexpectedly rejects after
   * pre-validation, resets the entire group synchronously to the configured initial state.
   */
  fun step(dt: Double): Boolean {
    if (!canAdvanceBy(dt)) {
      lastGroupResetOccurred = false
      lastWarningMessage =
        "Step Δt=$dt s rejected (exceeds C ≤ $maxCourantNumber / $maxInternalSubsteps-substep limit or invalid value). Group state preserved."
      return false
    }

    val allAccepted = advanceGroupInternal(dt)
    if (!allAccepted) {
      resetAllEngines()
      lastGroupResetOccurred = true
      lastWarningMessage =
        "A wave engine rejected Δt=$dt s; the entire group was reset synchronously to t = 0 s to prevent desynchronization."
      return false
    }

    // Verify exact synchronization post-condition across all member engines.
    val targetTime = resultantEngine.simulationTime
    val targetSteps = resultantEngine.stepCount
    for (j in 0 until componentEngines.size) {
      val engine = componentEngines[j]
      if (engine.simulationTime != targetTime || engine.stepCount != targetSteps) {
        resetAllEngines()
        lastGroupResetOccurred = true
        lastWarningMessage =
          "Synchronization drift detected; the entire group was reset to t = 0 s."
        return false
      }
    }

    lastGroupResetOccurred = false
    lastWarningMessage = null
    return true
  }

  /** Resets every component engine and the resultant engine back to `t = 0 s`. */
  fun reset() {
    resetAllEngines()
    lastGroupResetOccurred = false
    lastWarningMessage = null
  }

  /** Captures an immutable defensively copied snapshot of the entire synchronized group. */
  fun snapshot(): WaveInterferenceSnapshot {
    val extrema = resultantExtrema()
    val compU = Array(componentCount) { componentEngines[it].displacementCopy() }
    val compV = Array(componentCount) { componentEngines[it].velocityCopy() }
    val compE = Array(componentCount) { componentEngines[it].energy() }
    return WaveInterferenceSnapshot(
      timeSeconds = resultantEngine.simulationTime,
      stepCount = resultantEngine.stepCount,
      componentCount = componentCount,
      gridPointCount = gridPointCount,
      dx = dx,
      waveSpeed = waveSpeed,
      boundaryConditions = boundaryConditions,
      lastCourantNumber = resultantEngine.lastCourantNumber,
      lastSubsteps = resultantEngine.lastSubsteps,
      resultantEnergy = resultantEngine.energy(),
      initialResultantTotalEnergy = initialResultantTotalEnergy,
      minResultantDisplacement = extrema.minMeters,
      maxResultantDisplacement = extrema.maxMeters,
      resultantDisplacement = resultantEngine.displacementCopy(),
      resultantVelocity = resultantEngine.velocityCopy(),
      componentDisplacements = compU,
      componentVelocities = compV,
      componentEnergies = compE,
    )
  }

  private fun advanceGroupInternal(dt: Double): Boolean {
    for (j in 0 until componentEngines.size) {
      if (!componentEngines[j].step(dt)) return false
    }
    if (!resultantEngine.step(dt)) return false
    return true
  }

  private fun canAdvanceBy(dt: Double): Boolean {
    if (!dt.isFinite() || dt <= 0.0) return false
    val courantTotal = (waveSpeed * dt) / dx
    if (!courantTotal.isFinite()) return false
    var substeps = if (courantTotal > maxCourantNumber) {
      val needed = ceil(courantTotal / maxCourantNumber)
      if (!needed.isFinite() || needed > maxInternalSubsteps.toDouble()) return false
      needed.toInt().coerceAtLeast(1)
    } else {
      1
    }
    while ((waveSpeed * (dt / substeps)) / dx > maxCourantNumber) {
      if (substeps >= maxInternalSubsteps) return false
      substeps++
    }
    val dtSub = dt / substeps
    val courantSub = (waveSpeed * dtSub) / dx
    if (!dtSub.isFinite() || dtSub <= 0.0 || !courantSub.isFinite() || courantSub > maxCourantNumber) {
      return false
    }
    return (resultantEngine.simulationTime + dt).isFinite()
  }

  private fun resetAllEngines() {
    for (j in 0 until componentEngines.size) {
      componentEngines[j].reset()
    }
    resultantEngine.reset()
  }

  private fun checkComponentIndex(componentIndex: Int) {
    require(componentIndex in 0 until componentCount) {
      "componentIndex $componentIndex out of bounds for componentCount $componentCount"
    }
  }

  companion object {
    /**
     * Convenience factory initializing all component engines from validated
     * [TravelingGaussianPulse] specifications under [parameters].
     */
    fun fromPulses(
      parameters: WaveStringParameters,
      pulses: List<TravelingGaussianPulse>,
      maxCourantNumber: Double = MAX_COURANT_NUMBER,
      maxInternalSubsteps: Int = MAX_INTERNAL_SUBSTEPS,
    ): WaveInterferenceEngine {
      require(pulses.size in WaveSuperposition.MIN_COMPONENTS..WaveSuperposition.MAX_COMPONENTS) {
        "Pulse count must be in ${WaveSuperposition.MIN_COMPONENTS}..${WaveSuperposition.MAX_COMPONENTS}, got ${pulses.size}"
      }
      val states = ArrayList<WaveInitialState>(pulses.size)
      for (pulse in pulses) {
        states.add(pulse.toInitialState(parameters))
      }
      return WaveInterferenceEngine(
        parameters = parameters,
        componentInitialStates = states,
        maxCourantNumber = maxCourantNumber,
        maxInternalSubsteps = maxInternalSubsteps,
      )
    }
  }
}
