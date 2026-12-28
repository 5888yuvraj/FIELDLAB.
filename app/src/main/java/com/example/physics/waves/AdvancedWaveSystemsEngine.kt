package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Kolmogorov–Zakharov weak wave turbulence regimes for W70 (`W93`: Wave Turbulence). */
enum class WaveTurbulenceRegime(
  val label: String,
  val slopeExponent: Double,
  val slopeFormula: String,
) {
  CAPILLARY("Capillary Waves", 1.75, "E(k) ∝ k^(−7/4)"),
  GRAVITY("Surface Gravity", 2.50, "E(k) ∝ k^(−5/2)"),
  ACOUSTIC("Acoustic Turb.", 1.50, "E(k) ∝ k^(−3/2)"),
  KOLMOGOROV("3D Fluid Ref.", 5.0 / 3.0, "E(k) ∝ k^(−5/3)"),
}

data class WaveTurbulenceParameters(
  val regime: WaveTurbulenceRegime = WaveTurbulenceRegime.CAPILLARY,
  val forcingK: Double = 2.0,
  val dissipationK: Double = 45.0,
) {
  init {
    require(forcingK.isFinite() && forcingK >= 1.0) { "k_f >= 1" }
    require(dissipationK.isFinite() && dissipationK > forcingK) { "k_d > k_f" }
  }
}

data class TurbulenceSpectrumPoint(val k: Double, val energy: Double)

data class WaveTurbulenceAnalysis(
  val points: List<TurbulenceSpectrumPoint>,
  val inertialDecadeWidth: Double,
  val totalEnergy: Double,
  val slopeExponent: Double,
)

data class CoupledWaveParameters(
  val speed1: Double = 1.0,
  val speed2: Double = 1.4,
  val couplingStrength: Double = 0.85,
  val waveNumberK: Double = 2.2,
) {
  init {
    require(speed1.isFinite() && speed1 > 0.1) { "v1 > 0.1" }
    require(speed2.isFinite() && speed2 > 0.1) { "v2 > 0.1" }
    require(couplingStrength.isFinite() && couplingStrength >= 0.0) { "kappa >= 0" }
    require(waveNumberK.isFinite() && waveNumberK > 0.1) { "k > 0.1" }
  }
}

data class CoupledWaveAnalysis(
  val omegaLower: Double,
  val omegaUpper: Double,
  val gapDeltaOmega: Double,
  val beatPeriodSeconds: Double?,
  val hybridizationFactor: Double,
)

/**
 * Pure Kotlin/JVM physics engine shared by W70 (`W93`: Wave Turbulence)
 * and W71 (`W94`: Coupled Wave Systems).
 */
class AdvancedWaveSystemsEngine {

  fun analyzeTurbulence(params: WaveTurbulenceParameters, binCount: Int = 36): WaveTurbulenceAnalysis {
    val points = ArrayList<TurbulenceSpectrumPoint>(binCount)
    var totalE = 0.0
    val kMin = 1.0
    val kMax = 100.0
    val logMin = log10(kMin)
    val logMax = log10(kMax)

    for (i in 0 until binCount) {
      val k = 10.0.pow(logMin + (logMax - logMin) * i / (binCount - 1))
      val forceRamp = 1.0 - exp(-(k / params.forcingK).pow(3.0))
      val dispCut = exp(-(k / params.dissipationK).pow(2.0))
      val e = forceRamp * k.pow(-params.regime.slopeExponent) * dispCut
      points.add(TurbulenceSpectrumPoint(k, e))
      totalE += e
    }
    return WaveTurbulenceAnalysis(
      points = points,
      inertialDecadeWidth = log10(params.dissipationK / params.forcingK),
      totalEnergy = totalE,
      slopeExponent = params.regime.slopeExponent,
    )
  }

  /** Deterministic multi-scale turbulent wavefield synthesized from `√E(k)`. */
  fun sampleTurbulentField(params: WaveTurbulenceParameters, phaseShift: Double = 0.0, count: Int = 120): DoubleArray {
    val modes = 24
    val out = DoubleArray(count)
    val ampScale = DoubleArray(modes)
    val kVals = DoubleArray(modes)
    val phases = DoubleArray(modes)
    for (m in 0 until modes) {
      val k = 1.0 + m * 2.2
      kVals[m] = k
      val forceRamp = 1.0 - exp(-(k / params.forcingK).pow(3.0))
      val dispCut = exp(-(k / params.dissipationK).pow(2.0))
      ampScale[m] = sqrt(forceRamp * k.pow(-params.regime.slopeExponent) * dispCut)
      // Deterministic golden-ratio phase spread (no runtime randomness/network).
      phases[m] = (m * 2.399963229728653) % (2.0 * PI)
    }
    var maxAbs = 1e-6
    for (i in 0 until count) {
      val x = 2.0 * PI * i / count
      var sum = 0.0
      for (m in 0 until modes) {
        sum += ampScale[m] * cos(kVals[m] * x - phaseShift * sqrt(kVals[m]) + phases[m])
      }
      out[i] = sum
      if (abs(sum) > maxAbs) maxAbs = abs(sum)
    }
    for (i in 0 until count) out[i] /= maxAbs
    return out
  }

  /** Exact eigenfrequencies `ω±(k)` for two linearly coupled wave modes (`W94`). */
  fun omegaBranches(params: CoupledWaveParameters, k: Double = params.waveNumberK): Pair<Double, Double> {
    val a = params.speed1 * params.speed1 * k * k + params.couplingStrength
    val b = params.speed2 * params.speed2 * k * k + params.couplingStrength
    val kap = params.couplingStrength
    val avg = 0.5 * (a + b)
    val disc = 0.5 * sqrt((a - b) * (a - b) + 4.0 * kap * kap)
    val wLower = sqrt((avg - disc).coerceAtLeast(0.0))
    val wUpper = sqrt((avg + disc).coerceAtLeast(0.0))
    return wLower to wUpper
  }

  fun analyzeCoupled(params: CoupledWaveParameters): CoupledWaveAnalysis {
    val (wL, wU) = omegaBranches(params)
    val gap = (wU - wL).coerceAtLeast(0.0)
    val beatT = if (gap > 1e-4) 2.0 * PI / gap else null
    val a = params.speed1 * params.speed1 * params.waveNumberK * params.waveNumberK
    val b = params.speed2 * params.speed2 * params.waveNumberK * params.waveNumberK
    val detune = abs(a - b)
    val hybrid = if (params.couplingStrength <= 1e-6) 0.0 else {
      val twoK = 2.0 * params.couplingStrength
      ((twoK * twoK) / (detune * detune + twoK * twoK)).coerceIn(0.0, 1.0)
    }
    return CoupledWaveAnalysis(
      omegaLower = wL,
      omegaUpper = wU,
      gapDeltaOmega = gap,
      beatPeriodSeconds = beatT,
      hybridizationFactor = hybrid,
    )
  }

  /** Normalized energy fraction `(E_A(t), E_B(t))` when waveguide A is excited at `t = 0`. */
  fun coupledEnergiesAt(params: CoupledWaveParameters, tSeconds: Double): Pair<Double, Double> {
    val a = analyzeCoupled(params)
    val transfer = a.hybridizationFactor * sin(0.5 * a.gapDeltaOmega * tSeconds).let { it * it }
    val eB = transfer.coerceIn(0.0, 1.0)
    return (1.0 - eB) to eB
  }
}
