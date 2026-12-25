package com.example.physics.wavepropagation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Conservative maximum Courant number `C = c · Δt / Δx ≤ 0.9` enforced on every internal substep. */
const val MAX_COURANT_NUMBER: Double = 0.9

/** Minimum grid point count (two endpoints plus at least one interior point). */
const val MIN_GRID_POINTS: Int = 3

/** Upper grid point limit protecting runtime memory and computation time. */
const val MAX_GRID_POINTS: Int = 4096

/**
 * Physical boundary condition applied at an individual endpoint of the 1D stretched string.
 *
 * - [FIXED]: Dirichlet condition `u = 0` (velocity remains `0`; reflected displacement is inverted, `R = −1`).
 * - [FREE]: Neumann condition `∂u/∂x = 0` (zero transverse slope; reflected displacement is not inverted, `R = +1`).
 */
enum class WaveEndCondition(val label: String) {
  FIXED("Fixed"),
  FREE("Free"),
}

/**
 * Independently configurable left and right endpoint boundary conditions for the 1D string.
 *
 * Defaults to [FIXED_FIXED] to preserve Stage 6L backward compatibility.
 */
data class WaveBoundaryConditions(
  val left: WaveEndCondition = WaveEndCondition.FIXED,
  val right: WaveEndCondition = WaveEndCondition.FIXED,
) {
  /** Human-readable configuration label (e.g. `"Fixed–Fixed"`, `"Fixed–Free"`). */
  val label: String get() = "${left.label}–${right.label}"

  /** Kinetic-energy control-volume weight at `x = 0`: `0.0` for [WaveEndCondition.FIXED], `0.5` for [WaveEndCondition.FREE]. */
  val leftKineticWeight: Double get() = if (left == WaveEndCondition.FREE) 0.5 else 0.0

  /** Kinetic-energy control-volume weight at `x = L`: `0.0` for [WaveEndCondition.FIXED], `0.5` for [WaveEndCondition.FREE]. */
  val rightKineticWeight: Double get() = if (right == WaveEndCondition.FREE) 0.5 else 0.0

  companion object {
    val FIXED_FIXED = WaveBoundaryConditions(WaveEndCondition.FIXED, WaveEndCondition.FIXED)
    val FREE_FREE = WaveBoundaryConditions(WaveEndCondition.FREE, WaveEndCondition.FREE)
    val FIXED_FREE = WaveBoundaryConditions(WaveEndCondition.FIXED, WaveEndCondition.FREE)
    val FREE_FIXED = WaveBoundaryConditions(WaveEndCondition.FREE, WaveEndCondition.FIXED)
  }
}

/**
 * Validated SI parameters for a uniform one-dimensional stretched string.
 *
 * Governing classical wave equation:
 * `μ · ∂²u/∂t² = T · ∂²u/∂x²`, equivalently `∂²u/∂t² = c² · ∂²u/∂x²` with `c = sqrt(T / μ)`.
 *
 * Spatial discretization uses [gridPointCount] evenly spaced nodes including both endpoints:
 * `Δx = L / (N - 1)`.
 *
 * [boundaryConditions] defaults to [WaveBoundaryConditions.FIXED_FIXED] for Stage 6L compatibility.
 *
 * Pure Kotlin: zero Android, AndroidX, or Compose dependencies.
 */
data class WaveStringParameters(
  val lengthMeters: Double,
  val tensionNewtons: Double,
  val linearDensityKgPerM: Double,
  val gridPointCount: Int,
  val boundaryConditions: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
) {
  init {
    require(lengthMeters.isFinite() && lengthMeters > 0.0) {
      "lengthMeters must be finite and > 0 m, got $lengthMeters"
    }
    require(tensionNewtons.isFinite() && tensionNewtons > 0.0) {
      "tensionNewtons must be finite and > 0 N, got $tensionNewtons"
    }
    require(linearDensityKgPerM.isFinite() && linearDensityKgPerM > 0.0) {
      "linearDensityKgPerM must be finite and > 0 kg/m, got $linearDensityKgPerM"
    }
    require(gridPointCount in MIN_GRID_POINTS..MAX_GRID_POINTS) {
      "gridPointCount must be in $MIN_GRID_POINTS..$MAX_GRID_POINTS, got $gridPointCount"
    }

    val spacing = lengthMeters / (gridPointCount - 1)
    require(spacing.isFinite() && spacing > 0.0) {
      "derived spatial spacing dx must be finite and > 0 m, got $spacing"
    }

    val c2 = tensionNewtons / linearDensityKgPerM
    require(c2.isFinite() && c2 > 0.0) {
      "derived wave speed squared c^2 = T / mu must be finite and > 0 (m/s)^2, got $c2"
    }

    val c = sqrt(c2)
    require(c.isFinite() && c > 0.0) {
      "derived wave speed c must be finite and > 0 m/s, got $c"
    }

    val c2OverDx2 = (c2 / spacing) / spacing
    require(c2OverDx2.isFinite() && c2OverDx2 > 0.0) {
      "derived stiffness factor c^2 / dx^2 must be finite and > 0 s^-2, got $c2OverDx2"
    }

    val stableDt = (MAX_COURANT_NUMBER * spacing) / c
    require(stableDt.isFinite() && stableDt > 0.0) {
      "derived maximum stable substep dt must be finite and > 0 s, got $stableDt"
    }

    val potentialFactor = (tensionNewtons / 2.0) / spacing
    require(potentialFactor.isFinite() && potentialFactor > 0.0) {
      "derived potential energy factor T / (2 dx) must be finite and > 0 N/m, got $potentialFactor"
    }

    val kineticFactor = 0.5 * linearDensityKgPerM * spacing
    require(kineticFactor.isFinite() && kineticFactor > 0.0) {
      "derived kinetic energy factor 0.5 * mu * dx must be finite and > 0 kg, got $kineticFactor"
    }
  }

  /** Number of spatial intervals `N - 1`. */
  val segmentCount: Int get() = gridPointCount - 1

  /** Number of interior movable grid points `N - 2`. */
  val interiorPointCount: Int get() = gridPointCount - 2

  /** Uniform spatial spacing `Δx = L / (N - 1)` in metres (`m`). */
  val dx: Double get() = lengthMeters / (gridPointCount - 1)

  /** Squared transverse wave speed `c² = T / μ` in `(m/s)²`. */
  val waveSpeedSquared: Double get() = tensionNewtons / linearDensityKgPerM

  /** Transverse wave speed `c = sqrt(T / μ)` in metres per second (`m/s`). */
  val waveSpeed: Double get() = sqrt(waveSpeedSquared)

  /** Maximum internal substep duration satisfying `c · Δt / Δx ≤ 0.9` (`s`). */
  val maxStableSubstepDt: Double get() = (MAX_COURANT_NUMBER * dx) / waveSpeed

  /** Spatial coordinate `x_i = i · Δx` (`m`) for node [index]. */
  fun positionAt(index: Int): Double {
    require(index in 0 until gridPointCount) {
      "index $index out of bounds for gridPointCount $gridPointCount"
    }
    return index * dx
  }

  /**
   * Valid discrete normal-mode index range for the active [boundaryConditions]:
   * - Fixed–Fixed: `1 .. N − 2`
   * - Free–Free: `0 .. N − 1` (`0` is the zero-frequency uniform translation mode)
   * - Fixed–Free / Free–Fixed: `1 .. N − 1`
   */
  fun validModeRange(): IntRange =
    if (boundaryConditions.left == WaveEndCondition.FIXED && boundaryConditions.right == WaveEndCondition.FIXED) {
      1..interiorPointCount
    } else if (boundaryConditions.left == WaveEndCondition.FREE && boundaryConditions.right == WaveEndCondition.FREE) {
      0..segmentCount
    } else {
      1..segmentCount
    }

  /**
   * Dimensionless discrete spatial wavenumber `q_p` (`rad/node`) for normal mode [modeNumber]
   * under the active [boundaryConditions].
   */
  fun discreteModeWaveNumber(modeNumber: Int): Double {
    val range = validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${boundaryConditions.label}, got $modeNumber"
    }
    val seg = segmentCount.toDouble()
    return if (boundaryConditions.left == boundaryConditions.right) {
      (modeNumber * PI) / seg
    } else {
      ((modeNumber - 0.5) * PI) / seg
    }
  }

  /**
   * Spatial profile factor at node [index] (`sin(q_p i)` when left is fixed, `cos(q_p i)` when
   * left is free), preserving exact endpoint zeros for fixed ends.
   */
  internal fun discreteModeSpatialFactor(modeNumber: Int, index: Int): Double {
    require(index in 0 until gridPointCount) {
      "index $index out of bounds for gridPointCount $gridPointCount"
    }
    if (index == 0 && boundaryConditions.left == WaveEndCondition.FIXED) return 0.0
    if (index == segmentCount && boundaryConditions.right == WaveEndCondition.FIXED) return 0.0
    val qp = discreteModeWaveNumber(modeNumber)
    return if (boundaryConditions.left == WaveEndCondition.FIXED) {
      sin(qp * index)
    } else {
      cos(qp * index)
    }
  }

  /**
   * Exact angular frequency `ω_p = (2c / Δx) sin(q_p / 2)` (`rad/s`) of discrete normal mode
   * [modeNumber] for the semi-discrete finite-difference system under [boundaryConditions].
   *
   * Returns `0.0` explicitly for the Free–Free uniform translation mode `p = 0`.
   */
  fun discreteModeAngularFrequency(modeNumber: Int): Double {
    val range = validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${boundaryConditions.label}, got $modeNumber"
    }
    if (boundaryConditions == WaveBoundaryConditions.FREE_FREE && modeNumber == 0) {
      return 0.0
    }
    val qp = discreteModeWaveNumber(modeNumber)
    val omega = (2.0 * waveSpeed / dx) * sin(qp * 0.5)
    require(omega.isFinite() && omega > 0.0) {
      "derived discrete mode angular frequency must be finite and > 0, got $omega"
    }
    return omega
  }
}

/**
 * Structured discrete mechanical energy breakdown for the stretched string in joules (`J`).
 *
 * - [kineticEnergy]: `E_K = ½ μ Δx (w_0 v_0² + Σ_{i=1}^{N-2} v_i² + w_{N-1} v_{N-1}²)`
 *   where `w = 0` for a fixed endpoint and `w = 1/2` for a free endpoint (half-cell mass).
 * - [potentialEnergy]: `E_P = (T / (2Δx)) Σ_{i=0}^{N-2} (u_{i+1} - u_i)²`
 * - [totalEnergy]: `E = E_K + E_P`
 */
data class WaveEnergy(
  val kineticEnergy: Double,
  val potentialEnergy: Double,
  val totalEnergy: Double,
) {
  /** Returns `true` when kinetic, potential, and total energy are all finite. */
  fun isFinite(): Boolean =
    kineticEnergy.isFinite() && potentialEnergy.isFinite() && totalEnergy.isFinite()
}

/**
 * Validated, defensively copied initial displacement and velocity fields for a 1D string.
 *
 * - Fixed endpoints require strictly zero initial displacement and velocity.
 * - Free endpoints allow any finite initial displacement and velocity.
 * - External mutations to constructor inputs or returned copies cannot affect this instance.
 *
 * Defaults to [WaveBoundaryConditions.FIXED_FIXED] for Stage 6L compatibility.
 */
class WaveInitialState(
  displacement: DoubleArray,
  velocity: DoubleArray,
  val boundaryConditions: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
) {
  private val displacementData: DoubleArray
  private val velocityData: DoubleArray

  init {
    require(displacement.size >= MIN_GRID_POINTS) {
      "displacement array length must be >= $MIN_GRID_POINTS, got ${displacement.size}"
    }
    require(displacement.size == velocity.size) {
      "displacement length (${displacement.size}) must equal velocity length (${velocity.size})"
    }

    val n = displacement.size
    val uCopy = displacement.copyOf()
    val vCopy = velocity.copyOf()

    for (i in 0 until n) {
      require(uCopy[i].isFinite()) {
        "initial displacement at index $i must be finite (m), got ${uCopy[i]}"
      }
      require(vCopy[i].isFinite()) {
        "initial velocity at index $i must be finite (m/s), got ${vCopy[i]}"
      }
    }

    if (boundaryConditions.left == WaveEndCondition.FIXED) {
      require(uCopy[0] == 0.0) {
        "fixed left endpoint must have zero initial displacement (got u[0]=${uCopy[0]})"
      }
      require(vCopy[0] == 0.0) {
        "fixed left endpoint must have zero initial velocity (got v[0]=${vCopy[0]})"
      }
    }
    if (boundaryConditions.right == WaveEndCondition.FIXED) {
      require(uCopy[n - 1] == 0.0) {
        "fixed right endpoint must have zero initial displacement (got u[${n - 1}]=${uCopy[n - 1]})"
      }
      require(vCopy[n - 1] == 0.0) {
        "fixed right endpoint must have zero initial velocity (got v[${n - 1}]=${vCopy[n - 1]})"
      }
    }

    displacementData = uCopy
    velocityData = vCopy
  }

  /** Total number of spatial grid points `N` including both endpoints. */
  val gridPointCount: Int get() = displacementData.size

  /** Initial displacement `u_i(0)` (`m`) at node [index]. */
  fun displacementAt(index: Int): Double {
    require(index in 0 until displacementData.size) {
      "index $index out of bounds for gridPointCount ${displacementData.size}"
    }
    return displacementData[index]
  }

  /** Initial velocity `v_i(0)` (`m/s`) at node [index]. */
  fun velocityAt(index: Int): Double {
    require(index in 0 until velocityData.size) {
      "index $index out of bounds for gridPointCount ${velocityData.size}"
    }
    return velocityData[index]
  }

  /** Returns a defensive copy of the initial displacement field (`m`). */
  fun displacementCopy(): DoubleArray = displacementData.copyOf()

  /** Returns a defensive copy of the initial velocity field (`m/s`). */
  fun velocityCopy(): DoubleArray = velocityData.copyOf()

  /** Copies the initial displacement field into caller-provided [target]. */
  fun copyDisplacementInto(target: DoubleArray) {
    require(target.size == displacementData.size) {
      "target length (${target.size}) must equal gridPointCount (${displacementData.size})"
    }
    displacementData.copyInto(target)
  }

  /** Copies the initial velocity field into caller-provided [target]. */
  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == velocityData.size) {
      "target length (${target.size}) must equal gridPointCount (${velocityData.size})"
    }
    velocityData.copyInto(target)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is WaveInitialState) return false
    return boundaryConditions == other.boundaryConditions &&
      displacementData.contentEquals(other.displacementData) &&
      velocityData.contentEquals(other.velocityData)
  }

  override fun hashCode(): Int {
    var result = displacementData.contentHashCode()
    result = 31 * result + velocityData.contentHashCode()
    result = 31 * result + boundaryConditions.hashCode()
    return result
  }

  override fun toString(): String =
    "WaveInitialState(gridPointCount=$gridPointCount, boundary=${boundaryConditions.label})"

  companion object {
    /** Zero-displacement, zero-velocity equilibrium state for [gridPointCount] nodes. */
    fun equilibrium(
      gridPointCount: Int,
      boundaryConditions: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
    ): WaveInitialState {
      require(gridPointCount in MIN_GRID_POINTS..MAX_GRID_POINTS) {
        "gridPointCount must be in $MIN_GRID_POINTS..$MAX_GRID_POINTS, got $gridPointCount"
      }
      return WaveInitialState(
        displacement = DoubleArray(gridPointCount),
        velocity = DoubleArray(gridPointCount),
        boundaryConditions = boundaryConditions,
      )
    }

    /**
     * Boundary-aware discrete normal mode with zero initial velocity under
     * [WaveStringParameters.boundaryConditions].
     */
    fun discreteNormalMode(
      parameters: WaveStringParameters,
      modeNumber: Int,
      amplitudeMeters: Double,
    ): WaveInitialState {
      val range = parameters.validModeRange()
      require(modeNumber in range) {
        "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
      }
      require(amplitudeMeters.isFinite()) {
        "amplitudeMeters must be finite (m), got $amplitudeMeters"
      }
      val n = parameters.gridPointCount
      val u = DoubleArray(n)
      val v = DoubleArray(n)
      for (i in 0 until n) {
        u[i] = amplitudeMeters * parameters.discreteModeSpatialFactor(modeNumber, i)
      }
      if (parameters.boundaryConditions.left == WaveEndCondition.FIXED) u[0] = 0.0
      if (parameters.boundaryConditions.right == WaveEndCondition.FIXED) u[n - 1] = 0.0
      return WaveInitialState(u, v, parameters.boundaryConditions)
    }

    /**
     * Stage 6L discrete sine normal mode `u_i(0) = A · sin(pπi / (N - 1))` with zero initial velocity.
     * Retained for full backward compatibility.
     */
    fun discreteSineMode(
      parameters: WaveStringParameters,
      modeNumber: Int,
      amplitudeMeters: Double,
    ): WaveInitialState = discreteNormalMode(parameters, modeNumber, amplitudeMeters)

    /**
     * Localized Gaussian displacement pulse with zero initial velocity, respecting the string's
     * [WaveStringParameters.boundaryConditions].
     *
     * - Fixed–Fixed: preserves Stage 6L linear-baseline endpoint clamping bit-for-bit.
     * - Fixed–Free / Free–Fixed: shifts by the fixed endpoint's Gaussian value so the fixed end is
     *   strictly zero while the free end floats freely.
     * - Free–Free: uses the pure unshifted Gaussian profile.
     */
    fun localizedGaussianPulse(
      parameters: WaveStringParameters,
      centerMeters: Double,
      widthMeters: Double,
      amplitudeMeters: Double,
    ): WaveInitialState {
      require(centerMeters.isFinite() && centerMeters > 0.0 && centerMeters < parameters.lengthMeters) {
        "centerMeters must lie strictly inside (0, ${parameters.lengthMeters}), got $centerMeters"
      }
      require(widthMeters.isFinite() && widthMeters > 0.0) {
        "widthMeters must be finite and > 0 m, got $widthMeters"
      }
      require(amplitudeMeters.isFinite()) {
        "amplitudeMeters must be finite (m), got $amplitudeMeters"
      }

      val bc = parameters.boundaryConditions
      val n = parameters.gridPointCount
      val u = DoubleArray(n)
      val v = DoubleArray(n)
      val invTwoWidthSq = 1.0 / (2.0 * widthMeters * widthMeters)
      val g0 = exp(-(centerMeters * centerMeters) * invTwoWidthSq)
      val dEnd = parameters.lengthMeters - centerMeters
      val gEnd = exp(-(dEnd * dEnd) * invTwoWidthSq)
      val seg = parameters.segmentCount.toDouble()

      for (i in 0 until n) {
        val x = i * parameters.dx
        val d = x - centerMeters
        val raw = exp(-(d * d) * invTwoWidthSq)
        val value = if (bc.left == WaveEndCondition.FIXED && bc.right == WaveEndCondition.FIXED) {
          val t = i / seg
          raw - (g0 + (gEnd - g0) * t)
        } else if (bc.left == WaveEndCondition.FIXED) {
          raw - g0
        } else if (bc.right == WaveEndCondition.FIXED) {
          raw - gEnd
        } else {
          raw
        }
        u[i] = amplitudeMeters * value
      }
      if (bc.left == WaveEndCondition.FIXED) u[0] = 0.0
      if (bc.right == WaveEndCondition.FIXED) u[n - 1] = 0.0
      return WaveInitialState(u, v, bc)
    }
  }
}

/**
 * Immutable snapshot of [WaveEquationEngine] state captured at a specific instant in SI units.
 *
 * Internal backing arrays are never exposed directly.
 */
class WaveSnapshot internal constructor(
  val timeSeconds: Double,
  val stepCount: Long,
  val gridPointCount: Int,
  val dx: Double,
  val waveSpeed: Double,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val energy: WaveEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  displacement: DoubleArray,
  velocity: DoubleArray,
  val boundaryConditions: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
) {
  private val displacementData: DoubleArray = displacement.copyOf()
  private val velocityData: DoubleArray = velocity.copyOf()

  /** Displacement `u_i` (`m`) at node [index]. */
  fun displacementAt(index: Int): Double {
    require(index in 0 until gridPointCount) {
      "index $index out of bounds for gridPointCount $gridPointCount"
    }
    return displacementData[index]
  }

  /** Velocity `v_i` (`m/s`) at node [index]. */
  fun velocityAt(index: Int): Double {
    require(index in 0 until gridPointCount) {
      "index $index out of bounds for gridPointCount $gridPointCount"
    }
    return velocityData[index]
  }

  /** Returns a defensive copy of the snapshot displacement field (`m`). */
  fun displacementCopy(): DoubleArray = displacementData.copyOf()

  /** Returns a defensive copy of the snapshot velocity field (`m/s`). */
  fun velocityCopy(): DoubleArray = velocityData.copyOf()

  /** Copies the snapshot displacement field into caller-provided [target]. */
  fun copyDisplacementInto(target: DoubleArray) {
    require(target.size == gridPointCount) {
      "target length (${target.size}) must equal gridPointCount ($gridPointCount)"
    }
    displacementData.copyInto(target)
  }

  /** Copies the snapshot velocity field into caller-provided [target]. */
  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == gridPointCount) {
      "target length (${target.size}) must equal gridPointCount ($gridPointCount)"
    }
    velocityData.copyInto(target)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is WaveSnapshot) return false
    return timeSeconds == other.timeSeconds &&
      stepCount == other.stepCount &&
      gridPointCount == other.gridPointCount &&
      dx == other.dx &&
      waveSpeed == other.waveSpeed &&
      lastCourantNumber == other.lastCourantNumber &&
      lastSubsteps == other.lastSubsteps &&
      energy == other.energy &&
      initialTotalEnergy == other.initialTotalEnergy &&
      energyDrift == other.energyDrift &&
      relativeEnergyDrift == other.relativeEnergyDrift &&
      boundaryConditions == other.boundaryConditions &&
      displacementData.contentEquals(other.displacementData) &&
      velocityData.contentEquals(other.velocityData)
  }

  override fun hashCode(): Int {
    var result = timeSeconds.hashCode()
    result = 31 * result + stepCount.hashCode()
    result = 31 * result + gridPointCount
    result = 31 * result + dx.hashCode()
    result = 31 * result + waveSpeed.hashCode()
    result = 31 * result + lastCourantNumber.hashCode()
    result = 31 * result + lastSubsteps
    result = 31 * result + energy.hashCode()
    result = 31 * result + initialTotalEnergy.hashCode()
    result = 31 * result + energyDrift.hashCode()
    result = 31 * result + relativeEnergyDrift.hashCode()
    result = 31 * result + boundaryConditions.hashCode()
    result = 31 * result + displacementData.contentHashCode()
    result = 31 * result + velocityData.contentHashCode()
    return result
  }

  override fun toString(): String =
    "WaveSnapshot(t=$timeSeconds, steps=$stepCount, N=$gridPointCount, bc=${boundaryConditions.label}, E=${energy.totalEnergy}, C=$lastCourantNumber, substeps=$lastSubsteps)"
}

/**
 * Computes discrete kinetic, potential, and total mechanical energy of the stretched string in
 * joules, applying half-cell control-volume kinetic weights (`w = 0.5`) at free endpoints and
 * `w = 0.0` at fixed endpoints.
 */
internal fun computeWaveEnergy(
  linearDensityKgPerM: Double,
  tensionNewtons: Double,
  dx: Double,
  displacement: DoubleArray,
  velocity: DoubleArray,
  boundaryConditions: WaveBoundaryConditions = WaveBoundaryConditions.FIXED_FIXED,
): WaveEnergy {
  val n = displacement.size
  val keFactor = 0.5 * linearDensityKgPerM * dx
  val peFactor = (tensionNewtons / 2.0) / dx

  var vSqSum = 0.0
  val wLeft = boundaryConditions.leftKineticWeight
  if (wLeft > 0.0) {
    val term = wLeft * velocity[0] * velocity[0]
    if (!term.isFinite()) {
      return WaveEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    vSqSum += term
  }
  for (i in 1 until n - 1) {
    val vi = velocity[i]
    val term = vi * vi
    if (!term.isFinite()) {
      return WaveEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    vSqSum += term
    if (!vSqSum.isFinite()) {
      return WaveEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }
  val wRight = boundaryConditions.rightKineticWeight
  if (wRight > 0.0) {
    val vLast = velocity[n - 1]
    val term = wRight * vLast * vLast
    if (!term.isFinite()) {
      return WaveEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    vSqSum += term
    if (!vSqSum.isFinite()) {
      return WaveEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }

  var slopeSqSum = 0.0
  for (i in 0 until n - 1) {
    val du = displacement[i + 1] - displacement[i]
    val term = du * du
    if (!term.isFinite()) {
      return WaveEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    slopeSqSum += term
    if (!slopeSqSum.isFinite()) {
      return WaveEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }

  val ke = keFactor * vSqSum
  val pe = peFactor * slopeSqSum
  val total = ke + pe
  return WaveEnergy(
    kineticEnergy = ke,
    potentialEnergy = pe,
    totalEnergy = total,
  )
}
