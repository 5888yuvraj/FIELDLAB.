package com.example.physics.complexsystems

/**
 * Explicit realism & numerical tier for [ComplexSystemsEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-I`**
 * (`Nonlinear dynamics and complex systems`, `A127–A135`, grouped outline per `DQI-002` —
 * no fabricated individual A concept IDs).
 */
enum class ComplexSystemsModelTier(val label: String) {
  FRACTAL_BOX_COUNTING("Finite-scale log-log box-counting dimension estimate (not asymptotic Hausdorff proof)"),
  POWER_LAW_MLE("Clauset–Shalizi–Newman continuous tail MLE power-law exponent estimate"),
  KURAMOTO_ODE("Adaptive Dormand–Prince 5(4) all-to-all Kuramoto coupled phase-oscillator simulation"),
  GRAPH_COMBINATORIAL("Exact finite unweighted undirected graph topology & BFS distance metrics"),
  GRAPH_SPECTRAL("Graph Laplacian eigenspectrum via EF-4 SymmetricEigenSolver"),
}

/** Typed failure reasons for [ComplexSystemsEngine]. */
sealed class ComplexSystemsFailure(val message: String) {
  class InvalidInput(message: String) : ComplexSystemsFailure(message)
  class LimitExceeded(message: String) : ComplexSystemsFailure(message)
  class NumericalFailure(message: String) : ComplexSystemsFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-18 conventions. */
sealed class ComplexSystemsResult<out T> {
  data class Ok<T>(val value: T) : ComplexSystemsResult<T>()
  data class Err(val failure: ComplexSystemsFailure) : ComplexSystemsResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("ComplexSystemsResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** 2D point-cloud box-counting fractal dimension estimate. */
data class FractalDimensionResult(
  val tier: ComplexSystemsModelTier,
  val estimatedDimension: Double,
  val slopeStdErr: Double,
  val rSquared: Double,
  val gridCounts: IntArray,
  val boxCounts: IntArray,
  val caveat: String,
) {
  override fun equals(other: Any?): Boolean =
    other is FractalDimensionResult &&
      estimatedDimension == other.estimatedDimension &&
      gridCounts.contentEquals(other.gridCounts) &&
      boxCounts.contentEquals(other.boxCounts)
  override fun hashCode(): Int = 31 * estimatedDimension.hashCode() + boxCounts.contentHashCode()
}

/** Continuous power-law MLE fit `p(x) ~ x^{-α}` for `x >= xMin`. */
data class PowerLawFitResult(
  val tier: ComplexSystemsModelTier,
  val xMin: Double,
  val tailSampleCount: Int,
  val alphaMle: Double,
  val standardError: Double,
)

/** Kuramoto coupled-oscillator simulation summary with order-parameter trajectory. */
class KuramotoSimulationResult internal constructor(
  val tier: ComplexSystemsModelTier,
  val oscillatorCount: Int,
  val couplingK: Double,
  private val timesData: DoubleArray,
  private val orderParameterRData: DoubleArray,
  private val meanPhasePsiData: DoubleArray,
  private val finalPhasesData: DoubleArray,
) {
  val sampleCount: Int get() = timesData.size
  val finalOrderParameterR: Double get() = orderParameterRData.last()
  fun copyTimes(): DoubleArray = timesData.copyOf()
  fun copyOrderParameters(): DoubleArray = orderParameterRData.copyOf()
  fun copyMeanPhases(): DoubleArray = meanPhasePsiData.copyOf()
  fun copyFinalPhases(): DoubleArray = finalPhasesData.copyOf()
}

/** Immutable simple undirected unweighted graph (`0..nodeCount-1`). */
class SimpleGraph private constructor(
  val nodeCount: Int,
  private val adjacency: Array<IntArray>,
  val edgeCount: Int,
) {
  fun degree(node: Int): Int = adjacency[node].size
  fun copyNeighbors(node: Int): IntArray = adjacency[node].copyOf()
  fun copyDegrees(): IntArray = IntArray(nodeCount) { adjacency[it].size }

  companion object {
    const val MAX_GRAPH_NODES: Int = 256

    fun fromEdges(nodeCount: Int, edges: Iterable<Pair<Int, Int>>): ComplexSystemsResult<SimpleGraph> {
      if (nodeCount < 1 || nodeCount > MAX_GRAPH_NODES) {
        return ComplexSystemsResult.Err(ComplexSystemsFailure.LimitExceeded("nodeCount must be in 1..$MAX_GRAPH_NODES, got $nodeCount"))
      }
      val adjSets = Array(nodeCount) { sortedSetOf<Int>() }
      var eCount = 0
      for ((u, v) in edges) {
        if (u !in 0 until nodeCount || v !in 0 until nodeCount) {
          return ComplexSystemsResult.Err(ComplexSystemsFailure.InvalidInput("Edge ($u, $v) out of range 0..${nodeCount - 1}"))
        }
        if (u == v) continue // ignore self-loops in simple graph
        if (adjSets[u].add(v)) {
          adjSets[v].add(u)
          eCount++
        }
      }
      val adj = Array(nodeCount) { i -> adjSets[i].toIntArray() }
      return ComplexSystemsResult.Ok(SimpleGraph(nodeCount, adj, eCount))
    }
  }
}

/** Summary of structural & spectral metrics for a [SimpleGraph]. */
class GraphMetricsResult internal constructor(
  val tier: ComplexSystemsModelTier,
  val nodeCount: Int,
  val edgeCount: Int,
  val averageDegree: Double,
  val density: Double,
  val averageLocalClustering: Double,
  val connectedComponents: Int,
  val averageShortestPathLength: Double?,
  val diameter: Int?,
  val algebraicConnectivityLambda2: Double,
  private val laplacianEigenvalues: DoubleArray,
) {
  fun copyLaplacianEigenvalues(): DoubleArray = laplacianEigenvalues.copyOf()
}
