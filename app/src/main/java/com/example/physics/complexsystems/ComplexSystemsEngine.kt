package com.example.physics.complexsystems

import com.example.physics.foundations.SeededRng
import com.example.physics.foundations.StochasticAndStatsEngine
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.DenseMatrix
import com.example.physics.math.EigenResult
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.OdeSystem
import com.example.physics.math.SymmetricEigenSolver
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM complex systems engine (`Branch A`, group **`A-I`**, `A127–A135`,
 * grouped outline per `DQI-002` — no fabricated individual A concept IDs).
 *
 * Covers:
 * - Box-counting fractal dimension & benchmark generators (Cantor set, Sierpiński triangle).
 * - Continuous power-law tail MLE (`α̂ = 1 + n / Σ ln(x_i / x_min)`).
 * - All-to-all Kuramoto phase-oscillator synchronization (`r e^{iψ}`, `K_c = 2/(π g(0))`).
 * - Simple undirected graph metrics, Erdős–Rényi & Barabási–Albert seeded generators, and
 *   Laplacian spectral algebraic connectivity (`λ₂`) via EF-4 [SymmetricEigenSolver].
 *
 * Reuses EF-3 [SeededRng] & [StochasticAndStatsEngine.weightedLinearFit], EF-4 [DenseMatrix] &
 * [SymmetricEigenSolver], and EF-5 [AdaptiveOdeSolver].
 */
object ComplexSystemsEngine {
  const val MAX_KURAMOTO_OSCILLATORS: Int = 128
  const val MAX_GRAPH_NODES: Int = SimpleGraph.MAX_GRAPH_NODES

  // ---- Fractals & scaling laws (A127–A129) ----

  /** Generates points on the level-[depth] middle-third Cantor set embedded on `y = 0` (`D = ln 2 / ln 3`). */
  fun generateCantorSetPoints(depth: Int): ComplexSystemsResult<Pair<DoubleArray, DoubleArray>> {
    if (depth < 0 || depth > 12) {
      return errLimit("Cantor depth must be in 0..12 (at most 4096 intervals)")
    }
    var intervals = listOf(0.0 to 1.0)
    repeat(depth) {
      val next = ArrayList<Pair<Double, Double>>(intervals.size * 2)
      for ((a, b) in intervals) {
        val len = (b - a) / 3.0
        next.add(a to (a + len))
        next.add((b - len) to b)
      }
      intervals = next
    }
    val xs = DoubleArray(intervals.size) { i -> 0.5 * (intervals[i].first + intervals[i].second) }
    val ys = DoubleArray(intervals.size)
    return ComplexSystemsResult.Ok(xs to ys)
  }

  /** Seeded chaos-game sample on the Sierpiński triangle (`D = ln 3 / ln 2 ≈ 1.5850`). */
  fun generateSierpinskiPoints(numPoints: Int, seed: Long = 42L): ComplexSystemsResult<Pair<DoubleArray, DoubleArray>> {
    if (numPoints < 100 || numPoints > 50_000) return errLimit("numPoints must be in 100..50000")
    val rng = SeededRng(seed)
    val vx = doubleArrayOf(0.0, 1.0, 0.5)
    val vy = doubleArrayOf(0.0, 0.0, sqrt(3.0) * 0.5)
    var x = 0.25; var y = 0.25
    repeat(50) {
      val k = rng.nextInt(3)
      x = 0.5 * (x + vx[k]); y = 0.5 * (y + vy[k])
    }
    val xs = DoubleArray(numPoints)
    val ys = DoubleArray(numPoints)
    for (i in 0 until numPoints) {
      val k = rng.nextInt(3)
      x = 0.5 * (x + vx[k]); y = 0.5 * (y + vy[k])
      xs[i] = x; ys[i] = y
    }
    return ComplexSystemsResult.Ok(xs to ys)
  }

  /**
   * Estimates the 2D box-counting (Minkowski–Bouligand) dimension via log-log OLS slope
   * reusing EF-3 [StochasticAndStatsEngine.weightedLinearFit].
   */
  fun boxCountingDimension(
    xs: DoubleArray,
    ys: DoubleArray,
    gridResolutions: IntArray = intArrayOf(8, 16, 32, 64, 128),
  ): ComplexSystemsResult<FractalDimensionResult> {
    if (xs.size < 2 || xs.size != ys.size || xs.any { !it.isFinite() } || ys.any { !it.isFinite() }) {
      return errInvalid("Require equal-length finite point arrays with at least 2 points")
    }
    if (gridResolutions.size < 2 || gridResolutions.any { it < 2 || it > 2048 }) {
      return errInvalid("Require >= 2 grid resolutions in 2..2048")
    }
    var minX = xs[0]; var maxX = xs[0]; var minY = ys[0]; var maxY = ys[0]
    for (i in xs.indices) {
      if (xs[i] < minX) minX = xs[i]; if (xs[i] > maxX) maxX = xs[i]
      if (ys[i] < minY) minY = ys[i]; if (ys[i] > maxY) maxY = ys[i]
    }
    val span = max(maxX - minX, maxY - minY)
    if (span <= 0.0) return errInvalid("Degenerate point cloud with zero spatial span")
    val counts = IntArray(gridResolutions.size)
    for (gIdx in gridResolutions.indices) {
      val nGrid = gridResolutions[gIdx]
      val occupied = HashSet<Long>()
      for (i in xs.indices) {
        val ix = (((xs[i] - minX) / span) * nGrid).toInt().coerceIn(0, nGrid - 1)
        val iy = (((ys[i] - minY) / span) * nGrid).toInt().coerceIn(0, nGrid - 1)
        occupied.add((ix.toLong() shl 32) or (iy.toLong() and 0xffffffffL))
      }
      counts[gIdx] = occupied.size
    }
    val logInvEps = DoubleArray(gridResolutions.size) { ln(gridResolutions[it].toDouble()) }
    val logN = DoubleArray(gridResolutions.size) { ln(counts[it].toDouble()) }
    val sigma = DoubleArray(gridResolutions.size) { 1.0 }
    val fit = StochasticAndStatsEngine.weightedLinearFit(logInvEps, logN, sigma)
    return ComplexSystemsResult.Ok(
      FractalDimensionResult(
        ComplexSystemsModelTier.FRACTAL_BOX_COUNTING,
        fit.slope, fit.slopeStdErr, fit.rSquared,
        gridResolutions.copyOf(), counts,
        "Finite-scale box-counting estimate; sensitive to point sampling density and grid-resolution range",
      ),
    )
  }

  /** Continuous power-law tail MLE (Clauset–Shalizi–Newman): `α̂ = 1 + n / Σ ln(x_i / x_min)`. */
  fun fitPowerLawMle(samples: DoubleArray, xMin: Double): ComplexSystemsResult<PowerLawFitResult> {
    if (!xMin.isFinite() || xMin <= 0.0 || samples.any { !it.isFinite() }) {
      return errInvalid("Require finite samples and xMin > 0")
    }
    var n = 0
    var logSum = 0.0
    for (x in samples) {
      if (x >= xMin) {
        logSum += ln(x / xMin)
        n++
      }
    }
    if (n < 5 || logSum <= 0.0) {
      return errInvalid("Need at least 5 distinct tail samples >= xMin for power-law MLE")
    }
    val alpha = 1.0 + n.toDouble() / logSum
    val stdErr = (alpha - 1.0) / sqrt(n.toDouble())
    return ComplexSystemsResult.Ok(PowerLawFitResult(ComplexSystemsModelTier.POWER_LAW_MLE, xMin, n, alpha, stdErr))
  }

  // ---- Synchronization & coupled oscillators (A130–A132) ----

  /** Theoretical critical Kuramoto coupling `K_c = 2 / (π g(0))` for a symmetric unimodal frequency PDF. */
  fun kuramotoCriticalCoupling(frequencyPdfAtZero: Double): ComplexSystemsResult<Double> {
    if (!frequencyPdfAtZero.isFinite() || frequencyPdfAtZero <= 0.0) {
      return errInvalid("frequencyPdfAtZero g(0) must be finite and > 0")
    }
    return ComplexSystemsResult.Ok(2.0 / (PI * frequencyPdfAtZero))
  }

  /** Computes the Kuramoto complex order parameter `(r, ψ)` from phase array `θ`. */
  fun kuramotoOrderParameter(phases: DoubleArray): Pair<Double, Double> {
    var sumCos = 0.0
    var sumSin = 0.0
    for (theta in phases) {
      sumCos += cos(theta)
      sumSin += sin(theta)
    }
    val invN = 1.0 / phases.size.toDouble()
    val re = sumCos * invN
    val im = sumSin * invN
    return hypot(re, im) to atan2(im, re)
  }

  /** Integrates all-to-all Kuramoto phase oscillators `θ̇_i = ω_i + (K/N) Σ_j sin(θ_j - θ_i)` via EF-5 [AdaptiveOdeSolver]. */
  fun simulateKuramoto(
    naturalFrequencies: DoubleArray,
    initialPhases: DoubleArray,
    couplingK: Double,
    tEnd: Double,
    config: AdaptiveOdeConfig = AdaptiveOdeConfig(absTol = 1e-7, relTol = 1e-5),
  ): ComplexSystemsResult<KuramotoSimulationResult> {
    val n = naturalFrequencies.size
    if (n < 2 || n > MAX_KURAMOTO_OSCILLATORS) {
      return errLimit("Kuramoto oscillator count must be in 2..$MAX_KURAMOTO_OSCILLATORS, got $n")
    }
    if (initialPhases.size != n || !couplingK.isFinite() || couplingK < 0.0 || !tEnd.isFinite() || tEnd <= 0.0 ||
      naturalFrequencies.any { !it.isFinite() } || initialPhases.any { !it.isFinite() }
    ) {
      return errInvalid("Invalid Kuramoto parameters or mismatched array lengths")
    }
    val kOverN = couplingK / n.toDouble()
    val ode = OdeSystem { _, theta, out ->
      // O(N) exact rewrite via complex order parameter: (K/N) Σ sin(θ_j - θ_i) = K r sin(ψ - θ_i)
      var sc = 0.0; var ss = 0.0
      for (j in 0 until n) { sc += cos(theta[j]); ss += sin(theta[j]) }
      for (i in 0 until n) {
        val si = sin(theta[i]); val ci = cos(theta[i])
        out[i] = naturalFrequencies[i] + kOverN * (ss * ci - sc * si)
      }
    }
    val sol = when (val r = AdaptiveOdeSolver.solve(ode, 0.0, initialPhases, tEnd, config)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return errNumerical("Kuramoto ODE integration failed: ${r.failure}")
    }
    val traj = sol.trajectory ?: return errNumerical("Trajectory recording disabled")
    val m = traj.sampleCount
    val times = traj.copyTimes()
    val rs = DoubleArray(m)
    val psis = DoubleArray(m)
    for (k in 0 until m) {
      val (rVal, psiVal) = kuramotoOrderParameter(traj.stateAt(k).copyValues())
      rs[k] = rVal; psis[k] = psiVal
    }
    return ComplexSystemsResult.Ok(
      KuramotoSimulationResult(
        ComplexSystemsModelTier.KURAMOTO_ODE, n, couplingK, times, rs, psis,
        traj.stateAt(m - 1).copyValues(),
      ),
    )
  }

  // ---- Network physics & spectral graph Laplacian (A133–A135) ----

  /** Generates a seeded Erdős–Rényi random graph `G(n, p)`. */
  fun generateErdosRenyiGraph(nodeCount: Int, edgeProbability: Double, seed: Long = 101L): ComplexSystemsResult<SimpleGraph> {
    if (nodeCount < 1 || nodeCount > MAX_GRAPH_NODES) return errLimit("nodeCount must be in 1..$MAX_GRAPH_NODES")
    if (!edgeProbability.isFinite() || edgeProbability !in 0.0..1.0) return errInvalid("edgeProbability must be in [0, 1]")
    val rng = SeededRng(seed)
    val edges = mutableListOf<Pair<Int, Int>>()
    for (i in 0 until nodeCount) {
      for (j in i + 1 until nodeCount) {
        if (rng.nextDouble01() < edgeProbability) edges.add(i to j)
      }
    }
    return SimpleGraph.fromEdges(nodeCount, edges)
  }

  /** Generates a seeded Barabási–Albert preferential-attachment scale-free graph. */
  fun generateBarabasiAlbertGraph(
    nodeCount: Int,
    edgesPerNewNode: Int,
    seed: Long = 202L,
  ): ComplexSystemsResult<SimpleGraph> {
    if (nodeCount < 3 || nodeCount > MAX_GRAPH_NODES) return errLimit("nodeCount must be in 3..$MAX_GRAPH_NODES")
    if (edgesPerNewNode < 1 || edgesPerNewNode >= nodeCount) {
      return errInvalid("edgesPerNewNode must be in 1..${nodeCount - 1}")
    }
    val rng = SeededRng(seed)
    val m0 = edgesPerNewNode + 1
    val edges = mutableListOf<Pair<Int, Int>>()
    val stubs = mutableListOf<Int>()
    for (i in 0 until m0) {
      for (j in i + 1 until m0) {
        edges.add(i to j); stubs.add(i); stubs.add(j)
      }
    }
    for (newNode in m0 until nodeCount) {
      val chosen = linkedSetOf<Int>()
      var guard = 0
      while (chosen.size < edgesPerNewNode && guard < 10_000) {
        guard++
        val target = stubs[rng.nextInt(stubs.size)]
        if (target != newNode) chosen.add(target)
      }
      for (t in chosen) {
        edges.add(newNode to t); stubs.add(newNode); stubs.add(t)
      }
    }
    return SimpleGraph.fromEdges(nodeCount, edges)
  }

  /** Computes structural topology metrics and graph Laplacian spectrum `L = D - A` via EF-4 [SymmetricEigenSolver]. */
  fun analyzeGraph(graph: SimpleGraph): ComplexSystemsResult<GraphMetricsResult> {
    val n = graph.nodeCount
    val deg = graph.copyDegrees()
    val avgDeg = deg.sum().toDouble() / n.toDouble()
    val density = if (n < 2) 0.0 else (2.0 * graph.edgeCount) / (n.toDouble() * (n - 1).toDouble())

    // Average local clustering coefficient
    var clustSum = 0.0
    for (u in 0 until n) {
      val nb = graph.copyNeighbors(u)
      val k = nb.size
      if (k < 2) continue
      val nbSet = nb.toHashSet()
      var links = 0
      for (i in nb.indices) {
        for (v in graph.copyNeighbors(nb[i])) {
          if (v > nb[i] && nbSet.contains(v)) links++
        }
      }
      clustSum += (2.0 * links) / (k.toDouble() * (k - 1).toDouble())
    }
    val avgClustering = clustSum / n.toDouble()

    // Connected components & BFS shortest-path metrics
    val visited = BooleanArray(n)
    var components = 0
    for (start in 0 until n) {
      if (visited[start]) continue
      components++
      val queue = ArrayDeque<Int>()
      queue.add(start); visited[start] = true
      while (queue.isNotEmpty()) {
        val u = queue.removeFirst()
        for (v in graph.copyNeighbors(u)) {
          if (!visited[v]) { visited[v] = true; queue.add(v) }
        }
      }
    }
    var avgPath: Double? = null
    var diameter: Int? = null
    if (components == 1 && n >= 2) {
      var distSum = 0L
      var pairCount = 0L
      var maxDist = 0
      for (src in 0 until n) {
        val dist = IntArray(n) { -1 }
        dist[src] = 0
        val q = ArrayDeque<Int>()
        q.add(src)
        while (q.isNotEmpty()) {
          val u = q.removeFirst()
          for (v in graph.copyNeighbors(u)) {
            if (dist[v] == -1) {
              dist[v] = dist[u] + 1
              q.add(v)
              if (v > src) {
                distSum += dist[v]
                pairCount++
                if (dist[v] > maxDist) maxDist = dist[v]
              }
            }
          }
        }
      }
      avgPath = if (pairCount > 0) distSum.toDouble() / pairCount.toDouble() else 0.0
      diameter = maxDist
    }

    // Graph Laplacian L = D - A eigenvalues via EF-4 SymmetricEigenSolver
    val lapRows = Array(n) { DoubleArray(n) }
    for (u in 0 until n) {
      lapRows[u][u] = deg[u].toDouble()
      for (v in graph.copyNeighbors(u)) lapRows[u][v] = -1.0
    }
    val lap = (DenseMatrix.fromRows(lapRows) as LinearAlgebraResult.Ok).value
    val eig = when (val r = SymmetricEigenSolver.solve(lap)) {
      is EigenResult.Ok -> r.value.copyEigenvalues().sortedArray()
      is EigenResult.Err -> return errNumerical("Laplacian eigensolve failed: ${r.failure}")
    }
    val lambda2 = if (n >= 2) eig[1].coerceAtLeast(0.0) else 0.0
    return ComplexSystemsResult.Ok(
      GraphMetricsResult(
        ComplexSystemsModelTier.GRAPH_SPECTRAL, n, graph.edgeCount, avgDeg, density,
        avgClustering, components, avgPath, diameter, lambda2, eig,
      ),
    )
  }

  private fun errInvalid(msg: String): ComplexSystemsResult.Err = ComplexSystemsResult.Err(ComplexSystemsFailure.InvalidInput(msg))
  private fun errLimit(msg: String): ComplexSystemsResult.Err = ComplexSystemsResult.Err(ComplexSystemsFailure.LimitExceeded(msg))
  private fun errNumerical(msg: String): ComplexSystemsResult.Err = ComplexSystemsResult.Err(ComplexSystemsFailure.NumericalFailure(msg))
}
