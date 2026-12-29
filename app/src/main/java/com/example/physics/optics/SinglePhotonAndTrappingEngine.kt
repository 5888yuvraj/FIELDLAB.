package com.example.physics.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics engines for:
 * - **O83 — Single-Photon Interference** (Mach–Zehnder interferometer, path phase, wave–particle complementarity `V² + D² ≤ 1`)
 * - **O84 — Optical Trapping** (Ashkin Rayleigh optical tweezers gradient vs. scattering force, stiffness, axial stability)
 */

// ==================== O83: Single-Photon Interference ====================
data class SinglePhotonInterferenceParams(
  val phaseShiftRad: Double = 0.0,
  val whichPathStrength: Double = 0.0, // Distinguishability D in [0..1]
  val pathSplitRatio: Double = 0.50, // Beam splitter transmission T in [0.1..0.9]
)

data class SinglePhotonInterferenceResult(
  val visibility: Double, // V = 2 sqrt(T(1-T)) * sqrt(1 - D²)
  val distinguishability: Double,
  val complementaritySum: Double, // V² + D² <= 1
  val probDetector1: Double,
  val probDetector2: Double,
  val regimeLabel: String,
  val fringeCurve: List<Pair<Double, Double>>, // (phaseRad, P_D1)
)

object SinglePhotonInterferenceEngine {
  fun solve(params: SinglePhotonInterferenceParams): SinglePhotonInterferenceResult {
    val phi = params.phaseShiftRad.coerceIn(-2.0 * PI, 2.0 * PI)
    val d = params.whichPathStrength.coerceIn(0.0, 1.0)
    val t = params.pathSplitRatio.coerceIn(0.1, 0.9)
    val r = 1.0 - t

    // Balanced MZI with partial which-path detector gives V <= sqrt(1 - D^2)
    val bsContrast = 2.0 * sqrt(t * r)
    val vis = bsContrast * sqrt((1.0 - d * d).coerceAtLeast(0.0))
    val p1 = 0.5 * (1.0 + vis * cos(phi))
    val p2 = 1.0 - p1
    val compSum = (vis * vis + d * d).coerceAtMost(1.0)

    val regime = when {
      d < 0.10 -> "Wave-like interference"
      d > 0.90 -> "Particle-like (which-path)"
      else -> "Partial complementarity"
    }

    val curve = (0..80).map { i ->
      val p = (i / 80.0) * 4.0 * PI - 2.0 * PI
      p to (0.5 * (1.0 + vis * cos(p)))
    }

    return SinglePhotonInterferenceResult(
      visibility = vis,
      distinguishability = d,
      complementaritySum = compSum,
      probDetector1 = p1,
      probDetector2 = p2,
      regimeLabel = regime,
      fringeCurve = curve,
    )
  }
}

// ==================== O84: Optical Trapping ====================
enum class TrappedBeadPreset(val label: String, val nParticle: Double) {
  POLYSTYRENE("Polystyrene (1.59)", 1.59),
  SILICA("Silica (1.46)", 1.46),
  TIO2("TiO₂ (2.40)", 2.40),
  LIPID("Lipid (1.40)", 1.40),
}

data class OpticalTrappingParams(
  val bead: TrappedBeadPreset = TrappedBeadPreset.POLYSTYRENE,
  val beadRadiusNm: Double = 60.0, // Rayleigh regime (a << λ)
  val laserPowerMw: Double = 100.0,
  val objectiveNa: Double = 1.25,
  val wavelengthNm: Double = 1064.0,
)

data class OpticalTrappingResult(
  val peakGradientForcePn: Double,
  val peakScatteringForcePn: Double,
  val stabilityRatio: Double, // F_grad / F_scat (> 1 means stable 3D axial trap)
  val isStablyTrapped: Boolean,
  val trapStiffnessPnPerUm: Double,
  val waistRadiusNm: Double,
  val forceProfile: List<Pair<Double, Double>>, // (z / w0, netAxialForcePn)
)

object OpticalTrappingEngine {
  private const val C_VAC = 2.99792458e8
  private const val N_WATER = 1.333

  fun solve(params: OpticalTrappingParams): OpticalTrappingResult {
    val aM = params.beadRadiusNm.coerceIn(15.0, 180.0) * 1e-9
    val pW = params.laserPowerMw.coerceIn(5.0, 500.0) * 1e-3
    val na = params.objectiveNa.coerceIn(0.4, 1.45)
    val wlM = params.wavelengthNm.coerceIn(532.0, 1550.0) * 1e-9
    val nP = params.bead.nParticle
    val m = nP / N_WATER

    // Focused diffraction-limited Gaussian waist & Rayleigh range in water
    val w0M = (wlM / (PI * na)).coerceAtLeast(250e-9)
    val zRM = PI * N_WATER * w0M * w0M / wlM
    val i0 = (2.0 * pW) / (PI * w0M * w0M)

    // Rayleigh dipole polarizability factor and scattering cross-section
    val m2 = m * m
    val cmFactor = (m2 - 1.0) / (m2 + 2.0)
    val alphaFactor = aM.pow(3) * cmFactor
    val kMed = 2.0 * PI * N_WATER / wlM
    val cScat = (128.0 * PI.pow(5) * aM.pow(6)) / (3.0 * (wlM / N_WATER).pow(4)) * cmFactor * cmFactor

    // Axial peak gradient restoring force ~ (2π n_m / c) * α * |dI/dz|_max
    val fGradMaxN = abs((2.0 * PI * N_WATER / C_VAC) * alphaFactor * (i0 / zRM) * 0.65)
    val fScatMaxN = (N_WATER / C_VAC) * cScat * i0
    val ratio = fGradMaxN / fScatMaxN.coerceAtLeast(1e-24)
    val stiffnessNPerM = (2.0 * PI * N_WATER / C_VAC) * alphaFactor * (2.0 * i0 / (zRM * zRM))

    // Axial force profile vs u = z / z_R: F_net(u) = -F_grad * u/(1+u^2)^2 + F_scat/(1+u^2)
    val profile = (-30..30).map { s ->
      val u = s / 10.0
      val denom = 1.0 + u * u
      val fG = -fGradMaxN * (2.0 * u / (denom * denom))
      val fS = fScatMaxN / denom
      u to ((fG + fS) * 1e12) // picoNewtons
    }

    // Also evaluate radial/lateral stiffness note via k_trap
    val kUnusedSafe = kMed // keeps physical wavevector explicit for Rayleigh validity
    val _w = kUnusedSafe

    return OpticalTrappingResult(
      peakGradientForcePn = fGradMaxN * 1e12,
      peakScatteringForcePn = fScatMaxN * 1e12,
      stabilityRatio = ratio,
      isStablyTrapped = ratio > 1.0 && nP > N_WATER,
      trapStiffnessPnPerUm = abs(stiffnessNPerM) * 1e6,
      waistRadiusNm = w0M * 1e9,
      forceProfile = profile,
    )
  }
}
