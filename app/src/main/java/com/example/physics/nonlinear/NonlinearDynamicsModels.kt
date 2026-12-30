package com.example.physics.nonlinear

import com.example.physics.math.DenseMatrix

/**
 * Explicit realism & numerical tier for [NonlinearDynamicsEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-I`**
 * (`Nonlinear dynamics and complex systems`, `A121–A126`, grouped outline per `DQI-002` —
 * no fabricated individual A concept IDs).
 */
enum class NonlinearModelTier(val label: String) {
  DISCRETE_MAP_EXACT("Exact iterative discrete dynamical map (logistic, Hénon)"),
  JACOBIAN_LINEARIZATION("Central-difference Jacobian & linear fixed-point stability classification"),
  ADAPTIVE_CHAOTIC_FLOW("Adaptive Dormand–Prince 5(4) continuous nonlinear flow integration"),
  BENETTIN_LYAPUNOV_FINITE("Finite-time Benettin variational maximal Lyapunov exponent estimate"),
  POINCARE_INTERPOLATION("Linear hyperplane-crossing Poincaré section extraction"),
}

/** 2D linear fixed-point stability classification from Jacobian trace, determinant, and discriminant. */
enum class FixedPointType {
  STABLE_NODE,
  UNSTABLE_NODE,
  SADDLE,
  STABLE_SPIRAL,
  UNSTABLE_SPIRAL,
  CENTER_OR_MARGINAL,
  DEGENERATE,
}

/** Typed failure reasons for [NonlinearDynamicsEngine]. */
sealed class NonlinearFailure(val message: String) {
  class InvalidInput(message: String) : NonlinearFailure(message)
  class LimitExceeded(message: String) : NonlinearFailure(message)
  class ConvergenceFailure(message: String) : NonlinearFailure(message)
  class NumericalFailure(message: String) : NonlinearFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-18 engine conventions. */
sealed class NonlinearResult<out T> {
  data class Ok<T>(val value: T) : NonlinearResult<T>()
  data class Err(val failure: NonlinearFailure) : NonlinearResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("NonlinearResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Autonomous or non-autonomous continuous vector field `ẋ = f(t, x)`. */
fun interface DynamicalSystem {
  fun derivative(t: Double, state: DoubleArray): DoubleArray
}

/** 2D fixed-point classification summary from Jacobian `J(x*)`. */
class FixedPointAnalysis internal constructor(
  val tier: NonlinearModelTier,
  private val fixedPointData: DoubleArray,
  val residualNorm: Double,
  val jacobian: DenseMatrix,
  val trace: Double,
  val determinant: Double,
  val discriminant: Double,
  val type: FixedPointType,
) {
  fun copyFixedPoint(): DoubleArray = fixedPointData.copyOf()
}

/** Logistic-map orbit and exact derivative-based Lyapunov exponent summary. */
class LogisticMapResult internal constructor(
  val tier: NonlinearModelTier,
  val parameterR: Double,
  private val orbitData: DoubleArray,
  val lyapunovExponent: Double,
  val isChaoticEstimate: Boolean,
  val estimatedPeriod: Int?,
) {
  fun copyOrbit(): DoubleArray = orbitData.copyOf()
}

/** Bifurcation-diagram sample slice for a single parameter `r`. */
data class BifurcationSlice(
  val parameterR: Double,
  val sampledValues: DoubleArray,
) {
  override fun equals(other: Any?): Boolean =
    other is BifurcationSlice && parameterR == other.parameterR && sampledValues.contentEquals(other.sampledValues)
  override fun hashCode(): Int = 31 * parameterR.hashCode() + sampledValues.contentHashCode()
}

/** 2D Hénon-map orbit summary. */
class HenonOrbitResult internal constructor(
  val tier: NonlinearModelTier,
  val a: Double,
  val b: Double,
  private val xData: DoubleArray,
  private val yData: DoubleArray,
  val diverged: Boolean,
) {
  val size: Int get() = xData.size
  fun copyX(): DoubleArray = xData.copyOf()
  fun copyY(): DoubleArray = yData.copyOf()
}

/** Continuous-time phase-space trajectory with defensive accessors. */
class PhaseTrajectory internal constructor(
  val tier: NonlinearModelTier,
  val systemName: String,
  val dimension: Int,
  private val timesData: DoubleArray,
  private val statesData: Array<DoubleArray>,
  val acceptedSteps: Int,
) {
  val sampleCount: Int get() = timesData.size
  fun copyTimes(): DoubleArray = timesData.copyOf()
  fun copyStateAt(index: Int): DoubleArray = statesData[index].copyOf()
}

/** Finite-time maximal Lyapunov exponent estimate via Benettin tangent-space renormalization. */
data class LyapunovEstimateResult(
  val tier: NonlinearModelTier,
  val systemName: String,
  val maximalExponent: Double,
  val totalIntegrationTime: Double,
  val renormalizationCount: Int,
  val isChaoticEstimate: Boolean,
  val caveat: String,
)

/** Interpolated Poincaré-section crossings on hyperplane `x[coordIndex] = sectionValue`. */
class PoincareSectionResult internal constructor(
  val tier: NonlinearModelTier,
  val coordIndex: Int,
  val sectionValue: Double,
  private val crossingTimesData: DoubleArray,
  private val crossingsData: Array<DoubleArray>,
) {
  val crossingCount: Int get() = crossingTimesData.size
  fun copyCrossingTimes(): DoubleArray = crossingTimesData.copyOf()
  fun copyCrossingAt(index: Int): DoubleArray = crossingsData[index].copyOf()
}
