package com.example.physics.metamaterials

import com.example.physics.math.Complex
import com.example.physics.math.Vec3

/** Typed failure taxonomy for [MetamaterialsEngine]. */
sealed interface MetamaterialFailure {
  data class InvalidInput(val detail: String) : MetamaterialFailure
  data class Singularity(val detail: String) : MetamaterialFailure
  data class EigenSolverError(val detail: String) : MetamaterialFailure
  data class UnsupportedModel(val detail: String) : MetamaterialFailure
}

/** Explicit typed outcome for all fallible EF-12 metamaterial operations. */
sealed interface MetamaterialResult<out T> {
  data class Ok<T>(val value: T) : MetamaterialResult<T>
  data class Err(val failure: MetamaterialFailure) : MetamaterialResult<Nothing>
}

/** Quadrant classification of the real parts `(Re(ε_r), Re(μ_r))`. */
enum class MediaQuadrant(val label: String) {
  /** Double-positive (`ε' > 0, μ' > 0`): ordinary right-handed dielectric/magnetodielectric. */
  DPS("Double-Positive (DPS, right-handed)"),
  /** Epsilon-negative (`ε' < 0, μ' > 0`): plasmonic / metal-like evanescent medium. */
  ENG("Epsilon-Negative (ENG, evanescent)"),
  /** Mu-negative (`ε' > 0, μ' < 0`): magnetic-resonance evanescent medium. */
  MNG("Mu-Negative (MNG, evanescent)"),
  /** Double-negative (`ε' < 0, μ' < 0`): left-handed / negative-index metamaterial candidate. */
  DNG("Double-Negative (DNG, left-handed)"),
}

/** Drude permittivity model parameters: `ε_r(ω) = ε_∞ - ω_p² / (ω (ω - j γ))` (`e^{+jωt}`). */
data class DrudeParams(
  val omegaPRadPerS: Double,
  val gammaRadPerS: Double = 0.0,
  val epsInfinity: Double = 1.0,
)

/** Lorentz oscillator model parameters: `ε_r(ω) = ε_∞ + ω_p² / (ω₀² - ω² + j γ ω)` (`e^{+jωt}`). */
data class LorentzParams(
  val omega0RadPerS: Double,
  val omegaPRadPerS: Double,
  val gammaRadPerS: Double = 0.0,
  val epsInfinity: Double = 1.0,
)

/** Split-ring resonator permeability model: `μ_r(ω) = 1 - F ω² / (ω² - ω₀² - j γ ω)` (`e^{+jωt}`). */
data class SplitRingPermeabilityParams(
  val fillingFactorF: Double,
  val omega0RadPerS: Double,
  val gammaRadPerS: Double = 0.0,
)

/** Full dispersive electromagnetic propagation point summary (`e^{+jωt}` phasor convention). */
data class ConstitutiveResponse(
  val omegaRadPerS: Double,
  val epsR: Complex,
  val muR: Complex,
  val quadrant: MediaQuadrant,
  /** Complex refractive index `n = n' - j κ` with passive branch `κ >= 0` (`Im(n) <= 0`). */
  val refractiveIndex: Complex,
  /** Complex wave impedance `η = Z₀ √(μ_r / ε_r)` with passive branch `Re(η) >= 0`. */
  val impedanceOhm: Complex,
  /** Phase constant `β = ω Re(n) / c` (negative in DNG backward-wave media). */
  val betaRadPerM: Double,
  /** Field attenuation constant `α = ω |Im(n)| / c >= 0` (Np/m). */
  val alphaNpPerM: Double,
  /** Phase velocity `v_p = ω / β` (negative in backward-wave DNG media). */
  val phaseVelocityMps: Double,
  /** Dispersive group velocity `v_g = dω / dβ` when derivatives `(dε/dω, dμ/dω)` are provided. */
  val groupVelocityMps: Double?,
  /** Exact Depine–Lakhtakia negative-index criterion `ε_r'|μ_r| + μ_r'|ε_r| < 0`. */
  val satisfiesNegativeIndexCriterion: Boolean,
  /** True when `Im(ε_r) <= 0`, `Im(μ_r) <= 0`, and `Re(η) >= 0` under `e^{+jωt}`. */
  val isPassive: Boolean,
  /** Sign of `k · S`: `-1` when phase and Poynting energy flow are antiparallel, `+1` when parallel. */
  val wavevectorPoyntingAlignment: Int,
  /** Explicit statement distinguishing effective constitutive parameters from fabrication. */
  val modelNote: String,
)

/** Snell's law refraction summary distinguishing wavevector direction from ray/Poynting flow. */
data class NegativeRefractionResult(
  val n1Real: Double,
  val n2Real: Double,
  val incidentAngleRad: Double,
  val isTotalInternalReflection: Boolean,
  val refractedRayAngleRad: Double?,
  val refractedWavevectorDir: Vec3?,
  val refractedPoyntingDir: Vec3?,
  val isNegativeRefraction: Boolean,
)

/** Subwavelength homogenization validity check (`a / λ₀`). */
data class HomogenizationCheck(
  val latticePeriodM: Double,
  val freeSpaceWavelengthM: Double,
  val sizeToWavelengthRatio: Double,
  val maxAllowedRatio: Double,
  val isHomogenizationValid: Boolean,
  val regimeLabel: String,
)

/** Effective-medium permittivity result with explicit validity limits. */
data class EffectiveMediumResult(
  val epsEffective: Complex,
  val modelName: String,
  val fillFraction: Double,
  val withinTypicalValidityLimit: Boolean,
  val validityNote: String,
)

/** Multilayer uniaxial effective-medium summary (including hyperbolic metamaterial detection). */
data class MultilayerEffectiveMediumResult(
  val epsParallel: Complex,
  val epsPerpendicular: Complex,
  val isHyperbolicCandidate: Boolean,
  val homogenization: HomogenizationCheck,
)

/** Single homogeneous planar slab layer for the 2×2 transfer-matrix method (TMM). */
data class LayerSpec(
  val thicknessM: Double,
  val epsR: Complex,
  val muR: Complex = Complex.ONE,
)

/** Normal-incidence layered-media transfer-matrix output (`e^{+jωt}` convention). */
data class LayeredTmmResult(
  val reflectionCoeff: Complex,
  val transmissionCoeff: Complex,
  val reflectanceR: Double,
  val transmittanceT: Double,
  val absorptanceA: Double,
  val isPassiveConsistent: Boolean,
)

/** Hermitian anisotropic tensor eigenmode result reusing EF-4 `HermitianEigenSolver`. */
class AnisotropicTensorResult internal constructor(
  private val eigenvaluesData: DoubleArray,
  private val eigenvectorsData: Array<Array<Complex>>,
  val unitarityResidual: Double,
  val isBirefringent: Boolean,
  val isIndefiniteOrHyperbolic: Boolean,
  val isGyrotropic: Boolean,
) {
  fun copyEigenvalues(): DoubleArray = eigenvaluesData.copyOf()
  fun copyEigenvector(index: Int): Array<Complex> = eigenvectorsData[index].copyOf()
}

/** Analytical circularly polarized eigenmodes of a uniaxial gyrotropic medium. */
data class GyrotropicEigenmodeResult(
  val nPlus: Complex,
  val nMinus: Complex,
  val specificRotationRadPerM: Double,
  val wavevectorSplitRadPerM: Double,
)

/** Passivity and discrete Kramers–Kronig consistency check report (`e^{+jωt}`). */
data class PassivityCausalityReport(
  val allPassive: Boolean,
  val maxLossViolation: Double,
  val probedOmegaRadPerS: Double,
  val epsRealActual: Double,
  val epsRealFromKramersKronig: Double,
  val kkRelativeResidual: Double,
  val note: String,
)
