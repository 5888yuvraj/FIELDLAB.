package com.example.physics.waves

import kotlin.math.log10
import kotlin.math.pow

/** Whether a decibel ratio compares power/intensity (10 log₁₀) or field/amplitude (20 log₁₀). */
enum class DecibelQuantityKind(
  val label: String,
  val shortLabel: String,
  val factor: Double,
  val formula: String,
  val unitLabel: String,
) {
  POWER_INTENSITY(
    label = "Power / Intensity",
    shortLabel = "10 log₁₀ (I, P)",
    factor = 10.0,
    formula = "L = 10 log₁₀(I / I_ref)",
    unitLabel = "dB SIL",
  ),
  FIELD_AMPLITUDE(
    label = "Pressure / Amplitude",
    shortLabel = "20 log₁₀ (p, A)",
    factor = 20.0,
    formula = "L = 20 log₁₀(p / p_ref)",
    unitLabel = "dB SPL",
  );
}

/** Validated parameters for W47 — Decibel Scale (Curriculum W67). */
data class DecibelScaleParameters(
  val kind: DecibelQuantityKind = DecibelQuantityKind.POWER_INTENSITY,
  /** Decibel value `L` in `[-40, +140] dB`. */
  val levelDb: Double = DEFAULT_LEVEL_DB,
  /** Secondary incoherent source level `L₂` for logarithmic sum demonstration. */
  val secondaryLevelDb: Double = DEFAULT_SECONDARY_DB,
) {
  init {
    require(levelDb.isFinite() && levelDb in -40.0..140.0) { "levelDb must be in -40..140" }
    require(secondaryLevelDb.isFinite() && secondaryLevelDb in -40.0..140.0) {
      "secondaryLevelDb must be in -40..140"
    }
  }

  companion object {
    const val DEFAULT_LEVEL_DB = 60.0
    const val DEFAULT_SECONDARY_DB = 60.0
  }
}

/** Landmark point on the acoustic decibel reference ladder. */
data class DecibelLandmark(
  val label: String,
  val levelDb: Double,
)

/** Computed bidirectional decibel analysis. */
data class DecibelScaleAnalysis(
  val levelDb: Double,
  val primaryRatio: Double,
  val equivalentPowerRatio: Double,
  val equivalentAmplitudeRatio: Double,
  val combinedIncoherentDb: Double,
  val additionGainOverMaxDb: Double,
  val maxInputDb: Double,
  val nearestLandmark: DecibelLandmark,
  val stepPlus10DbPowerFactor: Double,
  val stepPlus20DbAmplitudeFactor: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W47 — Decibel Scale (Curriculum W67).
 *
 * Teaches the logarithmic decibel scale across both power/intensity (`10 log₁₀`)
 * and field/amplitude (`20 log₁₀`) quantities, exact ratio conversions, and
 * incoherent logarithmic addition `L_tot = 10 log₁₀(10^(L₁/10) + 10^(L₂/10))`.
 */
class DecibelScaleEngine(
  initialParameters: DecibelScaleParameters = DecibelScaleParameters(),
) {
  var parameters: DecibelScaleParameters = initialParameters
    private set

  fun updateParameters(next: DecibelScaleParameters) {
    parameters = next
  }

  fun ratioFromDb(db: Double, kind: DecibelQuantityKind): Double =
    10.0.pow(db / kind.factor)

  fun dbFromRatio(ratio: Double, kind: DecibelQuantityKind): Double {
    require(ratio.isFinite() && ratio > 0.0) { "ratio must be finite and > 0" }
    return kind.factor * log10(ratio)
  }

  fun addIncoherentLevelsDb(level1Db: Double, level2Db: Double): Double {
    val maxL = maxOf(level1Db, level2Db)
    // Numerically stable log-sum-exp in base 10.
    val sum = 10.0.pow((level1Db - maxL) / 10.0) + 10.0.pow((level2Db - maxL) / 10.0)
    return maxL + 10.0 * log10(sum)
  }

  fun analyze(): DecibelScaleAnalysis {
    val p = parameters
    val primaryRatio = ratioFromDb(p.levelDb, p.kind)
    val powerRatio = ratioFromDb(p.levelDb, DecibelQuantityKind.POWER_INTENSITY)
    val ampRatio = ratioFromDb(p.levelDb, DecibelQuantityKind.FIELD_AMPLITUDE)
    val combined = addIncoherentLevelsDb(p.levelDb, p.secondaryLevelDb)
    val maxIn = maxOf(p.levelDb, p.secondaryLevelDb)
    val nearest = LANDMARKS.minByOrNull { kotlin.math.abs(it.levelDb - p.levelDb) } ?: LANDMARKS.first()

    return DecibelScaleAnalysis(
      levelDb = p.levelDb,
      primaryRatio = primaryRatio,
      equivalentPowerRatio = powerRatio,
      equivalentAmplitudeRatio = ampRatio,
      combinedIncoherentDb = combined,
      additionGainOverMaxDb = combined - maxIn,
      maxInputDb = maxIn,
      nearestLandmark = nearest,
      stepPlus10DbPowerFactor = 10.0,
      stepPlus20DbAmplitudeFactor = 10.0,
    )
  }

  companion object {
    val LANDMARKS: List<DecibelLandmark> = listOf(
      DecibelLandmark("Threshold", 0.0),
      DecibelLandmark("Rustling Leaves", 20.0),
      DecibelLandmark("Whisper", 30.0),
      DecibelLandmark("Library", 40.0),
      DecibelLandmark("Conversation", 60.0),
      DecibelLandmark("City Traffic", 80.0),
      DecibelLandmark("Lawnmower", 90.0),
      DecibelLandmark("Rock Concert", 110.0),
      DecibelLandmark("Pain Threshold", 130.0),
    )
  }
}
