package com.example.physics.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Analytic Jacobian callback `J(t, y) = ∂f/∂y` for an [OdeSystem], stored row-major (`r * n + c`).
 *
 * Callback isolation contract:
 * - Solvers copy the state vector into a private scratch buffer before invocation.
 * - Callers must not retain references to [state] or [outRowMajor] after return.
 * - Solvers validate every entry of [outRowMajor] is finite before use.
 */
fun interface OdeJacobian {
  fun evaluate(t: Double, state: DoubleArray, outRowMajor: DoubleArray)
}

/** Strategy for obtaining the `n × n` Jacobian matrix `J(t, y) = ∂f/∂y`. */
enum class JacobianStrategy {
  /** Use caller-supplied [OdeJacobian]; returns `InvalidInput` if omitted. */
  ANALYTIC,

  /** One-sided forward finite differences (`n` perturbation RHS evaluations per Jacobian). */
  FINITE_DIFFERENCE_FORWARD,

  /** Central 2nd-order finite differences (`2n` perturbation RHS evaluations per Jacobian). */
  FINITE_DIFFERENCE_CENTRAL,
}

/**
 * Immutable Jacobian construction and reuse configuration.
 *
 * Regular class (not `data class`) to preserve deep defensive ownership of [componentScales].
 */
class JacobianConfig(
  val strategy: JacobianStrategy = JacobianStrategy.FINITE_DIFFERENCE_FORWARD,
  val typicalScale: Double = 1.0,
  componentScales: DoubleArray? = null,
  val finiteDifferenceFactor: Double? = null,
  val maxStepsPerJacobian: Int = 5,
  val refreshConvergenceRateThreshold: Double = 0.25,
  val maxDimension: Int = DEFAULT_MAX_DIMENSION,
) {
  private val componentScalesData: DoubleArray? = componentScales?.copyOf()

  /** `true` when explicit per-component finite-difference floor scales were supplied. */
  val hasComponentScales: Boolean
    get() = componentScalesData != null

  /** Returns a defensive copy of per-component floor scales, or `null` if scalar [typicalScale] is used. */
  fun copyComponentScales(): DoubleArray? = componentScalesData?.copyOf()

  internal fun scaleAt(index: Int): Double = componentScalesData?.get(index) ?: typicalScale

  companion object {
    const val DEFAULT_MAX_DIMENSION: Int = 256
    const val HARD_MAX_DIMENSION: Int = 512
  }
}

/**
 * Supported implicit time-integration methods in Stage 2B-8 v1.
 *
 * Note on positivity vs L-stability:
 * - [IMPLICIT_EULER] is order 1, L-stable, and unconditionally positive/monotone for `y' = -λ y` (`λ > 0`).
 * - [IMPLICIT_TRAPEZOIDAL] is order 2, A-stable, **not** L-stable (`R(∞) = -1`).
 * - [TR_BDF2] is order 2, stage order 2, A-stable, L-stable (`R(∞) = 0`), and stiffly accurate,
 *   but is **not** positivity-preserving for real `hλ > 1 + √2` (Bolley–Crouzeix theorem).
 */
enum class ImplicitMethod(
  val classicalOrder: Int,
  val stageOrder: Int,
  val isAStable: Boolean,
  val isLStable: Boolean,
  val isStifflyAccurate: Boolean,
  val isFsal: Boolean,
  val implicitSolvesPerStep: Int,
  val hasNativeErrorEstimator: Boolean,
) {
  IMPLICIT_EULER(1, 1, true, true, true, false, 1, false),
  IMPLICIT_TRAPEZOIDAL(2, 2, true, false, false, true, 1, false),
  TR_BDF2(2, 2, true, true, true, true, 2, true),
}

/** Norm used for outer adaptive local-truncation-error control. */
enum class ErrorControlNorm {
  /** `sqrt((1/n) * Σ (|e_i| / sc_i)²)`, reusing [AdaptiveOdeSolver.scaledRmsErrorNorm]. */
  SCALED_RMS,

  /** `max_i (|e_i| / sc_i)`, stricter component-wise bound. */
  SCALED_INF,
}

/** Damping strategy for modified-Newton stage solves. */
enum class LineSearchMode {
  /** Undamped modified Newton (`α = 1.0`). */
  NONE,

  /** Backtracking halving on frozen-scale RMS merit `φ(Δ) = ½ ‖D⁻¹ G(Δ)‖₂²`. */
  BACKTRACKING_MERIT,
}

/** Immutable configuration for modified/damped Newton nonlinear stage solves. */
data class NewtonConfig(
  val maxIterations: Int = 10,
  val toleranceFactor: Double = 0.1,
  val residualToleranceFactor: Double = 1.0,
  val lineSearch: LineSearchMode = LineSearchMode.BACKTRACKING_MERIT,
  val maxBacktracks: Int = 6,
  val armijoC1: Double = 1e-4,
  val divergenceRateThreshold: Double = 1.0,
  val pivotTolerance: Double? = null,
  val estimateConditionOnFactor: Boolean = false,
  val computeLinearBackwardError: Boolean = false,
)

/**
 * Immutable configuration for [ImplicitOdeSolver].
 *
 * Regular class to guarantee deep defensive ownership of [componentAbsTols].
 * All fields are validated inside solver entry points (returning [ImplicitOdeResult.Err] rather
 * than throwing exceptions).
 */
class ImplicitOdeConfig(
  val method: ImplicitMethod = ImplicitMethod.TR_BDF2,
  val absTol: Double = 1e-6,
  val relTol: Double = 1e-6,
  componentAbsTols: DoubleArray? = null,
  val errorNorm: ErrorControlNorm = ErrorControlNorm.SCALED_RMS,
  val initialStepSize: Double? = null,
  val minStepSize: Double = 0.0,
  val maxStepSize: Double = Double.POSITIVE_INFINITY,
  val maxSteps: Int = 100_000,
  val maxRhsEvaluations: Long = 5_000_000L,
  val maxJacobianEvaluations: Long = 100_000L,
  val maxLuFactorizations: Long = 200_000L,
  val maxLinearSolves: Long = 2_000_000L,
  val maxConsecutiveRejections: Int = 50,
  val safetyFactor: Double = 0.9,
  val minScaleFactor: Double = 0.2,
  val maxScaleFactor: Double = 5.0,
  val newtonFailureScaleFactor: Double = 0.25,
  val recordTrajectory: Boolean = false,
  val jacobian: JacobianConfig = JacobianConfig(),
  val newton: NewtonConfig = NewtonConfig(),
  val isCancelled: (() -> Boolean)? = null,
) {
  private val componentAbsTolsData: DoubleArray? = componentAbsTols?.copyOf()

  /** `true` when explicit per-component absolute tolerances were supplied. */
  val hasComponentAbsTols: Boolean
    get() = componentAbsTolsData != null

  /** Returns a defensive copy of per-component absolute tolerances, or `null` if scalar [absTol] is used. */
  fun copyComponentAbsTols(): DoubleArray? = componentAbsTolsData?.copyOf()

  internal fun absTolAt(index: Int): Double = componentAbsTolsData?.get(index) ?: absTol
}

/** Failure modes of a single implicit-stage nonlinear solve. */
sealed interface NonlinearFailure {
  data class InvalidInput(val detail: String) : NonlinearFailure
  data class NonFiniteInput(val detail: String) : NonlinearFailure

  data class NonFiniteEvaluation(
    val stage: String,
    val iteration: Int,
    val detail: String,
  ) : NonlinearFailure

  data class UnrepresentableResult(
    val kind: UnrepresentableKind,
    val stage: String,
    val detail: String,
  ) : NonlinearFailure

  data class SingularJacobian(
    val iteration: Int,
    val linearFailure: LinearAlgebraFailure,
    val conditionEstimateInf: ConditionEstimate?,
    val detail: String,
  ) : NonlinearFailure

  data class Diverged(
    val iteration: Int,
    val lastScaledResidual: Double,
    val lastScaledStep: Double,
    val observedRate: Double?,
    val detail: String,
  ) : NonlinearFailure

  data class LineSearchStalled(
    val iteration: Int,
    val backtracks: Int,
    val lastScaledResidual: Double,
    val alpha: Double,
    val detail: String,
  ) : NonlinearFailure

  data class MaxIterationsExceeded(
    val iterationsPerformed: Int,
    val maxIterations: Int,
    val lastScaledResidual: Double,
    val lastScaledStep: Double,
    val observedRate: Double?,
    val detail: String,
  ) : NonlinearFailure
}

/** Result wrapper for implicit-stage nonlinear solves. */
sealed interface NonlinearResult<out T> {
  data class Ok<T>(val value: T) : NonlinearResult<T>
  data class Err(val failure: NonlinearFailure) : NonlinearResult<Nothing>
}

/**
 * Immutable summary of an implicit ODE integration run.
 *
 * Nullable step-size fields remain `null` when [acceptedSteps] is `0` rather than substituting
 * dishonest `0.0` or `Infinity` sentinels. [toOdeStats] projects those nulls to `0.0` to match
 * [OdeStats]'s zero-span contract.
 */
data class ImplicitOdeStats(
  val attemptedSteps: Long,
  val acceptedSteps: Int,
  val rejectedErrorSteps: Int,
  val rejectedNewtonSteps: Int,
  val rejectedLinearSteps: Int,
  val rejectedEstimatorSteps: Int,
  val rhsEvaluations: Long,
  val jacobianEvaluations: Long,
  val luFactorizations: Long,
  val linearSolves: Long,
  val totalNewtonIterations: Long,
  val maxNewtonIterationsInStage: Int,
  val lineSearchBacktracks: Long,
  val initialStepSizeUsed: Double?,
  val lastStepSize: Double?,
  val minAcceptedStepSize: Double?,
  val maxAcceptedStepSize: Double?,
  val finalStepWasShortPinned: Boolean,
  val lastEstimatedErrorNorm: Double?,
  val maxObservedConditionEstimateInf: RatioValue?,
  val maxObservedLinearBackwardError: RatioValue?,
) {
  /** One-way compatibility projection onto existing [OdeStats]. */
  fun toOdeStats(): OdeStats = OdeStats(
    acceptedSteps = acceptedSteps,
    rejectedSteps = rejectedErrorSteps + rejectedNewtonSteps + rejectedLinearSteps + rejectedEstimatorSteps,
    rhsEvaluations = rhsEvaluations,
    initialStepSizeUsed = initialStepSizeUsed ?: 0.0,
    lastStepSize = lastStepSize ?: 0.0,
    minAcceptedStepSize = minAcceptedStepSize ?: 0.0,
    maxAcceptedStepSize = maxAcceptedStepSize ?: 0.0,
    lastEstimatedErrorNorm = lastEstimatedErrorNorm,
  )
}

/** Typed failure taxonomy for Stage 2B-8 stiff and implicit ODE solvers. */
sealed interface ImplicitOdeFailure {
  data class InvalidInput(val detail: String) : ImplicitOdeFailure
  data class DimensionMismatch(val detail: String) : ImplicitOdeFailure
  data class NonFiniteInput(val detail: String) : ImplicitOdeFailure

  data class InvalidTolerance(
    val name: String,
    val value: Double,
    val detail: String,
  ) : ImplicitOdeFailure

  data class UnrepresentableResult(
    val kind: UnrepresentableKind,
    val stage: String,
    val t: Double?,
    val detail: String,
  ) : ImplicitOdeFailure

  data class NonFiniteOutput(
    val stage: String,
    val t: Double,
    val detail: String,
    val stats: ImplicitOdeStats,
  ) : ImplicitOdeFailure

  data class LinearAlgebra(
    val failure: LinearAlgebraFailure,
    val t: Double,
    val stepSize: Double,
    val conditionEstimateInf: ConditionEstimate?,
    val stats: ImplicitOdeStats,
  ) : ImplicitOdeFailure

  data class NonlinearSolveFailed(
    val failure: NonlinearFailure,
    val t: Double,
    val stepSize: Double,
    val stageIndex: Int,
    val stats: ImplicitOdeStats,
  ) : ImplicitOdeFailure

  data class StepSizeUnderflow(
    val t: Double,
    val attemptedStepSize: Double,
    val minAllowedStepSize: Double,
    val lastErrorNorm: Double?,
    val lastNonlinearFailure: NonlinearFailure?,
    val stats: ImplicitOdeStats,
    val detail: String,
  ) : ImplicitOdeFailure

  data class LimitExceeded(
    val limitKind: String,
    val observed: Long,
    val limit: Long,
    val t: Double,
    val stats: ImplicitOdeStats,
    val detail: String,
  ) : ImplicitOdeFailure

  data class Cancelled(
    val lastAcceptedState: OdeState,
    val stats: ImplicitOdeStats,
  ) : ImplicitOdeFailure

  data class SpectralAnalysisFailed(
    val schurFailure: SchurFailure,
    val detail: String,
  ) : ImplicitOdeFailure
}

/** Result wrapper for [ImplicitOdeSolver] routines. */
sealed interface ImplicitOdeResult<out T> {
  data class Ok<T>(val value: T) : ImplicitOdeResult<T>
  data class Err(val failure: ImplicitOdeFailure) : ImplicitOdeResult<Nothing>
}

/** Classification of stiffness evidence (distinguishing heuristic vs spectral analysis). */
enum class StiffnessIndicator {
  INDETERMINATE,
  NO_INDICATOR,
  HEURISTIC_INDICATOR,
  SPECTRAL_INDICATOR,
}

/**
 * Inexpensive per-step heuristic stiffness summary collected during integration.
 * Never a universal proof of stiffness.
 */
data class StiffnessSummary(
  val indicator: StiffnessIndicator,
  val maxAbsStepTimesJacobianNormInf: RatioValue,
  val maxObservedConditionEstimateInf: RatioValue,
  val totalErrorRejections: Int,
  val totalNewtonRejections: Int,
  val note: String,
)

/**
 * Overflow-safe eigenvalue entry paired with its step-scaled product `h · λ`.
 * Uses Stage 2B-7b [SchurEigenvalue] directly (independent of acoustic complex types).
 */
data class ScaledEigenvalueEntry(
  val eigenvalue: SchurEigenvalue,
  val scaledReal: Double?,
  val scaledImagAbs: Double?,
  val modulus: Double?,
  val modulusOverflowed: Boolean,
)

/** Immutable report returned by opt-in `ImplicitOdeSolver.diagnoseSpectralStiffness`. */
class SpectralStiffnessReport(
  val t: Double,
  val stepSize: Double,
  val matrixOrder: Int,
  val indicator: StiffnessIndicator,
  eigenvalues: List<ScaledEigenvalueEntry>,
  val minRealPart: Double,
  val maxRealPart: Double,
  val minScaledRealPart: Double?,
  val maxScaledRealPart: Double?,
  val maxModulus: Double?,
  val minPositiveModulus: Double?,
  val stiffnessRatio: RatioValue,
  val exceedsExplicitRealAxisReference: Boolean,
  val note: String,
) {
  /** Immutable defensive copy of all Schur block eigenvalue entries. */
  val eigenvalues: List<ScaledEigenvalueEntry> = eigenvalues.toList()
}

/** Immutable solution bundle returned by [ImplicitOdeSolver.solve] and [ImplicitOdeSolver.solveFixed]. */
data class ImplicitOdeSolution(
  val finalState: OdeState,
  val stats: ImplicitOdeStats,
  val trajectory: OdeTrajectory?,
  val stiffnessSummary: StiffnessSummary,
)

// ---------------------------------------------------------------------------
// Internal mutable counters, validation, and overflow-safe scaling helpers
// ---------------------------------------------------------------------------

internal class ImplicitRunCounters {
  var attemptedSteps: Long = 0L
  var acceptedSteps: Int = 0
  var rejectedErrorSteps: Int = 0
  var rejectedNewtonSteps: Int = 0
  var rejectedLinearSteps: Int = 0
  var rejectedEstimatorSteps: Int = 0
  var rhsEvaluations: Long = 0L
  var jacobianEvaluations: Long = 0L
  var luFactorizations: Long = 0L
  var linearSolves: Long = 0L
  var totalNewtonIterations: Long = 0L
  var maxNewtonIterationsInStage: Int = 0
  var lineSearchBacktracks: Long = 0L
  var initialStepSizeUsed: Double? = null
  var lastStepSize: Double? = null
  var minAcceptedStepSize: Double? = null
  var maxAcceptedStepSize: Double? = null
  var finalStepWasShortPinned: Boolean = false
  var lastEstimatedErrorNorm: Double? = null
  var maxObservedConditionEstimateInf: RatioValue? = null
  var maxObservedLinearBackwardError: RatioValue? = null
  var maxStepTimesJacNormInf: RatioValue = RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
  var hasStepTimesJacNorm: Boolean = false

  fun recordNewtonIteration(stageIterationNumber: Int) {
    totalNewtonIterations++
    if (stageIterationNumber > maxNewtonIterationsInStage) {
      maxNewtonIterationsInStage = stageIterationNumber
    }
  }

  fun recordAcceptedStep(stepSize: Double, minConfiguredStepSize: Double, errorNorm: Double?) {
    acceptedSteps++
    if (initialStepSizeUsed == null) initialStepSizeUsed = stepSize
    lastStepSize = stepSize
    minAcceptedStepSize = minAcceptedStepSize?.let { minOf(it, stepSize) } ?: stepSize
    maxAcceptedStepSize = maxAcceptedStepSize?.let { maxOf(it, stepSize) } ?: stepSize
    if (errorNorm != null) lastEstimatedErrorNorm = errorNorm
    finalStepWasShortPinned = stepSize < minConfiguredStepSize
  }

  fun recordConditionEstimate(estimate: ConditionEstimate) {
    maxObservedConditionEstimateInf = updateMaxRatio(maxObservedConditionEstimateInf, estimate.value)
  }

  fun recordBackwardError(backwardError: RatioValue) {
    maxObservedLinearBackwardError = updateMaxRatio(maxObservedLinearBackwardError, backwardError)
  }

  fun recordStepTimesJacNorm(absH: Double, jacNormInf: Double) {
    val prod = absH * jacNormInf
    val next = if (prod.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(prod))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
    maxStepTimesJacNormInf = if (!hasStepTimesJacNorm) {
      hasStepTimesJacNorm = true
      next
    } else {
      updateMaxRatio(maxStepTimesJacNormInf, next)
    }
  }

  fun snapshot(): ImplicitOdeStats = ImplicitOdeStats(
    attemptedSteps = attemptedSteps,
    acceptedSteps = acceptedSteps,
    rejectedErrorSteps = rejectedErrorSteps,
    rejectedNewtonSteps = rejectedNewtonSteps,
    rejectedLinearSteps = rejectedLinearSteps,
    rejectedEstimatorSteps = rejectedEstimatorSteps,
    rhsEvaluations = rhsEvaluations,
    jacobianEvaluations = jacobianEvaluations,
    luFactorizations = luFactorizations,
    linearSolves = linearSolves,
    totalNewtonIterations = totalNewtonIterations,
    maxNewtonIterationsInStage = maxNewtonIterationsInStage,
    lineSearchBacktracks = lineSearchBacktracks,
    initialStepSizeUsed = initialStepSizeUsed,
    lastStepSize = lastStepSize,
    minAcceptedStepSize = minAcceptedStepSize,
    maxAcceptedStepSize = maxAcceptedStepSize,
    finalStepWasShortPinned = finalStepWasShortPinned,
    lastEstimatedErrorNorm = lastEstimatedErrorNorm,
    maxObservedConditionEstimateInf = maxObservedConditionEstimateInf,
    maxObservedLinearBackwardError = maxObservedLinearBackwardError,
  )

  fun buildStiffnessSummary(): StiffnessSummary {
    val cond = maxObservedConditionEstimateInf ?: RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
    val hNorm = maxStepTimesJacNormInf
    if (jacobianEvaluations == 0L || !hasStepTimesJacNorm) {
      return StiffnessSummary(
        indicator = StiffnessIndicator.INDETERMINATE,
        maxAbsStepTimesJacobianNormInf = hNorm,
        maxObservedConditionEstimateInf = cond,
        totalErrorRejections = rejectedErrorSteps,
        totalNewtonRejections = rejectedNewtonSteps,
        note = "No Jacobian evaluated; stiffness could not be assessed.",
      )
    }
    val largeHNorm = when (hNorm) {
      is RatioValue.Defined -> hNorm.value > 10.0
      is RatioValue.Undefined -> hNorm.reason == UndefinedRatioReason.OVERFLOW
    }
    return if (largeHNorm || rejectedErrorSteps >= 5) {
      StiffnessSummary(
        indicator = StiffnessIndicator.HEURISTIC_INDICATOR,
        maxAbsStepTimesJacobianNormInf = hNorm,
        maxObservedConditionEstimateInf = cond,
        totalErrorRejections = rejectedErrorSteps,
        totalNewtonRejections = rejectedNewtonSteps,
        note = "Heuristic indicator only (large |h|·‖J‖_∞ or repeated error rejections); not a universal proof of stiffness. Use diagnoseSpectralStiffness for modal inspection.",
      )
    } else {
      StiffnessSummary(
        indicator = StiffnessIndicator.NO_INDICATOR,
        maxAbsStepTimesJacobianNormInf = hNorm,
        maxObservedConditionEstimateInf = cond,
        totalErrorRejections = rejectedErrorSteps,
        totalNewtonRejections = rejectedNewtonSteps,
        note = "No heuristic stiffness indicator triggered during integration.",
      )
    }
  }

  private fun updateMaxRatio(current: RatioValue?, candidate: RatioValue): RatioValue {
    if (current == null) return candidate
    if (current is RatioValue.Undefined && current.reason == UndefinedRatioReason.OVERFLOW) return current
    if (candidate is RatioValue.Undefined && candidate.reason == UndefinedRatioReason.OVERFLOW) return candidate
    return when {
      current is RatioValue.Defined && candidate is RatioValue.Defined ->
        if (candidate.value > current.value) candidate else current
      candidate is RatioValue.Defined -> candidate
      else -> current
    }
  }
}

internal fun validateJacobianConfig(
  dimension: Int,
  jacobian: OdeJacobian?,
  jacConfig: JacobianConfig,
): ImplicitOdeFailure? {
  if (jacConfig.maxDimension < 1 || jacConfig.maxDimension > JacobianConfig.HARD_MAX_DIMENSION) {
    return ImplicitOdeFailure.InvalidInput(
      "jacobian.maxDimension (${jacConfig.maxDimension}) must be in [1, ${JacobianConfig.HARD_MAX_DIMENSION}]",
    )
  }
  if (dimension > jacConfig.maxDimension) {
    return ImplicitOdeFailure.DimensionMismatch(
      "System dimension ($dimension) exceeds jacobian.maxDimension (${jacConfig.maxDimension})",
    )
  }
  if (jacConfig.strategy == JacobianStrategy.ANALYTIC && jacobian == null) {
    return ImplicitOdeFailure.InvalidInput("JacobianStrategy.ANALYTIC requires a non-null OdeJacobian")
  }
  if (!jacConfig.typicalScale.isFinite() || jacConfig.typicalScale <= 0.0) {
    return ImplicitOdeFailure.InvalidTolerance(
      "jacobian.typicalScale",
      jacConfig.typicalScale,
      "typicalScale must be finite and > 0.0",
    )
  }
  val compScales = jacConfig.copyComponentScales()
  if (compScales != null) {
    if (compScales.size != dimension) {
      return ImplicitOdeFailure.DimensionMismatch(
        "jacobian.componentScales length (${compScales.size}) must equal state dimension ($dimension)",
      )
    }
    for (i in compScales.indices) {
      val s = compScales[i]
      if (!s.isFinite() || s <= 0.0) {
        return ImplicitOdeFailure.InvalidTolerance(
          "jacobian.componentScales[$i]",
          s,
          "All componentScales entries must be finite and > 0.0",
        )
      }
    }
  }
  val fdFactor = jacConfig.finiteDifferenceFactor
  if (fdFactor != null && (!fdFactor.isFinite() || fdFactor <= 0.0 || fdFactor > 0.5)) {
    return ImplicitOdeFailure.InvalidTolerance(
      "jacobian.finiteDifferenceFactor",
      fdFactor,
      "finiteDifferenceFactor must be finite and in (0.0, 0.5]",
    )
  }
  if (jacConfig.maxStepsPerJacobian < 1) {
    return ImplicitOdeFailure.InvalidInput("jacobian.maxStepsPerJacobian must be >= 1, got ${jacConfig.maxStepsPerJacobian}")
  }
  val rateThresh = jacConfig.refreshConvergenceRateThreshold
  if (!rateThresh.isFinite() || rateThresh <= 0.0 || rateThresh >= 1.0) {
    return ImplicitOdeFailure.InvalidTolerance(
      "jacobian.refreshConvergenceRateThreshold",
      rateThresh,
      "refreshConvergenceRateThreshold must be finite and in (0.0, 1.0)",
    )
  }
  return null
}

internal fun validateImplicitConfig(
  t0: Double,
  y0: DoubleArray,
  tEnd: Double,
  jacobian: OdeJacobian?,
  config: ImplicitOdeConfig,
): ImplicitOdeFailure? {
  if (!t0.isFinite()) return ImplicitOdeFailure.NonFiniteInput("t0 must be finite, got $t0")
  if (!tEnd.isFinite()) return ImplicitOdeFailure.NonFiniteInput("tEnd must be finite, got $tEnd")
  if (y0.isEmpty()) return ImplicitOdeFailure.InvalidInput("y0 must not be empty")
  for (i in y0.indices) {
    if (!y0[i].isFinite()) return ImplicitOdeFailure.NonFiniteInput("y0[$i] must be finite, got ${y0[i]}")
  }
  val n = y0.size

  validateJacobianConfig(n, jacobian, config.jacobian)?.let { return it }

  if (!config.absTol.isFinite() || config.absTol < 0.0) {
    return ImplicitOdeFailure.InvalidTolerance("absTol", config.absTol, "absTol must be finite and >= 0.0")
  }
  if (!config.relTol.isFinite() || config.relTol < 0.0) {
    return ImplicitOdeFailure.InvalidTolerance("relTol", config.relTol, "relTol must be finite and >= 0.0")
  }
  val compAbs = config.copyComponentAbsTols()
  if (compAbs != null) {
    if (compAbs.size != n) {
      return ImplicitOdeFailure.DimensionMismatch(
        "componentAbsTols length (${compAbs.size}) must equal state dimension ($n)",
      )
    }
    var anyPositive = false
    for (i in compAbs.indices) {
      val a = compAbs[i]
      if (!a.isFinite() || a < 0.0) {
        return ImplicitOdeFailure.InvalidTolerance(
          "componentAbsTols[$i]",
          a,
          "All componentAbsTols entries must be finite and >= 0.0",
        )
      }
      if (a > 0.0) anyPositive = true
    }
    if (!anyPositive && config.relTol == 0.0) {
      return ImplicitOdeFailure.InvalidTolerance(
        "relTol",
        config.relTol,
        "At least one tolerance (componentAbsTols or relTol) must be > 0.0",
      )
    }
  } else if (config.absTol == 0.0 && config.relTol == 0.0) {
    return ImplicitOdeFailure.InvalidTolerance(
      "absTol",
      config.absTol,
      "At least one of absTol or relTol must be > 0.0",
    )
  }

  if (!config.minStepSize.isFinite() || config.minStepSize < 0.0) {
    return ImplicitOdeFailure.InvalidInput("minStepSize must be finite and >= 0.0, got ${config.minStepSize}")
  }
  if (config.maxStepSize.isNaN() || config.maxStepSize <= 0.0) {
    return ImplicitOdeFailure.InvalidInput("maxStepSize must be > 0.0 (or +Infinity), got ${config.maxStepSize}")
  }
  if (config.minStepSize > config.maxStepSize) {
    return ImplicitOdeFailure.InvalidInput(
      "minStepSize (${config.minStepSize}) must be <= maxStepSize (${config.maxStepSize})",
    )
  }
  val initH = config.initialStepSize
  if (initH != null) {
    if (!initH.isFinite() || initH <= 0.0) {
      return ImplicitOdeFailure.InvalidInput("initialStepSize must be finite and > 0.0, got $initH")
    }
    if (initH < config.minStepSize || initH > config.maxStepSize) {
      return ImplicitOdeFailure.InvalidInput(
        "initialStepSize ($initH) must lie in [minStepSize (${config.minStepSize}), maxStepSize (${config.maxStepSize})]",
      )
    }
  }

  if (config.maxSteps < 1) return ImplicitOdeFailure.InvalidInput("maxSteps must be >= 1, got ${config.maxSteps}")
  if (config.maxRhsEvaluations < 1L) {
    return ImplicitOdeFailure.InvalidInput("maxRhsEvaluations must be >= 1, got ${config.maxRhsEvaluations}")
  }
  if (config.maxJacobianEvaluations < 0L) {
    return ImplicitOdeFailure.InvalidInput("maxJacobianEvaluations must be >= 0, got ${config.maxJacobianEvaluations}")
  }
  if (config.maxLuFactorizations < 0L) {
    return ImplicitOdeFailure.InvalidInput("maxLuFactorizations must be >= 0, got ${config.maxLuFactorizations}")
  }
  if (config.maxLinearSolves < 0L) {
    return ImplicitOdeFailure.InvalidInput("maxLinearSolves must be >= 0, got ${config.maxLinearSolves}")
  }
  if (config.maxConsecutiveRejections < 1) {
    return ImplicitOdeFailure.InvalidInput("maxConsecutiveRejections must be >= 1, got ${config.maxConsecutiveRejections}")
  }

  if (!config.safetyFactor.isFinite() || config.safetyFactor <= 0.0 || config.safetyFactor >= 1.0) {
    return ImplicitOdeFailure.InvalidTolerance("safetyFactor", config.safetyFactor, "safetyFactor must be in (0.0, 1.0)")
  }
  if (!config.minScaleFactor.isFinite() || config.minScaleFactor <= 0.0 || config.minScaleFactor > 1.0) {
    return ImplicitOdeFailure.InvalidTolerance("minScaleFactor", config.minScaleFactor, "minScaleFactor must be in (0.0, 1.0]")
  }
  if (!config.maxScaleFactor.isFinite() || config.maxScaleFactor < 1.0) {
    return ImplicitOdeFailure.InvalidTolerance("maxScaleFactor", config.maxScaleFactor, "maxScaleFactor must be finite and >= 1.0")
  }
  if (!config.newtonFailureScaleFactor.isFinite() || config.newtonFailureScaleFactor <= 0.0 || config.newtonFailureScaleFactor >= 1.0) {
    return ImplicitOdeFailure.InvalidTolerance(
      "newtonFailureScaleFactor",
      config.newtonFailureScaleFactor,
      "newtonFailureScaleFactor must be in (0.0, 1.0)",
    )
  }

  val nc = config.newton
  if (nc.maxIterations < 1) return ImplicitOdeFailure.InvalidInput("newton.maxIterations must be >= 1, got ${nc.maxIterations}")
  if (!nc.toleranceFactor.isFinite() || nc.toleranceFactor <= 0.0 || nc.toleranceFactor >= 1.0) {
    return ImplicitOdeFailure.InvalidTolerance("newton.toleranceFactor", nc.toleranceFactor, "toleranceFactor must be in (0.0, 1.0)")
  }
  if (!nc.residualToleranceFactor.isFinite() || nc.residualToleranceFactor <= 0.0) {
    return ImplicitOdeFailure.InvalidTolerance(
      "newton.residualToleranceFactor",
      nc.residualToleranceFactor,
      "residualToleranceFactor must be finite and > 0.0",
    )
  }
  if (nc.maxBacktracks < 0 || nc.maxBacktracks > 20) {
    return ImplicitOdeFailure.InvalidInput("newton.maxBacktracks must be in [0, 20], got ${nc.maxBacktracks}")
  }
  if (!nc.armijoC1.isFinite() || nc.armijoC1 <= 0.0 || nc.armijoC1 >= 0.5) {
    return ImplicitOdeFailure.InvalidTolerance("newton.armijoC1", nc.armijoC1, "armijoC1 must be in (0.0, 0.5)")
  }
  if (!nc.divergenceRateThreshold.isFinite() || nc.divergenceRateThreshold <= 0.0) {
    return ImplicitOdeFailure.InvalidTolerance(
      "newton.divergenceRateThreshold",
      nc.divergenceRateThreshold,
      "divergenceRateThreshold must be finite and > 0.0",
    )
  }
  val pt = nc.pivotTolerance
  if (pt != null && (!pt.isFinite() || pt < 0.0)) {
    return ImplicitOdeFailure.InvalidTolerance("newton.pivotTolerance", pt, "pivotTolerance must be finite and >= 0.0")
  }
  return null
}

/** Canonicalizes every entry of [values] (`-0.0 → +0.0`) in place. */
internal fun canonicalizeInPlace(values: DoubleArray) {
  for (i in values.indices) {
    values[i] = MathTolerances.canonicalizeZero(values[i])
  }
}

/** Overflow-safe scaled RMS norm against a pre-frozen scale vector `sc`. */
internal fun scaledFrozenRms(vec: DoubleArray, frozenScale: DoubleArray, scaleRef: DoubleArray, config: ImplicitOdeConfig): Double {
  val n = vec.size
  if (n == 0) return 0.0
  var rMax = 0.0
  var ratios: DoubleArray? = null
  for (i in 0 until n) {
    val vAbs = abs(vec[i])
    if (!vAbs.isFinite()) return Double.POSITIVE_INFINITY
    val sc = frozenScale[i]
    val r = when {
      !sc.isFinite() -> {
        val ref = scaleRef[i]
        if (ref == 0.0) return Double.POSITIVE_INFINITY
        val q = (vAbs / ref) / (config.absTolAt(i) / ref + config.relTol)
        if (!q.isFinite()) return Double.POSITIVE_INFINITY else q
      }
      sc == 0.0 -> if (vAbs == 0.0) 0.0 else return Double.POSITIVE_INFINITY
      else -> {
        val q = vAbs / sc
        if (!q.isFinite()) return Double.POSITIVE_INFINITY else q
      }
    }
    if (r > rMax) rMax = r
    if (r > 0.0) {
      if (ratios == null) ratios = DoubleArray(n)
      ratios[i] = r
    }
  }
  if (rMax == 0.0) return 0.0
  if (!rMax.isFinite()) return Double.POSITIVE_INFINITY
  val arr = ratios ?: return 0.0
  var sumSq = 0.0
  for (i in 0 until n) {
    val s = arr[i] / rMax
    sumSq += s * s
  }
  val rms = rMax * sqrt(sumSq / n.toDouble())
  return if (rms.isFinite()) rms else Double.POSITIVE_INFINITY
}

/** Overflow-safe scaled norm (`SCALED_RMS` or `SCALED_INF`) supporting scalar or per-component `absTol`. */
internal fun scaledErrorNorm(
  y: DoubleArray,
  yNext: DoubleArray,
  err: DoubleArray,
  config: ImplicitOdeConfig,
): Double {
  val n = y.size
  if (n == 0) return 0.0
  // Reuse AdaptiveOdeSolver.scaledRmsErrorNorm directly when scalar absTol and SCALED_RMS are selected.
  if (config.errorNorm == ErrorControlNorm.SCALED_RMS && !config.hasComponentAbsTols) {
    return AdaptiveOdeSolver.scaledRmsErrorNorm(y, yNext, err, config.absTol, config.relTol)
  }
  var rMax = 0.0
  var ratios: DoubleArray? = null
  for (i in 0 until n) {
    val eAbs = abs(err[i])
    if (!eAbs.isFinite()) return Double.POSITIVE_INFINITY
    val yMax = max(abs(y[i]), abs(yNext[i]))
    val absTolI = config.absTolAt(i)
    val scale = absTolI + config.relTol * yMax
    val r = when {
      !scale.isFinite() -> {
        if (yMax == 0.0) return Double.POSITIVE_INFINITY
        val q = (eAbs / yMax) / (absTolI / yMax + config.relTol)
        if (!q.isFinite()) return Double.POSITIVE_INFINITY else q
      }
      scale == 0.0 -> if (eAbs == 0.0) 0.0 else return Double.POSITIVE_INFINITY
      else -> {
        val q = eAbs / scale
        if (!q.isFinite()) return Double.POSITIVE_INFINITY else q
      }
    }
    if (r > rMax) rMax = r
    if (config.errorNorm == ErrorControlNorm.SCALED_RMS && r > 0.0) {
      if (ratios == null) ratios = DoubleArray(n)
      ratios[i] = r
    }
  }
  if (config.errorNorm == ErrorControlNorm.SCALED_INF) {
    return if (rMax.isFinite()) rMax else Double.POSITIVE_INFINITY
  }
  if (rMax == 0.0) return 0.0
  if (!rMax.isFinite()) return Double.POSITIVE_INFINITY
  val arr = ratios ?: return 0.0
  var sumSq = 0.0
  for (i in 0 until n) {
    val s = arr[i] / rMax
    sumSq += s * s
  }
  val rms = rMax * sqrt(sumSq / n.toDouble())
  return if (rms.isFinite()) rms else Double.POSITIVE_INFINITY
}

/**
 * Computes `hRes(t) = 16 * ε * max(max(|t|, |tEnd|), 1.0)`.
 * Enforced strictly on non-pinned sub-interval steps.
 */
internal fun timeResolutionFloor(t: Double, tEnd: Double): Double =
  16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE * max(max(abs(t), abs(tEnd)), 1.0)
