package com.example.physics.math

/**
 * Scalar second-order ordinary differential equation `y'' = f(x, y, y')`.
 *
 * Pure Kotlin/JVM contract with zero Android or global mutable state dependencies.
 */
fun interface ScalarSecondOrderOde {
  fun evaluateSecondDerivative(x: Double, y: Double, yPrime: Double): Double
}

/**
 * Separated linear boundary condition `alpha * y + beta * y' = rhs`.
 *
 * Constructors never throw; validation runs inside [ShootingBvpSolver.solve] and returns typed
 * [ShootingFailure.InvalidInput] errors.
 */
sealed interface BvpBoundaryCondition {
  val alpha: Double
  val beta: Double
  val rhs: Double

  data class Dirichlet(val value: Double) : BvpBoundaryCondition {
    override val alpha: Double get() = 1.0
    override val beta: Double get() = 0.0
    override val rhs: Double get() = value
  }

  data class Neumann(val derivative: Double) : BvpBoundaryCondition {
    override val alpha: Double get() = 0.0
    override val beta: Double get() = 1.0
    override val rhs: Double get() = derivative
  }

  data class Robin(
    override val alpha: Double,
    override val beta: Double,
    override val rhs: Double,
  ) : BvpBoundaryCondition
}

/**
 * Scalar two-point boundary-value problem on `[xStart, xEnd]` (supports both forward
 * `xStart < xEnd` and backward `xStart > xEnd` integration directions).
 */
data class ScalarBvpProblem(
  val ode: ScalarSecondOrderOde,
  val xStart: Double,
  val xEnd: Double,
  val leftBoundary: BvpBoundaryCondition,
  val rightBoundary: BvpBoundaryCondition,
)

/** Compile-time exclusive start specification for single shooting. */
sealed interface ShootingStart {
  data class Guess(
    val initialParameter: Double,
    val initialStep: Double? = null,
  ) : ShootingStart

  data class Bracket(
    val low: Double,
    val high: Double,
  ) : ShootingStart
}

/**
 * IVP integration backend selection.
 *
 * The backend configuration is the single source of truth for `recordTrajectory` (and
 * `buildDenseOutput` for [AdaptiveDp54]).
 *
 * Unit limitation note for [AdaptiveDp54]:
 * [AdaptiveOdeConfig.absTol] is a single scalar applied identically (componentwise) to both
 * `state[0] = y` (units `[Y]`) and `state[1] = y'` (units `[Y]/[X]`). Its numerical meaning
 * depends on the chosen units of `x` and `y`; it is not a dimensionally unit-invariant physical
 * error bound. [Implicit] supports optional per-component `componentAbsTols`.
 */
sealed interface ShootingIvpBackend {
  data class AdaptiveDp54(
    val config: AdaptiveOdeConfig = AdaptiveOdeConfig(
      absTol = 1e-10,
      relTol = 1e-8,
      recordTrajectory = true,
      buildDenseOutput = true,
    ),
  ) : ShootingIvpBackend

  data class Implicit(
    val config: ImplicitOdeConfig = ImplicitOdeConfig(
      method = ImplicitMethod.TR_BDF2,
      absTol = 1e-9,
      relTol = 1e-7,
      recordTrajectory = true,
    ),
  ) : ShootingIvpBackend
}

/**
 * Non-throwing configuration for [ShootingBvpSolver.solve].
 *
 * Parameter bounds default to unbounded (`-Infinity` to `+Infinity`), with explicit IEEE-754
 * finite-value and overflow checks on every generated candidate, start state, residual, and step.
 */
data class ShootingBvpConfig(
  val residualAbsTol: Double = 1e-7,
  val residualRelTol: Double = 1e-6,
  val parameterLowerBound: Double = Double.NEGATIVE_INFINITY,
  val parameterUpperBound: Double = Double.POSITIVE_INFINITY,
  val maxIterations: Int = 50,
  val maxShots: Int = 80,
  val maxRecoveryHalvings: Int = 12,
  val initialProbeScale: Double = 0.1,
  val maxSecantStepMagnitude: Double? = null,
  val retainBestTrajectory: Boolean = false,
  val verifyResidualRefinement: Boolean = false,
  val refinementToleranceFactor: Double = 0.1,
  val largeDerivativeWarningThreshold: Double = 1e6,
  val highSensitivityWarningThreshold: Double = 1e6,
  val lowSensitivityWarningThreshold: Double = 1e-12,
  val isCancelled: (() -> Boolean)? = null,
)

enum class ShootingBackendKind {
  ADAPTIVE_DP54,
  IMPLICIT,
}

/**
 * Left-boundary parameterization selected via the dimensionless pivot rule
 * `ln(|alpha_a|) + ln(L) >= ln(|beta_a|)` where `L = |xEnd - xStart|`.
 *
 * This pivot rule is dimensionless relative to the interval length `L`, but does not guarantee
 * optimal conditioning for the full BVP or capture boundary layers much smaller than `L`.
 */
enum class ShootingParameterization {
  /** `s = y'(xStart)`, `y(xStart) = (rhs_a - beta_a * s) / alpha_a`. */
  SOLVE_FOR_DERIVATIVE,

  /** `s = y(xStart)`, `y'(xStart) = (rhs_a - alpha_a * s) / beta_a`. */
  SOLVE_FOR_VALUE,
}

enum class ShootingShotKind {
  BRACKET_LOW,
  BRACKET_HIGH,
  INITIAL_GUESS,
  INITIAL_PROBE,
  SECANT,
  BISECTION,
  RECOVERY_HALVE_TOWARD_ANCHOR,
  RECOVERY_HALVE_TOWARD_OPPOSITE,
  REFINEMENT_CHECK,
}

enum class ShootingShotOutcome {
  /** Residual is finite and satisfies `|R(s)| <= tol_eff(s)`. */
  CONVERGED,

  /** Residual is finite and exceeds `tol_eff(s)` (also used if a refinement shot exceeds its tolerance). */
  ACCEPTED_INTERIOR,

  /** Backend IVP solver returned an error. */
  FAILED_IVP,

  /** Left-boundary state reconstruction overflowed or produced a non-finite terminal state. */
  FAILED_NON_FINITE_STATE,

  /** Terminal residual or effective tolerance was non-finite / unrepresentable (fail-closed). */
  FAILED_NON_FINITE_RESIDUAL,

  /** Cancelled mid-shot by the backend solver. */
  CANCELLED,
}

enum class ShootingLimitKind {
  MAX_SHOTS,
  MAX_ITERATIONS,
}

enum class InitialEndpointRole {
  INITIAL_GUESS,
  INITIAL_PROBE,
  BRACKET_LOW,
  BRACKET_HIGH,
}

enum class ShootingBoundSide {
  LOWER,
  UPPER,
}

enum class ShootingInvalidInputKind {
  NON_FINITE_INTERVAL,
  ZERO_INTERVAL_SPAN,
  DEGENERATE_LEFT_BOUNDARY,
  DEGENERATE_RIGHT_BOUNDARY,
  NON_FINITE_BOUNDARY_COEFFICIENT,
  INVALID_PARAMETER_BOUNDS,
  INVALID_BRACKET,
  INVALID_INITIAL_GUESS,
  INVALID_INITIAL_STEP,
  INVALID_TOLERANCE,
  INVALID_CONFIG_LIMIT,
  INVALID_BACKEND_CONFIG,
}

enum class ShootingTerminationReason {
  CONVERGED_RESIDUAL,
  CONVERGED_RESIDUAL_WITH_REFINEMENT,
  CONVERGED_RESIDUAL_REFINEMENT_SKIPPED_AT_FLOOR,
}

enum class SensitivityStatus {
  AVAILABLE,
  INSUFFICIENT_SHOTS,
  ZERO_PARAMETER_DIFFERENCE,
  ZERO_RESIDUAL_DIFFERENCE,
  NON_FINITE_OR_OVERFLOW,
}

enum class ResidualRefinementStatus {
  NOT_REQUESTED,
  PASSED,
  FAILED_TOLERANCE,
  FAILED_INTEGRATION,
  SKIPPED_AT_FLOOR,
  CANCELLED,
}

enum class ShootingWarning {
  /** Local terminal IVP scale heuristic exceeded `tol_eff` (not a global error bound). */
  TERMINAL_IVP_SCALE_EXCEEDS_RESIDUAL_TOL,

  /** Raw derivative `|dR/ds|` exceeded threshold (scale-dependent; not proof of poor conditioning). */
  LARGE_RAW_DERIVATIVE,

  /** Dimensionless normalized sensitivity `kappa_rel` exceeded threshold or overflowed. */
  HIGH_NORMALIZED_SENSITIVITY,

  /** Zero residual difference or tiny dimensionless normalized sensitivity. */
  NEAR_ZERO_SENSITIVITY,

  /** Finite-difference sensitivity could not be evaluated due to overflow or zero `ds`. */
  SENSITIVITY_UNAVAILABLE_NON_FINITE,

  /** Opt-in refinement check skipped because backend tolerances are already at the numeric floor. */
  REFINEMENT_SKIPPED_AT_FLOOR,
}

sealed interface ShootingIvpFailure {
  data class Adaptive(val failure: AnalysisFailure) : ShootingIvpFailure
  data class Implicit(val failure: ImplicitOdeFailure) : ShootingIvpFailure
}

data class ShootingShotRecord(
  val shotIndex: Int,
  val parameter: Double,
  val kind: ShootingShotKind,
  val outcome: ShootingShotOutcome,
  val residual: Double?,
  val effectiveTolerance: Double?,
  val normalizedResidual: RatioValue?,
  val endState: OdeState?,
  val ivpStats: OdeStats?,
  val ivpFailure: ShootingIvpFailure?,
  val detail: String? = null,
)

/** Lightweight endpoint snapshot with no retained trajectory or dense output. */
data class ShootingBracketEndpoint(
  val parameter: Double,
  val residual: Double,
  val effectiveTolerance: Double?,
  val endState: OdeState,
)

data class ShootingBracketSnapshot(
  val low: ShootingBracketEndpoint,
  val high: ShootingBracketEndpoint,
)

data class BvpCandidate(
  val parameter: Double,
  val residual: Double,
  val effectiveTolerance: Double?,
  val normalizedResidual: RatioValue?,
  val startState: OdeState,
  val endState: OdeState,
  val ivpStats: OdeStats,
  val implicitStats: ImplicitOdeStats?,
  val trajectory: OdeTrajectory?,
  val denseOutput: OdeDenseOutput?,
)

data class ShootingSensitivityDiagnostic(
  val status: SensitivityStatus,
  val referenceParameter: Double?,
  val finalParameter: Double?,
  val parameterDifference: Double?,
  val residualDifference: Double?,
  val secantDerivative: RatioValue?,
  val normalizedSensitivity: RatioValue?,
  val estimatedParameterShiftAtTol: RatioValue?,
  val boundaryScale: Double?,
)

/**
 * Diagnostics for the optional single-shot residual-refinement check.
 *
 * Note on [tightenedAbsTol] for [ShootingIvpBackend.Implicit]:
 * - [tightenedAbsTol] reports the tightened scalar `absTol` configuration field only.
 * - When `ImplicitOdeConfig.componentAbsTols` is supplied ([ImplicitOdeConfig.hasComponentAbsTols]
 *   is `true`), this scalar is **not** the effective absolute tolerance for each component.
 * - Each entry of `componentAbsTols` is independently tightened and passed to the implicit
 *   refinement backend during integration.
 * - This diagnostic does not expose those individual tightened per-component values; that is an
 *   observability limitation only, not a numerical refinement defect.
 */
data class ResidualRefinementCheck(
  val status: ResidualRefinementStatus,
  val refinedResidual: Double?,
  val refinedTolerance: Double?,
  val residualDelta: Double?,
  val normalizedRefinedResidual: RatioValue?,
  val normalizedDrift: RatioValue?,
  val tightenedAbsTol: Double?,
  val tightenedRelTol: Double?,
  val ivpFailure: ShootingIvpFailure?,
)

/**
 * Immutable diagnostics summary for a shooting run.
 *
 * Invariant: `totalShots == shotHistory.size`.
 * Pre-shot cancellation returns immediately without adding a shot record; mid-shot cancellation
 * on [ShootingIvpBackend.Implicit] appends a [ShootingShotOutcome.CANCELLED] record.
 */
class ShootingDiagnostics(
  val backend: ShootingBackendKind,
  val parameterization: ShootingParameterization,
  val terminationReason: ShootingTerminationReason?,
  val iterationsPerformed: Int,
  val totalShots: Int,
  val validShots: Int,
  val failedShots: Int,
  val recoveryShots: Int,
  val terminalToleranceScaleRatio: RatioValue?,
  val sensitivity: ShootingSensitivityDiagnostic,
  val refinementCheck: ResidualRefinementCheck,
  val activeBracket: ShootingBracketSnapshot?,
  warnings: Set<ShootingWarning>,
  shotHistory: List<ShootingShotRecord>,
) {
  val warnings: Set<ShootingWarning> = warnings.toSet()
  val shotHistory: List<ShootingShotRecord> = shotHistory.toList()
}

data class BvpSolution(
  val candidate: BvpCandidate,
  val diagnostics: ShootingDiagnostics,
)

sealed interface ShootingFailure {
  data class InvalidInput(
    val reason: ShootingInvalidInputKind,
    val detail: String,
  ) : ShootingFailure

  data class InitialEndpointFailed(
    val endpointRole: InitialEndpointRole,
    val parameter: Double,
    val shotOutcome: ShootingShotOutcome,
    val ivpFailure: ShootingIvpFailure?,
    val bestCandidate: BvpCandidate?,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class BracketNotSignChanging(
    val lowEndpoint: ShootingBracketEndpoint,
    val highEndpoint: ShootingBracketEndpoint,
    val bestCandidate: BvpCandidate,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class BracketCollapsed(
    val bracket: ShootingBracketSnapshot,
    val bestCandidate: BvpCandidate,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class ZeroSensitivity(
    val previousParameter: Double,
    val currentParameter: Double,
    val commonResidual: Double,
    val bestCandidate: BvpCandidate,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class ParameterBoundsExhausted(
    val attemptedParameter: Double,
    val boundSide: ShootingBoundSide,
    val bestCandidate: BvpCandidate,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class UnrepresentableStep(
    val fromParameter: Double,
    val bestCandidate: BvpCandidate,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class ShotRecoveryExhausted(
    val failedParameter: Double,
    val lastShotOutcome: ShootingShotOutcome,
    val lastIvpFailure: ShootingIvpFailure?,
    val recoveriesAttempted: Int,
    val bestCandidate: BvpCandidate,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class LimitExceeded(
    val limitKind: ShootingLimitKind,
    val observed: Int,
    val limit: Int,
    val bestCandidate: BvpCandidate?,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class RefinementCheckFailed(
    val primaryCandidate: BvpCandidate,
    val refinementCheck: ResidualRefinementCheck,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure

  data class Cancelled(
    val bestCandidate: BvpCandidate?,
    val diagnostics: ShootingDiagnostics,
    val detail: String,
  ) : ShootingFailure
}

sealed interface ShootingResult<out T> {
  data class Ok<T>(val value: T) : ShootingResult<T>
  data class Err(val failure: ShootingFailure) : ShootingResult<Nothing>
}
