package com.example.physics.foundations

import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

class MonteCarloEngineTest {

  private fun mat(vararg rows: DoubleArray): DenseMatrix =
    (DenseMatrix.fromRows(arrayOf(*rows)) as LinearAlgebraResult.Ok).value

  @Test
  fun propagation_isReproducibleAndRecoversCorrelatedVsIndependentVariance() {
    val cfg = MonteCarloConfig(sampleCount = 40_000, seed = 12345L)
    val mean = doubleArrayOf(1.0, 2.0)
    val covIndep = mat(doubleArrayOf(1.0, 0.0), doubleArrayOf(0.0, 1.0))
    val covCorr = mat(doubleArrayOf(1.0, 0.8), doubleArrayOf(0.8, 1.0))
    val model: (DoubleArray) -> Double = { x -> x[0] + x[1] }

    val r1 = (MonteCarloEngine.propagateCorrelatedGaussian(cfg, mean, covIndep, model) as MonteCarloResult.Ok).value
    val r2 = (MonteCarloEngine.propagateCorrelatedGaussian(cfg, mean, covIndep, model) as MonteCarloResult.Ok).value
    assertEquals(r1.mean, r2.mean, 0.0)
    assertEquals(r1.sampleVariance, r2.sampleVariance, 0.0)
    assertEquals(3.0, r1.mean, 0.03)
    assertEquals(2.0, r1.sampleVariance, 0.06) // Var(X+Y) = 1 + 1 = 2
    assertTrue(r1.quantiles != null && r1.quantiles!!.containsKey(0.5))
    assertEquals(3.0, r1.quantiles!![0.5]!!, 0.04)

    val rCorr = (MonteCarloEngine.propagateCorrelatedGaussian(cfg, mean, covCorr, model) as MonteCarloResult.Ok).value
    assertEquals(3.0, rCorr.mean, 0.04)
    assertEquals(3.6, rCorr.sampleVariance, 0.08) // Var(X+Y) = 1 + 1 + 2*0.8 = 3.6
    // Distinction: prediction interval (2.5% to 97.5%) is far wider than CI of the mean
    val meanCiWidth = rCorr.meanConfidenceUpper - rCorr.meanConfidenceLower
    val predWidth = rCorr.quantiles!![0.975]!! - rCorr.quantiles!![0.025]!!
    assertTrue("Prediction interval should be much wider than CI for the mean", predWidth > 10.0 * meanCiWidth)

    // Streaming mode omits sample storage
    val streaming = (MonteCarloEngine.propagateCorrelatedGaussian(
      cfg.copy(storeSamplesForQuantiles = false, sampleCount = 5_000),
      mean,
      covIndep,
      model,
    ) as MonteCarloResult.Ok).value
    assertTrue(!streaming.samplesStored)
    assertNull(streaming.quantiles)
  }

  @Test
  fun uniformIntegrationND_matchesAnalytical2DAnd3DIntegrals() {
    val cfg = MonteCarloConfig(sampleCount = 40_000, seed = 777L)
    // ∫_0^1 ∫_0^2 (x^2 + 3 y) dx dy = 2/3 + 6 = 20/3
    val res2d = (MonteCarloEngine.integrateUniformND(
      cfg,
      doubleArrayOf(0.0, 0.0),
      doubleArrayOf(1.0, 2.0),
    ) { x -> x[0] * x[0] + 3.0 * x[1] } as MonteCarloResult.Ok).value
    assertEquals(20.0 / 3.0, res2d.estimate, 4.0 * res2d.standardError)
    assertEquals(2.0, res2d.domainVolume, 1e-15)

    // ∫_[0,1]^3 x*y*z dx dy dz = 1/8 = 0.125
    val res3d = (MonteCarloEngine.integrateUniformND(
      cfg,
      doubleArrayOf(0.0, 0.0, 0.0),
      doubleArrayOf(1.0, 1.0, 1.0),
    ) { x -> x[0] * x[1] * x[2] } as MonteCarloResult.Ok).value
    assertEquals(0.125, res3d.estimate, 4.0 * res3d.standardError)
  }

  @Test
  fun importanceSampling_matchesReferenceAndDetectsWeightDegeneracy() {
    val cfg = MonteCarloConfig(sampleCount = 20_000, seed = 99L)
    // Compute ∫_{-∞}^{∞} exp(-0.5 x^2) dx = sqrt(2π) using N(0, 1.5^2) proposal
    val sigmaQ = 1.5
    val normConst = -0.5 * ln(2.0 * PI) - ln(sigmaQ)
    val res = (MonteCarloEngine.integrateImportanceND(
      config = cfg,
      proposalSampler = { rng -> doubleArrayOf(rng.nextGaussian(0.0, sigmaQ)) },
      logProposalDensity = { x -> normConst - 0.5 * (x[0] / sigmaQ) * (x[0] / sigmaQ) },
      integrand = { x -> exp(-0.5 * x[0] * x[0]) },
      minEssFraction = 0.5,
    ) as MonteCarloResult.Ok).value
    assertEquals(sqrt(2.0 * PI), res.estimate, 4.0 * res.standardError)
    assertTrue("Expected high ESS fraction with matched proposal, got ${res.essFraction}", res.essFraction > 0.7)

    // Mismatched tight proposal on shifted target triggers ESS failure when minEssFraction enforced
    val badCfg = MonteCarloConfig(sampleCount = 2_000, seed = 99L)
    val badSigma = 0.5
    val badNorm = -0.5 * ln(2.0 * PI) - ln(badSigma)
    val failEss = MonteCarloEngine.integrateImportanceND(
      config = badCfg,
      proposalSampler = { rng -> doubleArrayOf(rng.nextGaussian(0.0, badSigma)) },
      logProposalDensity = { x -> badNorm - 0.5 * (x[0] / badSigma) * (x[0] / badSigma) },
      integrand = { x -> exp(-0.5 * (x[0] - 4.0) * (x[0] - 4.0)) },
      minEssFraction = 0.25,
    )
    assertTrue(failEss is MonteCarloResult.Err && failEss.failure is MonteCarloFailure.InsufficientEffectiveSamples)
  }

  @Test
  fun failures_handleInvalidProposalNonFiniteOutputsAndBudgets() {
    val cfg = MonteCarloConfig(sampleCount = 100, seed = 1L)
    val badLogQ = MonteCarloEngine.integrateImportanceND(
      cfg,
      proposalSampler = { doubleArrayOf(0.0) },
      logProposalDensity = { Double.NaN },
      integrand = { 1.0 },
    )
    assertTrue(badLogQ is MonteCarloResult.Err && badLogQ.failure is MonteCarloFailure.InvalidProposalDensity)

    val nonFiniteModel = MonteCarloEngine.propagateScalar(
      cfg,
      sampler = { doubleArrayOf(0.0) },
      model = { Double.POSITIVE_INFINITY },
    )
    assertTrue(nonFiniteModel is MonteCarloResult.Err && nonFiniteModel.failure is MonteCarloFailure.NonFiniteOutput)

    val overBudget = MonteCarloEngine.propagateScalar(
      MonteCarloConfig(sampleCount = 1_000, maxTotalSamples = 500),
      sampler = { doubleArrayOf(0.0) },
      model = { 1.0 },
    )
    assertTrue(overBudget is MonteCarloResult.Err && overBudget.failure is MonteCarloFailure.BudgetExceeded)
  }
}
