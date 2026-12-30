package com.example.physics.relativisticquantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.FourVector
import com.example.physics.foundations.MetricSignature
import com.example.physics.math.Complex

/**
 * Explicit realism & scope tier for [RelativisticQuantumEngine].
 *
 * Grounded strictly in authoritative Branch Q group **`Q-J`**
 * (`Advanced quantum and field theory`, `Q136–Q150`, grouped outline per `DQI-002` —
 * no fabricated individual Q concept IDs).
 */
enum class RelativisticModelTier(val label: String) {
  SINGLE_PARTICLE_EXACT("Exact free-particle relativistic wave equation (single-particle, not full QFT)"),
  COVARIANT_ALGEBRA("Exact Clifford / gamma-matrix and spinor Lorentz covariance identity"),
  EXACT_BOUND_STATE_COULOMB("Exact Sommerfeld–Dirac point-nucleus Coulomb spectrum (excludes QED Lamb shift / recoil)"),
  EXACT_ONE_D_POTENTIAL("Exact 1D Dirac step-potential scattering (single-particle Klein-paradox regime)"),
}

/** Supported 4×4 Dirac gamma-matrix representations under metric signature `(+1, -1, -1, -1)`. */
enum class GammaRepresentation {
  /** Standard Dirac–Pauli basis: `γ⁰ = diag(I, -I)`, `γⁱ = [[0, σⁱ], [-σⁱ, 0]]`. */
  DIRAC_STANDARD,

  /** Peskin–Schroeder Weyl/chiral basis: `γ⁰ = [[0, I], [I, 0]]`, `γⁱ = [[0, σⁱ], [-σⁱ, 0]]`. */
  WEYL_CHIRAL,
}

/** Typed failure reasons for [RelativisticQuantumEngine]. */
sealed class RelativisticFailure(val message: String) {
  class InvalidInput(message: String) : RelativisticFailure(message)
  class OutOfValidityDomain(message: String) : RelativisticFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-16 conventions. */
sealed class RelativisticResult<out T> {
  data class Ok<T>(val value: T) : RelativisticResult<T>()
  data class Err(val failure: RelativisticFailure) : RelativisticResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("RelativisticResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Complete set of 4×4 gamma matrices and derived covariant generators in a chosen basis. */
data class GammaMatrixSet(
  val representation: GammaRepresentation,
  val signature: MetricSignature,
  val gamma0: ComplexMatrix,
  val gamma1: ComplexMatrix,
  val gamma2: ComplexMatrix,
  val gamma3: ComplexMatrix,
  val gamma5: ComplexMatrix,
) {
  /** Contravariant `γ^μ` accessor for `mu in 0..3`. */
  fun gamma(mu: Int): ComplexMatrix = when (mu) {
    0 -> gamma0
    1 -> gamma1
    2 -> gamma2
    3 -> gamma3
    else -> error("mu must be in 0..3, got $mu")
  }
}

/** Verification diagnostics for `{γ^μ, γ^ν} = 2 η^{μν} I_4`, Hermiticity, and `γ^5` identities. */
data class CliffordAlgebraCheck(
  val tier: RelativisticModelTier,
  val representation: GammaRepresentation,
  val maxAnticommutatorError: Double,
  val maxHermiticityError: Double,
  val gamma5SquareError: Double,
  val gamma5MaxAnticommutatorError: Double,
  val isValid: Boolean,
)

/** Free Klein–Gordon plane-wave dispersion, PDE residual, and conserved charge/current density. */
data class KgPlaneWaveResult(
  val tier: RelativisticModelTier,
  val signature: MetricSignature,
  val massKg: Double,
  val positiveFrequencyBranch: Boolean,
  val energyJ: Double,
  val angularFrequencyRadPerS: Double,
  val fourMomentum: FourVector,
  val groupVelocityMps: Double,
  val phaseVelocityMps: Double,
  val pdeResidualNorm: Double,
  val currentDensityFourVector: FourVector,
  val interpretationNote: String,
)

/** Representative free-particle Dirac spinor `u^(s)(p)` or `v^(s)(p)` with normalization & equation residual. */
class DiracSpinorResult internal constructor(
  val tier: RelativisticModelTier,
  val representation: GammaRepresentation,
  val signature: MetricSignature,
  val isAntiparticle: Boolean,
  val spinIndex: Int,
  val energyJ: Double,
  val fourMomentum: FourVector,
  private val spinorComponents: Array<Complex>,
  val equationResidualNorm: Double,
  val scalarBarPsiPsi: Double,
  val hermitianNormSquared: Double,
  val probabilityCurrentFourVector: FourVector,
  val normalizationConvention: String,
  val interpretationNote: String,
) {
  fun copyComponents(): Array<Complex> = spinorComponents.copyOf()
  fun asColumnMatrix(): ComplexMatrix =
    ComplexMatrix.fromRows(Array(4) { i -> arrayOf(spinorComponents[i]) })
}

/** Side-by-side comparison of Klein–Gordon vs Dirac zeroth component on positive/negative branches. */
data class CurrentDensityComparison(
  val kgPositiveBranchRho: Double,
  val kgNegativeBranchRho: Double,
  val diracPositiveBranchRho: Double,
  val diracNegativeBranchRho: Double,
  val explanation: String,
)

/** Exact Sommerfeld–Dirac hydrogenic bound-state energy eigenvalue result. */
data class DiracCoulombEnergyResult(
  val tier: RelativisticModelTier,
  val principalN: Int,
  val totalJ: Double,
  val nuclearChargeZ: Int,
  val particleMassKg: Double,
  val totalEnergyJ: Double,
  val bindingEnergyJ: Double,
  val bindingEnergyEv: Double,
  val restEnergyJ: Double,
  val nonRelativisticBindingEv: Double,
  val relativisticShiftEv: Double,
  val scopeNote: String,
)

/** 1D Dirac potential-step scattering result illustrating ordinary vs Klein-paradox regimes. */
data class KleinStepResult(
  val tier: RelativisticModelTier,
  val regime: String,
  val energyJ: Double,
  val stepHeightV0J: Double,
  val restEnergyJ: Double,
  val reflectionCoefficient: Double,
  val transmissionCoefficient: Double,
  val unitaritySumRPlusT: Double,
  val interpretationNote: String,
)
