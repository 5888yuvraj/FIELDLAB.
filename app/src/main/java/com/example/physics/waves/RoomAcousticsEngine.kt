package com.example.physics.waves

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/** Environment presets for W55 (`W76`: Echoes). */
enum class EchoEnvironmentPreset(
  val label: String,
  val distanceMeters: Double,
  val reflectionCoeff: Double,
  val tempCelsius: Double,
) {
  ROOM("Living Room (5 m)", 5.0, 0.55, 20.0),
  GYM("Gymnasium (18 m)", 18.0, 0.72, 20.0),
  AUDITORIUM("Hall (40 m)", 40.0, 0.65, 20.0),
  CANYON("Canyon (180 m)", 180.0, 0.80, 15.0),
  SONAR("Underwater Sonar (300 m)", 300.0, 0.85, 20.0),
}

/** Validated parameters for round-trip echo calculation. */
data class EchoParameters(
  val reflectorDistanceMeters: Double = 40.0,
  /** Pressure reflection amplitude factor `r ∈ [0.1, 0.98]`. */
  val reflectionCoefficient: Double = 0.72,
  val airTemperatureCelsius: Double = 20.0,
  /** Human auditory persistence threshold `τ_p` (s), conventionally `0.1 s`. */
  val persistenceSeconds: Double = 0.10,
  /** When true, uses seawater speed (~1500 m/s) for sonar demonstration. */
  val isUnderwaterSonar: Boolean = false,
) {
  init {
    require(reflectorDistanceMeters.isFinite() && reflectorDistanceMeters > 0.0) { "d must be > 0" }
    require(reflectionCoefficient.isFinite() && reflectionCoefficient in 0.05..0.99) { "r must be in 0.05..0.99" }
    require(airTemperatureCelsius.isFinite() && airTemperatureCelsius in -40.0..60.0) { "T out of range" }
    require(persistenceSeconds.isFinite() && persistenceSeconds > 0.0) { "persistence must be > 0" }
  }
}

/** Single reflection peak in a multi-bounce echo train. */
data class EchoBounce(
  val order: Int,
  val arrivalSeconds: Double,
  val relativeAmplitude: Double,
  val levelDropDb: Double,
)

/** Analysis output for W55 (`W76`: Echoes). */
data class EchoAnalysis(
  val soundSpeedMps: Double,
  val roundTripSeconds: Double,
  val minimumDistinctDistanceMeters: Double,
  val isDistinctEcho: Boolean,
  val bounces: List<EchoBounce>,
)

/** Named room presets for W56 (`W77`: Reverberation). */
enum class RoomAcousticPreset(
  val label: String,
  val volumeM3: Double,
  val surfaceAreaM2: Double,
  val meanAbsorption: Double,
) {
  STUDIO("Vocal Booth", 45.0, 80.0, 0.65),
  CLASSROOM("Classroom", 220.0, 240.0, 0.22),
  CONCERT_HALL("Concert Hall", 15_000.0, 4_200.0, 0.30),
  CHURCH("Stone Cathedral", 28_000.0, 6_500.0, 0.10),
  GYMNASIUM("Empty Gym", 4_500.0, 1_800.0, 0.08),
}

/** Validated parameters for Sabine & Eyring reverberation models. */
data class ReverberationParameters(
  val volumeM3: Double = 220.0,
  val surfaceAreaM2: Double = 240.0,
  /** Mean Sabine absorption coefficient `ᾱ ∈ [0.02, 0.98]`. */
  val meanAbsorption: Double = 0.22,
) {
  init {
    require(volumeM3.isFinite() && volumeM3 > 0.0) { "V must be > 0" }
    require(surfaceAreaM2.isFinite() && surfaceAreaM2 > 0.0) { "S must be > 0" }
    require(meanAbsorption.isFinite() && meanAbsorption in 0.02..0.98) { "alpha must be in 0.02..0.98" }
  }
}

/** Analysis readout for W56 (`W77`: Reverberation). */
data class ReverberationAnalysis(
  val totalAbsorptionSabinsM2: Double,
  /** Sabine `RT60 = 0.161 · V / A` (seconds). */
  val rt60SabineSeconds: Double,
  /** Eyring `RT60 = 0.161 · V / (−S · ln(1 − ᾱ))` (seconds). */
  val rt60EyringSeconds: Double,
  /** Suitability label based on standard room-acoustics guidelines. */
  val suitabilityLabel: String,
  /** Relative difference `(Sabine − Eyring)/Eyring` showing Sabine overestimation at high `ᾱ`. */
  val sabineEyringDifferencePercent: Double,
)

/**
 * Pure Kotlin/JVM physics engine shared by W55 (`W76`: Echoes) and W56 (`W77`: Reverberation).
 */
class RoomAcousticsEngine {

  fun soundSpeed(tempCelsius: Double, underwater: Boolean = false): Double {
    return if (underwater) 1480.0 + 3.0 * (tempCelsius - 15.0)
    else 331.3 + 0.606 * tempCelsius
  }

  fun analyzeEcho(params: EchoParameters, bounceCount: Int = 5): EchoAnalysis {
    val c = soundSpeed(params.airTemperatureCelsius, params.isUnderwaterSonar)
    val tRound = (2.0 * params.reflectorDistanceMeters) / c
    val dMin = (c * params.persistenceSeconds) / 2.0
    val distinct = tRound >= params.persistenceSeconds
    val bounces = (1..bounceCount.coerceIn(1, 8)).map { k ->
      val amp = params.reflectionCoefficient.pow(k)
      val dropDb = -20.0 * kotlin.math.log10(amp.coerceAtLeast(1e-9))
      EchoBounce(
        order = k,
        arrivalSeconds = k * tRound,
        relativeAmplitude = amp,
        levelDropDb = dropDb,
      )
    }
    return EchoAnalysis(
      soundSpeedMps = c,
      roundTripSeconds = tRound,
      minimumDistinctDistanceMeters = dMin,
      isDistinctEcho = distinct,
      bounces = bounces,
    )
  }

  fun analyzeReverberation(params: ReverberationParameters): ReverberationAnalysis {
    val v = params.volumeM3
    val s = params.surfaceAreaM2
    val alpha = params.meanAbsorption.coerceIn(0.02, 0.98)
    val sabins = s * alpha
    val rt60Sabine = (SABINE_CONSTANT * v) / sabins
    val eyringDenom = -s * ln((1.0 - alpha).coerceAtLeast(1e-9))
    val rt60Eyring = (SABINE_CONSTANT * v) / eyringDenom
    val diffPct = abs(rt60Sabine - rt60Eyring) / rt60Eyring * 100.0
    val suitability = when {
      rt60Eyring < 0.35 -> "Dry / Studio Speech"
      rt60Eyring < 0.85 -> "Clear Speech / Classroom"
      rt60Eyring < 1.50 -> "Chamber Music"
      rt60Eyring < 2.30 -> "Symphonic Concert Hall"
      else -> "Highly Reverberant / Organ"
    }
    return ReverberationAnalysis(
      totalAbsorptionSabinsM2 = sabins,
      rt60SabineSeconds = rt60Sabine,
      rt60EyringSeconds = rt60Eyring,
      suitabilityLabel = suitability,
      sabineEyringDifferencePercent = diffPct,
    )
  }

  /** Evaluates relative SPL decay `ΔL(t) = −60 · t / RT60` (dB) for decay curve plotting. */
  fun decayDbAt(tSeconds: Double, rt60Seconds: Double): Double {
    if (rt60Seconds <= 0.0) return -60.0
    return (-60.0 * (tSeconds.coerceAtLeast(0.0) / rt60Seconds)).coerceAtLeast(-90.0)
  }

  companion object {
    /** Metric Sabine constant `24 ln(10) / 343 ≈ 0.161 s/m`. */
    const val SABINE_CONSTANT = 0.161
  }
}
