package com.example.physics.mechanics

import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import com.example.physics.math.MechanicalState
import com.example.physics.math.OdeStepConfig
import com.example.physics.math.OdeSystem
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.SecondOrderSystem
import com.example.physics.math.SymplecticIntegrators
import com.example.physics.math.SymplecticMethod
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM analytical mechanics engine covering authoritative Branch M concepts
 * **`M87–M91`** inside **`GROUP M-E: Advanced classical mechanics`**.
 *
 * - `M87`: Lagrangian mechanics
 * - `M88`: Hamiltonian mechanics
 * - `M89`: Generalized coordinates
 * - `M90`: Principle of least action
 * - `M91`: Conservation laws and symmetries
 *
 * **Conventions:** Coherent SI units, central finite differences (`NUMERICAL_VARIATIONAL` tier —
 * not a symbolic algebra system), Lagrange-multiplier sign convention `M q̈ - Jᵀ λ = f` so
 * physical constraint tensions (e.g., Atwood rope) are positive when opposing gravity.
 *
 * **Reused infrastructure:** [DenseMatrix], [LuDecomposition], [AdaptiveOdeSolver],
 * [SymplecticIntegrators], [Quadrature], [MechanicsResult], and [MechanicsFailure].
 */
object AnalyticalMechanicsEngine {
  private const val DEFAULT_FD_STEP = 1e-6

  // ---- M89: Generalized coordinates & kinetic metric tensor ----

  /**
   * Computes the Cartesian Jacobian `J_a(q) = ∂r_a/∂q` and induced kinetic-energy metric tensor
   * `M_{ij}(q) = Σ_a m_a (∂r_a/∂q_i)·(∂r_a/∂q_j)` from a [GeneralizedCoordinateMapping].
   */
  fun inducedMassMatrix(
    mapping: GeneralizedCoordinateMapping,
    q: DoubleArray,
    fdStep: Double = DEFAULT_FD_STEP,
  ): MechanicsResult<DenseMatrix> {
    if (q.size != mapping.dof) {
      return errInvalid("q length ${q.size} != dof ${mapping.dof}")
    }
    if (!allFinite(q) || !fdStep.isFinite() || fdStep <= 0.0) {
      return errNonFinite("q and fdStep must be finite with fdStep > 0")
    }
    val dof = mapping.dof
    val masses = mapping.particleMassesKg
    val nParticles = masses.size
    if (nParticles == 0 || masses.any { !it.isFinite() || it <= 0.0 }) {
      return errInvalid("particleMassesKg must be non-empty positive finite values")
    }
    val partials = Array(dof) { i ->
      val h = fdStep * max(1.0, abs(q[i]))
      val qPlus = q.copyOf().also { it[i] += h }
      val qMinus = q.copyOf().also { it[i] -= h }
      val rPlus = mapping.positions(qPlus)
      val rMinus = mapping.positions(qMinus)
      if (rPlus.size != nParticles || rMinus.size != nParticles) {
        return errInvalid("positions() returned inconsistent particle count")
      }
      Array(nParticles) { a -> (rPlus[a] - rMinus[a]) * (0.5 / h) }
    }
    val rows = Array(dof) { i ->
      DoubleArray(dof) { j ->
        var acc = 0.0
        for (a in 0 until nParticles) acc += masses[a] * partials[i][a].dot(partials[j][a])
        acc
      }
    }
    return when (val dm = DenseMatrix.fromRows(rows)) {
      is LinearAlgebraResult.Ok -> MechanicsResult.Ok(dm.value)
      is LinearAlgebraResult.Err -> errNumerical("Failed to build mass matrix: ${dm.failure}")
    }
  }

  // ---- M87: Lagrangian evaluation, momenta, forces & accelerations ----

  /** Evaluates `L`, generalized momentum `p = ∂L/∂q̇`, generalized force `∂L/∂q`, and Jacobi energy `h`. */
  fun evaluateLagrangian(
    system: LagrangianSystem,
    q: DoubleArray,
    qDot: DoubleArray,
    t: Double = 0.0,
    fdStep: Double = DEFAULT_FD_STEP,
  ): MechanicsResult<GeneralizedEvaluation> {
    if (q.size != system.dof || qDot.size != system.dof) {
      return errInvalid("q and qDot length must equal dof (${system.dof})")
    }
    if (!allFinite(q) || !allFinite(qDot) || !t.isFinite() || !fdStep.isFinite() || fdStep <= 0.0) {
      return errNonFinite("q, qDot, t, and fdStep must be finite")
    }
    val lVal = system.lagrangian(q, qDot, t)
    if (!lVal.isFinite()) return errNonFinite("Lagrangian evaluated to non-finite value: $lVal")
    val p = DoubleArray(system.dof) { i -> partialQDot(system, q, qDot, t, i, fdStep) }
    val f = DoubleArray(system.dof) { i -> partialQ(system, q, qDot, t, i, fdStep) }
    if (!allFinite(p) || !allFinite(f)) return errNonFinite("Non-finite partial derivatives of Lagrangian")
    var h = -lVal
    for (i in 0 until system.dof) h += p[i] * qDot[i]
    val tier = if (system is NaturalMechanicalSystem) AnalyticalModelTier.NATURAL_ANALYTICAL else AnalyticalModelTier.NUMERICAL_VARIATIONAL
    return MechanicsResult.Ok(GeneralizedEvaluation(tier, t, q.copyOf(), qDot.copyOf(), lVal, p, f, h))
  }

  /**
   * Computes unconstrained generalized accelerations `q̈` for a [NaturalMechanicalSystem] by solving
   * `M(q) q̈ = ∂L/∂q + Q_nc - (∂M/∂t) q̇ - Σ_j (∂M/∂q_j q̇_j) q̇` via EF-4 [LuDecomposition].
   */
  fun computeNaturalAcceleration(
    system: NaturalMechanicalSystem,
    q: DoubleArray,
    qDot: DoubleArray,
    t: Double = 0.0,
    fdStep: Double = DEFAULT_FD_STEP,
  ): MechanicsResult<DoubleArray> {
    val rhsRes = buildNaturalRhs(system, q, qDot, t, fdStep)
    if (rhsRes is MechanicsResult.Err) return rhsRes
    val (mMat, rhs) = (rhsRes as MechanicsResult.Ok).value
    val lu = when (val res = LuDecomposition.factorize(mMat)) {
      is LinearAlgebraResult.Ok -> res.value
      is LinearAlgebraResult.Err -> return MechanicsResult.Err(
        MechanicsFailure.DegenerateGeometry("Singular or ill-conditioned mass matrix: ${res.failure}"),
      )
    }
    return when (val sol = lu.solve(rhs)) {
      is LinearAlgebraResult.Ok -> {
        if (!allFinite(sol.value)) errNonFinite("Solved acceleration contains non-finite values")
        else MechanicsResult.Ok(sol.value)
      }
      is LinearAlgebraResult.Err -> errNumerical("Mass-matrix LU solve failed: ${sol.failure}")
    }
  }

  /**
   * Solves holonomically constrained equations of motion via the KKT saddle-point system:
   * `[ M(q)  -Jᵀ ] [ q̈ ] = [ rhs_f ]`
   * `[ J      0  ] [ λ ]   [ -J̇ q̇ - φ_tt - 2α(J q̇ + φ_t) - β² φ ]`
   *
   * Detects singular mass matrices and rank-deficient / redundant constraints cleanly.
   */
  fun computeConstrainedAcceleration(
    system: NaturalMechanicalSystem,
    constraints: HolonomicConstraints,
    q: DoubleArray,
    qDot: DoubleArray,
    t: Double = 0.0,
    baumgarteAlpha: Double = 0.0,
    baumgarteBeta: Double = 0.0,
    fdStep: Double = DEFAULT_FD_STEP,
  ): MechanicsResult<ConstrainedAccelerationResult> {
    val dof = system.dof
    val m = constraints.constraintCount
    if (constraints.dof != dof || m < 1 || m >= dof) {
      return errInvalid("Require constraints.dof == system.dof ($dof) and 1 <= constraintCount < dof (got $m)")
    }
    if (!baumgarteAlpha.isFinite() || baumgarteAlpha < 0.0 || !baumgarteBeta.isFinite() || baumgarteBeta < 0.0) {
      return errInvalid("Baumgarte gains must be finite and >= 0")
    }
    val rhsRes = buildNaturalRhs(system, q, qDot, t, fdStep)
    if (rhsRes is MechanicsResult.Err) return rhsRes
    val (massMat, rhsF) = (rhsRes as MechanicsResult.Ok).value

    val phi = constraints.evaluate(q, t)
    if (phi.size != m || !allFinite(phi)) return errInvalid("Invalid constraint evaluation")
    val jMat = constraintJacobian(constraints, q, t, fdStep)
    val jDotQDot = constraintBiasAcceleration(constraints, q, qDot, t, fdStep)
    val phiT = constraintTimeDeriv(constraints, q, t, fdStep)

    val kktSize = dof + m
    val kktRows = Array(kktSize) { DoubleArray(kktSize) }
    val kktRhs = DoubleArray(kktSize)
    for (i in 0 until dof) {
      for (j in 0 until dof) kktRows[i][j] = massMat[i, j]
      for (k in 0 until m) kktRows[i][dof + k] = -jMat[k][i]
      kktRhs[i] = rhsF[i]
    }
    for (k in 0 until m) {
      var jqDot = phiT[k]
      for (j in 0 until dof) {
        kktRows[dof + k][j] = jMat[k][j]
        jqDot += jMat[k][j] * qDot[j]
      }
      kktRhs[dof + k] = -jDotQDot[k] - 2.0 * baumgarteAlpha * jqDot - baumgarteBeta * baumgarteBeta * phi[k]
    }
    val kktMat = (DenseMatrix.fromRows(kktRows) as LinearAlgebraResult.Ok).value
    val lu = when (val res = LuDecomposition.factorize(kktMat)) {
      is LinearAlgebraResult.Ok -> res.value
      is LinearAlgebraResult.Err -> return MechanicsResult.Err(
        MechanicsFailure.PhysicalConstraintViolation("Singular KKT system (degenerate mass matrix or redundant constraints): ${res.failure}"),
      )
    }
    val sol = when (val res = lu.solve(kktRhs)) {
      is LinearAlgebraResult.Ok -> res.value
      is LinearAlgebraResult.Err -> return errNumerical("KKT solve failed: ${res.failure}")
    }
    val qDDot = sol.copyOfRange(0, dof)
    val lambda = sol.copyOfRange(dof, kktSize)
    val maxViol = phi.maxOfOrNull { abs(it) } ?: 0.0
    return MechanicsResult.Ok(
      ConstrainedAccelerationResult(AnalyticalModelTier.HOLONOMIC_MULTIPLIER, qDDot, lambda, phi, maxViol),
    )
  }

  // ---- M88: Hamiltonian formulation, Legendre transform & Poisson brackets ----

  /** Exact Legendre transform `(q, q̇) -> (q, p, H)` for a [NaturalMechanicalSystem]. */
  fun legendreFromVelocity(
    system: NaturalMechanicalSystem,
    q: DoubleArray,
    qDot: DoubleArray,
    t: Double = 0.0,
  ): MechanicsResult<LegendreTransformResult> {
    if (q.size != system.dof || qDot.size != system.dof || !allFinite(q) || !allFinite(qDot) || !t.isFinite()) {
      return errInvalid("Invalid q, qDot, or t")
    }
    val m = system.massMatrix(q, t)
    val p = DoubleArray(system.dof) { i ->
      var acc = 0.0
      for (j in 0 until system.dof) acc += m[i, j] * qDot[j]
      acc
    }
    val lVal = system.lagrangian(q, qDot, t)
    var hVal = -lVal
    for (i in 0 until system.dof) hVal += p[i] * qDot[i]
    return MechanicsResult.Ok(
      LegendreTransformResult(AnalyticalModelTier.NATURAL_ANALYTICAL, q.copyOf(), qDot.copyOf(), p, lVal, hVal, 0.0),
    )
  }

  /** Inverse Legendre transform `(q, p) -> (q, q̇, H)` via `M(q) q̇ = p` using [LuDecomposition]. */
  fun legendreFromMomentum(
    system: NaturalMechanicalSystem,
    q: DoubleArray,
    p: DoubleArray,
    t: Double = 0.0,
  ): MechanicsResult<LegendreTransformResult> {
    if (q.size != system.dof || p.size != system.dof || !allFinite(q) || !allFinite(p) || !t.isFinite()) {
      return errInvalid("Invalid q, p, or t")
    }
    val m = system.massMatrix(q, t)
    val lu = when (val res = LuDecomposition.factorize(m)) {
      is LinearAlgebraResult.Ok -> res.value
      is LinearAlgebraResult.Err -> return MechanicsResult.Err(
        MechanicsFailure.DegenerateGeometry("Cannot perform Legendre transform: singular mass matrix (${res.failure})"),
      )
    }
    val qDot = when (val res = lu.solve(p)) {
      is LinearAlgebraResult.Ok -> res.value
      is LinearAlgebraResult.Err -> return errNumerical("Legendre solve failed: ${res.failure}")
    }
    val lVal = system.lagrangian(q, qDot, t)
    var hVal = -lVal
    var resSq = 0.0
    for (i in 0 until system.dof) {
      hVal += p[i] * qDot[i]
      var mq = 0.0
      for (j in 0 until system.dof) mq += m[i, j] * qDot[j]
      val d = mq - p[i]
      resSq += d * d
    }
    return MechanicsResult.Ok(
      LegendreTransformResult(AnalyticalModelTier.NATURAL_ANALYTICAL, q.copyOf(), qDot, p.copyOf(), lVal, hVal, sqrt(resSq)),
    )
  }

  /** Wraps a [NaturalMechanicalSystem] as its Legendre-dual [HamiltonianSystem]. */
  fun hamiltonianOf(system: NaturalMechanicalSystem): HamiltonianSystem = object : HamiltonianSystem {
    override val name = "${system.name} (Hamiltonian)"
    override val dof = system.dof
    override val isExplicitlyTimeDependent = system.isExplicitlyTimeDependent
    override fun hamiltonian(q: DoubleArray, p: DoubleArray, t: Double): Double =
      when (val res = legendreFromMomentum(system, q, p, t)) {
        is MechanicsResult.Ok -> res.value.hamiltonianJ
        is MechanicsResult.Err -> Double.NaN
      }
  }

  /** Evaluates Hamilton's equations `(q̇ = ∂H/∂p, ṗ = -∂H/∂q)` via central differences. */
  fun hamiltonsEquations(
    system: HamiltonianSystem,
    q: DoubleArray,
    p: DoubleArray,
    t: Double = 0.0,
    fdStep: Double = DEFAULT_FD_STEP,
  ): MechanicsResult<Pair<DoubleArray, DoubleArray>> {
    val dof = system.dof
    if (q.size != dof || p.size != dof || !allFinite(q) || !allFinite(p) || !t.isFinite() || fdStep <= 0.0) {
      return errInvalid("Invalid q, p, t, or fdStep")
    }
    val qDot = DoubleArray(dof) { i ->
      val h = fdStep * max(1.0, abs(p[i]))
      val pPlus = p.copyOf().also { it[i] += h }
      val pMinus = p.copyOf().also { it[i] -= h }
      (system.hamiltonian(q, pPlus, t) - system.hamiltonian(q, pMinus, t)) / (2.0 * h)
    }
    val pDot = DoubleArray(dof) { i ->
      val h = fdStep * max(1.0, abs(q[i]))
      val qPlus = q.copyOf().also { it[i] += h }
      val qMinus = q.copyOf().also { it[i] -= h }
      -(system.hamiltonian(qPlus, p, t) - system.hamiltonian(qMinus, p, t)) / (2.0 * h)
    }
    if (!allFinite(qDot) || !allFinite(pDot)) {
      return errNonFinite("Hamilton's equations evaluated to non-finite derivatives (possible singular mass matrix)")
    }
    return MechanicsResult.Ok(qDot to pDot)
  }

  /** Canonical Poisson bracket `{f, g} = Σ_i (∂f/∂q_i ∂g/∂p_i - ∂f/∂p_i ∂g/∂q_i)`. */
  fun poissonBracket(
    dof: Int,
    f: (q: DoubleArray, p: DoubleArray, t: Double) -> Double,
    g: (q: DoubleArray, p: DoubleArray, t: Double) -> Double,
    q: DoubleArray,
    p: DoubleArray,
    t: Double = 0.0,
    fdStep: Double = DEFAULT_FD_STEP,
  ): MechanicsResult<Double> {
    if (dof < 1 || q.size != dof || p.size != dof || !allFinite(q) || !allFinite(p) || !t.isFinite() || fdStep <= 0.0) {
      return errInvalid("Invalid Poisson bracket arguments")
    }
    var sum = 0.0
    for (i in 0 until dof) {
      val hq = fdStep * max(1.0, abs(q[i]))
      val hp = fdStep * max(1.0, abs(p[i]))
      val qp = q.copyOf().also { it[i] += hq }
      val qm = q.copyOf().also { it[i] -= hq }
      val pp = p.copyOf().also { it[i] += hp }
      val pm = p.copyOf().also { it[i] -= hp }
      val dfdq = (f(qp, p, t) - f(qm, p, t)) / (2.0 * hq)
      val dgdp = (g(q, pp, t) - g(q, pm, t)) / (2.0 * hp)
      val dfdp = (f(q, pp, t) - f(q, pm, t)) / (2.0 * hp)
      val dgdq = (g(qp, p, t) - g(qm, p, t)) / (2.0 * hq)
      sum += dfdq * dgdp - dfdp * dgdq
    }
    return if (sum.isFinite()) MechanicsResult.Ok(sum) else errNonFinite("Poisson bracket produced non-finite value")
  }

  // ---- Numerical trajectory integration (separated from model evaluation) ----

  /** Integrates a [NaturalMechanicalSystem] using EF-5 [AdaptiveOdeSolver] (Dormand–Prince 5(4)). */
  fun integrateLagrangian(
    system: NaturalMechanicalSystem,
    q0: DoubleArray,
    qDot0: DoubleArray,
    t0: Double,
    tEnd: Double,
    config: AdaptiveOdeConfig = AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-8),
  ): MechanicsResult<AnalyticalTrajectory> {
    val dof = system.dof
    if (q0.size != dof || qDot0.size != dof || !allFinite(q0) || !allFinite(qDot0) || !t0.isFinite() || !tEnd.isFinite()) {
      return errInvalid("Invalid initial state or time interval")
    }
    val y0 = DoubleArray(2 * dof)
    for (i in 0 until dof) {
      y0[i] = q0[i]
      y0[dof + i] = qDot0[i]
    }
    var lastError: MechanicsFailure? = null
    val ode = OdeSystem { t, y, out ->
      val q = y.copyOfRange(0, dof)
      val qDot = y.copyOfRange(dof, 2 * dof)
      when (val aRes = computeNaturalAcceleration(system, q, qDot, t)) {
        is MechanicsResult.Ok -> {
          for (i in 0 until dof) {
            out[i] = qDot[i]
            out[dof + i] = aRes.value[i]
          }
        }
        is MechanicsResult.Err -> {
          lastError = aRes.failure
          for (i in out.indices) out[i] = Double.NaN
        }
      }
    }
    val sol = when (val res = AdaptiveOdeSolver.solve(ode, t0, y0, tEnd, config)) {
      is AnalysisResult.Ok -> res.value
      is AnalysisResult.Err -> return MechanicsResult.Err(
        lastError ?: MechanicsFailure.NumericalFailure("ODE integration failed: ${res.failure}"),
      )
    }
    val traj = sol.trajectory ?: return errNumerical("Trajectory recording was disabled in AdaptiveOdeConfig")
    val n = traj.sampleCount
    val times = traj.copyTimes()
    val qHist = Array(n) { i -> traj.stateAt(i).copyValues().copyOfRange(0, dof) }
    val vHist = Array(n) { i -> traj.stateAt(i).copyValues().copyOfRange(dof, 2 * dof) }
    val energies = DoubleArray(n) { i ->
      system.kineticEnergy(qHist[i], vHist[i], times[i]) + system.potentialEnergy(qHist[i], times[i])
    }
    val e0 = energies[0]
    val maxDrift = energies.maxOfOrNull { abs(it - e0) } ?: 0.0
    val relDrift = maxDrift / max(1.0, abs(e0))
    return MechanicsResult.Ok(
      AnalyticalTrajectory(
        AnalyticalModelTier.ADAPTIVE_RK_INTEGRATION,
        system.name, dof, times, qHist, vHist, false, energies, e0, maxDrift, relDrift, sol.stats.acceptedSteps,
      ),
    )
  }

  /** Integrates a general [HamiltonianSystem] using EF-5 [AdaptiveOdeSolver]. */
  fun integrateHamiltonian(
    system: HamiltonianSystem,
    q0: DoubleArray,
    p0: DoubleArray,
    t0: Double,
    tEnd: Double,
    config: AdaptiveOdeConfig = AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-8),
  ): MechanicsResult<AnalyticalTrajectory> {
    val dof = system.dof
    if (q0.size != dof || p0.size != dof || !allFinite(q0) || !allFinite(p0) || !t0.isFinite() || !tEnd.isFinite()) {
      return errInvalid("Invalid initial phase-space state or time interval")
    }
    val y0 = DoubleArray(2 * dof)
    for (i in 0 until dof) {
      y0[i] = q0[i]
      y0[dof + i] = p0[i]
    }
    var lastError: MechanicsFailure? = null
    val ode = OdeSystem { t, y, out ->
      val q = y.copyOfRange(0, dof)
      val p = y.copyOfRange(dof, 2 * dof)
      when (val r = hamiltonsEquations(system, q, p, t)) {
        is MechanicsResult.Ok -> {
          val (qd, pd) = r.value
          for (i in 0 until dof) {
            out[i] = qd[i]
            out[dof + i] = pd[i]
          }
        }
        is MechanicsResult.Err -> {
          lastError = r.failure
          for (i in out.indices) out[i] = Double.NaN
        }
      }
    }
    val sol = when (val res = AdaptiveOdeSolver.solve(ode, t0, y0, tEnd, config)) {
      is AnalysisResult.Ok -> res.value
      is AnalysisResult.Err -> return MechanicsResult.Err(
        lastError ?: MechanicsFailure.NumericalFailure("Hamiltonian integration failed: ${res.failure}"),
      )
    }
    val traj = sol.trajectory ?: return errNumerical("Trajectory recording was disabled in AdaptiveOdeConfig")
    val n = traj.sampleCount
    val times = traj.copyTimes()
    val qHist = Array(n) { i -> traj.stateAt(i).copyValues().copyOfRange(0, dof) }
    val pHist = Array(n) { i -> traj.stateAt(i).copyValues().copyOfRange(dof, 2 * dof) }
    val energies = DoubleArray(n) { i -> system.hamiltonian(qHist[i], pHist[i], times[i]) }
    val e0 = energies[0]
    val maxDrift = energies.maxOfOrNull { abs(it - e0) } ?: 0.0
    val relDrift = maxDrift / max(1.0, abs(e0))
    return MechanicsResult.Ok(
      AnalyticalTrajectory(
        AnalyticalModelTier.ADAPTIVE_RK_INTEGRATION,
        system.name, dof, times, qHist, pHist, true, energies, e0, maxDrift, relDrift, sol.stats.acceptedSteps,
      ),
    )
  }

  /** Integrates a separable mechanical system `q̈ = a(t, q)` using EF-5 [SymplecticIntegrators]. */
  fun integrateSeparableSymplectic(
    name: String,
    q0: DoubleArray,
    v0: DoubleArray,
    t0: Double,
    tEnd: Double,
    stepCount: Int,
    acceleration: (t: Double, q: DoubleArray) -> DoubleArray,
    totalEnergy: (q: DoubleArray, v: DoubleArray, t: Double) -> Double,
    method: SymplecticMethod = SymplecticMethod.VELOCITY_VERLET,
  ): MechanicsResult<AnalyticalTrajectory> {
    if (q0.isEmpty() || q0.size != v0.size || !allFinite(q0) || !allFinite(v0) || stepCount < 1) {
      return errInvalid("Invalid symplectic integration inputs")
    }
    val sys = SecondOrderSystem { t, q, outA ->
      val a = acceleration(t, q)
      for (i in outA.indices) outA[i] = a[i]
    }
    val res = when (val r = SymplecticIntegrators.solve(sys, MechanicalState(t0, q0, v0), tEnd, method, OdeStepConfig(stepCount))) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return errNumerical("Symplectic integration failed: ${r.failure}")
    }
    val traj = res.trajectory ?: return errNumerical("Trajectory missing")
    val n = traj.sampleCount
    val times = traj.copyTimes()
    val qHist = Array(n) { i -> traj.stateAt(i).copyPosition() }
    val vHist = Array(n) { i -> traj.stateAt(i).copyVelocity() }
    val energies = DoubleArray(n) { i -> totalEnergy(qHist[i], vHist[i], times[i]) }
    val e0 = energies[0]
    val maxDrift = energies.maxOfOrNull { abs(it - e0) } ?: 0.0
    return MechanicsResult.Ok(
      AnalyticalTrajectory(
        AnalyticalModelTier.SYMPLECTIC_INTEGRATION,
        name, q0.size, times, qHist, vHist, false, energies, e0, maxDrift, maxDrift / max(1.0, abs(e0)), stepCount,
      ),
    )
  }

  // ---- M90: Principle of least action ----

  /** Evaluates the action functional `S[q] = ∫_{t0}^{t1} L(q(t), q̇(t), t) dt` via EF-2 [Quadrature.compositeSimpson13]. */
  fun computeAction(
    system: LagrangianSystem,
    qOfT: (Double) -> DoubleArray,
    qDotOfT: (Double) -> DoubleArray,
    tStartS: Double,
    tEndS: Double,
    subintervals: Int = 200,
  ): MechanicsResult<ActionIntegralResult> {
    if (!tStartS.isFinite() || !tEndS.isFinite() || tEndS <= tStartS) {
      return errInvalid("Require finite tStartS < tEndS")
    }
    val nSub = if (subintervals % 2 == 0) max(2, subintervals) else subintervals + 1
    val qRes = Quadrature.compositeSimpson13(
      { t -> system.lagrangian(qOfT(t), qDotOfT(t), t) },
      tStartS, tEndS, nSub,
    )
    return when (qRes) {
      is QuadratureResult.Succeeded -> MechanicsResult.Ok(
        ActionIntegralResult(
          AnalyticalModelTier.NUMERICAL_VARIATIONAL, tStartS, tEndS, qRes.value, qRes.evaluationCount,
          "Composite Simpson 1/3 action integral S[q] = ∫ L dt (numerical quadrature, not symbolic calculus of variations)",
        ),
      )
      is QuadratureResult.Failed -> errNumerical("Action quadrature failed: ${qRes.failure}")
    }
  }

  /**
   * Tests stationarity (`δS ≈ 0`) and local minimality around a candidate path using a fixed-endpoint
   * sinusoidal variation `η_k(t) = sin(k π (t - t0)/(t1 - t0))` on [coordinateIndex].
   */
  fun verifyLeastActionStationarity(
    system: LagrangianSystem,
    qOfT: (Double) -> DoubleArray,
    qDotOfT: (Double) -> DoubleArray,
    tStartS: Double,
    tEndS: Double,
    coordinateIndex: Int = 0,
    epsilon: Double = 1e-2,
    harmonicK: Int = 1,
    subintervals: Int = 200,
    firstVarRelTol: Double = 1e-3,
  ): MechanicsResult<LeastActionCheckResult> {
    if (coordinateIndex !in 0 until system.dof || !epsilon.isFinite() || epsilon <= 0.0 || harmonicK < 1) {
      return errInvalid("Invalid coordinateIndex, epsilon, or harmonicK")
    }
    val span = tEndS - tStartS
    if (!span.isFinite() || span <= 0.0) return errInvalid("Require tEndS > tStartS")
    val freq = harmonicK * PI / span
    fun perturbed(sign: Double): MechanicsResult<ActionIntegralResult> = computeAction(
      system,
      { t -> qOfT(t).copyOf().also { it[coordinateIndex] += sign * epsilon * sin(freq * (t - tStartS)) } },
      { t -> qDotOfT(t).copyOf().also { it[coordinateIndex] += sign * epsilon * freq * cos(freq * (t - tStartS)) } },
      tStartS, tEndS, subintervals,
    )
    val s0 = computeAction(system, qOfT, qDotOfT, tStartS, tEndS, subintervals)
    if (s0 is MechanicsResult.Err) return s0
    val sP = perturbed(1.0)
    if (sP is MechanicsResult.Err) return sP
    val sM = perturbed(-1.0)
    if (sM is MechanicsResult.Err) return sM
    val base = (s0 as MechanicsResult.Ok).value.actionJS
    val plus = (sP as MechanicsResult.Ok).value.actionJS
    val minus = (sM as MechanicsResult.Ok).value.actionJS
    val firstVar = (plus - minus) / (2.0 * epsilon)
    val secondVar = (plus - 2.0 * base + minus) / (epsilon * epsilon)
    val scale = max(1.0, abs(base) / epsilon)
    val stationary = abs(firstVar) <= firstVarRelTol * scale
    return MechanicsResult.Ok(
      LeastActionCheckResult(
        AnalyticalModelTier.NUMERICAL_VARIATIONAL,
        base, epsilon, plus, minus, firstVar, secondVar,
        isLocalMinimum = plus > base && minus > base,
        isStationary = stationary,
      ),
    )
  }

  // ---- M91: Cyclic coordinates, Noether charges & Poisson constants of motion ----

  /** Checks whether [coordinateIndex] is cyclic (`∂L/∂q_i ≈ 0`) and verifies conjugate momentum `p_i` conservation. */
  fun checkCyclicCoordinate(
    system: NaturalMechanicalSystem,
    trajectory: AnalyticalTrajectory,
    coordinateIndex: Int,
    tol: Double = 1e-6,
  ): MechanicsResult<SymmetryConservationResult> {
    if (coordinateIndex !in 0 until system.dof || trajectory.dof != system.dof || trajectory.secondIsMomentum) {
      return errInvalid("Require valid coordinateIndex and velocity-space Lagrangian trajectory")
    }
    var maxDlDq = 0.0
    var p0 = 0.0
    var maxDrift = 0.0
    val times = trajectory.copyTimes()
    for (i in 0 until trajectory.size) {
      val q = trajectory.copyQAt(i)
      val qDot = trajectory.copyQDotOrPAt(i)
      val dl = abs(partialQ(system, q, qDot, times[i], coordinateIndex, DEFAULT_FD_STEP))
      maxDlDq = max(maxDlDq, dl)
      val m = system.massMatrix(q, times[i])
      var pi = 0.0
      for (j in 0 until system.dof) pi += m[coordinateIndex, j] * qDot[j]
      if (i == 0) p0 = pi else maxDrift = max(maxDrift, abs(pi - p0))
    }
    val relDrift = maxDrift / max(1.0, abs(p0))
    val isCyclic = maxDlDq <= tol
    return MechanicsResult.Ok(
      SymmetryConservationResult(
        AnalyticalModelTier.NUMERICAL_VARIATIONAL, coordinateIndex, isCyclic, maxDlDq,
        p0, maxDrift, relDrift, relDrift <= tol * 10.0,
        "Cyclic coordinate check (∂L/∂q_i ≈ 0 => conserved conjugate momentum p_i)",
      ),
    )
  }

  /** Tracks Noether charge `I(t) = Σ_i p_i δq_i(q(t))` along [trajectory] for an infinitesimal symmetry `δq(q)`. */
  fun checkNoetherCharge(
    system: NaturalMechanicalSystem,
    trajectory: AnalyticalTrajectory,
    deltaQ: (q: DoubleArray) -> DoubleArray,
    tol: Double = 1e-6,
  ): MechanicsResult<SymmetryConservationResult> {
    if (trajectory.dof != system.dof || trajectory.secondIsMomentum) {
      return errInvalid("Require matching velocity-space Lagrangian trajectory")
    }
    val times = trajectory.copyTimes()
    var i0 = 0.0
    var maxDrift = 0.0
    for (k in 0 until trajectory.size) {
      val q = trajectory.copyQAt(k)
      val qDot = trajectory.copyQDotOrPAt(k)
      val dq = deltaQ(q)
      if (dq.size != system.dof || !allFinite(dq)) return errInvalid("deltaQ must return finite dof-length vector")
      val m = system.massMatrix(q, times[k])
      var charge = 0.0
      for (i in 0 until system.dof) {
        var pi = 0.0
        for (j in 0 until system.dof) pi += m[i, j] * qDot[j]
        charge += pi * dq[i]
      }
      if (k == 0) i0 = charge else maxDrift = max(maxDrift, abs(charge - i0))
    }
    val relDrift = maxDrift / max(1.0, abs(i0))
    return MechanicsResult.Ok(
      SymmetryConservationResult(
        AnalyticalModelTier.NUMERICAL_VARIATIONAL, null, false, 0.0,
        i0, maxDrift, relDrift, relDrift <= tol,
        "Noether invariant I = Σ p_i δq_i tracked numerically along trajectory",
      ),
    )
  }

  // ---- Internal helpers ----

  private fun buildNaturalRhs(
    system: NaturalMechanicalSystem,
    q: DoubleArray,
    qDot: DoubleArray,
    t: Double,
    fdStep: Double,
  ): MechanicsResult<Pair<DenseMatrix, DoubleArray>> {
    val dof = system.dof
    if (q.size != dof || qDot.size != dof || !allFinite(q) || !allFinite(qDot) || !t.isFinite() || fdStep <= 0.0) {
      return errInvalid("Invalid state or fdStep")
    }
    val m = system.massMatrix(q, t)
    if (!m.isSquare || m.rows != dof) return errInvalid("massMatrix must be ${dof}x$dof")
    val dLdQ = DoubleArray(dof) { i -> partialQ(system, q, qDot, t, i, fdStep) }
    val qNc = system.generalizedForce(q, qDot, t)
    if (qNc.size != dof || !allFinite(qNc)) return errInvalid("generalizedForce returned invalid vector")
    // Coriolis / time-dependent term: dM/dt * qDot = (∂M/∂t) qDot + Σ_k (∂M/∂q_k qDot_k) qDot
    val mDotQDot = DoubleArray(dof)
    if (system.isExplicitlyTimeDependent) {
      val ht = fdStep * max(1.0, abs(t))
      val mTp = system.massMatrix(q, t + ht)
      val mTm = system.massMatrix(q, t - ht)
      for (i in 0 until dof) {
        var acc = 0.0
        for (j in 0 until dof) acc += ((mTp[i, j] - mTm[i, j]) / (2.0 * ht)) * qDot[j]
        mDotQDot[i] += acc
      }
    }
    for (k in 0 until dof) {
      if (qDot[k] == 0.0) continue
      val hk = fdStep * max(1.0, abs(q[k]))
      val qp = q.copyOf().also { it[k] += hk }
      val qm = q.copyOf().also { it[k] -= hk }
      val mp = system.massMatrix(qp, t)
      val mm = system.massMatrix(qm, t)
      for (i in 0 until dof) {
        var acc = 0.0
        for (j in 0 until dof) acc += ((mp[i, j] - mm[i, j]) / (2.0 * hk)) * qDot[j]
        mDotQDot[i] += acc * qDot[k]
      }
    }
    val rhs = DoubleArray(dof) { i -> dLdQ[i] + qNc[i] - mDotQDot[i] }
    return if (allFinite(rhs)) MechanicsResult.Ok(m to rhs) else errNonFinite("RHS contains non-finite entries")
  }

  private fun partialQ(s: LagrangianSystem, q: DoubleArray, qDot: DoubleArray, t: Double, i: Int, fd: Double): Double {
    val h = fd * max(1.0, abs(q[i]))
    val qp = q.copyOf().also { it[i] += h }
    val qm = q.copyOf().also { it[i] -= h }
    return (s.lagrangian(qp, qDot, t) - s.lagrangian(qm, qDot, t)) / (2.0 * h)
  }

  private fun partialQDot(s: LagrangianSystem, q: DoubleArray, qDot: DoubleArray, t: Double, i: Int, fd: Double): Double {
    val h = fd * max(1.0, abs(qDot[i]))
    val vp = qDot.copyOf().also { it[i] += h }
    val vm = qDot.copyOf().also { it[i] -= h }
    return (s.lagrangian(q, vp, t) - s.lagrangian(q, vm, t)) / (2.0 * h)
  }

  private fun constraintJacobian(c: HolonomicConstraints, q: DoubleArray, t: Double, fd: Double): Array<DoubleArray> {
    val jac = Array(c.constraintCount) { DoubleArray(c.dof) }
    for (j in 0 until c.dof) {
      val h = fd * max(1.0, abs(q[j]))
      val qp = q.copyOf().also { it[j] += h }
      val qm = q.copyOf().also { it[j] -= h }
      val fp = c.evaluate(qp, t)
      val fm = c.evaluate(qm, t)
      for (k in 0 until c.constraintCount) jac[k][j] = (fp[k] - fm[k]) / (2.0 * h)
    }
    return jac
  }

  private fun constraintTimeDeriv(c: HolonomicConstraints, q: DoubleArray, t: Double, fd: Double): DoubleArray {
    val h = fd * max(1.0, abs(t))
    val fp = c.evaluate(q, t + h)
    val fm = c.evaluate(q, t - h)
    return DoubleArray(c.constraintCount) { k -> (fp[k] - fm[k]) / (2.0 * h) }
  }

  /** Computes `J̇ q̇ + φ_tt` using directional second derivative along `v = (q̇, 1)`. */
  private fun constraintBiasAcceleration(
    c: HolonomicConstraints,
    q: DoubleArray,
    qDot: DoubleArray,
    t: Double,
    fd: Double,
  ): DoubleArray {
    val h = fd
    val qp = DoubleArray(c.dof) { i -> q[i] + h * qDot[i] }
    val qm = DoubleArray(c.dof) { i -> q[i] - h * qDot[i] }
    val f0 = c.evaluate(q, t)
    val fp = c.evaluate(qp, t + h)
    val fm = c.evaluate(qm, t - h)
    return DoubleArray(c.constraintCount) { k -> (fp[k] - 2.0 * f0[k] + fm[k]) / (h * h) }
  }

  private fun allFinite(a: DoubleArray): Boolean = a.all { it.isFinite() }
  private fun errInvalid(msg: String): MechanicsResult.Err = MechanicsResult.Err(MechanicsFailure.InvalidInput(msg))
  private fun errNonFinite(msg: String): MechanicsResult.Err = MechanicsResult.Err(MechanicsFailure.NonFiniteInput(msg))
  private fun errNumerical(msg: String): MechanicsResult.Err = MechanicsResult.Err(MechanicsFailure.NumericalFailure(msg))
}
