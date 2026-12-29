package com.example.physics.foundations

import com.example.physics.math.AnalysisResult
import com.example.physics.math.MathTolerances
import com.example.physics.math.StabilityDiagnostics
import kotlin.math.abs
import kotlin.math.max

/**
 * Uniform 2D Cartesian grid on `[x0, x0 + (nx-1)*dx] × [y0, y0 + (ny-1)*dy]`.
 *
 * Node ordering is row-major (`y`-outer, `x`-inner): `index(ix, iy) = iy * nx + ix`.
 */
data class Grid2D(
  val nx: Int,
  val ny: Int,
  val dx: Double,
  val dy: Double,
  val x0: Double = 0.0,
  val y0: Double = 0.0,
  val lengthUnit: String = "m",
) {
  init {
    require(nx >= 3 && ny >= 3) { "Grid2D requires nx >= 3 and ny >= 3, got ${nx}x$ny" }
    val count = nx.toLong() * ny.toLong()
    require(count <= MAX_GRID_NODES.toLong()) { "Grid2D node count $count exceeds MAX_GRID_NODES ($MAX_GRID_NODES)" }
    MathTolerances.requirePositive(dx, "dx")
    MathTolerances.requirePositive(dy, "dy")
    MathTolerances.requireFinite(x0, "x0")
    MathTolerances.requireFinite(y0, "y0")
  }

  val nodeCount: Int get() = nx * ny
  val lx: Double get() = (nx - 1) * dx
  val ly: Double get() = (ny - 1) * dy
  val cellArea: Double get() = dx * dy

  fun index(ix: Int, iy: Int): Int = iy * nx + ix
  fun xAt(ix: Int): Double = x0 + ix * dx
  fun yAt(iy: Int): Double = y0 + iy * dy

  /**
   * Dual finite-volume control-volume weight at node `(ix, iy)`:
   * `1.0` interior, `0.5` on non-corner edges, `0.25` at corners.
   */
  fun dualCellArea(ix: Int, iy: Int): Double {
    val wx = if (ix == 0 || ix == nx - 1) 0.5 else 1.0
    val wy = if (iy == 0 || iy == ny - 1) 0.5 else 1.0
    return wx * dx * wy * dy
  }

  /** Evaluates scalar field `f(x, y)` at every node in row-major order. */
  fun sample(fn: (x: Double, y: Double) -> Double): DoubleArray {
    val out = DoubleArray(nodeCount)
    for (iy in 0 until ny) {
      val y = yAt(iy)
      for (ix in 0 until nx) {
        out[index(ix, iy)] = fn(xAt(ix), y)
      }
    }
    return out
  }

  /** Computes the trapezoidal integral `∫∫ u(x, y) dA` over the grid. */
  fun integrate(field: DoubleArray): Double {
    require(field.size == nodeCount) { "Field size (${field.size}) must match nodeCount ($nodeCount)" }
    var sum = 0.0
    for (iy in 0 until ny) {
      val wy = if (iy == 0 || iy == ny - 1) 0.5 else 1.0
      for (ix in 0 until nx) {
        val wx = if (ix == 0 || ix == nx - 1) 0.5 else 1.0
        sum += wx * wy * field[index(ix, iy)]
      }
    }
    return sum * cellArea
  }

  companion object {
    const val MAX_GRID_NODES: Int = 250_000
  }
}

/** Boundary condition along one edge of a 2D rectangular domain. */
sealed interface BoundaryCondition2D {
  /** Dirichlet: `u(x, y) = valueAt(x, y)`. */
  class Dirichlet(val valueAt: (x: Double, y: Double) -> Double) : BoundaryCondition2D {
    companion object {
      fun constant(value: Double): Dirichlet {
        MathTolerances.requireFinite(value, "Dirichlet value")
        return Dirichlet { _, _ -> value }
      }
    }
  }

  /** Neumann: outward normal derivative `∂u/∂n = normalDerivativeAt(x, y)`. */
  class Neumann(val normalDerivativeAt: (x: Double, y: Double) -> Double) : BoundaryCondition2D {
    companion object {
      fun constant(value: Double): Neumann {
        MathTolerances.requireFinite(value, "Neumann flux")
        return Neumann { _, _ -> value }
      }
      val INSULATED: Neumann = Neumann { _, _ -> 0.0 }
    }
  }
}

/** Boundary specification for all four sides of a rectangular [Grid2D]. */
data class BoundarySpec2D(
  val left: BoundaryCondition2D,
  val right: BoundaryCondition2D,
  val bottom: BoundaryCondition2D,
  val top: BoundaryCondition2D,
) {
  val isAllNeumann: Boolean
    get() = left is BoundaryCondition2D.Neumann &&
      right is BoundaryCondition2D.Neumann &&
      bottom is BoundaryCondition2D.Neumann &&
      top is BoundaryCondition2D.Neumann

  companion object {
    fun allDirichlet(value: Double): BoundarySpec2D {
      val d = BoundaryCondition2D.Dirichlet.constant(value)
      return BoundarySpec2D(d, d, d, d)
    }

    fun allInsulatedNeumann(): BoundarySpec2D {
      val n = BoundaryCondition2D.Neumann.INSULATED
      return BoundarySpec2D(n, n, n, n)
    }
  }
}

/** Gauge-fixing convention for compatible pure-Neumann Poisson problems. */
enum class NeumannGaugeMode {
  /** Pins a single reference node (`u[gaugeNodeIndex] = gaugeValue`) during solve. */
  PIN_NODE,

  /** Pins one node to solve and then shifts the converged field to zero discrete area-weighted mean. */
  ZERO_MEAN,
}

/** Result of a 2D Poisson / Laplace solve. */
class Poisson2DSolution internal constructor(
  val grid: Grid2D,
  private val fieldData: DoubleArray,
  val solveResult: IterativeSolveResult,
  val maxDiscreteResidual: Double,
  val isPureNeumann: Boolean,
  val compatibilityResidual: Double,
  val gaugeShiftApplied: Double,
  val discreteMean: Double,
) {
  fun valueAt(ix: Int, iy: Int): Double = fieldData[grid.index(ix, iy)]
  fun copyField(): DoubleArray = fieldData.copyOf()
}

/**
 * Shared finite-volume symmetric discretization helper for the 2D negative Laplacian `-∇²` on
 * [Grid2D] with Dirichlet and Neumann boundaries.
 *
 * Multiplying each nodal stencil equation by its dual control-volume area `V_{i,j} = (w_x dx)(w_y dy)`
 * produces an **exact symmetric positive-semidefinite (SPSD)** operator (strictly SPD whenever at
 * least one Dirichlet node exists) with `O(dx² + dy²)` accuracy and exact discrete Gauss flux
 * conservation:
 *
 * `∫_Ω (-∇² u) dA = -∫_∂Ω (∂u/∂n) ds`.
 */
internal object FiniteVolumeLaplacian2D {
  class AssembledSystem(
    val nodeCount: Int,
    val isDirichlet: BooleanArray,
    val dirichletValues: DoubleArray,
    val activeIndices: IntArray, // activeIdx -> nodeIdx
    val nodeToActive: IntArray,  // nodeIdx -> activeIdx or -1
    val matrix: SparseCsrMatrix, // SPD (or SPSD for pure Neumann) over active nodes
    val fluxRhs: DoubleArray,    // boundary Neumann + Dirichlet contributions on active nodes
    val nodeAreas: DoubleArray,
    val netNeumannFlux: Double,
  )

  fun assemble(
    grid: Grid2D,
    boundaries: BoundarySpec2D,
    extraPinnedNode: Int? = null,
    extraPinnedValue: Double = 0.0,
  ): SparseResult<AssembledSystem> {
    val nx = grid.nx
    val ny = grid.ny
    val n = grid.nodeCount
    val isDir = BooleanArray(n)
    val dirVal = DoubleArray(n)

    // Assign Dirichlet precedence at corners: if either adjacent edge is Dirichlet, the corner is Dirichlet.
    for (iy in 0 until ny) {
      val y = grid.yAt(iy)
      for (ix in 0 until nx) {
        val x = grid.xAt(ix)
        val idx = grid.index(ix, iy)
        val hits = ArrayList<BoundaryCondition2D.Dirichlet>(2)
        if (ix == 0 && boundaries.left is BoundaryCondition2D.Dirichlet) hits.add(boundaries.left)
        if (ix == nx - 1 && boundaries.right is BoundaryCondition2D.Dirichlet) hits.add(boundaries.right)
        if (iy == 0 && boundaries.bottom is BoundaryCondition2D.Dirichlet) hits.add(boundaries.bottom)
        if (iy == ny - 1 && boundaries.top is BoundaryCondition2D.Dirichlet) hits.add(boundaries.top)
        if (hits.isNotEmpty()) {
          val v = hits[0].valueAt(x, y)
          if (!v.isFinite()) return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite Dirichlet BC at ($x, $y)"))
          if (hits.size > 1) {
            val v2 = hits[1].valueAt(x, y)
            if (!v2.isFinite()) return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite Dirichlet BC at corner ($x, $y)"))
            dirVal[idx] = 0.5 * (v + v2)
          } else {
            dirVal[idx] = v
          }
          isDir[idx] = true
        }
      }
    }
    if (extraPinnedNode != null) {
      isDir[extraPinnedNode] = true
      dirVal[extraPinnedNode] = extraPinnedValue
    }

    val nodeToActive = IntArray(n) { -1 }
    val activeList = ArrayList<Int>(n)
    for (i in 0 until n) {
      if (!isDir[i]) {
        nodeToActive[i] = activeList.size
        activeList.add(i)
      }
    }
    val activeCount = activeList.size
    if (activeCount == 0) {
      return SparseResult.Err(SparseFailure.InvalidInput("All grid nodes are fixed Dirichlet; no unknowns to solve"))
    }

    val nodeAreas = DoubleArray(n)
    val fluxRhs = DoubleArray(activeCount)
    val triplets = ArrayList<SparseTriplet>(activeCount * 5)
    val tx = grid.dy / grid.dx
    val ty = grid.dx / grid.dy
    var netNeumannFlux = 0.0

    for (aIdx in 0 until activeCount) {
      val node = activeList[aIdx]
      val ix = node % nx
      val iy = node / nx
      val x = grid.xAt(ix)
      val y = grid.yAt(iy)
      val wx = if (ix == 0 || ix == nx - 1) 0.5 else 1.0
      val wy = if (iy == 0 || iy == ny - 1) 0.5 else 1.0
      nodeAreas[node] = wx * grid.dx * wy * grid.dy

      var diag = 0.0

      // X-neighbors (weighted by wy)
      val cx = wy * tx
      if (ix > 0) {
        val nb = grid.index(ix - 1, iy)
        diag += cx
        if (isDir[nb]) fluxRhs[aIdx] += cx * dirVal[nb] else triplets.add(SparseTriplet(aIdx, nodeToActive[nb], -cx))
      } else {
        val bc = boundaries.left as BoundaryCondition2D.Neumann
        val q = bc.normalDerivativeAt(x, y)
        if (!q.isFinite()) return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite left Neumann BC at ($x, $y)"))
        val flux = q * wy * grid.dy
        fluxRhs[aIdx] += flux
        netNeumannFlux += flux
      }
      if (ix < nx - 1) {
        val nb = grid.index(ix + 1, iy)
        diag += cx
        if (isDir[nb]) fluxRhs[aIdx] += cx * dirVal[nb] else triplets.add(SparseTriplet(aIdx, nodeToActive[nb], -cx))
      } else {
        val bc = boundaries.right as BoundaryCondition2D.Neumann
        val q = bc.normalDerivativeAt(x, y)
        if (!q.isFinite()) return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite right Neumann BC at ($x, $y)"))
        val flux = q * wy * grid.dy
        fluxRhs[aIdx] += flux
        netNeumannFlux += flux
      }

      // Y-neighbors (weighted by wx)
      val cy = wx * ty
      if (iy > 0) {
        val nb = grid.index(ix, iy - 1)
        diag += cy
        if (isDir[nb]) fluxRhs[aIdx] += cy * dirVal[nb] else triplets.add(SparseTriplet(aIdx, nodeToActive[nb], -cy))
      } else {
        val bc = boundaries.bottom as BoundaryCondition2D.Neumann
        val q = bc.normalDerivativeAt(x, y)
        if (!q.isFinite()) return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite bottom Neumann BC at ($x, $y)"))
        val flux = q * wx * grid.dx
        fluxRhs[aIdx] += flux
        netNeumannFlux += flux
      }
      if (iy < ny - 1) {
        val nb = grid.index(ix, iy + 1)
        diag += cy
        if (isDir[nb]) fluxRhs[aIdx] += cy * dirVal[nb] else triplets.add(SparseTriplet(aIdx, nodeToActive[nb], -cy))
      } else {
        val bc = boundaries.top as BoundaryCondition2D.Neumann
        val q = bc.normalDerivativeAt(x, y)
        if (!q.isFinite()) return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite top Neumann BC at ($x, $y)"))
        val flux = q * wx * grid.dx
        fluxRhs[aIdx] += flux
        netNeumannFlux += flux
      }

      triplets.add(SparseTriplet(aIdx, aIdx, diag))
    }

    val matrix = when (val r = SparseCsrMatrix.fromTriplets(activeCount, activeCount, triplets)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return r
    }
    return SparseResult.Ok(
      AssembledSystem(
        nodeCount = n,
        isDirichlet = isDir,
        dirichletValues = dirVal,
        activeIndices = activeList.toIntArray(),
        nodeToActive = nodeToActive,
        matrix = matrix,
        fluxRhs = fluxRhs,
        nodeAreas = nodeAreas,
        netNeumannFlux = netNeumannFlux,
      ),
    )
  }
}

/**
 * 2D steady **Poisson / Laplace** solver on a rectangular [Grid2D] using symmetric finite-volume
 * CSR discretization and Jacobi-preconditioned [ConjugateGradient].
 *
 * Sign convention: solves **`-∇² u = f(x, y)`**.
 * - For electrostatics (`∇² φ = -ρ / ε`), pass `source = ρ / ε`.
 * - For Laplace's equation (`∇² u = 0`), call [solveLaplace] or pass `source = 0`.
 * - For **pure-Neumann** boundaries, discrete Gauss compatibility
 *   `∫_Ω f dA + ∫_∂Ω (∂u/∂n) ds = 0` is verified before pinning a gauge node (or shifting to zero mean).
 */
object Poisson2DSolver {
  fun solve(
    grid: Grid2D,
    boundaries: BoundarySpec2D,
    source: (x: Double, y: Double) -> Double,
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-11, relTol = 1e-10, maxIterations = 10_000),
    gaugeMode: NeumannGaugeMode = NeumannGaugeMode.ZERO_MEAN,
    gaugeNodeIndex: Int = 0,
    gaugeValue: Double = 0.0,
    pureNeumannCompatibilityTol: Double = 1e-6,
  ): SparseResult<Poisson2DSolution> {
    if (gaugeNodeIndex !in 0 until grid.nodeCount) {
      return SparseResult.Err(SparseFailure.InvalidIndex("gaugeNodeIndex $gaugeNodeIndex out of bounds"))
    }
    if (!gaugeValue.isFinite()) {
      return SparseResult.Err(SparseFailure.NonFiniteInput("gaugeValue must be finite"))
    }
    val fSample = grid.sample(source)
    for (i in fSample.indices) {
      if (!fSample[i].isFinite()) {
        return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite source value at node $i"))
      }
    }

    val isPureNeumann = boundaries.isAllNeumann
    var compatResidual = 0.0

    // Verify pure-Neumann Gauss compatibility before pinning a gauge node
    if (isPureNeumann) {
      val pre = when (val r = FiniteVolumeLaplacian2D.assemble(grid, boundaries)) {
        is SparseResult.Ok -> r.value
        is SparseResult.Err -> return r
      }
      var sourceIntegral = 0.0
      var absScale = 0.0
      for (i in 0 until grid.nodeCount) {
        val term = pre.nodeAreas[i] * fSample[i]
        sourceIntegral += term
        absScale += abs(term)
      }
      absScale = max(1.0, max(absScale, abs(pre.netNeumannFlux)))
      compatResidual = abs(sourceIntegral + pre.netNeumannFlux) / absScale
      if (compatResidual > pureNeumannCompatibilityTol) {
        return SparseResult.Err(
          SparseFailure.IncompatibleBoundary(
            residual = compatResidual,
            tolerance = pureNeumannCompatibilityTol,
            detail = "Pure-Neumann incompatibility: |∫f dA + ∫(∂u/∂n) ds| / scale = $compatResidual > $pureNeumannCompatibilityTol",
          ),
        )
      }
    }

    val sys = when (
      val r = FiniteVolumeLaplacian2D.assemble(
        grid = grid,
        boundaries = boundaries,
        extraPinnedNode = if (isPureNeumann) gaugeNodeIndex else null,
        extraPinnedValue = if (isPureNeumann) gaugeValue else 0.0,
      )
    ) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return r
    }

    val rhs = DoubleArray(sys.activeIndices.size) { aIdx ->
      val node = sys.activeIndices[aIdx]
      sys.nodeAreas[node] * fSample[node] + sys.fluxRhs[aIdx]
    }

    val cg = ConjugateGradient.solve(sys.matrix, rhs, config = solverConfig, validateSymmetry = false)
    if (!cg.converged) {
      return SparseResult.Err(
        SparseFailure.SolverDidNotConverge(cg.status, cg.relativeResidual, cg.diagnostic),
      )
    }

    val solActive = cg.copySolution()
    val field = DoubleArray(grid.nodeCount) { i ->
      if (sys.isDirichlet[i]) sys.dirichletValues[i] else solActive[sys.nodeToActive[i]]
    }

    var gaugeShift = 0.0
    val totalArea = grid.lx * grid.ly
    if (isPureNeumann && gaugeMode == NeumannGaugeMode.ZERO_MEAN) {
      val mean = grid.integrate(field) / totalArea
      gaugeShift = -mean
      for (i in field.indices) field[i] += gaugeShift
    }

    // Recompute discrete residual on active rows
    val ax = sys.matrix.multiply(solActive)
    var maxRes = 0.0
    for (aIdx in rhs.indices) maxRes = max(maxRes, abs(rhs[aIdx] - ax[aIdx]))
    val discreteMean = grid.integrate(field) / totalArea

    return SparseResult.Ok(
      Poisson2DSolution(
        grid = grid,
        fieldData = field,
        solveResult = cg,
        maxDiscreteResidual = maxRes,
        isPureNeumann = isPureNeumann,
        compatibilityResidual = compatResidual,
        gaugeShiftApplied = gaugeShift,
        discreteMean = discreteMean,
      ),
    )
  }

  /** Convenience wrapper solving **Laplace's equation** `∇² u = 0`. */
  fun solveLaplace(
    grid: Grid2D,
    boundaries: BoundarySpec2D,
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-11, relTol = 1e-10, maxIterations = 10_000),
    gaugeMode: NeumannGaugeMode = NeumannGaugeMode.ZERO_MEAN,
    gaugeNodeIndex: Int = 0,
    gaugeValue: Double = 0.0,
  ): SparseResult<Poisson2DSolution> =
    solve(grid, boundaries, { _, _ -> 0.0 }, solverConfig, gaugeMode, gaugeNodeIndex, gaugeValue)
}

/** Diagnostic snapshot for a 2D Crank–Nicolson heat/diffusion simulation. */
class Heat2DSolution internal constructor(
  val grid: Grid2D,
  private val finalFieldData: DoubleArray,
  val stepsCompleted: Int,
  val finalTime: Double,
  val diffusionNumberRx: Double,
  val diffusionNumberRy: Double,
  /** `true` iff `r_x + r_y <= 1.0`, guaranteeing discrete Crank–Nicolson monotonicity (no overshoots). */
  val monotoneGuaranteed: Boolean,
  val initialThermalContent: Double,
  val finalThermalContent: Double,
  val minValue: Double,
  val maxValue: Double,
  val maxSolverResidual: Double,
  val maxIterationsPerStep: Int,
) {
  fun valueAt(ix: Int, iy: Int): Double = finalFieldData[grid.index(ix, iy)]
  fun copyFinalField(): DoubleArray = finalFieldData.copyOf()
}

/**
 * 2D transient **heat / diffusion** solver using the **Crank–Nicolson** scheme:
 *
 * `∂u/∂t = α ∇² u + s(x, y)`, where `α > 0` is thermal diffusivity (`m²/s`) and `s` is volumetric
 * heating rate (`K/s` or unit/s).
 *
 * Properties:
 * - Unconditionally `L²`-stable for all `α, dt > 0`.
 * - Second-order accurate `O(dt² + dx² + dy²)`.
 * - Strictly discrete-monotone (maximum principle guaranteed without oscillations) when `r_x + r_y <= 1`,
 *   where `r_x = α dt / dx²` and `r_y = α dt / dy²` (computed safely via [StabilityDiagnostics.diffusionNumber]).
 */
object Heat2DSolver {
  fun solve(
    grid: Grid2D,
    diffusivity: Double,
    boundaries: BoundarySpec2D,
    initialCondition: (x: Double, y: Double) -> Double,
    dt: Double,
    steps: Int,
    source: (x: Double, y: Double) -> Double = { _, _ -> 0.0 },
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-11, relTol = 1e-10, maxIterations = 5_000),
  ): SparseResult<Heat2DSolution> {
    if (!diffusivity.isFinite() || diffusivity <= 0.0) {
      return SparseResult.Err(SparseFailure.InvalidInput("diffusivity must be finite and > 0, got $diffusivity"))
    }
    if (!dt.isFinite() || dt <= 0.0) {
      return SparseResult.Err(SparseFailure.InvalidInput("dt must be finite and > 0, got $dt"))
    }
    if (steps < 1) {
      return SparseResult.Err(SparseFailure.InvalidInput("steps must be >= 1, got $steps"))
    }

    val rx = when (val r = StabilityDiagnostics.diffusionNumber(diffusivity, dt, grid.dx)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return SparseResult.Err(SparseFailure.NonFiniteOutput("rx overflow: ${r.failure}"))
    }
    val ry = when (val r = StabilityDiagnostics.diffusionNumber(diffusivity, dt, grid.dy)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return SparseResult.Err(SparseFailure.NonFiniteOutput("ry overflow: ${r.failure}"))
    }

    val sys = when (val r = FiniteVolumeLaplacian2D.assemble(grid, boundaries)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return r
    }

    val u0 = grid.sample(initialCondition)
    val sField = grid.sample(source)
    for (i in 0 until grid.nodeCount) {
      if (!u0[i].isFinite() || !sField[i].isFinite()) {
        return SparseResult.Err(SparseFailure.NonFiniteInput("Non-finite initial condition or source at node $i"))
      }
      if (sys.isDirichlet[i]) u0[i] = sys.dirichletValues[i]
    }
    val initialContent = grid.integrate(u0)

    val mCount = sys.activeIndices.size
    val halfAlphaDt = 0.5 * diffusivity * dt
    val massDiag = DoubleArray(mCount) { aIdx -> sys.nodeAreas[sys.activeIndices[aIdx]] }
    val massMat = SparseCsrMatrix.diagonal(massDiag)

    // Finite-volume Crank–Nicolson: (M + (α dt / 2) A) u^{n+1} = (M - (α dt / 2) A) u^n + dt * (M s + fluxRhs)
    val lhsMat = massMat.addScaled(sys.matrix, halfAlphaDt)
    val rhsMat = massMat.addScaled(sys.matrix, -halfAlphaDt)

    var uActive = DoubleArray(mCount) { aIdx -> u0[sys.activeIndices[aIdx]] }
    val fixedRhs = DoubleArray(mCount) { aIdx -> dt * (massDiag[aIdx] * sField[sys.activeIndices[aIdx]] + diffusivity * sys.fluxRhs[aIdx]) }
    val rhsVec = DoubleArray(mCount)
    val prodBuf = DoubleArray(mCount)

    var maxRes = 0.0
    var maxIters = 0

    for (step in 1..steps) {
      rhsMat.multiplyInto(uActive, prodBuf)
      for (i in 0 until mCount) rhsVec[i] = prodBuf[i] + fixedRhs[i]

      val res = ConjugateGradient.solve(
        matrix = lhsMat,
        rhs = rhsVec,
        initialGuess = uActive,
        config = solverConfig,
        validateSymmetry = false,
      )
      if (!res.converged) {
        return SparseResult.Err(
          SparseFailure.SolverDidNotConverge(res.status, res.relativeResidual, "Step $step: ${res.diagnostic}"),
        )
      }
      uActive = res.copySolution()
      maxRes = max(maxRes, res.relativeResidual)
      maxIters = max(maxIters, res.iterations)
    }

    val finalField = DoubleArray(grid.nodeCount) { i ->
      if (sys.isDirichlet[i]) sys.dirichletValues[i] else uActive[sys.nodeToActive[i]]
    }
    var minV = Double.POSITIVE_INFINITY
    var maxV = Double.NEGATIVE_INFINITY
    for (v in finalField) {
      if (v < minV) minV = v
      if (v > maxV) maxV = v
    }

    return SparseResult.Ok(
      Heat2DSolution(
        grid = grid,
        finalFieldData = finalField,
        stepsCompleted = steps,
        finalTime = steps * dt,
        diffusionNumberRx = rx,
        diffusionNumberRy = ry,
        monotoneGuaranteed = (rx + ry) <= 1.0,
        initialThermalContent = initialContent,
        finalThermalContent = grid.integrate(finalField),
        minValue = minV,
        maxValue = maxV,
        maxSolverResidual = maxRes,
        maxIterationsPerStep = maxIters,
      ),
    )
  }
}
