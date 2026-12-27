package com.example.physics.math

import java.util.LinkedHashSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure-Kotlin scalar 1D finite-difference BVP solver for `y'' = f(x, y, y')` with separated
 * linear Dirichlet, Neumann, and Robin boundary conditions on uniform or custom grids.
 *
 * Numerical architecture:
 * - Interior nodes (`i = 1..N-2`): three-point nonuniform central differences for `y''` and `y'`.
 * - Boundary nodes (`0` and `N-1`): identity rows for Dirichlet; independently verified
 *   three-point second-order one-sided stencils for Neumann/Robin.
 * - `N == 3` or explicit dense diagnostics (`N <= maxDenseNodes`, hard cap `512`): bounded
 *   [LuDecomposition] with [MatrixNorms.estimateConditionNumberInf].
 * - `N >= 4` (default): global row equilibration followed by disjoint left/right Case A/B
 *   boundary-row elimination into `O(N)` [TridiagonalMatrix.factorizePivoted].
 * - Nonlinear problems: damped Newton with Armijo backtracking on overflow-safe scaled `0.5‖R‖₂²`,
 *   recomputing final residuals on the original unequilibrated equations.
 */
object FdBvpSolver {
  private const val ARMIJO_C1: Double = 1e-4
  private const val MAX_BACKTRACK_STEPS: Int = 12
  private const val MIN_BACKTRACK_ALPHA: Double = 1.0 / 4096.0 // 2^-12
  private const val PECLET_WARNING_THRESHOLD: Double = 1.0
  private val FD_STEP_FACTOR: Double = sqrt(MathTolerances.MACHINE_EPSILON_DOUBLE)

  /** Solves [problem] using [config] and returns an immutable [FdBvpResult]. */
  fun solve(
    problem: FdBvpProblem,
    config: FdBvpConfig = FdBvpConfig(),
  ): FdBvpResult {
    if (config.isCancelled()) {
      return FdBvpResult.Err(FdBvpFailure.Cancelled("entry", 0))
    }

    validateConfig(config)?.let { return FdBvpResult.Err(it) }
    validateBoundaryCondition(problem.leftBc, "left")?.let { return FdBvpResult.Err(it) }
    validateBoundaryCondition(problem.rightBc, "right")?.let { return FdBvpResult.Err(it) }

    val x = when (val gridRes = buildGrid(problem.grid, config)) {
      is InternalResult.Err -> return FdBvpResult.Err(gridRes.failure)
      is InternalResult.Ok -> gridRes.value
    }
    val n = x.size

    val mode = when {
      n == 3 -> FdLinearSolveMode.DENSE_LU
      config.preferDenseDiagnostics -> {
        val allowed = minOf(config.maxDenseNodes, FdBvpConfig.HARD_MAX_DENSE_NODES)
        if (n > allowed) {
          return FdBvpResult.Err(
            FdBvpFailure.DenseSizeLimitExceeded(
              requestedNodes = n,
              maxAllowedNodes = allowed,
              detail = "Requested dense diagnostics for N=$n exceeds limit $allowed",
            ),
          )
        }
        FdLinearSolveMode.DENSE_LU
      }
      else -> FdLinearSolveMode.TRIDIAGONAL_PIVOTED
    }

    val stencils = when (val sRes = buildStencils(x, config.extremeStretchingRatioThreshold)) {
      is InternalResult.Err -> return FdBvpResult.Err(sRes.failure)
      is InternalResult.Ok -> sRes.value
    }

    return when (problem) {
      is FdBvpProblem.Linear -> solveLinearInternal(problem, x, stencils, config, mode)
      is FdBvpProblem.Nonlinear -> solveNonlinearInternal(problem, x, stencils, config, mode)
    }
  }

  private sealed interface InternalResult<out T> {
    data class Ok<T>(val value: T) : InternalResult<T>
    data class Err(val failure: FdBvpFailure) : InternalResult<Nothing>
  }

  private class GridStencils(
    val nodeCount: Int,
    val maxSpacingRatio: Double,
    val extremeStretching: Boolean,
    val h: DoubleArray,
    // Interior nodes i = 1..N-2 (index 0 and N-1 unused).
    val d2L: DoubleArray,
    val d2C: DoubleArray,
    val d2R: DoubleArray,
    val d1L: DoubleArray,
    val d1C: DoubleArray,
    val d1R: DoubleArray,
    // Left one-sided 3-pt derivative weights at node 0: (y0, y1, y2).
    val wL0: Double,
    val wL1: Double,
    val wL2: Double,
    // Right one-sided 3-pt derivative weights at node N-1: (y_{N-3}, y_{N-2}, y_{N-1}).
    val wR0: Double,
    val wR1: Double,
    val wR2: Double,
  ) {
    fun computeYPrimeInto(y: DoubleArray, out: DoubleArray): FdBvpFailure? {
      val n = nodeCount
      val yp0 = MathTolerances.canonicalizeZero(wL0 * y[0] + wL1 * y[1] + wL2 * y[2])
      if (!yp0.isFinite()) {
        return FdBvpFailure.NonFiniteEvaluation("yPrime", 0, "Non-finite derivative at left boundary")
      }
      out[0] = yp0
      for (i in 1 until n - 1) {
        val yp = MathTolerances.canonicalizeZero(
          d1L[i] * y[i - 1] + d1C[i] * y[i] + d1R[i] * y[i + 1],
        )
        if (!yp.isFinite()) {
          return FdBvpFailure.NonFiniteEvaluation("yPrime", i, "Non-finite derivative at interior node $i")
        }
        out[i] = yp
      }
      val ypLast = MathTolerances.canonicalizeZero(
        wR0 * y[n - 3] + wR1 * y[n - 2] + wR2 * y[n - 1],
      )
      if (!ypLast.isFinite()) {
        return FdBvpFailure.NonFiniteEvaluation("yPrime", n - 1, "Non-finite derivative at right boundary")
      }
      out[n - 1] = ypLast
      return null
    }
  }

  private class BandedSystem(
    val n: Int,
    // Row 0 on cols (0, 1, 2).
    var c00: Double = 0.0,
    var c01: Double = 0.0,
    var c02: Double = 0.0,
    // Interior rows i = 1..N-2 on cols (i-1, i, i+1).
    val lower: DoubleArray = DoubleArray(n),
    val main: DoubleArray = DoubleArray(n),
    val upper: DoubleArray = DoubleArray(n),
    // Row N-1 on cols (N-3, N-2, N-1).
    var d0: Double = 0.0,
    var d1: Double = 0.0,
    var d2: Double = 0.0,
    // Right-hand side vector.
    val rhs: DoubleArray = DoubleArray(n),
  )

  private class LinearSolveOutcome(
    val solution: DoubleArray,
    val conditionEstimate: ConditionEstimate?,
    val leftSwapped: Boolean,
    val rightSwapped: Boolean,
  )

  private class PecletSummary(
    val maxPeclet: Double,
    val maxNodeIndex: Int,
  )

  private fun validateConfig(config: FdBvpConfig): FdBvpFailure? {
    if (config.nodeCount < 3) {
      return FdBvpFailure.InvalidInput("config.nodeCount must be >= 3, got ${config.nodeCount}")
    }
    if (config.maxDenseNodes < 1 || config.maxDenseNodes > FdBvpConfig.HARD_MAX_DENSE_NODES) {
      return FdBvpFailure.InvalidInput(
        "config.maxDenseNodes must be in 1..${FdBvpConfig.HARD_MAX_DENSE_NODES}, got ${config.maxDenseNodes}",
      )
    }
    if (!config.residualAbsTol.isFinite() || config.residualAbsTol < 0.0) {
      return FdBvpFailure.InvalidInput(
        "config.residualAbsTol must be finite and >= 0, got ${config.residualAbsTol}",
      )
    }
    if (!config.residualRelTol.isFinite() || config.residualRelTol < 0.0) {
      return FdBvpFailure.InvalidInput(
        "config.residualRelTol must be finite and >= 0, got ${config.residualRelTol}",
      )
    }
    if (config.residualAbsTol == 0.0 && config.residualRelTol == 0.0) {
      return FdBvpFailure.InvalidInput("At least one of residualAbsTol or residualRelTol must be > 0")
    }
    if (config.maxNewtonIterations < 1) {
      return FdBvpFailure.InvalidInput(
        "config.maxNewtonIterations must be >= 1, got ${config.maxNewtonIterations}",
      )
    }
    val pt = config.pivotTol
    if (pt != null && (!pt.isFinite() || pt < 0.0)) {
      return FdBvpFailure.InvalidInput("config.pivotTol must be finite and >= 0, got $pt")
    }
    if (!config.extremeStretchingRatioThreshold.isFinite() || config.extremeStretchingRatioThreshold < 1.0) {
      return FdBvpFailure.InvalidInput(
        "config.extremeStretchingRatioThreshold must be finite and >= 1.0, got ${config.extremeStretchingRatioThreshold}",
      )
    }
    if (!config.highConditionThreshold.isFinite() || config.highConditionThreshold < 1.0) {
      return FdBvpFailure.InvalidInput(
        "config.highConditionThreshold must be finite and >= 1.0, got ${config.highConditionThreshold}",
      )
    }
    return null
  }

  private fun validateBoundaryCondition(bc: FdBoundaryCondition, side: String): FdBvpFailure? {
    if (!bc.alpha.isFinite() || !bc.beta.isFinite() || !bc.rhs.isFinite()) {
      return FdBvpFailure.InvalidBoundaryCondition(
        side,
        "Non-finite $side boundary condition coefficients: alpha=${bc.alpha}, beta=${bc.beta}, rhs=${bc.rhs}",
      )
    }
    if (bc.alpha == 0.0 && bc.beta == 0.0) {
      return FdBvpFailure.InvalidBoundaryCondition(
        side,
        "Degenerate $side boundary condition: alpha and beta cannot both be zero",
      )
    }
    return null
  }

  private fun buildGrid(grid: FdGrid, config: FdBvpConfig): InternalResult<DoubleArray> {
    return when (grid) {
      is FdGrid.Uniform -> {
        val n = grid.nodeCount ?: config.nodeCount
        if (n < 3) {
          return InternalResult.Err(
            FdBvpFailure.InvalidGrid("Uniform grid nodeCount must be >= 3, got $n"),
          )
        }
        if (!grid.xStart.isFinite() || !grid.xEnd.isFinite()) {
          return InternalResult.Err(
            FdBvpFailure.InvalidGrid(
              "Uniform grid endpoints must be finite, got [${grid.xStart}, ${grid.xEnd}]",
            ),
          )
        }
        if (grid.xEnd <= grid.xStart) {
          return InternalResult.Err(
            FdBvpFailure.InvalidGrid(
              "Uniform grid requires xEnd > xStart, got [${grid.xStart}, ${grid.xEnd}]",
            ),
          )
        }
        val span = grid.xEnd - grid.xStart
        if (!span.isFinite() || span <= 0.0) {
          return InternalResult.Err(
            FdBvpFailure.UnsafeGridSpacing(
              null,
              "Uniform grid span overflowed or underflowed for [${grid.xStart}, ${grid.xEnd}]",
            ),
          )
        }
        val denom = (n - 1).toDouble()
        val x = DoubleArray(n)
        x[0] = MathTolerances.canonicalizeZero(grid.xStart)
        for (i in 1 until n - 1) {
          val xi = grid.xStart + (i.toDouble() / denom) * span
          if (!xi.isFinite()) {
            return InternalResult.Err(
              FdBvpFailure.UnsafeGridSpacing(i, "Non-finite uniform grid node at index $i"),
            )
          }
          x[i] = MathTolerances.canonicalizeZero(xi)
        }
        x[n - 1] = MathTolerances.canonicalizeZero(grid.xEnd)
        InternalResult.Ok(x)
      }

      is FdGrid.Custom -> {
        val n = grid.size
        if (n < 3) {
          return InternalResult.Err(
            FdBvpFailure.InvalidGrid("Custom grid must contain at least 3 nodes, got $n"),
          )
        }
        val x = grid.copyNodes()
        for (i in 0 until n) {
          if (!x[i].isFinite()) {
            return InternalResult.Err(
              FdBvpFailure.InvalidGrid("Custom grid node at index $i is non-finite: ${x[i]}"),
            )
          }
          x[i] = MathTolerances.canonicalizeZero(x[i])
          if (i > 0 && x[i] <= x[i - 1]) {
            return InternalResult.Err(
              FdBvpFailure.InvalidGrid(
                "Custom grid must be strictly increasing; found x[${i - 1}]=${x[i - 1]}, x[$i]=${x[i]}",
              ),
            )
          }
        }
        InternalResult.Ok(x)
      }
    }
  }

  private fun buildStencils(
    x: DoubleArray,
    extremeRatioThreshold: Double,
  ): InternalResult<GridStencils> {
    val n = x.size
    val h = DoubleArray(n - 1)
    var minH = Double.POSITIVE_INFINITY
    var maxH = 0.0
    for (i in 0 until n - 1) {
      val hi = x[i + 1] - x[i]
      if (!hi.isFinite() || hi <= 0.0) {
        return InternalResult.Err(
          FdBvpFailure.UnsafeGridSpacing(i, "Spacing h[$i]=$hi must be finite and > 0"),
        )
      }
      h[i] = hi
      if (hi < minH) minH = hi
      if (hi > maxH) maxH = hi
    }

    val maxSpacingRatio = maxH / minH
    if (!maxSpacingRatio.isFinite()) {
      return InternalResult.Err(
        FdBvpFailure.UnsafeGridSpacing(
          null,
          "Grid spacing ratio maxH/minH overflowed (maxH=$maxH, minH=$minH)",
        ),
      )
    }

    val d2L = DoubleArray(n)
    val d2C = DoubleArray(n)
    val d2R = DoubleArray(n)
    val d1L = DoubleArray(n)
    val d1C = DoubleArray(n)
    val d1R = DoubleArray(n)

    for (i in 1 until n - 1) {
      val hL = h[i - 1]
      val hR = h[i]
      val hS = hL + hR
      val pLR = hL * hR
      val pLS = hL * hS
      val pRS = hR * hS
      if (!isSafePositive(hS) || !isSafePositive(pLR) || !isSafePositive(pLS) || !isSafePositive(pRS)) {
        return InternalResult.Err(
          FdBvpFailure.UnsafeGridSpacing(
            i,
            "Interior stencil denominator product non-finite or zero at node $i (hL=$hL, hR=$hR)",
          ),
        )
      }
      val w2L = 2.0 / pLS
      val w2C = -2.0 / pLR
      val w2R = 2.0 / pRS
      val w1L = -hR / pLS
      val w1C = (hR - hL) / pLR
      val w1R = hL / pRS
      if (!w2L.isFinite() || !w2C.isFinite() || !w2R.isFinite() ||
        !w1L.isFinite() || !w1C.isFinite() || !w1R.isFinite()
      ) {
        return InternalResult.Err(
          FdBvpFailure.UnsafeGridSpacing(
            i,
            "Interior stencil weights overflowed at node $i (hL=$hL, hR=$hR)",
          ),
        )
      }
      d2L[i] = w2L
      d2C[i] = w2C
      d2R[i] = w2R
      d1L[i] = w1L
      d1C[i] = w1C
      d1R[i] = w1R
    }

    // Left boundary one-sided derivative stencil: y'_0 from (x0, x1, x2).
    val h0 = h[0]
    val h1 = h[1]
    val hSL = h0 + h1
    val lNum0 = -(2.0 * h0 + h1)
    val lP0S = h0 * hSL
    val lP01 = h0 * h1
    val lP1S = h1 * hSL
    if (!hSL.isFinite() || !lNum0.isFinite() ||
      !isSafePositive(lP0S) || !isSafePositive(lP01) || !isSafePositive(lP1S)
    ) {
      return InternalResult.Err(
        FdBvpFailure.UnsafeGridSpacing(
          0,
          "Left boundary stencil denominator product non-finite or zero (h0=$h0, h1=$h1)",
        ),
      )
    }
    val wL0 = lNum0 / lP0S
    val wL1 = hSL / lP01
    val wL2 = -h0 / lP1S
    if (!wL0.isFinite() || !wL1.isFinite() || !wL2.isFinite()) {
      return InternalResult.Err(
        FdBvpFailure.UnsafeGridSpacing(0, "Left boundary stencil weights overflowed"),
      )
    }

    // Right boundary one-sided derivative stencil: y'_{N-1} from (x_{N-3}, x_{N-2}, x_{N-1}).
    // Final denominator for y_{N-1} is hR * hS (NOT hL * hS).
    val hLR = h[n - 3]
    val hRR = h[n - 2]
    val hSR = hLR + hRR
    val rNum2 = hLR + 2.0 * hRR
    val rPLS = hLR * hSR
    val rPLR = hLR * hRR
    val rPRS = hRR * hSR
    if (!hSR.isFinite() || !rNum2.isFinite() ||
      !isSafePositive(rPLS) || !isSafePositive(rPLR) || !isSafePositive(rPRS)
    ) {
      return InternalResult.Err(
        FdBvpFailure.UnsafeGridSpacing(
          n - 1,
          "Right boundary stencil denominator product non-finite or zero (hL=$hLR, hR=$hRR)",
        ),
      )
    }
    val wR0 = hRR / rPLS
    val wR1 = -hSR / rPLR
    val wR2 = rNum2 / rPRS
    if (!wR0.isFinite() || !wR1.isFinite() || !wR2.isFinite()) {
      return InternalResult.Err(
        FdBvpFailure.UnsafeGridSpacing(n - 1, "Right boundary stencil weights overflowed"),
      )
    }

    return InternalResult.Ok(
      GridStencils(
        nodeCount = n,
        maxSpacingRatio = maxSpacingRatio,
        extremeStretching = maxSpacingRatio > extremeRatioThreshold,
        h = h,
        d2L = d2L,
        d2C = d2C,
        d2R = d2R,
        d1L = d1L,
        d1C = d1C,
        d1R = d1R,
        wL0 = wL0,
        wL1 = wL1,
        wL2 = wL2,
        wR0 = wR0,
        wR1 = wR1,
        wR2 = wR2,
      ),
    )
  }

  private fun isSafePositive(value: Double): Boolean = value.isFinite() && value > 0.0

  private fun solveLinearInternal(
    problem: FdBvpProblem.Linear,
    x: DoubleArray,
    stencils: GridStencils,
    config: FdBvpConfig,
    mode: FdLinearSolveMode,
  ): FdBvpResult {
    val n = x.size
    val sys = BandedSystem(n)
    val pVals = DoubleArray(n)
    val qVals = DoubleArray(n)
    val rhsVals = DoubleArray(n)
    var funcEvals = 0

    // Left boundary row (does not evaluate ODE callbacks).
    val left = problem.leftBc
    if (left.isDirichlet) {
      sys.c00 = left.alpha
      sys.c01 = 0.0
      sys.c02 = 0.0
    } else {
      sys.c00 = left.alpha + left.beta * stencils.wL0
      sys.c01 = left.beta * stencils.wL1
      sys.c02 = left.beta * stencils.wL2
    }
    sys.rhs[0] = left.rhs

    // Interior rows: y'' - p(x) * y' - q(x) * y = rhs(x).
    for (i in 1 until n - 1) {
      if (config.isCancelled()) {
        return FdBvpResult.Err(FdBvpFailure.Cancelled("linear_assembly", 0))
      }
      val xi = x[i]
      val pi = problem.p(xi)
      val qi = problem.q(xi)
      val ri = problem.rhs(xi)
      funcEvals += 3
      if (!pi.isFinite()) {
        return FdBvpResult.Err(FdBvpFailure.NonFiniteEvaluation("p(x)", i, "Non-finite p($xi)=$pi"))
      }
      if (!qi.isFinite()) {
        return FdBvpResult.Err(FdBvpFailure.NonFiniteEvaluation("q(x)", i, "Non-finite q($xi)=$qi"))
      }
      if (!ri.isFinite()) {
        return FdBvpResult.Err(FdBvpFailure.NonFiniteEvaluation("rhs(x)", i, "Non-finite rhs($xi)=$ri"))
      }
      pVals[i] = pi
      qVals[i] = qi
      rhsVals[i] = ri

      val a = stencils.d2L[i] - pi * stencils.d1L[i]
      val b = stencils.d2C[i] - pi * stencils.d1C[i] - qi
      val c = stencils.d2R[i] - pi * stencils.d1R[i]
      if (!a.isFinite() || !b.isFinite() || !c.isFinite()) {
        return FdBvpResult.Err(
          FdBvpFailure.NonFiniteEvaluation(
            "linear_operator",
            i,
            "Non-finite discrete operator entry at node $i",
          ),
        )
      }
      sys.lower[i] = a
      sys.main[i] = b
      sys.upper[i] = c
      sys.rhs[i] = ri
    }

    // Right boundary row (does not evaluate ODE callbacks).
    val right = problem.rightBc
    if (right.isDirichlet) {
      sys.d0 = 0.0
      sys.d1 = 0.0
      sys.d2 = right.alpha
    } else {
      sys.d0 = right.beta * stencils.wR0
      sys.d1 = right.beta * stencils.wR1
      sys.d2 = right.alpha + right.beta * stencils.wR2
    }
    sys.rhs[n - 1] = right.rhs

    if (!sys.c00.isFinite() || !sys.c01.isFinite() || !sys.c02.isFinite() ||
      !sys.d0.isFinite() || !sys.d1.isFinite() || !sys.d2.isFinite()
    ) {
      return FdBvpResult.Err(
        FdBvpFailure.NonFiniteEvaluation(
          "boundary_operator",
          null,
          "Non-finite discrete boundary operator entry",
        ),
      )
    }

    val solveOutcome = when (val res = solveBandedSystem(sys, mode, config.pivotTol)) {
      is InternalResult.Err -> return FdBvpResult.Err(res.failure)
      is InternalResult.Ok -> res.value
    }

    val y = solveOutcome.solution
    val yPrime = DoubleArray(n)
    stencils.computeYPrimeInto(y, yPrime)?.let { return FdBvpResult.Err(it) }

    // Recompute final residual on the original unequilibrated equations.
    val resVec = DoubleArray(n)
    val resInf = when (val rr = computeLinearResidual(problem, stencils, y, yPrime, pVals, qVals, rhsVals, resVec)) {
      is InternalResult.Err -> return FdBvpResult.Err(rr.failure)
      is InternalResult.Ok -> rr.value
    }
    var refScale = max(abs(left.rhs), abs(right.rhs))
    for (i in 1 until n - 1) {
      val av = abs(rhsVals[i])
      if (av > refScale) refScale = av
    }
    val relRes = computeRelativeResidual(resInf, refScale)
    val peclet = computePecletSummary(stencils, pVals)

    val warnings = LinkedHashSet<FdBvpWarning>()
    if (stencils.extremeStretching) warnings.add(FdBvpWarning.EXTREME_GRID_STRETCHING)
    if (peclet.maxPeclet > PECLET_WARNING_THRESHOLD) warnings.add(FdBvpWarning.CONVECTION_DOMINATED)
    checkConditionWarning(solveOutcome.conditionEstimate, config.highConditionThreshold, warnings)

    val diagnostics = FdBvpDiagnostics.create(
      nodeCount = n,
      maxSpacingRatio = stencils.maxSpacingRatio,
      residualInfNorm = resInf,
      relativeResidual = relRes,
      linearSolveMode = mode,
      newtonIterations = 0,
      backtrackCount = 0,
      maxCellPeclet = peclet.maxPeclet,
      maxCellPecletNodeIndex = peclet.maxNodeIndex,
      conditionEstimate = solveOutcome.conditionEstimate,
      warnings = warnings,
      leftBoundarySwapped = solveOutcome.leftSwapped,
      rightBoundarySwapped = solveOutcome.rightSwapped,
      functionEvaluations = funcEvals,
      jacobianEvaluations = 1,
    )
    return FdBvpResult.Ok(FdBvpSolution.create(x, y, yPrime, diagnostics))
  }

  private fun computeLinearResidual(
    problem: FdBvpProblem.Linear,
    stencils: GridStencils,
    y: DoubleArray,
    yPrime: DoubleArray,
    pVals: DoubleArray,
    qVals: DoubleArray,
    rhsVals: DoubleArray,
    out: DoubleArray,
  ): InternalResult<Double> {
    val n = y.size
    val r0 = compensatedResidualLeft(problem.leftBc, y[0], yPrime[0])
      ?: return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("residual", 0, "Left BC residual overflowed"))
    out[0] = r0
    var maxAbs = abs(r0)
    for (i in 1 until n - 1) {
      val acc = NeumaierAccumulator()
      val y2 = stencils.d2L[i] * y[i - 1] + stencils.d2C[i] * y[i] + stencils.d2R[i] * y[i + 1]
      if (!acc.add(y2) || !acc.add(-pVals[i] * yPrime[i]) || !acc.add(-qVals[i] * y[i]) || !acc.add(-rhsVals[i])) {
        return InternalResult.Err(
          FdBvpFailure.NonFiniteEvaluation("residual", i, "Linear residual overflowed at node $i"),
        )
      }
      val ri = acc.resultOrNull()
        ?: return InternalResult.Err(
          FdBvpFailure.NonFiniteEvaluation("residual", i, "Linear residual overflowed at node $i"),
        )
      out[i] = ri
      val av = abs(ri)
      if (av > maxAbs) maxAbs = av
    }
    val rLast = compensatedResidualRight(problem.rightBc, y[n - 1], yPrime[n - 1])
      ?: return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("residual", n - 1, "Right BC residual overflowed"))
    out[n - 1] = rLast
    val avLast = abs(rLast)
    if (avLast > maxAbs) maxAbs = avLast
    return InternalResult.Ok(MathTolerances.canonicalizeZero(maxAbs))
  }

  private fun solveNonlinearInternal(
    problem: FdBvpProblem.Nonlinear,
    x: DoubleArray,
    stencils: GridStencils,
    config: FdBvpConfig,
    mode: FdLinearSolveMode,
  ): FdBvpResult {
    val n = x.size
    val y = when (val init = buildInitialGuess(problem, x)) {
      is InternalResult.Err -> return FdBvpResult.Err(init.failure)
      is InternalResult.Ok -> init.value
    }

    val yPrime = DoubleArray(n)
    val fVals = DoubleArray(n)
    val res = DoubleArray(n)
    val trialY = DoubleArray(n)
    val trialYPrime = DoubleArray(n)
    val trialF = DoubleArray(n)
    val trialRes = DoubleArray(n)
    val dfDyVals = DoubleArray(n)
    val dfDyPrimeVals = DoubleArray(n)
    val evalCounter = IntArray(2) // [0] = f evals, [1] = Jacobian evals

    var residualInf = when (val ev = evaluateNonlinearResidual(problem, x, stencils, y, yPrime, fVals, res, evalCounter)) {
      is InternalResult.Err -> return FdBvpResult.Err(ev.failure)
      is InternalResult.Ok -> ev.value
    }

    val bcScale = max(abs(problem.leftBc.rhs), abs(problem.rightBc.rhs))
    var lastCondEstimate: ConditionEstimate? = null
    var lastLeftSwapped = false
    var lastRightSwapped = false
    var totalBacktracks = 0
    var iterationsUsed = 0
    var converged = false

    val initialTolScale = computeNonlinearScale(bcScale, fVals)
    if (residualInf <= config.residualAbsTol + config.residualRelTol * initialTolScale) {
      converged = true
    }

    while (!converged && iterationsUsed < config.maxNewtonIterations) {
      if (config.isCancelled()) {
        return FdBvpResult.Err(FdBvpFailure.Cancelled("newton_loop", iterationsUsed))
      }

      // Compute partials df/dy and df/dy' at current iterate (y, yPrime).
      evaluateNonlinearPartials(problem, x, y, yPrime, fVals, dfDyVals, dfDyPrimeVals, evalCounter)?.let {
        return FdBvpResult.Err(it)
      }
      evalCounter[1]++

      val sys = assembleNonlinearJacobian(problem, stencils, dfDyVals, dfDyPrimeVals, res)
        ?: return FdBvpResult.Err(
          FdBvpFailure.NonFiniteEvaluation(
            "newton_jacobian",
            null,
            "Non-finite entry in Newton Jacobian assembly",
          ),
        )

      val solveOutcome = when (val sr = solveBandedSystem(sys, mode, config.pivotTol)) {
        is InternalResult.Err -> return FdBvpResult.Err(sr.failure)
        is InternalResult.Ok -> sr.value
      }
      lastCondEstimate = solveOutcome.conditionEstimate
      lastLeftSwapped = solveOutcome.leftSwapped
      lastRightSwapped = solveOutcome.rightSwapped

      val step = solveOutcome.solution
      var stepInf = 0.0
      for (i in 0 until n) {
        val av = abs(step[i])
        if (av > stepInf) stepInf = av
      }

      // Armijo backtracking on overflow-safe scaled 0.5 * ||R||_2^2.
      var alpha = 1.0
      var accepted = false
      var trialResInf = Double.POSITIVE_INFINITY
      var stepBacktracks = 0

      for (bt in 0..MAX_BACKTRACK_STEPS) {
        if (config.isCancelled()) {
          return FdBvpResult.Err(FdBvpFailure.Cancelled("line_search", iterationsUsed))
        }
        var validTrial = true
        for (i in 0 until n) {
          val yi = y[i] + alpha * step[i]
          if (!yi.isFinite()) {
            validTrial = false
            break
          }
          trialY[i] = MathTolerances.canonicalizeZero(yi)
        }
        if (validTrial) {
          when (val tr = evaluateNonlinearResidual(problem, x, stencils, trialY, trialYPrime, trialF, trialRes, evalCounter)) {
            is InternalResult.Ok -> {
              trialResInf = tr.value
              if (armijoAccepted(res, residualInf, trialRes, trialResInf, alpha)) {
                accepted = true
                break
              }
            }
            is InternalResult.Err -> {
              // If trial evaluation fails only at full/large step due to domain/overflow, backtrack.
              if (bt == MAX_BACKTRACK_STEPS) {
                return FdBvpResult.Err(tr.failure)
              }
            }
          }
        }
        if (alpha <= MIN_BACKTRACK_ALPHA) break
        alpha *= 0.5
        stepBacktracks++
      }

      totalBacktracks += stepBacktracks
      iterationsUsed++

      if (!accepted) {
        return FdBvpResult.Err(
          FdBvpFailure.LineSearchFailed(
            iteration = iterationsUsed,
            residualInfNorm = residualInf,
            detail = "Armijo backtracking failed after $stepBacktracks halvings (stepInf=$stepInf)",
          ),
        )
      }

      val actualStepInf = alpha * stepInf
      var yInf = 0.0
      for (i in 0 until n) {
        y[i] = trialY[i]
        yPrime[i] = trialYPrime[i]
        fVals[i] = trialF[i]
        res[i] = trialRes[i]
        val av = abs(y[i])
        if (av > yInf) yInf = av
      }
      residualInf = trialResInf

      val tolScale = computeNonlinearScale(bcScale, fVals)
      if (residualInf <= config.residualAbsTol + config.residualRelTol * tolScale) {
        converged = true
      } else if (actualStepInf <= MathTolerances.MACHINE_EPSILON_DOUBLE * max(1.0, yInf)) {
        return FdBvpResult.Err(
          FdBvpFailure.Stagnated(
            iteration = iterationsUsed,
            residualInfNorm = residualInf,
            stepInfNorm = actualStepInf,
            detail = "Newton step stagnated at machine precision before residual tolerance was met",
          ),
        )
      }
    }

    if (!converged) {
      return FdBvpResult.Err(
        FdBvpFailure.MaxIterationsExceeded(
          iterations = iterationsUsed,
          residualInfNorm = residualInf,
          detail = "Newton iteration limit (${config.maxNewtonIterations}) exceeded with residualInf=$residualInf",
        ),
      )
    }

    // Re-evaluate final df/dy' at converged solution for accurate cell Peclet reporting.
    evaluateNonlinearPartials(problem, x, y, yPrime, fVals, dfDyVals, dfDyPrimeVals, evalCounter)?.let {
      return FdBvpResult.Err(it)
    }
    val peclet = computePecletSummary(stencils, dfDyPrimeVals)
    val finalScale = computeNonlinearScale(bcScale, fVals)
    val relRes = computeRelativeResidual(residualInf, finalScale)

    val warnings = LinkedHashSet<FdBvpWarning>()
    if (stencils.extremeStretching) warnings.add(FdBvpWarning.EXTREME_GRID_STRETCHING)
    if (peclet.maxPeclet > PECLET_WARNING_THRESHOLD) warnings.add(FdBvpWarning.CONVECTION_DOMINATED)
    checkConditionWarning(lastCondEstimate, config.highConditionThreshold, warnings)

    val diagnostics = FdBvpDiagnostics.create(
      nodeCount = n,
      maxSpacingRatio = stencils.maxSpacingRatio,
      residualInfNorm = residualInf,
      relativeResidual = relRes,
      linearSolveMode = mode,
      newtonIterations = iterationsUsed,
      backtrackCount = totalBacktracks,
      maxCellPeclet = peclet.maxPeclet,
      maxCellPecletNodeIndex = peclet.maxNodeIndex,
      conditionEstimate = lastCondEstimate,
      warnings = warnings,
      leftBoundarySwapped = lastLeftSwapped,
      rightBoundarySwapped = lastRightSwapped,
      functionEvaluations = evalCounter[0],
      jacobianEvaluations = evalCounter[1],
    )
    return FdBvpResult.Ok(FdBvpSolution.create(x, y, yPrime, diagnostics))
  }

  private fun buildInitialGuess(
    problem: FdBvpProblem.Nonlinear,
    x: DoubleArray,
  ): InternalResult<DoubleArray> {
    val n = x.size
    val y = DoubleArray(n)
    val guessFn = problem.initialGuess
    if (guessFn != null) {
      for (i in 0 until n) {
        val yi = guessFn(x[i])
        if (!yi.isFinite()) {
          return InternalResult.Err(
            FdBvpFailure.NonFiniteEvaluation(
              "initialGuess",
              i,
              "Non-finite initial guess at x=${x[i]}: $yi",
            ),
          )
        }
        y[i] = MathTolerances.canonicalizeZero(yi)
      }
      return InternalResult.Ok(y)
    }

    val left = problem.leftBc
    val right = problem.rightBc
    val span = x[n - 1] - x[0]
    when {
      left.isDirichlet && right.isDirichlet -> {
        val y0 = left.rhs / left.alpha
        val y1 = right.rhs / right.alpha
        for (i in 0 until n) {
          val t = (x[i] - x[0]) / span
          y[i] = MathTolerances.canonicalizeZero(y0 + t * (y1 - y0))
        }
      }
      left.isDirichlet && right.alpha == 0.0 -> {
        val y0 = left.rhs / left.alpha
        val slope = right.rhs / right.beta
        for (i in 0 until n) {
          y[i] = MathTolerances.canonicalizeZero(y0 + slope * (x[i] - x[0]))
        }
      }
      left.alpha == 0.0 && right.isDirichlet -> {
        val y1 = right.rhs / right.alpha
        val slope = left.rhs / left.beta
        for (i in 0 until n) {
          y[i] = MathTolerances.canonicalizeZero(y1 + slope * (x[i] - x[n - 1]))
        }
      }
      else -> {
        // Default zero profile for Robin / Neumann-Neumann without user guess.
        for (i in 0 until n) y[i] = 0.0
      }
    }
    for (i in 0 until n) {
      if (!y[i].isFinite()) {
        return InternalResult.Err(
          FdBvpFailure.NonFiniteEvaluation("initialGuess", i, "Generated initial guess overflowed at index $i"),
        )
      }
    }
    return InternalResult.Ok(y)
  }

  private fun evaluateNonlinearResidual(
    problem: FdBvpProblem.Nonlinear,
    x: DoubleArray,
    stencils: GridStencils,
    y: DoubleArray,
    yPrimeOut: DoubleArray,
    fValsOut: DoubleArray,
    resOut: DoubleArray,
    evalCounter: IntArray,
  ): InternalResult<Double> {
    val n = x.size
    stencils.computeYPrimeInto(y, yPrimeOut)?.let { return InternalResult.Err(it) }

    val r0 = compensatedResidualLeft(problem.leftBc, y[0], yPrimeOut[0])
      ?: return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("residual", 0, "Left BC residual overflowed"))
    resOut[0] = r0
    var maxAbs = abs(r0)

    for (i in 1 until n - 1) {
      val fi = problem.f(x[i], y[i], yPrimeOut[i])
      evalCounter[0]++
      if (!fi.isFinite()) {
        return InternalResult.Err(
          FdBvpFailure.NonFiniteEvaluation(
            "f(x, y, y')",
            i,
            "Non-finite f(${x[i]}, ${y[i]}, ${yPrimeOut[i]})=$fi",
          ),
        )
      }
      fValsOut[i] = fi
      val y2 = stencils.d2L[i] * y[i - 1] + stencils.d2C[i] * y[i] + stencils.d2R[i] * y[i + 1]
      val ri = MathTolerances.canonicalizeZero(y2 - fi)
      if (!ri.isFinite()) {
        return InternalResult.Err(
          FdBvpFailure.NonFiniteEvaluation("residual", i, "Non-finite residual at interior node $i"),
        )
      }
      resOut[i] = ri
      val av = abs(ri)
      if (av > maxAbs) maxAbs = av
    }

    val rLast = compensatedResidualRight(problem.rightBc, y[n - 1], yPrimeOut[n - 1])
      ?: return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("residual", n - 1, "Right BC residual overflowed"))
    resOut[n - 1] = rLast
    val avLast = abs(rLast)
    if (avLast > maxAbs) maxAbs = avLast

    return InternalResult.Ok(MathTolerances.canonicalizeZero(maxAbs))
  }

  private fun evaluateNonlinearPartials(
    problem: FdBvpProblem.Nonlinear,
    x: DoubleArray,
    y: DoubleArray,
    yPrime: DoubleArray,
    fBase: DoubleArray,
    dfDyOut: DoubleArray,
    dfDyPrimeOut: DoubleArray,
    evalCounter: IntArray,
  ): FdBvpFailure? {
    val n = x.size
    val analyticDy = problem.dfDy
    val analyticDyp = problem.dfDyPrime

    for (i in 1 until n - 1) {
      val xi = x[i]
      val yi = y[i]
      val ypi = yPrime[i]
      val f0 = fBase[i]

      val dDy = if (analyticDy != null) {
        evalCounter[0]++
        analyticDy(xi, yi, ypi)
      } else {
        when (val fd = finiteDifferencePartial(yi, { v -> problem.f(xi, v, ypi) }, f0, evalCounter)) {
          is InternalResult.Err -> return FdBvpFailure.NonFiniteDerivative(
            "df/dy",
            i,
            "Failed to compute finite-difference df/dy at node $i",
          )
          is InternalResult.Ok -> fd.value
        }
      }
      if (!dDy.isFinite()) {
        return FdBvpFailure.NonFiniteDerivative("df/dy", i, "Non-finite df/dy=$dDy at node $i")
      }
      dfDyOut[i] = MathTolerances.canonicalizeZero(dDy)

      val dDyp = if (analyticDyp != null) {
        evalCounter[0]++
        analyticDyp(xi, yi, ypi)
      } else {
        when (val fd = finiteDifferencePartial(ypi, { v -> problem.f(xi, yi, v) }, f0, evalCounter)) {
          is InternalResult.Err -> return FdBvpFailure.NonFiniteDerivative(
            "df/dy'",
            i,
            "Failed to compute finite-difference df/dy' at node $i",
          )
          is InternalResult.Ok -> fd.value
        }
      }
      if (!dDyp.isFinite()) {
        return FdBvpFailure.NonFiniteDerivative("df/dy'", i, "Non-finite df/dy'=$dDyp at node $i")
      }
      dfDyPrimeOut[i] = MathTolerances.canonicalizeZero(dDyp)
    }
    return null
  }

  private fun finiteDifferencePartial(
    v: Double,
    eval: (Double) -> Double,
    f0: Double,
    evalCounter: IntArray,
  ): InternalResult<Double> {
    val h = max(FD_STEP_FACTOR * max(1.0, abs(v)), MathTolerances.MIN_NORMAL_DOUBLE)
    val vp = v + h
    val vm = v - h
    val fp = if (vp.isFinite() && vp != v) {
      evalCounter[0]++
      eval(vp)
    } else {
      Double.NaN
    }
    val fm = if (vm.isFinite() && vm != v) {
      evalCounter[0]++
      eval(vm)
    } else {
      Double.NaN
    }
    if (fp.isFinite() && fm.isFinite()) {
      val denom = vp - vm
      if (denom.isFinite() && denom > 0.0) {
        val slope = (fp - fm) / denom
        if (slope.isFinite()) return InternalResult.Ok(slope)
      }
    }
    if (fp.isFinite()) {
      val denom = vp - v
      if (denom.isFinite() && denom > 0.0) {
        val slope = (fp - f0) / denom
        if (slope.isFinite()) return InternalResult.Ok(slope)
      }
    }
    if (fm.isFinite()) {
      val denom = v - vm
      if (denom.isFinite() && denom > 0.0) {
        val slope = (f0 - fm) / denom
        if (slope.isFinite()) return InternalResult.Ok(slope)
      }
    }
    return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("fd_partial", null, "Non-finite FD partial"))
  }

  private fun assembleNonlinearJacobian(
    problem: FdBvpProblem.Nonlinear,
    stencils: GridStencils,
    dfDy: DoubleArray,
    dfDyPrime: DoubleArray,
    res: DoubleArray,
  ): BandedSystem? {
    val n = stencils.nodeCount
    val sys = BandedSystem(n)

    val left = problem.leftBc
    if (left.isDirichlet) {
      sys.c00 = left.alpha
      sys.c01 = 0.0
      sys.c02 = 0.0
    } else {
      sys.c00 = left.alpha + left.beta * stencils.wL0
      sys.c01 = left.beta * stencils.wL1
      sys.c02 = left.beta * stencils.wL2
    }
    sys.rhs[0] = MathTolerances.canonicalizeZero(-res[0])

    for (i in 1 until n - 1) {
      val q = dfDy[i]
      val p = dfDyPrime[i]
      val a = stencils.d2L[i] - p * stencils.d1L[i]
      val b = stencils.d2C[i] - p * stencils.d1C[i] - q
      val c = stencils.d2R[i] - p * stencils.d1R[i]
      if (!a.isFinite() || !b.isFinite() || !c.isFinite()) return null
      sys.lower[i] = a
      sys.main[i] = b
      sys.upper[i] = c
      sys.rhs[i] = MathTolerances.canonicalizeZero(-res[i])
    }

    val right = problem.rightBc
    if (right.isDirichlet) {
      sys.d0 = 0.0
      sys.d1 = 0.0
      sys.d2 = right.alpha
    } else {
      sys.d0 = right.beta * stencils.wR0
      sys.d1 = right.beta * stencils.wR1
      sys.d2 = right.alpha + right.beta * stencils.wR2
    }
    sys.rhs[n - 1] = MathTolerances.canonicalizeZero(-res[n - 1])

    if (!sys.c00.isFinite() || !sys.c01.isFinite() || !sys.c02.isFinite() ||
      !sys.d0.isFinite() || !sys.d1.isFinite() || !sys.d2.isFinite()
    ) {
      return null
    }
    return sys
  }

  private fun armijoAccepted(
    res: DoubleArray,
    resInf: Double,
    trialRes: DoubleArray,
    trialResInf: Double,
    alpha: Double,
  ): Boolean {
    val scale = max(resInf, trialResInf)
    if (scale == 0.0) return true
    if (!scale.isFinite()) return false
    var baseSq = 0.0
    var trialSq = 0.0
    for (i in res.indices) {
      val rb = res[i] / scale
      val rt = trialRes[i] / scale
      baseSq += rb * rb
      trialSq += rt * rt
    }
    if (!baseSq.isFinite() || !trialSq.isFinite()) return false
    return trialSq <= (1.0 - 2.0 * ARMIJO_C1 * alpha) * baseSq
  }

  private fun solveBandedSystem(
    sys: BandedSystem,
    mode: FdLinearSolveMode,
    pivotTolOverride: Double?,
  ): InternalResult<LinearSolveOutcome> {
    return when (mode) {
      FdLinearSolveMode.DENSE_LU -> solveDenseLu(sys, pivotTolOverride)
      FdLinearSolveMode.TRIDIAGONAL_PIVOTED -> solveEquilibratedTridiagonal(sys, pivotTolOverride)
    }
  }

  private fun solveDenseLu(
    sys: BandedSystem,
    pivotTolOverride: Double?,
  ): InternalResult<LinearSolveOutcome> {
    val n = sys.n
    val data = DoubleArray(n * n)
    data[0] = sys.c00
    data[1] = sys.c01
    data[2] = sys.c02
    for (i in 1 until n - 1) {
      val rowOff = i * n
      data[rowOff + i - 1] = sys.lower[i]
      data[rowOff + i] = sys.main[i]
      data[rowOff + i + 1] = sys.upper[i]
    }
    val lastOff = (n - 1) * n
    data[lastOff + n - 3] = sys.d0
    data[lastOff + n - 2] = sys.d1
    data[lastOff + n - 1] = sys.d2

    val dense = when (val dm = DenseMatrix.fromRowMajor(n, n, data)) {
      is LinearAlgebraResult.Err -> return InternalResult.Err(mapLinearAlgebraFailure(dm.failure))
      is LinearAlgebraResult.Ok -> dm.value
    }
    val pt = pivotTolOverride ?: LuDecomposition.defaultPivotTolerance(n)
    val lu = when (val fac = LuDecomposition.factorize(dense, pt)) {
      is LinearAlgebraResult.Err -> return InternalResult.Err(mapLinearAlgebraFailure(fac.failure))
      is LinearAlgebraResult.Ok -> fac.value
    }
    val x = when (val sol = lu.solve(sys.rhs)) {
      is LinearAlgebraResult.Err -> return InternalResult.Err(mapLinearAlgebraFailure(sol.failure))
      is LinearAlgebraResult.Ok -> sol.value
    }
    val cond = when (val cr = MatrixNorms.estimateConditionNumberInf(lu)) {
      is LinearAlgebraResult.Ok -> cr.value
      is LinearAlgebraResult.Err -> null
    }
    return InternalResult.Ok(
      LinearSolveOutcome(
        solution = x,
        conditionEstimate = cond,
        leftSwapped = false,
        rightSwapped = false,
      ),
    )
  }

  /**
   * Approved Stage 2B-10A-S `O(N)` global row equilibration + disjoint left/right boundary-row
   * Case A/B elimination into [TridiagonalMatrix.factorizePivoted].
   *
   * Requires `sys.n >= 4` so left pair `{0, 1}` and right pair `{N-2, N-1}` are strictly disjoint.
   */
  private fun solveEquilibratedTridiagonal(
    sys: BandedSystem,
    pivotTolOverride: Double?,
  ): InternalResult<LinearSolveOutcome> {
    val n = sys.n
    require(n >= 4) { "Equilibrated tridiagonal elimination requires N >= 4, got $n" }

    // 1. Global row equilibration on all rows i = 0..N-1.
    val s0 = max(abs(sys.c00), max(abs(sys.c01), abs(sys.c02)))
    if (!s0.isFinite()) {
      return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("row_scale", 0, "Non-finite left BC row"))
    }
    if (s0 == 0.0) {
      return InternalResult.Err(FdBvpFailure.SingularSystem(null, "Zero left boundary row"))
    }
    var u0 = sys.c00 / s0
    var u1 = sys.c01 / s0
    var u2 = sys.c02 / s0
    var g0 = sys.rhs[0] / s0
    if (!g0.isFinite()) {
      return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("equilibrated_rhs", 0, "Scaled RHS overflowed at row 0"))
    }

    val eqLower = DoubleArray(n)
    val eqMain = DoubleArray(n)
    val eqUpper = DoubleArray(n)
    val eqRhs = DoubleArray(n)

    for (i in 1 until n - 1) {
      val si = max(abs(sys.lower[i]), max(abs(sys.main[i]), abs(sys.upper[i])))
      if (!si.isFinite()) {
        return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("row_scale", i, "Non-finite interior row $i"))
      }
      if (si == 0.0) {
        return InternalResult.Err(FdBvpFailure.SingularSystem(null, "Zero interior row at node $i"))
      }
      val gr = sys.rhs[i] / si
      if (!gr.isFinite()) {
        return InternalResult.Err(
          FdBvpFailure.NonFiniteEvaluation("equilibrated_rhs", i, "Scaled RHS overflowed at row $i"),
        )
      }
      eqLower[i] = sys.lower[i] / si
      eqMain[i] = sys.main[i] / si
      eqUpper[i] = sys.upper[i] / si
      eqRhs[i] = gr
    }

    val sLast = max(abs(sys.d0), max(abs(sys.d1), abs(sys.d2)))
    if (!sLast.isFinite()) {
      return InternalResult.Err(FdBvpFailure.NonFiniteEvaluation("row_scale", n - 1, "Non-finite right BC row"))
    }
    if (sLast == 0.0) {
      return InternalResult.Err(FdBvpFailure.SingularSystem(null, "Zero right boundary row"))
    }
    var q0 = sys.d0 / sLast
    var q1 = sys.d1 / sLast
    var q2 = sys.d2 / sLast
    var gLast = sys.rhs[n - 1] / sLast
    if (!gLast.isFinite()) {
      return InternalResult.Err(
        FdBvpFailure.NonFiniteEvaluation("equilibrated_rhs", n - 1, "Scaled RHS overflowed at row ${n - 1}"),
      )
    }

    // 2. Left boundary Case A/B elimination on rows (0, 1), cols (0, 1, 2).
    var v0 = eqLower[1]
    var v1 = eqMain[1]
    var v2 = eqUpper[1]
    var g1 = eqRhs[1]
    var leftSwapped = false
    if (u2 != 0.0) {
      if (abs(v2) >= abs(u2)) {
        // Case A: no swap, |mL| <= 1.
        val mL = u2 / v2
        val nu0 = u0 - mL * v0
        val nu1 = u1 - mL * v1
        val ng0 = g0 - mL * g1
        if (!ng0.isFinite()) {
          return InternalResult.Err(
            FdBvpFailure.NonFiniteEvaluation("left_elimination", 0, "Left boundary RHS elimination overflowed"),
          )
        }
        u0 = nu0
        u1 = nu1
        u2 = 0.0
        g0 = ng0
      } else {
        // Case B: swap rows 0 and 1 (both supported on {0, 1, 2}), |mL| < 1.
        val mL = v2 / u2
        val nu0 = v0 - mL * u0
        val nu1 = v1 - mL * u1
        val ng0 = g1 - mL * g0
        if (!ng0.isFinite()) {
          return InternalResult.Err(
            FdBvpFailure.NonFiniteEvaluation("left_elimination", 0, "Left boundary RHS swap elimination overflowed"),
          )
        }
        val oldU0 = u0
        val oldU1 = u1
        val oldU2 = u2
        val oldG0 = g0
        u0 = nu0
        u1 = nu1
        u2 = 0.0
        g0 = ng0
        v0 = oldU0
        v1 = oldU1
        v2 = oldU2
        g1 = oldG0
        leftSwapped = true
      }
    }

    // 3. Right boundary Case A/B elimination on rows (N-2, N-1), cols (N-3, N-2, N-1).
    var p0 = eqLower[n - 2]
    var p1 = eqMain[n - 2]
    var p2 = eqUpper[n - 2]
    var gN2 = eqRhs[n - 2]
    var rightSwapped = false
    if (q0 != 0.0) {
      if (abs(p0) >= abs(q0)) {
        // Case A: no swap, |mR| <= 1.
        val mR = q0 / p0
        val nq1 = q1 - mR * p1
        val nq2 = q2 - mR * p2
        val ngLast = gLast - mR * gN2
        if (!ngLast.isFinite()) {
          return InternalResult.Err(
            FdBvpFailure.NonFiniteEvaluation("right_elimination", n - 1, "Right boundary RHS elimination overflowed"),
          )
        }
        q0 = 0.0
        q1 = nq1
        q2 = nq2
        gLast = ngLast
      } else {
        // Case B: swap rows N-2 and N-1 (both supported on {N-3, N-2, N-1}), |mR| < 1.
        val mR = p0 / q0
        val nq1 = p1 - mR * q1
        val nq2 = p2 - mR * q2
        val ngLast = gN2 - mR * gLast
        if (!ngLast.isFinite()) {
          return InternalResult.Err(
            FdBvpFailure.NonFiniteEvaluation("right_elimination", n - 1, "Right boundary RHS swap elimination overflowed"),
          )
        }
        val oldQ0 = q0
        val oldQ1 = q1
        val oldQ2 = q2
        val oldGLast = gLast
        q0 = 0.0
        q1 = nq1
        q2 = nq2
        gLast = ngLast
        p0 = oldQ0
        p1 = oldQ1
        p2 = oldQ2
        gN2 = oldGLast
        rightSwapped = true
      }
    }

    // 4. Pack into exact TridiagonalMatrix arrays (lower/upper length N-1, main length N).
    val triLower = DoubleArray(n - 1)
    val triMain = DoubleArray(n)
    val triUpper = DoubleArray(n - 1)
    val triRhs = DoubleArray(n)

    triMain[0] = u0
    triUpper[0] = u1
    triRhs[0] = g0

    triLower[0] = v0
    triMain[1] = v1
    triUpper[1] = v2
    triRhs[1] = g1

    for (i in 2 until n - 2) {
      triLower[i - 1] = eqLower[i]
      triMain[i] = eqMain[i]
      triUpper[i] = eqUpper[i]
      triRhs[i] = eqRhs[i]
    }

    triLower[n - 3] = p0
    triMain[n - 2] = p1
    triUpper[n - 2] = p2
    triRhs[n - 2] = gN2

    triLower[n - 2] = q1
    triMain[n - 1] = q2
    triRhs[n - 1] = gLast

    val tri = when (val cr = TridiagonalMatrix.create(triLower, triMain, triUpper)) {
      is LinearAlgebraResult.Err -> return InternalResult.Err(mapLinearAlgebraFailure(cr.failure))
      is LinearAlgebraResult.Ok -> cr.value
    }
    val pt = pivotTolOverride ?: TridiagonalMatrix.defaultPivotTolerance(n)
    val factor = when (val fr = tri.factorizePivoted(pt)) {
      is LinearAlgebraResult.Err -> return InternalResult.Err(mapLinearAlgebraFailure(fr.failure))
      is LinearAlgebraResult.Ok -> fr.value
    }
    val x = when (val sr = factor.solvePivoted(triRhs)) {
      is LinearAlgebraResult.Err -> return InternalResult.Err(mapLinearAlgebraFailure(sr.failure))
      is LinearAlgebraResult.Ok -> sr.value
    }
    return InternalResult.Ok(
      LinearSolveOutcome(
        solution = x,
        conditionEstimate = null,
        leftSwapped = leftSwapped,
        rightSwapped = rightSwapped,
      ),
    )
  }

  private fun mapLinearAlgebraFailure(failure: LinearAlgebraFailure): FdBvpFailure = when (failure) {
    is LinearAlgebraFailure.ExactZeroPivot ->
      FdBvpFailure.SingularSystem(failure, failure.detail)
    is LinearAlgebraFailure.NearSingularPivot ->
      FdBvpFailure.SingularSystem(failure, failure.detail)
    is LinearAlgebraFailure.ZeroPivot ->
      FdBvpFailure.SingularSystem(failure, failure.detail)
    is LinearAlgebraFailure.RankDeficient ->
      FdBvpFailure.SingularSystem(failure, failure.detail)
    is LinearAlgebraFailure.NonFiniteInput ->
      FdBvpFailure.NonFiniteEvaluation("linear_solve", null, failure.detail)
    is LinearAlgebraFailure.NonFiniteOutput ->
      FdBvpFailure.NonFiniteEvaluation("linear_solve", null, failure.detail)
    else -> FdBvpFailure.InvalidInput(failure.toString())
  }

  private fun compensatedResidualLeft(bc: FdBoundaryCondition, y0: Double, yp0: Double): Double? {
    val acc = NeumaierAccumulator()
    if (!acc.add(bc.alpha * y0) || !acc.add(bc.beta * yp0) || !acc.add(-bc.rhs)) return null
    return acc.resultOrNull()
  }

  private fun compensatedResidualRight(bc: FdBoundaryCondition, yLast: Double, ypLast: Double): Double? {
    val acc = NeumaierAccumulator()
    if (!acc.add(bc.alpha * yLast) || !acc.add(bc.beta * ypLast) || !acc.add(-bc.rhs)) return null
    return acc.resultOrNull()
  }

  private fun computeNonlinearScale(bcScale: Double, fVals: DoubleArray): Double {
    var scale = bcScale
    for (i in 1 until fVals.size - 1) {
      val av = abs(fVals[i])
      if (av > scale) scale = av
    }
    return scale
  }

  private fun computeRelativeResidual(resInf: Double, refScale: Double): RatioValue {
    if (refScale == 0.0) return RatioValue.Undefined(UndefinedRatioReason.ZERO_REFERENCE)
    val ratio = resInf / refScale
    return if (ratio.isFinite()) {
      RatioValue.Defined(MathTolerances.canonicalizeZero(ratio))
    } else {
      RatioValue.Undefined(UndefinedRatioReason.OVERFLOW)
    }
  }

  private fun computePecletSummary(stencils: GridStencils, pVals: DoubleArray): PecletSummary {
    val n = stencils.nodeCount
    var maxPe = 0.0
    var maxIdx = 1
    for (i in 1 until n - 1) {
      val p = pVals[i]
      if (p == 0.0) continue
      val hSide = if (p >= 0.0) stencils.h[i - 1] else stencils.h[i]
      val pe = 0.5 * abs(p) * hSide
      if (pe > maxPe) {
        maxPe = pe
        maxIdx = i
      }
    }
    return PecletSummary(MathTolerances.canonicalizeZero(maxPe), maxIdx)
  }

  private fun checkConditionWarning(
    cond: ConditionEstimate?,
    threshold: Double,
    warnings: MutableSet<FdBvpWarning>,
  ) {
    val v = cond?.value
    if (v is RatioValue.Defined && v.value > threshold) {
      warnings.add(FdBvpWarning.HIGH_CONDITION_ESTIMATE)
    }
  }
}
