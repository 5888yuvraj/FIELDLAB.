package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/**
 * Optical Cauchy dispersion materials `n(λ) = A + B / λ²` with `λ` in micrometers.
 * Standard glass coefficients give physically realistic Abbe numbers `V_d`.
 */
enum class DispersionMaterial(
  val label: String,
  val shortLabel: String,
  val cauchyA: Double,
  val cauchyB: Double,
) {
  NON_DISPERSIVE("Ideal Non-Dispersive", "No Disp.", 1.500, 0.0),
  FUSED_SILICA("Fused Silica", "Silica", 1.458, 0.00354),
  CROWN_GLASS("BK7 Crown Glass", "Crown", 1.5046, 0.00420),
  FLINT_GLASS("SF10 Flint Glass", "Flint", 1.6900, 0.01380),
  DIAMOND("Diamond", "Diamond", 2.378, 0.01950);
}

/** Validated parameters for W43 — Dispersion (Curriculum W62). */
data class DispersionParameters(
  val material: DispersionMaterial = DispersionMaterial.FLINT_GLASS,
  /** Angle of incidence from air (`n₁ = 1.0`) measured from surface normal (degrees). */
  val incidentAngleDeg: Double = DEFAULT_INCIDENT_DEG,
  /** Highlighted wavelength probe in nanometers (`380..750 nm`). */
  val probeWavelengthNm: Double = DEFAULT_PROBE_NM,
  /** Optical slab path factor for visual crest-race phase lag display. */
  val pathLengthMeters: Double = DEFAULT_PATH_M,
) {
  init {
    require(incidentAngleDeg.isFinite() && incidentAngleDeg in 0.0..85.0) {
      "incidentAngleDeg must be in 0..85"
    }
    require(probeWavelengthNm.isFinite() && probeWavelengthNm in 380.0..750.0) {
      "probeWavelengthNm must be in 380..750"
    }
    require(pathLengthMeters.isFinite() && pathLengthMeters > 0.0) {
      "pathLengthMeters must be > 0"
    }
  }

  companion object {
    const val DEFAULT_INCIDENT_DEG = 50.0
    const val DEFAULT_PROBE_NM = 587.6 // Fraunhofer d-line
    const val DEFAULT_PATH_M = 1.0
    const val SPEED_OF_LIGHT_MPS = 299_792_458.0
    const val LAMBDA_VIOLET_NM = 405.0
    const val LAMBDA_F_NM = 486.1 // blue-cyan Fraunhofer F
    const val LAMBDA_GREEN_NM = 532.0
    const val LAMBDA_D_NM = 587.6 // yellow-orange Fraunhofer d
    const val LAMBDA_C_NM = 656.3 // red Fraunhofer C
    const val LAMBDA_RED_NM = 700.0
  }
}

/** Optical dispersion readout for a single spectral line. */
data class SpectralLineState(
  val name: String,
  val wavelengthNm: Double,
  val refractiveIndex: Double,
  val groupIndex: Double,
  val phaseVelocityMps: Double,
  val groupVelocityMps: Double,
  val refractedAngleDeg: Double,
)

/** Summary dispersion characteristics across the visible spectrum. */
data class DispersionAnalysis(
  val probeState: SpectralLineState,
  val violetState: SpectralLineState,
  val greenState: SpectralLineState,
  val redState: SpectralLineState,
  val nF: Double,
  val nD: Double,
  val nC: Double,
  val principalDispersion: Double,
  /** Abbe number `V_d = (n_d − 1) / (n_F − n_C)`; `null` when non-dispersive (`n_F == n_C`). */
  val abbeNumber: Double?,
  /** Angular separation `θ_red − θ_violet` (degrees) across the refracted fan. */
  val angularSpreadDeg: Double,
  /** Phase velocity difference `v_p(red) − v_p(violet)` (m/s). */
  val phaseSpeedSpreadMps: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W43 — Dispersion (Curriculum W62).
 *
 * Implements Cauchy chromatic dispersion `n(λ) = A + B/λ²`, optical group index
 * `n_g = n − λ dn/dλ`, Abbe number `V_d`, Snell's wavelength-dependent refraction,
 * and a multi-wavelength RGB traveling crest race.
 */
class DispersionEngine(
  initialParameters: DispersionParameters = DispersionParameters(),
) {
  var parameters: DispersionParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: DispersionParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  /** Cauchy refractive index `n(λ)` with `λ` passed in nanometers. */
  fun refractiveIndexAt(wavelengthNm: Double, material: DispersionMaterial = parameters.material): Double {
    val lambdaUm = wavelengthNm / 1000.0
    return material.cauchyA + material.cauchyB / (lambdaUm * lambdaUm)
  }

  /**
   * Optical group index `n_g(λ) = n(λ) − λ dn/dλ`.
   * For Cauchy `n = A + B/λ²`, `dn/dλ = −2B/λ³`, so `n_g = A + 3B/λ²`.
   */
  fun groupIndexAt(wavelengthNm: Double, material: DispersionMaterial = parameters.material): Double {
    val lambdaUm = wavelengthNm / 1000.0
    return material.cauchyA + (3.0 * material.cauchyB) / (lambdaUm * lambdaUm)
  }

  fun spectralLine(name: String, wavelengthNm: Double): SpectralLineState {
    val p = parameters
    val n = refractiveIndexAt(wavelengthNm)
    val ng = groupIndexAt(wavelengthNm)
    val sinTheta2 = (sin(p.incidentAngleDeg * PI / 180.0) / n).coerceIn(-1.0, 1.0)
    val theta2Deg = asin(sinTheta2) * (180.0 / PI)
    return SpectralLineState(
      name = name,
      wavelengthNm = wavelengthNm,
      refractiveIndex = n,
      groupIndex = ng,
      phaseVelocityMps = DispersionParameters.SPEED_OF_LIGHT_MPS / n,
      groupVelocityMps = DispersionParameters.SPEED_OF_LIGHT_MPS / ng,
      refractedAngleDeg = theta2Deg,
    )
  }

  fun analyze(): DispersionAnalysis {
    val probe = spectralLine("Probe", parameters.probeWavelengthNm)
    val violet = spectralLine("Violet", DispersionParameters.LAMBDA_VIOLET_NM)
    val green = spectralLine("Green", DispersionParameters.LAMBDA_GREEN_NM)
    val red = spectralLine("Red", DispersionParameters.LAMBDA_RED_NM)
    val nF = refractiveIndexAt(DispersionParameters.LAMBDA_F_NM)
    val nD = refractiveIndexAt(DispersionParameters.LAMBDA_D_NM)
    val nC = refractiveIndexAt(DispersionParameters.LAMBDA_C_NM)
    val principalDisp = nF - nC
    val abbe = if (principalDisp > 1e-7) (nD - 1.0) / principalDisp else null

    return DispersionAnalysis(
      probeState = probe,
      violetState = violet,
      greenState = green,
      redState = red,
      nF = nF,
      nD = nD,
      nC = nC,
      principalDispersion = principalDisp,
      abbeNumber = abbe,
      angularSpreadDeg = red.refractedAngleDeg - violet.refractedAngleDeg,
      phaseSpeedSpreadMps = red.phaseVelocityMps - violet.phaseVelocityMps,
    )
  }

  /** Normalized visual crest position `[0, 1)` for a wavelength racing inside the medium. */
  fun normalizedCrestPosition(wavelengthNm: Double, tSeconds: Double = timeSeconds): Double {
    val n = refractiveIndexAt(wavelengthNm)
    val visualSpeed = 0.55 / n
    return (visualSpeed * tSeconds) % 1.0
  }

  /** Visual wave displacement `cos(k_vis x − ω_vis t)` highlighting chromatic phase lag. */
  fun visualWaveAt(wavelengthNm: Double, xNorm: Double, tSeconds: Double = timeSeconds): Double {
    val n = refractiveIndexAt(wavelengthNm)
    // Scale k proportionally to n * (550/λ) while clamping cleanly for screen readability.
    val k = 2.0 * PI * 3.0 * (550.0 / wavelengthNm) * (n / 1.5)
    val omega = 2.0 * PI * 1.1 * (550.0 / wavelengthNm)
    return cos(k * xNorm * parameters.pathLengthMeters - omega * tSeconds)
  }
}
