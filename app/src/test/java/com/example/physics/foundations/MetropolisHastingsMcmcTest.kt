package com.example.physics.foundations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

class MetropolisHastingsMcmcTest {

  @Test
  fun mcmc_samplesGaussianTargetReproduciblyWithMixingDiagnostics() {
    // Target: N(mu=3.0, sigma=2.0)
    val mu = 3.0
    val sigma = 2.0
    val logTarget: (DoubleArray) -> Double = { x ->
      val z = (x[0] - mu) / sigma
      -0.5 * z * z
    }
    val prop = GaussianRandomWalkProposal(doubleArrayOf(2.4))
    val cfg = McmcConfig(sampleCount = 8_000, burnIn = 1_000, thinning = 2, seed = 2026L, retainChain = true)

    val r1 = (MetropolisHastingsSampler.sample(doubleArrayOf(-5.0), logTarget, prop, cfg) as McmcResult.Ok).value
    val r2 = (MetropolisHastingsSampler.sample(doubleArrayOf(-5.0), logTarget, prop, cfg) as McmcResult.Ok).value

    val s1 = r1.parameterSummaries[0]
    val s2 = r2.parameterSummaries[0]
    assertEquals(s1.mean, s2.mean, 0.0)
    assertEquals(s1.variance, s2.variance, 0.0)
    assertEquals(mu, s1.mean, 0.15)
    assertEquals(sigma * sigma, s1.variance, 0.5)
    assertTrue("Acceptance rate should be reasonable: ${r1.samplingAcceptanceRate}", r1.samplingAcceptanceRate in 0.3..0.8)
    assertTrue("ESS should be substantial: ${s1.effectiveSampleSize}", s1.effectiveSampleSize > 500.0)
    assertTrue("Autocorrelation should be finite and in [-1, 1]", s1.lag1Autocorrelation in -1.0..1.0)
    assertEquals(8_000, r1.copyChain()!!.size)
    assertEquals(1_000L + 8_000L * 2L, r1.totalProposals)
    // Single-chain caveat always present
    assertTrue(r1.warnings.any { it.contains("R-hat") })
  }

  @Test
  fun mcmc_asymmetricLogNormalProposalRequiresExactHastingsCorrection() {
    // Target: Gamma(shape=k=4.0, rate=beta=2.0) on x > 0 -> E[X] = k/beta = 2.0, Var[X] = k/beta^2 = 1.0
    // log p(x) = (k - 1) ln(x) - beta * x  (for x > 0, -Inf otherwise)
    val k = 4.0
    val beta = 2.0
    val logTarget: (DoubleArray) -> Double = { x ->
      if (x[0] <= 0.0) Double.NEGATIVE_INFINITY else (k - 1.0) * ln(x[0]) - beta * x[0]
    }
    val asymProp = LogNormalRandomWalkProposal(doubleArrayOf(0.5))
    val cfg = McmcConfig(sampleCount = 12_000, burnIn = 2_000, thinning = 2, seed = 42L)
    val res = (MetropolisHastingsSampler.sample(doubleArrayOf(1.5), logTarget, asymProp, cfg) as McmcResult.Ok).value
    val s = res.parameterSummaries[0]

    // Without the Hastings correction ln(x'/x), the mean would be biased to (k-1)/beta = 1.5 instead of 2.0!
    assertEquals(2.0, s.mean, 0.12)
    assertEquals(1.0, s.variance, 0.25)
    assertNotNull(s.quantiles[0.5])
  }

  @Test
  fun mcmc_burnInThinningLowAcceptanceWarningsAndFailureModes() {
    val logTarget: (DoubleArray) -> Double = { x -> -0.5 * x[0] * x[0] }

    // Tiny step -> very high acceptance + high autocorrelation + low ESS warning
    val slow = (MetropolisHastingsSampler.sample(
      doubleArrayOf(0.0),
      logTarget,
      GaussianRandomWalkProposal(doubleArrayOf(0.01)),
      McmcConfig(sampleCount = 300, burnIn = 50, thinning = 1, seed = 7L),
    ) as McmcResult.Ok).value
    assertTrue(slow.samplingAcceptanceRate > 0.9)
    assertTrue(slow.parameterSummaries[0].lag1Autocorrelation > 0.85)
    assertTrue(slow.warnings.any { it.contains("High acceptance") || it.contains("autocorrelation") })

    // Invalid initial log-target
    val badInit = MetropolisHastingsSampler.sample(
      doubleArrayOf(-1.0),
      logTarget = { x -> if (x[0] <= 0.0) Double.NEGATIVE_INFINITY else -x[0] },
      proposal = GaussianRandomWalkProposal(doubleArrayOf(0.5)),
    )
    assertTrue(badInit is McmcResult.Err && badInit.failure is McmcFailure.InvalidInitialLogTarget)

    // NaN logTarget during sampling
    var calls = 0
    val nanTarget = MetropolisHastingsSampler.sample(
      doubleArrayOf(0.0),
      logTarget = { calls++; if (calls > 2) Double.NaN else 0.0 },
      proposal = GaussianRandomWalkProposal(doubleArrayOf(0.5)),
      config = McmcConfig(sampleCount = 20, burnIn = 0),
    )
    assertTrue(nanTarget is McmcResult.Err && nanTarget.failure is McmcFailure.InvalidLogTarget)

    // Exceeded proposal budget
    val overBudget = MetropolisHastingsSampler.sample(
      doubleArrayOf(0.0),
      logTarget,
      GaussianRandomWalkProposal(doubleArrayOf(1.0)),
      McmcConfig(sampleCount = 1_000, burnIn = 500, thinning = 2, maxTotalProposals = 1_000L),
    )
    assertTrue(overBudget is McmcResult.Err && overBudget.failure is McmcFailure.BudgetExceeded)
  }
}
