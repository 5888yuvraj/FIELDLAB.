package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Validated parameters for W39 — Harmonics (Curriculum W58). */
data class HarmonicsParameters(
  val boundary: StandingBoundaryCondition = StandingBoundaryCondition.FIXED_FIXED,
  val fundamentalHz: Double = DEFAULT_FUNDAMENTAL_HZ,
  /** Relative harmonic weights for harmonics `n = 1..8`. */
  val weights: List<Double> = DEFAULT_WEIGHTS,
) {
  init {
    require(fundamentalHz.isFinite() && fundamentalHz > 0.0) { "fundamentalHz must be > 0" }
    require(weights.size == HARMONIC_COUNT) {
      "weights must contain exactly $HARMONIC_COUNT entries"
    }
    require(weights.all { it.isFinite() && it >= 0.0 }) {
      "All harmonic weights must be finite and >= 0"
    }
  }

  companion object {
    const val HARMONIC_COUNT = 8
    const val DEFAULT_FUNDAMENTAL_HZ = 110.0
    val DEFAULT_WEIGHTS = listOf(1.0, 0.50, 0.33, 0.25, 0.20, 0.17, 0.14, 0.12)
  }
}

/** Describes a single harmonic partial `f_n = n · f₁` and its overtone index. */
data class HarmonicPartial(
  val harmonicNumber: Int,
  val isAllowedByBoundary: Boolean,
  val frequencyHz: Double,
  val requestedWeight: Double,
  val effectiveWeight: Double,
  /** `0` for the fundamental; `1, 2, 3...` counting allowed overtones only; `null` if forbidden. */
  val overtoneIndex: Int?,
  val powerFraction: Double,
)

/** Spectral summary for additive harmonic synthesis. */
data class HarmonicsAnalysis(
  val partials: List<HarmonicPartial>,
  val rmsAmplitude: Double,
  val peakEstimate: Double,
  val fundamentalPowerFraction: Double,
  /** Total harmonic distortion ratio `√(Σ_{n≥2} c_n²) / c₁`, or `null` if `c₁ == 0`. */
  val thdRatio: Double?,
  val spectralCentroidHz: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W39 — Harmonics (Curriculum W58).
 *
 * Models harmonic series `f_n = n f₁`, fundamental vs. overtone numbering, forbidden even
 * harmonics for fixed–free (closed–open) resonators, additive waveform synthesis, and THD.
 */
class HarmonicsEngine(
  initialParameters: HarmonicsParameters = HarmonicsParameters(),
) {
  var parameters: HarmonicsParameters = initialParameters
    private set

  /** Animated normalized fundamental phase in radians (`θ = ω₁ t` for smooth slow-motion display). */
  var phaseRad: Double = 0.0
    private set

  fun updateParameters(next: HarmonicsParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double, displayCyclesPerSecond: Double = 0.5) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    phaseRad = (phaseRad + 2.0 * PI * displayCyclesPerSecond * dtSeconds) % (2.0 * PI)
  }

  fun resetPhase() {
    phaseRad = 0.0
  }

  fun analyze(): HarmonicsAnalysis {
    val p = parameters
    val effective = DoubleArray(HarmonicsParameters.HARMONIC_COUNT)
    var allowedCount = 0
    val overtoneIndices = arrayOfNulls<Int>(HarmonicsParameters.HARMONIC_COUNT)

    for (i in 0 until HarmonicsParameters.HARMONIC_COUNT) {
      val n = i + 1
      val allowed = p.boundary.supportsEvenHarmonics || (n % 2 == 1)
      if (allowed) {
        effective[i] = p.weights[i]
        overtoneIndices[i] = allowedCount // 0 = fundamental, 1 = 1st overtone, ...
        allowedCount++
      } else {
        effective[i] = 0.0
        overtoneIndices[i] = null
      }
    }

    val powerSum = effective.sumOf { it * it }
    val rms = sqrt(0.5 * powerSum)
    val c1 = effective[0]
    val higherPower = powerSum - c1 * c1
    val thd = if (c1 > 1e-9) sqrt(max(0.0, higherPower)) / c1 else null
    val weightSum = effective.sum()
    val centroid = if (weightSum > 1e-9) {
      effective.indices.sumOf { i -> (i + 1) * p.fundamentalHz * effective[i] } / weightSum
    } else {
      0.0
    }

    val partials = (0 until HarmonicsParameters.HARMONIC_COUNT).map { i ->
      val n = i + 1
      val allowed = p.boundary.supportsEvenHarmonics || (n % 2 == 1)
      HarmonicPartial(
        harmonicNumber = n,
        isAllowedByBoundary = allowed,
        frequencyHz = n * p.fundamentalHz,
        requestedWeight = p.weights[i],
        effectiveWeight = effective[i],
        overtoneIndex = overtoneIndices[i],
        powerFraction = if (powerSum > 0.0) (effective[i] * effective[i]) / powerSum else 0.0,
      )
    }

    // Estimate peak amplitude over one fundamental cycle (256 samples).
    var peak = 0.0
    val samples = 256
    for (s in 0 until samples) {
      val theta = 2.0 * PI * s / samples
      peak = max(peak, abs(compositeWaveAt(theta, phaseOffsetRad = 0.0)))
    }

    return HarmonicsAnalysis(
      partials = partials,
      rmsAmplitude = rms,
      peakEstimate = peak,
      fundamentalPowerFraction = if (powerSum > 0.0) (c1 * c1) / powerSum else 0.0,
      thdRatio = thd,
      spectralCentroidHz = centroid,
    )
  }

  /** Instantaneous displacement of one harmonic `n ∈ 1..8` at angle `thetaRad`. */
  fun harmonicWaveAt(harmonicNumber: Int, thetaRad: Double, phaseOffsetRad: Double = phaseRad): Double {
    val p = parameters
    val allowed = p.boundary.supportsEvenHarmonics || (harmonicNumber % 2 == 1)
    if (!allowed) return 0.0
    return p.weights[harmonicNumber - 1] * sin(harmonicNumber * (thetaRad - phaseOffsetRad))
  }

  /** Composite additive waveform `y(θ) = Σ c_n sin(n (θ − φ))` over allowed harmonics. */
  fun compositeWaveAt(thetaRad: Double, phaseOffsetRad: Double = phaseRad): Double {
    var sum = 0.0
    for (n in 1..HarmonicsParameters.HARMONIC_COUNT) {
      sum += harmonicWaveAt(n, thetaRad, phaseOffsetRad)
    }
    return sum
  }
}
