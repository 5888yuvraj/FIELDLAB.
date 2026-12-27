package com.example.physics.math

import java.util.Collections
import java.util.LinkedHashSet

/**
 * Grid specification for the scalar 1D finite-difference BVP solver.
 *
 * All validation errors (non-finite endpoints, unsorted/duplicate nodes, insufficient node count,
 * or unsafe spacing/denominator products) are returned explicitly as typed [FdBvpFailure] values
 * by [FdBvpSolver.solve] rather than thrown from constructors.
 */
sealed interface FdGrid {
  /**
   * Uniform grid on `[xStart, xEnd]`. When [nodeCount] is `null`, [FdBvpConfig.nodeCount] is used.
   */
  data class Uniform(
    val xStart: Double,
    val xEnd: Double,
    val nodeCount: Int? = null,
  ) : FdGrid

  /**
   * User-supplied strictly increasing grid with defensive array copying.
   */
  class Custom(nodes: DoubleArray) : FdGrid {
    private val data: DoubleArray = nodes.copyOf()

    /** Number of nodes in the custom grid. */
    val size: Int get() = data.size

    /** Returns the coordinate at [index]. */
    fun nodeAt(index: Int): Double = data[index]

    /** Returns a defensive copy of the node coordinates. */
    fun copyNodes(): DoubleArray = data.copyOf()

    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is Custom) return false
      return data.contentEquals(other.data)
    }

    override fun hashCode(): Int = data.contentHashCode()

    override fun toString(): String = "FdGrid.Custom(size=${data.size})"
  }
}

/**
 * Separated linear boundary condition of the form `alpha * y + beta * y' = rhs`.
 */
sealed interface FdBoundaryCondition {
  val alpha: Double
  val beta: Double
  val rhs: Double

  /** `true` iff `beta == 0.0` (pure Dirichlet identity row). */
  val isDirichlet: Boolean get() = beta == 0.0

  /** Dirichlet boundary condition: `y = value` (`alpha = 1, beta = 0, rhs = value`). */
  data class Dirichlet(val value: Double) : FdBoundaryCondition {
    override val alpha: Double get() = 1.0
    override val beta: Double get() = 0.0
    override val rhs: Double get() = value
  }

  /** Neumann boundary condition: `y' = derivative` (`alpha = 0, beta = 1, rhs = derivative`). */
  data class Neumann(val derivative: Double) : FdBoundaryCondition {
    override val alpha: Double get() = 0.0
    override val beta: Double get() = 1.0
    override val rhs: Double get() = derivative
  }

  /** General Robin boundary condition: `alpha * y + beta * y' = rhs`. */
  data class Robin(
    override val alpha: Double,
    override val beta: Double,
    override val rhs: Double,
  ) : FdBoundaryCondition
}

/**
 * Problem definition for scalar second-order 1D BVPs solved by [FdBvpSolver.solve].
 *
 * Differential equation callbacks are evaluated **only at interior nodes** `i = 1..N-2`.
 */
sealed interface FdBvpProblem {
  val grid: FdGrid
  val leftBc: FdBoundaryCondition
  val rightBc: FdBoundaryCondition

  /**
   * Linear BVP: `y'' = p(x) * y' + q(x) * y + rhs(x)`.
   *
   * Discretized and solved in one exact assembly + linear solve without numerical differentiation.
   */
  data class Linear(
    override val grid: FdGrid,
    override val leftBc: FdBoundaryCondition,
    override val rightBc: FdBoundaryCondition,
    val p: (Double) -> Double,
    val q: (Double) -> Double,
    val rhs: (Double) -> Double,
  ) : FdBvpProblem

  /**
   * Nonlinear BVP: `y'' = f(x, y, y')`, solved via damped Newton with Armijo backtracking.
   *
   * Optional analytic partial derivatives [dfDy] and [dfDyPrime] are used when provided;
   * otherwise safe central finite-difference partials (with one-sided fallback) are used.
   */
  data class Nonlinear(
    override val grid: FdGrid,
    override val leftBc: FdBoundaryCondition,
    override val rightBc: FdBoundaryCondition,
    val f: (x: Double, y: Double, yPrime: Double) -> Double,
    val initialGuess: ((Double) -> Double)? = null,
    val dfDy: ((x: Double, y: Double, yPrime: Double) -> Double)? = null,
    val dfDyPrime: ((x: Double, y: Double, yPrime: Double) -> Double)? = null,
  ) : FdBvpProblem
}

/**
 * Configuration for [FdBvpSolver.solve].
 */
data class FdBvpConfig(
  val nodeCount: Int = DEFAULT_NODE_COUNT,
  val maxDenseNodes: Int = DEFAULT_MAX_DENSE_NODES,
  val residualAbsTol: Double = DEFAULT_RESIDUAL_TOL,
  val residualRelTol: Double = DEFAULT_RESIDUAL_TOL,
  val maxNewtonIterations: Int = DEFAULT_MAX_NEWTON_ITERATIONS,
  val preferDenseDiagnostics: Boolean = false,
  val pivotTol: Double? = null,
  val extremeStretchingRatioThreshold: Double = DEFAULT_EXTREME_STRETCHING_RATIO,
  val highConditionThreshold: Double = DEFAULT_HIGH_CONDITION_THRESHOLD,
  val isCancelled: () -> Boolean = { false },
) {
  companion object {
    const val DEFAULT_NODE_COUNT: Int = 101
    const val DEFAULT_MAX_DENSE_NODES: Int = 256
    const val HARD_MAX_DENSE_NODES: Int = 512
    const val DEFAULT_RESIDUAL_TOL: Double = 1e-8
    const val DEFAULT_MAX_NEWTON_ITERATIONS: Int = 30
    const val DEFAULT_EXTREME_STRETCHING_RATIO: Double = 1e6
    const val DEFAULT_HIGH_CONDITION_THRESHOLD: Double = 1e10
  }
}

/** Linear-system backend used for solving the discrete operator or Newton Jacobians. */
enum class FdLinearSolveMode {
  /** `O(N)` equilibrated boundary-row elimination into `TridiagonalPivotedFactor`. */
  TRIDIAGONAL_PIVOTED,

  /** Bounded dense `LuDecomposition` (used for `N == 3` or explicit dense diagnostics). */
  DENSE_LU,
}

/** Non-fatal numerical diagnostics emitted by [FdBvpSolver]. */
enum class FdBvpWarning {
  /** `max_i(h_i) / min_i(h_i)` exceeded [FdBvpConfig.extremeStretchingRatioThreshold]. */
  EXTREME_GRID_STRETCHING,

  /**
   * Central-difference cell Peclet number exceeded `1.0`. Pivoting preserves algebraic robustness
   * only and does **not** eliminate central-difference spatial oscillations.
   */
  CONVECTION_DOMINATED,

  /** Dense `LuDecomposition` condition estimate exceeded [FdBvpConfig.highConditionThreshold]. */
  HIGH_CONDITION_ESTIMATE,
}

/**
 * Diagnostic summary returned alongside a converged [FdBvpSolution].
 *
 * [conditionEstimate] is strictly `null` on [FdLinearSolveMode.TRIDIAGONAL_PIVOTED] because
 * `TridiagonalPivotedFactor` does not expose a transpose solve for `MatrixNorms`.
 */
class FdBvpDiagnostics private constructor(
  val nodeCount: Int,
  val maxSpacingRatio: Double,
  val residualInfNorm: Double,
  val relativeResidual: RatioValue,
  val linearSolveMode: FdLinearSolveMode,
  val newtonIterations: Int,
  val backtrackCount: Int,
  val maxCellPeclet: Double,
  val maxCellPecletNodeIndex: Int,
  val conditionEstimate: ConditionEstimate?,
  warnings: Set<FdBvpWarning>,
  val leftBoundarySwapped: Boolean,
  val rightBoundarySwapped: Boolean,
  val functionEvaluations: Int,
  val jacobianEvaluations: Int,
) {
  /** Immutable defensive copy of warnings emitted during the solve. */
  val warnings: Set<FdBvpWarning> =
    Collections.unmodifiableSet(LinkedHashSet(warnings))

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FdBvpDiagnostics) return false
    return nodeCount == other.nodeCount &&
      maxSpacingRatio == other.maxSpacingRatio &&
      residualInfNorm == other.residualInfNorm &&
      relativeResidual == other.relativeResidual &&
      linearSolveMode == other.linearSolveMode &&
      newtonIterations == other.newtonIterations &&
      backtrackCount == other.backtrackCount &&
      maxCellPeclet == other.maxCellPeclet &&
      maxCellPecletNodeIndex == other.maxCellPecletNodeIndex &&
      conditionEstimate == other.conditionEstimate &&
      warnings == other.warnings &&
      leftBoundarySwapped == other.leftBoundarySwapped &&
      rightBoundarySwapped == other.rightBoundarySwapped &&
      functionEvaluations == other.functionEvaluations &&
      jacobianEvaluations == other.jacobianEvaluations
  }

  override fun hashCode(): Int {
    var result = nodeCount
    result = 31 * result + maxSpacingRatio.hashCode()
    result = 31 * result + residualInfNorm.hashCode()
    result = 31 * result + relativeResidual.hashCode()
    result = 31 * result + linearSolveMode.hashCode()
    result = 31 * result + newtonIterations
    result = 31 * result + backtrackCount
    result = 31 * result + maxCellPeclet.hashCode()
    result = 31 * result + maxCellPecletNodeIndex
    result = 31 * result + (conditionEstimate?.hashCode() ?: 0)
    result = 31 * result + warnings.hashCode()
    result = 31 * result + leftBoundarySwapped.hashCode()
    result = 31 * result + rightBoundarySwapped.hashCode()
    result = 31 * result + functionEvaluations
    result = 31 * result + jacobianEvaluations
    return result
  }

  override fun toString(): String =
    "FdBvpDiagnostics(nodes=$nodeCount, mode=$linearSolveMode, " +
      "residualInf=$residualInfNorm, newtonIters=$newtonIterations, " +
      "maxPe=$maxCellPeclet, warnings=$warnings)"

  companion object {
    internal fun create(
      nodeCount: Int,
      maxSpacingRatio: Double,
      residualInfNorm: Double,
      relativeResidual: RatioValue,
      linearSolveMode: FdLinearSolveMode,
      newtonIterations: Int,
      backtrackCount: Int,
      maxCellPeclet: Double,
      maxCellPecletNodeIndex: Int,
      conditionEstimate: ConditionEstimate?,
      warnings: Set<FdBvpWarning>,
      leftBoundarySwapped: Boolean,
      rightBoundarySwapped: Boolean,
      functionEvaluations: Int,
      jacobianEvaluations: Int,
    ): FdBvpDiagnostics = FdBvpDiagnostics(
      nodeCount = nodeCount,
      maxSpacingRatio = maxSpacingRatio,
      residualInfNorm = residualInfNorm,
      relativeResidual = relativeResidual,
      linearSolveMode = linearSolveMode,
      newtonIterations = newtonIterations,
      backtrackCount = backtrackCount,
      maxCellPeclet = maxCellPeclet,
      maxCellPecletNodeIndex = maxCellPecletNodeIndex,
      conditionEstimate = conditionEstimate,
      warnings = LinkedHashSet(warnings),
      leftBoundarySwapped = leftBoundarySwapped,
      rightBoundarySwapped = rightBoundarySwapped,
      functionEvaluations = functionEvaluations,
      jacobianEvaluations = jacobianEvaluations,
    )
  }
}

/**
 * Immutable finite-difference BVP solution storing defensive copies of `x`, `y`, and `y'`.
 */
class FdBvpSolution private constructor(
  private val xValues: DoubleArray,
  private val yValues: DoubleArray,
  private val yPrimeValues: DoubleArray,
  val diagnostics: FdBvpDiagnostics,
) {
  /** Number of grid nodes. */
  val nodeCount: Int get() = xValues.size

  /** Returns the grid coordinate at [index]. */
  fun xAt(index: Int): Double = xValues[index]

  /** Returns the solution value `y` at [index]. */
  fun yAt(index: Int): Double = yValues[index]

  /** Returns the discrete first derivative `y'` at [index]. */
  fun yPrimeAt(index: Int): Double = yPrimeValues[index]

  /** Returns a defensive copy of the grid coordinates. */
  fun copyX(): DoubleArray = xValues.copyOf()

  /** Returns a defensive copy of the solution values `y`. */
  fun copyY(): DoubleArray = yValues.copyOf()

  /** Returns a defensive copy of the discrete derivatives `y'`. */
  fun copyYPrime(): DoubleArray = yPrimeValues.copyOf()

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FdBvpSolution) return false
    return xValues.contentEquals(other.xValues) &&
      yValues.contentEquals(other.yValues) &&
      yPrimeValues.contentEquals(other.yPrimeValues) &&
      diagnostics == other.diagnostics
  }

  override fun hashCode(): Int {
    var result = xValues.contentHashCode()
    result = 31 * result + yValues.contentHashCode()
    result = 31 * result + yPrimeValues.contentHashCode()
    result = 31 * result + diagnostics.hashCode()
    return result
  }

  override fun toString(): String =
    "FdBvpSolution(nodeCount=${xValues.size}, diagnostics=$diagnostics)"

  companion object {
    internal fun create(
      xValues: DoubleArray,
      yValues: DoubleArray,
      yPrimeValues: DoubleArray,
      diagnostics: FdBvpDiagnostics,
    ): FdBvpSolution = FdBvpSolution(
      xValues = xValues.copyOf(),
      yValues = yValues.copyOf(),
      yPrimeValues = yPrimeValues.copyOf(),
      diagnostics = diagnostics,
    )
  }
}

/** Typed failure taxonomy for [FdBvpSolver.solve]. */
sealed interface FdBvpFailure {
  data class InvalidInput(val detail: String) : FdBvpFailure
  data class InvalidGrid(val detail: String) : FdBvpFailure
  data class UnsafeGridSpacing(val index: Int?, val detail: String) : FdBvpFailure
  data class InvalidBoundaryCondition(val side: String, val detail: String) : FdBvpFailure

  data class DenseSizeLimitExceeded(
    val requestedNodes: Int,
    val maxAllowedNodes: Int,
    val detail: String,
  ) : FdBvpFailure

  data class NonFiniteEvaluation(
    val context: String,
    val index: Int?,
    val detail: String,
  ) : FdBvpFailure

  data class NonFiniteDerivative(
    val partial: String,
    val index: Int,
    val detail: String,
  ) : FdBvpFailure

  data class SingularSystem(
    val cause: LinearAlgebraFailure?,
    val detail: String,
  ) : FdBvpFailure

  data class LineSearchFailed(
    val iteration: Int,
    val residualInfNorm: Double,
    val detail: String,
  ) : FdBvpFailure

  data class Stagnated(
    val iteration: Int,
    val residualInfNorm: Double,
    val stepInfNorm: Double,
    val detail: String,
  ) : FdBvpFailure

  data class MaxIterationsExceeded(
    val iterations: Int,
    val residualInfNorm: Double,
    val detail: String,
  ) : FdBvpFailure

  data class Cancelled(
    val stage: String,
    val iteration: Int,
  ) : FdBvpFailure
}

/** Result wrapper returned by [FdBvpSolver.solve]. */
sealed interface FdBvpResult {
  data class Ok(val solution: FdBvpSolution) : FdBvpResult
  data class Err(val failure: FdBvpFailure) : FdBvpResult
}
