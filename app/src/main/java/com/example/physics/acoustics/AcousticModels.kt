package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Conservative maximum acoustic Courant number `C = c · Δt / Δx ≤ 0.9` enforced per substep. */
const val MAX_ACOUSTIC_COURANT_NUMBER: Double = 0.9

/**
 * Minimum pressure-cell count (`N = 2` cells, `N + 1 = 3` velocity faces, guaranteeing at least one
 * interior velocity face for coupled pressure-velocity evolution and intensity evaluation).
 */
const val MIN_ACOUSTIC_CELLS: Int = 2

/** Upper pressure-cell limit protecting JVM/device memory and real-time computation budgets. */
const val MAX_ACOUSTIC_CELLS: Int = 4096

/** Signed propagation direction along the 1D duct axis (`+x` is [RIGHT], `−x` is [LEFT]). */
enum class AcousticPropagationDirection(val sign: Double, val label: String) {
  RIGHT(1.0, "Right (+x)"),
  LEFT(-1.0, "Left (−x)"),
}

/**
 * Ideal acoustic boundary condition applied independently at a duct endpoint.
 *
 * - [RIGID_CLOSED]: Zero normal particle velocity (`u = 0`).
 *   Pressure reflection coefficient `R_p = +1` (non-inverted); velocity reflection `R_u = −1`.
 * - [OPEN_PRESSURE_RELEASE]: Ideal zero pressure perturbation (`p' = 0`).
 *   Pressure reflection coefficient `R_p = −1` (inverted); velocity reflection `R_u = +1`.
 *   Does not model real open-end radiation impedance or viscous/end-correction losses.
 */
enum class AcousticEndCondition(
  val label: String,
  val pressureReflectionCoefficient: Double,
  val velocityReflectionCoefficient: Double,
) {
  RIGID_CLOSED(
    label = "Rigid",
    pressureReflectionCoefficient = 1.0,
    velocityReflectionCoefficient = -1.0,
  ),
  OPEN_PRESSURE_RELEASE(
    label = "Open",
    pressureReflectionCoefficient = -1.0,
    velocityReflectionCoefficient = 1.0,
  ),
}

/**
 * Independently configurable left (`x = 0`) and right (`x = L`) boundary conditions for a uniform
 * 1D acoustic duct. Defaults to [RIGID_RIGID].
 */
data class AcousticBoundaryConditions(
  val left: AcousticEndCondition = AcousticEndCondition.RIGID_CLOSED,
  val right: AcousticEndCondition = AcousticEndCondition.RIGID_CLOSED,
) {
  /** Human-readable label (e.g. `"Rigid–Rigid"`, `"Rigid–Open"`). */
  val label: String get() = "${left.label}–${right.label}"

  /** Kinetic-energy control-volume weight at `x = 0`: `0.0` if rigid, `0.5` if open. */
  val leftKineticWeight: Double
    get() = if (left == AcousticEndCondition.OPEN_PRESSURE_RELEASE) 0.5 else 0.0

  /** Kinetic-energy control-volume weight at `x = L`: `0.0` if rigid, `0.5` if open. */
  val rightKineticWeight: Double
    get() = if (right == AcousticEndCondition.OPEN_PRESSURE_RELEASE) 0.5 else 0.0

  companion object {
    val RIGID_RIGID = AcousticBoundaryConditions(
      AcousticEndCondition.RIGID_CLOSED,
      AcousticEndCondition.RIGID_CLOSED,
    )
    val OPEN_OPEN = AcousticBoundaryConditions(
      AcousticEndCondition.OPEN_PRESSURE_RELEASE,
      AcousticEndCondition.OPEN_PRESSURE_RELEASE,
    )
    val RIGID_OPEN = AcousticBoundaryConditions(
      AcousticEndCondition.RIGID_CLOSED,
      AcousticEndCondition.OPEN_PRESSURE_RELEASE,
    )
    val OPEN_RIGID = AcousticBoundaryConditions(
      AcousticEndCondition.OPEN_PRESSURE_RELEASE,
      AcousticEndCondition.RIGID_CLOSED,
    )
  }
}

/**
 * Validated SI parameters for a uniform, lossless, linear acoustic propagation medium.
 *
 * Quantities:
 * - [densityKgPerM3] (`ρ₀`): equilibrium medium density (`kg/m³`).
 * - [soundSpeedMPerS] (`c`): speed of sound (`m/s`).
 * - [bulkModulusPa] (`K = ρ₀ c²`): isentropic bulk modulus (`Pa`).
 * - [characteristicImpedance] (`Z₀ = ρ₀ c`): specific acoustic impedance (`Pa·s/m`).
 *
 * Pressure in this engine always represents acoustic perturbation `p'(x, t)` (`Pa`), not
 * absolute atmospheric pressure. No hardcoded default speed of sound is assumed.
 */
data class AcousticMediumParameters(
  val densityKgPerM3: Double,
  val soundSpeedMPerS: Double,
) {
  init {
    require(densityKgPerM3.isFinite() && densityKgPerM3 > 0.0) {
      "densityKgPerM3 must be finite and > 0 kg/m^3, got $densityKgPerM3"
    }
    require(soundSpeedMPerS.isFinite() && soundSpeedMPerS > 0.0) {
      "soundSpeedMPerS must be finite and > 0 m/s, got $soundSpeedMPerS"
    }

    val z0 = densityKgPerM3 * soundSpeedMPerS
    require(z0.isFinite() && z0 > 0.0) {
      "derived characteristic impedance Z0 = rho0 * c must be finite and > 0 Pa*s/m, got $z0"
    }

    val k = z0 * soundSpeedMPerS
    require(k.isFinite() && k > 0.0) {
      "derived bulk modulus K = rho0 * c^2 must be finite and > 0 Pa, got $k"
    }

    val invRho = 1.0 / densityKgPerM3
    require(invRho.isFinite() && invRho > 0.0) {
      "derived reciprocal density 1 / rho0 must be finite and > 0 m^3/kg, got $invRho"
    }

    val invK = 1.0 / k
    require(invK.isFinite() && invK > 0.0) {
      "derived compressibility 1 / K must be finite and > 0 Pa^-1, got $invK"
    }
  }

  /** Characteristic specific acoustic impedance `Z₀ = ρ₀ · c` (`Pa·s/m`). */
  val characteristicImpedance: Double get() = densityKgPerM3 * soundSpeedMPerS

  /** Bulk modulus `K = ρ₀ · c²` (`Pa`). */
  val bulkModulusPa: Double get() = characteristicImpedance * soundSpeedMPerS
}

/**
 * Reference metadata for a discrete normal mode of a uniform 1D acoustic duct on a staggered grid.
 *
 * For [AcousticBoundaryConditions.RIGID_RIGID] mode `n = 0`, [angularFrequencyRadS] and
 * [frequencyHz] are `0.0`, [periodSeconds] is `null`, and [isStaticUniformMode] is `true`.
 */
data class AcousticModeDescriptor(
  val modeNumber: Int,
  val boundaryConditions: AcousticBoundaryConditions,
  val discreteWaveNumberRadPerCell: Double,
  val angularFrequencyRadS: Double,
  val frequencyHz: Double,
  val periodSeconds: Double?,
  val isStaticUniformMode: Boolean,
)

/**
 * Validated SI parameters for a uniform one-dimensional acoustic duct discretized on a staggered
 * spatial grid:
 * - [cellCount] (`N`) pressure-perturbation samples at cell centers `x_i = (i + ½) Δx`.
 * - [faceCount] (`N + 1`) longitudinal particle-velocity samples at faces `x_j = j Δx`.
 */
data class AcousticDuctParameters(
  val lengthMeters: Double,
  val crossSectionAreaM2: Double,
  val cellCount: Int,
  val medium: AcousticMediumParameters,
  val boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
) {
  init {
    require(lengthMeters.isFinite() && lengthMeters > 0.0) {
      "lengthMeters must be finite and > 0 m, got $lengthMeters"
    }
    require(crossSectionAreaM2.isFinite() && crossSectionAreaM2 > 0.0) {
      "crossSectionAreaM2 must be finite and > 0 m^2, got $crossSectionAreaM2"
    }
    require(cellCount in MIN_ACOUSTIC_CELLS..MAX_ACOUSTIC_CELLS) {
      "cellCount must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS, got $cellCount"
    }

    val spacing = lengthMeters / cellCount
    require(spacing.isFinite() && spacing > 0.0) {
      "derived spatial spacing dx must be finite and > 0 m, got $spacing"
    }

    val invSpacing = 1.0 / spacing
    require(invSpacing.isFinite() && invSpacing > 0.0) {
      "derived inverse spacing 1 / dx must be finite and > 0 m^-1, got $invSpacing"
    }

    val cellVol = crossSectionAreaM2 * spacing
    require(cellVol.isFinite() && cellVol > 0.0) {
      "derived cell volume A * dx must be finite and > 0 m^3, got $cellVol"
    }

    val stableDt = (MAX_ACOUSTIC_COURANT_NUMBER * spacing) / medium.soundSpeedMPerS
    require(stableDt.isFinite() && stableDt > 0.0) {
      "derived max stable substep dt must be finite and > 0 s, got $stableDt"
    }

    val pressureRateFactor = medium.bulkModulusPa / spacing
    require(pressureRateFactor.isFinite() && pressureRateFactor > 0.0) {
      "derived factor K / dx must be finite and > 0 Pa/m, got $pressureRateFactor"
    }

    val velocityRateFactor = 1.0 / (medium.densityKgPerM3 * spacing)
    require(velocityRateFactor.isFinite() && velocityRateFactor > 0.0) {
      "derived factor 1 / (rho0 * dx) must be finite and > 0 m^2/kg, got $velocityRateFactor"
    }

    val potentialEnergyCoeff = cellVol / (2.0 * medium.bulkModulusPa)
    require(potentialEnergyCoeff.isFinite() && potentialEnergyCoeff > 0.0) {
      "derived potential energy coefficient A * dx / (2K) must be finite and > 0, got $potentialEnergyCoeff"
    }

    val kineticEnergyCoeff = 0.5 * medium.densityKgPerM3 * cellVol
    require(kineticEnergyCoeff.isFinite() && kineticEnergyCoeff > 0.0) {
      "derived kinetic energy coefficient 0.5 * rho0 * A * dx must be finite and > 0, got $kineticEnergyCoeff"
    }
  }

  /** Number of particle-velocity faces `N + 1`. */
  val faceCount: Int get() = cellCount + 1

  /** Uniform spatial cell width `Δx = L / N` (`m`). */
  val dx: Double get() = lengthMeters / cellCount

  /** Single cell volume `V_cell = A · Δx` (`m³`). */
  val cellVolumeM3: Double get() = crossSectionAreaM2 * dx

  /** Total internal duct volume `V = A · L` (`m³`). */
  val totalVolumeM3: Double get() = crossSectionAreaM2 * lengthMeters

  /** Speed of sound `c` (`m/s`). */
  val soundSpeedMPerS: Double get() = medium.soundSpeedMPerS

  /** Equilibrium density `ρ₀` (`kg/m³`). */
  val densityKgPerM3: Double get() = medium.densityKgPerM3

  /** Bulk modulus `K = ρ₀ c²` (`Pa`). */
  val bulkModulusPa: Double get() = medium.bulkModulusPa

  /** Characteristic specific acoustic impedance `Z₀ = ρ₀ c` (`Pa·s/m`). */
  val characteristicImpedance: Double get() = medium.characteristicImpedance

  /** Maximum internal substep duration satisfying `c · Δt / Δx ≤ 0.9` (`s`). */
  val maxStableSubstepDt: Double get() = (MAX_ACOUSTIC_COURANT_NUMBER * dx) / medium.soundSpeedMPerS

  /** Cell-center coordinate `x_i = (i + ½) Δx` (`m`) for pressure cell [cellIndex]. */
  fun cellCenterPositionAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    return (cellIndex + 0.5) * dx
  }

  /** Face coordinate `x_j = j Δx` (`m`) for particle-velocity face [faceIndex]. */
  fun facePositionAt(faceIndex: Int): Double {
    require(faceIndex in 0..cellCount) {
      "faceIndex $faceIndex out of bounds for faceCount $faceCount"
    }
    return faceIndex * dx
  }

  /**
   * Valid discrete normal-mode index range for the active [boundaryConditions]:
   * - Rigid–Rigid: `0 .. N − 1` (`n = 0` is the static uniform-pressure mode)
   * - Open–Open: `1 .. N`
   * - Rigid–Open / Open–Rigid: `1 .. N`
   */
  fun validModeRange(): IntRange =
    if (boundaryConditions == AcousticBoundaryConditions.RIGID_RIGID) {
      0 until cellCount
    } else {
      1..cellCount
    }

  /**
   * Dimensionless discrete spatial wavenumber `q_n` (`rad/cell`) for normal mode [modeNumber]
   * under [boundaryConditions]:
   * - Rigid–Rigid / Open–Open: `q_n = nπ / N`
   * - Rigid–Open / Open–Rigid: `q_n = (n − ½)π / N`
   */
  fun discreteModeWaveNumber(modeNumber: Int): Double {
    val range = validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${boundaryConditions.label}, got $modeNumber"
    }
    val n = cellCount.toDouble()
    return if (boundaryConditions.left == boundaryConditions.right) {
      (modeNumber * PI) / n
    } else {
      ((modeNumber - 0.5) * PI) / n
    }
  }

  /**
   * Pressure spatial eigenfunction at cell center [cellIndex] for mode [modeNumber]:
   * - Left rigid: `cos(q_n (i + ½))`
   * - Left open: `sin(q_n (i + ½))`
   */
  fun discreteModePressureFactor(modeNumber: Int, cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    val qn = discreteModeWaveNumber(modeNumber)
    return if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) {
      cos(qn * (cellIndex + 0.5))
    } else {
      sin(qn * (cellIndex + 0.5))
    }
  }

  /**
   * Particle-velocity spatial eigenfunction at face [faceIndex] for mode [modeNumber]:
   * - Left rigid: `sin(q_n j)` (strictly `0.0` at rigid endpoints)
   * - Left open: `cos(q_n j)` (strictly `0.0` at rigid endpoints)
   */
  fun discreteModeVelocityFactor(modeNumber: Int, faceIndex: Int): Double {
    require(faceIndex in 0..cellCount) {
      "faceIndex $faceIndex out of bounds for faceCount $faceCount"
    }
    if (faceIndex == 0 && boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) return 0.0
    if (faceIndex == cellCount && boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) return 0.0
    val qn = discreteModeWaveNumber(modeNumber)
    if (boundaryConditions == AcousticBoundaryConditions.RIGID_RIGID && modeNumber == 0) return 0.0
    return if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) {
      sin(qn * faceIndex)
    } else {
      cos(qn * faceIndex)
    }
  }

  /**
   * Exact discrete angular frequency `ω_n = (2c / Δx) sin(q_n / 2)` (`rad/s`) of the staggered-grid
   * acoustic operator. Returns `0.0` explicitly for Rigid–Rigid `n = 0`.
   */
  fun discreteModeAngularFrequency(modeNumber: Int): Double {
    val range = validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${boundaryConditions.label}, got $modeNumber"
    }
    if (boundaryConditions == AcousticBoundaryConditions.RIGID_RIGID && modeNumber == 0) {
      return 0.0
    }
    val qn = discreteModeWaveNumber(modeNumber)
    val omega = (2.0 * medium.soundSpeedMPerS / dx) * sin(qn * 0.5)
    require(omega.isFinite() && omega > 0.0) {
      "derived discrete mode angular frequency must be finite and > 0, got $omega"
    }
    return omega
  }

  /** Returns structured frequency and period metadata for discrete normal mode [modeNumber]. */
  fun describeMode(modeNumber: Int): AcousticModeDescriptor {
    val qn = discreteModeWaveNumber(modeNumber)
    val isStatic = boundaryConditions == AcousticBoundaryConditions.RIGID_RIGID && modeNumber == 0
    val omega = if (isStatic) 0.0 else discreteModeAngularFrequency(modeNumber)
    val freqHz = if (isStatic) 0.0 else omega / (2.0 * PI)
    val period = if (isStatic) null else (2.0 * PI) / omega
    return AcousticModeDescriptor(
      modeNumber = modeNumber,
      boundaryConditions = boundaryConditions,
      discreteWaveNumberRadPerCell = qn,
      angularFrequencyRadS = omega,
      frequencyHz = freqHz,
      periodSeconds = period,
      isStaticUniformMode = isStatic,
    )
  }

  /** Returns all discrete normal mode descriptors in deterministic ascending mode order. */
  fun allModes(): List<AcousticModeDescriptor> = validModeRange().map(::describeMode)
}

/**
 * Structured discrete acoustic energy breakdown in joules (`J`).
 *
 * - [potentialEnergy]: compressional potential energy `E_P = A Δx Σ p_i² / (2K)`
 * - [kineticEnergy]: particle kinetic energy `E_K = A Δx (ρ₀ / 2) Σ w_j u_j²`
 *   with `w_j = 0` (rigid end), `0.5` (open end), `1.0` (interior face)
 * - [totalEnergy]: `E = E_K + E_P`
 */
data class AcousticEnergy(
  val kineticEnergy: Double,
  val potentialEnergy: Double,
  val totalEnergy: Double,
) {
  /** Returns `true` when kinetic, potential, and total energies are all finite. */
  fun isFinite(): Boolean =
    kineticEnergy.isFinite() && potentialEnergy.isFinite() && totalEnergy.isFinite()
}

/**
 * Validated, defensively copied initial acoustic state on the staggered spatial grid:
 * - [pressure]: `N` pressure perturbation samples `p'_i(0)` (`Pa`) at cell centers.
 * - [velocity]: `N + 1` longitudinal particle-velocity samples `u_j(0)` (`m/s`) at faces.
 *
 * Rigid endpoints strictly require `u = 0.0`.
 */
class AcousticInitialState(
  pressure: DoubleArray,
  velocity: DoubleArray,
  val boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
) {
  private val pressureData: DoubleArray
  private val velocityData: DoubleArray

  init {
    require(pressure.size in MIN_ACOUSTIC_CELLS..MAX_ACOUSTIC_CELLS) {
      "pressure length must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS, got ${pressure.size}"
    }
    require(velocity.size == pressure.size + 1) {
      "velocity length (${velocity.size}) must equal pressure length + 1 (${pressure.size + 1})"
    }

    val n = pressure.size
    val pCopy = pressure.copyOf()
    val uCopy = velocity.copyOf()

    for (i in 0 until n) {
      require(pCopy[i].isFinite()) {
        "initial pressure at cell $i must be finite (Pa), got ${pCopy[i]}"
      }
    }
    for (j in 0..n) {
      require(uCopy[j].isFinite()) {
        "initial particle velocity at face $j must be finite (m/s), got ${uCopy[j]}"
      }
    }

    if (boundaryConditions.left == AcousticEndCondition.RIGID_CLOSED) {
      require(uCopy[0] == 0.0) {
        "rigid left endpoint requires zero initial particle velocity (got u[0]=${uCopy[0]})"
      }
    }
    if (boundaryConditions.right == AcousticEndCondition.RIGID_CLOSED) {
      require(uCopy[n] == 0.0) {
        "rigid right endpoint requires zero initial particle velocity (got u[$n]=${uCopy[n]})"
      }
    }

    pressureData = pCopy
    velocityData = uCopy
  }

  /** Number of pressure cells `N`. */
  val cellCount: Int get() = pressureData.size

  /** Number of particle-velocity faces `N + 1`. */
  val faceCount: Int get() = velocityData.size

  /** Initial acoustic pressure perturbation `p'_i(0)` (`Pa`) at cell center [cellIndex]. */
  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until pressureData.size) {
      "cellIndex $cellIndex out of bounds for cellCount ${pressureData.size}"
    }
    return pressureData[cellIndex]
  }

  /** Initial longitudinal particle velocity `u_j(0)` (`m/s`) at face [faceIndex]. */
  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until velocityData.size) {
      "faceIndex $faceIndex out of bounds for faceCount ${velocityData.size}"
    }
    return velocityData[faceIndex]
  }

  /** Returns a defensive copy of the initial pressure field (`Pa`). */
  fun pressureCopy(): DoubleArray = pressureData.copyOf()

  /** Returns a defensive copy of the initial particle-velocity field (`m/s`). */
  fun velocityCopy(): DoubleArray = velocityData.copyOf()

  /** Copies initial pressure values (`Pa`) into caller-provided [target] (length `N`). */
  fun copyPressureInto(target: DoubleArray) {
    require(target.size == pressureData.size) {
      "target length (${target.size}) must equal cellCount (${pressureData.size})"
    }
    pressureData.copyInto(target)
  }

  /** Copies initial particle velocities (`m/s`) into caller-provided [target] (length `N + 1`). */
  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == velocityData.size) {
      "target length (${target.size}) must equal faceCount (${velocityData.size})"
    }
    velocityData.copyInto(target)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is AcousticInitialState) return false
    return boundaryConditions == other.boundaryConditions &&
      pressureData.contentEquals(other.pressureData) &&
      velocityData.contentEquals(other.velocityData)
  }

  override fun hashCode(): Int {
    var result = pressureData.contentHashCode()
    result = 31 * result + velocityData.contentHashCode()
    result = 31 * result + boundaryConditions.hashCode()
    return result
  }

  override fun toString(): String =
    "AcousticInitialState(N=$cellCount, faces=$faceCount, bc=${boundaryConditions.label})"

  companion object {
    /** Equilibrium state: zero pressure perturbation and zero particle velocity everywhere. */
    fun equilibrium(
      cellCount: Int,
      boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
    ): AcousticInitialState {
      require(cellCount in MIN_ACOUSTIC_CELLS..MAX_ACOUSTIC_CELLS) {
        "cellCount must be in $MIN_ACOUSTIC_CELLS..$MAX_ACOUSTIC_CELLS, got $cellCount"
      }
      return AcousticInitialState(
        pressure = DoubleArray(cellCount),
        velocity = DoubleArray(cellCount + 1),
        boundaryConditions = boundaryConditions,
      )
    }

    /** Equilibrium factory derived directly from [parameters]. */
    fun equilibrium(parameters: AcousticDuctParameters): AcousticInitialState =
      equilibrium(parameters.cellCount, parameters.boundaryConditions)

    /**
     * Localized Gaussian acoustic pressure pulse traveling in [direction]:
     * - `p'(x_i, 0) = A_p exp(-(x_i - x_0)² / (2σ²))` at cell centers `x_i = (i + ½) Δx`.
     * - `u(x_j, 0) = ± p'(x_j, 0) / Z₀` at velocity faces `x_j = j Δx` (`+` for RIGHT, `−` for LEFT).
     * - Rigid endpoints enforce `u = 0.0` strictly.
     * - Open endpoints retain the pressure-release ghost boundary treatment (`p = 0` at the open face).
     *
     * Requires `widthMeters >= parameters.dx` so the pulse is spatially resolved on the grid.
     */
    fun gaussianPressurePulse(
      parameters: AcousticDuctParameters,
      amplitudePa: Double,
      centerMeters: Double,
      widthMeters: Double,
      direction: AcousticPropagationDirection,
    ): AcousticInitialState {
      require(amplitudePa.isFinite()) {
        "amplitudePa must be finite (Pa), got $amplitudePa"
      }
      require(centerMeters.isFinite() && centerMeters > 0.0 && centerMeters < parameters.lengthMeters) {
        "centerMeters must lie strictly inside (0, ${parameters.lengthMeters}), got $centerMeters"
      }
      require(widthMeters.isFinite() && widthMeters > 0.0) {
        "widthMeters must be finite and > 0 m, got $widthMeters"
      }
      require(widthMeters >= parameters.dx) {
        "widthMeters ($widthMeters m) must be >= dx (${parameters.dx} m) for spatial resolution"
      }

      val n = parameters.cellCount
      val dx = parameters.dx
      val z0 = parameters.characteristicImpedance
      val bc = parameters.boundaryConditions
      val p = DoubleArray(n)
      val u = DoubleArray(n + 1)

      val invTwoWidthSq = 1.0 / (2.0 * widthMeters * widthMeters)
      require(invTwoWidthSq.isFinite() && invTwoWidthSq > 0.0) {
        "derived Gaussian exponent scale 1 / (2 * width^2) overflowed or underflowed"
      }
      val velocityAmp = (direction.sign * amplitudePa) / z0
      require(velocityAmp.isFinite()) {
        "derived pulse particle-velocity amplitude A_p / Z0 is not finite: $velocityAmp"
      }

      for (i in 0 until n) {
        val x = (i + 0.5) * dx
        val d = x - centerMeters
        val value = amplitudePa * exp(-(d * d) * invTwoWidthSq)
        require(value.isFinite()) { "initial pressure overflowed at cell $i" }
        p[i] = value
      }

      for (j in 0..n) {
        if ((j == 0 && bc.left == AcousticEndCondition.RIGID_CLOSED) ||
          (j == n && bc.right == AcousticEndCondition.RIGID_CLOSED)
        ) {
          u[j] = 0.0
        } else {
          val x = j * dx
          val d = x - centerMeters
          val value = velocityAmp * exp(-(d * d) * invTwoWidthSq)
          require(value.isFinite()) { "initial velocity overflowed at face $j" }
          u[j] = value
        }
      }

      return AcousticInitialState(pressure = p, velocity = u, boundaryConditions = bc)
    }

    /**
     * Pure discrete acoustic pressure normal mode with zero initial particle velocity, derived
     * directly from the staggered-grid finite-difference operator under
     * [AcousticDuctParameters.boundaryConditions].
     */
    fun pressureNormalMode(
      parameters: AcousticDuctParameters,
      modeNumber: Int,
      amplitudePa: Double,
    ): AcousticInitialState {
      val range = parameters.validModeRange()
      require(modeNumber in range) {
        "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
      }
      require(amplitudePa.isFinite()) {
        "amplitudePa must be finite (Pa), got $amplitudePa"
      }
      val n = parameters.cellCount
      val p = DoubleArray(n)
      val u = DoubleArray(n + 1)
      for (i in 0 until n) {
        val valP = amplitudePa * parameters.discreteModePressureFactor(modeNumber, i)
        require(valP.isFinite()) { "initial mode pressure overflowed at cell $i" }
        p[i] = if (valP == 0.0) 0.0 else valP
      }
      return AcousticInitialState(
        pressure = p,
        velocity = u,
        boundaryConditions = parameters.boundaryConditions,
      )
    }
  }
}

/**
 * Immutable, defensively copied snapshot of [AcousticWaveEngine] state at a single simulation
 * instant in SI units. Internal engine arrays are never exposed.
 */
class AcousticSnapshot internal constructor(
  val timeSeconds: Double,
  val stepCount: Long,
  val cellCount: Int,
  val faceCount: Int,
  val dx: Double,
  val bulkModulusPa: Double,
  val characteristicImpedance: Double,
  val soundSpeedMPerS: Double,
  val lastCourantNumber: Double,
  val lastSubsteps: Int,
  val energy: AcousticEnergy,
  val initialTotalEnergy: Double,
  val energyDrift: Double,
  val relativeEnergyDrift: Double,
  val maxAbsPressurePa: Double,
  val maxAbsVelocityMPerS: Double,
  pressure: DoubleArray,
  velocity: DoubleArray,
  energyDensity: DoubleArray,
  intensity: DoubleArray,
  val boundaryConditions: AcousticBoundaryConditions,
) {
  private val pressureData: DoubleArray = pressure.copyOf()
  private val velocityData: DoubleArray = velocity.copyOf()
  private val energyDensityData: DoubleArray = energyDensity.copyOf()
  private val intensityData: DoubleArray = intensity.copyOf()

  /** Acoustic pressure perturbation `p'_i` (`Pa`) at cell center [cellIndex]. */
  fun pressureAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    return pressureData[cellIndex]
  }

  /** Longitudinal particle velocity `u_j` (`m/s`) at face [faceIndex]. */
  fun velocityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) {
      "faceIndex $faceIndex out of bounds for faceCount $faceCount"
    }
    return velocityData[faceIndex]
  }

  /** Cell acoustic energy density `e_i` (`J/m³`) at cell [cellIndex]. */
  fun energyDensityAt(cellIndex: Int): Double {
    require(cellIndex in 0 until cellCount) {
      "cellIndex $cellIndex out of bounds for cellCount $cellCount"
    }
    return energyDensityData[cellIndex]
  }

  /** Instantaneous acoustic intensity `I_j` (`W/m²`) at face [faceIndex]. */
  fun intensityAt(faceIndex: Int): Double {
    require(faceIndex in 0 until faceCount) {
      "faceIndex $faceIndex out of bounds for faceCount $faceCount"
    }
    return intensityData[faceIndex]
  }

  fun pressureCopy(): DoubleArray = pressureData.copyOf()
  fun velocityCopy(): DoubleArray = velocityData.copyOf()
  fun energyDensityCopy(): DoubleArray = energyDensityData.copyOf()
  fun intensityCopy(): DoubleArray = intensityData.copyOf()

  fun copyPressureInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    pressureData.copyInto(target)
  }

  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    velocityData.copyInto(target)
  }

  fun copyEnergyDensityInto(target: DoubleArray) {
    require(target.size == cellCount) { "target length (${target.size}) must equal cellCount ($cellCount)" }
    energyDensityData.copyInto(target)
  }

  fun copyIntensityInto(target: DoubleArray) {
    require(target.size == faceCount) { "target length (${target.size}) must equal faceCount ($faceCount)" }
    intensityData.copyInto(target)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is AcousticSnapshot) return false
    return timeSeconds == other.timeSeconds &&
      stepCount == other.stepCount &&
      cellCount == other.cellCount &&
      faceCount == other.faceCount &&
      dx == other.dx &&
      bulkModulusPa == other.bulkModulusPa &&
      characteristicImpedance == other.characteristicImpedance &&
      soundSpeedMPerS == other.soundSpeedMPerS &&
      lastCourantNumber == other.lastCourantNumber &&
      lastSubsteps == other.lastSubsteps &&
      energy == other.energy &&
      initialTotalEnergy == other.initialTotalEnergy &&
      energyDrift == other.energyDrift &&
      relativeEnergyDrift == other.relativeEnergyDrift &&
      maxAbsPressurePa == other.maxAbsPressurePa &&
      maxAbsVelocityMPerS == other.maxAbsVelocityMPerS &&
      boundaryConditions == other.boundaryConditions &&
      pressureData.contentEquals(other.pressureData) &&
      velocityData.contentEquals(other.velocityData) &&
      energyDensityData.contentEquals(other.energyDensityData) &&
      intensityData.contentEquals(other.intensityData)
  }

  override fun hashCode(): Int {
    var result = timeSeconds.hashCode()
    result = 31 * result + stepCount.hashCode()
    result = 31 * result + cellCount
    result = 31 * result + faceCount
    result = 31 * result + dx.hashCode()
    result = 31 * result + bulkModulusPa.hashCode()
    result = 31 * result + characteristicImpedance.hashCode()
    result = 31 * result + soundSpeedMPerS.hashCode()
    result = 31 * result + lastCourantNumber.hashCode()
    result = 31 * result + lastSubsteps
    result = 31 * result + energy.hashCode()
    result = 31 * result + initialTotalEnergy.hashCode()
    result = 31 * result + energyDrift.hashCode()
    result = 31 * result + relativeEnergyDrift.hashCode()
    result = 31 * result + maxAbsPressurePa.hashCode()
    result = 31 * result + maxAbsVelocityMPerS.hashCode()
    result = 31 * result + boundaryConditions.hashCode()
    result = 31 * result + pressureData.contentHashCode()
    result = 31 * result + velocityData.contentHashCode()
    result = 31 * result + energyDensityData.contentHashCode()
    result = 31 * result + intensityData.contentHashCode()
    return result
  }

  override fun toString(): String =
    "AcousticSnapshot(t=$timeSeconds, steps=$stepCount, N=$cellCount, bc=${boundaryConditions.label}, E=${energy.totalEnergy}, C=$lastCourantNumber, substeps=$lastSubsteps)"
}

/**
 * Computes discrete acoustic kinetic, compressional potential, and total energy (`J`):
 * `E = A Δx [ Σ p_i² / (2K) + (ρ₀ / 2) Σ w_j u_j² ]`
 * with `w = 0` at rigid ends, `0.5` at open ends, and `1.0` at interior faces.
 */
internal fun computeAcousticEnergy(
  areaM2: Double,
  dx: Double,
  densityKgPerM3: Double,
  bulkModulusPa: Double,
  pressure: DoubleArray,
  velocity: DoubleArray,
  boundaryConditions: AcousticBoundaryConditions,
): AcousticEnergy {
  val n = pressure.size
  val cellVol = areaM2 * dx
  val peFactor = cellVol / (2.0 * bulkModulusPa)
  val keFactor = 0.5 * densityKgPerM3 * cellVol

  var pSqSum = 0.0
  for (i in 0 until n) {
    val pi = pressure[i]
    val term = pi * pi
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    pSqSum += term
    if (!pSqSum.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }

  var uSqSum = 0.0
  val wLeft = boundaryConditions.leftKineticWeight
  if (wLeft > 0.0) {
    val u0 = velocity[0]
    val term = wLeft * u0 * u0
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    uSqSum += term
  }
  for (j in 1 until n) {
    val uj = velocity[j]
    val term = uj * uj
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    uSqSum += term
    if (!uSqSum.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }
  val wRight = boundaryConditions.rightKineticWeight
  if (wRight > 0.0) {
    val uN = velocity[n]
    val term = wRight * uN * uN
    if (!term.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
    uSqSum += term
    if (!uSqSum.isFinite()) {
      return AcousticEnergy(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
  }

  val ke = keFactor * uSqSum
  val pe = peFactor * pSqSum
  val total = ke + pe
  return AcousticEnergy(
    kineticEnergy = ke,
    potentialEnergy = pe,
    totalEnergy = total,
  )
}
