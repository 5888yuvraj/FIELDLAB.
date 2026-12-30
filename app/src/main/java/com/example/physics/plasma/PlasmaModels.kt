package com.example.physics.plasma

import com.example.physics.math.Complex
import com.example.physics.math.Vec3

/** Typed failure taxonomy for [PlasmaAndMhdEngine]. */
sealed interface PlasmaFailure {
  data class InvalidInput(val detail: String) : PlasmaFailure
  data class Singularity(val detail: String) : PlasmaFailure
  data class StabilityViolation(val detail: String) : PlasmaFailure
  data class OutOfModelDomain(val detail: String) : PlasmaFailure
}

/** Explicit typed outcome for all fallible EF-12 plasma & MHD operations. */
sealed interface PlasmaResult<out T> {
  data class Ok<T>(val value: T) : PlasmaResult<T>
  data class Err(val failure: PlasmaFailure) : PlasmaResult<Nothing>
}

/** Explicit modeling hierarchy tier so assumptions are always visible to callers. */
enum class PlasmaModelLevel(val label: String) {
  SINGLE_PARTICLE("Single-particle / guiding-center"),
  COLD_PLASMA("Cold-plasma dielectric / Stix"),
  FLUID_PLASMA("Warm fluid plasma (no kinetic Landau damping)"),
  IDEAL_MHD("Ideal single-fluid MHD"),
  RESISTIVE_MHD("Resistive single-fluid MHD"),
}

/** Input specification for a quasi-neutral single-ion-species plasma (`n_e = Z n_i`). */
data class PlasmaParameters(
  val electronDensityM3: Double,
  val electronTempK: Double,
  val ionTempK: Double = electronTempK,
  val bFieldMagT: Double = 0.0,
  val ionMassKg: Double,
  val ionChargeNumberZ: Double = 1.0,
  val coulombLogarithm: Double = 10.0,
)

/** Characteristic length, frequency, speed, collision, and dimensionless plasma parameters. */
data class PlasmaScalesResult(
  val modelLevel: PlasmaModelLevel,
  val ionDensityM3: Double,
  val massDensityKgPerM3: Double,
  val thermalPressurePa: Double,
  val electronDebyeLengthM: Double,
  val ionDebyeLengthM: Double,
  val totalDebyeLengthM: Double,
  val plasmaParameterND: Double,
  val isWeaklyCoupledPlasma: Boolean,
  val electronPlasmaFreqRadPerS: Double,
  val electronPlasmaFreqHz: Double,
  val ionPlasmaFreqRadPerS: Double,
  val electronCyclotronFreqRadPerS: Double,
  val ionCyclotronFreqRadPerS: Double,
  val electronThermalSpeedMps: Double,
  val ionThermalSpeedMps: Double,
  val electronLarmorRadiusM: Double?,
  val ionLarmorRadiusM: Double?,
  val electronIonCollisionFreqHz: Double,
  val spitzerResistivityOhmM: Double,
  val magneticPressurePa: Double?,
  val plasmaBeta: Double?,
  val alfvenSpeedMps: Double?,
  val ionSoundSpeedMps: Double,
)

/** Level 1 — Guiding-center drift decomposition and adiabatic invariant summary. */
data class GuidingCenterDriftResult(
  val modelLevel: PlasmaModelLevel,
  val cyclotronFreqRadPerS: Double,
  val larmorRadiusM: Double,
  val magneticMomentJPerT: Double,
  val eCrossBDriftMps: Vec3,
  val gradBDriftMps: Vec3,
  val curvatureDriftMps: Vec3,
  val externalForceDriftMps: Vec3,
  val totalPerpDriftMps: Vec3,
  val mirrorLossConeAngleRad: Double?,
)

/** Level 2 — Cold-plasma dielectric and propagation result (`e^{+jωt}` convention). */
data class ColdPlasmaDielectricResult(
  val modelLevel: PlasmaModelLevel,
  val omegaRadPerS: Double,
  val omegaPeRadPerS: Double,
  val epsR: Complex,
  val isCutoff: Boolean,
  val refractiveIndex: Complex,
)

/** Level 2 — Cold magnetized plasma Stix parameters `(R, L, P, S, D)`. */
data class StixParametersResult(
  val modelLevel: PlasmaModelLevel,
  val r: Double,
  val l: Double,
  val p: Double,
  val s: Double,
  val d: Double,
  val oModeNSquared: Double,
  val xModeNSquared: Double,
  val parallelRModeNSquared: Double,
  val parallelLModeNSquared: Double,
)

/** Level 3 — Fluid plasma wave dispersion summary (Langmuir or ion-acoustic). */
data class PlasmaWaveDispersionResult(
  val modelLevel: PlasmaModelLevel,
  val waveName: String,
  val wavenumberKRadPerM: Double,
  val omegaRadPerS: Double,
  val phaseVelocityMps: Double,
  val groupVelocityMps: Double,
  val kTimesDebyeLength: Double,
  val fluidApproximationValid: Boolean,
  val modelCaveat: String,
)

/** Input parameters for ideal/resistive single-fluid MHD diagnostics. */
data class MhdParameters(
  val massDensityKgPerM3: Double,
  val thermalPressurePa: Double,
  val bFieldMagT: Double,
  val characteristicLengthM: Double,
  val characteristicSpeedMps: Double,
  val electricalResistivityOhmM: Double,
  val adiabaticGamma: Double = 5.0 / 3.0,
)

/** Level 4 — Characteristic MHD pressures, timescales, and dimensionless numbers. */
data class MhdDiagnosticsResult(
  val modelLevel: PlasmaModelLevel,
  val magneticPressurePa: Double,
  val magneticTensionScalePa: Double,
  val magneticEnergyDensityJPerM3: Double,
  val plasmaBeta: Double,
  val alfvenSpeedMps: Double,
  val soundSpeedMps: Double,
  val magneticDiffusivityM2PerS: Double,
  val magneticReynoldsNumber: Double,
  val alfvenTimeS: Double,
  val resistiveDiffusionTimeS: Double,
  val lundquistNumber: Double,
  val frozenInFluxValid: Boolean,
)

/** Exact ideal-MHD wave phase speeds at angle `θ` between `k` and `B₀`. */
data class MhdWaveSpeedsResult(
  val modelLevel: PlasmaModelLevel,
  val propagationAngleRad: Double,
  val alfvenSpeedMps: Double,
  val soundSpeedMps: Double,
  val shearAlfvenPhaseSpeedMps: Double,
  val fastMagnetosonicSpeedMps: Double,
  val slowMagnetosonicSpeedMps: Double,
)

/** 1D resistive magnetic diffusion (`∂B_y/∂t = η_m ∂²B_y/∂x²`) simulation result. */
class MhdDiffusion1DSolution internal constructor(
  val lengthM: Double,
  val dxM: Double,
  val dtS: Double,
  val stepsCompleted: Int,
  val finalTimeS: Double,
  val diffusionNumber: Double,
  val magneticDiffusivityM2PerS: Double,
  val maxDivergenceB: Double,
  private val xData: DoubleArray,
  private val byData: DoubleArray,
) {
  val modelScope: String = "1D resistive magnetic diffusion (B_x = const ⇒ ∇·B = 0 exactly); explicit FTCS"
  fun copyX(): DoubleArray = xData.copyOf()
  fun copyBy(): DoubleArray = byData.copyOf()
}

/** 1D periodic ideal shear Alfvén wave (`z± = v_y ∓ B_y/√(μ₀ ρ)`) simulation result. */
class MhdAlfvenWave1DSolution internal constructor(
  val lengthM: Double,
  val dxM: Double,
  val dtS: Double,
  val stepsCompleted: Int,
  val finalTimeS: Double,
  val courantNumber: Double,
  val initialEnergyJPerM2: Double,
  val finalEnergyJPerM2: Double,
  val energyDriftFraction: Double,
  val maxDivergenceB: Double,
  private val xData: DoubleArray,
  private val vyData: DoubleArray,
  private val byData: DoubleArray,
) {
  val modelScope: String = "1D periodic ideal shear Alfvén wave (B_x = B₀ = const ⇒ ∇·B = 0); Lax-Wendroff Elsasser variables"
  fun copyX(): DoubleArray = xData.copyOf()
  fun copyVy(): DoubleArray = vyData.copyOf()
  fun copyBy(): DoubleArray = byData.copyOf()
}
