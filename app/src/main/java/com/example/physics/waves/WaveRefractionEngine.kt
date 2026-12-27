package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Regime classifying whether the incident wave refracts, grazes at critical angle, or undergoes TIR. */
enum class RefractionRegime(val label: String) {
  REFRACTED("Refracted"),
  CRITICAL("Critical (θ₂ = 90°)"),
  TOTAL_INTERNAL_REFLECTION("Total Internal Reflection"),
}

/** Qualitative bending outcome measured relative to the boundary normal. */
enum class RefractionBendingDirection(val label: String) {
  NONE_NORMAL_INCIDENCE("Normal incidence (no bend)"),
  NONE_MATCHED_SPEED("Matched speeds (no bend)"),
  TOWARD_NORMAL("Bends toward normal (v₂ < v₁)"),
  AWAY_FROM_NORMAL("Bends away from normal (v₂ > v₁)"),
  CRITICAL_GRAZING("Critical angle (grazes boundary)"),
  TOTAL_INTERNAL_REFLECTION("TIR (no transmitted ray)"),
}

/**
 * Validated SI parameters for W31 — Refraction of Waves (Curriculum W49).
 *
 * Geometry convention:
 * - Stationary planar boundary along `y = 0` separating Medium 1 (`y < 0`) and Medium 2 (`y > 0`).
 * - Boundary normal lies along the `y` axis; all angles (`θ₁`, `θ₂`, `θ_r`) are measured from this normal.
 * - Frequency `f` is strictly conserved across the stationary boundary (`f₁ = f₂ = f`).
 * - Wavelength adjusts proportionally to wave speed (`λ₁ = v₁ / f`, `λ₂ = v₂ / f`).
 * - Snell's law: `sin(θ₁) / v₁ = sin(θ₂) / v₂`.
 */
data class WaveRefractionParameters(
  /** Wave propagation speed in Medium 1 `v₁` (m/s). */
  val speed1MPerS: Double = DEFAULT_SPEED_1_M_S,
  /** Wave propagation speed in Medium 2 `v₂` (m/s). */
  val speed2MPerS: Double = DEFAULT_SPEED_2_M_S,
  /** Conserved wave frequency `f` (Hz) across both media. */
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  /** Incident angle `θ₁` measured from the boundary normal (degrees, `[0, 89.9]`). */
  val incidentAngleDeg: Double = DEFAULT_INCIDENT_ANGLE_DEG,
) {
  init {
    require(speed1MPerS.isFinite() && speed1MPerS > 0.0) {
      "speed1MPerS must be finite and > 0 m/s, got $speed1MPerS"
    }
    require(speed2MPerS.isFinite() && speed2MPerS > 0.0) {
      "speed2MPerS must be finite and > 0 m/s, got $speed2MPerS"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "frequencyHz must be finite and > 0 Hz, got $frequencyHz"
    }
    require(incidentAngleDeg.isFinite() && incidentAngleDeg >= 0.0 && incidentAngleDeg <= MAX_INCIDENT_ANGLE_DEG) {
      "incidentAngleDeg must be in [0, $MAX_INCIDENT_ANGLE_DEG], got $incidentAngleDeg"
    }
  }

  /** Angular frequency `ω = 2πf` (rad/s), identical in both media. */
  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz

  /** Wavelength in Medium 1: `λ₁ = v₁ / f` (m). */
  val wavelength1M: Double get() = speed1MPerS / frequencyHz

  /** Wavelength in Medium 2: `λ₂ = v₂ / f` (m). */
  val wavelength2M: Double get() = speed2MPerS / frequencyHz

  /** Ratio `λ₂ / λ₁ = v₂ / v₁`. */
  val wavelengthRatio: Double get() = wavelength2M / wavelength1M

  /** Relative refractive index `n₂₁ = n₂ / n₁ = v₁ / v₂`. */
  val relativeIndexN21: Double get() = speed1MPerS / speed2MPerS

  /** Wave number in Medium 1: `k₁ = 2π / λ₁ = ω / v₁` (rad/m). */
  val waveNumber1: Double get() = angularFrequencyRadPerS / speed1MPerS

  /** Wave number in Medium 2: `k₂ = 2π / λ₂ = ω / v₂` (rad/m). */
  val waveNumber2: Double get() = angularFrequencyRadPerS / speed2MPerS

  /** Incident angle `θ₁` in radians. */
  val incidentAngleRad: Double get() = incidentAngleDeg * PI / 180.0

  /** Specular reflected angle `θ_r = θ₁` (deg), always measured from the boundary normal. */
  val reflectedAngleDeg: Double get() = incidentAngleDeg

  /** Raw Snell quantity `sin(θ₂) = (v₂ / v₁) sin(θ₁)`. Exceeds `1` during total internal reflection. */
  val rawSinTheta2: Double get() = (speed2MPerS / speed1MPerS) * sin(incidentAngleRad)

  /** True when the wave travels from a slower medium into a faster medium (`v₂ > v₁`), enabling a critical angle. */
  val hasCriticalAngle: Boolean get() = speed2MPerS > speed1MPerS + SPEED_MATCH_EPS

  /** Critical angle `θ_c = arcsin(v₁ / v₂)` (rad), or `null` when `v₂ ≤ v₁`. */
  val criticalAngleRad: Double?
    get() = if (hasCriticalAngle) asin((speed1MPerS / speed2MPerS).coerceIn(0.0, 1.0)) else null

  /** Critical angle `θ_c` in degrees, or `null` when `v₂ ≤ v₁`. */
  val criticalAngleDeg: Double?
    get() = criticalAngleRad?.let { it * 180.0 / PI }

  /** Classification of the refraction / critical / TIR regime. */
  val regime: RefractionRegime
    get() = when {
      hasCriticalAngle && rawSinTheta2 > 1.0 + CRITICAL_SIN_TOL -> RefractionRegime.TOTAL_INTERNAL_REFLECTION
      hasCriticalAngle && abs(rawSinTheta2 - 1.0) <= CRITICAL_SIN_TOL -> RefractionRegime.CRITICAL
      else -> RefractionRegime.REFRACTED
    }

  /** Refracted angle `θ₂` in radians measured from the normal, or `null` during TIR. */
  val refractedAngleRad: Double?
    get() = when (regime) {
      RefractionRegime.TOTAL_INTERNAL_REFLECTION -> null
      RefractionRegime.CRITICAL -> PI * 0.5
      RefractionRegime.REFRACTED -> asin(rawSinTheta2.coerceIn(-1.0, 1.0))
    }

  /** Refracted angle `θ₂` in degrees measured from the normal, or `null` during TIR. */
  val refractedAngleDeg: Double?
    get() = refractedAngleRad?.let { it * 180.0 / PI }

  /** Signed angle change `Δθ = θ₂ − θ₁` (deg), negative when bending toward normal, positive when away. */
  val deflectionDeg: Double?
    get() = refractedAngleDeg?.let { it - incidentAngleDeg }

  /** Qualitative bending direction description. */
  val bendingDirection: RefractionBendingDirection
    get() = when {
      regime == RefractionRegime.TOTAL_INTERNAL_REFLECTION -> RefractionBendingDirection.TOTAL_INTERNAL_REFLECTION
      regime == RefractionRegime.CRITICAL -> RefractionBendingDirection.CRITICAL_GRAZING
      abs(incidentAngleDeg) < 1e-6 -> RefractionBendingDirection.NONE_NORMAL_INCIDENCE
      abs(speed1MPerS - speed2MPerS) <= SPEED_MATCH_EPS -> RefractionBendingDirection.NONE_MATCHED_SPEED
      speed2MPerS < speed1MPerS -> RefractionBendingDirection.TOWARD_NORMAL
      else -> RefractionBendingDirection.AWAY_FROM_NORMAL
    }

  /** Shared tangential wave-number component `k_x = k₁ sin(θ₁) = k₂ sin(θ₂)` (rad/m) ensuring phase continuity. */
  val tangentialWaveNumber: Double get() = waveNumber1 * sin(incidentAngleRad)

  /**
   * Common wavefront spacing along the boundary `Δx = λ₁ / sin(θ₁) = λ₂ / sin(θ₂)` (m),
   * or `null` at normal incidence where crests arrive parallel to the entire boundary simultaneously.
   */
  val boundaryCrestSpacingM: Double?
    get() {
      val s = sin(incidentAngleRad)
      return if (s > 1e-6) wavelength1M / s else null
    }

  /** Normal component of wave number in Medium 1 (`k_{1y} = k₁ cos(θ₁)`). */
  val normalWaveNumber1: Double get() = waveNumber1 * cos(incidentAngleRad)

  /** Normal component of wave number in Medium 2 (`k_{2y} = k₂ cos(θ₂)`), or `null` during TIR. */
  val normalWaveNumber2: Double?
    get() = refractedAngleRad?.let { waveNumber2 * cos(it) }

  /**
   * Evanescent field decay constant `κ = √(k_x² − k₂²)` (1/m) during TIR,
   * representing a localized non-propagating disturbance along `y > 0`, or `null` when propagating.
   */
  val evanescentDecayConstantPerM: Double?
    get() {
      if (regime != RefractionRegime.TOTAL_INTERNAL_REFLECTION) return null
      val diff = tangentialWaveNumber * tangentialWaveNumber - waveNumber2 * waveNumber2
      return if (diff > 0.0) sqrt(diff) else 0.0
    }

  /** Snell invariant `sin(θ₁) / v₁` (s/m). */
  val snellInvariantMedium1: Double get() = sin(incidentAngleRad) / speed1MPerS

  /** Snell invariant `sin(θ₂) / v₂` (s/m), or `null` during TIR. */
  val snellInvariantMedium2: Double?
    get() = refractedAngleRad?.let { sin(it) / speed2MPerS }

  companion object {
    const val DEFAULT_SPEED_1_M_S = 3.0
    const val DEFAULT_SPEED_2_M_S = 1.8
    const val DEFAULT_FREQUENCY_HZ = 1.0
    const val DEFAULT_INCIDENT_ANGLE_DEG = 45.0
    const val MAX_INCIDENT_ANGLE_DEG = 89.9
    private const val SPEED_MATCH_EPS = 1e-6
    private const val CRITICAL_SIN_TOL = 1e-4

    /** Fast-to-slow boundary: wave slows down and bends toward the normal. */
    fun towardNormal(): WaveRefractionParameters = WaveRefractionParameters(
      speed1MPerS = 3.0,
      speed2MPerS = 1.8,
      frequencyHz = 1.0,
      incidentAngleDeg = 45.0,
    )

    /** Slow-to-fast boundary below critical angle: wave speeds up and bends away from normal. */
    fun awayFromNormal(): WaveRefractionParameters = WaveRefractionParameters(
      speed1MPerS = 1.8,
      speed2MPerS = 2.7,
      frequencyHz = 1.0,
      incidentAngleDeg = 30.0,
    )

    /** Perpendicular arrival (`θ₁ = 0°`): no bending, but wavelength changes with speed (`λ₂ = v₂/f`). */
    fun normalIncidence(): WaveRefractionParameters = WaveRefractionParameters(
      speed1MPerS = 3.0,
      speed2MPerS = 1.5,
      frequencyHz = 1.0,
      incidentAngleDeg = 0.0,
    )

    /** Exact critical-angle condition: `v₁ = 1.5, v₂ = 3.0 -> θ_c = arcsin(0.5) = 30.0°, θ₂ = 90°`. */
    fun criticalAngle(): WaveRefractionParameters = WaveRefractionParameters(
      speed1MPerS = 1.5,
      speed2MPerS = 3.0,
      frequencyHz = 1.0,
      incidentAngleDeg = 30.0,
    )

    /** Supercritical incidence (`θ₁ = 50° > θ_c = 30°`): complete total internal reflection. */
    fun totalInternalReflection(): WaveRefractionParameters = WaveRefractionParameters(
      speed1MPerS = 1.5,
      speed2MPerS = 3.0,
      frequencyHz = 1.0,
      incidentAngleDeg = 50.0,
    )

    /** Matched media (`v₁ = v₂`): straight propagation with unchanged wavelength. */
    fun matchedMedia(): WaveRefractionParameters = WaveRefractionParameters(
      speed1MPerS = 2.4,
      speed2MPerS = 2.4,
      frequencyHz = 1.0,
      incidentAngleDeg = 40.0,
    )
  }
}

/**
 * Pure Kotlin/JVM analytical wave refraction engine for W31 (Curriculum W49).
 */
class WaveRefractionEngine(
  initialParameters: WaveRefractionParameters = WaveRefractionParameters.towardNormal(),
) {
  var parameters: WaveRefractionParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: WaveRefractionParameters, resetTime: Boolean = false) {
    parameters = newParameters
    if (resetTime) timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Instantaneous phase `φ₁(x, y, t) = k_x x + k_{1y} y − ω t` of the incident wave in Medium 1 (`y ≤ 0`). */
  fun incidentPhaseAt(xM: Double, yM: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    return p.tangentialWaveNumber * xM + p.normalWaveNumber1 * yM - p.angularFrequencyRadPerS * tSeconds
  }

  /** Instantaneous phase `φ_r(x, y, t) = k_x x − k_{1y} y − ω t` of the reflected wave in Medium 1 (`y ≤ 0`). */
  fun reflectedPhaseAt(xM: Double, yM: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    return p.tangentialWaveNumber * xM - p.normalWaveNumber1 * yM - p.angularFrequencyRadPerS * tSeconds
  }

  /**
   * Instantaneous phase `φ₂(x, y, t) = k_x x + k_{2y} y − ω t` of the refracted wave in Medium 2 (`y ≥ 0`),
   * or `null` during total internal reflection.
   */
  fun refractedPhaseAt(xM: Double, yM: Double, tSeconds: Double = timeSeconds): Double? {
    val p = parameters
    val k2y = p.normalWaveNumber2 ?: return null
    return p.tangentialWaveNumber * xM + k2y * yM - p.angularFrequencyRadPerS * tSeconds
  }

  /**
   * Evaluates `|φ₁(x, 0, t) − φ₂(x, 0, t)|` along the boundary `y = 0` to verify phase continuity.
   * Returns `null` during total internal reflection where no propagating refracted wave exists.
   */
  fun boundaryPhaseContinuityResidual(xM: Double, tSeconds: Double = timeSeconds): Double? {
    val phi2 = refractedPhaseAt(xM, 0.0, tSeconds) ?: return null
    val phi1 = incidentPhaseAt(xM, 0.0, tSeconds)
    return abs(phi1 - phi2)
  }

  /** Normalized incident wave displacement `cos(φ₁)` at `(xM, yM)`. */
  fun incidentWaveValueAt(xM: Double, yM: Double, tSeconds: Double = timeSeconds): Double =
    cos(incidentPhaseAt(xM, yM, tSeconds))

  /** Normalized refracted wave displacement `cos(φ₂)` at `(xM, yM)`, or `0.0` during TIR. */
  fun refractedWaveValueAt(xM: Double, yM: Double, tSeconds: Double = timeSeconds): Double =
    refractedPhaseAt(xM, yM, tSeconds)?.let { cos(it) } ?: 0.0
}
