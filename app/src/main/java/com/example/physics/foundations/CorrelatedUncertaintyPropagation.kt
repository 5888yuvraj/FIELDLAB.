package com.example.physics.foundations

import com.example.physics.math.CholeskyDecomposition
import com.example.physics.math.DenseMatrix
import com.example.physics.math.DerivativeScheme
import com.example.physics.math.EigenResult
import com.example.physics.math.FiniteDifference
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.MathTolerances
import com.example.physics.math.MatrixNorms
import com.example.physics.math.SymmetricEigenSolver
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Typed failure taxonomy for correlated multivariate uncertainty propagation. */
sealed interface UncertaintyFailure {
  data class InvalidInput(val detail: String) : UncertaintyFailure
  data class DimensionMismatch(val detail: String) : UncertaintyFailure
  data class NonFiniteInput(val detail: String) : UncertaintyFailure
  data class NonFiniteOutput(val detail: String) : UncertaintyFailure
  data class AsymmetricCovariance(val row: Int, val col: Int, val asymmetry: Double, val tolerance: Double) :
    UncertaintyFailure
  data class NotPositiveSemidefinite(
    val minEigenvalue: Double,
    val tolerance: Double,
    val detail: String,
  ) : UncertaintyFailure
  data class DerivativeUnavailable(val index: Int, val detail: String) : UncertaintyFailure
  data class NegativeVariance(val outputIndex: Int, val computedVariance: Double, val tolerance: Double) :
    UncertaintyFailure
}

/** Result wrapper returned by checked correlated uncertainty propagation APIs. */
sealed interface UncertaintyResult<out T> {
  data class Ok<T>(val value: T) : UncertaintyResult<T>
  data class Err(val failure: UncertaintyFailure) : UncertaintyResult<Nothing>
}

/** Factorization path selected for a validated covariance matrix. */
enum class CovarianceFactorMode {
  /** Strictly positive-definite covariance factored via lower-triangular Cholesky (`Σ = L Lᵀ`). */
  CHOLESKY_SPD,

  /** Positive-semidefinite (singular/near-singular) covariance factored via symmetric eigendecomposition (`Σ = Q Λ₊ Qᵀ`). */
  SPECTRAL_PSD,
}

/**
 * Immutable validated input covariance matrix `Σ` together with a square-root factor `B`
 * satisfying `B Bᵀ = Σ` (reused directly by correlated Monte Carlo sampling).
 *
 * Tolerance-based adjustments are never silent: [wasSymmetrized], [maxRawAsymmetry],
 * [clampedNegativeEigenvaluesCount], [minRawEigenvalue], and [maxEigenvalueClampApplied]
 * record every applied adjustment explicitly.
 */
class ValidatedCovariance internal constructor(
  val dimension: Int,
  val covariance: DenseMatrix,
  /** Factor `B` (`n × n`) such that `B Bᵀ = Σ` for sampling `x = μ + B z`. */
  val sampleFactor: DenseMatrix,
  val factorMode: CovarianceFactorMode,
  val wasSymmetrized: Boolean,
  val maxRawAsymmetry: Double,
  val minRawEigenvalue: Double?,
  val clampedNegativeEigenvaluesCount: Int,
  val maxEigenvalueClampApplied: Double,
  val warnings: List<String>,
) {
  val standardDeviations: DoubleArray
    get() = DoubleArray(dimension) { i -> sqrt(max(covariance[i, i], 0.0)) }
}

/** Source of Jacobian/gradient used in first-order covariance propagation. */
enum class UncertaintyDerivativeSource {
  EXACT_LINEAR_MODEL,
  ANALYTIC_OVERRIDE,
  NUMERICAL_FINITE_DIFFERENCE,
}

/** Result of correlated N-dimensional covariance propagation `Σ_y ≈ J Σ_x Jᵀ`. */
class CorrelatedPropagationResult internal constructor(
  private val nominalData: DoubleArray,
  val outputCovariance: DenseMatrix,
  private val stdUncData: DoubleArray,
  private val correlationData: DenseMatrix,
  private val correlationDefinedMask: BooleanArray,
  val jacobian: DenseMatrix,
  val derivativeSource: UncertaintyDerivativeSource,
  /** `true` only for exact linear transformations `y = A x + b`; `false` for first-order nonlinear Taylor approximations. */
  val isExactForLinearModel: Boolean,
  val covarianceDiagnostics: ValidatedCovariance,
  val clampedOutputVarianceCount: Int,
  val warnings: List<String>,
) {
  val outputDimension: Int get() = nominalData.size
  val inputDimension: Int get() = jacobian.cols

  fun copyNominalOutputs(): DoubleArray = nominalData.copyOf()
  fun copyStandardUncertainties(): DoubleArray = stdUncData.copyOf()

  /**
   * Returns the `m × m` output correlation matrix. Diagonal entries are `1.0` for positive-variance
   * outputs and `0.0` (undefined) for zero-variance outputs; off-diagonal entries involving any
   * zero-variance output are `Double.NaN` (check [isOutputCorrelationDefined]).
   */
  fun copyOutputCorrelation(): DenseMatrix = DenseMatrix.fromOwnedRowMajor(outputDimension, outputDimension, correlationData.copyData())

  fun isOutputCorrelationDefined(i: Int, j: Int): Boolean {
    require(i in 0 until outputDimension && j in 0 until outputDimension)
    return correlationDefinedMask[i] && correlationDefinedMask[j]
  }
}

/**
 * Pure-Kotlin correlated N-dimensional uncertainty propagation (`Σ_y ≈ J Σ_x Jᵀ`) and covariance
 * validation/factorization engine.
 *
 * Reuses [CholeskyDecomposition], [SymmetricEigenSolver], [FiniteDifference], [DenseMatrix],
 * [MatrixNorms], and [MathTolerances]. Does not duplicate `ErrorPropagation`'s existing 1D/2D/3D/ND
 * independent APIs.
 */
object CorrelatedUncertaintyPropagation {

  /**
   * Validates symmetry, finiteness, non-negative diagonals, and positive-semidefiniteness of an
   * `n × n` covariance matrix `Σ`, and computes a sampling factor `B` with `B Bᵀ = Σ`.
   *
   * Materially asymmetric or indefinite matrices are rejected explicitly with
   * [UncertaintyFailure.AsymmetricCovariance] or [UncertaintyFailure.NotPositiveSemidefinite].
   * Tiny asymmetry within `(symAbsTol, symRelTol)` or tiny negative eigenvalues within
   * `[-psdRelTol * max(λ_max, 1e-300), 0)` are explicitly recorded on the returned object.
   */
  fun validateCovariance(
    covariance: DenseMatrix,
    symAbsTol: Double = 0.0,
    symRelTol: Double = 1e-12,
    psdRelTol: Double = 1e-12,
  ): UncertaintyResult<ValidatedCovariance> {
    if (!covariance.isSquare) {
      return UncertaintyResult.Err(
        UncertaintyFailure.DimensionMismatch("Covariance must be square, got ${covariance.rows}×${covariance.cols}"),
      )
    }
    if (!symAbsTol.isFinite() || symAbsTol < 0.0 ||
      !symRelTol.isFinite() || symRelTol < 0.0 ||
      !psdRelTol.isFinite() || psdRelTol < 0.0
    ) {
      return UncertaintyResult.Err(UncertaintyFailure.InvalidInput("Tolerances must be finite and >= 0"))
    }

    val n = covariance.rows
    val warnings = mutableListOf<String>()

    // 1. Check symmetry and diagonals
    var maxAsym = 0.0
    var needsSymmetrize = false
    val symData = DoubleArray(n * n)
    for (r in 0 until n) {
      val diag = covariance[r, r]
      if (!diag.isFinite()) {
        return UncertaintyResult.Err(UncertaintyFailure.NonFiniteInput("Covariance diagonal [$r,$r] non-finite: $diag"))
      }
      if (diag < 0.0) {
        return UncertaintyResult.Err(
          UncertaintyFailure.NotPositiveSemidefinite(
            minEigenvalue = diag,
            tolerance = 0.0,
            detail = "Negative diagonal variance Σ[$r,$r] = $diag",
          ),
        )
      }
      symData[r * n + r] = MathTolerances.canonicalizeZero(diag)
      for (c in r + 1 until n) {
        val aij = covariance[r, c]
        val aji = covariance[c, r]
        if (!aij.isFinite() || !aji.isFinite()) {
          return UncertaintyResult.Err(UncertaintyFailure.NonFiniteInput("Covariance entry [$r,$c] non-finite"))
        }
        val asym = abs(aij - aji)
        if (asym > maxAsym) maxAsym = asym
        val scale = max(abs(aij), abs(aji))
        val tol = symAbsTol + symRelTol * scale
        if (asym > tol) {
          return UncertaintyResult.Err(UncertaintyFailure.AsymmetricCovariance(r, c, asym, tol))
        }
        if (aij != aji) needsSymmetrize = true
        val avg = MathTolerances.canonicalizeZero(0.5 * (aij + aji))
        symData[r * n + c] = avg
        symData[c * n + r] = avg
      }
    }
    if (needsSymmetrize) {
      warnings.add("Covariance symmetrized within tolerance (max raw asymmetry = $maxAsym)")
    }
    val symMat = DenseMatrix.fromOwnedRowMajor(n, n, symData)

    // 2. Fast SPD path via Cholesky
    if (MatrixNorms.normMax(symMat) == 0.0) {
      val zeros = DenseMatrix.fromOwnedRowMajor(n, n, DoubleArray(n * n))
      return UncertaintyResult.Ok(
        ValidatedCovariance(
          dimension = n,
          covariance = symMat,
          sampleFactor = zeros,
          factorMode = CovarianceFactorMode.SPECTRAL_PSD,
          wasSymmetrized = needsSymmetrize,
          maxRawAsymmetry = maxAsym,
          minRawEigenvalue = 0.0,
          clampedNegativeEigenvaluesCount = 0,
          maxEigenvalueClampApplied = 0.0,
          warnings = warnings + "Zero covariance matrix (exact deterministic inputs)",
        ),
      )
    }

    val chol = CholeskyDecomposition.factorize(symMat, symAbsTol = 0.0, symRelTol = 1e-15, pdTol = 0.0)
    if (chol is LinearAlgebraResult.Ok) {
      return UncertaintyResult.Ok(
        ValidatedCovariance(
          dimension = n,
          covariance = symMat,
          sampleFactor = chol.value.copyL(),
          factorMode = CovarianceFactorMode.CHOLESKY_SPD,
          wasSymmetrized = needsSymmetrize,
          maxRawAsymmetry = maxAsym,
          minRawEigenvalue = null,
          clampedNegativeEigenvaluesCount = 0,
          maxEigenvalueClampApplied = 0.0,
          warnings = warnings,
        ),
      )
    }

    // 3. Fallback PSD check via SymmetricEigenSolver (supports singular / near-singular PSD)
    val eig = when (val er = SymmetricEigenSolver.solve(symMat)) {
      is EigenResult.Ok -> er.value
      is EigenResult.Err -> {
        return UncertaintyResult.Err(
          UncertaintyFailure.NotPositiveSemidefinite(
            minEigenvalue = Double.NaN,
            tolerance = 0.0,
            detail = "Symmetric eigendecomposition failed: ${er.failure}",
          ),
        )
      }
    }
    val lambdas = eig.copyEigenvalues()
    val lamMax = lambdas.maxOrNull() ?: 0.0
    val lamMin = lambdas.minOrNull() ?: 0.0
    val negTol = psdRelTol * max(lamMax, 0.0)
    if (lamMin < -negTol) {
      return UncertaintyResult.Err(
        UncertaintyFailure.NotPositiveSemidefinite(
          minEigenvalue = lamMin,
          tolerance = negTol,
          detail = "Covariance has negative eigenvalue $lamMin beyond PSD tolerance -$negTol",
        ),
      )
    }

    val q = eig.copyEigenvectors()
    val bData = DoubleArray(n * n)
    var clampedCount = 0
    var maxClamp = 0.0
    for (j in 0 until n) {
      val lj = lambdas[j]
      val sqrtLj = when {
        lj > 0.0 -> sqrt(lj)
        lj < 0.0 -> {
          clampedCount++
          if (abs(lj) > maxClamp) maxClamp = abs(lj)
          0.0
        }
        else -> 0.0
      }
      if (sqrtLj > 0.0) {
        for (i in 0 until n) {
          bData[i * n + j] = MathTolerances.canonicalizeZero(q[i, j] * sqrtLj)
        }
      }
    }
    if (clampedCount > 0) {
      warnings.add("Clamped $clampedCount tiny negative eigenvalue(s) within PSD tolerance (max clamp = $maxClamp)")
    } else {
      warnings.add("Singular PSD covariance matrix factored via spectral decomposition")
    }
    return UncertaintyResult.Ok(
      ValidatedCovariance(
        dimension = n,
        covariance = symMat,
        sampleFactor = DenseMatrix.fromOwnedRowMajor(n, n, bData),
        factorMode = CovarianceFactorMode.SPECTRAL_PSD,
        wasSymmetrized = needsSymmetrize,
        maxRawAsymmetry = maxAsym,
        minRawEigenvalue = lamMin,
        clampedNegativeEigenvaluesCount = clampedCount,
        maxEigenvalueClampApplied = maxClamp,
        warnings = warnings,
      ),
    )
  }

  /**
   * Exact covariance propagation for a linear map `y = A x + b`: `μ_y = A μ_x + b`, `Σ_y = A Σ_x Aᵀ`.
   */
  fun propagateLinear(
    matrixA: DenseMatrix,
    inputMean: DoubleArray,
    inputCovariance: DenseMatrix,
    offset: DoubleArray? = null,
    symAbsTol: Double = 0.0,
    symRelTol: Double = 1e-12,
    psdRelTol: Double = 1e-12,
  ): UncertaintyResult<CorrelatedPropagationResult> {
    val m = matrixA.rows
    val n = matrixA.cols
    if (inputMean.size != n) {
      return UncertaintyResult.Err(
        UncertaintyFailure.DimensionMismatch("inputMean length (${inputMean.size}) must match matrixA cols ($n)"),
      )
    }
    if (offset != null && offset.size != m) {
      return UncertaintyResult.Err(
        UncertaintyFailure.DimensionMismatch("offset length (${offset.size}) must match matrixA rows ($m)"),
      )
    }
    if (inputCovariance.rows != n || inputCovariance.cols != n) {
      return UncertaintyResult.Err(
        UncertaintyFailure.DimensionMismatch("inputCovariance must be ${n}x$n, got ${inputCovariance.rows}x${inputCovariance.cols}"),
      )
    }
    for (i in inputMean.indices) {
      if (!inputMean[i].isFinite()) {
        return UncertaintyResult.Err(UncertaintyFailure.NonFiniteInput("inputMean[$i] non-finite"))
      }
    }
    if (offset != null) {
      for (i in offset.indices) {
        if (!offset[i].isFinite()) {
          return UncertaintyResult.Err(UncertaintyFailure.NonFiniteInput("offset[$i] non-finite"))
        }
      }
    }
    val validCov = when (val r = validateCovariance(inputCovariance, symAbsTol, symRelTol, psdRelTol)) {
      is UncertaintyResult.Ok -> r.value
      is UncertaintyResult.Err -> return r
    }
    val ax = when (val r = matrixA.multiplyVector(inputMean)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return UncertaintyResult.Err(UncertaintyFailure.NonFiniteOutput("A * mean overflowed"))
    }
    val yNom = DoubleArray(m) { i ->
      val v = if (offset != null) ax[i] + offset[i] else ax[i]
      if (!v.isFinite()) return UncertaintyResult.Err(UncertaintyFailure.NonFiniteOutput("Linear output[$i] overflowed"))
      MathTolerances.canonicalizeZero(v)
    }
    return buildPropagatedResult(
      nominal = yNom,
      jacobian = matrixA,
      validCov = validCov,
      source = UncertaintyDerivativeSource.EXACT_LINEAR_MODEL,
      isExactLinear = true,
    )
  }

  /** First-order correlated uncertainty propagation for a scalar output `y = f(x)`. */
  fun propagateScalar(
    f: (DoubleArray) -> Double,
    inputMean: DoubleArray,
    inputCovariance: DenseMatrix,
    analyticGradient: ((DoubleArray) -> DoubleArray)? = null,
    steps: DoubleArray? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
    isLinear: Boolean = false,
    symAbsTol: Double = 0.0,
    symRelTol: Double = 1e-12,
    psdRelTol: Double = 1e-12,
  ): UncertaintyResult<CorrelatedPropagationResult> =
    propagateVector(
      f = { x -> doubleArrayOf(f(x)) },
      inputMean = inputMean,
      inputCovariance = inputCovariance,
      analyticJacobian = analyticGradient?.let { grad ->
        { x ->
          val g = grad(x)
          (DenseMatrix.fromRows(arrayOf(g)) as? LinearAlgebraResult.Ok)?.value
            ?: throw IllegalArgumentException("analyticGradient returned invalid/non-finite vector")
        }
      },
      steps = steps,
      scheme = scheme,
      isLinear = isLinear,
      symAbsTol = symAbsTol,
      symRelTol = symRelTol,
      psdRelTol = psdRelTol,
    )

  /**
   * First-order correlated covariance propagation for a vector output `y = f(x) ∈ ℝ^m`:
   * `Σ_y ≈ J Σ_x Jᵀ`, where `J_{ij} = ∂f_i/∂x_j`.
   *
   * Reuses [FiniteDifference.firstDerivative] when [analyticJacobian] is omitted.
   */
  fun propagateVector(
    f: (DoubleArray) -> DoubleArray,
    inputMean: DoubleArray,
    inputCovariance: DenseMatrix,
    analyticJacobian: ((DoubleArray) -> DenseMatrix)? = null,
    steps: DoubleArray? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
    isLinear: Boolean = false,
    symAbsTol: Double = 0.0,
    symRelTol: Double = 1e-12,
    psdRelTol: Double = 1e-12,
  ): UncertaintyResult<CorrelatedPropagationResult> {
    val n = inputMean.size
    if (n < 1) {
      return UncertaintyResult.Err(UncertaintyFailure.InvalidInput("inputMean must be non-empty"))
    }
    if (inputCovariance.rows != n || inputCovariance.cols != n) {
      return UncertaintyResult.Err(
        UncertaintyFailure.DimensionMismatch("inputCovariance must be ${n}x$n, got ${inputCovariance.rows}x${inputCovariance.cols}"),
      )
    }
    if (steps != null && steps.size != n) {
      return UncertaintyResult.Err(
        UncertaintyFailure.DimensionMismatch("steps length (${steps.size}) must match inputMean length ($n)"),
      )
    }
    for (i in 0 until n) {
      if (!inputMean[i].isFinite()) {
        return UncertaintyResult.Err(UncertaintyFailure.NonFiniteInput("inputMean[$i] non-finite"))
      }
      if (steps != null && (!steps[i].isFinite() || steps[i] <= 0.0)) {
        return UncertaintyResult.Err(UncertaintyFailure.InvalidInput("steps[$i] must be finite and > 0"))
      }
    }
    val validCov = when (val r = validateCovariance(inputCovariance, symAbsTol, symRelTol, psdRelTol)) {
      is UncertaintyResult.Ok -> r.value
      is UncertaintyResult.Err -> return r
    }

    val y0 = f(inputMean.copyOf())
    val m = y0.size
    if (m < 1) {
      return UncertaintyResult.Err(UncertaintyFailure.InvalidInput("f returned empty output vector"))
    }
    for (i in 0 until m) {
      if (!y0[i].isFinite()) {
        return UncertaintyResult.Err(UncertaintyFailure.NonFiniteOutput("f(inputMean)[$i] non-finite: ${y0[i]}"))
      }
    }

    val source: UncertaintyDerivativeSource
    val jMat: DenseMatrix
    if (analyticJacobian != null) {
      source = if (isLinear) UncertaintyDerivativeSource.EXACT_LINEAR_MODEL else UncertaintyDerivativeSource.ANALYTIC_OVERRIDE
      val j = analyticJacobian(inputMean.copyOf())
      if (j.rows != m || j.cols != n) {
        return UncertaintyResult.Err(
          UncertaintyFailure.DimensionMismatch("analyticJacobian must be ${m}x$n, got ${j.rows}x${j.cols}"),
        )
      }
      jMat = j
    } else {
      source = UncertaintyDerivativeSource.NUMERICAL_FINITE_DIFFERENCE
      val jData = DoubleArray(m * n)
      for (col in 0 until n) {
        val xj = inputMean[col]
        val h = steps?.get(col)
        for (row in 0 until m) {
          val deriv = FiniteDifference.firstDerivative(
            f = { probeVal ->
              val probe = inputMean.copyOf()
              probe[col] = probeVal
              val out = f(probe)
              if (out.size != m) Double.NaN else out[row]
            },
            x = xj,
            step = h,
            scheme = scheme,
          ) ?: return UncertaintyResult.Err(
            UncertaintyFailure.DerivativeUnavailable(col, "Finite-difference ∂f[$row]/∂x[$col] failed at $xj"),
          )
          jData[row * n + col] = MathTolerances.canonicalizeZero(deriv)
        }
      }
      jMat = DenseMatrix.fromOwnedRowMajor(m, n, jData)
    }

    return buildPropagatedResult(
      nominal = DoubleArray(m) { MathTolerances.canonicalizeZero(y0[it]) },
      jacobian = jMat,
      validCov = validCov,
      source = source,
      isExactLinear = isLinear,
    )
  }

  private fun buildPropagatedResult(
    nominal: DoubleArray,
    jacobian: DenseMatrix,
    validCov: ValidatedCovariance,
    source: UncertaintyDerivativeSource,
    isExactLinear: Boolean,
  ): UncertaintyResult<CorrelatedPropagationResult> {
    val m = nominal.size
    val jSig = when (val r = jacobian.multiply(validCov.covariance)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return UncertaintyResult.Err(UncertaintyFailure.NonFiniteOutput("J * Σ overflowed"))
    }
    val rawOutCov = when (val r = jSig.multiply(jacobian.transpose())) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return UncertaintyResult.Err(UncertaintyFailure.NonFiniteOutput("J * Σ * Jᵀ overflowed"))
    }

    val warnings = validCov.warnings.toMutableList()
    if (!isExactLinear) {
      warnings.add("First-order linear approximation around nominal mean; higher-order nonlinearity ignored.")
    }

    val covData = DoubleArray(m * m)
    val stdUnc = DoubleArray(m)
    val definedMask = BooleanArray(m)
    var clampedCount = 0
    val scaleMat = MatrixNorms.normMax(rawOutCov)
    val clampTol = 16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE * max(scaleMat, 0.0)

    for (i in 0 until m) {
      val diag = rawOutCov[i, i]
      val cleanDiag = when {
        diag >= 0.0 -> diag
        diag >= -clampTol -> {
          clampedCount++
          0.0
        }
        else -> {
          return UncertaintyResult.Err(
            UncertaintyFailure.NegativeVariance(i, diag, clampTol),
          )
        }
      }
      covData[i * m + i] = MathTolerances.canonicalizeZero(cleanDiag)
      stdUnc[i] = MathTolerances.canonicalizeZero(sqrt(cleanDiag))
      definedMask[i] = stdUnc[i] > 0.0
      for (j in i + 1 until m) {
        val avg = MathTolerances.canonicalizeZero(0.5 * (rawOutCov[i, j] + rawOutCov[j, i]))
        covData[i * m + j] = avg
        covData[j * m + i] = avg
      }
    }
    if (clampedCount > 0) {
      warnings.add("Clamped $clampedCount tiny negative output variance(s) within machine-epsilon tolerance ($clampTol)")
    }

    val corrData = DoubleArray(m * m)
    for (i in 0 until m) {
      for (j in 0 until m) {
        corrData[i * m + j] = when {
          i == j -> if (definedMask[i]) 1.0 else 0.0
          definedMask[i] && definedMask[j] -> {
            val r = covData[i * m + j] / (stdUnc[i] * stdUnc[j])
            MathTolerances.canonicalizeZero(r.coerceIn(-1.0, 1.0))
          }
          else -> Double.NaN
        }
      }
    }

    return UncertaintyResult.Ok(
      CorrelatedPropagationResult(
        nominalData = nominal,
        outputCovariance = DenseMatrix.fromOwnedRowMajor(m, m, covData),
        stdUncData = stdUnc,
        correlationData = DenseMatrix.fromOwnedRowMajor(m, m, corrData),
        correlationDefinedMask = definedMask,
        jacobian = jacobian,
        derivativeSource = source,
        isExactForLinearModel = isExactLinear,
        covarianceDiagnostics = validCov,
        clampedOutputVarianceCount = clampedCount,
        warnings = warnings,
      ),
    )
  }
}
