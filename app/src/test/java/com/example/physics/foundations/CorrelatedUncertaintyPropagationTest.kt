package com.example.physics.foundations

import com.example.physics.math.DenseMatrix
import com.example.physics.math.ErrorPropagation
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.UncertainValue
import com.example.physics.math.AnalysisResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class CorrelatedUncertaintyPropagationTest {

  private fun mat(vararg rows: DoubleArray): DenseMatrix =
    (DenseMatrix.fromRows(arrayOf(*rows)) as LinearAlgebraResult.Ok).value

  @Test
  fun independentCovariance_matchesExistingErrorPropagation() {
    val mean = doubleArrayOf(3.0, 4.0)
    val sx = 0.2
    val sy = 0.5
    val cov = mat(doubleArrayOf(sx * sx, 0.0), doubleArrayOf(0.0, sy * sy))
    val f: (DoubleArray) -> Double = { p -> sqrt(p[0] * p[0] + p[1] * p[1]) }

    val existing = (ErrorPropagation.propagate2D(
      f = { x, y -> sqrt(x * x + y * y) },
      x = UncertainValue(mean[0], sx),
      y = UncertainValue(mean[1], sy),
    ) as AnalysisResult.Ok).value

    val corr = (CorrelatedUncertaintyPropagation.propagateScalar(f, mean, cov) as UncertaintyResult.Ok).value
    assertEquals(existing.value, corr.copyNominalOutputs()[0], 1e-12)
    assertEquals(existing.rssUncertainty, corr.copyStandardUncertainties()[0], 1e-11)
    assertEquals(existing.rssUncertainty * existing.rssUncertainty, corr.outputCovariance[0, 0], 1e-11)
    assertEquals(CovarianceFactorMode.CHOLESKY_SPD, corr.covarianceDiagnostics.factorMode)
    assertFalse(corr.isExactForLinearModel)
  }

  @Test
  fun linearCorrelatedTransformation_exactCovarianceAndCorrelation() {
    // y0 = x0 + x1, y1 = x0 - x1 with Var(x0)=4, Var(x1)=1, Cov(x0,x1)=1 (rho=0.5)
    // Var(y0) = 4 + 1 + 2 = 7, Var(y1) = 4 + 1 - 2 = 3, Cov(y0,y1) = 4 - 1 = 3
    val a = mat(doubleArrayOf(1.0, 1.0), doubleArrayOf(1.0, -1.0))
    val mean = doubleArrayOf(2.0, -1.0)
    val cov = mat(doubleArrayOf(4.0, 1.0), doubleArrayOf(1.0, 1.0))
    val offset = doubleArrayOf(10.0, -5.0)

    val res = (CorrelatedUncertaintyPropagation.propagateLinear(a, mean, cov, offset) as UncertaintyResult.Ok).value
    assertTrue(res.isExactForLinearModel)
    assertEquals(UncertaintyDerivativeSource.EXACT_LINEAR_MODEL, res.derivativeSource)
    assertEquals(11.0, res.copyNominalOutputs()[0], 1e-14)
    assertEquals(-2.0, res.copyNominalOutputs()[1], 1e-14)
    assertEquals(7.0, res.outputCovariance[0, 0], 1e-13)
    assertEquals(3.0, res.outputCovariance[1, 1], 1e-13)
    assertEquals(3.0, res.outputCovariance[0, 1], 1e-13)
    assertEquals(3.0 / sqrt(21.0), res.copyOutputCorrelation()[0, 1], 1e-13)
  }

  @Test
  fun numericalJacobian_matchesAnalyticJacobian() {
    val mean = doubleArrayOf(2.0, 1.5, 0.5)
    val cov = mat(
      doubleArrayOf(0.04, 0.01, -0.005),
      doubleArrayOf(0.01, 0.09, 0.012),
      doubleArrayOf(-0.005, 0.012, 0.01),
    )
    val f: (DoubleArray) -> DoubleArray = { x ->
      doubleArrayOf(x[0] * x[1] + x[2] * x[2], x[0] * x[0] - x[1] * x[2])
    }
    val jac: (DoubleArray) -> DenseMatrix = { x ->
      mat(
        doubleArrayOf(x[1], x[0], 2.0 * x[2]),
        doubleArrayOf(2.0 * x[0], -x[2], -x[1]),
      )
    }

    val ana = (CorrelatedUncertaintyPropagation.propagateVector(f, mean, cov, jac) as UncertaintyResult.Ok).value
    val num = (CorrelatedUncertaintyPropagation.propagateVector(f, mean, cov, analyticJacobian = null)
      as UncertaintyResult.Ok).value

    for (i in 0 until 2) {
      for (j in 0 until 2) {
        assertEquals(ana.outputCovariance[i, j], num.outputCovariance[i, j], 1e-9)
      }
    }
    assertEquals(UncertaintyDerivativeSource.NUMERICAL_FINITE_DIFFERENCE, num.derivativeSource)
  }

  @Test
  fun covarianceValidation_handlesSingularPsdAndRejectsInvalidMatrices() {
    // Rank-1 singular PSD covariance: [[1, 2], [2, 4]] -> eigenvalues [0, 5]
    val singularPsd = mat(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 4.0))
    val okPsd = (CorrelatedUncertaintyPropagation.validateCovariance(singularPsd) as UncertaintyResult.Ok).value
    assertEquals(CovarianceFactorMode.SPECTRAL_PSD, okPsd.factorMode)
    val b = okPsd.sampleFactor
    val bbt = (b.multiply(b.transpose()) as LinearAlgebraResult.Ok).value
    assertEquals(1.0, bbt[0, 0], 1e-12)
    assertEquals(2.0, bbt[0, 1], 1e-12)
    assertEquals(4.0, bbt[1, 1], 1e-12)
    assertNotNull(okPsd.minRawEigenvalue)

    // Tiny negative eigenvalue within tolerance is explicitly clamped and reported
    val nearPsd = mat(doubleArrayOf(1.0, 1.0 + 1e-14), doubleArrayOf(1.0 + 1e-14, 1.0))
    val clamped = (CorrelatedUncertaintyPropagation.validateCovariance(nearPsd, psdRelTol = 1e-12)
      as UncertaintyResult.Ok).value
    assertTrue(clamped.clampedNegativeEigenvaluesCount > 0)
    assertTrue(clamped.warnings.isNotEmpty())

    // Materially indefinite matrix MUST be rejected
    val indef = mat(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 1.0))
    val errIndef = CorrelatedUncertaintyPropagation.validateCovariance(indef)
    assertTrue(errIndef is UncertaintyResult.Err && errIndef.failure is UncertaintyFailure.NotPositiveSemidefinite)

    // Materially asymmetric matrix MUST be rejected
    val asym = mat(doubleArrayOf(1.0, 0.5), doubleArrayOf(0.1, 1.0))
    val errAsym = CorrelatedUncertaintyPropagation.validateCovariance(asym)
    assertTrue(errAsym is UncertaintyResult.Err && errAsym.failure is UncertaintyFailure.AsymmetricCovariance)

    // Dimension mismatch and non-finite input
    val badDim = CorrelatedUncertaintyPropagation.propagateLinear(
      mat(doubleArrayOf(1.0, 0.0)),
      doubleArrayOf(1.0, 2.0, 3.0),
      mat(doubleArrayOf(1.0, 0.0), doubleArrayOf(0.0, 1.0)),
    )
    assertTrue(badDim is UncertaintyResult.Err && badDim.failure is UncertaintyFailure.DimensionMismatch)

    val badNan = CorrelatedUncertaintyPropagation.propagateScalar(
      f = { it[0] },
      inputMean = doubleArrayOf(Double.NaN),
      inputCovariance = mat(doubleArrayOf(1.0)),
    )
    assertTrue(badNan is UncertaintyResult.Err && badNan.failure is UncertaintyFailure.NonFiniteInput)
  }
}
