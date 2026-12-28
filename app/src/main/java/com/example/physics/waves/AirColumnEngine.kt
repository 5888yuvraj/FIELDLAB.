package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** End condition for cylindrical air columns (W57 `W78` and W58 `W79`). */
enum class OrganPipeType(
  val label: String,
  val shortLabel: String,
  val allowsEvenHarmonics: Boolean,
) {
  OPEN_OPEN("Open–Open Pipe", "Open–Open", true),
  CLOSED_OPEN("Closed–Open Pipe", "Closed–Open", false),
}

/** Single harmonic partial computed for an organ pipe or air column. */
data class PipeHarmonic(
  val harmonicNumber: Int,
  val label: String,
  val frequencyHz: Double,
  val wavelengthMeters: Double,
  val relativeAmplitude: Double,
)

/** Validated parameters for W57 (`W78`: Resonance in Air Columns). */
data class AirColumnParameters(
  val tuningForkFrequencyHz: Double = 512.0,
  val tubeLengthMeters: Double = 0.35,
  val tubeRadiusMeters: Double = 0.02,
  val soundSpeedMps: Double = 343.0,
  val maxTubeLengthMeters: Double = 1.20,
) {
  init {
    require(tuningForkFrequencyHz.isFinite() && tuningForkFrequencyHz > 0.0) { "f must be > 0" }
    require(tubeLengthMeters.isFinite() && tubeLengthMeters > 0.0) { "L must be > 0" }
    require(tubeRadiusMeters.isFinite() && tubeRadiusMeters >= 0.0) { "r must be >= 0" }
    require(soundSpeedMps.isFinite() && soundSpeedMps > 0.0) { "c must be > 0" }
  }
}

/** Analysis readout for closed-bottom adjustable air-column resonance (`W78`). */
data class AirColumnAnalysis(
  val wavelengthMeters: Double,
  val endCorrectionMeters: Double,
  val resonantLengthsMeters: List<Double>,
  val deltaLMeters: Double,
  val measuredSpeedFromDeltaL: Double,
  val resonanceResponse: Double,
  val nearestResonanceOrder: Int?,
  val isNearResonance: Boolean,
)

/** Validated parameters for W58 (`W79`: Open and Closed Organ Pipes). */
data class OrganPipeParameters(
  val pipeType: OrganPipeType = OrganPipeType.OPEN_OPEN,
  val pipeLengthMeters: Double = 0.65,
  val pipeRadiusMeters: Double = 0.025,
  val soundSpeedMps: Double = 343.0,
  val selectedHarmonicIndex: Int = 0,
) {
  init {
    require(pipeLengthMeters.isFinite() && pipeLengthMeters > 0.0) { "L must be > 0" }
    require(pipeRadiusMeters.isFinite() && pipeRadiusMeters >= 0.0) { "r must be >= 0" }
    require(soundSpeedMps.isFinite() && soundSpeedMps > 0.0) { "c must be > 0" }
  }
}

/** Analysis readout for organ pipe standing modes & end-corrected pitches (`W79`). */
data class OrganPipeAnalysis(
  val pipeType: OrganPipeType,
  val endCorrectionPerOpenEndMeters: Double,
  val effectiveLengthMeters: Double,
  val fundamentalHz: Double,
  val counterpartFundamentalHz: Double,
  val frequencyRatioOpenToClosed: Double,
  val harmonics: List<PipeHarmonic>,
)

/**
 * Pure Kotlin/JVM physics engine shared by W57 (`W78`: Resonance in Air Columns)
 * and W58 (`W79`: Open and Closed Organ Pipes).
 *
 * Uses standard flanged/unflanged open-end correction `e = 0.6 · r`.
 * - Open–Open: `L_eff = L + 2e`, `f_n = n · c / (2 L_eff)` (`n = 1, 2, 3, ...`)
 * - Closed–Open: `L_eff = L + e`, `f_n = n · c / (4 L_eff)` (`n = 1, 3, 5, ...`)
 */
class AirColumnEngine {

  fun endCorrection(radiusMeters: Double): Double = END_CORRECTION_FACTOR * radiusMeters.coerceAtLeast(0.0)

  fun analyzeAirColumn(params: AirColumnParameters): AirColumnAnalysis {
    val lambda = params.soundSpeedMps / params.tuningForkFrequencyHz
    val e = endCorrection(params.tubeRadiusMeters)
    val resonantLengths = ArrayList<Double>()
    var n = 1
    while (true) {
      val ln = ((2 * n - 1) * lambda / 4.0) - e
      if (ln > params.maxTubeLengthMeters + 0.02) break
      if (ln > 0.0) resonantLengths.add(ln)
      n++
      if (n > 12) break
    }

    val deltaL = lambda / 2.0
    val measuredC = 2.0 * params.tuningForkFrequencyHz * deltaL

    // Lorentzian resonance sharpness as a function of tube length L relative to nearest odd quarter-wave.
    val k = 2.0 * PI / lambda
    val lEff = params.tubeLengthMeters + e
    // Displacement antinode condition at open end: cos(k * lEff) == 0.
    val mismatch = cos(k * lEff)
    val width = 0.14
    val response = 1.0 / (1.0 + (mismatch / width) * (mismatch / width))

    var nearestOrder: Int? = null
    var minDist = Double.MAX_VALUE
    resonantLengths.forEachIndexed { idx, lRes ->
      val d = abs(params.tubeLengthMeters - lRes)
      if (d < minDist) {
        minDist = d
        nearestOrder = 2 * idx + 1
      }
    }

    return AirColumnAnalysis(
      wavelengthMeters = lambda,
      endCorrectionMeters = e,
      resonantLengthsMeters = resonantLengths,
      deltaLMeters = deltaL,
      measuredSpeedFromDeltaL = measuredC,
      resonanceResponse = response,
      nearestResonanceOrder = nearestOrder,
      isNearResonance = response >= 0.80,
    )
  }

  fun analyzeOrganPipe(params: OrganPipeParameters, harmonicCount: Int = 6): OrganPipeAnalysis {
    val e = endCorrection(params.pipeRadiusMeters)
    val lEffOpen = params.pipeLengthMeters + 2.0 * e
    val lEffClosed = params.pipeLengthMeters + e
    val fOpen = params.soundSpeedMps / (2.0 * lEffOpen)
    val fClosed = params.soundSpeedMps / (4.0 * lEffClosed)

    val isOpen = params.pipeType == OrganPipeType.OPEN_OPEN
    val lEff = if (isOpen) lEffOpen else lEffClosed
    val f1 = if (isOpen) fOpen else fClosed
    val counterpart = if (isOpen) fClosed else fOpen

    val harmonics = (0 until harmonicCount.coerceIn(1, 8)).map { idx ->
      val n = if (isOpen) idx + 1 else 2 * idx + 1
      val freq = n * f1
      val lambda = params.soundSpeedMps / freq
      PipeHarmonic(
        harmonicNumber = n,
        label = "H$n",
        frequencyHz = freq,
        wavelengthMeters = lambda,
        relativeAmplitude = 1.0 / (idx + 1).toDouble(),
      )
    }

    return OrganPipeAnalysis(
      pipeType = params.pipeType,
      endCorrectionPerOpenEndMeters = e,
      effectiveLengthMeters = lEff,
      fundamentalHz = f1,
      counterpartFundamentalHz = counterpart,
      frequencyRatioOpenToClosed = fOpen / fClosed,
      harmonics = harmonics,
    )
  }

  /** Displacement standing-wave profile `s(x/L)` along `[0, 1]` (x=0 is closed bottom for closed–open). */
  fun displacementProfile(pipeType: OrganPipeType, harmonicNumber: Int, u: Double): Double {
    val x = u.coerceIn(0.0, 1.0)
    return when (pipeType) {
      OrganPipeType.OPEN_OPEN -> cos(harmonicNumber * PI * x)
      OrganPipeType.CLOSED_OPEN -> sin(harmonicNumber * PI * x / 2.0)
    }
  }

  /** Acoustic pressure perturbation profile `Δp(x/L)` (always in spatial quadrature with displacement). */
  fun pressureProfile(pipeType: OrganPipeType, harmonicNumber: Int, u: Double): Double {
    val x = u.coerceIn(0.0, 1.0)
    return when (pipeType) {
      OrganPipeType.OPEN_OPEN -> sin(harmonicNumber * PI * x)
      OrganPipeType.CLOSED_OPEN -> cos(harmonicNumber * PI * x / 2.0)
    }
  }

  companion object {
    const val END_CORRECTION_FACTOR = 0.6
  }
}
