package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/** Threshold damping ratio `ζ = 1 / sqrt(2)` separating nonzero resonance peak from DC maximum. */
val DISPLACEMENT_RESONANCE_ZETA_THRESHOLD: Double = 1.0 / sqrt(2.0)

/** Upper bound on frequency sweep sample count to prevent excessive memory allocation. */
const val MAX_FREQUENCY_SWEEP_SAMPLES = 10_000

private const val MACHINE_EPSILON = 2.220446049250313e-16
private const val NEAR_ZERO_ULP_FACTOR = 4.0

/** Spacing strategy for generated frequency sweeps. */
enum class SweepSpacing {
  LINEAR,
  LOGARITHMIC,
}

/**
 * Validated configuration for a frequency-response sweep over driving angular frequency `ω` (`rad/s`).
 *
 * Units: [minFrequency] and [maxFrequency] in `rad/s`.
 * - Requires finite frequencies with `0 <= minFrequency < maxFrequency`.
 * - Requires `sampleCount` in `2..MAX_FREQUENCY_SWEEP_SAMPLES`.
 * - [SweepSpacing.LOGARITHMIC] additionally requires `minFrequency > 0`.
 */
data class FrequencySweepConfig(
  val minFrequency: Double,
  val maxFrequency: Double,
  val sampleCount: Int,
  val spacing: SweepSpacing = SweepSpacing.LINEAR,
) {
  init {
    require(minFrequency.isFinite() && maxFrequency.isFinite()) {
      "Sweep frequencies must be finite (rad/s), got [$minFrequency, $maxFrequency]"
    }
    require(minFrequency >= 0.0) {
      "minFrequency must be >= 0 rad/s, got $minFrequency"
    }
    if (spacing == SweepSpacing.LOGARITHMIC) {
      require(minFrequency > 0.0) {
        "Logarithmic sweep requires minFrequency > 0 rad/s, got $minFrequency"
      }
    }
    require(maxFrequency > minFrequency) {
      "maxFrequency ($maxFrequency) must be strictly greater than minFrequency ($minFrequency)"
    }
    require(sampleCount in 2..MAX_FREQUENCY_SWEEP_SAMPLES) {
      "sampleCount must be in 2..$MAX_FREQUENCY_SWEEP_SAMPLES, got $sampleCount"
    }
  }
}

/** Single frequency-response sample evaluated at driving angular frequency [angularFrequency] (`rad/s`). */
data class FrequencyResponseSample(
  val angularFrequency: Double,
  val response: SteadyStateResponse,
)

/** Structured classification of analytical displacement resonance for a forced harmonic oscillator. */
sealed interface ResonancePeakResult {
  /** Nonzero displacement-amplitude resonance peak exists (`0 < ζ < 1/√2`, `F₀ > 0`). */
  data class NonzeroPeak(
    val resonanceFrequency: Double,
    val peakAmplitude: Double,
    val phaseLagRadians: Double,
  ) : ResonancePeakResult

  /** Heavily damped system (`ζ ≥ 1/√2`, `F₀ > 0`): displacement amplitude peaks at `ω = 0`. */
  data class MaxAtZeroFrequency(
    val staticAmplitude: Double,
    val phaseLagRadians: Double,
  ) : ResonancePeakResult

  /** Undamped oscillator (`b = 0`, `F₀ > 0`): unbounded amplitude at `ω = ω₀`. */
  data class UndampedUnbounded(
    val naturalFrequency: Double,
  ) : ResonancePeakResult

  /** Zero driving force (`F₀ = 0`): resonance peak amplitude is not meaningful. */
  data class ZeroForce(
    val staticAmplitude: Double = 0.0,
  ) : ResonancePeakResult
}

/** Complete analytical resonance summary for a given oscillator and driving-force amplitude. */
data class ResonanceSummary(
  val naturalFrequency: Double,
  val decayRate: Double,
  val dampingRatio: Double,
  val dampingRegime: DampingRegime,
  val forceAmplitude: Double,
  val staticAmplitude: Double,
  val result: ResonancePeakResult,
)

/**
 * Output of a frequency sweep keeping the theoretical analytical resonance summary strictly
 * separate from the maximum sampled bounded response.
 */
data class FrequencySweepResult(
  val config: FrequencySweepConfig,
  val samples: List<FrequencyResponseSample>,
  val analyticalResonance: ResonanceSummary,
  val sampledMaximum: FrequencyResponseSample?,
  val containsUnboundedSample: Boolean,
)

/**
 * Pure, deterministic frequency-response and resonance analyzer in SI units.
 *
 * Zero Android, AndroidX, or Compose dependencies.
 *
 * Analyzes: `m · d²x/dt² + b · dx/dt + k · x = F₀ cos(ωt)`
 *
 * Reuses [DampedOscillatorParameters] and delegates normal-range steady-state evaluations
 * to Stage 6D's [ForcedOscillatorParameters.steadyStateResponse], while applying:
 * - Machine-precision exact resonance checks for undamped oscillators so nearby frequencies
 *   (e.g., `ω₀ · (1 ± 1e-9)`) are never falsely classified as exact resonance.
 * - Cancellation-free factorization `k - mω² = m(ω₀ - ω)(ω₀ + ω)` near undamped resonance.
 * - Dimensionless scaled evaluation `s = ω₀ / ω` at extreme frequencies to avoid intermediate
 *   overflow from squaring `ω`.
 */
class ResonanceAnalyzer(
  val dampedParameters: DampedOscillatorParameters,
  val forceAmplitude: Double,
) {
  init {
    require(forceAmplitude.isFinite() && forceAmplitude >= 0.0) {
      "forceAmplitude F0 must be finite and >= 0 N, got $forceAmplitude"
    }
    val staticAmp = forceAmplitude / dampedParameters.springConstant
    require(staticAmp.isFinite()) {
      "static amplitude F0 / k must be finite, got $staticAmp"
    }
  }

  /** Natural angular frequency `ω₀ = sqrt(k / m)` (`rad/s`). */
  val omega0: Double get() = dampedParameters.omega0

  /** Exponential decay rate `γ = b / (2m)` (`s⁻¹`). */
  val gamma: Double get() = dampedParameters.gamma

  /** Dimensionless damping ratio `ζ = b / (2 sqrt(k m))`. */
  val dampingRatio: Double get() = dampedParameters.dampingRatio

  /** Static displacement amplitude `F₀ / k` (`m`) at `ω = 0`. */
  val staticAmplitude: Double get() = forceAmplitude / dampedParameters.springConstant

  /**
   * Evaluates steady-state displacement amplitude `A(ω)` and phase lag `δ(ω)` at driving
   * angular frequency [angularFrequency] (`rad/s`).
   *
   * Rejects negative or non-finite frequencies. Never silently returns `NaN` or `Infinity`
   * inside [SteadyStateResponse.Bounded].
   */
  fun evaluateAt(angularFrequency: Double): SteadyStateResponse {
    require(angularFrequency.isFinite() && angularFrequency >= 0.0) {
      "angularFrequency must be finite and >= 0 rad/s, got $angularFrequency"
    }

    if (forceAmplitude == 0.0) {
      return SteadyStateResponse.Bounded(amplitude = 0.0, phaseLagRadians = 0.0)
    }

    val m = dampedParameters.mass
    val k = dampedParameters.springConstant
    val b = dampedParameters.dampingCoefficient
    val w0 = omega0
    val w = angularFrequency

    if (w == 0.0) {
      return SteadyStateResponse.Bounded(amplitude = staticAmplitude, phaseLagRadians = 0.0)
    }

    // Undamped exact vs. near-resonance handling using machine-precision equality (no arbitrary tol).
    if (b == 0.0) {
      val diff = w0 - w
      if (w == w0 || abs(diff) <= NEAR_ZERO_ULP_FACTOR * MACHINE_EPSILON * w0) {
        return SteadyStateResponse.UnboundedResonance(
          "Exact undamped resonance at omega = omega0 has no finite steady-state amplitude."
        )
      }
      val mOmegaSqFinite = (m * w * w).isFinite()
      if (mOmegaSqFinite) {
        val factoredReal = m * diff * (w0 + w)
        if (factoredReal.isFinite() && factoredReal != 0.0) {
          val amp = forceAmplitude / abs(factoredReal)
          if (amp.isFinite()) {
            val delta = if (w < w0) 0.0 else PI
            return SteadyStateResponse.Bounded(amplitude = amp, phaseLagRadians = delta)
          }
          return SteadyStateResponse.UnboundedResonance(
            "Near-resonance amplitude overflows finite Double precision."
          )
        }
      }
      return evaluateScaled(w)
    }

    // For normal damped frequencies within Stage 6D's validated range, reuse Stage 6D directly.
    val mOmegaSq = m * w * w
    val bOmega = b * w
    if (mOmegaSq.isFinite() && bOmega.isFinite()) {
      return ForcedOscillatorParameters(
        dampedParameters = dampedParameters,
        drivingForce = PeriodicDrivingForce(
          amplitude = forceAmplitude,
          angularFrequency = w,
          phaseRadians = 0.0,
        ),
      ).steadyStateResponse()
    }

    // Extreme high-frequency fallback avoiding intermediate overflow from m * omega^2 or b * omega.
    return evaluateScaled(w)
  }

  /** Computes analytical displacement resonance properties independent of any sweep grid. */
  fun analyzeResonance(): ResonanceSummary {
    val result = when {
      forceAmplitude == 0.0 -> ResonancePeakResult.ZeroForce(staticAmplitude = 0.0)

      dampedParameters.dampingCoefficient == 0.0 ->
        ResonancePeakResult.UndampedUnbounded(naturalFrequency = omega0)

      else -> {
        val z = dampingRatio
        val zSq = z * z
        val oneMinusTwoZSq = 1.0 - 2.0 * zSq
        if (!zSq.isFinite() || oneMinusTwoZSq <= NEAR_ZERO_ULP_FACTOR * MACHINE_EPSILON) {
          ResonancePeakResult.MaxAtZeroFrequency(
            staticAmplitude = staticAmplitude,
            phaseLagRadians = 0.0,
          )
        } else {
          val omegaR = omega0 * sqrt(oneMinusTwoZSq)
          val peakDenom = dampedParameters.dampingCoefficient * omega0 * sqrt(1.0 - zSq)
          val peakAmp = if (peakDenom.isFinite() && peakDenom > 0.0) {
            forceAmplitude / peakDenom
          } else {
            // Dimensionless fallback avoiding overflow in b * omega0: A_r = (F0 / k) / (2 ζ sqrt(1 - ζ²))
            staticAmplitude / (2.0 * z * sqrt(1.0 - zSq))
          }
          if (!peakAmp.isFinite()) {
            ResonancePeakResult.UndampedUnbounded(naturalFrequency = omega0)
          } else {
            val phaseLag = atan2(2.0 * z * sqrt(oneMinusTwoZSq), 2.0 * zSq)
            ResonancePeakResult.NonzeroPeak(
              resonanceFrequency = omegaR,
              peakAmplitude = peakAmp,
              phaseLagRadians = phaseLag,
            )
          }
        }
      }
    }

    return ResonanceSummary(
      naturalFrequency = omega0,
      decayRate = gamma,
      dampingRatio = dampingRatio,
      dampingRegime = dampedParameters.regime,
      forceAmplitude = forceAmplitude,
      staticAmplitude = staticAmplitude,
      result = result,
    )
  }

  /**
   * Executes a deterministic, strictly ordered frequency sweep using [config].
   * Keeps analytical resonance metadata separate from the highest bounded sampled point.
   */
  fun sweep(config: FrequencySweepConfig): FrequencySweepResult {
    val n = config.sampleCount
    val minF = config.minFrequency
    val maxF = config.maxFrequency
    val denom = (n - 1).toDouble()

    val samples = ArrayList<FrequencyResponseSample>(n)
    var sampledMax: FrequencyResponseSample? = null
    var sampledMaxAmp = -1.0
    var hasUnbounded = false

    val logMin = if (config.spacing == SweepSpacing.LOGARITHMIC) ln(minF) else 0.0
    val logSpan = if (config.spacing == SweepSpacing.LOGARITHMIC) ln(maxF) - logMin else 0.0
    val linearSpan = maxF - minF

    for (i in 0 until n) {
      val omega = when {
        i == 0 -> minF
        i == n - 1 -> maxF
        config.spacing == SweepSpacing.LINEAR -> minF + linearSpan * (i / denom)
        else -> exp(logMin + logSpan * (i / denom))
      }

      val response = evaluateAt(omega)
      val sample = FrequencyResponseSample(angularFrequency = omega, response = response)
      samples.add(sample)

      when (response) {
        is SteadyStateResponse.Bounded -> {
          if (response.amplitude > sampledMaxAmp) {
            sampledMaxAmp = response.amplitude
            sampledMax = sample
          }
        }
        is SteadyStateResponse.UnboundedResonance -> hasUnbounded = true
      }
    }

    return FrequencySweepResult(
      config = config,
      samples = samples,
      analyticalResonance = analyzeResonance(),
      sampledMaximum = sampledMax,
      containsUnboundedSample = hasUnbounded,
    )
  }

  /**
   * Overflow-safe dimensionless evaluation using `s = ω₀ / ω` when `ω > ω₀` (or `r = ω / ω₀` otherwise).
   */
  private fun evaluateScaled(omega: Double): SteadyStateResponse {
    val w0 = omega0
    val z = dampingRatio
    return if (omega > w0) {
      val s = w0 / omega
      val s2 = s * s
      val realScaled = s2 - 1.0
      val imagScaled = 2.0 * z * s
      val denom = hypot(realScaled, imagScaled)
      if (!denom.isFinite() || denom <= 0.0) {
        return SteadyStateResponse.UnboundedResonance("Scaled response denominator is non-finite or zero.")
      }
      val amp = (staticAmplitude * s2) / denom
      if (!amp.isFinite()) {
        return SteadyStateResponse.UnboundedResonance("Scaled amplitude overflows finite Double precision.")
      }
      // Match sign convention of atan2(bω, k - mω²) = atan2(2ζs, s² - 1).
      val delta = atan2(imagScaled, realScaled)
      SteadyStateResponse.Bounded(amplitude = amp, phaseLagRadians = delta)
    } else {
      val r = omega / w0
      val realScaled = 1.0 - r * r
      val imagScaled = 2.0 * z * r
      val denom = hypot(realScaled, imagScaled)
      if (!denom.isFinite() || denom <= 0.0) {
        return SteadyStateResponse.UnboundedResonance("Scaled response denominator is non-finite or zero.")
      }
      val amp = staticAmplitude / denom
      if (!amp.isFinite()) {
        return SteadyStateResponse.UnboundedResonance("Scaled amplitude overflows finite Double precision.")
      }
      val delta = atan2(imagScaled, realScaled)
      SteadyStateResponse.Bounded(amplitude = amp, phaseLagRadians = delta)
    }
  }
}
