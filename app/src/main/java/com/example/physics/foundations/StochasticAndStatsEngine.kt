package com.example.physics.foundations

import com.example.physics.math.CholeskyDecomposition
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import com.example.physics.math.QrDecomposition
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Deterministic, self-contained SplitMix64 pseudorandom number generator with zero global mutable
 * state.
 *
 * Reproducibility contract:
 * - Identical [seed] values always produce identical bit-for-bit sequences across JVM runs.
 * - Separate [SeededRng] instances are completely independent.
 * - Period: `2^64`. Not cryptographically secure.
 * - Uses Box–Muller transform for Gaussian draws with an instance-local spare variate.
 */
class SeededRng(seed: Long) {
  private var state: Long = seed
  private var hasSpareGaussian: Boolean = false
  private var spareGaussian: Double = 0.0

  /** Returns the next 64-bit pseudorandom word using SplitMix64 (Stafford-13 mixing). */
  fun nextLong(): Long {
    state += -0x61c8864680b583ebL // 0x9e3779b97f4a7c15
    var z = state
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L // 0xbf58476d1ce4e5b9
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L // 0x94d049bb133111eb
    return z xor (z ushr 31)
  }

  /** Uniform 53-bit IEEE-754 double in `[0.0, 1.0)`. */
  fun nextDouble01(): Double = (nextLong() ushr 11) * (1.0 / (1L shl 53).toDouble())

  /** Uniform double strictly inside `(0.0, 1.0)` (safe for `ln(u)`). */
  fun nextDoubleOpen01(): Double {
    val u = ((nextLong() ushr 11) + 0.5) * (1.0 / (1L shl 53).toDouble())
    return u.coerceIn(1e-16, 1.0 - 1e-16)
  }

  /** Uniform integer in `[0, bound)`. */
  fun nextInt(bound: Int): Int {
    require(bound > 0) { "bound must be > 0, got $bound" }
    val b = bound.toLong()
    val threshold = (-(b)) % b // unsigned rejection threshold via Long masking
    while (true) {
      val r = nextLong() ushr 1 // non-negative 63-bit value
      val m = r % b
      if (r - m + (b - 1L) >= 0L && (threshold == 0L || r >= 0L)) {
        return m.toInt()
      }
    }
  }

  /** Uniform continuous draw in `[min, max)`. */
  fun nextUniform(min: Double = 0.0, max: Double = 1.0): Double {
    require(min.isFinite() && max.isFinite() && min < max) {
      "nextUniform requires finite min < max, got [$min, $max]"
    }
    return min + (max - min) * nextDouble01()
  }

  /** Bernoulli trial returning `true` with probability `p ∈ [0, 1]`. */
  fun nextBoolean(probability: Double = 0.5): Boolean {
    require(probability.isFinite() && probability in 0.0..1.0) {
      "probability must be in [0, 1], got $probability"
    }
    return nextDouble01() < probability
  }

  /**
   * Standard or shifted/scaled Gaussian draw `N(mean, stdDev²)` via Box–Muller transform.
   * Accepts `stdDev == 0.0` (returns exact `mean`).
   */
  fun nextGaussian(mean: Double = 0.0, stdDev: Double = 1.0): Double {
    require(mean.isFinite()) { "mean must be finite, got $mean" }
    require(stdDev.isFinite() && stdDev >= 0.0) { "stdDev must be finite and >= 0, got $stdDev" }
    if (stdDev == 0.0) return mean
    val z = if (hasSpareGaussian) {
      hasSpareGaussian = false
      spareGaussian
    } else {
      val u1 = nextDoubleOpen01()
      val u2 = nextDouble01()
      val r = sqrt(-2.0 * ln(u1))
      val theta = 2.0 * PI * u2
      spareGaussian = r * sin(theta)
      hasSpareGaussian = true
      r * cos(theta)
    }
    return mean + stdDev * z
  }

  /** Exponential draw `Exp(rate)` with mean `1 / rate` (`rate > 0`). */
  fun nextExponential(rate: Double): Double {
    require(rate.isFinite() && rate > 0.0) { "rate must be finite and > 0, got $rate" }
    return -ln(nextDoubleOpen01()) / rate
  }

  /** Cauchy draw `Cauchy(location, scale)` (`scale > 0`). */
  fun nextCauchy(location: Double = 0.0, scale: Double = 1.0): Double {
    require(location.isFinite() && scale.isFinite() && scale > 0.0) {
      "Cauchy requires finite location and scale > 0"
    }
    return location + scale * tan(PI * (nextDoubleOpen01() - 0.5))
  }

  /**
   * Gamma draw `Gamma(shape, scale)` with mean `shape * scale` and variance `shape * scale²`
   * using Marsaglia & Tsang (2000) rejection with exact power boost for `shape < 1`.
   */
  fun nextGamma(shape: Double, scale: Double = 1.0): Double {
    require(shape.isFinite() && shape > 0.0) { "shape must be finite and > 0, got $shape" }
    require(scale.isFinite() && scale > 0.0) { "scale must be finite and > 0, got $scale" }
    if (shape < 1.0) {
      val g = nextGamma(shape + 1.0, scale)
      return g * nextDoubleOpen01().pow(1.0 / shape)
    }
    val d = shape - 1.0 / 3.0
    val c = 1.0 / sqrt(9.0 * d)
    while (true) {
      val x = nextGaussian()
      var v = 1.0 + c * x
      if (v <= 0.0) continue
      v = v * v * v
      val u = nextDoubleOpen01()
      val x2 = x * x
      if (u < 1.0 - 0.0331 * x2 * x2) return d * v * scale
      if (ln(u) < 0.5 * x2 + d * (1.0 - v + ln(v))) return d * v * scale
    }
  }

  /** Chi-squared draw `χ²(dof)` (`dof > 0`). */
  fun nextChiSquared(degreesOfFreedom: Double): Double {
    require(degreesOfFreedom.isFinite() && degreesOfFreedom > 0.0) {
      "degreesOfFreedom must be finite and > 0, got $degreesOfFreedom"
    }
    return nextGamma(0.5 * degreesOfFreedom, 2.0)
  }

  /**
   * Poisson draw `Poisson(λ)` (`λ >= 0`):
   * - `λ < 30`: exact Knuth multiplicative algorithm.
   * - `λ >= 30`: Hörmann (1993) PTRS transformed rejection algorithm (`O(1)` expected time).
   *
   * Returns `Int`; throws if `λ` exceeds `1e9` (use Gaussian approximation beyond that scale).
   */
  fun nextPoisson(lambda: Double): Int {
    require(lambda.isFinite() && lambda >= 0.0 && lambda <= 1e9) {
      "Poisson lambda must be in [0, 1e9], got $lambda"
    }
    if (lambda == 0.0) return 0
    if (lambda < 30.0) {
      val l = exp(-lambda)
      var k = 0
      var p = 1.0
      do {
        k++
        p *= nextDoubleOpen01()
      } while (p > l)
      return k - 1
    }
    // Hörmann (1993) PTRS
    val s = sqrt(lambda)
    val b = 0.931 + 2.53 * s
    val a = -0.059 + 0.02483 * b
    val invAlpha = 1.1239 + 1.1328 / (b - 3.4)
    val vr = 0.9277 - 3.6224 / (b - 2.0)
    val lnLambda = ln(lambda)
    while (true) {
      val u = nextDouble01() - 0.5
      val v = nextDoubleOpen01()
      val us = 0.5 - abs(u)
      val kDouble = floor((2.0 * a / us + b) * u + lambda + 0.43)
      if (kDouble < 0.0 || kDouble > Int.MAX_VALUE.toDouble()) continue
      val k = kDouble.toInt()
      if (us >= 0.07 && v <= vr) return k
      if (us < 0.013 && v > us) continue
      val lhs = ln(v * invAlpha / (a / (us * us) + b))
      val rhs = -lambda + k * lnLambda - SpecialFunctions.logFactorial(k)
      if (lhs <= rhs) return k
    }
  }

  /**
   * Exact binomial draw `Binomial(n, p)` (`n >= 0`, `p ∈ [0, 1]`):
   * - Symmetry reduction to `p <= 0.5`.
   * - `n p <= 30`: exact inverse-CDF recurrence (zero approximation, fast for `np <= 30`).
   * - `n p > 30`: Hörmann (1993) BTRS transformed rejection algorithm (`O(1)` expected time).
   */
  fun nextBinomial(n: Int, p: Double): Int {
    require(n >= 0) { "Binomial n must be >= 0, got $n" }
    require(p.isFinite() && p in 0.0..1.0) { "Binomial p must be in [0, 1], got $p" }
    if (n == 0 || p == 0.0) return 0
    if (p == 1.0) return n
    if (p > 0.5) return n - nextBinomial(n, 1.0 - p)

    val mu = n.toDouble() * p
    if (mu <= 30.0) {
      val q = 1.0 - p
      val odds = p / q
      var prob = exp(n.toDouble() * ln(q))
      var cdf = prob
      val u = nextDouble01()
      var k = 0
      while (k < n && u > cdf) {
        prob *= ((n - k).toDouble() / (k + 1).toDouble()) * odds
        cdf += prob
        k++
      }
      return k
    }
    // Hörmann (1993) BTRS
    val q = 1.0 - p
    val npq = mu * q
    val spq = sqrt(npq)
    val b = 1.15 + 2.53 * spq
    val a = -0.0873 + 0.0248 * b + 0.01 * p
    val c = mu + 0.5
    val vr = 0.92 - 4.2 / b
    val alpha = (2.83 + 5.1 / b) * spq
    val lnP = ln(p)
    val lnQ = ln(q)
    val logFactN = SpecialFunctions.logFactorial(n)
    val mode = floor((n + 1).toDouble() * p).toInt()
    val logPm = logFactN - SpecialFunctions.logFactorial(mode) -
      SpecialFunctions.logFactorial(n - mode) + mode * lnP + (n - mode) * lnQ
    while (true) {
      val u = nextDouble01() - 0.5
      val v = nextDoubleOpen01()
      val us = 0.5 - abs(u)
      val kDouble = floor((2.0 * a / us + b) * u + c)
      if (kDouble < 0.0 || kDouble > n.toDouble()) continue
      val k = kDouble.toInt()
      if (us >= 0.07 && v <= vr) return k
      val lhs = ln(v * alpha / (a / (us * us) + b))
      val rhs = logFactN - SpecialFunctions.logFactorial(k) - SpecialFunctions.logFactorial(n - k) +
        k * lnP + (n - k) * lnQ - logPm
      if (lhs <= rhs) return k
    }
  }

  /** Returns a shuffled copy of `0 until size` via Fisher–Yates shuffle. */
  fun shuffledIndices(size: Int): IntArray {
    require(size >= 0) { "size must be >= 0, got $size" }
    val arr = IntArray(size) { it }
    for (i in size - 1 downTo 1) {
      val j = nextInt(i + 1)
      val tmp = arr[i]
      arr[i] = arr[j]
      arr[j] = tmp
    }
    return arr
  }

  /** Draws [k] distinct indices from `0 until n` without replacement (partial Fisher–Yates). */
  fun sampleWithoutReplacement(n: Int, k: Int): IntArray {
    require(n >= 0 && k in 0..n) { "sampleWithoutReplacement requires 0 <= k <= n, got n=$n, k=$k" }
    val pool = IntArray(n) { it }
    val out = IntArray(k)
    for (i in 0 until k) {
      val j = i + nextInt(n - i)
      val tmp = pool[i]
      pool[i] = pool[j]
      pool[j] = tmp
      out[i] = pool[i]
    }
    return out
  }

  /** Draws [sampleCount] bootstrap indices with replacement from `0 until n`. */
  fun bootstrapIndices(n: Int, sampleCount: Int = n): IntArray {
    require(n > 0) { "n must be > 0, got $n" }
    require(sampleCount >= 0) { "sampleCount must be >= 0, got $sampleCount" }
    return IntArray(sampleCount) { nextInt(n) }
  }

  companion object {
    /** Derives an independent deterministic generator from `(masterSeed, streamId)` via mixing. */
    fun derive(masterSeed: Long, streamId: Long): SeededRng {
      val mixer = SeededRng(masterSeed xor (streamId * -0x61c8864680b583ebL))
      return SeededRng(mixer.nextLong())
    }
  }
}

/** Empirical summary statistics for an unweighted sample. */
data class SampleSummary(
  val count: Int,
  val sum: Double,
  val mean: Double,
  val populationVariance: Double,
  val sampleVariance: Double,
  val populationStdDev: Double,
  val sampleStdDev: Double,
  val standardErrorOfMean: Double,
  val min: Double,
  val q1: Double,
  val median: Double,
  val q3: Double,
  val max: Double,
  val skewness: Double,
  val excessKurtosis: Double,
) {
  val iqr: Double get() = q3 - q1
}

/**
 * Summary statistics for a weighted sample with non-negative weights `w_i`.
 *
 * Conventions:
 * - [effectiveSampleSize] is Kish's `n_eff = (Σw)² / Σw²`.
 * - [reliabilityVariance] uses Bessel-type correction `V₁ / (V₁² - V₂) * Σ w_i (x_i - μ)²`
 *   (unbiased when weights represent relative inverse variance / reliability weights).
 * - [frequencyVariance] uses `1 / (V₁ - 1) * Σ w_i (x_i - μ)²` (valid when `V₁ > 1`).
 */
data class WeightedSampleSummary(
  val count: Int,
  val sumWeights: Double,
  val sumWeightsSquared: Double,
  val effectiveSampleSize: Double,
  val weightedMean: Double,
  val reliabilityVariance: Double,
  val reliabilityStdDev: Double,
  val standardErrorOfMean: Double,
)

/** Weighted linear regression `y = intercept + slope * x` with parameter uncertainties and χ². */
data class WeightedLinearFitResult(
  val intercept: Double,
  val slope: Double,
  val interceptStdErr: Double,
  val slopeStdErr: Double,
  val covariance: Double,
  val chiSquared: Double,
  val degreesOfFreedom: Int,
  val reducedChiSquared: Double,
  val pValue: Double,
  val rSquared: Double,
)

/** General weighted linear least-squares fit `y ≈ X β` solved via QR factorization. */
data class WeightedLeastSquaresResult(
  val coefficients: DoubleArray,
  val standardErrors: DoubleArray,
  val covarianceMatrix: DenseMatrix,
  val residuals: DoubleArray,
  val chiSquared: Double,
  val degreesOfFreedom: Int,
  val reducedChiSquared: Double,
  val pValue: Double,
)

/** Result of a Pearson chi-squared goodness-of-fit test. */
data class ChiSquaredTestResult(
  val chiSquared: Double,
  val degreesOfFreedom: Int,
  val reducedChiSquared: Double,
  val pValue: Double,
  val lowExpectedBinWarning: Boolean,
)

/** Result of a one-sample Kolmogorov–Smirnov goodness-of-fit test. */
data class KsTestResult(
  val statisticD: Double,
  val sampleCount: Int,
  val asymptoticPValue: Double,
)

/** Monte Carlo estimate with standard error and normal-approximation confidence interval. */
data class MonteCarloEstimate(
  val estimate: Double,
  val sampleVariance: Double,
  val standardError: Double,
  val sampleCount: Int,
  val confidenceLevel: Double,
  val zCritical: Double,
  val confidenceLower: Double,
  val confidenceUpper: Double,
) {
  val relativeStandardError: Double
    get() = if (estimate == 0.0) Double.NaN else standardError / abs(estimate)
}

/**
 * Pure-Kotlin stochastic, statistical, goodness-of-fit, weighted regression, and statistical
 * mechanics distribution engine.
 *
 * Reuses [PhysicalConstants], [SpecialFunctions], [DenseMatrix], [QrDecomposition],
 * [CholeskyDecomposition], and [LuDecomposition]. For derivative-based analytical error
 * propagation, callers should reuse `com.example.physics.math.ErrorPropagation`.
 */
object StochasticAndStatsEngine {

  // ---------------------------------------------------------------------------
  // 1. Empirical & weighted statistics (Welford single-pass + quantile summary)
  // ---------------------------------------------------------------------------

  /** Computes numerically stable summary statistics for a non-empty finite sample. */
  fun summarize(samples: DoubleArray): SampleSummary {
    require(samples.isNotEmpty()) { "samples must not be empty" }
    var n = 0L
    var mean = 0.0
    var m2 = 0.0
    var m3 = 0.0
    var m4 = 0.0
    var sum = 0.0
    var minVal = Double.POSITIVE_INFINITY
    var maxVal = Double.NEGATIVE_INFINITY

    for (x in samples) {
      require(x.isFinite()) { "Non-finite sample value: $x" }
      val n1 = n
      n++
      sum += x
      if (x < minVal) minVal = x
      if (x > maxVal) maxVal = x
      val delta = x - mean
      val deltaN = delta / n.toDouble()
      val deltaN2 = deltaN * deltaN
      val term1 = delta * deltaN * n1.toDouble()
      mean += deltaN
      m4 += term1 * deltaN2 * (n * n - 3 * n + 3).toDouble() + 6.0 * deltaN2 * m2 - 4.0 * deltaN * m3
      m3 += term1 * deltaN * (n - 2).toDouble() - 3.0 * deltaN * m2
      m2 += term1
    }

    val popVar = (m2 / n.toDouble()).coerceAtLeast(0.0)
    val sampleVar = if (n > 1L) (m2 / (n - 1L).toDouble()).coerceAtLeast(0.0) else Double.NaN
    val popStd = sqrt(popVar)
    val sampleStd = if (n > 1L) sqrt(sampleVar) else Double.NaN
    val sem = if (n > 1L) sampleStd / sqrt(n.toDouble()) else Double.NaN

    val skewness = if (popVar > 0.0 && n > 0L) {
      sqrt(n.toDouble()) * m3 / m2.pow(1.5)
    } else {
      0.0
    }
    val excessKurtosis = if (popVar > 0.0 && n > 0L) {
      (n.toDouble() * m4) / (m2 * m2) - 3.0
    } else {
      0.0
    }

    val sorted = samples.copyOf()
    sorted.sort()
    return SampleSummary(
      count = samples.size,
      sum = sum,
      mean = mean,
      populationVariance = popVar,
      sampleVariance = sampleVar,
      populationStdDev = popStd,
      sampleStdDev = sampleStd,
      standardErrorOfMean = sem,
      min = minVal,
      q1 = quantileSorted(sorted, 0.25),
      median = quantileSorted(sorted, 0.50),
      q3 = quantileSorted(sorted, 0.75),
      max = maxVal,
      skewness = skewness,
      excessKurtosis = excessKurtosis,
    )
  }

  /** Linearly interpolated quantile (`p ∈ [0, 1]`) on an already sorted non-empty array. */
  private fun quantileSorted(sorted: DoubleArray, p: Double): Double {
    if (sorted.size == 1) return sorted[0]
    val pos = p * (sorted.size - 1).toDouble()
    val lo = pos.toInt()
    val hi = min(lo + 1, sorted.size - 1)
    val frac = pos - lo.toDouble()
    return sorted[lo] + frac * (sorted[hi] - sorted[lo])
  }

  /** Computes weighted summary statistics and Kish effective sample size `n_eff`. */
  fun summarizeWeighted(samples: DoubleArray, weights: DoubleArray): WeightedSampleSummary {
    require(samples.isNotEmpty()) { "samples must not be empty" }
    require(samples.size == weights.size) {
      "samples (${samples.size}) and weights (${weights.size}) lengths must match"
    }
    var v1 = 0.0
    var v2 = 0.0
    var wSum = 0.0
    for (i in samples.indices) {
      val x = samples[i]
      val w = weights[i]
      require(x.isFinite()) { "Non-finite sample at index $i: $x" }
      require(w.isFinite() && w >= 0.0) { "Invalid weight at index $i: $w (must be finite and >= 0)" }
      v1 += w
      v2 += w * w
      wSum += w * x
    }
    require(v1 > 0.0 && v1.isFinite() && v2.isFinite()) {
      "Total weight must be finite and strictly positive, got $v1"
    }
    val wMean = wSum / v1
    val nEff = (v1 * v1) / v2
    var qSum = 0.0
    for (i in samples.indices) {
      val d = samples[i] - wMean
      qSum += weights[i] * d * d
    }
    val denom = v1 - (v2 / v1)
    val relVar = if (denom > 0.0) (qSum / denom).coerceAtLeast(0.0) else Double.NaN
    val relStd = if (relVar.isFinite()) sqrt(relVar) else Double.NaN
    val sem = if (relStd.isFinite() && nEff > 0.0) relStd / sqrt(nEff) else Double.NaN
    return WeightedSampleSummary(
      count = samples.size,
      sumWeights = v1,
      sumWeightsSquared = v2,
      effectiveSampleSize = nEff,
      weightedMean = wMean,
      reliabilityVariance = relVar,
      reliabilityStdDev = relStd,
      standardErrorOfMean = sem,
    )
  }

  /**
   * Exact weighted linear fit `y = intercept + slope * x` with per-point 1σ uncertainties [sigmaY].
   */
  fun weightedLinearFit(
    x: DoubleArray,
    y: DoubleArray,
    sigmaY: DoubleArray,
  ): WeightedLinearFitResult {
    val n = x.size
    require(n >= 2) { "weightedLinearFit requires at least 2 points, got $n" }
    require(y.size == n && sigmaY.size == n) { "x, y, sigmaY must have identical length" }
    var s = 0.0
    var sx = 0.0
    var sy = 0.0
    for (i in 0 until n) {
      require(x[i].isFinite() && y[i].isFinite()) { "Non-finite data point at index $i" }
      require(sigmaY[i].isFinite() && sigmaY[i] > 0.0) { "sigmaY[$i] must be finite and > 0" }
      val w = 1.0 / (sigmaY[i] * sigmaY[i])
      s += w
      sx += w * x[i]
      sy += w * y[i]
    }
    val xBar = sx / s
    var stt = 0.0
    var slopeNum = 0.0
    for (i in 0 until n) {
      val w = 1.0 / (sigmaY[i] * sigmaY[i])
      val t = x[i] - xBar
      stt += w * t * t
      slopeNum += w * t * y[i]
    }
    require(stt > 0.0) { "Degenerate x values: weighted variance of x is zero" }
    val slope = slopeNum / stt
    val intercept = (sy - sx * slope) / s
    val slopeVar = 1.0 / stt
    val interceptVar = (1.0 / s) + (xBar * xBar) * slopeVar
    val cov = -xBar * slopeVar

    var chi2 = 0.0
    var ssTot = 0.0
    val yBar = sy / s
    for (i in 0 until n) {
      val w = 1.0 / (sigmaY[i] * sigmaY[i])
      val r = y[i] - (intercept + slope * x[i])
      chi2 += w * r * r
      val dy = y[i] - yBar
      ssTot += w * dy * dy
    }
    val dof = n - 2
    val redChi2 = if (dof > 0) chi2 / dof.toDouble() else Double.NaN
    val pVal = if (dof > 0) regularizedGammaQ(0.5 * dof.toDouble(), 0.5 * chi2) else Double.NaN
    val r2 = if (ssTot > 0.0) (1.0 - chi2 / ssTot).coerceIn(0.0, 1.0) else 1.0
    return WeightedLinearFitResult(
      intercept = intercept,
      slope = slope,
      interceptStdErr = sqrt(interceptVar),
      slopeStdErr = sqrt(slopeVar),
      covariance = cov,
      chiSquared = chi2,
      degreesOfFreedom = dof,
      reducedChiSquared = redChi2,
      pValue = pVal,
      rSquared = r2,
    )
  }

  /**
   * General weighted linear least squares `min (y - X β)ᵀ diag(w) (y - X β)`.
   *
   * Solves the whitened system `√W X β ≈ √W y` via existing [QrDecomposition] for numerical
   * stability and computes parameter covariance `(Xᵀ W X)⁻¹` via [CholeskyDecomposition]
   * (with [LuDecomposition] fallback).
   */
  fun weightedLeastSquares(
    designMatrix: DenseMatrix,
    y: DoubleArray,
    weights: DoubleArray,
  ): WeightedLeastSquaresResult {
    val m = designMatrix.rows
    val p = designMatrix.cols
    require(m >= p) { "Overdetermined system required: rows ($m) >= cols ($p)" }
    require(y.size == m && weights.size == m) { "y and weights length must match matrix rows ($m)" }

    val whitenedRows = Array(m) { r ->
      val w = weights[r]
      require(w.isFinite() && w >= 0.0) { "Weight[$r] must be finite and >= 0, got $w" }
      require(y[r].isFinite()) { "y[$r] must be finite" }
      val sw = sqrt(w)
      DoubleArray(p) { c -> sw * designMatrix[r, c] }
    }
    val whitenedY = DoubleArray(m) { r -> sqrt(weights[r]) * y[r] }
    val aw = (DenseMatrix.fromRows(whitenedRows) as LinearAlgebraResult.Ok).value
    val qr = when (val res = QrDecomposition.factorize(aw)) {
      is LinearAlgebraResult.Ok -> res.value
      is LinearAlgebraResult.Err -> throw IllegalArgumentException("QR factorization failed: ${res.failure}")
    }
    val beta = when (val res = qr.solveLeastSquares(whitenedY)) {
      is LinearAlgebraResult.Ok -> res.value
      is LinearAlgebraResult.Err -> throw IllegalArgumentException("WLS solve failed: ${res.failure}")
    }

    val ata = (aw.transpose().multiply(aw) as LinearAlgebraResult.Ok).value
    val cov = invertSymmetricPositiveDefinite(ata)

    val pred = (designMatrix.multiplyVector(beta) as LinearAlgebraResult.Ok).value
    val residuals = DoubleArray(m) { r -> y[r] - pred[r] }
    var chi2 = 0.0
    for (r in 0 until m) chi2 += weights[r] * residuals[r] * residuals[r]
    val dof = m - p
    val redChi2 = if (dof > 0) chi2 / dof.toDouble() else Double.NaN
    val pVal = if (dof > 0) regularizedGammaQ(0.5 * dof.toDouble(), 0.5 * chi2) else Double.NaN
    val stdErrs = DoubleArray(p) { j -> sqrt(cov[j, j].coerceAtLeast(0.0)) }
    return WeightedLeastSquaresResult(
      coefficients = beta,
      standardErrors = stdErrs,
      covarianceMatrix = cov,
      residuals = residuals,
      chiSquared = chi2,
      degreesOfFreedom = dof,
      reducedChiSquared = redChi2,
      pValue = pVal,
    )
  }

  private fun invertSymmetricPositiveDefinite(a: DenseMatrix): DenseMatrix {
    val n = a.rows
    val eye = (DenseMatrix.identity(n) as LinearAlgebraResult.Ok).value
    val chol = CholeskyDecomposition.factorize(a)
    if (chol is LinearAlgebraResult.Ok) {
      val inv = chol.value.solveMultiple(eye)
      if (inv is LinearAlgebraResult.Ok) return inv.value
    }
    val lu = when (val r = LuDecomposition.factorize(a)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> throw IllegalArgumentException("Covariance matrix singular: ${r.failure}")
    }
    return when (val r = lu.inverse()) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> throw IllegalArgumentException("Covariance inversion failed: ${r.failure}")
    }
  }

  // ---------------------------------------------------------------------------
  // 2. Analytic PDF/CDF, quantiles & incomplete gamma (reusing SpecialFunctions)
  // ---------------------------------------------------------------------------

  fun normalPdf(x: Double, mean: Double = 0.0, stdDev: Double = 1.0): Double {
    require(x.isFinite() && mean.isFinite() && stdDev.isFinite() && stdDev > 0.0) {
      "normalPdf requires finite x, mean and stdDev > 0"
    }
    val z = (x - mean) / stdDev
    return exp(-0.5 * z * z) / (stdDev * sqrt(2.0 * PI))
  }

  fun normalCdf(x: Double, mean: Double = 0.0, stdDev: Double = 1.0): Double {
    require(!x.isNaN() && mean.isFinite() && stdDev.isFinite() && stdDev > 0.0) {
      "normalCdf requires non-NaN x, finite mean and stdDev > 0"
    }
    return 0.5 * SpecialFunctions.erfc(-(x - mean) / (stdDev * sqrt(2.0)))
  }

  /** Inverse standard normal CDF `Φ⁻¹(p)` for `p ∈ (0, 1)` (Acklam rational + Halley refinement). */
  fun standardNormalQuantile(p: Double): Double {
    require(p.isFinite() && p > 0.0 && p < 1.0) { "p must be strictly in (0, 1), got $p" }
    val a = doubleArrayOf(
      -3.969_683_028_665_376e+01,
      2.209_460_984_245_205e+02,
      -2.759_285_104_469_687e+02,
      1.383_577_518_672_690e+02,
      -3.066_479_806_614_716e+01,
      2.506_628_277_459_239e+00,
    )
    val b = doubleArrayOf(
      -5.447_609_879_822_406e+01,
      1.615_858_368_580_409e+02,
      -1.556_989_798_598_866e+02,
      6.680_131_188_771_972e+01,
      -1.328_068_155_288_572e+01,
    )
    val c = doubleArrayOf(
      -7.784_894_002_430_293e-03,
      -3.223_964_580_411_365e-01,
      -2.400_758_277_161_838e+00,
      -2.549_732_539_343_734e+00,
      4.374_664_141_464_968e+00,
      2.938_163_982_698_783e+00,
    )
    val d = doubleArrayOf(
      7.784_695_709_041_462e-03,
      3.224_671_290_700_398e-01,
      2.445_134_137_142_996e+00,
      3.754_408_661_907_416e+00,
    )
    val pLow = 0.02425
    val pHigh = 1.0 - pLow
    var x = when {
      p < pLow -> {
        val q = sqrt(-2.0 * ln(p))
        (((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
          ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
      }
      p <= pHigh -> {
        val q = p - 0.5
        val r = q * q
        (((((a[0] * r + a[1]) * r + a[2]) * r + a[3]) * r + a[4]) * r + a[5]) * q /
          (((((b[0] * r + b[1]) * r + b[2]) * r + b[3]) * r + b[4]) * r + 1.0)
      }
      else -> {
        val q = sqrt(-2.0 * ln(1.0 - p))
        -(((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
          ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
      }
    }
    // Two Halley refinement steps for ~1e-15 accuracy
    for (iter in 0 until 2) {
      val err = normalCdf(x) - p
      val pdf = normalPdf(x)
      if (pdf == 0.0) break
      val u = err / pdf
      x -= u / (1.0 + 0.5 * x * u)
    }
    return x
  }

  /** Regularized lower incomplete gamma `P(a, x) = γ(a, x) / Γ(a)` (`a > 0`, `x >= 0`). */
  fun regularizedGammaP(a: Double, x: Double): Double {
    require(a.isFinite() && a > 0.0) { "a must be finite and > 0, got $a" }
    require(x.isFinite() && x >= 0.0) { "x must be finite and >= 0, got $x" }
    if (x == 0.0) return 0.0
    return if (x < a + 1.0) gammaPSeries(a, x) else 1.0 - gammaQContinuedFraction(a, x)
  }

  /** Regularized upper incomplete gamma `Q(a, x) = 1 - P(a, x)` (`a > 0`, `x >= 0`). */
  fun regularizedGammaQ(a: Double, x: Double): Double {
    require(a.isFinite() && a > 0.0) { "a must be finite and > 0, got $a" }
    require(x.isFinite() && x >= 0.0) { "x must be finite and >= 0, got $x" }
    if (x == 0.0) return 1.0
    return if (x < a + 1.0) 1.0 - gammaPSeries(a, x) else gammaQContinuedFraction(a, x)
  }

  private fun gammaPSeries(a: Double, x: Double): Double {
    val gln = SpecialFunctions.logGamma(a)
    var ap = a
    var term = 1.0 / a
    var sum = term
    for (n in 1..400) {
      ap += 1.0
      term *= x / ap
      sum += term
      if (abs(term) <= abs(sum) * 1e-15) break
    }
    return (sum * exp(-x + a * ln(x) - gln)).coerceIn(0.0, 1.0)
  }

  private fun gammaQContinuedFraction(a: Double, x: Double): Double {
    val gln = SpecialFunctions.logGamma(a)
    val fpMin = 1e-300
    var b = x + 1.0 - a
    var c = 1.0 / fpMin
    var d = 1.0 / b
    var h = d
    for (i in 1..400) {
      val an = -i.toDouble() * (i.toDouble() - a)
      b += 2.0
      d = an * d + b
      if (abs(d) < fpMin) d = fpMin
      c = b + an / c
      if (abs(c) < fpMin) c = fpMin
      d = 1.0 / d
      val del = d * c
      h *= del
      if (abs(del - 1.0) <= 1e-15) break
    }
    return (exp(-x + a * ln(x) - gln) * h).coerceIn(0.0, 1.0)
  }

  // ---------------------------------------------------------------------------
  // 3. Goodness-of-fit diagnostics
  // ---------------------------------------------------------------------------

  /** Pearson χ² goodness-of-fit test comparing observed vs. expected positive bin counts. */
  fun chiSquaredGoodnessOfFit(
    observed: DoubleArray,
    expected: DoubleArray,
    estimatedParameters: Int = 0,
  ): ChiSquaredTestResult {
    require(observed.isNotEmpty() && observed.size == expected.size) {
      "observed and expected must be non-empty and equal length"
    }
    require(estimatedParameters >= 0) { "estimatedParameters must be >= 0" }
    var chi2 = 0.0
    var lowWarn = false
    for (i in observed.indices) {
      require(observed[i].isFinite() && observed[i] >= 0.0) { "observed[$i] must be >= 0" }
      require(expected[i].isFinite() && expected[i] > 0.0) { "expected[$i] must be > 0" }
      if (expected[i] < 5.0) lowWarn = true
      val d = observed[i] - expected[i]
      chi2 += (d * d) / expected[i]
    }
    val dof = observed.size - 1 - estimatedParameters
    require(dof >= 1) { "Degrees of freedom must be >= 1, got $dof" }
    return ChiSquaredTestResult(
      chiSquared = chi2,
      degreesOfFreedom = dof,
      reducedChiSquared = chi2 / dof.toDouble(),
      pValue = regularizedGammaQ(0.5 * dof.toDouble(), 0.5 * chi2),
      lowExpectedBinWarning = lowWarn,
    )
  }

  /** One-sample Kolmogorov–Smirnov test against a continuous reference [cdf]. */
  fun kolmogorovSmirnovOneSample(
    samples: DoubleArray,
    cdf: (Double) -> Double,
  ): KsTestResult {
    require(samples.isNotEmpty()) { "samples must not be empty" }
    val sorted = samples.copyOf()
    sorted.sort()
    val n = sorted.size
    var dMax = 0.0
    for (i in 0 until n) {
      val x = sorted[i]
      require(x.isFinite()) { "Non-finite sample at index $i" }
      val f = cdf(x).coerceIn(0.0, 1.0)
      val dPlus = (i + 1).toDouble() / n.toDouble() - f
      val dMinus = f - i.toDouble() / n.toDouble()
      dMax = max(dMax, max(dPlus, dMinus))
    }
    val sqrtN = sqrt(n.toDouble())
    val lambda = (sqrtN + 0.12 + 0.11 / sqrtN) * dMax
    val pVal = if (lambda < 1e-12) 1.0 else {
      var sum = 0.0
      for (k in 1..100) {
        val term = exp(-2.0 * k * k * lambda * lambda)
        sum += if (k % 2 == 1) term else -term
        if (term < 1e-15) break
      }
      (2.0 * sum).coerceIn(0.0, 1.0)
    }
    return KsTestResult(statisticD = dMax, sampleCount = n, asymptoticPValue = pVal)
  }

  // ---------------------------------------------------------------------------
  // 4. Monte Carlo estimation
  // ---------------------------------------------------------------------------

  /** Estimates `E[f(rng)]` using Welford single-pass variance and normal confidence bounds. */
  fun estimateMean(
    rng: SeededRng,
    sampleCount: Int,
    confidenceLevel: Double = 0.95,
    evaluator: (SeededRng) -> Double,
  ): MonteCarloEstimate {
    require(sampleCount >= 2) { "sampleCount must be >= 2 for variance estimation, got $sampleCount" }
    require(confidenceLevel.isFinite() && confidenceLevel > 0.0 && confidenceLevel < 1.0) {
      "confidenceLevel must be strictly in (0, 1), got $confidenceLevel"
    }
    var mean = 0.0
    var m2 = 0.0
    for (i in 1..sampleCount) {
      val x = evaluator(rng)
      require(x.isFinite()) { "Monte Carlo evaluator returned non-finite value at sample $i: $x" }
      val delta = x - mean
      mean += delta / i.toDouble()
      val delta2 = x - mean
      m2 += delta * delta2
    }
    val variance = (m2 / (sampleCount - 1).toDouble()).coerceAtLeast(0.0)
    val se = sqrt(variance / sampleCount.toDouble())
    val z = standardNormalQuantile(0.5 * (1.0 + confidenceLevel))
    val halfWidth = z * se
    return MonteCarloEstimate(
      estimate = mean,
      sampleVariance = variance,
      standardError = se,
      sampleCount = sampleCount,
      confidenceLevel = confidenceLevel,
      zCritical = z,
      confidenceLower = mean - halfWidth,
      confidenceUpper = mean + halfWidth,
    )
  }

  /** Estimates `∫_a^b f(x) dx` via uniform Monte Carlo sampling. */
  fun estimateIntegral1D(
    rng: SeededRng,
    a: Double,
    b: Double,
    sampleCount: Int,
    confidenceLevel: Double = 0.95,
    f: (Double) -> Double,
  ): MonteCarloEstimate {
    require(a.isFinite() && b.isFinite()) { "Integration bounds must be finite" }
    val width = b - a
    return estimateMean(rng, sampleCount, confidenceLevel) { r -> width * f(a + width * r.nextDouble01()) }
  }

  /** Estimates `∫_a^b f(x) dx` using antithetic variates `(u, 1 - u)` for variance reduction. */
  fun estimateIntegralAntithetic1D(
    rng: SeededRng,
    a: Double,
    b: Double,
    pairCount: Int,
    confidenceLevel: Double = 0.95,
    f: (Double) -> Double,
  ): MonteCarloEstimate {
    require(a.isFinite() && b.isFinite()) { "Integration bounds must be finite" }
    val width = b - a
    return estimateMean(rng, pairCount, confidenceLevel) { r ->
      val u = r.nextDouble01()
      0.5 * width * (f(a + width * u) + f(a + width * (1.0 - u)))
    }
  }
}

/**
 * Classical and quantum statistical mechanics distribution functions in coherent SI units.
 *
 * Reuses [PhysicalConstants.BOLTZMANN_CONSTANT_KB] and [SpecialFunctions.erf].
 */
object ThermalDistributions {
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB

  /** Maxwell–Boltzmann speed probability density `f(v)` in `(m/s)⁻¹` (`v >= 0`, `m > 0`, `T > 0`). */
  fun maxwellBoltzmannSpeedPdf(speedMPerS: Double, massKg: Double, temperatureK: Double): Double {
    require(speedMPerS.isFinite() && speedMPerS >= 0.0) { "speedMPerS must be finite and >= 0" }
    require(massKg.isFinite() && massKg > 0.0) { "massKg must be finite and > 0" }
    require(temperatureK.isFinite() && temperatureK > 0.0) { "temperatureK must be finite and > 0" }
    if (speedMPerS == 0.0) return 0.0
    val ratio = massKg / (2.0 * PI * KB * temperatureK)
    val logPdf = ln(4.0 * PI) + 1.5 * ln(ratio) + 2.0 * ln(speedMPerS) -
      (massKg * speedMPerS * speedMPerS) / (2.0 * KB * temperatureK)
    return if (logPdf < -745.0) 0.0 else exp(logPdf)
  }

  /** Maxwell–Boltzmann cumulative speed distribution `P(V <= v)`. */
  fun maxwellBoltzmannSpeedCdf(speedMPerS: Double, massKg: Double, temperatureK: Double): Double {
    require(speedMPerS.isFinite() && speedMPerS >= 0.0) { "speedMPerS must be finite and >= 0" }
    require(massKg.isFinite() && massKg > 0.0) { "massKg must be finite and > 0" }
    require(temperatureK.isFinite() && temperatureK > 0.0) { "temperatureK must be finite and > 0" }
    val u = speedMPerS * sqrt(massKg / (2.0 * KB * temperatureK))
    return (SpecialFunctions.erf(u) - (2.0 / sqrt(PI)) * u * exp(-u * u)).coerceIn(0.0, 1.0)
  }

  /** Most probable speed `v_p = √(2 k_B T / m)` in m/s. */
  fun mostProbableSpeedMPerS(massKg: Double, temperatureK: Double): Double {
    require(massKg.isFinite() && massKg > 0.0 && temperatureK.isFinite() && temperatureK > 0.0)
    return sqrt((2.0 * KB * temperatureK) / massKg)
  }

  /** Mean speed `⟨v⟩ = √(8 k_B T / (π m))` in m/s. */
  fun meanSpeedMPerS(massKg: Double, temperatureK: Double): Double {
    require(massKg.isFinite() && massKg > 0.0 && temperatureK.isFinite() && temperatureK > 0.0)
    return sqrt((8.0 * KB * temperatureK) / (PI * massKg))
  }

  /** Root-mean-square speed `v_rms = √(3 k_B T / m)` in m/s. */
  fun rmsSpeedMPerS(massKg: Double, temperatureK: Double): Double {
    require(massKg.isFinite() && massKg > 0.0 && temperatureK.isFinite() && temperatureK > 0.0)
    return sqrt((3.0 * KB * temperatureK) / massKg)
  }

  /** Maxwell–Boltzmann 3D kinetic energy density `f(E)` in `J⁻¹` (`E >= 0`, `T > 0`). */
  fun maxwellBoltzmannEnergyPdf(energyJ: Double, temperatureK: Double): Double {
    require(energyJ.isFinite() && energyJ >= 0.0) { "energyJ must be finite and >= 0" }
    require(temperatureK.isFinite() && temperatureK > 0.0) { "temperatureK must be finite and > 0" }
    if (energyJ == 0.0) return 0.0
    val kt = KB * temperatureK
    val logPdf = ln(2.0) + 0.5 * ln(energyJ / PI) - 1.5 * ln(kt) - (energyJ / kt)
    return if (logPdf < -745.0) 0.0 else exp(logPdf)
  }

  /** Classical Boltzmann factor `exp(-E / (k_B T))` (`T > 0`). */
  fun boltzmannFactor(energyJ: Double, temperatureK: Double): Double {
    require(energyJ.isFinite() && temperatureK.isFinite() && temperatureK > 0.0) {
      "energyJ must be finite and temperatureK > 0"
    }
    val x = energyJ / (KB * temperatureK)
    return when {
      x > 745.0 -> 0.0
      x < -709.0 -> Double.POSITIVE_INFINITY
      else -> exp(-x)
    }
  }

  /**
   * Bose–Einstein mean occupation number `n_BE(E) = 1 / (exp((E - μ)/(k_B T)) - 1)`.
   *
   * Strictly requires `E > μ` and `T > 0` (rejects the singular/negative-occupancy region `E <= μ`).
   * Uses `expm1` for accuracy near small positive `(E - μ)/(k_B T)`.
   */
  fun boseEinsteinOccupancy(
    energyJ: Double,
    chemicalPotentialJ: Double,
    temperatureK: Double,
  ): Double {
    require(energyJ.isFinite() && chemicalPotentialJ.isFinite()) { "E and mu must be finite" }
    require(temperatureK.isFinite() && temperatureK > 0.0) { "temperatureK must be finite and > 0" }
    require(energyJ > chemicalPotentialJ) {
      "Bose-Einstein requires E > mu (singularity/unphysical region), got E=$energyJ, mu=$chemicalPotentialJ"
    }
    val x = (energyJ - chemicalPotentialJ) / (KB * temperatureK)
    return when {
      x > 709.0 -> exp(-x) // underflows smoothly to 0.0
      else -> 1.0 / expm1(x)
    }
  }

  /**
   * Fermi–Dirac mean occupation number `n_FD(E) = 1 / (exp((E - μ)/(k_B T)) + 1)`.
   *
   * Overflow-safe for all finite `E`, `μ`, and `T >= 0` (returns exact `0/0.5/1` step function at `T = 0`).
   */
  fun fermiDiracOccupancy(
    energyJ: Double,
    chemicalPotentialJ: Double,
    temperatureK: Double,
  ): Double {
    require(energyJ.isFinite() && chemicalPotentialJ.isFinite()) { "E and mu must be finite" }
    require(temperatureK.isFinite() && temperatureK >= 0.0) { "temperatureK must be finite and >= 0" }
    if (temperatureK == 0.0) {
      return when {
        energyJ < chemicalPotentialJ -> 1.0
        energyJ > chemicalPotentialJ -> 0.0
        else -> 0.5
      }
    }
    val x = (energyJ - chemicalPotentialJ) / (KB * temperatureK)
    return when {
      x > 709.0 -> 0.0
      x < -709.0 -> 1.0
      x >= 0.0 -> {
        val emx = exp(-x)
        emx / (1.0 + emx)
      }
      else -> 1.0 / (1.0 + exp(x))
    }
  }
}
