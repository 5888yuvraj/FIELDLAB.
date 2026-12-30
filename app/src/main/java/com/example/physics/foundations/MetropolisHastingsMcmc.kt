package com.example.physics.foundations

import com.example.physics.math.MathTolerances
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Typed failure taxonomy for Metropolis–Hastings MCMC sampling. */
sealed interface McmcFailure {
  data class InvalidInput(val detail: String) : McmcFailure
  data class DimensionMismatch(val detail: String) : McmcFailure
  data class NonFiniteInput(val detail: String) : McmcFailure
  data class InvalidInitialLogTarget(val logTargetValue: Double, val detail: String) : McmcFailure
  data class InvalidProposalDensity(val detail: String) : McmcFailure
  data class InvalidLogTarget(val detail: String) : McmcFailure
  data class BudgetExceeded(val totalRequiredProposals: Long, val maxAllowed: Long) : McmcFailure
}

/** Result wrapper returned by [MetropolisHastingsSampler.sample]. */
sealed interface McmcResult<out T> {
  data class Ok<T>(val value: T) : McmcResult<T>
  data class Err(val failure: McmcFailure) : McmcResult<Nothing>
}

/**
 * Proposal distribution contract for Metropolis–Hastings MCMC.
 *
 * [logProposalRatio] must return the exact Hastings asymmetry correction:
 * ```
 * ln( q(current | proposed) / q(proposed | current) )
 * ```
 * Return `0.0` only for symmetric proposals where `q(x | x') == q(x' | x)`.
 */
interface McmcProposal {
  fun propose(current: DoubleArray, rng: SeededRng): DoubleArray
  fun logProposalRatio(current: DoubleArray, proposed: DoubleArray): Double
}

/** Symmetric isotropic/axis-aligned Gaussian random-walk proposal `x' = x + σ ⊙ z`. */
class GaussianRandomWalkProposal(stepStdDevs: DoubleArray) : McmcProposal {
  private val steps: DoubleArray = stepStdDevs.copyOf()

  init {
    require(steps.isNotEmpty()) { "stepStdDevs must not be empty" }
    for (i in steps.indices) {
      require(steps[i].isFinite() && steps[i] > 0.0) { "stepStdDevs[$i] must be finite and > 0, got ${steps[i]}" }
    }
  }

  val dimension: Int get() = steps.size

  override fun propose(current: DoubleArray, rng: SeededRng): DoubleArray {
    require(current.size == steps.size) { "current size (${current.size}) != proposal dimension (${steps.size})" }
    return DoubleArray(steps.size) { j -> current[j] + steps[j] * rng.nextGaussian() }
  }

  override fun logProposalRatio(current: DoubleArray, proposed: DoubleArray): Double = 0.0
}

/**
 * Asymmetric multiplicative **log-normal random-walk proposal** on strictly positive states `x_j > 0`:
 * `x'_j = x_j * exp(s_j * z_j)`.
 *
 * Exact Hastings correction:
 * `ln[q(x | x') / q(x' | x)] = Σ_j (ln x'_j - ln x_j)` because the Jacobian factor `1/x'_j` cancels
 * asymmetrically against `1/x_j`.
 */
class LogNormalRandomWalkProposal(logStepStdDevs: DoubleArray) : McmcProposal {
  private val logSteps: DoubleArray = logStepStdDevs.copyOf()

  init {
    require(logSteps.isNotEmpty()) { "logStepStdDevs must not be empty" }
    for (i in logSteps.indices) {
      require(logSteps[i].isFinite() && logSteps[i] > 0.0) {
        "logStepStdDevs[$i] must be finite and > 0, got ${logSteps[i]}"
      }
    }
  }

  val dimension: Int get() = logSteps.size

  override fun propose(current: DoubleArray, rng: SeededRng): DoubleArray {
    require(current.size == logSteps.size) { "current size (${current.size}) != proposal dimension (${logSteps.size})" }
    return DoubleArray(logSteps.size) { j ->
      val cur = current[j]
      if (cur <= 0.0 || !cur.isFinite()) Double.NaN else cur * exp(logSteps[j] * rng.nextGaussian())
    }
  }

  override fun logProposalRatio(current: DoubleArray, proposed: DoubleArray): Double {
    var sum = 0.0
    for (j in logSteps.indices) {
      val c = current[j]
      val p = proposed[j]
      if (c <= 0.0 || p <= 0.0 || !c.isFinite() || !p.isFinite()) return Double.NaN
      sum += ln(p) - ln(c)
    }
    return sum
  }
}

/** Configuration for [MetropolisHastingsSampler.sample]. */
data class McmcConfig(
  val sampleCount: Int = 5_000,
  val burnIn: Int = 500,
  val thinning: Int = 1,
  val seed: Long = 42L,
  val maxTotalProposals: Long = 2_000_000L,
  val maxStoredChainEntries: Int = 500_000,
  val retainChain: Boolean = false,
  val quantiles: DoubleArray = doubleArrayOf(0.025, 0.5, 0.975),
  val minEssWarning: Double = 50.0,
  val lowAcceptanceWarning: Double = 0.10,
  val highAcceptanceWarning: Double = 0.75,
)

/** Per-parameter posterior summary and single-chain mixing diagnostics. */
data class McmcParameterSummary(
  val parameterIndex: Int,
  val mean: Double,
  val variance: Double,
  val stdDev: Double,
  val naiveStandardError: Double,
  /** Monte Carlo standard error adjusted by single-lag ESS (`stdDev / sqrt(ESS)`). */
  val essAdjustedMcse: Double,
  val quantiles: Map<Double, Double>,
  /** Lag-1 autocorrelation estimate `ρ₁ ∈ [-1, 1]` (`0.0` for constant chain). */
  val lag1Autocorrelation: Double,
  /** AR(1)-approximated effective sample size `n * (1 - ρ₁)/(1 + ρ₁)` capped to `[1, n]`. */
  val effectiveSampleSize: Double,
)

/**
 * Immutable summary returned by [MetropolisHastingsSampler.sample].
 *
 * **Diagnostic caveat:** Completing the requested chain length does **not** prove convergence to
 * the target distribution. Multi-chain Gelman–Rubin `R̂` diagnostics are deferred; run multiple
 * dispersed seeds when assessing stationarity.
 */
class McmcChainSummary internal constructor(
  val dimension: Int,
  val retainedSamples: Int,
  val burnIn: Int,
  val thinning: Int,
  val totalProposals: Long,
  val acceptedDuringBurnIn: Long,
  val acceptedDuringSampling: Long,
  val invalidProposalCount: Long,
  val nonFiniteLogTargetRejections: Long,
  val parameterSummaries: List<McmcParameterSummary>,
  val warnings: List<String>,
  private val retainedChain: Array<DoubleArray>?,
) {
  val burnInAcceptanceRate: Double
    get() = if (burnIn == 0) 0.0 else acceptedDuringBurnIn.toDouble() / burnIn.toDouble()

  val samplingAcceptanceRate: Double
    get() {
      val samplingProps = totalProposals - burnIn.toLong()
      return if (samplingProps <= 0L) 0.0 else acceptedDuringSampling.toDouble() / samplingProps.toDouble()
    }

  /** Returns a deep defensive copy of retained samples (`[sampleIdx][paramIdx]`), or `null` if not retained. */
  fun copyChain(): Array<DoubleArray>? = retainedChain?.let { ch -> Array(ch.size) { i -> ch[i].copyOf() } }
}

/**
 * Reusable pure-Kotlin single-chain **Metropolis–Hastings MCMC** sampler supporting arbitrary
 * symmetric or asymmetric proposals via the exact Hastings log-acceptance ratio:
 * `log α = [log π(x') - log π(x)] + ln[q(x | x') / q(x' | x)]`.
 *
 * Reuses existing [SeededRng] (SplitMix64).
 */
object MetropolisHastingsSampler {
  fun sample(
    initialState: DoubleArray,
    logTarget: (DoubleArray) -> Double,
    proposal: McmcProposal,
    config: McmcConfig = McmcConfig(),
  ): McmcResult<McmcChainSummary> {
    val d = initialState.size
    if (d < 1) return McmcResult.Err(McmcFailure.InvalidInput("initialState must be non-empty"))
    if (config.sampleCount < 2) {
      return McmcResult.Err(McmcFailure.InvalidInput("sampleCount must be >= 2, got ${config.sampleCount}"))
    }
    if (config.burnIn < 0) {
      return McmcResult.Err(McmcFailure.InvalidInput("burnIn must be >= 0, got ${config.burnIn}"))
    }
    if (config.thinning < 1) {
      return McmcResult.Err(McmcFailure.InvalidInput("thinning must be >= 1, got ${config.thinning}"))
    }
    if (config.maxTotalProposals < 1L) {
      return McmcResult.Err(McmcFailure.InvalidInput("maxTotalProposals must be >= 1"))
    }
    for (i in 0 until d) {
      if (!initialState[i].isFinite()) {
        return McmcResult.Err(McmcFailure.NonFiniteInput("initialState[$i] is not finite"))
      }
    }
    for (p in config.quantiles) {
      if (!p.isFinite() || p !in 0.0..1.0) {
        return McmcResult.Err(McmcFailure.InvalidInput("Quantile $p must lie in [0, 1]"))
      }
    }
    val totalProposalsLong = config.burnIn.toLong() + config.sampleCount.toLong() * config.thinning.toLong()
    if (totalProposalsLong > config.maxTotalProposals) {
      return McmcResult.Err(McmcFailure.BudgetExceeded(totalProposalsLong, config.maxTotalProposals))
    }
    val totalEntriesLong = config.sampleCount.toLong() * d.toLong()
    if (totalEntriesLong > config.maxStoredChainEntries.toLong()) {
      return McmcResult.Err(
        McmcFailure.InvalidInput(
          "Retained chain size $totalEntriesLong exceeds maxStoredChainEntries (${config.maxStoredChainEntries})",
        ),
      )
    }

    var current = initialState.copyOf()
    var currentLogPi = logTarget(current.copyOf())
    if (!currentLogPi.isFinite()) {
      return McmcResult.Err(
        McmcFailure.InvalidInitialLogTarget(
          currentLogPi,
          "Initial state must have finite logTarget density, got $currentLogPi",
        ),
      )
    }

    val rng = SeededRng(config.seed)
    val n = config.sampleCount
    val traces = Array(d) { DoubleArray(n) }
    var acceptedBurnIn = 0L
    var acceptedSampling = 0L
    var invalidProposals = 0L
    var outOfSupportRejections = 0L

    fun step(isBurnIn: Boolean): McmcFailure? {
      val cand = proposal.propose(current.copyOf(), rng)
      if (cand.size != d) {
        return McmcFailure.DimensionMismatch("Proposal returned length ${cand.size}, expected $d")
      }
      var validProposal = true
      for (j in 0 until d) {
        if (!cand[j].isFinite()) {
          validProposal = false
          break
        }
      }
      if (!validProposal) {
        invalidProposals++
        return null // reject invalid proposal cleanly
      }
      val candLogPi = logTarget(cand.copyOf())
      if (candLogPi.isNaN() || candLogPi == Double.POSITIVE_INFINITY) {
        return McmcFailure.InvalidLogTarget("logTarget returned invalid value $candLogPi")
      }
      if (candLogPi == Double.NEGATIVE_INFINITY) {
        outOfSupportRejections++
        return null
      }
      val logQRatio = proposal.logProposalRatio(current.copyOf(), cand.copyOf())
      if (!logQRatio.isFinite()) {
        return McmcFailure.InvalidProposalDensity("logProposalRatio returned non-finite value $logQRatio")
      }
      val logAlpha = (candLogPi - currentLogPi) + logQRatio
      val accept = if (logAlpha >= 0.0) {
        true
      } else {
        ln(rng.nextDoubleOpen01()) < logAlpha
      }
      if (accept) {
        current = cand
        currentLogPi = candLogPi
        if (isBurnIn) acceptedBurnIn++ else acceptedSampling++
      }
      return null
    }

    for (b in 0 until config.burnIn) {
      step(isBurnIn = true)?.let { return McmcResult.Err(it) }
    }
    for (s in 0 until n) {
      for (t in 0 until config.thinning) {
        step(isBurnIn = false)?.let { return McmcResult.Err(it) }
      }
      for (j in 0 until d) {
        traces[j][s] = MathTolerances.canonicalizeZero(current[j])
      }
    }

    val warnings = mutableListOf<String>()
    val samplingProposals = totalProposalsLong - config.burnIn.toLong()
    val accRate = if (samplingProposals > 0L) acceptedSampling.toDouble() / samplingProposals.toDouble() else 0.0
    if (accRate < config.lowAcceptanceWarning) {
      warnings.add("Low acceptance rate (${"%.3f".format(accRate)} < ${config.lowAcceptanceWarning}): consider smaller proposal steps.")
    } else if (accRate > config.highAcceptanceWarning) {
      warnings.add("High acceptance rate (${"%.3f".format(accRate)} > ${config.highAcceptanceWarning}): chain may be mixing slowly.")
    }

    val summaries = ArrayList<McmcParameterSummary>(d)
    for (j in 0 until d) {
      val series = traces[j]
      var mean = 0.0
      var m2 = 0.0
      for (i in 0 until n) {
        val x = series[i]
        val delta = x - mean
        mean += delta / (i + 1).toDouble()
        m2 += delta * (x - mean)
      }
      val variance = (m2 / (n - 1).toDouble()).coerceAtLeast(0.0)
      val stdDev = sqrt(variance)
      val naiveSe = stdDev / sqrt(n.toDouble())

      // Lag-1 autocorrelation ρ_1
      var rho1 = 0.0
      if (m2 > 0.0) {
        var cov1 = 0.0
        for (i in 0 until n - 1) {
          cov1 += (series[i] - mean) * (series[i + 1] - mean)
        }
        rho1 = (cov1 / m2).coerceIn(-0.9999, 0.9999)
      }
      // Conservative AR(1) single-lag ESS approximation capped to [1, n]
      val ess = if (variance == 0.0) {
        1.0
      } else {
        val rawEss = n.toDouble() * (1.0 - rho1) / (1.0 + rho1)
        rawEss.coerceIn(1.0, n.toDouble())
      }
      val mcse = stdDev / sqrt(ess)

      if (abs(rho1) > 0.85) {
        warnings.add("Parameter $j exhibits high lag-1 autocorrelation (ρ₁=${"%.3f".format(rho1)}).")
      }
      if (ess < config.minEssWarning) {
        warnings.add("Parameter $j has low effective sample size (ESS=${"%.1f".format(ess)} < ${config.minEssWarning}).")
      }

      val sorted = series.copyOf()
      sorted.sort()
      val qMap = LinkedHashMap<Double, Double>(config.quantiles.size)
      for (p in config.quantiles) qMap[p] = quantileSorted(sorted, p)

      summaries.add(
        McmcParameterSummary(
          parameterIndex = j,
          mean = MathTolerances.canonicalizeZero(mean),
          variance = MathTolerances.canonicalizeZero(variance),
          stdDev = MathTolerances.canonicalizeZero(stdDev),
          naiveStandardError = MathTolerances.canonicalizeZero(naiveSe),
          essAdjustedMcse = MathTolerances.canonicalizeZero(mcse),
          quantiles = qMap,
          lag1Autocorrelation = MathTolerances.canonicalizeZero(rho1),
          effectiveSampleSize = MathTolerances.canonicalizeZero(ess),
        ),
      )
    }

    warnings.add("Single-chain run only; multi-chain R-hat convergence diagnostics are deferred. Completion does not guarantee stationarity.")

    val retained: Array<DoubleArray>? = if (config.retainChain) {
      Array(n) { s -> DoubleArray(d) { j -> traces[j][s] } }
    } else null

    return McmcResult.Ok(
      McmcChainSummary(
        dimension = d,
        retainedSamples = n,
        burnIn = config.burnIn,
        thinning = config.thinning,
        totalProposals = totalProposalsLong,
        acceptedDuringBurnIn = acceptedBurnIn,
        acceptedDuringSampling = acceptedSampling,
        invalidProposalCount = invalidProposals,
        nonFiniteLogTargetRejections = outOfSupportRejections,
        parameterSummaries = summaries,
        warnings = warnings,
        retainedChain = retained,
      ),
    )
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
