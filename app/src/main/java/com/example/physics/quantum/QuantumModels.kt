package com.example.physics.quantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.DensityMatrixCheck
import com.example.physics.math.Complex

/**
 * Explicit model and numerical-method tier for [QuantumMechanicsEngine] outputs.
 *
 * Grounded in authoritative Branch Q groups **`Q-C`** (`Q26–Q40`, partial bridge),
 * **`Q-D`** (`Q41–Q60`), and **`Q-E`** (`Q61–Q75`, partial) without inventing individual Q IDs.
 */
enum class QuantumModelTier(val label: String) {
  ANALYTICAL_EXACT("Exact closed-form analytical quantum mechanics"),
  NUMERICAL_FD_1D("1D second-order finite-difference stationary solver (dense SymmetricEigenSolver)"),
  NUMERICAL_CRANK_NICOLSON_1D("1D Crank–Nicolson unitary time evolution (ComplexCsrMatrix + ComplexBiCgStab)"),
  NUMERICAL_CRANK_NICOLSON_2D("2D Crank–Nicolson unitary time evolution (reusing EF-5 Schrodinger2DSolver)"),
  PERTURBATION_APPROX("Time-independent or time-dependent perturbation approximation"),
  VARIATIONAL_BOUND("Rayleigh–Ritz variational upper bound"),
  PHENOMENOLOGICAL_DECOHERENCE("Phenomenological T1/T2 Markovian qubit decoherence model"),
}

/** Boundary conditions supported by the 1D Schrödinger solvers. */
enum class QuantumBoundaryCondition1D {
  /** Hard-wall Dirichlet boundaries `ψ(xMin) = ψ(xMax) = 0`. */
  DIRICHLET_ZERO,

  /** Periodic ring boundaries `ψ(x + L) = ψ(x)`. */
  PERIODIC,
}

/** Typed failure reasons for [QuantumMechanicsEngine]. */
sealed class QuantumFailure(val message: String) {
  class InvalidInput(message: String) : QuantumFailure(message)
  class LimitExceeded(message: String) : QuantumFailure(message)
  class NotHermitian(message: String) : QuantumFailure(message)
  class SolverFailure(message: String) : QuantumFailure(message)
  class OutOfValidityDomain(message: String) : QuantumFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-13 engine conventions. */
sealed class QuantumResult<out T> {
  data class Ok<T>(val value: T) : QuantumResult<T>()
  data class Err(val failure: QuantumFailure) : QuantumResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("QuantumResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Exact analytical energy level for 1D infinite well or harmonic oscillator. */
data class BoundEnergyLevelResult(
  val modelTier: QuantumModelTier,
  val quantumNumber: Int,
  val energyJ: Double,
  val energyEv: Double,
  val scopeNote: String,
)

/** Exact 1D rectangular barrier or potential-step scattering result. */
data class Scattering1DResult(
  val modelTier: QuantumModelTier,
  val energyJ: Double,
  val barrierHeightJ: Double,
  val transmissionCoefficient: Double,
  val reflectionCoefficient: Double,
  val conservationError: Double,
  val isTunnelingRegime: Boolean,
  val evanescentDecayPerM: Double?,
  val scopeNote: String,
)

/** Finite-well bound-state spectrum obtained via exact transcendental root-finding. */
class FiniteWellSpectrumResult internal constructor(
  val modelTier: QuantumModelTier,
  val dimensionlessStrengthZ0: Double,
  private val energiesJ: DoubleArray,
  private val parities: BooleanArray,
  val scopeNote: String,
) {
  val count: Int get() = energiesJ.size
  fun copyEnergiesJ(): DoubleArray = energiesJ.copyOf()
  fun isEvenParity(index: Int): Boolean = parities[index]
}

/** Stationary 1D finite-difference Schrödinger eigensolution with defensive array copies. */
class StationarySchrodinger1DResult internal constructor(
  val modelTier: QuantumModelTier,
  val boundaryCondition: QuantumBoundaryCondition1D,
  val xMinM: Double,
  val xMaxM: Double,
  val dxM: Double,
  val matrixOrder: Int,
  private val xGrid: DoubleArray,
  private val potentialGrid: DoubleArray,
  private val eigenvaluesJ: DoubleArray,
  private val eigenfunctions: Array<DoubleArray>,
  val maxResidualRelative: Double,
  val maxNormError: Double,
  val maxOrthogonalityError: Double,
  val scopeNote: String,
) {
  val numStates: Int get() = eigenvaluesJ.size
  fun copyXGrid(): DoubleArray = xGrid.copyOf()
  fun copyPotentialGrid(): DoubleArray = potentialGrid.copyOf()
  fun copyEigenvaluesJ(): DoubleArray = eigenvaluesJ.copyOf()
  fun copyEigenfunction(stateIndex: Int): DoubleArray = eigenfunctions[stateIndex].copyOf()
}

/** Diagnostic expectation values, uncertainties, and probability current for a 1D wave packet. */
class WavePacketDiagnostics1D internal constructor(
  val normSquared: Double,
  val expectedPositionM: Double,
  val positionUncertaintyM: Double,
  val expectedMomentumKgMps: Double,
  val momentumUncertaintyKgMps: Double,
  val heisenbergProductJSec: Double,
  val heisenbergBoundJSec: Double,
  val satisfiesHeisenberg: Boolean,
  private val probabilityCurrentData: DoubleArray,
) {
  fun copyProbabilityCurrent(): DoubleArray = probabilityCurrentData.copyOf()
}

/** 1D Crank–Nicolson time-dependent Schrödinger evolution result with conservation diagnostics. */
class WavePacketEvolution1DResult internal constructor(
  val modelTier: QuantumModelTier,
  val boundaryCondition: QuantumBoundaryCondition1D,
  val xMinM: Double,
  val xMaxM: Double,
  val dxM: Double,
  val dtS: Double,
  val stepsCompleted: Int,
  val finalTimeS: Double,
  private val xGrid: DoubleArray,
  private val finalPsiRe: DoubleArray,
  private val finalPsiIm: DoubleArray,
  val initialNormSquared: Double,
  val finalNormSquared: Double,
  val maxNormDrift: Double,
  val initialExpectedEnergyJ: Double,
  val finalExpectedEnergyJ: Double,
  val maxSolverResidual: Double,
  val maxIterationsPerStep: Int,
  val isUnitaryWithinTolerance: Boolean,
  val reflectedProbability: Double?,
  val transmittedProbability: Double?,
  val initialDiagnostics: WavePacketDiagnostics1D,
  val finalDiagnostics: WavePacketDiagnostics1D,
  val scopeNote: String,
) {
  fun copyXGrid(): DoubleArray = xGrid.copyOf()
  fun copyFinalPsi(): Array<Complex> = Array(finalPsiRe.size) { i -> Complex(finalPsiRe[i], finalPsiIm[i]) }
  fun copyFinalProbabilityDensity(): DoubleArray =
    DoubleArray(finalPsiRe.size) { i -> finalPsiRe[i] * finalPsiRe[i] + finalPsiIm[i] * finalPsiIm[i] }
}

/** Angular momentum matrix bundle `(J_x, J_y, J_z, J_+, J_-, J²)` for spin/orbital quantum number `j`. */
data class AngularMomentumOperators(
  val j: Double,
  val dimension: Int,
  val jx: ComplexMatrix,
  val jy: ComplexMatrix,
  val jz: ComplexMatrix,
  val jPlus: ComplexMatrix,
  val jMinus: ComplexMatrix,
  val jSquared: ComplexMatrix,
)

/** Measurement outcome eigenvalue and Born-rule probability for an observable. */
data class MeasurementOutcome(
  val eigenvalue: Double,
  val probability: Double,
)

/** Observable expectation value, uncertainty, and Born measurement distribution. */
data class ObservableMeasurementResult(
  val expectationValue: Double,
  val variance: Double,
  val uncertainty: Double,
  val outcomes: List<MeasurementOutcome>,
)

/** Generalized Robertson uncertainty relation diagnostic `σ_A σ_B >= ½ |⟨[A, B]⟩|`. */
data class RobertsonUncertaintyResult(
  val sigmaA: Double,
  val sigmaB: Double,
  val product: Double,
  val commutatorBound: Double,
  val satisfied: Boolean,
)

/** Density-matrix validation and von Neumann entropy diagnostics. */
data class DensityMatrixAnalysisResult(
  val check: DensityMatrixCheck,
  val vonNeumannEntropyNats: Double,
  val vonNeumannEntropyBits: Double,
  val isPure: Boolean,
)

/** Bipartite reduced-state and entanglement diagnostics. */
data class BipartiteEntanglementResult(
  val dimA: Int,
  val dimB: Int,
  val rhoA: ComplexMatrix,
  val rhoB: ComplexMatrix,
  val purityA: Double,
  val purityB: Double,
  val entanglementEntropyNats: Double,
  val entanglementEntropyBits: Double,
  val concurrenceTwoQubit: Double?,
  val isMaximallyEntangledEstimate: Boolean,
  val scopeNote: String,
)

/** First- and second-order non-degenerate time-independent perturbation theory result. */
class NonDegeneratePerturbationResult internal constructor(
  val modelTier: QuantumModelTier,
  val targetIndex: Int,
  val unperturbedEnergyJ: Double,
  val firstOrderShiftJ: Double,
  val secondOrderShiftJ: Double,
  val perturbedEnergyJ: Double,
  private val firstOrderState: Array<Complex>,
  val minEnergyDenominatorJ: Double,
  val perturbationValid: Boolean,
  val scopeNote: String,
) {
  fun copyFirstOrderState(): Array<Complex> = firstOrderState.copyOf()
}

/** Two-level Rabi oscillation result (exact in rotating-wave frame). */
data class RabiOscillationResult(
  val modelTier: QuantumModelTier,
  val generalizedRabiFreqRadPerS: Double,
  val excitedPopulation: Double,
  val groundPopulation: Double,
  val scopeNote: String,
)

/** Coupled singlet/triplet basis for two spin-1/2 particles. */
class TwoSpinHalfCoupledBasis internal constructor(
  private val singletVec: Array<Complex>,
  private val tripletPlusVec: Array<Complex>,
  private val tripletZeroVec: Array<Complex>,
  private val tripletMinusVec: Array<Complex>,
  val totalSpinSquared: ComplexMatrix,
) {
  fun copySinglet(): Array<Complex> = singletVec.copyOf()
  fun copyTripletPlus(): Array<Complex> = tripletPlusVec.copyOf()
  fun copyTripletZero(): Array<Complex> = tripletZeroVec.copyOf()
  fun copyTripletMinus(): Array<Complex> = tripletMinusVec.copyOf()
}
