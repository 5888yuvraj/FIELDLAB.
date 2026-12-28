package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow

/** Real-world acoustic exposure & source power presets for W45 — Sound Intensity & Loudness (W65). */
enum class SoundSourcePreset(
  val label: String,
  val shortLabel: String,
  val powerWatts: Double,
  val defaultDistanceM: Double,
) {
  WHISPER("Quiet Whisper", "Whisper", 1.0e-8, 1.0),
  CONVERSATION("Conversation", "Speech", 1.0e-5, 1.0),
  CITY_TRAFFIC("Heavy Traffic", "Traffic", 1.0e-2, 3.0),
  CONCERT_AMP("Stage Speaker", "Concert", 10.0, 4.0),
  JET_ENGINE("Jet Engine", "Jet", 1.0e4, 25.0);
}

/** Validated parameters for W45 — Sound Intensity and Loudness (Curriculum W65). */
data class SoundIntensityParameters(
  val sourcePowerWatts: Double = DEFAULT_POWER_W,
  val distanceMeters: Double = DEFAULT_DISTANCE_M,
  /** Number of identical incoherent sound sources combining by intensity addition. */
  val sourceCount: Int = 1,
) {
  init {
    require(sourcePowerWatts.isFinite() && sourcePowerWatts > 0.0) { "sourcePowerWatts must be > 0" }
    require(distanceMeters.isFinite() && distanceMeters > 0.0) { "distanceMeters must be > 0" }
    require(sourceCount >= 1) { "sourceCount must be >= 1" }
  }

  companion object {
    const val DEFAULT_POWER_W = 1.0e-5
    const val DEFAULT_DISTANCE_M = 1.0
    /** Reference threshold of human hearing at 1 kHz (W/m²). */
    const val I0_THRESHOLD_W_PER_M2 = 1.0e-12
    const val PAIN_THRESHOLD_DB = 130.0
  }
}

/** Complete intensity, dB level, perceived loudness, and multi-source readout. */
data class SoundIntensityAnalysis(
  val singleSourceIntensityWPerM2: Double,
  val totalIntensityWPerM2: Double,
  val singleLevelDb: Double,
  val totalLevelDb: Double,
  val multiSourceGainDb: Double,
  /** Perceived loudness in sones (psychophysical approx `2^((L - 40)/10)` at 1 kHz). */
  val perceivedLoudnessSones: Double,
  /** Perceived loudness ratio relative to a single 60 dB reference (`+10 dB ≈ 2×`). */
  val relativeLoudnessVs60Db: Double,
  val dropPerDoublingDb: Double,
  val intensityAtDoubleDistanceWPerM2: Double,
  val levelAtDoubleDistanceDb: Double,
  val hearingCategory: String,
  val exceedsPainThreshold: Boolean,
)

/**
 * Pure Kotlin/JVM physics engine for W45 — Sound Intensity and Loudness (Curriculum W65).
 *
 * Implements isotropic spherical spreading `I = P / (4π r²)`, decibel intensity level
 * `L_I = 10 log₁₀(I / I₀)`, incoherent source addition, and the approximate psychoacoustic
 * `+10 dB ≈ 2× loudness` scaling law.
 */
class SoundIntensityEngine(
  initialParameters: SoundIntensityParameters = SoundIntensityParameters(),
) {
  var parameters: SoundIntensityParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: SoundIntensityParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun intensityAt(powerWatts: Double, radiusMeters: Double): Double =
    powerWatts / (4.0 * PI * radiusMeters * radiusMeters)

  fun levelDbFromIntensity(intensityWPerM2: Double): Double =
    10.0 * log10((intensityWPerM2 / SoundIntensityParameters.I0_THRESHOLD_W_PER_M2).coerceAtLeast(1e-12))

  fun analyze(): SoundIntensityAnalysis {
    val p = parameters
    val singleI = intensityAt(p.sourcePowerWatts, p.distanceMeters)
    val totalI = singleI * p.sourceCount
    val singleDb = levelDbFromIntensity(singleI)
    val totalDb = levelDbFromIntensity(totalI)
    val gainDb = 10.0 * log10(p.sourceCount.toDouble())
    val doubleI = intensityAt(p.sourcePowerWatts * p.sourceCount, p.distanceMeters * 2.0)
    val doubleDb = levelDbFromIntensity(doubleI)

    // Standard psychoacoustic rule-of-thumb at 1 kHz: 40 dB = 1 sone, +10 dB ≈ 2× loudness.
    val sones = 2.0.pow((totalDb - 40.0) / 10.0)
    val relTo60 = 2.0.pow((totalDb - 60.0) / 10.0)

    val category = when {
      totalDb < 20.0 -> "Near Hearing Threshold"
      totalDb < 45.0 -> "Quiet Room / Whisper"
      totalDb < 70.0 -> "Normal Conversation"
      totalDb < 85.0 -> "Busy Street / Loud"
      totalDb < 110.0 -> "Risk of Hearing Damage"
      totalDb < SoundIntensityParameters.PAIN_THRESHOLD_DB -> "Extreme / Concert Peak"
      else -> "Pain Threshold Exceeded"
    }

    return SoundIntensityAnalysis(
      singleSourceIntensityWPerM2 = singleI,
      totalIntensityWPerM2 = totalI,
      singleLevelDb = singleDb,
      totalLevelDb = totalDb,
      multiSourceGainDb = gainDb,
      perceivedLoudnessSones = sones,
      relativeLoudnessVs60Db = relTo60,
      dropPerDoublingDb = totalDb - doubleDb,
      intensityAtDoubleDistanceWPerM2 = doubleI,
      levelAtDoubleDistanceDb = doubleDb,
      hearingCategory = category,
      exceedsPainThreshold = totalDb >= SoundIntensityParameters.PAIN_THRESHOLD_DB,
    )
  }
}
