package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engines for **O-D Advanced Optical Physics**:
 * - **O73 — Laser Resonators** (two-mirror stability `0 ≤ g₁g₂ ≤ 1`, FSR, finesse)
 * - **O75 — Gaussian Beams** (`TEM₀₀` waist, Rayleigh range `z_R`, `w(z)`, `R(z)`, Gouy phase)
 * - **O76 — Beam Divergence** (far-field half-angle `θ = M²λ/(πw₀)`, BPP, remote spot diameter)
 */
data class LaserResonatorParams(
  val cavityLengthCm: Double = 50.0,
  val radius1Cm: Double = 100.0,
  val radius2Cm: Double = 100.0,
  val mirrorReflectivity: Double = 0.96,
)

data class LaserResonatorResult(
  val g1: Double,
  val g2: Double,
  val gProduct: Double,
  val isStable: Boolean,
  val waistRadiusMm: Double?,
  val freeSpectralRangeMhz: Double,
  val finesse: Double,
  val cavityLinewidthMhz: Double,
  val cavityTypeLabel: String,
)

object LaserResonatorEngine {
  private const val C_LIGHT = 2.99792458e8
  private const val DEFAULT_LAMBDA_M = 632.8e-9

  fun solve(params: LaserResonatorParams): LaserResonatorResult {
    val lM = params.cavityLengthCm.coerceIn(5.0, 200.0) * 1e-2
    val r1M = params.radius1Cm.coerceIn(10.0, 500.0) * 1e-2
    val r2M = params.radius2Cm.coerceIn(10.0, 500.0) * 1e-2
    val refl = params.mirrorReflectivity.coerceIn(0.50, 0.995)

    val g1 = 1.0 - lM / r1M
    val g2 = 1.0 - lM / r2M
    val prod = g1 * g2
    val stable = prod in 0.0..1.0

    val waistMm = if (stable && (g1 + g2 - 2.0 * prod) > 1e-6) {
      val w2 = (lM * DEFAULT_LAMBDA_M / PI) *
        sqrt(prod * (1.0 - prod)) / (g1 + g2 - 2.0 * prod)
      sqrt(w2.coerceAtLeast(0.0)) * 1000.0
    } else null

    val fsrMhz = (C_LIGHT / (2.0 * lM)) * 1e-6
    val fin = (PI * sqrt(refl)) / (1.0 - refl)
    val lwMhz = fsrMhz / fin.coerceAtLeast(1.0)
    val label = when {
      !stable -> "Unstable"
      kotlin.math.abs(g1) < 0.05 && kotlin.math.abs(g2) < 0.05 -> "Confocal"
      kotlin.math.abs(g1 - 1.0) < 0.05 || kotlin.math.abs(g2 - 1.0) < 0.05 -> "Hemispherical"
      else -> "Stable Concave"
    }

    return LaserResonatorResult(
      g1 = g1,
      g2 = g2,
      gProduct = prod,
      isStable = stable,
      waistRadiusMm = waistMm,
      freeSpectralRangeMhz = fsrMhz,
      finesse = fin,
      cavityLinewidthMhz = lwMhz,
      cavityTypeLabel = label,
    )
  }
}

data class GaussianBeamParams(
  val waistRadiusMm: Double = 0.50,
  val wavelengthNm: Double = 632.8,
  val probePositionM: Double = 1.0,
)

data class GaussianBeamResult(
  val rayleighRangeM: Double,
  val beamRadiusAtZMm: Double,
  val wavefrontCurvatureM: Double?,
  val gouyPhaseDeg: Double,
  val peakIrradianceRatio: Double,
  val envelopeSamples: List<Pair<Double, Double>>, // (z / zR, w / w0)
)

object GaussianBeamEngine {
  fun solve(params: GaussianBeamParams): GaussianBeamResult {
    val w0M = params.waistRadiusMm.coerceIn(0.05, 5.0) * 1e-3
    val wlM = params.wavelengthNm.coerceIn(380.0, 1550.0) * 1e-9
    val zM = params.probePositionM.coerceIn(-8.0, 8.0)

    val zR = PI * w0M * w0M / wlM
    val ratio = zM / zR
    val wZ = w0M * sqrt(1.0 + ratio * ratio)
    val rZ = if (kotlin.math.abs(zM) < 1e-5) null else zM * (1.0 + (zR / zM).pow(2))
    val gouyDeg = atan(ratio) * 180.0 / PI
    val irrRatio = (w0M / wZ).pow(2)

    val envelope = (-30..30).map { step ->
      val u = step / 10.0
      u to sqrt(1.0 + u * u)
    }

    return GaussianBeamResult(
      rayleighRangeM = zR,
      beamRadiusAtZMm = wZ * 1000.0,
      wavefrontCurvatureM = rZ,
      gouyPhaseDeg = gouyDeg,
      peakIrradianceRatio = irrRatio,
      envelopeSamples = envelope,
    )
  }
}

data class BeamDivergenceParams(
  val waistRadiusMm: Double = 0.50,
  val wavelengthNm: Double = 532.0,
  val mSquared: Double = 1.0,
  val targetRangeM: Double = 100.0,
)

data class BeamDivergenceResult(
  val halfAngleMrad: Double,
  val fullAngleDeg: Double,
  val bppMmMrad: Double,
  val spotDiameterAtRangeCm: Double,
  val diffractionLimitedRatio: Double,
)

object BeamDivergenceEngine {
  fun solve(params: BeamDivergenceParams): BeamDivergenceResult {
    val w0Mm = params.waistRadiusMm.coerceIn(0.05, 25.0)
    val w0M = w0Mm * 1e-3
    val wlM = params.wavelengthNm.coerceIn(380.0, 1550.0) * 1e-9
    val m2 = params.mSquared.coerceIn(1.0, 5.0)
    val rangeM = params.targetRangeM.coerceIn(1.0, 2000.0)

    val thetaRad = m2 * wlM / (PI * w0M)
    val thetaMrad = thetaRad * 1000.0
    val zR = PI * w0M * w0M / (m2 * wlM)
    val spotRadiusM = w0M * sqrt(1.0 + (rangeM / zR).pow(2))

    return BeamDivergenceResult(
      halfAngleMrad = thetaMrad,
      fullAngleDeg = 2.0 * thetaRad * 180.0 / PI,
      bppMmMrad = w0Mm * thetaMrad,
      spotDiameterAtRangeCm = 2.0 * spotRadiusM * 100.0,
      diffractionLimitedRatio = m2,
    )
  }
}
