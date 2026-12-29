package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class PhononBranch(val label: String) {
  ACOUSTIC("Acoustic Branch (ω₋)"),
  OPTICAL("Optical Branch (ω₊)"),
}

data class PhononLatticeParameters(
  /** Heavy basis atom mass `M₁` (normalized atomic mass units). */
  val mass1: Double = 2.5,
  /** Light basis atom mass `M₂` (normalized atomic mass units). */
  val mass2: Double = 1.0,
  /** Nearest-neighbor spring constant `K` (normalized N/m). */
  val springK: Double = 1.0,
  /** Selected reduced wavevector `q a / π ∈ [−1, 1]` inside First Brillouin Zone. */
  val qOverPi: Double = 0.55,
  val branch: PhononBranch = PhononBranch.ACOUSTIC,
) {
  init {
    require(mass1.isFinite() && mass1 > 0.1) { "M1 > 0.1" }
    require(mass2.isFinite() && mass2 > 0.1) { "M2 > 0.1" }
    require(springK.isFinite() && springK > 0.05) { "K > 0.05" }
    require(qOverPi.isFinite() && qOverPi in -1.0..1.0) { "q/pi in [-1, 1]" }
  }
}

data class PhononLatticeAnalysis(
  val omegaAcoustic: Double,
  val omegaOptical: Double,
  val activeOmega: Double,
  /** Forbidden gap lower edge `√(2K / M_max)`. */
  val gapLowerEdge: Double,
  /** Forbidden gap upper edge `√(2K / M_min)`. */
  val gapUpperEdge: Double,
  val gapWidth: Double,
  /** Long-wavelength sound speed `v_s = a √(K / (2 (M₁ + M₂)))` (with `a = 1`). */
  val longWavelengthSoundSpeed: Double,
  val opticalMaxOmega: Double,
  /** Signed amplitude ratio `u₂ / u₁` for the active branch (`> 0` in-phase, `< 0` out-of-phase). */
  val amplitudeRatioU2OverU1: Double,
  val isMonatomicLimit: Boolean,
  val groupVelocity: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W100 — Phonons and Lattice Vibrations.
 *
 * Models a 1D diatomic crystal chain (masses `M₁, M₂`, spring constant `K`, unit cell `a = 1`)
 * across the First Brillouin Zone `q ∈ [−π/a, π/a]`, computing exact acoustic `ω₋(q)` and
 * optical `ω₊(q)` branches, forbidden phonon gap, group velocity, and eigenvector motion.
 */
class PhononLatticeEngine {

  fun omegaBranches(params: PhononLatticeParameters, qOverPi: Double): Pair<Double, Double> {
    val invSum = (1.0 / params.mass1) + (1.0 / params.mass2)
    val s = sin(0.5 * PI * qOverPi)
    val disc = sqrt((invSum * invSum - (4.0 / (params.mass1 * params.mass2)) * s * s).coerceAtLeast(0.0))
    val wMinus = sqrt((params.springK * (invSum - disc)).coerceAtLeast(0.0))
    val wPlus = sqrt((params.springK * (invSum + disc)).coerceAtLeast(0.0))
    return wMinus to wPlus
  }

  fun analyze(params: PhononLatticeParameters): PhononLatticeAnalysis {
    val (wAc, wOp) = omegaBranches(params, params.qOverPi)
    val active = if (params.branch == PhononBranch.ACOUSTIC) wAc else wOp
    val mMax = maxOf(params.mass1, params.mass2)
    val mMin = minOf(params.mass1, params.mass2)
    val gapLow = sqrt(2.0 * params.springK / mMax)
    val gapHigh = sqrt(2.0 * params.springK / mMin)
    val gap = (gapHigh - gapLow).coerceAtLeast(0.0)
    val vs = sqrt(params.springK / (2.0 * (params.mass1 + params.mass2)))
    val opMax = sqrt(2.0 * params.springK * (1.0 / params.mass1 + 1.0 / params.mass2))

    // Exact relative displacement ratio u2/u1 from eigenvalue equation:
    // (2K - M1 ω²) u1 = 2K cos(qa/2) u2
    val cHalf = cos(0.5 * PI * params.qOverPi)
    val rawRatio = if (abs(cHalf) < 1e-4) {
      if (params.branch == PhononBranch.ACOUSTIC) {
        if (params.mass1 >= params.mass2) 0.0 else 4.0
      } else {
        if (params.mass1 >= params.mass2) -4.0 else 0.0
      }
    } else {
      val numer = 2.0 * params.springK - params.mass1 * active * active
      (numer / (2.0 * params.springK * cHalf)).coerceIn(-4.0, 4.0)
    }

    // Central finite-difference group velocity v_g = dω/dq (with a = 1, dq = dqOverPi * π).
    val dq = 1e-3
    val qL = (params.qOverPi - dq).coerceIn(-1.0, 1.0)
    val qR = (params.qOverPi + dq).coerceIn(-1.0, 1.0)
    val (wAcL, wOpL) = omegaBranches(params, qL)
    val (wAcR, wOpR) = omegaBranches(params, qR)
    val wL = if (params.branch == PhononBranch.ACOUSTIC) wAcL else wOpL
    val wR = if (params.branch == PhononBranch.ACOUSTIC) wAcR else wOpR
    val vg = if (qR > qL) (wR - wL) / ((qR - qL) * PI) else 0.0

    return PhononLatticeAnalysis(
      omegaAcoustic = wAc,
      omegaOptical = wOp,
      activeOmega = active,
      gapLowerEdge = gapLow,
      gapUpperEdge = gapHigh,
      gapWidth = gap,
      longWavelengthSoundSpeed = vs,
      opticalMaxOmega = opMax,
      amplitudeRatioU2OverU1 = rawRatio,
      isMonatomicLimit = abs(params.mass1 - params.mass2) < 1e-3,
      groupVelocity = vg,
    )
  }

  /** Normalized longitudinal displacements `(u1_n, u2_n)` for `cellIndex = 0 until cells`. */
  fun atomDisplacement(
    params: PhononLatticeParameters,
    cellIndex: Int,
    phaseRad: Double,
  ): Pair<Double, Double> {
    val a = analyze(params)
    val ratio = a.amplitudeRatioU2OverU1
    val norm = maxOf(1.0, abs(ratio))
    val qPhase = PI * params.qOverPi * cellIndex
    val u1 = (1.0 / norm) * cos(qPhase - phaseRad)
    val u2 = (ratio / norm) * cos(qPhase + 0.5 * PI * params.qOverPi - phaseRad)
    return u1 to u2
  }
}
