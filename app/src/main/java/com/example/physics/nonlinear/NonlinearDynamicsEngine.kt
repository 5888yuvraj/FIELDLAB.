package com.example.physics.nonlinear

import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import com.example.physics.math.OdeSystem
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM nonlinear dynamics and chaos engine (`Branch A`, group **`A-I`**, `A121–A126`,
 * grouped outline per `DQI-002` — no fabricated individual A concept IDs).
 *
 * Reuses EF-4 [DenseMatrix]/[LuDecomposition] and EF-5 [AdaptiveOdeSolver] (Dormand–Prince 5(4)).
 * Explicit caveats: Lyapunov exponents and Poincaré sections are finite-time numerical estimates,
 * not asymptotic ergodic proofs.
 */
object NonlinearDynamicsEngine {
  const val MAX_ITERATIONS: Int = 100_000
  const val MAX_DIMENSION: Int = 12
  private const val DEFAULT_FD_STEP = 1e-6

  // ---- Standard continuous chaotic systems ----

  /** Lorenz system: `ẋ = σ(y - x)`, `ẏ = x(ρ - z) - y`, `ż = x y - β z`. */
  fun lorenzSystem(sigma: Double = 10.0, rho: Double = 28.0, beta: Double = 8.0 / 3.0): DynamicalSystem =
    DynamicalSystem { _, s ->
      val x = s[0]; val y = s[1]; val z = s[2]
      doubleArrayOf(sigma * (y - x), x * (rho - z) - y, x * y - beta * z)
    }

  /** Rössler system: `ẋ = -y - z`, `ẏ = x + a y`, `ż = b + z(x - c)`. */
  fun rosslerSystem(a: Double = 0.2, b: Double = 0.2, c: Double = 5.7): DynamicalSystem =
    DynamicalSystem { _, s ->
      val x = s[0]; val y = s[1]; val z = s[2]
      doubleArrayOf(-y - z, x + a * y, b + z * (x - c))
    }

  /** Forced Duffing oscillator in state `(x, v)`: `ẋ = v`, `v̇ = -δ v - α x - β x³ + γ cos(ω t)`. */
  fun duffingSystem(
    delta: Double = 0.2,
    alpha: Double = -1.0,
    beta: Double = 1.0,
    gamma: Double = 0.3,
    omega: Double = 1.2,
  ): DynamicalSystem = DynamicalSystem { t, s ->
    val x = s[0]; val v = s[1]
    doubleArrayOf(v, -delta * v - alpha * x - beta * x * x * x + gamma * cos(omega * t))
  }

  // ---- Phase-space Jacobian, Newton fixed-point finder & 2D classification ----

  /** Evaluates the central-difference Jacobian `J_{ij} = ∂f_i/∂x_j` at `(t, state)`. */
  fun jacobian(
    system: DynamicalSystem,
    dimension: Int,
    state: DoubleArray,
    t: Double = 0.0,
    fdStep: Double = DEFAULT_FD_STEP,
  ): NonlinearResult<DenseMatrix> {
    if (dimension < 1 || dimension > MAX_DIMENSION || state.size != dimension) {
      return errInvalid("Require 1 <= dimension <= $MAX_DIMENSION and state.size == dimension")
    }
    if (!allFinite(state) || !t.isFinite() || fdStep <= 0.0) return errInvalid("Non-finite input or invalid fdStep")
    val rows = Array(dimension) { DoubleArray(dimension) }
    for (j in 0 until dimension) {
      val h = fdStep * max(1.0, abs(state[j]))
      val sp = state.copyOf().also { it[j] += h }
      val sm = state.copyOf().also { it[j] -= h }
      val fp = system.derivative(t, sp)
      val fm = system.derivative(t, sm)
      if (fp.size != dimension || fm.size != dimension || !allFinite(fp) || !allFinite(fm)) {
        return errNumerical("System derivative returned invalid or non-finite values")
      }
      for (i in 0 until dimension) rows[i][j] = (fp[i] - fm[i]) / (2.0 * h)
    }
    return when (val dm = DenseMatrix.fromRows(rows)) {
      is LinearAlgebraResult.Ok -> NonlinearResult.Ok(dm.value)
      is LinearAlgebraResult.Err -> errNumerical("Failed to build Jacobian matrix: ${dm.failure}")
    }
  }

  /** Finds a fixed point `f(x*) = 0` via damped Newton iteration backed by EF-4 [LuDecomposition]. */
  fun findFixedPoint(
    system: DynamicalSystem,
    initialGuess: DoubleArray,
    t: Double = 0.0,
    tol: Double = 1e-10,
    maxNewtonSteps: Int = 50,
  ): NonlinearResult<DoubleArray> {
    val d = initialGuess.size
    if (d < 1 || d > MAX_DIMENSION || !allFinite(initialGuess) || !t.isFinite() || tol <= 0.0 || maxNewtonSteps < 1) {
      return errInvalid("Invalid Newton fixed-point arguments")
    }
    var x = initialGuess.copyOf()
    repeat(maxNewtonSteps) {
      val f = system.derivative(t, x)
      if (f.size != d || !allFinite(f)) return errNumerical("Derivative evaluation failed")
      val norm = vecNorm(f)
      if (norm <= tol) return NonlinearResult.Ok(x)
      val jRes = jacobian(system, d, x, t)
      if (jRes is NonlinearResult.Err) return jRes
      val lu = when (val r = LuDecomposition.factorize((jRes as NonlinearResult.Ok).value)) {
        is LinearAlgebraResult.Ok -> r.value
        is LinearAlgebraResult.Err -> return NonlinearResult.Err(
          NonlinearFailure.ConvergenceFailure("Singular Jacobian during Newton iteration: ${r.failure}"),
        )
      }
      val rhs = DoubleArray(d) { -f[it] }
      val step = when (val r = lu.solve(rhs)) {
        is LinearAlgebraResult.Ok -> r.value
        is LinearAlgebraResult.Err -> return errNumerical("Newton solve failed: ${r.failure}")
      }
      var alpha = 1.0
      var accepted = false
      while (alpha >= 1e-4) {
        val cand = DoubleArray(d) { x[it] + alpha * step[it] }
        val fCand = system.derivative(t, cand)
        if (allFinite(fCand) && vecNorm(fCand) < norm) {
          x = cand
          accepted = true
          break
        }
        alpha *= 0.5
      }
      if (!accepted) return NonlinearResult.Err(NonlinearFailure.ConvergenceFailure("Line search stalled at residual $norm"))
    }
    return NonlinearResult.Err(NonlinearFailure.ConvergenceFailure("Newton did not converge in $maxNewtonSteps iterations"))
  }

  /** Classifies a 2D fixed point using Jacobian trace, determinant, and discriminant `Δ = tr² - 4 det`. */
  fun classifyFixedPoint2D(
    system: DynamicalSystem,
    fixedPoint: DoubleArray,
    t: Double = 0.0,
    tol: Double = 1e-8,
  ): NonlinearResult<FixedPointAnalysis> {
    if (fixedPoint.size != 2 || !allFinite(fixedPoint) || !t.isFinite()) {
      return errInvalid("classifyFixedPoint2D requires a finite 2D state")
    }
    val f = system.derivative(t, fixedPoint)
    val resNorm = vecNorm(f)
    val jRes = jacobian(system, 2, fixedPoint, t)
    if (jRes is NonlinearResult.Err) return jRes
    val jac = (jRes as NonlinearResult.Ok).value
    val tr = jac[0, 0] + jac[1, 1]
    val det = jac[0, 0] * jac[1, 1] - jac[0, 1] * jac[1, 0]
    val disc = tr * tr - 4.0 * det
    val type = when {
      abs(det) <= tol -> FixedPointType.DEGENERATE
      det < -tol -> FixedPointType.SADDLE
      abs(tr) <= tol && det > tol -> FixedPointType.CENTER_OR_MARGINAL
      disc < 0.0 && tr < 0.0 -> FixedPointType.STABLE_SPIRAL
      disc < 0.0 && tr > 0.0 -> FixedPointType.UNSTABLE_SPIRAL
      disc >= 0.0 && tr < 0.0 -> FixedPointType.STABLE_NODE
      disc >= 0.0 && tr > 0.0 -> FixedPointType.UNSTABLE_NODE
      else -> FixedPointType.DEGENERATE
    }
    return NonlinearResult.Ok(
      FixedPointAnalysis(NonlinearModelTier.JACOBIAN_LINEARIZATION, fixedPoint.copyOf(), resNorm, jac, tr, det, disc, type),
    )
  }

  // ---- Discrete chaotic maps ----

  /** Iterates the 1D logistic map `x_{n+1} = r x_n (1 - x_n)`, computing orbit, Lyapunov exponent, and period estimate. */
  fun logisticMapOrbit(
    r: Double,
    x0: Double,
    burnIn: Int = 200,
    samples: Int = 500,
  ): NonlinearResult<LogisticMapResult> {
    if (!r.isFinite() || r !in 0.0..4.0 || !x0.isFinite() || x0 !in 0.0..1.0) {
      return errInvalid("Require r in [0, 4] and x0 in [0, 1]")
    }
    if (burnIn < 0 || samples < 1 || burnIn + samples > MAX_ITERATIONS) {
      return NonlinearResult.Err(NonlinearFailure.LimitExceeded("Require burnIn >= 0, samples >= 1, total <= $MAX_ITERATIONS"))
    }
    var x = x0
    repeat(burnIn) { x = r * x * (1.0 - x) }
    val orbit = DoubleArray(samples)
    var lyapSum = 0.0
    for (i in 0 until samples) {
      orbit[i] = x
      val deriv = abs(r * (1.0 - 2.0 * x))
      lyapSum += ln(max(deriv, 1e-15))
      x = r * x * (1.0 - x)
    }
    val lyap = lyapSum / samples.toDouble()
    val period = detectPeriod(orbit, maxPeriod = 32, tol = 1e-5)
    return NonlinearResult.Ok(
      LogisticMapResult(NonlinearModelTier.DISCRETE_MAP_EXACT, r, orbit, lyap, lyap > 1e-3, period),
    )
  }

  /** Samples a logistic-map bifurcation diagram across `[rMin, rMax]`. */
  fun logisticBifurcationSweep(
    rMin: Double,
    rMax: Double,
    rSteps: Int,
    x0: Double = 0.37,
    burnIn: Int = 300,
    samplesPerR: Int = 64,
  ): NonlinearResult<List<BifurcationSlice>> {
    if (!rMin.isFinite() || !rMax.isFinite() || rMin < 0.0 || rMax > 4.0 || rMax < rMin || rSteps < 2) {
      return errInvalid("Require 0 <= rMin <= rMax <= 4 and rSteps >= 2")
    }
    if (rSteps > 2000 || samplesPerR < 1 || samplesPerR > 512) {
      return NonlinearResult.Err(NonlinearFailure.LimitExceeded("Sweep limits: rSteps <= 2000, samplesPerR <= 512"))
    }
    val slices = ArrayList<BifurcationSlice>(rSteps)
    val dr = (rMax - rMin) / (rSteps - 1).toDouble()
    for (i in 0 until rSteps) {
      val r = rMin + i * dr
      val orb = logisticMapOrbit(r, x0, burnIn, samplesPerR)
      if (orb is NonlinearResult.Err) return orb
      slices.add(BifurcationSlice(r, (orb as NonlinearResult.Ok).value.copyOrbit()))
    }
    return NonlinearResult.Ok(slices)
  }

  /** Iterates the 2D Hénon map `x_{n+1} = 1 - a x_n² + y_n`, `y_{n+1} = b x_n`. */
  fun henonMapOrbit(
    a: Double = 1.4,
    b: Double = 0.3,
    x0: Double = 0.1,
    y0: Double = 0.1,
    steps: Int = 1000,
  ): NonlinearResult<HenonOrbitResult> {
    if (!a.isFinite() || !b.isFinite() || !x0.isFinite() || !y0.isFinite()) return errInvalid("Parameters must be finite")
    if (steps < 1 || steps > MAX_ITERATIONS) {
      return NonlinearResult.Err(NonlinearFailure.LimitExceeded("steps must be in 1..$MAX_ITERATIONS"))
    }
    val xs = DoubleArray(steps)
    val ys = DoubleArray(steps)
    var x = x0; var y = y0
    var diverged = false
    for (i in 0 until steps) {
      xs[i] = x; ys[i] = y
      val xn = 1.0 - a * x * x + y
      val yn = b * x
      if (!xn.isFinite() || !yn.isFinite() || abs(xn) > 1e6 || abs(yn) > 1e6) {
        diverged = true
        return NonlinearResult.Ok(HenonOrbitResult(NonlinearModelTier.DISCRETE_MAP_EXACT, a, b, xs.copyOf(i + 1), ys.copyOf(i + 1), true))
      }
      x = xn; y = yn
    }
    return NonlinearResult.Ok(HenonOrbitResult(NonlinearModelTier.DISCRETE_MAP_EXACT, a, b, xs, ys, diverged))
  }

  // ---- Continuous integration, Benettin maximal Lyapunov exponent & Poincaré section ----

  /** Integrates a continuous [DynamicalSystem] via EF-5 [AdaptiveOdeSolver] (Dormand–Prince 5(4)). */
  fun integrate(
    name: String,
    system: DynamicalSystem,
    initialState: DoubleArray,
    t0: Double,
    tEnd: Double,
    config: AdaptiveOdeConfig = AdaptiveOdeConfig(absTol = 1e-9, relTol = 1e-7),
  ): NonlinearResult<PhaseTrajectory> {
    val d = initialState.size
    if (d < 1 || d > MAX_DIMENSION || !allFinite(initialState) || !t0.isFinite() || !tEnd.isFinite()) {
      return errInvalid("Require 1 <= dim <= $MAX_DIMENSION and finite initialState/time bounds")
    }
    val ode = OdeSystem { t, y, out ->
      val dy = system.derivative(t, y)
      for (i in 0 until d) out[i] = dy[i]
    }
    val sol = when (val r = AdaptiveOdeSolver.solve(ode, t0, initialState, tEnd, config)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return errNumerical("Adaptive ODE integration failed: ${r.failure}")
    }
    val traj = sol.trajectory ?: return errNumerical("Trajectory recording disabled")
    val n = traj.sampleCount
    val times = traj.copyTimes()
    val states = Array(n) { i -> traj.stateAt(i).copyValues() }
    return NonlinearResult.Ok(
      PhaseTrajectory(NonlinearModelTier.ADAPTIVE_CHAOTIC_FLOW, name, d, times, states, sol.stats.acceptedSteps),
    )
  }

  /**
   * Estimates the finite-time maximal Lyapunov exponent `λ_max` using Benettin's tangent-space
   * variational ODE renormalization method.
   */
  fun estimateMaximalLyapunovExponent(
    name: String,
    system: DynamicalSystem,
    initialState: DoubleArray,
    burnInTime: Double = 10.0,
    totalTime: Double = 40.0,
    renormInterval: Double = 0.5,
    fdStep: Double = 1e-6,
  ): NonlinearResult<LyapunovEstimateResult> {
    val d = initialState.size
    if (d < 1 || d > MAX_DIMENSION || !allFinite(initialState) || burnInTime < 0.0 ||
      totalTime <= 0.0 || renormInterval <= 0.0 || renormInterval > totalTime
    ) {
      return errInvalid("Invalid Lyapunov estimation arguments")
    }
    var state = initialState.copyOf()
    val cfg = AdaptiveOdeConfig(absTol = 1e-8, relTol = 1e-6)
    var tCur = 0.0
    if (burnInTime > 0.0) {
      val burn = integrate(name, system, state, tCur, tCur + burnInTime, cfg)
      if (burn is NonlinearResult.Err) return burn
      val bTraj = (burn as NonlinearResult.Ok).value
      state = bTraj.copyStateAt(bTraj.sampleCount - 1)
      tCur += burnInTime
    }
    var w = DoubleArray(d) { if (it == 0) 1.0 else 0.0 }
    val steps = (totalTime / renormInterval).toInt().coerceAtLeast(1)
    var lyapSum = 0.0
    repeat(steps) {
      val aug0 = DoubleArray(2 * d)
      for (i in 0 until d) { aug0[i] = state[i]; aug0[d + i] = w[i] }
      val augOde = OdeSystem { t, y, out ->
        val x = y.copyOfRange(0, d)
        val tan = y.copyOfRange(d, 2 * d)
        val fx = system.derivative(t, x)
        val xP = DoubleArray(d) { x[it] + fdStep * tan[it] }
        val xM = DoubleArray(d) { x[it] - fdStep * tan[it] }
        val fP = system.derivative(t, xP)
        val fM = system.derivative(t, xM)
        for (i in 0 until d) {
          out[i] = fx[i]
          out[d + i] = (fP[i] - fM[i]) / (2.0 * fdStep)
        }
      }
      val sol = when (val r = AdaptiveOdeSolver.solve(augOde, tCur, aug0, tCur + renormInterval, cfg)) {
        is AnalysisResult.Ok -> r.value
        is AnalysisResult.Err -> return errNumerical("Variational integration failed: ${r.failure}")
      }
      val end = sol.finalState.copyValues()
      state = end.copyOfRange(0, d)
      val wNext = end.copyOfRange(d, 2 * d)
      val norm = vecNorm(wNext)
      if (!norm.isFinite() || norm <= 1e-30) return errNumerical("Tangent vector degenerated")
      lyapSum += ln(norm)
      w = DoubleArray(d) { wNext[it] / norm }
      tCur += renormInterval
    }
    val elapsed = steps * renormInterval
    val lam = lyapSum / elapsed
    return NonlinearResult.Ok(
      LyapunovEstimateResult(
        NonlinearModelTier.BENETTIN_LYAPUNOV_FINITE, name, lam, elapsed, steps, lam > 0.02,
        "Finite-time Benettin estimate via central-difference variational ODE; sensitive to integration horizon and tolerances",
      ),
    )
  }

  /** Extracts interpolated Poincaré crossings of hyperplane `x[coordIndex] = sectionValue`. */
  fun extractPoincareSection(
    trajectory: PhaseTrajectory,
    coordIndex: Int,
    sectionValue: Double,
    positiveSlopeOnly: Boolean = true,
  ): NonlinearResult<PoincareSectionResult> {
    if (coordIndex !in 0 until trajectory.dimension || !sectionValue.isFinite()) {
      return errInvalid("Invalid coordIndex or sectionValue")
    }
    val times = trajectory.copyTimes()
    val cTimes = mutableListOf<Double>()
    val cStates = mutableListOf<DoubleArray>()
    for (i in 0 until trajectory.sampleCount - 1) {
      val s0 = trajectory.copyStateAt(i)
      val s1 = trajectory.copyStateAt(i + 1)
      val f0 = s0[coordIndex] - sectionValue
      val f1 = s1[coordIndex] - sectionValue
      val crosses = if (positiveSlopeOnly) f0 <= 0.0 && f1 > 0.0 else (f0 <= 0.0 && f1 > 0.0) || (f0 >= 0.0 && f1 < 0.0)
      if (crosses) {
        val frac = (0.0 - f0) / (f1 - f0)
        cTimes.add(times[i] + frac * (times[i + 1] - times[i]))
        cStates.add(DoubleArray(trajectory.dimension) { k -> s0[k] + frac * (s1[k] - s0[k]) })
      }
    }
    return NonlinearResult.Ok(
      PoincareSectionResult(
        NonlinearModelTier.POINCARE_INTERPOLATION, coordIndex, sectionValue,
        cTimes.toDoubleArray(), cStates.toTypedArray(),
      ),
    )
  }

  private fun detectPeriod(orbit: DoubleArray, maxPeriod: Int, tol: Double): Int? {
    val n = orbit.size
    if (n < 2 * maxPeriod) return null
    val tailStart = n - maxPeriod
    for (p in 1..maxPeriod) {
      var periodic = true
      for (k in 0 until maxPeriod) {
        val idx1 = tailStart + k
        val idx2 = idx1 - p
        if (idx2 < 0 || abs(orbit[idx1] - orbit[idx2]) > tol) {
          periodic = false
          break
        }
      }
      if (periodic) return p
    }
    return null
  }

  private fun vecNorm(v: DoubleArray): Double = sqrt(v.sumOf { it * it })
  private fun allFinite(v: DoubleArray): Boolean = v.all { it.isFinite() }
  private fun errInvalid(msg: String): NonlinearResult.Err = NonlinearResult.Err(NonlinearFailure.InvalidInput(msg))
  private fun errNumerical(msg: String): NonlinearResult.Err = NonlinearResult.Err(NonlinearFailure.NumericalFailure(msg))
}
