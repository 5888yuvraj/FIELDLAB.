package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** Shared operating configuration for W50 (`W71`: Doppler Effect) and W51 (`W72`: Moving Source). */
enum class DopplerMotionMode(
  val label: String,
  val shortLabel: String,
) {
  APPROACHING("Approaching", "Approach"),
  PASSING_ANGLE("Oblique / Radial Angle", "Angle θ"),
  RECEDING("Receding", "Recede"),
}

/** Validated parameters for the shared acoustic Doppler physics engine. */
data class DopplerParameters(
  /** Source emitted frequency `f₀` (Hz). */
  val sourceFrequencyHz: Double = DEFAULT_SOURCE_FREQ_HZ,
  /** Speed of sound `c` in medium (m/s). */
  val soundSpeedMps: Double = DEFAULT_SOUND_SPEED_MPS,
  /** Source speed `v_s >= 0` (m/s). Positive magnitudes; sign set by [motionMode] / angle. */
  val sourceSpeedMps: Double = DEFAULT_SOURCE_SPEED_MPS,
  /** Observer speed `v_o >= 0` (m/s). Used in general Doppler (`W71`). */
  val observerSpeedMps: Double = 0.0,
  /** Motion direction relative to the line connecting source and observer. */
  val motionMode: DopplerMotionMode = DopplerMotionMode.APPROACHING,
  /** Angle `θ` between source velocity and line-of-sight to observer (`0°` = straight toward). */
  val lineOfSightAngleDeg: Double = 0.0,
) {
  init {
    require(sourceFrequencyHz.isFinite() && sourceFrequencyHz > 0.0) { "f0 must be > 0" }
    require(soundSpeedMps.isFinite() && soundSpeedMps > 0.0) { "c must be > 0" }
    require(sourceSpeedMps.isFinite() && sourceSpeedMps >= 0.0) { "v_s must be >= 0" }
    require(observerSpeedMps.isFinite() && observerSpeedMps >= 0.0) { "v_o must be >= 0" }
    require(lineOfSightAngleDeg.isFinite() && lineOfSightAngleDeg in 0.0..180.0) {
      "angleDeg must be in 0..180"
    }
  }

  companion object {
    const val DEFAULT_SOURCE_FREQ_HZ = 440.0
    const val DEFAULT_SOUND_SPEED_MPS = 343.0
    const val DEFAULT_SOURCE_SPEED_MPS = 40.0
  }
}

/** Complete kinematic and acoustic readout for the classical Doppler shift. */
data class DopplerAnalysis(
  val effectiveSourceRadialMps: Double,
  val effectiveObserverRadialMps: Double,
  val sourceMach: Double,
  val observedFrequencyHz: Double,
  val approachFrequencyHz: Double,
  val recedeFrequencyHz: Double,
  val frequencyShiftHz: Double,
  val frequencyRatio: Double,
  /** Asymmetry gap `|f_approach − f₀| − |f₀ − f_recede|` (strictly > 0 when v_s > 0). */
  val approachRecedeAsymmetryHz: Double,
  val emittedWavelengthMeters: Double,
  val frontWavelengthMeters: Double,
  val backWavelengthMeters: Double,
  val isSonicOrSupersonic: Boolean,
)

/**
 * Pure Kotlin/JVM physics engine shared by W50 — Doppler Effect (W71) and
 * W51 — Moving Source & Stationary Observer (W72).
 *
 * Classical acoustic Doppler equation (non-relativistic, stationary medium):
 * `f' = f₀ (c + v_o,r) / (c − v_s,r)`
 * where positive radial components `v_s,r` and `v_o,r` indicate motion toward each other.
 */
class DopplerEffectEngine(
  initialParameters: DopplerParameters = DopplerParameters(),
) {
  var parameters: DopplerParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: DopplerParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun analyze(): DopplerAnalysis {
    val p = parameters
    val c = p.soundSpeedMps
    val f0 = p.sourceFrequencyHz
    val vS = p.sourceSpeedMps
    val vO = p.observerSpeedMps

    val vsRadial = when (p.motionMode) {
      DopplerMotionMode.APPROACHING -> vS
      DopplerMotionMode.RECEDING -> -vS
      DopplerMotionMode.PASSING_ANGLE -> vS * cos(p.lineOfSightAngleDeg * PI / 180.0)
    }
    val voRadial = when (p.motionMode) {
      DopplerMotionMode.APPROACHING -> vO
      DopplerMotionMode.RECEDING -> -vO
      DopplerMotionMode.PASSING_ANGLE -> vO * cos(p.lineOfSightAngleDeg * PI / 180.0)
    }

    val safeDenom = (c - vsRadial).coerceAtLeast(1e-3)
    val fObserved = (f0 * (c + voRadial) / safeDenom).coerceAtLeast(0.0)

    val safeAppDenom = (c - vS).coerceAtLeast(1e-3)
    val fApproach = (f0 * (c + vO) / safeAppDenom).coerceAtLeast(0.0)
    val fRecede = (f0 * (c - vO).coerceAtLeast(0.0) / (c + vS)).coerceAtLeast(0.0)

    val lambda0 = c / f0
    val lambdaFront = ((c - vS) / f0).coerceAtLeast(0.0)
    val lambdaBack = (c + vS) / f0

    val approachShift = abs(fApproach - f0)
    val recedeShift = abs(f0 - fRecede)

    return DopplerAnalysis(
      effectiveSourceRadialMps = vsRadial,
      effectiveObserverRadialMps = voRadial,
      sourceMach = vS / c,
      observedFrequencyHz = fObserved,
      approachFrequencyHz = fApproach,
      recedeFrequencyHz = fRecede,
      frequencyShiftHz = fObserved - f0,
      frequencyRatio = fObserved / f0,
      approachRecedeAsymmetryHz = approachShift - recedeShift,
      emittedWavelengthMeters = lambda0,
      frontWavelengthMeters = lambdaFront,
      backWavelengthMeters = lambdaBack,
      isSonicOrSupersonic = vS >= c * 0.999,
    )
  }

  /**
   * Computes wavefront ring centers and radii in normalized canvas units `[-1, 1]`
   * for visual animation of compressed wavefronts ahead of a moving source.
   */
  fun wavefrontSnapshot(
    ringCount: Int = 7,
    emissionIntervalS: Double = 0.28,
    visualWaveSpeed: Double = 0.42,
    tSeconds: Double = timeSeconds,
  ): Pair<Double, List<Pair<Double, Double>>> {
    val p = parameters
    val mach = (p.sourceSpeedMps / p.soundSpeedMps).coerceIn(0.0, 1.3)
    val vSrcVis = mach * visualWaveSpeed
    val spanCycle = 2.4
    val cycleT = tSeconds % spanCycle
    // Start source on the left so wavefronts sweep across frame cleanly.
    val srcX = -0.55 + vSrcVis * cycleT
    val rings = ArrayList<Pair<Double, Double>>(ringCount)
    val emitStart = 0.0
    var tEmit = emitStart
    while (tEmit <= cycleT && rings.size < 20) {
      val age = cycleT - tEmit
      val cx = -0.55 + vSrcVis * tEmit
      val r = age * visualWaveSpeed
      if (r > 0.01) rings.add(cx to r)
      tEmit += emissionIntervalS
    }
    return srcX to rings.takeLast(ringCount)
  }
}
