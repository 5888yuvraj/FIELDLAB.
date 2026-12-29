package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics engines for Laser Physics (**O70, O71, O72, O74**).
 * Uses SI units throughout; constants follow CODATA exact definitions.
 */

private const val C_LIGHT_MPS = 2.99792458e8
private const val H_PLANCK_JS = 6.62607015e-34
private const val K_BOLTZMANN_JPK = 1.380649e-23

// ==================== O70: Laser Fundamentals ====================
data class LaserFundamentalsParams(
  val cavityLengthCm: Double = 30.0,
  val outputCouplerR2: Double = 0.90,
  val internalLossPerRoundTrip: Double = 0.02,
  val pumpPowerW: Double = 5.0,
  val thresholdSlopeEfficiency: Double = 0.42,
)

data class LaserFundamentalsResult(
  val thresholdGainPerM: Double,
  val roundTripLossFraction: Double,
  val thresholdPumpW: Double,
  val outputPowerW: Double,
  val isLasing: Boolean,
  val opticalEfficiency: Double,
  val powerCurve: List<Pair<Double, Double>>, // (pumpW, outputW)
)

object LaserFundamentalsEngine {
  fun solve(params: LaserFundamentalsParams): LaserFundamentalsResult {
    val lM = params.cavityLengthCm.coerceIn(5.0, 200.0) * 1e-2
    val r1 = 0.998 // High-reflector back mirror
    val r2 = params.outputCouplerR2.coerceIn(0.40, 0.99)
    val loss = params.internalLossPerRoundTrip.coerceIn(0.0, 0.25)
    val eta = params.thresholdSlopeEfficiency.coerceIn(0.05, 0.85)
    val pumpW = params.pumpPowerW.coerceIn(0.0, 15.0)

    // Threshold condition: R1 * R2 * (1 - L_int) * exp(2 * g_th * L) = 1
    val roundTripSurv = (r1 * r2 * (1.0 - loss)).coerceIn(1e-4, 0.9999)
    val gTh = -ln(roundTripSurv) / (2.0 * lM)
    val rtLoss = 1.0 - roundTripSurv
    // Phenomenological threshold pump power proportional to total cavity loss
    val pTh = (rtLoss * 18.0).coerceIn(0.1, 12.0)
    val isLasing = pumpW > pTh
    val pOut = if (isLasing) (pumpW - pTh) * eta else 0.0
    val eff = if (pumpW > 1e-6) pOut / pumpW else 0.0

    val curve = (0..30).map { i ->
      val p = i * 0.5
      p to if (p > pTh) (p - pTh) * eta else 0.0
    }
    return LaserFundamentalsResult(
      thresholdGainPerM = gTh,
      roundTripLossFraction = rtLoss,
      thresholdPumpW = pTh,
      outputPowerW = pOut,
      isLasing = isLasing,
      opticalEfficiency = eff,
      powerCurve = curve,
    )
  }
}

// ==================== O71: Stimulated Emission ====================
data class StimulatedEmissionParams(
  val wavelengthNm: Double = 632.8,
  val temperatureK: Double = 300.0,
)

data class StimulatedEmissionResult(
  val photonEnergyEv: Double,
  val frequencyThz: Double,
  val einsteinRatioAB: Double, // A21 / B21 = 8π h ν³ / c³  (J·s/m³)
  val boltzmannN2OverN1: Double,
  val stimToSpontRatioThermal: Double, // 1 / (exp(hν/kBT) - 1)
  val regimeLabel: String,
  val ratioCurveVsTemp: List<Pair<Double, Double>>, // (tempK, log10(R_stim/R_spon))
)

object StimulatedEmissionEngine {
  private const val EV_TO_J = 1.602176634e-19

  fun solve(params: StimulatedEmissionParams): StimulatedEmissionResult {
    val wlM = params.wavelengthNm.coerceIn(250.0, 5000.0) * 1e-9
    val tempK = params.temperatureK.coerceIn(100.0, 12000.0)
    val nu = C_LIGHT_MPS / wlM
    val hNu = H_PLANCK_JS * nu
    val eEv = hNu / EV_TO_J
    val aOverB = (8.0 * PI * H_PLANCK_JS * nu * nu * nu) / (C_LIGHT_MPS.pow(3))

    val x = (hNu / (K_BOLTZMANN_JPK * tempK)).coerceIn(1e-6, 700.0)
    val boltz = exp(-x)
    val stimOverSpont = if (x > 500.0) 0.0 else 1.0 / (exp(x) - 1.0)
    val regime = when {
      stimOverSpont > 1.0 -> "Stimulated-dominated"
      stimOverSpont > 0.05 -> "Mixed thermal"
      else -> "Spontaneous-dominated"
    }

    val curve = (0..30).map { i ->
      val t = 300.0 + i * 390.0
      val xt = (hNu / (K_BOLTZMANN_JPK * t)).coerceIn(1e-6, 500.0)
      val r = 1.0 / (exp(xt) - 1.0).coerceAtLeast(1e-12)
      t to kotlin.math.log10(r.coerceAtLeast(1e-15))
    }

    return StimulatedEmissionResult(
      photonEnergyEv = eEv,
      frequencyThz = nu * 1e-12,
      einsteinRatioAB = aOverB,
      boltzmannN2OverN1 = boltz,
      stimToSpontRatioThermal = stimOverSpont,
      regimeLabel = regime,
      ratioCurveVsTemp = curve,
    )
  }
}

// ==================== O72: Population Inversion ====================
enum class LaserLevelScheme(val label: String) {
  THREE_LEVEL("3-Level (Ruby)"),
  FOUR_LEVEL("4-Level (Nd:YAG)"),
}

data class PopulationInversionParams(
  val scheme: LaserLevelScheme = LaserLevelScheme.FOUR_LEVEL,
  val normalizedPumpRate: Double = 1.2, // W_p / A_21
  val crossSectionM2Scale: Double = 2.8, // ×10⁻²³ m²
)

data class PopulationInversionResult(
  val scheme: LaserLevelScheme,
  val n1Fraction: Double,
  val n2Fraction: Double,
  val inversionFraction: Double, // (N2 - N1) / N_tot
  val smallSignalGainPerM: Double,
  val isInverted: Boolean,
  val inversionCurve: List<Pair<Double, Double>>, // (pumpRate, ΔN/N)
)

object PopulationInversionEngine {
  private const val N_TOTAL_M3 = 1.0e25 // Typical solid-state dopant density

  fun solve(params: PopulationInversionParams): PopulationInversionResult {
    val w = params.normalizedPumpRate.coerceIn(0.0, 5.0)
    val sigma = params.crossSectionM2Scale.coerceIn(0.5, 10.0) * 1e-23

    fun solveAt(wp: Double): Pair<Double, Double> {
      return when (params.scheme) {
        LaserLevelScheme.THREE_LEVEL -> {
          // Steady-state assuming fast 3->2 decay: N2 = wp/(wp+1), N1 = 1/(wp+1)
          val n2 = wp / (wp + 1.0)
          val n1 = 1.0 - n2
          n1 to n2
        }
        LaserLevelScheme.FOUR_LEVEL -> {
          // Steady-state assuming fast 3->2 and fast 1->0 decay: N1 ≈ 0, N2 = wp/(wp+1)
          val n2 = wp / (wp + 1.0)
          val n1 = 0.02 * n2 // Residual thermal lower laser level population
          n1 to n2
        }
      }
    }

    val (n1, n2) = solveAt(w)
    val inv = n2 - n1
    val g0 = sigma * (inv * N_TOTAL_M3)
    val curve = (0..50).map { i ->
      val wp = i * 0.1
      val (c1, c2) = solveAt(wp)
      wp to (c2 - c1)
    }

    return PopulationInversionResult(
      scheme = params.scheme,
      n1Fraction = n1,
      n2Fraction = n2,
      inversionFraction = inv,
      smallSignalGainPerM = g0,
      isInverted = inv > 0.0,
      inversionCurve = curve,
    )
  }
}

// ==================== O74: Laser Modes ====================
enum class TransverseMode(val label: String, val m: Int, val n: Int) {
  TEM_00("TEM₀₀", 0, 0),
  TEM_10("TEM₁₀", 1, 0),
  TEM_01("TEM₀₁", 0, 1),
  TEM_11("TEM₁₁", 1, 1),
  TEM_20("TEM₂₀", 2, 0),
  TEM_21("TEM₂₁", 2, 1),
}

data class LaserModesParams(
  val cavityLengthCm: Double = 20.0,
  val refractiveIndex: Double = 1.0,
  val gainBandwidthGhz: Double = 3.5,
  val transverseMode: TransverseMode = TransverseMode.TEM_00,
)

data class LaserModesResult(
  val longitudinalSpacingGhz: Double,
  val activeLongitudinalModes: Int,
  val transverseMode: TransverseMode,
  val modeIntensities: List<Pair<Double, Double>>, // (freqOffsetGhz, relIntensity)
  val transverseGrid: List<Float>, // 25x25 normalized intensity [0,1]
  val gridSize: Int = 25,
)

object LaserModesEngine {
  private fun hermite(order: Int, x: Double): Double = when (order) {
    0 -> 1.0
    1 -> 2.0 * x
    2 -> 4.0 * x * x - 2.0
    else -> 8.0 * x * x * x - 12.0 * x
  }

  fun solve(params: LaserModesParams): LaserModesResult {
    val lM = params.cavityLengthCm.coerceIn(2.0, 100.0) * 1e-2
    val n = params.refractiveIndex.coerceIn(1.0, 2.5)
    val bwGhz = params.gainBandwidthGhz.coerceIn(0.5, 10.0)

    val fsrGhz = (C_LIGHT_MPS / (2.0 * n * lM)) * 1e-9
    val sigmaGhz = bwGhz / 2.355 // FWHM -> σ
    val halfSpan = bwGhz * 0.75
    val modes = mutableListOf<Pair<Double, Double>>()
    val maxIdx = (halfSpan / fsrGhz).toInt().coerceAtMost(20)
    var activeCount = 0
    for (q in -maxIdx..maxIdx) {
      val f = q * fsrGhz
      val env = exp(-0.5 * (f / sigmaGhz).pow(2))
      if (env >= 0.5) activeCount++
      modes.add(f to env)
    }

    val gSize = 25
    val grid = ArrayList<Float>(gSize * gSize)
    var maxVal = 1e-9
    val raw = DoubleArray(gSize * gSize)
    val tm = params.transverseMode
    for (iy in 0 until gSize) {
      val y = ((iy / (gSize - 1.0)) * 2.0 - 1.0) * 2.4
      val hy = hermite(tm.n, sqrt(2.0) * y)
      for (ix in 0 until gSize) {
        val x = ((ix / (gSize - 1.0)) * 2.0 - 1.0) * 2.4
        val hx = hermite(tm.m, sqrt(2.0) * x)
        val val2 = (hx * hx * hy * hy) * exp(-2.0 * (x * x + y * y))
        raw[iy * gSize + ix] = val2
        if (val2 > maxVal) maxVal = val2
      }
    }
    for (v in raw) {
      grid.add((v / maxVal).toFloat().coerceIn(0f, 1f))
    }

    return LaserModesResult(
      longitudinalSpacingGhz = fsrGhz,
      activeLongitudinalModes = activeCount.coerceAtLeast(1),
      transverseMode = tm,
      modeIntensities = modes,
      transverseGrid = grid,
      gridSize = gSize,
    )
  }
}
