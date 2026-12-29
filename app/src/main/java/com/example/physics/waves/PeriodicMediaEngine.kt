package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acosh
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/** Layered Bragg crystal / periodic acoustic presets for W99 — Wave Propagation in Periodic Media. */
enum class PeriodicCrystalPreset(
  val label: String,
  val shortLabel: String,
  val n1: Double,
  val n2: Double,
  val dutyFraction1: Double,
  val isAcoustic: Boolean,
) {
  GLASS_AIR("Glass / Air DBR", "Glass/Air", 1.50, 1.00, 0.40, false),
  TIO2_SIO2("TiO₂ / SiO₂ Mirror", "TiO₂/SiO₂", 2.40, 1.46, 0.38, false),
  SILICON_AIR("Si / Air High-Contrast", "Si/Air", 3.45, 1.00, 0.22, false),
  STEEL_POLY("Steel / Polymer (Acoust.)", "Steel/Poly", 1.00, 0.08, 0.50, true),
}

data class PeriodicMediaParameters(
  val index1: Double = 2.40,
  val index2: Double = 1.46,
  /** Fraction of unit cell occupied by layer 1 (`d₁ / Λ`). */
  val dutyFraction1: Double = 0.38,
  /** Number of periodic unit cells `N`. */
  val cellCount: Int = 8,
  /** Normalized frequency `Ω = ω Λ / (2π c_ref)` probed in the spectrum. */
  val normalizedFreqOmega: Double = 0.50,
) {
  init {
    require(index1.isFinite() && index1 > 0.05) { "index1 > 0.05" }
    require(index2.isFinite() && index2 > 0.05) { "index2 > 0.05" }
    require(dutyFraction1.isFinite() && dutyFraction1 in 0.1..0.9) { "duty in [0.1, 0.9]" }
    require(cellCount in 1..20) { "N in 1..20" }
    require(normalizedFreqOmega.isFinite() && normalizedFreqOmega in 0.02..1.8) { "Omega out of range" }
  }
}

data class PeriodicBandSample(
  val omegaNorm: Double,
  val halfTrace: Double,
  val inBandGap: Boolean,
  val blochPhaseOverPi: Double?, // null inside stopband
  val evanescentDecayPerCell: Double,
  val reflectance: Double,
  val transmittance: Double,
)

data class PeriodicMediaAnalysis(
  val probe: PeriodicBandSample,
  val firstGapStartOmega: Double?,
  val firstGapEndOmega: Double?,
  val gapMidRatio: Double,
  val impedanceContrastRatio: Double,
  val braggQuarterWaveOmega: Double,
  val spectrum: List<PeriodicBandSample>,
)

/** Complex 2×2 transfer matrix with exact determinant = 1 for lossless layered stacks. */
private data class Complex(val re: Double, val im: Double) {
  operator fun plus(o: Complex) = Complex(re + o.re, im + o.im)
  operator fun minus(o: Complex) = Complex(re - o.re, im - o.im)
  operator fun times(o: Complex) = Complex(re * o.re - im * o.im, re * o.im + im * o.re)
  operator fun div(o: Complex): Complex {
    val d = (o.re * o.re + o.im * o.im).coerceAtLeast(1e-30)
    return Complex((re * o.re + im * o.im) / d, (im * o.re - re * o.im) / d)
  }
  fun absSq(): Double = re * re + im * im
}

private data class Mat2(
  val a: Complex,
  val b: Complex,
  val c: Complex,
  val d: Complex,
) {
  operator fun times(o: Mat2): Mat2 = Mat2(
    a * o.a + b * o.c,
    a * o.b + b * o.d,
    c * o.a + d * o.c,
    c * o.b + d * o.d,
  )
}

/**
 * Pure Kotlin/JVM physics engine for W99 — Wave Propagation in Periodic Media.
 *
 * Implements the exact 1D Transfer-Matrix Method (TMM) for a binary periodic stack
 * `(Layer₁, Layer₂)^N` embedded in unit ambient impedance `Z₀ = 1`.
 * Computes Floquet–Bloch half-trace `½ Tr(M_cell)`, exact band-gap stopbands (`|½ Tr| > 1`),
 * evanescent Bloch decay constant, and exact finite-stack reflectance/transmittance `R + T = 1`.
 */
class PeriodicMediaEngine {

  fun evaluateAt(params: PeriodicMediaParameters, omegaNorm: Double): PeriodicBandSample {
    // Optical/acoustic impedance model: Z_j = 1 / n_j (EM normal incidence with μr = 1).
    val n1 = params.index1
    val n2 = params.index2
    val z1 = 1.0 / n1
    val z2 = 1.0 / n2
    val d1 = params.dutyFraction1
    val d2 = 1.0 - d1
    // Layer phase shifts δ_j = 2π Ω n_j d_j
    val delta1 = 2.0 * PI * omegaNorm * n1 * d1
    val delta2 = 2.0 * PI * omegaNorm * n2 * d2

    val m1 = Mat2(
      Complex(cos(delta1), 0.0),
      Complex(0.0, z1 * sin(delta1)),
      Complex(0.0, sin(delta1) / z1),
      Complex(cos(delta1), 0.0),
    )
    val m2 = Mat2(
      Complex(cos(delta2), 0.0),
      Complex(0.0, z2 * sin(delta2)),
      Complex(0.0, sin(delta2) / z2),
      Complex(cos(delta2), 0.0),
    )
    val mCell = m1 * m2
    val halfTrace = 0.5 * (mCell.a.re + mCell.d.re)
    val inGap = abs(halfTrace) > 1.0
    val blochOverPi = if (inGap) null else acos(halfTrace.coerceIn(-1.0, 1.0)) / PI
    val decay = if (inGap) acosh(abs(halfTrace).coerceAtLeast(1.0)) else 0.0

    // Raise unit-cell matrix to Nth power for exact finite-stack transmission.
    val mTot = matPow(mCell, params.cellCount)
    val z0 = 1.0
    val denom = mTot.a + Complex(mTot.b.re / z0, mTot.b.im / z0) +
      Complex(mTot.c.re * z0, mTot.c.im * z0) + mTot.d
    val numer = mTot.a + Complex(mTot.b.re / z0, mTot.b.im / z0) -
      Complex(mTot.c.re * z0, mTot.c.im * z0) - mTot.d
    val r = (numer / denom).absSq().coerceIn(0.0, 1.0)
    val t = (Complex(2.0, 0.0) / denom).absSq().coerceIn(0.0, 1.0)

    return PeriodicBandSample(
      omegaNorm = omegaNorm,
      halfTrace = halfTrace,
      inBandGap = inGap,
      blochPhaseOverPi = blochOverPi,
      evanescentDecayPerCell = decay,
      reflectance = r,
      transmittance = t,
    )
  }

  fun analyze(params: PeriodicMediaParameters, samples: Int = 140): PeriodicMediaAnalysis {
    val omegaMax = 1.0
    val spectrum = ArrayList<PeriodicBandSample>(samples)
    var gapStart: Double? = null
    var gapEnd: Double? = null
    for (i in 0 until samples) {
      val om = 0.01 + (omegaMax - 0.01) * i / (samples - 1)
      val s = evaluateAt(params, om)
      spectrum.add(s)
      if (s.inBandGap && gapStart == null) {
        gapStart = om
      } else if (gapStart != null && gapEnd == null && !s.inBandGap) {
        gapEnd = om
      }
    }
    if (gapStart != null && gapEnd == null) gapEnd = omegaMax

    val gapMidRatio = if (gapStart != null && gapEnd != null && gapEnd > gapStart) {
      val mid = 0.5 * (gapStart + gapEnd)
      (gapEnd - gapStart) / mid
    } else {
      0.0
    }
    val zContrast = maxOf(params.index1 / params.index2, params.index2 / params.index1)
    // Quarter-wave Bragg center condition: n1 d1 + n2 d2 = 1 / (2 Ω_B)
    val braggOmega = 0.5 / (params.index1 * params.dutyFraction1 + params.index2 * (1.0 - params.dutyFraction1))

    return PeriodicMediaAnalysis(
      probe = evaluateAt(params, params.normalizedFreqOmega),
      firstGapStartOmega = gapStart,
      firstGapEndOmega = gapEnd,
      gapMidRatio = gapMidRatio,
      impedanceContrastRatio = zContrast,
      braggQuarterWaveOmega = braggOmega,
      spectrum = spectrum,
    )
  }

  private fun matPow(base: Mat2, exp: Int): Mat2 {
    var result = Mat2(Complex(1.0, 0.0), Complex(0.0, 0.0), Complex(0.0, 0.0), Complex(1.0, 0.0))
    var cur = base
    var e = exp
    while (e > 0) {
      if ((e and 1) == 1) result = result * cur
      cur = cur * cur
      e = e shr 1
    }
    return result
  }
}
