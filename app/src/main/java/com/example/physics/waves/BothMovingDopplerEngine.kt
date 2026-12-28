package com.example.physics.waves

import kotlin.math.abs

/** Relative line-of-sight direction configuration for W53 (`W74`: Both Source & Observer Moving). */
enum class RelativeDopplerCase(
  val label: String,
  val shortLabel: String,
  val sourceTowardObserverSign: Double,
  val observerTowardSourceSign: Double,
) {
  HEAD_ON("Head-On Approach", "Head-On", 1.0, 1.0),
  SEPARATING("Moving Apart", "Apart", -1.0, -1.0),
  SOURCE_CHASING("Source Chasing Observer", "Src Chase", 1.0, -1.0),
  OBSERVER_CHASING("Observer Chasing Source", "Obs Chase", -1.0, 1.0),
}

/** Validated parameters for general collinear two-body acoustic Doppler (`W74`). */
data class BothMovingDopplerParameters(
  val sourceFrequencyHz: Double = 440.0,
  val soundSpeedMps: Double = 343.0,
  val sourceSpeedMps: Double = 50.0,
  val observerSpeedMps: Double = 30.0,
  val motionCase: RelativeDopplerCase = RelativeDopplerCase.HEAD_ON,
) {
  init {
    require(sourceFrequencyHz.isFinite() && sourceFrequencyHz > 0.0) { "f0 must be > 0" }
    require(soundSpeedMps.isFinite() && soundSpeedMps > 0.0) { "c must be > 0" }
    require(sourceSpeedMps.isFinite() && sourceSpeedMps >= 0.0) { "v_s must be >= 0" }
    require(observerSpeedMps.isFinite() && observerSpeedMps >= 0.0) { "v_o must be >= 0" }
  }
}

/** Output comparing active two-body motion against swapped-frame speeds to prove medium dependence. */
data class BothMovingDopplerAnalysis(
  val signedSourceMps: Double,
  val signedObserverMps: Double,
  val observedFrequencyHz: Double,
  val swappedSpeedFrequencyHz: Double,
  val frameAsymmetryHz: Double,
  val frequencyShiftHz: Double,
  val frequencyRatio: Double,
  val sourceOnlyFrequencyHz: Double,
  val observerOnlyFrequencyHz: Double,
  val wavelengthInDirectionMeters: Double,
  val emittedWavelengthMeters: Double,
  val relativeSpeedMps: Double,
  val isSonicOrSupersonic: Boolean,
)

/**
 * Pure Kotlin/JVM engine for W53 — Sources and Observers Both Moving (`W74`).
 *
 * Classical acoustic formula in a stationary medium:
 * `f' = f₀ · (c + s_o v_o) / (c − s_s v_s)`
 * where `s_s, s_o ∈ {+1, −1}` are positive when moving toward the partner.
 * Demonstrates explicitly that acoustic Doppler depends on velocities relative to the medium
 * (swapping `v_s` and `v_o` does NOT preserve `f'`).
 */
class BothMovingDopplerEngine(
  initialParameters: BothMovingDopplerParameters = BothMovingDopplerParameters(),
) {
  var parameters: BothMovingDopplerParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: BothMovingDopplerParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun analyze(): BothMovingDopplerAnalysis {
    val p = parameters
    val c = p.soundSpeedMps
    val f0 = p.sourceFrequencyHz
    val sS = p.motionCase.sourceTowardObserverSign
    val sO = p.motionCase.observerTowardSourceSign

    val vS = sS * p.sourceSpeedMps
    val vO = sO * p.observerSpeedMps

    val fObserved = computeDoppler(f0, c, vS, vO)
    // Swap speed magnitudes while keeping each body's direction flag.
    val fSwapped = computeDoppler(f0, c, sS * p.observerSpeedMps, sO * p.sourceSpeedMps)
    val fSourceOnly = computeDoppler(f0, c, vS, 0.0)
    val fObserverOnly = computeDoppler(f0, c, 0.0, vO)

    val lambda0 = c / f0
    val lambdaDir = ((c - vS) / f0).coerceAtLeast(0.0)

    return BothMovingDopplerAnalysis(
      signedSourceMps = vS,
      signedObserverMps = vO,
      observedFrequencyHz = fObserved,
      swappedSpeedFrequencyHz = fSwapped,
      frameAsymmetryHz = abs(fObserved - fSwapped),
      frequencyShiftHz = fObserved - f0,
      frequencyRatio = fObserved / f0,
      sourceOnlyFrequencyHz = fSourceOnly,
      observerOnlyFrequencyHz = fObserverOnly,
      wavelengthInDirectionMeters = lambdaDir,
      emittedWavelengthMeters = lambda0,
      relativeSpeedMps = vS + vO,
      isSonicOrSupersonic = vS >= c * 0.999,
    )
  }

  private fun computeDoppler(f0: Double, c: Double, vSToward: Double, vOToward: Double): Double {
    val denom = (c - vSToward).coerceAtLeast(1e-3)
    val num = (c + vOToward).coerceAtLeast(0.0)
    return (f0 * num / denom).coerceAtLeast(0.0)
  }

  /** Normalized positions (sourceX, observerX, wavefront rings) for visual rendering. */
  fun snapshot(
    ringCount: Int = 7,
    emissionIntervalS: Double = 0.28,
    visualWaveSpeed: Double = 0.36,
    tSeconds: Double = timeSeconds,
  ): Triple<Double, Double, List<Pair<Double, Double>>> {
    val p = parameters
    val cycle = 2.6
    val t = tSeconds % cycle
    val mS = (p.sourceSpeedMps / p.soundSpeedMps).coerceIn(0.0, 0.92)
    val mO = (p.observerSpeedMps / p.soundSpeedMps).coerceIn(0.0, 0.75)

    // Place source on left-ish, observer on right-ish; move along axis according to case.
    val vSVis = when (p.motionCase) {
      RelativeDopplerCase.HEAD_ON, RelativeDopplerCase.SOURCE_CHASING -> mS * visualWaveSpeed
      RelativeDopplerCase.SEPARATING, RelativeDopplerCase.OBSERVER_CHASING -> -mS * visualWaveSpeed
    }
    val vOVis = when (p.motionCase) {
      RelativeDopplerCase.HEAD_ON, RelativeDopplerCase.OBSERVER_CHASING -> -mO * visualWaveSpeed
      RelativeDopplerCase.SEPARATING, RelativeDopplerCase.SOURCE_CHASING -> mO * visualWaveSpeed
    }

    val src0 = when (p.motionCase) {
      RelativeDopplerCase.HEAD_ON -> -0.58
      RelativeDopplerCase.SEPARATING -> -0.18
      RelativeDopplerCase.SOURCE_CHASING -> -0.68
      RelativeDopplerCase.OBSERVER_CHASING -> -0.10
    }
    val obs0 = when (p.motionCase) {
      RelativeDopplerCase.HEAD_ON -> 0.58
      RelativeDopplerCase.SEPARATING -> 0.18
      RelativeDopplerCase.SOURCE_CHASING -> 0.20
      RelativeDopplerCase.OBSERVER_CHASING -> 0.68
    }

    val srcX = (src0 + vSVis * t).coerceIn(-0.92, 0.92)
    val obsX = (obs0 + vOVis * t).coerceIn(-0.92, 0.92)

    val rings = ArrayList<Pair<Double, Double>>(ringCount)
    var tEmit = 0.0
    while (tEmit <= t && rings.size < 20) {
      val age = t - tEmit
      val cx = (src0 + vSVis * tEmit).coerceIn(-0.92, 0.92)
      val r = age * visualWaveSpeed
      if (r > 0.01) rings.add(cx to r)
      tEmit += emissionIntervalS
    }
    return Triple(srcX, obsX, rings.takeLast(ringCount))
  }
}
