package com.example.physics.electromagnetism

import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.EmFdtdBoundaryCondition
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.SparseFailure
import com.example.physics.math.Complex
import com.example.physics.math.Vec3

/**
 * Typed failure taxonomy for the EF-11 electromagnetism engines:
 * [ElectrostaticsFieldEngine], [MagnetostaticsAndInductionEngine], and
 * [MaxwellFdtdAndWaveguideEngine].
 */
sealed interface EmFailure {
  data class InvalidInput(val detail: String) : EmFailure
  data class Singularity(val detail: String) : EmFailure
  data class NonConvergent(val detail: String) : EmFailure
  data class StabilityViolation(val detail: String) : EmFailure
  data class SparseSolverError(val cause: SparseFailure) : EmFailure
  data class UnsupportedMode(val detail: String) : EmFailure
}

/** Explicit typed outcome for all fallible EF-11 operations. */
sealed interface EmResult<out T> {
  data class Ok<T>(val value: T) : EmResult<T>
  data class Err(val failure: EmFailure) : EmResult<Nothing>
}

// ---------------------------------------------------------------------------
// Shared electrostatic types (Branch E: E1–E77)
// ---------------------------------------------------------------------------

/** Point charge `q` (C) located at 3D position [positionM] (m). */
data class PointCharge3D(
  val chargeC: Double,
  val positionM: Vec3,
)

/** Charge quantization check result (`q = n e`). */
data class ChargeQuantizationResult(
  val chargeC: Double,
  val elementaryCountExact: Double,
  val nearestIntegerCount: Long,
  val residualC: Double,
  val isQuantized: Boolean,
)

/** Electric dipole moment `p` (C·m) with optional position for interaction queries. */
data class ElectricDipole3D(
  val momentCm: Vec3,
  val positionM: Vec3 = Vec3.ZERO,
)

/** Force, torque, and potential energy of an electric dipole in a field `(E, ∇E)`. */
data class DipoleInteractionResult(
  val torqueNm: Vec3,
  val potentialEnergyJ: Double,
  val forceN: Vec3? = null,
)

/** Electrostatic boundary-condition check at a planar dielectric interface (`n̂` from 1 → 2). */
data class ElectrostaticBoundaryResult(
  val e1NormalVPerM: Double,
  val e2NormalVPerM: Double,
  val e1TangentialVPerM: Vec3,
  val e2TangentialVPerM: Vec3,
  val d1NormalCPerM2: Double,
  val d2NormalCPerM2: Double,
  val tangentialResidualVPerM: Double,
  val normalDisplacementResidualCPerM2: Double,
  val polarizationSurfaceChargeCPerM2: Double,
  val satisfied: Boolean,
)

/** Solution for a grounded conducting plane or sphere method-of-images problem. */
data class ImageChargeResult(
  val imageChargeC: Double,
  val imagePositionM: Vec3,
  val forceOnRealChargeN: Vec3,
  val inducedSurfaceChargeTotalC: Double,
)

/** Linear dielectric response in an applied electric field `E`. */
data class DielectricResponseResult(
  val electricFieldVPerM: Vec3,
  val relativePermittivity: Double,
  val susceptibility: Double,
  val permittivityFPerM: Double,
  val polarizationCPerM2: Vec3,
  val displacementCPerM2: Vec3,
  val energyDensityJPerM3: Double,
  val breakdownExceeded: Boolean?,
)

/** Capacitor electrical state, stored energy, energy density, and electrostatic pressure. */
data class CapacitorResult(
  val capacitanceF: Double,
  val chargeC: Double? = null,
  val voltageV: Double? = null,
  val energyJ: Double? = null,
  val electricFieldVPerM: Double? = null,
  val energyDensityJPerM3: Double? = null,
  val electrostaticPressurePa: Double? = null,
  val breakdownExceeded: Boolean? = null,
)

/** Multipole expansion summary up to quadrupole order (`l = 0, 1, 2`). */
data class MultipoleExpansionResult(
  val totalChargeC: Double,
  val dipoleMomentCm: Vec3,
  val quadrupoleTensorCm2: Array<DoubleArray>,
  val monopolePotentialV: Double,
  val dipolePotentialV: Double,
  val quadrupolePotentialV: Double,
  val totalPotentialV: Double,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MultipoleExpansionResult) return false
    return totalChargeC == other.totalChargeC &&
      dipoleMomentCm == other.dipoleMomentCm &&
      quadrupoleTensorCm2.contentDeepEquals(other.quadrupoleTensorCm2) &&
      monopolePotentialV == other.monopolePotentialV &&
      dipolePotentialV == other.dipolePotentialV &&
      quadrupolePotentialV == other.quadrupolePotentialV &&
      totalPotentialV == other.totalPotentialV
  }

  override fun hashCode(): Int {
    var result = totalChargeC.hashCode()
    result = 31 * result + dipoleMomentCm.hashCode()
    result = 31 * result + quadrupoleTensorCm2.contentDeepHashCode()
    result = 31 * result + monopolePotentialV.hashCode()
    result = 31 * result + dipolePotentialV.hashCode()
    result = 31 * result + quadrupolePotentialV.hashCode()
    result = 31 * result + totalPotentialV.hashCode()
    return result
  }
}

/** 2D electrostatic BVP solution wrapping EF-5 [com.example.physics.foundations.Poisson2DSolver]. */
class ElectrostaticBvp2DSolution internal constructor(
  val grid: Grid2D,
  val boundaries: BoundarySpec2D,
  val relativePermittivity: Double,
  private val potentialData: DoubleArray,
  private val exData: DoubleArray,
  private val eyData: DoubleArray,
  val maxDiscreteResidual: Double,
  val iterations: Int,
  val electrostaticEnergyPerMeterJPerM: Double,
) {
  fun potentialAt(ix: Int, iy: Int): Double = potentialData[grid.index(ix, iy)]
  fun exAt(ix: Int, iy: Int): Double = exData[grid.index(ix, iy)]
  fun eyAt(ix: Int, iy: Int): Double = eyData[grid.index(ix, iy)]
  fun fieldAt(ix: Int, iy: Int): Vec3 = Vec3(exAt(ix, iy), eyAt(ix, iy), 0.0)
  fun copyPotential(): DoubleArray = potentialData.copyOf()
  fun copyEx(): DoubleArray = exData.copyOf()
  fun copyEy(): DoubleArray = eyData.copyOf()
}

// ---------------------------------------------------------------------------
// Shared magnetostatics & induction types (Branch EM: EM1–EM64)
// ---------------------------------------------------------------------------

/** Straight current-carrying segment from [startM] to [endM] carrying [currentA] (A). */
data class CurrentSegment3D(
  val startM: Vec3,
  val endM: Vec3,
  val currentA: Double,
)

/** Charged-particle motion parameters in a uniform magnetic field. */
data class CyclotronMotionResult(
  val cyclotronFrequencyRadPerS: Double,
  val frequencyHz: Double,
  val periodS: Double,
  val larmorRadiusM: Double,
  val vParallelMps: Double,
  val vPerpMps: Double,
  val pitchM: Double,
  val driftVelocityMps: Vec3? = null,
)

/** Linear magnetic material classification (`χ_m` dimensionless). */
enum class MagneticMaterialClass {
  DIAMAGNETIC,
  PARAMAGNETIC,
  FERROMAGNETIC,
}

/** Linear magnetic material response in an applied magnetizing field `H` (A/m). */
data class MagneticMaterialResponse(
  val hFieldAPerM: Vec3,
  val magnetizationAPerM: Vec3,
  val bFieldT: Vec3,
  val relativePermeability: Double,
  val susceptibility: Double,
  val materialClass: MagneticMaterialClass,
  val energyDensityJPerM3: Double,
)

/** Magnetic boundary-condition check at a planar interface (`n̂` from 1 → 2). */
data class MagneticBoundaryResult(
  val b1NormalT: Double,
  val b2NormalT: Double,
  val h1TangentialAPerM: Vec3,
  val h2TangentialAPerM: Vec3,
  val normalBResidualT: Double,
  val tangentialHResidualAPerM: Double,
  val satisfied: Boolean,
)

/** Torque and potential energy of a magnetic dipole `m` (A·m²) in `B` (T). */
data class MagneticDipoleResult(
  val momentAM2: Vec3,
  val torqueNm: Vec3,
  val potentialEnergyJ: Double,
)

/** Faraday/Lenz induced EMF summary. */
data class InducedEmfResult(
  val turns: Int,
  val dFluxDtWbPerS: Double,
  val emfV: Double,
)

/** Eddy-current braking estimate for a conducting sheet moving through a localized field `B`. */
data class EddyCurrentBrakeResult(
  val inducedPowerW: Double,
  val brakingForceN: Double,
  val dampingCoefficientNPerMps: Double,
)

/** Coupled inductor / mutual inductance summary. */
data class MutualInductanceResult(
  val mutualInductanceH: Double,
  val couplingCoefficient: Double,
  val magneticEnergyJ: Double? = null,
)

/** Electromagnet / magnetic actuator force across an air gap. */
data class MagneticActuatorResult(
  val fieldInGapT: Double,
  val magneticPressurePa: Double,
  val attractiveForceN: Double,
  val gapEnergyJ: Double,
)

// ---------------------------------------------------------------------------
// Shared Maxwell, waveguide, antenna & FDTD types (Branch EM: EM65–EM105)
// ---------------------------------------------------------------------------

/** Electromagnetic spectrum band classification. */
enum class EmSpectrumBand(val label: String) {
  RADIO("Radio"),
  MICROWAVE("Microwave"),
  INFRARED("Infrared"),
  VISIBLE("Visible"),
  ULTRAVIOLET("Ultraviolet"),
  X_RAY("X-Ray"),
  GAMMA("Gamma"),
}

/** Harmonic plane-wave propagation summary in a lossless or lossy linear medium. */
data class LossyPlaneWaveResult(
  val frequencyHz: Double,
  val omegaRadPerS: Double,
  val attenuationAlphaNpPerM: Double,
  val phaseBetaRadPerM: Double,
  val propagationGamma: Complex,
  val intrinsicImpedanceOhm: Complex,
  val phaseSpeedMps: Double,
  val wavelengthM: Double,
  val skinDepthM: Double,
  val lossTangent: Double,
  val surfaceResistanceOhmPerSq: Double,
  val isGoodConductor: Boolean,
  val isLowLossDielectric: Boolean,
  val band: EmSpectrumBand,
)

/** Normal-incidence reflection & transmission across a planar interface (medium 1 → 2). */
data class NormalIncidenceFresnelResult(
  val reflectionCoeff: Complex,
  val transmissionCoeff: Complex,
  val powerReflectance: Double,
  val powerTransmittance: Double,
  val conservationResidual: Double,
  val vswr: Double,
)

/** Waveguide polarization family (`TE` or `TM`). */
enum class WaveguideModeType {
  TE,
  TM,
}

/** Guided mode dispersion summary for rectangular or circular metallic waveguides. */
data class WaveguideModeResult(
  val modeType: WaveguideModeType,
  val m: Int,
  val n: Int,
  val frequencyHz: Double,
  val cutoffFrequencyHz: Double,
  val cutoffWavenumberRadPerM: Double,
  val isPropagating: Boolean,
  val propagationConstantBetaRadPerM: Double,
  val attenuationAlphaNpPerM: Double,
  val guideWavelengthM: Double?,
  val phaseVelocityMps: Double?,
  val groupVelocityMps: Double?,
  val waveImpedanceOhm: Complex,
  val besselZeroUsed: Double? = null,
)

/** Rectangular PEC resonant cavity eigenmode (`TE_mnp` / `TM_mnp`). */
data class CavityModeResult(
  val m: Int,
  val n: Int,
  val p: Int,
  val resonantFrequencyHz: Double,
  val wavenumberRadPerM: Double,
  val unloadedQ: Double? = null,
)

/** Antenna radiation summary for Hertzian short dipole or half-wave dipole. */
data class DipoleAntennaResult(
  val wavelengthM: Double,
  val radiationResistanceOhm: Double,
  val directivityLinear: Double,
  val directivityDbi: Double,
  val radiatedPowerW: Double,
  val peakFarFieldPowerDensityWPerM2: Double,
  val fraunhoferDistanceM: Double,
)

/** Explicit configuration for the 2D `TM_z` PEC FDTD adapter wrapping EF-5 `MaxwellFdtd2DSolver`. */
data class Fdtd2DTmzConfig(
  val grid: Grid2D,
  val dtS: Double,
  val steps: Int,
  val relativePermittivity: (x: Double, y: Double) -> Double = { _, _ -> 1.0 },
  val relativePermeability: (x: Double, y: Double) -> Double = { _, _ -> 1.0 },
  val conductivitySPerM: (x: Double, y: Double) -> Double = { _, _ -> 0.0 },
  val initialEzVPerM: (x: Double, y: Double) -> Double = { _, _ -> 0.0 },
  val sourceJzAPerM2: (x: Double, y: Double, t: Double) -> Double = { _, _, _ -> 0.0 },
  val boundary: EmFdtdBoundaryCondition = EmFdtdBoundaryCondition.PEC,
  val allowUnstableDt: Boolean = false,
)

/** Result wrapper from the 2D `TM_z` PEC FDTD adapter explicitly exposing model scope. */
class Fdtd2DTmzSimulationResult internal constructor(
  val grid: Grid2D,
  val stepsCompleted: Int,
  val finalTimeS: Double,
  val dtS: Double,
  val cflLimitDtS: Double,
  val courantNumber: Double,
  val cflSatisfied: Boolean,
  val electricEnergyJPerM: Double,
  val magneticEnergyJPerM: Double,
  val totalEnergyJPerM: Double,
  val maxAbsEzVPerM: Double,
  val stable: Boolean,
  val diagnostic: String,
  private val ezData: DoubleArray,
  private val hxData: DoubleArray,
  private val hyData: DoubleArray,
  private val totalEnergyHistory: DoubleArray,
) {
  /** Explicitly identifies the reduced 2D `TM_z` PEC model inherited from EF-5. */
  val modelScope: String = "2D TM_z (Ez, Hx, Hy), PEC outer walls, SI units (EF-5 MaxwellFdtd2DSolver)"
  fun ezAt(ix: Int, iy: Int): Double = ezData[grid.index(ix, iy)]
  fun hxAt(ix: Int, iyHalf: Int): Double = hxData[iyHalf * grid.nx + ix]
  fun hyAt(ixHalf: Int, iy: Int): Double = hyData[iy * (grid.nx - 1) + ixHalf]
  fun copyEz(): DoubleArray = ezData.copyOf()
  fun copyHx(): DoubleArray = hxData.copyOf()
  fun copyHy(): DoubleArray = hyData.copyOf()
  fun copyTotalEnergyHistory(): DoubleArray = totalEnergyHistory.copyOf()
}
