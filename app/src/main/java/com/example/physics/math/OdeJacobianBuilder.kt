package com.example.physics.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Result of a Jacobian build operation (analytic or finite-difference). */
internal sealed interface JacobianBuildResult {
  data class Ok(val matrix: DenseMatrix, val normInf: Double) : JacobianBuildResult
  data object Cancelled : JacobianBuildResult
  data class BudgetExceeded(
    val limitKind: String,
    val observed: Long,
    val limit: Long,
    val detail: String,
  ) : JacobianBuildResult

  data class NonFinite(val stage: String, val t: Double, val detail: String) : JacobianBuildResult
  data class Unrepresentable(
    val kind: UnrepresentableKind,
    val stage: String,
    val t: Double,
    val detail: String,
  ) : JacobianBuildResult
}

/** Result of assembling `W = I - (d * hSigned) * J`. */
internal sealed interface IterationMatrixResult {
  data class Ok(val matrix: DenseMatrix) : IterationMatrixResult
  data class Overflow(val stage: String, val detail: String) : IterationMatrixResult
}

/**
 * Pure-Kotlin callback-isolated analytic and finite-difference Jacobian builder, plus
 * iteration-matrix assembler `W = I - factorScale * J`.
 *
 * Reuses [DenseMatrix], [MatrixNorms.normInf], and [MathTolerances.MACHINE_EPSILON_DOUBLE].
 */
internal object OdeJacobianBuilder {
  private val SQRT_EPS: Double = sqrt(MathTolerances.MACHINE_EPSILON_DOUBLE)
  private val CBRT_EPS: Double = MathTolerances.MACHINE_EPSILON_DOUBLE.pow(1.0 / 3.0)

  /**
   * Builds `J(t, y)` into a freshly owned immutable [DenseMatrix] with strict callback isolation,
   * cooperative cancellation checks, and pre-operation budget enforcement.
   *
   * @param precomputedBaseRhs optional finite `f(t, y)` already computed at `(t, y)` so forward
   *   finite differences avoid a redundant base RHS evaluation.
   */
  fun buildJacobian(
    system: OdeSystem,
    jacobian: OdeJacobian?,
    t: Double,
    y: DoubleArray,
    jacConfig: JacobianConfig,
    maxRhsEvaluations: Long,
    maxJacobianEvaluations: Long,
    isCancelled: (() -> Boolean)?,
    counters: ImplicitRunCounters,
    callbackIn: DoubleArray,
    callbackOut: DoubleArray,
    jacScratch: DoubleArray,
    precomputedBaseRhs: DoubleArray? = null,
    baseScratch: DoubleArray? = null,
    pertScratch: DoubleArray? = null,
  ): JacobianBuildResult {
    val n = y.size
    val tCanon = MathTolerances.canonicalizeZero(t)

    if (isCancelled?.invoke() == true) return JacobianBuildResult.Cancelled
    if (counters.jacobianEvaluations >= maxJacobianEvaluations) {
      return JacobianBuildResult.BudgetExceeded(
        limitKind = "max_jacobian_evaluations",
        observed = counters.jacobianEvaluations,
        limit = maxJacobianEvaluations,
        detail = "Jacobian evaluation budget exhausted at t=$tCanon",
      )
    }

    // Increment before invoking callback / FD loop so aborted builds are counted with zero overshoot.
    counters.jacobianEvaluations++

    val rawResult = when (jacConfig.strategy) {
      JacobianStrategy.ANALYTIC -> {
        val cb = jacobian
          ?: return JacobianBuildResult.NonFinite(
            stage = "analytic_jacobian",
            t = tCanon,
            detail = "JacobianStrategy.ANALYTIC requires a non-null OdeJacobian",
          )
        buildAnalytic(cb, tCanon, y, n, callbackIn, jacScratch)
      }

      JacobianStrategy.FINITE_DIFFERENCE_FORWARD -> buildForwardFd(
        system = system,
        tCanon = tCanon,
        y = y,
        n = n,
        jacConfig = jacConfig,
        maxRhsEvaluations = maxRhsEvaluations,
        isCancelled = isCancelled,
        counters = counters,
        callbackIn = callbackIn,
        callbackOut = callbackOut,
        jacScratch = jacScratch,
        precomputedBaseRhs = precomputedBaseRhs,
        baseScratch = baseScratch ?: DoubleArray(n),
      )

      JacobianStrategy.FINITE_DIFFERENCE_CENTRAL -> buildCentralFd(
        system = system,
        tCanon = tCanon,
        y = y,
        n = n,
        jacConfig = jacConfig,
        maxRhsEvaluations = maxRhsEvaluations,
        isCancelled = isCancelled,
        counters = counters,
        callbackIn = callbackIn,
        callbackOut = callbackOut,
        jacScratch = jacScratch,
        pertScratch = pertScratch ?: DoubleArray(n),
      )
    }

    if (rawResult != null) return rawResult

    val owned = jacScratch.copyOf(n * n)
    canonicalizeInPlace(owned)
    val matrix = DenseMatrix.fromOwnedRowMajor(n, n, owned)
    val normInf = when (val nr = MatrixNorms.normInf(matrix)) {
      is LinearAlgebraResult.Ok -> nr.value
      is LinearAlgebraResult.Err -> return JacobianBuildResult.Unrepresentable(
        kind = UnrepresentableKind.OVERFLOW,
        stage = "jacobian_norm",
        t = tCanon,
        detail = "Jacobian infinity norm overflowed: ${nr.failure}",
      )
    }
    return JacobianBuildResult.Ok(matrix, normInf)
  }

  /**
   * Assembles `W = I - factorScale * J` where `factorScale = d * hSigned`.
   * Explicitly checks both product overflow (`factorScale * J[r, c]`) and subtraction overflow.
   */
  fun assembleIterationMatrix(
    jac: DenseMatrix,
    factorScale: Double,
  ): IterationMatrixResult {
    val n = jac.rows
    val data = DoubleArray(n * n)
    for (r in 0 until n) {
      for (c in 0 until n) {
        val prod = factorScale * jac.getUnchecked(r, c)
        if (!prod.isFinite()) {
          return IterationMatrixResult.Overflow(
            stage = "assemble_w_product",
            detail = "d*h*J overflowed at ($r, $c) for factorScale=$factorScale",
          )
        }
        val diag = if (r == c) 1.0 else 0.0
        val entry = diag - prod
        if (!entry.isFinite()) {
          return IterationMatrixResult.Overflow(
            stage = "assemble_w_sub",
            detail = "I - d*h*J overflowed at ($r, $c) for factorScale=$factorScale",
          )
        }
        data[r * n + c] = MathTolerances.canonicalizeZero(entry)
      }
    }
    return IterationMatrixResult.Ok(DenseMatrix.fromOwnedRowMajor(n, n, data))
  }

  private fun buildAnalytic(
    jacobian: OdeJacobian,
    tCanon: Double,
    y: DoubleArray,
    n: Int,
    callbackIn: DoubleArray,
    jacScratch: DoubleArray,
  ): JacobianBuildResult? {
    for (i in 0 until n) callbackIn[i] = MathTolerances.canonicalizeZero(y[i])
    jacScratch.fill(Double.NaN, 0, n * n)
    jacobian.evaluate(tCanon, callbackIn, jacScratch)
    for (i in 0 until n * n) {
      val v = jacScratch[i]
      if (!v.isFinite()) {
        val r = i / n
        val c = i % n
        return JacobianBuildResult.NonFinite(
          stage = "analytic_jacobian",
          t = tCanon,
          detail = "Analytic Jacobian returned non-finite value $v at ($r, $c), t=$tCanon",
        )
      }
    }
    return null
  }

  private fun buildForwardFd(
    system: OdeSystem,
    tCanon: Double,
    y: DoubleArray,
    n: Int,
    jacConfig: JacobianConfig,
    maxRhsEvaluations: Long,
    isCancelled: (() -> Boolean)?,
    counters: ImplicitRunCounters,
    callbackIn: DoubleArray,
    callbackOut: DoubleArray,
    jacScratch: DoubleArray,
    precomputedBaseRhs: DoubleArray?,
    baseScratch: DoubleArray,
  ): JacobianBuildResult? {
    val base = if (precomputedBaseRhs != null) {
      if (!isAllFinite(precomputedBaseRhs)) {
        return JacobianBuildResult.NonFinite(
          stage = "fd_jacobian_probe",
          t = tCanon,
          detail = "Base RHS for forward FD Jacobian is non-finite at t=$tCanon",
        )
      }
      precomputedBaseRhs
    } else {
      evalFdRhs(system, tCanon, y, n, maxRhsEvaluations, isCancelled, counters, callbackIn, callbackOut)?.let {
        return it
      }
      if (!isAllFinite(callbackOut)) {
        return JacobianBuildResult.NonFinite(
          stage = "fd_jacobian_probe",
          t = tCanon,
          detail = "Base RHS evaluation for forward FD Jacobian returned non-finite at t=$tCanon",
        )
      }
      for (i in 0 until n) baseScratch[i] = callbackOut[i]
      baseScratch
    }

    val factor = jacConfig.finiteDifferenceFactor ?: SQRT_EPS
    for (j in 0 until n) {
      if (isCancelled?.invoke() == true) return JacobianBuildResult.Cancelled
      val yj = y[j]
      val delta = factor * max(abs(yj), jacConfig.scaleAt(j))
      if (!delta.isFinite() || delta == 0.0) {
        return JacobianBuildResult.Unrepresentable(
          kind = if (!delta.isFinite()) UnrepresentableKind.OVERFLOW else UnrepresentableKind.UNDERFLOW_TO_ZERO,
          stage = "jacobian_fd_step",
          t = tCanon,
          detail = "Unusable forward FD perturbation delta=$delta for component $j at y[$j]=$yj",
        )
      }

      // First try +delta; if overflow or zero-ulp, flip sign once to -delta.
      var usedNegative = false
      var yPert = yj + delta
      var effH = yPert - yj
      if (!yPert.isFinite() || !effH.isFinite() || effH == 0.0) {
        usedNegative = true
        yPert = yj - delta
        effH = yPert - yj
      }
      if (!yPert.isFinite() || !effH.isFinite() || effH == 0.0) {
        val kind = if (!yPert.isFinite()) UnrepresentableKind.OVERFLOW else UnrepresentableKind.UNDERFLOW_TO_ZERO
        return JacobianBuildResult.Unrepresentable(
          kind = kind,
          stage = "jacobian_fd_step",
          t = tCanon,
          detail = "Forward FD perturbation could not produce a distinct finite state for component $j (y[$j]=$yj, delta=$delta)",
        )
      }

      evalFdColumnRhs(system, tCanon, y, j, yPert, n, maxRhsEvaluations, isCancelled, counters, callbackIn, callbackOut)
        ?.let { return it }

      // If forward probe hit non-finite output and we have not yet flipped direction, try -delta once.
      if (!isAllFinite(callbackOut)) {
        if (!usedNegative) {
          val yPertNeg = yj - delta
          val effHNeg = yPertNeg - yj
          if (yPertNeg.isFinite() && effHNeg.isFinite() && effHNeg != 0.0) {
            evalFdColumnRhs(system, tCanon, y, j, yPertNeg, n, maxRhsEvaluations, isCancelled, counters, callbackIn, callbackOut)
              ?.let { return it }
            if (isAllFinite(callbackOut)) {
              effH = effHNeg
            } else {
              return JacobianBuildResult.NonFinite(
                stage = "fd_jacobian_probe",
                t = tCanon,
                detail = "Forward FD probe returned non-finite derivative in both directions for component $j at t=$tCanon",
              )
            }
          } else {
            return JacobianBuildResult.NonFinite(
              stage = "fd_jacobian_probe",
              t = tCanon,
              detail = "Forward FD probe returned non-finite derivative for component $j at t=$tCanon",
            )
          }
        } else {
          return JacobianBuildResult.NonFinite(
            stage = "fd_jacobian_probe",
            t = tCanon,
            detail = "Forward FD probe returned non-finite derivative for component $j at t=$tCanon",
          )
        }
      }

      for (r in 0 until n) {
        val diff = callbackOut[r] - base[r]
        val q = diff / effH
        if (!diff.isFinite() || !q.isFinite()) {
          return JacobianBuildResult.Unrepresentable(
            kind = UnrepresentableKind.OVERFLOW,
            stage = "jacobian_fd_quotient",
            t = tCanon,
            detail = "Forward FD quotient overflowed at ($r, $j) with effH=$effH",
          )
        }
        jacScratch[r * n + j] = q
      }
    }
    return null
  }

  private fun buildCentralFd(
    system: OdeSystem,
    tCanon: Double,
    y: DoubleArray,
    n: Int,
    jacConfig: JacobianConfig,
    maxRhsEvaluations: Long,
    isCancelled: (() -> Boolean)?,
    counters: ImplicitRunCounters,
    callbackIn: DoubleArray,
    callbackOut: DoubleArray,
    jacScratch: DoubleArray,
    pertScratch: DoubleArray,
  ): JacobianBuildResult? {
    val factor = jacConfig.finiteDifferenceFactor ?: CBRT_EPS
    for (j in 0 until n) {
      if (isCancelled?.invoke() == true) return JacobianBuildResult.Cancelled
      val yj = y[j]
      val delta = factor * max(abs(yj), jacConfig.scaleAt(j))
      if (!delta.isFinite() || delta == 0.0) {
        return JacobianBuildResult.Unrepresentable(
          kind = if (!delta.isFinite()) UnrepresentableKind.OVERFLOW else UnrepresentableKind.UNDERFLOW_TO_ZERO,
          stage = "jacobian_fd_step",
          t = tCanon,
          detail = "Unusable central FD perturbation delta=$delta for component $j at y[$j]=$yj",
        )
      }
      val yPlus = yj + delta
      val yMinus = yj - delta
      val effSpan = yPlus - yMinus
      if (!yPlus.isFinite() || !yMinus.isFinite() || !effSpan.isFinite() || effSpan == 0.0) {
        val kind = if (!yPlus.isFinite() || !yMinus.isFinite() || !effSpan.isFinite()) {
          UnrepresentableKind.OVERFLOW
        } else {
          UnrepresentableKind.UNDERFLOW_TO_ZERO
        }
        return JacobianBuildResult.Unrepresentable(
          kind = kind,
          stage = "jacobian_fd_step",
          t = tCanon,
          detail = "Central FD perturbation failed representability for component $j (y[$j]=$yj, delta=$delta)",
        )
      }

      evalFdColumnRhs(system, tCanon, y, j, yPlus, n, maxRhsEvaluations, isCancelled, counters, callbackIn, callbackOut)
        ?.let { return it }
      if (!isAllFinite(callbackOut)) {
        return JacobianBuildResult.NonFinite(
          stage = "fd_jacobian_probe",
          t = tCanon,
          detail = "Central FD (+delta) probe returned non-finite derivative for component $j at t=$tCanon",
        )
      }
      for (r in 0 until n) pertScratch[r] = callbackOut[r]

      evalFdColumnRhs(system, tCanon, y, j, yMinus, n, maxRhsEvaluations, isCancelled, counters, callbackIn, callbackOut)
        ?.let { return it }
      if (!isAllFinite(callbackOut)) {
        return JacobianBuildResult.NonFinite(
          stage = "fd_jacobian_probe",
          t = tCanon,
          detail = "Central FD (-delta) probe returned non-finite derivative for component $j at t=$tCanon",
        )
      }

      for (r in 0 until n) {
        val diff = pertScratch[r] - callbackOut[r]
        val q = diff / effSpan
        if (!diff.isFinite() || !q.isFinite()) {
          return JacobianBuildResult.Unrepresentable(
            kind = UnrepresentableKind.OVERFLOW,
            stage = "jacobian_fd_quotient",
            t = tCanon,
            detail = "Central FD quotient overflowed at ($r, $j) with effSpan=$effSpan",
          )
        }
        jacScratch[r * n + j] = q
      }
    }
    return null
  }

  private fun evalFdRhs(
    system: OdeSystem,
    tCanon: Double,
    y: DoubleArray,
    n: Int,
    maxRhsEvaluations: Long,
    isCancelled: (() -> Boolean)?,
    counters: ImplicitRunCounters,
    callbackIn: DoubleArray,
    callbackOut: DoubleArray,
  ): JacobianBuildResult? {
    if (isCancelled?.invoke() == true) return JacobianBuildResult.Cancelled
    if (counters.rhsEvaluations >= maxRhsEvaluations) {
      return JacobianBuildResult.BudgetExceeded(
        limitKind = "max_rhs_evaluations",
        observed = counters.rhsEvaluations,
        limit = maxRhsEvaluations,
        detail = "RHS evaluation budget exhausted during FD Jacobian base evaluation at t=$tCanon",
      )
    }
    for (i in 0 until n) callbackIn[i] = MathTolerances.canonicalizeZero(y[i])
    callbackOut.fill(Double.NaN, 0, n)
    counters.rhsEvaluations++
    system.evaluate(tCanon, callbackIn, callbackOut)
    return null
  }

  private fun evalFdColumnRhs(
    system: OdeSystem,
    tCanon: Double,
    y: DoubleArray,
    perturbedIndex: Int,
    perturbedValue: Double,
    n: Int,
    maxRhsEvaluations: Long,
    isCancelled: (() -> Boolean)?,
    counters: ImplicitRunCounters,
    callbackIn: DoubleArray,
    callbackOut: DoubleArray,
  ): JacobianBuildResult? {
    if (isCancelled?.invoke() == true) return JacobianBuildResult.Cancelled
    if (counters.rhsEvaluations >= maxRhsEvaluations) {
      return JacobianBuildResult.BudgetExceeded(
        limitKind = "max_rhs_evaluations",
        observed = counters.rhsEvaluations,
        limit = maxRhsEvaluations,
        detail = "RHS evaluation budget exhausted during FD Jacobian probe for component $perturbedIndex at t=$tCanon",
      )
    }
    for (i in 0 until n) callbackIn[i] = MathTolerances.canonicalizeZero(y[i])
    callbackIn[perturbedIndex] = MathTolerances.canonicalizeZero(perturbedValue)
    callbackOut.fill(Double.NaN, 0, n)
    counters.rhsEvaluations++
    system.evaluate(tCanon, callbackIn, callbackOut)
    return null
  }
}
