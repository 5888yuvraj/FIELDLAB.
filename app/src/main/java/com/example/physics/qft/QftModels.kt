package com.example.physics.qft

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.FourVector
import com.example.physics.foundations.MetricSignature
import com.example.physics.math.Complex

/**
 * Explicit realism & scope tier for [QuantumFieldTheoryEngine].
 *
 * Grounded strictly in authoritative Branch Q group **`Q-J`**
 * (`Advanced quantum and field theory`, `Q136–Q150`, grouped outline per `DQI-002` —
 * no fabricated individual Q concept IDs).
 */
enum class QftModelTier(val label: String) {
  CLASSICAL_FREE_FIELD("Classical scalar field theory (Lagrangian, Euler–Lagrange, T^{μν}, Noether current)"),
  CANONICAL_QUANTIZATION_BOUNDED("Canonical quantization / bounded finite-mode Fock space (not continuum interacting QFT)"),
  FREE_PROPAGATOR("Exact free-field propagator / Green function in signature (+,-,-,-)"),
  TREE_LEVEL_INTRO("Introductory tree-level perturbative amplitude (no loop diagrams or full renormalization)"),
  DIMENSIONAL_ANALYSIS_INTRO("Introductory mass-dimension power counting and 1-loop beta-function benchmark"),
  SYMMETRY_AND_GAUGE_INTRO("Abelian U(1) global/local symmetry covariance demonstration (no non-Abelian Yang–Mills)"),
}

/** Typed failure reasons for [QuantumFieldTheoryEngine]. */
sealed class QftFailure(val message: String) {
  class InvalidInput(message: String) : QftFailure(message)
  class ModeLimitExceeded(message: String) : QftFailure(message)
  class PauliExclusionViolation(message: String) : QftFailure(message)
  class OutOfValidityDomain(message: String) : QftFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-16 conventions. */
sealed class QftResult<out T> {
  data class Ok<T>(val value: T) : QftResult<T>()
  data class Err(val failure: QftFailure) : QftResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("QftResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Classical real scalar field state evaluation (`L = ½(∂_μφ)(∂^μφ) - ½m²φ² - (λ/4!)φ⁴`). */
data class ScalarFieldDiagnostics(
  val tier: QftModelTier,
  val signature: MetricSignature,
  val phi: Double,
  val dPhi: FourVector,
  val lagrangianDensity: Double,
  val canonicalMomentumPi: Double,
  val hamiltonianDensity: Double,
  val stressEnergyTensor: Array<DoubleArray>,
  val stressEnergyTrace: Double,
  val scopeNote: String,
) {
  fun copyStressEnergy(): Array<DoubleArray> = Array(4) { r -> stressEnergyTensor[r].copyOf() }

  override fun equals(other: Any?): Boolean =
    other is ScalarFieldDiagnostics &&
      phi == other.phi &&
      dPhi == other.dPhi &&
      lagrangianDensity == other.lagrangianDensity &&
      stressEnergyTensor.contentDeepEquals(other.stressEnergyTensor)

  override fun hashCode(): Int = 31 * phi.hashCode() + stressEnergyTensor.contentDeepHashCode()
}

/** Complex scalar field global `U(1)` Noether current and Euler–Lagrange diagnostics. */
data class ComplexScalarNoetherResult(
  val tier: QftModelTier,
  val signature: MetricSignature,
  val lagrangianDensity: Double,
  val noetherCurrent: FourVector,
  val divergenceResidual: Double,
  val isConserved: Boolean,
  val scopeNote: String,
)

/** Plane-wave Euler–Lagrange residual check for real Klein–Gordon field. */
data class EulerLagrangeCheck(
  val tier: QftModelTier,
  val eulerLagrangeResidual: Double,
  val isOnShell: Boolean,
  val stressEnergyDivergenceNorm: Double,
  val scopeNote: String,
)

/** Quantized Klein–Gordon plane-wave mode metadata (natural units `ℏ = c = 1`). */
data class ScalarFieldMode(
  val tier: QftModelTier,
  val massGeV: Double,
  val momentumGeV: Double,
  val omegaGeV: Double,
  val boxVolumeNatural: Double,
  val modeNormalization: Double,
  val zeroPointEnergyGeV: Double,
  val scopeNote: String,
)

/** Finite bosonic occupation-number Fock basis state `|n_0, n_1, …, n_{M-1}⟩` (defensive immutable wrapper). */
class BosonicFockState internal constructor(
  val numModes: Int,
  private val occupations: IntArray,
  val coefficient: Complex = Complex.ONE,
) {
  fun copyOccupations(): IntArray = occupations.copyOf()
  fun totalParticles(): Int = occupations.sum()
  fun normSquared(): Double = coefficient.absSquared()
  fun occupationOf(mode: Int): Int = occupations[mode]
  override fun toString(): String = "BosonicFockState(${coefficient}, |${occupations.joinToString(",")}⟩)"
}

/** Finite fermionic occupation-number Fock basis state `|n_0, …, n_{M-1}⟩` (`n_i ∈ {0, 1}`). */
class FermionicFockState internal constructor(
  val numModes: Int,
  private val occupations: IntArray,
  val coefficient: Complex = Complex.ONE,
) {
  fun copyOccupations(): IntArray = occupations.copyOf()
  fun totalParticles(): Int = occupations.sum()
  fun normSquared(): Double = coefficient.absSquared()
  fun occupationOf(mode: Int): Int = occupations[mode]
  override fun toString(): String = "FermionicFockState(${coefficient}, |${occupations.joinToString(",")}⟩)"
}

/** Verification result for bosonic `[a, a†]` or fermionic `{c_i, c_j†}` algebra. */
data class AlgebraCheckResult(
  val tier: QftModelTier,
  val isFermionic: Boolean,
  val maxInteriorError: Double,
  val truncationBoundaryError: Double,
  val isValid: Boolean,
  val scopeNote: String,
)

/** Propagator / Green-function value with explicit convention & units documentation. */
data class PropagatorResult(
  val tier: QftModelTier,
  val kind: String,
  val signature: MetricSignature,
  val value: Complex,
  val conventionNote: String,
)

/** Tree-level `φ⁴` 2→2 scalar scattering amplitude and cross section summary (natural units). */
data class Phi4ScatteringResult(
  val tier: QftModelTier,
  val couplingLambda: Double,
  val mandelstamSGeV2: Double,
  val invariantAmplitudeM: Complex,
  val differentialCrossSectionInvGeV2: Double,
  val totalCrossSectionInvGeV2: Double,
  val totalCrossSectionMb: Double,
  val scopeNote: String,
)

/** Introductory operator mass-dimension power-counting summary. */
data class DimensionalAnalysisResult(
  val tier: QftModelTier,
  val spacetimeDimensionD: Int,
  val scalarFieldDimension: Double,
  val fermionFieldDimension: Double,
  val gaugeFieldDimension: Double,
  val interactionLabel: String,
  val couplingMassDimension: Double,
  val renormalizabilityClass: String,
  val scopeNote: String,
)

/** Local abelian `U(1)` gauge-covariance check result. */
data class GaugeSymmetryCheckResult(
  val tier: QftModelTier,
  val originalCovariantDerivative: Array<Complex>,
  val transformedCovariantDerivative: Array<Complex>,
  val covarianceErrorNorm: Double,
  val lagrangianInvarianceError: Double,
  val isGaugeCovariant: Boolean,
  val scopeNote: String,
) {
  override fun equals(other: Any?): Boolean =
    other is GaugeSymmetryCheckResult &&
      covarianceErrorNorm == other.covarianceErrorNorm &&
      lagrangianInvarianceError == other.lagrangianInvarianceError &&
      isGaugeCovariant == other.isGaugeCovariant

  override fun hashCode(): Int = 31 * covarianceErrorNorm.hashCode() + lagrangianInvarianceError.hashCode()
}
