package com.example.physics.mechanics

import com.example.physics.math.DenseMatrix
import com.example.physics.math.Vec3

/**
 * Explicit solution/approximation classification for the EF-18 Analytical Mechanics engine (`M87–M91`).
 *
 * Note: General Lagrangian/Hamiltonian derivatives and action functionals are evaluated numerically
 * via central finite differences and quadrature (NOT a symbolic computer-algebra system).
 */
enum class AnalyticalModelTier(val label: String) {
  NATURAL_ANALYTICAL("Natural mechanical system L = T(q,q̇) - V(q) with exact mass matrix / potential"),
  NUMERICAL_VARIATIONAL("Finite-difference derivative / quadrature evaluation (no symbolic CAS)"),
  HOLONOMIC_MULTIPLIER("Constrained DAE acceleration via KKT Lagrange-multiplier linear solve"),
  SYMPLECTIC_INTEGRATION("Fixed-step symplectic integration for separable Hamiltonians"),
  ADAPTIVE_RK_INTEGRATION("Adaptive Dormand–Prince 5(4) integration for general coupled systems"),
}

/**
 * General Lagrangian system descriptor `L(q, q̇, t)` with optional generalized non-conservative
 * forces `Q(q, q̇, t)` (`dof` generalized coordinates).
 *
 * All quantities use coherent SI units (`q_i` in m or rad, `L` in J, `t` in s).
 */
interface LagrangianSystem {
  val name: String
  val dof: Int
  val isExplicitlyTimeDependent: Boolean get() = false
  val coordinateLabels: List<String> get() = List(dof) { "q$it" }
  val coordinateUnits: List<String> get() = List(dof) { "SI" }

  fun lagrangian(q: DoubleArray, qDot: DoubleArray, t: Double): Double

  /** Generalized non-conservative force `Q_i(q, q̇, t)` (defaults to conservative `0`). */
  fun generalizedForce(q: DoubleArray, qDot: DoubleArray, t: Double): DoubleArray = DoubleArray(dof)
}

/**
 * Natural mechanical Lagrangian `L(q, q̇, t) = ½ q̇ᵀ M(q) q̇ - V(q, t)` enabling exact Legendre
 * transformation `H(q, p, t) = ½ pᵀ M(q)⁻¹ p + V(q, t)` and exact LU-based acceleration solves.
 */
interface NaturalMechanicalSystem : LagrangianSystem {
  fun massMatrix(q: DoubleArray, t: Double): DenseMatrix
  fun potentialEnergy(q: DoubleArray, t: Double): Double

  fun kineticEnergy(q: DoubleArray, qDot: DoubleArray, t: Double): Double {
    val m = massMatrix(q, t)
    var sum = 0.0
    for (i in 0 until dof) {
      var mq = 0.0
      for (j in 0 until dof) mq += m[i, j] * qDot[j]
      sum += qDot[i] * mq
    }
    return 0.5 * sum
  }

  override fun lagrangian(q: DoubleArray, qDot: DoubleArray, t: Double): Double =
    kineticEnergy(q, qDot, t) - potentialEnergy(q, t)
}

/** Holonomic constraint set `φ_k(q, t) = 0` (`k = 0..constraintCount-1`). */
interface HolonomicConstraints {
  val dof: Int
  val constraintCount: Int
  fun evaluate(q: DoubleArray, t: Double): DoubleArray
}

/** Generalized-coordinate mapping from `q` to Cartesian positions of `N` particles (`M89`). */
interface GeneralizedCoordinateMapping {
  val dof: Int
  val particleMassesKg: DoubleArray
  fun positions(q: DoubleArray): Array<Vec3>
}

/** General Hamiltonian system descriptor `H(q, p, t)` (`M88`). */
interface HamiltonianSystem {
  val name: String
  val dof: Int
  val isExplicitlyTimeDependent: Boolean get() = false
  fun hamiltonian(q: DoubleArray, p: DoubleArray, t: Double): Double
}

/** Snapshot of generalized state evaluation in Lagrangian coordinates. */
class GeneralizedEvaluation internal constructor(
  val tier: AnalyticalModelTier,
  val t: Double,
  private val qData: DoubleArray,
  private val qDotData: DoubleArray,
  val lagrangianJ: Double,
  private val generalizedMomentumData: DoubleArray,
  private val generalizedForceData: DoubleArray,
  val jacobiEnergyJ: Double,
) {
  fun copyQ(): DoubleArray = qData.copyOf()
  fun copyQDot(): DoubleArray = qDotData.copyOf()
  fun copyMomentum(): DoubleArray = generalizedMomentumData.copyOf()
  fun copyGeneralizedForce(): DoubleArray = generalizedForceData.copyOf()
}

/** Constrained acceleration and Lagrange multiplier output `λ` (`[M, Jᵀ; J, 0][q̈; λ] = rhs`). */
class ConstrainedAccelerationResult internal constructor(
  val tier: AnalyticalModelTier,
  private val qDDotData: DoubleArray,
  private val lambdaData: DoubleArray,
  private val constraintResidualData: DoubleArray,
  val maxConstraintViolation: Double,
) {
  fun copyQDDot(): DoubleArray = qDDotData.copyOf()
  fun copyMultipliers(): DoubleArray = lambdaData.copyOf()
  fun copyConstraintResidual(): DoubleArray = constraintResidualData.copyOf()
}

/** Result of a Legendre transform between `(q, q̇)` and `(q, p)`. */
class LegendreTransformResult internal constructor(
  val tier: AnalyticalModelTier,
  private val qData: DoubleArray,
  private val qDotData: DoubleArray,
  private val pData: DoubleArray,
  val lagrangianJ: Double,
  val hamiltonianJ: Double,
  val inversionResidualNorm: Double,
) {
  fun copyQ(): DoubleArray = qData.copyOf()
  fun copyQDot(): DoubleArray = qDotData.copyOf()
  fun copyP(): DoubleArray = pData.copyOf()
}

/** Trajectory in phase/state space with conservation & residual diagnostics. */
class AnalyticalTrajectory internal constructor(
  val tier: AnalyticalModelTier,
  val systemName: String,
  val dof: Int,
  private val timesData: DoubleArray,
  private val qHistory: Array<DoubleArray>,
  private val secondHistory: Array<DoubleArray>,
  val secondIsMomentum: Boolean,
  private val energyHistory: DoubleArray,
  val initialEnergyJ: Double,
  val maxEnergyDriftJ: Double,
  val relativeEnergyDrift: Double,
  val solverSteps: Int,
) {
  val size: Int get() = timesData.size
  fun copyTimes(): DoubleArray = timesData.copyOf()
  fun copyQAt(index: Int): DoubleArray = qHistory[index].copyOf()
  fun copyQDotOrPAt(index: Int): DoubleArray = secondHistory[index].copyOf()
  fun copyEnergies(): DoubleArray = energyHistory.copyOf()
}

/** Action functional `S[q] = ∫_{t0}^{t1} L(q(t), q̇(t), t) dt` evaluation result (`M90`). */
data class ActionIntegralResult(
  val tier: AnalyticalModelTier,
  val tStartS: Double,
  val tEndS: Double,
  val actionJS: Double,
  val quadratureEvaluations: Int,
  val scopeNote: String,
)

/** Action stationarity comparison between a reference path and sinusoidal fixed-endpoint variations (`M90`). */
data class LeastActionCheckResult(
  val tier: AnalyticalModelTier,
  val baselineActionJS: Double,
  val epsilon: Double,
  val actionPlusJS: Double,
  val actionMinusJS: Double,
  val estimatedFirstVariation: Double,
  val estimatedSecondVariation: Double,
  val isLocalMinimum: Boolean,
  val isStationary: Boolean,
)

/** Cyclic-coordinate and Noether-charge conservation diagnostic (`M91`). */
data class SymmetryConservationResult(
  val tier: AnalyticalModelTier,
  val coordinateIndex: Int?,
  val isCyclicCoordinate: Boolean,
  val maxPartialLByQ: Double,
  val initialInvariant: Double,
  val maxInvariantDrift: Double,
  val relativeInvariantDrift: Double,
  val isConserved: Boolean,
  val scopeNote: String,
)
