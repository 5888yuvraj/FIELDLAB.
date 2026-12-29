package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics engines for Nonlinear & Ultrafast Optics (**O77, O78, O79, O80**).
 */

// ==================== O77: Nonlinear Optics ====================
data class NonlinearOpticsParams(
  val fieldStrengthNorm: Double = 0.70, // Normalized driving field E₀
  val chi2Strength: Double = 0.35, // Relative χ⁽²⁾
  val chi3Strength: Double = 0.25, // Relative χ⁽³⁾
)

data class NonlinearOpticsResult(
  val linearPeak: Double,
  val secondOrderDcAnd2w: Double,
  val thirdOrder3w: Double,
  val harmonicAmplitudes: List<Double>, // [DC, ω, 2ω, 3ω] normalized
  val linearWave: List<Double>,
  val nonlinearWave: List<Double>,
)

object NonlinearOpticsEngine {
  fun solve(params: NonlinearOpticsParams): NonlinearOpticsResult {
    val e0 = params.fieldStrengthNorm.coerceIn(0.1, 1.4)
    val c2 = params.chi2Strength.coerceIn(0.0, 0.8)
    val c3 = params.chi3Strength.coerceIn(0.0, 0.8)

    val dcAnd2w = 0.5 * c2 * e0 * e0
    val amp3w = 0.25 * c3 * e0 * e0 * e0
    val amp1w = e0 + 0.75 * c3 * e0 * e0 * e0

    val lin = ArrayList<Double>(81)
    val nl = ArrayList<Double>(81)
    for (i in 0..80) {
      val phase = (i / 80.0) * 4.0 * PI
      val e = e0 * sin(phase)
      lin.add(e)
      nl.add(e + c2 * e * e + c3 * e * e * e)
    }

    val maxRef = amp1w.coerceAtLeast(1e-6)
    return NonlinearOpticsResult(
      linearPeak = e0,
      secondOrderDcAnd2w = dcAnd2w,
      thirdOrder3w = amp3w,
      harmonicAmplitudes = listOf(dcAnd2w / maxRef, amp1w / maxRef, dcAnd2w / maxRef, amp3w / maxRef),
      linearWave = lin,
      nonlinearWave = nl,
    )
  }
}

// ==================== O78: Second-Harmonic Generation ====================
data class SecondHarmonicParams(
  val crystalLengthMm: Double = 5.0,
  val phaseMismatchPerMm: Double = 0.40, // Δk (rad/mm)
  val effectiveCoupling: Double = 0.14, // d_eff * E_w scale factor
)

data class SecondHarmonicResult(
  val fundamentalWavelengthNm: Double,
  val harmonicWavelengthNm: Double,
  val coherenceLengthMm: Double?,
  val sincSquaredFactor: Double,
  val conversionEfficiency: Double, // small-signal clamped [0, 0.95]
  val phaseMatched: Boolean,
  val efficiencyVsLength: List<Pair<Double, Double>>, // (L_mm, η)
)

object SecondHarmonicEngine {
  fun solve(params: SecondHarmonicParams): SecondHarmonicResult {
    val lMm = params.crystalLengthMm.coerceIn(0.5, 20.0)
    val dk = params.phaseMismatchPerMm.coerceIn(0.0, 5.0)
    val g = params.effectiveCoupling.coerceIn(0.02, 0.35)

    fun sinc2(x: Double): Double = if (abs(x) < 1e-6) 1.0 else (sin(x) / x).pow(2)

    val lCoh = if (dk < 1e-4) null else PI / dk
    val factor = sinc2(0.5 * dk * lMm)
    val eff = (g * lMm * g * lMm * factor).coerceIn(0.0, 0.95)

    val curve = (0..60).map { i ->
      val z = (i / 60.0) * 20.0
      val valEta = (g * z * g * z * sinc2(0.5 * dk * z)).coerceIn(0.0, 0.95)
      z to valEta
    }

    return SecondHarmonicResult(
      fundamentalWavelengthNm = 1064.0,
      harmonicWavelengthNm = 532.0,
      coherenceLengthMm = lCoh,
      sincSquaredFactor = factor,
      conversionEfficiency = eff,
      phaseMatched = dk < 0.05,
      efficiencyVsLength = curve,
    )
  }
}

// ==================== O79: Optical Kerr Effect ====================
enum class KerrMediumPreset(val label: String, val n0: Double, val n2M2PerW: Double) {
  FUSED_SILICA("Fused Silica", 1.45, 2.7e-20),
  SF11_GLASS("SF11 Glass", 1.78, 3.0e-19),
  CS2_LIQUID("CS₂ Liquid", 1.63, 3.2e-18),
  SAPPHIRE("Sapphire", 1.76, 3.1e-20),
}

data class OpticalKerrParams(
  val medium: KerrMediumPreset = KerrMediumPreset.CS2_LIQUID,
  val intensityGwPerCm2: Double = 12.0,
  val interactionLengthCm: Double = 5.0,
  val wavelengthNm: Double = 800.0,
)

data class OpticalKerrResult(
  val deltaN: Double,
  val effectiveIndex: Double,
  val bIntegralRad: Double, // Nonlinear phase shift Δφ = (2π/λ) n₂ I L
  val criticalPowerMw: Double,
  val selfPhaseSpectrum: List<Double>, // Simplified broadened spectrum proxy
)

object OpticalKerrEngine {
  fun solve(params: OpticalKerrParams): OpticalKerrResult {
    val iWPerM2 = params.intensityGwPerCm2.coerceIn(0.1, 100.0) * 1e13 // 1 GW/cm² = 10¹³ W/m²
    val lM = params.interactionLengthCm.coerceIn(0.5, 30.0) * 1e-2
    val wlM = params.wavelengthNm.coerceIn(400.0, 1550.0) * 1e-9
    val n0 = params.medium.n0
    val n2 = params.medium.n2M2PerW

    val dn = n2 * iWPerM2
    val bInt = (2.0 * PI / wlM) * dn * lM
    // Marburger critical power P_cr = 3.77 λ² / (8π n₀ n₂)
    val pCrMw = (3.77 * wlM * wlM) / (8.0 * PI * n0 * n2) * 1e-6

    // Symmetric SPM-modulated spectral proxy showing sideband ripples when B > π
    val spec = (-40..40).map { s ->
      val u = s / 40.0 * 3.5
      val width = 0.65 + (bInt / PI).coerceAtMost(3.2) * 0.65
      val env = exp(-0.5 * (u / width).pow(2))
      val mod = if (bInt > 0.8) 0.65 + 0.35 * kotlin.math.cos(bInt * (1.0 - (u / (width * 2.2)).pow(2))) else 1.0
      (env * mod).coerceIn(0.0, 1.0)
    }

    return OpticalKerrResult(
      deltaN = dn,
      effectiveIndex = n0 + dn,
      bIntegralRad = bInt,
      criticalPowerMw = pCrMw,
      selfPhaseSpectrum = spec,
    )
  }
}

// ==================== O80: Ultrafast Optics ====================
enum class PulseShape(val label: String, val tbpLimit: Double) {
  GAUSSIAN("Gaussian", 0.441),
  SECH2("sech²", 0.315),
}

data class UltrafastParams(
  val pulseShape: PulseShape = PulseShape.GAUSSIAN,
  val transformLimitedDurationFs: Double = 50.0,
  val gddFs2: Double = 1500.0, // Group delay dispersion (fs²)
  val pulseEnergyNj: Double = 10.0,
)

data class UltrafastResult(
  val stretchedDurationFs: Double,
  val spectralBandwidthThz: Double,
  val timeBandwidthProduct: Double,
  val stretchFactor: Double,
  val peakPowerKw: Double,
  val transformProfile: List<Double>,
  val chirpedProfile: List<Double>,
)

object UltrafastOpticsEngine {
  fun solve(params: UltrafastParams): UltrafastResult {
    val t0Fs = params.transformLimitedDurationFs.coerceIn(10.0, 500.0)
    val gdd = params.gddFs2.coerceIn(0.0, 20000.0)
    val energyJ = params.pulseEnergyNj.coerceIn(0.1, 1000.0) * 1e-9

    val bwThz = (params.pulseShape.tbpLimit / (t0Fs * 1e-15)) * 1e-12
    // Gaussian FWHM chirp broadening: τ = τ₀ √(1 + (4 ln(2) GDD / τ₀²)²)
    val factor = sqrt(1.0 + (4.0 * ln(2.0) * gdd / (t0Fs * t0Fs)).pow(2))
    val tChirpFs = t0Fs * factor
    val tbp = bwThz * 1e12 * tChirpFs * 1e-15
    val shapeCoeff = if (params.pulseShape == PulseShape.GAUSSIAN) 0.94 else 0.88
    val peakKw = (shapeCoeff * energyJ / (tChirpFs * 1e-15)) * 1e-3

    val halfWindow = 4.0 * t0Fs
    val tfProf = ArrayList<Double>(81)
    val chProf = ArrayList<Double>(81)
    for (i in 0..80) {
      val t = ((i / 80.0) * 2.0 - 1.0) * halfWindow
      val v0 = if (params.pulseShape == PulseShape.GAUSSIAN) {
        exp(-4.0 * ln(2.0) * (t / t0Fs).pow(2))
      } else {
        (1.0 / cosh((1.7627 * t / t0Fs).coerceIn(-12.0, 12.0))).pow(2)
      }
      val vC = if (params.pulseShape == PulseShape.GAUSSIAN) {
        (1.0 / factor) * exp(-4.0 * ln(2.0) * (t / tChirpFs).pow(2))
      } else {
        (1.0 / factor) * (1.0 / cosh((1.7627 * t / tChirpFs).coerceIn(-12.0, 12.0))).pow(2)
      }
      tfProf.add(v0)
      chProf.add(vC)
    }

    return UltrafastResult(
      stretchedDurationFs = tChirpFs,
      spectralBandwidthThz = bwThz,
      timeBandwidthProduct = tbp,
      stretchFactor = factor,
      peakPowerKw = peakKw,
      transformProfile = tfProf,
      chirpedProfile = chProf,
    )
  }
}
