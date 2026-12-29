package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics engines for Fourier Optics, Spatial Filtering, and Holography
 * (**O67, O68, O69**). Uses SI units throughout.
 */

// ==================== O67: Fourier Optics ====================
enum class FourierApertureKind(val label: String) {
  SINGLE_SLIT("Single Slit"),
  DOUBLE_SLIT("Double Slit"),
  COSINE_GRATING("Cosine Grating"),
  GAUSSIAN_PINHOLE("Gaussian Pinhole"),
}

data class FourierOpticsParams(
  val aperture: FourierApertureKind = FourierApertureKind.DOUBLE_SLIT,
  val featureWidthMm: Double = 0.25,
  val lensFocalLengthCm: Double = 25.0,
  val wavelengthNm: Double = 532.0,
)

data class FourierOpticsResult(
  val aperture: FourierApertureKind,
  val characteristicFreqCyclesPerMm: Double,
  val firstOrderSpotMm: Double,
  val frequencyScaleCyclesPerMmPerMm: Double, // ν / x = 1 / (λ f)
  val objectProfile: List<Double>, // normalized amplitude [-1..1] across aperture x
  val spectrumProfile: List<Double>, // normalized power spectrum |F(ν)|² in focal plane
)

object FourierOpticsEngine {
  fun solve(params: FourierOpticsParams): FourierOpticsResult {
    val aMm = params.featureWidthMm.coerceIn(0.05, 1.0)
    val aM = aMm * 1e-3
    val fM = params.lensFocalLengthCm.coerceIn(5.0, 100.0) * 1e-2
    val wlM = params.wavelengthNm.coerceIn(380.0, 1550.0) * 1e-9

    val nuScaleCyclesPerMm = (1.0 / (wlM * fM)) * 1e-6 // cycles/mm per mm on focal plane
    val charFreq = 1.0 / aMm // cycles/mm
    val firstSpotMm = wlM * fM / aM * 1e3

    val obj = ArrayList<Double>(81)
    val spec = ArrayList<Double>(101)
    fun sinc(x: Double) = if (abs(x) < 1e-6) 1.0 else sin(x) / x

    for (i in 0..80) {
      val u = (i / 80.0) * 2.0 - 1.0 // normalized aperture coord [-1, 1]
      val v = when (params.aperture) {
        FourierApertureKind.SINGLE_SLIT -> if (abs(u) <= 0.35) 1.0 else 0.0
        FourierApertureKind.DOUBLE_SLIT -> if (abs(u) in 0.25..0.50) 1.0 else 0.0
        FourierApertureKind.COSINE_GRATING -> 0.5 * (1.0 + cos(2.0 * PI * (0.25 / aMm) * u * 1.6))
        FourierApertureKind.GAUSSIAN_PINHOLE -> exp(-0.5 * (u / 0.32).pow(2))
      }
      obj.add(v.coerceIn(0.0, 1.0))
    }

    var peak = 1e-9
    val rawSpec = DoubleArray(101)
    val widthScale = (aMm / 0.25).coerceIn(0.25, 3.5)
    for (i in 0..100) {
      val nu = ((i / 100.0) * 2.0 - 1.0) * 3.5 * widthScale
      val power = when (params.aperture) {
        FourierApertureKind.SINGLE_SLIT -> sinc(PI * nu).pow(2)
        FourierApertureKind.DOUBLE_SLIT -> (sinc(PI * nu * 0.45) * cos(PI * nu * 1.35)).pow(2)
        FourierApertureKind.COSINE_GRATING -> {
          val dc = 0.55 * exp(-0.5 * (nu / 0.18).pow(2))
          val side = 0.38 * (exp(-0.5 * ((nu - 1.35) / 0.18).pow(2)) + exp(-0.5 * ((nu + 1.35) / 0.18).pow(2)))
          (dc + side).pow(2)
        }
        FourierApertureKind.GAUSSIAN_PINHOLE -> exp(-nu * nu * 1.15)
      }
      rawSpec[i] = power
      if (power > peak) peak = power
    }
    for (p in rawSpec) spec.add((p / peak).coerceIn(0.0, 1.0))

    return FourierOpticsResult(
      aperture = params.aperture,
      characteristicFreqCyclesPerMm = charFreq,
      firstOrderSpotMm = firstSpotMm,
      frequencyScaleCyclesPerMmPerMm = nuScaleCyclesPerMm,
      objectProfile = obj,
      spectrumProfile = spec,
    )
  }
}

// ==================== O68: Spatial Filtering ====================
enum class SpatialFilterType(val label: String) {
  LOW_PASS("Low-Pass (Smooth)"),
  HIGH_PASS("High-Pass (Edges)"),
  BAND_PASS("Band-Pass (Harmonic)"),
}

data class SpatialFilteringParams(
  val filterType: SpatialFilterType = SpatialFilterType.LOW_PASS,
  val cutoffNormalized: Double = 0.32, // fraction of Nyquist span [0.08..0.85]
  val focalLengthCm: Double = 20.0,
  val wavelengthNm: Double = 532.0,
)

data class SpatialFilteringResult(
  val filterType: SpatialFilterType,
  val pinholeRadiusMm: Double,
  val energyRetainedFraction: Double,
  val edgeEnhancementRatio: Double,
  val inputProfile: List<Double>,
  val filteredProfile: List<Double>,
  val maskProfile: List<Double>, // frequency transfer H(k) in [0..1]
)

object SpatialFilteringEngine {
  fun solve(params: SpatialFilteringParams): SpatialFilteringResult {
    val cut = params.cutoffNormalized.coerceIn(0.08, 0.85)
    val fM = params.focalLengthCm.coerceIn(5.0, 60.0) * 1e-2
    val wlM = params.wavelengthNm.coerceIn(380.0, 750.0) * 1e-9
    // Physical aperture radius in Fourier plane for a 20 cycles/mm Nyquist band
    val maxFreqM = 20_000.0
    val pinholeMm = (cut * maxFreqM * wlM * fM) * 1e3

    // Build a periodic square wave input from odd Fourier harmonics k = 1, 3, 5, 7, 9, 11
    val harmonics = listOf(1, 3, 5, 7, 9, 11)
    fun maskH(normK: Double): Double = when (params.filterType) {
      SpatialFilterType.LOW_PASS -> if (normK <= cut) 1.0 else 0.0
      SpatialFilterType.HIGH_PASS -> if (normK >= cut) 1.0 else 0.0
      SpatialFilterType.BAND_PASS -> {
        val halfBw = 0.16
        if (abs(normK - cut) <= halfBw) 1.0 else 0.0
      }
    }

    var eIn = 0.0
    var eOut = 0.0
    var hfIn = 0.0
    var hfOut = 0.0
    val activeAmp = harmonics.map { k ->
      val a = 1.0 / k
      val nk = k / 12.0
      val h = maskH(nk)
      eIn += a * a
      eOut += (a * h) * (a * h)
      if (k >= 5) {
        hfIn += a * a
        hfOut += (a * h) * (a * h)
      }
      k to (a * h)
    }

    val input = ArrayList<Double>(101)
    val output = ArrayList<Double>(101)
    for (i in 0..100) {
      val theta = (i / 100.0) * 4.0 * PI
      var sIn = 0.0
      var sOut = 0.0
      for ((k, aOut) in activeAmp) {
        val wave = sin(k * theta)
        sIn += (1.0 / k) * wave
        sOut += aOut * wave
      }
      input.add(0.5 + 0.42 * sIn)
      output.add(0.5 + 0.42 * sOut)
    }
    val mask = (0..60).map { i -> maskH(i / 60.0) }
    val retained = (eOut / eIn.coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
    val hfRatio = if (eOut > 1e-6) (hfOut / eOut) / (hfIn / eIn).coerceAtLeast(1e-6) else 0.0

    return SpatialFilteringResult(
      filterType = params.filterType,
      pinholeRadiusMm = pinholeMm,
      energyRetainedFraction = retained,
      edgeEnhancementRatio = hfRatio,
      inputProfile = input,
      filteredProfile = output,
      maskProfile = mask,
    )
  }
}

// ==================== O69: Holography ====================
data class HolographyParams(
  val wavelengthNm: Double = 632.8,
  val referenceAngleDeg: Double = 22.0,
  val reconstructionAngleDeg: Double = 22.0,
  val modulationDepth: Double = 0.72, // fringe visibility [0.1..1.0]
)

data class HolographyResult(
  val fringeSpacingUm: Double,
  val spatialCarrierLinesPerMm: Double,
  val virtualOrderAngleDeg: Double,
  val realOrderAngleDeg: Double,
  val diffractionEfficiencyPct: Double, // thin sinusoidal amplitude grating proxy up to 6.25%
  val braggMatched: Boolean,
  val interferencePattern: List<Double>, // 1D hologram intensity along plate x
)

object HolographyEngine {
  fun solve(params: HolographyParams): HolographyResult {
    val wlM = params.wavelengthNm.coerceIn(400.0, 1064.0) * 1e-9
    val thetaRefRad = params.referenceAngleDeg.coerceIn(5.0, 60.0) * PI / 180.0
    val thetaRecRad = params.reconstructionAngleDeg.coerceIn(5.0, 60.0) * PI / 180.0
    val vis = params.modulationDepth.coerceIn(0.1, 1.0)

    // Off-axis interference carrier pitch Λ = λ / sin(θ_ref)
    val pitchM = wlM / sin(thetaRefRad).coerceAtLeast(1e-4)
    val pitchUm = pitchM * 1e6
    val carrierLinesPerMm = (1.0 / pitchM) * 1e-3

    // Grating equation for ±1 orders: sin θ_±1 = sin θ_rec ± λ/Λ
    val sinVirtual = (sin(thetaRecRad) - wlM / pitchM).coerceIn(-1.0, 1.0)
    val sinReal = (sin(thetaRecRad) + wlM / pitchM).coerceIn(-1.0, 1.0)
    val virtDeg = kotlin.math.asin(sinVirtual) * 180.0 / PI
    val realDeg = kotlin.math.asin(sinReal) * 180.0 / PI

    val mismatchDeg = abs(params.reconstructionAngleDeg - params.referenceAngleDeg)
    val braggFactor = exp(-(mismatchDeg / 6.0).pow(2))
    // Ideal thin sinusoidal amplitude hologram peaks at 6.25% first-order efficiency.
    val effPct = 6.25 * vis * vis * braggFactor

    val pattern = (0..100).map { i ->
      val x = i / 100.0
      val carrier = 2.0 * PI * (4.0 + params.referenceAngleDeg * 0.25) * x
      0.5 * (1.0 + vis * cos(carrier))
    }

    return HolographyResult(
      fringeSpacingUm = pitchUm,
      spatialCarrierLinesPerMm = carrierLinesPerMm,
      virtualOrderAngleDeg = virtDeg,
      realOrderAngleDeg = realDeg,
      diffractionEfficiencyPct = effPct,
      braggMatched = mismatchDeg < 2.0,
      interferencePattern = pattern,
    )
  }
}
