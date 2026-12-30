package com.example.physics.fusion

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.plasma.PlasmaAndMhdEngine
import com.example.physics.plasma.PlasmaParameters
import com.example.physics.plasma.PlasmaResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM laser-plasma interaction engine (`Branch A`, group **`A-B`**, `A28–A30`
 * educational scope; `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` — no fabricated A IDs).
 *
 * Covers laser pulse energy/power/intensity, EM field amplitudes, normalized relativistic
 * strength `a_0`, critical density, underdense/critical/overdense regime classification,
 * cold-plasma dielectric & plasma frequency delegated to EF-12 [PlasmaAndMhdEngine],
 * radiation pressure, ponderomotive energy, skin depth, and collisional inverse-bremsstrahlung
 * absorption estimate.
 *
 * Does NOT implement particle-in-cell (PIC), Vlasov-Maxwell kinetic simulation, or
 * hydrodynamic ablation/implosion codes.
 */
object LaserPlasmaInteractionEngine {
  private val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private val EPS0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
  private val E_CHARGE = PhysicalConstants.ELEMENTARY_CHARGE_E
  private val ME = PhysicalConstants.ELECTRON_MASS_KG
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val EV_TO_J = E_CHARGE
  private val PROTON_MASS = PhysicalConstants.PROTON_MASS_KG

  /** Computes laser pulse power, peak intensity, peak EM fields, `a_0`, radiation pressure, and ponderomotive energy. */
  fun analyzeLaserPulse(
    wavelengthM: Double,
    pulseEnergyJ: Double,
    pulseDurationS: Double,
    spotRadiusM: Double,
    reflectivityR: Double = 0.0,
  ): FusionResult<LaserPulseResult> {
    if (!wavelengthM.isFinite() || wavelengthM <= 0.0 ||
      !pulseEnergyJ.isFinite() || pulseEnergyJ <= 0.0 ||
      !pulseDurationS.isFinite() || pulseDurationS <= 0.0 ||
      !spotRadiusM.isFinite() || spotRadiusM <= 0.0 ||
      !reflectivityR.isFinite() || reflectivityR !in 0.0..1.0
    ) {
      return errInvalid("Require positive finite wavelength, energy, duration, spot radius, and reflectivity in [0, 1]")
    }
    val omega0 = (2.0 * PI * C) / wavelengthM
    val area = PI * spotRadiusM * spotRadiusM
    val pPeak = pulseEnergyJ / pulseDurationS
    val intensity = pPeak / area
    val e0 = sqrt((2.0 * intensity) / (EPS0 * C))
    val b0 = e0 / C
    // Normalized laser strength parameter a_0 = e E_0 / (m_e c ω_0)
    val a0 = (E_CHARGE * e0) / (ME * C * omega0)
    val pRad = ((1.0 + reflectivityR) * intensity) / C
    // Non-relativistic ponderomotive energy U_p = e² E_0² / (4 m_e ω_0²) = (1/4) m_e c² a_0²
    val uPNonRel = 0.25 * ME * C * C * a0 * a0
    // Relativistic cycle-averaged ponderomotive energy (linear polarization): (√(1 + a_0²/2) - 1) m_e c²
    val uPRelJ = (sqrt(1.0 + 0.5 * a0 * a0) - 1.0) * ME * C * C
    return FusionResult.Ok(
      LaserPulseResult(
        tier = FusionModelTier.LASER_ANALYTICAL,
        wavelengthM = wavelengthM,
        angularFreqRadPerS = omega0,
        pulseEnergyJ = pulseEnergyJ,
        pulseDurationS = pulseDurationS,
        spotAreaM2 = area,
        peakPowerW = pPeak,
        peakIntensityWPerM2 = intensity,
        peakIntensityWPerCm2 = intensity * 1.0e-4,
        electricFieldVPerM = e0,
        magneticFieldT = b0,
        normalizedVectorPotentialA0 = a0,
        isRelativisticRegime = a0 >= 1.0,
        radiationPressurePa = pRad,
        ponderomotiveEnergyNonRelJ = uPNonRel,
        ponderomotiveEnergyRelEv = uPRelJ / EV_TO_J,
        scopeNote = "Flat-top equivalent pulse/spot peak intensity; ponderomotive energy assumes linearly polarized plane wave (not PIC)",
      ),
    )
  }

  /** Critical electron density `n_c = ε_0 m_e ω_0² / e²` (`m⁻³`) for laser wavelength [wavelengthM]. */
  fun criticalElectronDensityM3(wavelengthM: Double): FusionResult<Double> {
    if (!wavelengthM.isFinite() || wavelengthM <= 0.0) {
      return errInvalid("wavelengthM must be finite and > 0")
    }
    val omega0 = (2.0 * PI * C) / wavelengthM
    return FusionResult.Ok((EPS0 * ME * omega0 * omega0) / (E_CHARGE * E_CHARGE))
  }

  /**
   * Analyzes laser-plasma coupling by delegating plasma frequency & cold-plasma dielectric
   * directly to EF-12 [PlasmaAndMhdEngine], classifying the density regime, and computing
   * either overdense collisionless skin depth `δ = c / √(ω_pe² - ω_0²)` or underdense
   * inverse-bremsstrahlung absorption coefficient estimate.
   */
  fun analyzeLaserPlasmaCoupling(
    wavelengthM: Double,
    electronDensityM3: Double,
    electronTempEv: Double,
    ionChargeZ: Double = 1.0,
    ionMassKg: Double = PROTON_MASS,
    coulombLogarithm: Double = 8.0,
    collisionFreqNuHz: Double = 0.0,
  ): FusionResult<LaserPlasmaCouplingResult> {
    if (!wavelengthM.isFinite() || wavelengthM <= 0.0 ||
      !electronDensityM3.isFinite() || electronDensityM3 <= 0.0 ||
      !electronTempEv.isFinite() || electronTempEv <= 0.0 ||
      !ionChargeZ.isFinite() || ionChargeZ < 1.0 ||
      !ionMassKg.isFinite() || ionMassKg <= 0.0 ||
      !coulombLogarithm.isFinite() || coulombLogarithm <= 0.0 ||
      !collisionFreqNuHz.isFinite() || collisionFreqNuHz < 0.0
    ) {
      return errInvalid("Require positive finite wavelength, n_e, T_eV, Z >= 1, ionMassKg, lnΛ, and nu >= 0")
    }
    val omega0 = (2.0 * PI * C) / wavelengthM
    val nCrit = criticalElectronDensityM3(wavelengthM).getOrThrow()
    val ratio = electronDensityM3 / nCrit
    val tKelvin = (electronTempEv * EV_TO_J) / KB
    val plasmaParams = PlasmaParameters(
      electronDensityM3 = electronDensityM3,
      electronTempK = tKelvin,
      ionTempK = tKelvin,
      bFieldMagT = 0.0,
      ionMassKg = ionMassKg,
      ionChargeNumberZ = ionChargeZ,
      coulombLogarithm = coulombLogarithm,
    )
    val scales = when (val r = PlasmaAndMhdEngine.computePlasmaScales(plasmaParams)) {
      is PlasmaResult.Ok -> r.value
      is PlasmaResult.Err -> return errInvalid("EF-12 plasma scales failed: ${r.failure}")
    }
    val omegaPe = scales.electronPlasmaFreqRadPerS
    val dielectric = when (val r = PlasmaAndMhdEngine.unmagnetizedColdPlasmaDielectric(omega0, omegaPe, collisionFreqNuHz)) {
      is PlasmaResult.Ok -> r.value
      is PlasmaResult.Err -> return errInvalid("EF-12 dielectric failed: ${r.failure}")
    }
    val regime = when {
      abs(ratio - 1.0) <= 1e-3 -> PlasmaDensityRegime.CRITICAL
      ratio < 1.0 -> PlasmaDensityRegime.UNDERDENSE
      else -> PlasmaDensityRegime.OVERDENSE
    }
    val skinDepth = if (regime == PlasmaDensityRegime.OVERDENSE) {
      C / sqrt(maxOf(1e-30, omegaPe * omegaPe - omega0 * omega0))
    } else null
    // Approximate classical collisional inverse-bremsstrahlung coefficient κ_ib (m⁻¹) in underdense plasma:
    // κ_ib = (ν_ei / c) * (n_e / n_c) / √(1 - n_e / n_c), using ν_ei ≈ [4 √(2π) / 3] n_e Z e⁴ lnΛ / ((4π ε0)² m_e^(1/2) (k_B T_e)^(3/2))
    val kappaIb = if (regime == PlasmaDensityRegime.UNDERDENSE) {
      val kTe = KB * tKelvin
      val nuEi = (4.0 * sqrt(2.0 * PI) / 3.0) * electronDensityM3 * ionChargeZ * E_CHARGE.pow(4) * coulombLogarithm /
        ((4.0 * PI * EPS0).pow(2) * sqrt(ME) * kTe.pow(1.5))
      (nuEi / C) * ratio / sqrt(maxOf(1e-12, 1.0 - ratio))
    } else null
    return FusionResult.Ok(
      LaserPlasmaCouplingResult(
        tier = FusionModelTier.COLD_PLASMA_DELEGATION,
        regime = regime,
        electronDensityM3 = electronDensityM3,
        criticalDensityM3 = nCrit,
        densityRatioNeOverNc = ratio,
        plasmaScales = scales,
        dielectricEpsReal = dielectric.epsR.re,
        dielectricEpsImag = dielectric.epsR.im,
        isCutoff = dielectric.isCutoff,
        skinDepthM = skinDepth,
        inverseBremsstrahlungCoeffPerM = kappaIb,
        scopeNote = "Cold-plasma dielectric delegated to EF-12; κ_ib assumes classical Spitzer ν_ei in non-relativistic underdense plasma",
      ),
    )
  }

  /** Analytical Wilks-like hot-electron ponderomotive temperature estimate `T_hot ≈ (√(1 + a_0²/2) - 1) m_e c²` (eV). */
  fun wilksPonderomotiveTempEv(normalizedVectorPotentialA0: Double): FusionResult<Double> {
    if (!normalizedVectorPotentialA0.isFinite() || normalizedVectorPotentialA0 < 0.0) {
      return errInvalid("normalizedVectorPotentialA0 must be finite and >= 0")
    }
    return FusionResult.Ok(((sqrt(1.0 + 0.5 * normalizedVectorPotentialA0 * normalizedVectorPotentialA0) - 1.0) * ME * C * C) / EV_TO_J)
  }

  private fun errInvalid(msg: String): FusionResult.Err = FusionResult.Err(FusionFailure.InvalidInput(msg))
}
