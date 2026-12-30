package com.example.physics.foundations

import com.example.physics.math.DenseMatrix
import com.example.physics.math.MathTolerances
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Typed failure taxonomy for Monte Carlo uncertainty propagation and integration. */
sealed interface MonteCarloFailure {
  data class InvalidInput(val detail: String) : MonteCarloFailure
  data class DimensionMismatch(val detail: String) : MonteCarloFailure
  data class NonFiniteInput(val detail: String) : MonteCarloFailure
  data class NonFiniteOutput(val detail: String) : MonteCarloFailure
  data class BudgetExceeded(val detail: String) : MonteCarloFailure
  data class InvalidProposalDensity(val detail: String) : MonteCarloFailure
  data class ZeroTotalWeight(val detail: String) : MonteCarloFailure
  data class InsufficientEffectiveSamples(
    val effectiveSampleSize: Double,
    val sampleCount: Int,
    val requiredEssFraction: Double,
    val detail: String,
  ) : MonteCarloFailure
  data class CovarianceError(val failure: UncertaintyFailure) : MonteCarloFailure
}

/** Result wrapper returned by checked Monte Carlo APIs. */
sealed interface MonteCarloResult<out T> {
  data class Ok<T>(val value: T) : MonteCarloResult<T>
  data class Err(val failure: MonteCarloFailure) : MonteCarloResult<Nothing>
}

/** Configuration for reproducible Monte Carlo propagation and integration. */
data class MonteCarloConfig(
  val sampleCount: Int = 10_000,
  val seed: Long = 42L,
  val confidenceLevel: Double = 0.95,
  val predictionQuantiles: DoubleArray = doubleArrayOf(0.025, 0.5, 0.975),
  /**
   * When `true` and `sampleCount <= maxStoredSamples`, raw outputs are retained only to compute
   * empirical prediction quantiles. When `false`, streaming Welford accumulation uses `O(1)` memory.
   */
  val storeSamplesForQuantiles: Boolean = true,
  val maxStoredSamples: Int = DEFAULT_MAX_STORED_SAMPLES,
  val maxTotalSamples: Int = DEFAULT_MAX_TOTAL_SAMPLES,
) {
  companion object {
    const val DEFAULT_MAX_STORED_SAMPLES: Int = 250_000
    const val DEFAULT_MAX_TOTAL_SAMPLES: Int = 5_000_000
  }
}

/**
 * Results of scalar-output Monte Carlo uncertainty propagation.
 *
 * Explicitly separates:
 * - **Confidence interval for the estimated mean**: `[meanConfidenceLower, meanConfidenceUpper]`
 *   (`mean ± z * SE`), asymptotically valid via CLT and NOT a rigorous deterministic error bound.
 * - **Prediction quantiles for individual outcomes**: [quantiles] (present only when samples were stored).
 */
class MonteCarloUncertaintyResult internal constructor(
  val sampleCount: Int,
  val mean: Double,
  val sampleVariance: Double,
  val sampleStdDev: Double,
  val standardErrorOfMean: Double,
  val confidenceLevel: Double,
  val zCritical: Double,
  val meanConfidenceLower: Double,
  val meanConfidenceUpper: Double,
  val min: Double,
  val max: Double,
  val quantiles: Map<Double, Double>?,
  val samplesStored: Boolean,
  val splitHalfMeanDifference: Double,
  val warnings: List<String>,
) {
  val relativeStandardError: Double
    get() = if (mean == 0.0) Double.NaN else standardErrorOfMean / abs(mean)
}

/** Results of multidimensional uniform Monte Carlo integration over a rectangular domain. */
data class MultidimensionalMcIntegralResult(
  val dimension: Int,
  val domainVolume: Double,
  val sampleCount: Int,
  val estimate: Double,
  val sampleVariance: Double,
  val standardError: Double,
  val confidenceLevel: Double,
  val zCritical: Double,
  val confidenceLower: Double,
  val confidenceUpper: Double,
  val relativeStandardError: Double,
  val splitHalfDifference: Double,
  val warnings: List<String>,
)

/**
 * Results of importance-sampled Monte Carlo integration `E_q[f(X) / q(X)]`.
 *
 * [effectiveSampleSize] is Kish's ESS computed on the absolute importance ratios `|f(x_i) / q(x_i)|`
 * as a weight-degeneracy diagnostic (note: low ESS indicates a small subset of samples dominates).
 */
data class ImportanceSamplingResult(
  val sampleCount: Int,
  val estimate: Double,
  val sampleVariance: Double,
  val standardError: Double,
  val confidenceLevel: Double,
  val zCritical: Double,
  val confidenceLower: Double,
  val confidenceUpper: Double,
  val relativeStandardError: Double,
  val effectiveSampleSize: Double,
  val essFraction: Double,
  val maxWeightFraction: Double,
  val zeroWeightCount: Int,
  val warnings: List<String>,
)

/**
 * Pure-Kotlin Monte Carlo uncertainty propagation and multidimensional integration engine.
 *
 * Reuses existing [SeededRng] (SplitMix64), [StochasticAndStatsEngine.standardNormalQuantile],
 * and [CorrelatedUncertaintyPropagation.validateCovariance]. Uses Welford online accumulation
 * (`O(1)` memory when quantiles are disabled). Does not duplicate existing 1D utilities on
 * [StochasticAndStatsEngine].
 */
object MonteCarloEngine {

  /**
   * General N-dimensional Monte Carlo uncertainty propagation for any joint input sampler
   * `sampler(rng)` and scalar model `model(x)`.
   */
  fun propagateScalar(
    config: MonteCarloConfig,
    sampler: (SeededRng) -> DoubleArray,
    model: (DoubleArray) -> Double,
  ): MonteCarloResult<MonteCarloUncertaintyResult> {
    validateConfig(config)?.let { return MonteCarloResult.Err(it) }
    val rng = SeededRng(config.seed)
    val n = config.sampleCount
    val store = config.storeSamplesForQuantiles && n <= config.maxStoredSamples
    val stored = if (store) DoubleArray(n) else null
    val warnings = mutableListOf<String>()
    if (config.storeSamplesForQuantiles && !store) {
      warnings.add("Quantile storage skipped: sampleCount ($n) > maxStoredSamples (${config.maxStoredSamples})")
    }

    var mean = 0.0
    var m2 = 0.0
    var minVal = Double.POSITIVE_INFINITY
    var maxVal = Double.NEGATIVE_INFINITY
    val half = n / 2
    var mean1 = 0.0
    var mean2 = 0.0

    for (i in 1..n) {
      val x = sampler(rng)
      for (j in x.indices) {
        if (!x[j].isFinite()) {
          return MonteCarloResult.Err(MonteCarloFailure.NonFiniteInput("Sampled input[$j] non-finite at draw $i"))
        }
      }
      val y = model(x.copyOf())
      if (!y.isFinite()) {
        return MonteCarloResult.Err(MonteCarloFailure.NonFiniteOutput("Model output non-finite at draw $i: $y"))
      }
      val cleanY = MathTolerances.canonicalizeZero(y)
      if (stored != null) stored[i - 1] = cleanY
      if (cleanY < minVal) minVal = cleanY
      if (cleanY > maxVal) maxVal = cleanY

      val delta = cleanY - mean
      mean += delta / i.toDouble()
      m2 += delta * (cleanY - mean)

      if (i <= half) {
        mean1 += (cleanY - mean1) / i.toDouble()
      } else {
        val k2 = i - half
        mean2 += (cleanY - mean2) / k2.toDouble()
      }
    }

    val variance = (m2 / (n - 1).toDouble()).coerceAtLeast(0.0)
    val stdDev = sqrt(variance)
    val sem = stdDev / sqrt(n.toDouble())
    val z = StochasticAndStatsEngine.standardNormalQuantile(0.5 * (1.0 + config.confidenceLevel))
    val halfWidth = z * sem
    val splitDiff = abs(mean1 - mean2)

    if (n < 30) {
      warnings.add("Small sample count ($n < 30): CLT confidence interval for the mean may be unreliable.")
    }
    if (sem > 0.0 && splitDiff > 3.0 * sqrt(2.0) * sem) {
      warnings.add("Split-half mean difference ($splitDiff) exceeds 3√2·SE; check variance/heavy tails.")
    }
    if (mean != 0.0 && sem / abs(mean) > 0.1) {
      warnings.add("Relative standard error exceeds 10% (${sem / abs(mean)}).")
    }

    val quantiles: Map<Double, Double>? = if (stored != null && config.predictionQuantiles.isNotEmpty()) {
      stored.sort()
      val map = LinkedHashMap<Double, Double>(config.predictionQuantiles.size)
      for (p in config.predictionQuantiles) {
        map[p] = quantileSorted(stored, p)
      }
      map
    } else {
      null
    }

    return MonteCarloResult.Ok(
      MonteCarloUncertaintyResult(
        sampleCount = n,
        mean = MathTolerances.canonicalizeZero(mean),
        sampleVariance = MathTolerances.canonicalizeZero(variance),
        sampleStdDev = MathTolerances.canonicalizeZero(stdDev),
        standardErrorOfMean = MathTolerances.canonicalizeZero(sem),
        confidenceLevel = config.confidenceLevel,
        zCritical = z,
        meanConfidenceLower = MathTolerances.canonicalizeZero(mean - halfWidth),
        meanConfidenceUpper = MathTolerances.canonicalizeZero(mean + halfWidth),
        min = minVal,
        max = maxVal,
        quantiles = quantiles,
        samplesStored = store,
        splitHalfMeanDifference = MathTolerances.canonicalizeZero(splitDiff),
        warnings = warnings,
      ),
    )
  }

  /**
   * Correlated multivariate Gaussian Monte Carlo propagation `X ~ N(μ, Σ)` using a validated
   * Cholesky/spectral covariance factor `B` (`B Bᵀ = Σ`) and existing [SeededRng.nextGaussian].
   */
  fun propagateCorrelatedGaussian(
    config: MonteCarloConfig,
    mean: DoubleArray,
    covariance: DenseMatrix,
    model: (DoubleArray) -> Double,
    symAbsTol: Double = 0.0,
    symRelTol: Double = 1e-12,
    psdRelTol: Double = 1e-12,
  ): MonteCarloResult<MonteCarloUncertaintyResult> {
    val d = mean.size
    if (d < 1) return MonteCarloResult.Err(MonteCarloFailure.InvalidInput("mean must be non-empty"))
    if (covariance.rows != d || covariance.cols != d) {
      return MonteCarloResult.Err(
        MonteCarloFailure.DimensionMismatch("covariance must be ${d}x$d, got ${covariance.rows}x${covariance.cols}"),
      )
    }
    for (i in mean.indices) {
      if (!mean[i].isFinite()) {
        return MonteCarloResult.Err(MonteCarloFailure.NonFiniteInput("mean[$i] non-finite"))
      }
    }
    val validCov = when (val r = CorrelatedUncertaintyPropagation.validateCovariance(covariance, symAbsTol, symRelTol, psdRelTol)) {
      is UncertaintyResult.Ok -> r.value
      is UncertaintyResult.Err -> return MonteCarloResult.Err(MonteCarloFailure.CovarianceError(r.failure))
    }
    val b = validCov.sampleFactor
    val zBuf = DoubleArray(d)
    val xBuf = DoubleArray(d)
    return propagateScalar(
      config = config,
      sampler = { rng ->
        for (j in 0 until d) zBuf[j] = rng.nextGaussian()
        for (i in 0 until d) {
          var s = mean[i]
          for (j in 0 until d) s += b.getUnchecked(i, j) * zBuf[j]
          xBuf[i] = s
        }
        xBuf
      },
      model = model,
    )
  }

  /**
   * Multidimensional uniform Monte Carlo integration `∫_Ω f(x) dx` over the rectangular domain
   * `Ω = Π [lowerBounds[j], upperBounds[j]]`. Uses `O(1)` streaming Welford accumulation.
   */
  fun integrateUniformND(
    config: MonteCarloConfig,
    lowerBounds: DoubleArray,
    upperBounds: DoubleArray,
    integrand: (DoubleArray) -> Double,
  ): MonteCarloResult<MultidimensionalMcIntegralResult> {
    validateConfig(config)?.let { return MonteCarloResult.Err(it) }
    val d = lowerBounds.size
    if (d < 1) return MonteCarloResult.Err(MonteCarloFailure.InvalidInput("Domain dimension must be >= 1"))
    if (upperBounds.size != d) {
      return MonteCarloResult.Err(
        MonteCarloFailure.DimensionMismatch("upperBounds (${upperBounds.size}) must match lowerBounds ($d)"),
      )
    }
    val widths = DoubleArray(d)
    var volume = 1.0
    for (j in 0 until d) {
      val lo = lowerBounds[j]
      val hi = upperBounds[j]
      if (!lo.isFinite() || !hi.isFinite()) {
        return MonteCarloResult.Err(MonteCarloFailure.NonFiniteInput("Domain bounds[$j] must be finite"))
      }
      if (hi < lo) {
        return MonteCarloResult.Err(MonteCarloFailure.InvalidInput("upperBounds[$j] ($hi) < lowerBounds[$j] ($lo)"))
      }
      widths[j] = hi - lo
      volume *= widths[j]
      if (!volume.isFinite()) {
        return MonteCarloResult.Err(MonteCarloFailure.NonFiniteOutput("Domain volume overflowed"))
      }
    }
    if (volume == 0.0) {
      val z = StochasticAndStatsEngine.standardNormalQuantile(0.5 * (1.0 + config.confidenceLevel))
      return MonteCarloResult.Ok(
        MultidimensionalMcIntegralResult(d, 0.0, config.sampleCount, 0.0, 0.0, 0.0, config.confidenceLevel, z, 0.0, 0.0, Double.NaN, 0.0, listOf("Zero-volume domain")),
      )
    }

    val rng = SeededRng(config.seed)
    val n = config.sampleCount
    val xBuf = DoubleArray(d)
    var mean = 0.0
    var m2 = 0.0
    val half = n / 2
    var mean1 = 0.0
    var mean2 = 0.0

    for (i in 1..n) {
      for (j in 0 until d) xBuf[j] = lowerBounds[j] + widths[j] * rng.nextDouble01()
      val fv = integrand(xBuf.copyOf())
      if (!fv.isFinite()) {
        return MonteCarloResult.Err(MonteCarloFailure.NonFiniteOutput("Integrand non-finite at sample $i: $fv"))
      }
      val sample = volume * fv
      if (!sample.isFinite()) {
        return MonteCarloResult.Err(MonteCarloFailure.NonFiniteOutput("Scaled integrand overflowed at sample $i"))
      }
      val delta = sample - mean
      mean += delta / i.toDouble()
      m2 += delta * (sample - mean)
      if (i <= half) {
        mean1 += (sample - mean1) / i.toDouble()
      } else {
        mean2 += (sample - mean2) / (i - half).toDouble()
      }
    }

    val variance = (m2 / (n - 1).toDouble()).coerceAtLeast(0.0)
    val se = sqrt(variance / n.toDouble())
    val z = StochasticAndStatsEngine.standardNormalQuantile(0.5 * (1.0 + config.confidenceLevel))
    val halfWidth = z * se
    val relSe = if (mean == 0.0) Double.NaN else se / abs(mean)
    val splitDiff = abs(mean1 - mean2)
    val warnings = mutableListOf<String>()
    if (n < 30) warnings.add("Small sample count ($n < 30): CLT confidence interval may be unreliable.")
    if (se > 0.0 && splitDiff > 3.0 * sqrt(2.0) * se) {
      warnings.add("Split-half integral estimate drift ($splitDiff) exceeds 3√2·SE.")
    }
    return MonteCarloResult.Ok(
      MultidimensionalMcIntegralResult(
        dimension = d,
        domainVolume = volume,
        sampleCount = n,
        estimate = MathTolerances.canonicalizeZero(mean),
        sampleVariance = MathTolerances.canonicalizeZero(variance),
        standardError = MathTolerances.canonicalizeZero(se),
        confidenceLevel = config.confidenceLevel,
        zCritical = z,
        confidenceLower = MathTolerances.canonicalizeZero(mean - halfWidth),
        confidenceUpper = MathTolerances.canonicalizeZero(mean + halfWidth),
        relativeStandardError = relSe,
        splitHalfDifference = MathTolerances.canonicalizeZero(splitDiff),
        warnings = warnings,
      ),
    )
  }

  /**
   * Importance-sampled Monte Carlo integration `I = ∫ f(x) dx = E_q[ f(X) / q(X) ]`.
   *
   * Proposal density contract: [logProposalDensity] must return the natural logarithm `ln q(x)`
   * of a strictly positive normalized probability density matching [proposalSampler].
   *
   * Weight-degeneracy diagnostic: Kish's ESS is computed from `|f(x_i) / q(x_i)|`. If
   * `ess / sampleCount < minEssFraction`, returns [MonteCarloFailure.InsufficientEffectiveSamples].
   */
  fun integrateImportanceND(
    config: MonteCarloConfig,
    proposalSampler: (SeededRng) -> DoubleArray,
    logProposalDensity: (DoubleArray) -> Double,
    integrand: (DoubleArray) -> Double,
    minEssFraction: Double = 0.0,
  ): MonteCarloResult<ImportanceSamplingResult> {
    validateConfig(config)?.let { return MonteCarloResult.Err(it) }
    if (!minEssFraction.isFinite() || minEssFraction < 0.0 || minEssFraction > 1.0) {
      return MonteCarloResult.Err(MonteCarloFailure.InvalidInput("minEssFraction must be in [0, 1], got $minEssFraction"))
    }
    val rng = SeededRng(config.seed)
    val n = config.sampleCount
    var mean = 0.0
    var m2 = 0.0
    var sumAbs = 0.0
    var sumSq = 0.0
    var maxAbsRatio = 0.0
    var zeroCount = 0

    for (i in 1..n) {
      val x = proposalSampler(rng)
      for (j in x.indices) {
        if (!x[j].isFinite()) {
          return MonteCarloResult.Err(MonteCarloFailure.NonFiniteInput("Proposal sample[$j] non-finite at draw $i"))
        }
      }
      val logQ = logProposalDensity(x.copyOf())
      if (!logQ.isFinite()) {
        return MonteCarloResult.Err(
          MonteCarloFailure.InvalidProposalDensity("logProposalDensity returned non-finite value $logQ at draw $i"),
        )
      }
      val fx = integrand(x.copyOf())
      if (!fx.isFinite()) {
        return MonteCarloResult.Err(MonteCarloFailure.NonFiniteOutput("Integrand returned non-finite value $fx at draw $i"))
      }
      val ratio = if (fx == 0.0) {
        zeroCount++
        0.0
      } else {
        val r = fx * exp(-logQ)
        if (!r.isFinite()) {
          return MonteCarloResult.Err(
            MonteCarloFailure.NonFiniteOutput("Importance ratio f(x)/q(x) overflowed at draw $i (fx=$fx, logQ=$logQ)"),
          )
        }
        MathTolerances.canonicalizeZero(r)
      }

      val ar = abs(ratio)
      sumAbs += ar
      sumSq += ar * ar
      if (ar > maxAbsRatio) maxAbsRatio = ar

      val delta = ratio - mean
      mean += delta / i.toDouble()
      m2 += delta * (ratio - mean)
    }

    if (sumAbs == 0.0) {
      return MonteCarloResult.Err(
        MonteCarloFailure.ZeroTotalWeight("All $n importance-sampled ratios f(x)/q(x) were zero"),
      )
    }
    val ess = if (sumSq > 0.0 && sumSq.isFinite()) (sumAbs * sumAbs) / sumSq else 0.0
    val essFrac = ess / n.toDouble()
    val maxWeightFrac = maxAbsRatio / sumAbs

    if (essFrac < minEssFraction) {
      return MonteCarloResult.Err(
        MonteCarloFailure.InsufficientEffectiveSamples(
          effectiveSampleSize = ess,
          sampleCount = n,
          requiredEssFraction = minEssFraction,
          detail = "Kish ESS fraction ($essFrac) below required minimum ($minEssFraction)",
        ),
      )
    }

    val variance = (m2 / (n - 1).toDouble()).coerceAtLeast(0.0)
    val se = sqrt(variance / n.toDouble())
    val z = StochasticAndStatsEngine.standardNormalQuantile(0.5 * (1.0 + config.confidenceLevel))
    val halfWidth = z * se
    val relSe = if (mean == 0.0) Double.NaN else se / abs(mean)
    val warnings = mutableListOf<String>()
    if (essFrac < 0.1) {
      warnings.add("Low effective sample size fraction (${"%.4f".format(essFrac)}): proposal poorly matches target.")
    }
    if (maxWeightFrac > 0.1) {
      warnings.add("Weight degeneracy warning: single sample contributes ${(maxWeightFrac * 100.0).toInt()}% of total |weight|.")
    }
    if (zeroCount > n / 2) {
      warnings.add("More than half of samples ($zeroCount/$n) fell outside integrand support.")
    }

    return MonteCarloResult.Ok(
      ImportanceSamplingResult(
        sampleCount = n,
        estimate = MathTolerances.canonicalizeZero(mean),
        sampleVariance = MathTolerances.canonicalizeZero(variance),
        standardError = MathTolerances.canonicalizeZero(se),
        confidenceLevel = config.confidenceLevel,
        zCritical = z,
        confidenceLower = MathTolerances.canonicalizeZero(mean - halfWidth),
        confidenceUpper = MathTolerances.canonicalizeZero(mean + halfWidth),
        relativeStandardError = relSe,
        effectiveSampleSize = MathTolerances.canonicalizeZero(ess),
        essFraction = MathTolerances.canonicalizeZero(essFrac),
        maxWeightFraction = MathTolerances.canonicalizeZero(maxWeightFrac),
        zeroWeightCount = zeroCount,
        warnings = warnings,
      ),
    )
  }

  private fun validateConfig(config: MonteCarloConfig): MonteCarloFailure? {
    if (config.sampleCount < 2) {
      return MonteCarloFailure.InvalidInput("sampleCount must be >= 2, got ${config.sampleCount}")
    }
    if (config.sampleCount > config.maxTotalSamples) {
      return MonteCarloFailure.BudgetExceeded(
        "sampleCount (${config.sampleCount}) exceeds maxTotalSamples (${config.maxTotalSamples})",
      )
    }
    if (config.maxStoredSamples < 1 || config.maxTotalSamples < 2) {
      return MonteCarloFailure.InvalidInput("Invalid storage/budget limits")
    }
    if (!config.confidenceLevel.isFinite() || config.confidenceLevel <= 0.0 || config.confidenceLevel >= 1.0) {
      return MonteCarloFailure.InvalidInput("confidenceLevel must be strictly in (0, 1), got ${config.confidenceLevel}")
    }
    for (p in config.predictionQuantiles) {
      if (!p.isFinite() || p !in 0.0..1.0) {
        return MonteCarloFailure.InvalidInput("predictionQuantiles entries must lie in [0, 1], got $p")
      }
    }
    return null
  }

  private fun quantileSorted(sorted: DoubleArray, p: Double): Double {
    if (sorted.size == 1) return sorted[0]
    val pos = p * (sorted.size - 1).toDouble()
    val lo = pos.toInt()
    val hi = min(lo + 1, sorted.size - 1)
    val frac = pos - lo.toDouble()
    return sorted[lo] + frac * (sorted[hi] - sorted[lo])
  }
}
