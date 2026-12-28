package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.pow
import kotlin.math.sqrt

/** Flight regime classification for W54 (`W75`: Sonic Boom). */
enum class MachRegime(val label: String) {
  SUBSONIC("Subsonic (M < 1)"),
  TRANSONIC("Mach Barrier (M ≈ 1)"),
  SUPERSONIC("Supersonic (M > 1)"),
}

/** Named speed presets for the Sonic Boom simulation. */
enum class SonicBoomPreset(val label: String, val mach: Double, val altitudeMeters: Double) {
  AIRLINER("Airliner M0.85", 0.85, 10_000.0),
  MACH_ONE("Barrier M1.00", 1.00, 3_000.0),
  FIGHTER("Fighter M1.40", 1.40, 3_000.0),
  CONCORDE("SST M2.02", 2.02, 12_000.0),
  SR71("High Mach M3.2", 3.20, 15_000.0),
}

/** Validated parameters for supersonic Mach-cone kinematics. */
data class SonicBoomParameters(
  val machNumber: Double = 1.40,
  val soundSpeedMps: Double = 340.0,
  val altitudeMeters: Double = 3_000.0,
) {
  init {
    require(machNumber.isFinite() && machNumber in 0.1..4.5) { "Mach must be in 0.1..4.5" }
    require(soundSpeedMps.isFinite() && soundSpeedMps > 0.0) { "c must be > 0" }
    require(altitudeMeters.isFinite() && altitudeMeters > 0.0) { "altitude must be > 0" }
  }
}

/** Complete analytical readout for the Mach cone and sonic boom arrival. */
data class SonicBoomAnalysis(
  val machNumber: Double,
  val regime: MachRegime,
  val sourceSpeedMps: Double,
  /** Mach cone half-angle `α = arcsin(1/M)` in degrees; null when subsonic (`M < 1`). */
  val machHalfAngleDeg: Double?,
  /** Horizontal distance `x_lag = h √(M² − 1)` aircraft has passed overhead before boom hits ground. */
  val groundLagDistanceMeters: Double?,
  /** Time delay `Δt = h √(M² − 1) / v_s` after overhead pass before boom arrives. */
  val boomDelaySeconds: Double?,
  /** Approximate peak overpressure trend factor relative to M=1.2 reference (qualitative N-wave scale). */
  val relativeBoomStrength: Double,
  val hasMachCone: Boolean,
)

/**
 * Pure Kotlin/JVM physics engine for W54 — Sonic Boom (`W75`).
 *
 * Models Huygens spherical wavefront envelopes for a source moving at speed `v_s = M·c`.
 * When `M > 1`, the constructive tangent envelope forms a Mach cone of half-angle `sin(α) = c/v_s = 1/M`.
 */
class SonicBoomEngine(
  initialParameters: SonicBoomParameters = SonicBoomParameters(),
) {
  var parameters: SonicBoomParameters = initialParameters
    private set

  var timeSeconds: Double = 1.2
    private set

  fun updateParameters(next: SonicBoomParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun analyze(): SonicBoomAnalysis {
    val p = parameters
    val m = p.machNumber
    val c = p.soundSpeedMps
    val vS = m * c
    val regime = when {
      m < 0.97 -> MachRegime.SUBSONIC
      m <= 1.03 -> MachRegime.TRANSONIC
      else -> MachRegime.SUPERSONIC
    }
    val hasCone = m > 1.0
    val halfAngleDeg = if (hasCone) asin((1.0 / m).coerceIn(0.0, 1.0)) * 180.0 / PI else null
    val lagMeters = if (hasCone) p.altitudeMeters * sqrt(m * m - 1.0) else null
    val delaySeconds = if (hasCone && lagMeters != null) lagMeters / vS else null
    // Qualitative Whitham-inspired boom strength scaling ~ (M² - 1)^(1/8) * (3000/h)^(3/4) for display.
    val strength = if (m <= 1.0) {
      0.0
    } else {
      val mFactor = (m * m - 1.0).coerceAtLeast(0.01).pow(0.125)
      val hFactor = (3000.0 / p.altitudeMeters.coerceAtLeast(500.0)).pow(0.75)
      (mFactor * hFactor).coerceIn(0.1, 4.0)
    }

    return SonicBoomAnalysis(
      machNumber = m,
      regime = regime,
      sourceSpeedMps = vS,
      machHalfAngleDeg = halfAngleDeg,
      groundLagDistanceMeters = lagMeters,
      boomDelaySeconds = delaySeconds,
      relativeBoomStrength = strength,
      hasMachCone = hasCone,
    )
  }

  /**
   * Computes normalized wavefront rings `(cx, radius)` and current nose position `srcX`
   * in `[-1, 1]` coordinates so the Mach cone tangent lines pass cleanly through the nose.
   */
  fun wavefrontEnvelopeSnapshot(
    ringCount: Int = 9,
    emissionIntervalS: Double = 0.22,
    visualWaveSpeed: Double = 0.34,
    tSeconds: Double = timeSeconds,
  ): Pair<Double, List<Pair<Double, Double>>> {
    val m = parameters.machNumber
    val vSrcVis = m * visualWaveSpeed
    // Wrap cycle cleanly based on speed so the aircraft traverses the frame comfortably.
    val travelSpan = 1.65
    val cycleDur = (travelSpan / vSrcVis.coerceAtLeast(0.08)).coerceIn(0.9, 5.5)
    val t = tSeconds % cycleDur
    val startX = -0.82
    val srcX = startX + vSrcVis * t
    val rings = ArrayList<Pair<Double, Double>>(ringCount)
    var tEmit = 0.0
    while (tEmit <= t && rings.size < 24) {
      val age = t - tEmit
      val cx = startX + vSrcVis * tEmit
      val r = age * visualWaveSpeed
      if (r > 0.008) rings.add(cx to r)
      tEmit += emissionIntervalS
    }
    return srcX to rings.takeLast(ringCount)
  }

  /** Computes normalized N-wave pressure signature sample `p(u)` for `u ∈ [−1, 1]`. */
  fun nWavePressure(u: Double): Double {
    val x = u.coerceIn(-1.0, 1.0)
    return when {
      x < -0.55 -> 0.0
      x < -0.50 -> (x + 0.55) / 0.05 // Bow shock sharp rise
      x <= 0.50 -> -2.0 * x // Linear expansion ramp from +1 to -1
      x <= 0.55 -> -1.0 + (x - 0.50) / 0.05 // Tail shock recovery
      else -> 0.0
    }
  }
}
