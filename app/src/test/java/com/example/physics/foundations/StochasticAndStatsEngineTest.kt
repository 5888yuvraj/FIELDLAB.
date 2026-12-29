package com.example.physics.foundations

import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StochasticAndStatsEngineTest {

  private fun assertThrowsIae(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected
    }
  }

  @Test
  fun seededRng_isReproducibleAndInstancesAreIndependent() {
    val r1 = SeededRng(42L)
    val r2 = SeededRng(42L)
    val r3 = SeededRng(99L)
    val seq1 = DoubleArray(50) { r1.nextGaussian(2.0, 0.5) }
    val seq2 = DoubleArray(50) { r2.nextGaussian(2.0, 0.5) }
    val seq3 = DoubleArray(50) { r3.nextGaussian(2.0, 0.5) }
    assertArrayEquals(seq1, seq2, 0.0)
    assertNotEquals(seq1[0], seq3[0], 0.0)

    // Interleaved draws do not corrupt another generator
    val d1 = SeededRng.derive(1234L, 1L)
    val d2 = SeededRng.derive(1234L, 2L)
    assertNotEquals(d1.nextLong(), d2.nextLong())

    // Shuffling & sampling without replacement preserve uniqueness
    val chosen = r1.sampleWithoutReplacement(20, 8)
    assertEquals(8, chosen.toSet().size)
    assertTrue(chosen.all { it in 0..19 })
    assertEquals(20, r1.shuffledIndices(20).toSet().size)
  }

  @Test
  fun samplingDistributions_matchAnalyticalMomentsAndRejectBadParams() {
    val rng = SeededRng(20260301L)
    val n = 40_000

    // Gaussian N(3.0, 2.0^2)
    val gauss = DoubleArray(n) { rng.nextGaussian(3.0, 2.0) }
    val gs = StochasticAndStatsEngine.summarize(gauss)
    assertEquals(3.0, gs.mean, 0.05)
    assertEquals(2.0, gs.sampleStdDev, 0.05)
    assertEquals(0.0, gs.skewness, 0.08)
    assertEquals(0.0, gs.excessKurtosis, 0.15)

    // Exponential(rate = 0.5) -> mean 2, var 4
    val expo = DoubleArray(n) { rng.nextExponential(0.5) }
    val es = StochasticAndStatsEngine.summarize(expo)
    assertEquals(2.0, es.mean, 0.05)
    assertEquals(4.0, es.sampleVariance, 0.25)

    // Poisson: small (Knuth λ=4.5) and large (PTRS λ=120)
    val pSmall = DoubleArray(25_000) { rng.nextPoisson(4.5).toDouble() }
    val ps = StochasticAndStatsEngine.summarize(pSmall)
    assertEquals(4.5, ps.mean, 0.08)
    assertEquals(4.5, ps.sampleVariance, 0.25)

    val pLarge = DoubleArray(25_000) { rng.nextPoisson(120.0).toDouble() }
    val pl = StochasticAndStatsEngine.summarize(pLarge)
    assertEquals(120.0, pl.mean, 0.4)
    assertEquals(120.0, pl.sampleVariance, 5.0)

    // Binomial: small (inverse CDF n=20, p=0.35 -> mean=7, var=4.55), large (BTRS n=200, p=0.4 -> mean=80, var=48), symmetry p=0.7
    val bSmall = DoubleArray(25_000) { rng.nextBinomial(20, 0.35).toDouble() }
    val bs = StochasticAndStatsEngine.summarize(bSmall)
    assertEquals(7.0, bs.mean, 0.08)
    assertEquals(4.55, bs.sampleVariance, 0.25)

    val bLarge = DoubleArray(25_000) { rng.nextBinomial(200, 0.4).toDouble() }
    val bl = StochasticAndStatsEngine.summarize(bLarge)
    assertEquals(80.0, bl.mean, 0.3)
    assertEquals(48.0, bl.sampleVariance, 2.0)

    val bSym = DoubleArray(10_000) { rng.nextBinomial(50, 0.7).toDouble() }
    assertEquals(35.0, StochasticAndStatsEngine.summarize(bSym).mean, 0.2)

    // Chi-squared(dof = 6) -> mean=6, var=12
    val chi = DoubleArray(20_000) { rng.nextChiSquared(6.0) }
    val cs = StochasticAndStatsEngine.summarize(chi)
    assertEquals(6.0, cs.mean, 0.15)
    assertEquals(12.0, cs.sampleVariance, 0.8)

    // Invalid parameters rejected
    assertThrowsIae { rng.nextUniform(5.0, 2.0) }
    assertThrowsIae { rng.nextGaussian(0.0, -1.0) }
    assertThrowsIae { rng.nextExponential(0.0) }
    assertThrowsIae { rng.nextPoisson(-0.5) }
    assertThrowsIae { rng.nextBinomial(10, 1.2) }
    assertThrowsIae { rng.nextGamma(0.0, 1.0) }
  }

  @Test
  fun thermalDistributions_matchExactPhysicsAndEnforceDomainBounds() {
    val kb = PhysicalConstants.BOLTZMANN_CONSTANT_KB
    val mN2 = 28.0134 * PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
    val t = 300.0

    val vp = ThermalDistributions.mostProbableSpeedMPerS(mN2, t)
    val vMean = ThermalDistributions.meanSpeedMPerS(mN2, t)
    val vRms = ThermalDistributions.rmsSpeedMPerS(mN2, t)
    assertTrue(vp < vMean && vMean < vRms)
    assertEquals(sqrt(2.0 / 3.0), vp / vRms, 1e-12)
    assertEquals(sqrt(8.0 / (3.0 * PI)), vMean / vRms, 1e-12)
    // Nitrogen at 300 K: v_rms ≈ 516.8 m/s
    assertEquals(516.8, vRms, 1.0)
    // CDF at v -> infinity approaches 1, at v = 0 equals 0
    assertEquals(0.0, ThermalDistributions.maxwellBoltzmannSpeedCdf(0.0, mN2, t), 1e-15)
    assertEquals(1.0, ThermalDistributions.maxwellBoltzmannSpeedCdf(10.0 * vRms, mN2, t), 1e-12)

    // Bose-Einstein: at E - mu = k_B T ln(2), occupancy == 1.0
    val mu = 0.0
    val eBE = kb * t * kotlin.math.ln(2.0)
    assertEquals(1.0, ThermalDistributions.boseEinsteinOccupancy(eBE, mu, t), 1e-14)
    // Singularity & negative-occupancy region rejected
    assertThrowsIae { ThermalDistributions.boseEinsteinOccupancy(mu, mu, t) }
    assertThrowsIae { ThermalDistributions.boseEinsteinOccupancy(mu - 1e-22, mu, t) }

    // Fermi-Dirac: symmetry n(mu+dE) + n(mu-dE) == 1, n(mu) == 0.5, overflow-safe at extreme x, exact T=0 step
    val muF = 5.0 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val dE = 0.05 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    assertEquals(0.5, ThermalDistributions.fermiDiracOccupancy(muF, muF, t), 1e-15)
    assertEquals(
      1.0,
      ThermalDistributions.fermiDiracOccupancy(muF + dE, muF, t) +
        ThermalDistributions.fermiDiracOccupancy(muF - dE, muF, t),
      1e-14,
    )
    assertEquals(0.0, ThermalDistributions.fermiDiracOccupancy(muF + 1000.0 * kb * t, muF, t), 1e-15)
    assertEquals(1.0, ThermalDistributions.fermiDiracOccupancy(muF - 1000.0 * kb * t, muF, t), 1e-15)
    assertEquals(1.0, ThermalDistributions.fermiDiracOccupancy(muF - dE, muF, 0.0), 0.0)
    assertEquals(0.5, ThermalDistributions.fermiDiracOccupancy(muF, muF, 0.0), 0.0)
    assertEquals(0.0, ThermalDistributions.fermiDiracOccupancy(muF + dE, muF, 0.0), 0.0)
  }

  @Test
  fun weightedStats_effectiveSampleSize_andWeightedLeastSquares_recoverParameters() {
    val xs = doubleArrayOf(10.0, 10.0, 10.0, 10.0)
    val equalW = doubleArrayOf(2.0, 2.0, 2.0, 2.0)
    val eqSum = StochasticAndStatsEngine.summarizeWeighted(xs, equalW)
    assertEquals(4.0, eqSum.effectiveSampleSize, 1e-12)
    assertEquals(10.0, eqSum.weightedMean, 1e-12)
    assertEquals(0.0, eqSum.reliabilityVariance, 1e-12)

    // Skewed weights reduce n_eff drastically
    val skewed = StochasticAndStatsEngine.summarizeWeighted(
      doubleArrayOf(1.0, 2.0, 3.0, 100.0),
      doubleArrayOf(100.0, 1.0, 1.0, 1.0),
    )
    assertTrue(skewed.effectiveSampleSize < 1.1)
    assertTrue(skewed.weightedMean < 2.2)

    // Weighted linear fit recovers y = 2.0 + 3.5 * x even with one noisy outlier
    val x = doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0)
    val y = doubleArrayOf(2.0, 5.5, 9.0, 12.5, 25.0) // last point has huge sigma
    val sigma = doubleArrayOf(0.1, 0.1, 0.1, 0.1, 100.0)
    val lin = StochasticAndStatsEngine.weightedLinearFit(x, y, sigma)
    assertEquals(2.0, lin.intercept, 1e-2)
    assertEquals(3.5, lin.slope, 1e-2)

    // General QR-backed WLS recovers quadratic y = 1.0 - 2.0 x + 0.5 x^2 exactly
    val qx = doubleArrayOf(-2.0, -1.0, 0.0, 1.0, 2.0, 3.0)
    val qy = DoubleArray(qx.size) { i -> 1.0 - 2.0 * qx[i] + 0.5 * qx[i] * qx[i] }
    val qw = doubleArrayOf(1.0, 4.0, 9.0, 4.0, 1.0, 2.0)
    val design = (DenseMatrix.fromRows(Array(qx.size) { i -> doubleArrayOf(1.0, qx[i], qx[i] * qx[i]) })
      as LinearAlgebraResult.Ok).value
    val wls = StochasticAndStatsEngine.weightedLeastSquares(design, qy, qw)
    assertEquals(1.0, wls.coefficients[0], 1e-12)
    assertEquals(-2.0, wls.coefficients[1], 1e-12)
    assertEquals(0.5, wls.coefficients[2], 1e-12)
    assertEquals(0.0, wls.chiSquared, 1e-12)
    assertEquals(3, wls.degreesOfFreedom)

    // Error handling
    assertThrowsIae { StochasticAndStatsEngine.summarize(doubleArrayOf()) }
    assertThrowsIae { StochasticAndStatsEngine.summarizeWeighted(doubleArrayOf(1.0), doubleArrayOf(0.0)) }
    assertThrowsIae { StochasticAndStatsEngine.summarizeWeighted(doubleArrayOf(1.0), doubleArrayOf(-1.0)) }
  }

  @Test
  fun goodnessOfFitQuantilesAndMonteCarlo_matchAnalyticalTargets() {
    // Inverse normal quantile round-trip
    for (p in doubleArrayOf(0.001, 0.025, 0.5, 0.95, 0.975, 0.999)) {
      val z = StochasticAndStatsEngine.standardNormalQuantile(p)
      assertEquals(p, StochasticAndStatsEngine.normalCdf(z), 1e-12)
    }
    assertEquals(1.959_963_984_540_054, StochasticAndStatsEngine.standardNormalQuantile(0.975), 1e-10)

    // Chi-squared goodness of fit: exact match => chi2=0, p=1; low bin triggers warning
    val gofOk = StochasticAndStatsEngine.chiSquaredGoodnessOfFit(
      doubleArrayOf(20.0, 20.0, 20.0),
      doubleArrayOf(20.0, 20.0, 20.0),
    )
    assertEquals(0.0, gofOk.chiSquared, 1e-14)
    assertEquals(1.0, gofOk.pValue, 1e-14)
    val gofLow = StochasticAndStatsEngine.chiSquaredGoodnessOfFit(
      doubleArrayOf(2.0, 10.0, 10.0),
      doubleArrayOf(3.0, 9.0, 10.0),
    )
    assertTrue(gofLow.lowExpectedBinWarning)

    // KS test distinguishes N(0,1) from shifted N(3,1)
    val rng = SeededRng(777L)
    val normalSample = DoubleArray(500) { rng.nextGaussian(0.0, 1.0) }
    val ksGood = StochasticAndStatsEngine.kolmogorovSmirnovOneSample(normalSample) {
      StochasticAndStatsEngine.normalCdf(it)
    }
    val ksBad = StochasticAndStatsEngine.kolmogorovSmirnovOneSample(normalSample) {
      StochasticAndStatsEngine.normalCdf(it, mean = 3.0, stdDev = 1.0)
    }
    assertTrue("Good fit p=${ksGood.asymptoticPValue}", ksGood.asymptoticPValue > 0.05)
    assertTrue("Bad fit p=${ksBad.asymptoticPValue}", ksBad.asymptoticPValue < 1e-6)

    // Monte Carlo integral ∫_0^π sin(x) dx = 2.0 (with antithetic check)
    val mc = StochasticAndStatsEngine.estimateIntegral1D(SeededRng(1001L), 0.0, PI, 50_000) { kotlin.math.sin(it) }
    val mcAnti = StochasticAndStatsEngine.estimateIntegralAntithetic1D(SeededRng(1001L), 0.0, PI, 25_000) { kotlin.math.sin(it) }
    assertEquals(2.0, mc.estimate, 4.0 * mc.standardError)
    assertEquals(2.0, mcAnti.estimate, 4.0 * mcAnti.standardError)
    assertTrue("95% CI should contain exact value 2.0", 2.0 in mc.confidenceLower..mc.confidenceUpper)

    // Check 1/sqrt(N) SE scaling on E[exp(U)] = e - 1
    val eSmall = StochasticAndStatsEngine.estimateIntegral1D(SeededRng(55L), 0.0, 1.0, 2_000) { exp(it) }
    val eLarge = StochasticAndStatsEngine.estimateIntegral1D(SeededRng(55L), 0.0, 1.0, 32_000) { exp(it) }
    assertEquals(exp(1.0) - 1.0, eLarge.estimate, 4.0 * eLarge.standardError)
    // 16x samples => ~4x smaller standard error
    assertEquals(4.0, eSmall.standardError / eLarge.standardError, 0.8)
  }
}
