package com.example.physics.electromagnetism

import com.example.physics.foundations.MaxwellFdtd2DSolver
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.SparseFailure
import com.example.physics.foundations.SparseResult
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.math.Complex
import com.example.physics.math.ComplexFunctions
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM Maxwell equations, lossy plane waves, waveguides, resonant cavities, antennas,
 * and 2D `TM_z` FDTD adapter covering applicable Branch EM groups `EM-F` and `EM-G` (`EM65–EM105`).
 *
 * Reuses:
 * - [PhysicalConstants]
 * - [Complex] / [ComplexFunctions]
 * - [SpecialFunctions.besselJ] + [ScalarRootFinder.brent] for circular waveguide Bessel roots
 * - EF-5 [MaxwellFdtd2DSolver] for 2D `TM_z` PEC FDTD simulation (no duplicate FDTD loop)
 *
 * Explicit scope limits / deferrals:
 * - FDTD is **2D `TM_z` (`Ez, Hx, Hy`) with PEC walls** only (inherited from EF-5; no 3D FDTD or PML).
 * - For lossless linearly-polarized wave demos and polarization/Brewster optics, prefer existing
 *   `com.example.physics.waves.EmWaveFundamentalsEngine` and `WavePolarizationEngine`.
 * - Relativistic electromagnetic field tensors (`EM100–EM101`) remain in EF-2 `RelativityTensorEngine`.
 * - Plasma/MHD (`EM97–EM99`) and synchrotron/Cherenkov radiation (`EM103–EM104`) are deferred.
 */
object MaxwellFdtdAndWaveguideEngine {
  private const val HALF_WAVE_DIPOLE_RRAD_OHM = 73.129285
  private const val HALF_WAVE_DIPOLE_DIRECTIVITY = 1.640922

  // -------------------------------------------------------------------------
  // EM-F: Maxwell equations, continuity, Poynting, lossy waves, Fresnel (EM65–EM86)
  // -------------------------------------------------------------------------

  /** Maxwell displacement current `I_d = ε₀ ε_r A dE/dt` (A). */
  fun displacementCurrent(
    areaM2: Double,
    dEdtVPerMPerS: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    if (!areaM2.isFinite() || areaM2 <= 0.0 || !dEdtVPerMPerS.isFinite() ||
      !relativePermittivity.isFinite() || relativePermittivity < 1.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require areaM2 > 0, epsR >= 1, and finite dE/dt"))
    }
    return EmResult.Ok(PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity * areaM2 * dEdtVPerMPerS)
  }

  /** Charge continuity residual `∂ρ/∂t + ∇·J` (should be `0` in A/m³ for conserved charge). */
  fun chargeContinuityResidual(dRhoDtCPerM3PerS: Double, divergenceJAPerM3: Double): EmResult<Double> {
    if (!dRhoDtCPerM3PerS.isFinite() || !divergenceJAPerM3.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Continuity inputs must be finite"))
    }
    return EmResult.Ok(dRhoDtCPerM3PerS + divergenceJAPerM3)
  }

  /** Instantaneous Poynting vector `S = (E × B) / (μ₀ μ_r)` (W/m²). */
  fun poyntingVector(
    eFieldVPerM: Vec3,
    bFieldT: Vec3,
    relativePermeability: Double = 1.0,
  ): EmResult<Vec3> {
    if (!eFieldVPerM.isFinite() || !bFieldT.isFinite() || !relativePermeability.isFinite() || relativePermeability <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite E, B and muR > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok(eFieldVPerM.cross(bFieldT) / mu)
  }

  /** Radiation pressure from intensity `I` (W/m²) and phase speed `v`: `P = I/v` (absorbed) or `2I/v` (reflected). */
  fun radiationPressurePa(
    intensityWPerM2: Double,
    perfectlyReflecting: Boolean = false,
    phaseSpeedMps: Double = PhysicalConstants.SPEED_OF_LIGHT_C,
  ): EmResult<Double> {
    if (!intensityWPerM2.isFinite() || intensityWPerM2 < 0.0 || !phaseSpeedMps.isFinite() || phaseSpeedMps <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require intensity >= 0 and phaseSpeedMps > 0"))
    }
    val factor = if (perfectlyReflecting) 2.0 else 1.0
    return EmResult.Ok(factor * intensityWPerM2 / phaseSpeedMps)
  }

  /** Classifies a frequency (Hz) into a standard EM spectrum band. */
  fun classifySpectrumBand(frequencyHz: Double): EmResult<EmSpectrumBand> {
    if (!frequencyHz.isFinite() || frequencyHz <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("frequencyHz must be finite and > 0"))
    }
    val lf = log10(frequencyHz)
    val band = when {
      lf < 8.5 -> EmSpectrumBand.RADIO
      lf < 11.48 -> EmSpectrumBand.MICROWAVE
      lf < 14.60 -> EmSpectrumBand.INFRARED
      lf < 14.90 -> EmSpectrumBand.VISIBLE
      lf < 16.48 -> EmSpectrumBand.ULTRAVIOLET
      lf < 19.48 -> EmSpectrumBand.X_RAY
      else -> EmSpectrumBand.GAMMA
    }
    return EmResult.Ok(band)
  }

  /**
   * General harmonic plane-wave analysis in a linear isotropic (lossless or lossy) medium
   * `(ε_r, μ_r, σ)` at frequency `f`. Computes `γ = α + jβ`, intrinsic impedance `η`,
   * phase velocity, wavelength, skin depth `δ`, loss tangent, and surface resistance `R_s`.
   */
  fun analyzeLossyPlaneWave(
    frequencyHz: Double,
    relativePermittivity: Double = 1.0,
    relativePermeability: Double = 1.0,
    conductivitySPerM: Double = 0.0,
  ): EmResult<LossyPlaneWaveResult> {
    if (!frequencyHz.isFinite() || frequencyHz <= 0.0 ||
      !relativePermittivity.isFinite() || relativePermittivity < 1.0 ||
      !relativePermeability.isFinite() || relativePermeability <= 0.0 ||
      !conductivitySPerM.isFinite() || conductivitySPerM < 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require f > 0, epsR >= 1, muR > 0, sigma >= 0"))
    }
    val omega = 2.0 * PI * frequencyHz
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    val jOmegaMu = Complex(0.0, omega * mu)
    val admittance = Complex(conductivitySPerM, omega * eps)
    val gamma = ComplexFunctions.sqrt(jOmegaMu * admittance)
    val eta = ComplexFunctions.sqrt(jOmegaMu / admittance)
    val alpha = abs(gamma.re)
    val beta = abs(gamma.im)
    val phaseSpeed = omega / beta
    val wavelength = 2.0 * PI / beta
    val skinDepth = if (alpha > 0.0) 1.0 / alpha else Double.POSITIVE_INFINITY
    val lossTan = conductivitySPerM / (omega * eps)
    val rSurface = if (conductivitySPerM > 0.0 && skinDepth.isFinite()) {
      1.0 / (conductivitySPerM * skinDepth)
    } else {
      0.0
    }
    val band = when (val b = classifySpectrumBand(frequencyHz)) {
      is EmResult.Ok -> b.value
      is EmResult.Err -> return b
    }
    return EmResult.Ok(
      LossyPlaneWaveResult(
        frequencyHz = frequencyHz,
        omegaRadPerS = omega,
        attenuationAlphaNpPerM = alpha,
        phaseBetaRadPerM = beta,
        propagationGamma = Complex(alpha, beta),
        intrinsicImpedanceOhm = eta,
        phaseSpeedMps = phaseSpeed,
        wavelengthM = wavelength,
        skinDepthM = skinDepth,
        lossTangent = lossTan,
        surfaceResistanceOhmPerSq = rSurface,
        isGoodConductor = lossTan >= 100.0,
        isLowLossDielectric = lossTan <= 0.01,
        band = band,
      ),
    )
  }

  /**
   * Normal-incidence Fresnel reflection and transmission across a planar interface between
   * media with complex intrinsic impedances `η₁` and `η₂`.
   */
  fun normalIncidenceFresnel(eta1Ohm: Complex, eta2Ohm: Complex): EmResult<NormalIncidenceFresnelResult> {
    if (!eta1Ohm.re.isFinite() || !eta1Ohm.im.isFinite() || !eta2Ohm.re.isFinite() || !eta2Ohm.im.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Impedances must be finite"))
    }
    if (eta1Ohm.re <= 0.0 || eta2Ohm.re < 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Passive media require Re(eta1) > 0 and Re(eta2) >= 0"))
    }
    val sum = eta1Ohm + eta2Ohm
    if (sum.abs() == 0.0) return EmResult.Err(EmFailure.Singularity("eta1 + eta2 == 0"))
    val gamma = (eta2Ohm - eta1Ohm) / sum
    val tau = (eta2Ohm * 2.0) / sum
    val reflectance = gamma.absSquared()
    val y1Re = (Complex.ONE / eta1Ohm.conj()).re
    val y2Re = if (eta2Ohm.abs() > 0.0) (Complex.ONE / eta2Ohm.conj()).re else 0.0
    val transmittance = (y2Re / y1Re) * tau.absSquared()
    val res = abs((reflectance + transmittance) - 1.0)
    val gMag = gamma.abs()
    val vswr = if (gMag < 1.0) (1.0 + gMag) / (1.0 - gMag) else Double.POSITIVE_INFINITY
    return EmResult.Ok(
      NormalIncidenceFresnelResult(
        reflectionCoeff = gamma,
        transmissionCoeff = tau,
        powerReflectance = reflectance,
        powerTransmittance = transmittance,
        conservationResidual = res,
        vswr = vswr,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // EM-G: Waveguides, cavities, antennas, Larmor, EF-5 FDTD adapter (EM87–EM105)
  // -------------------------------------------------------------------------

  /**
   * Rectangular metallic waveguide mode (`TE_mn` or `TM_mn`) with inner dimensions `a × b` (m).
   */
  fun rectangularWaveguideMode(
    aM: Double,
    bM: Double,
    modeType: WaveguideModeType,
    m: Int,
    n: Int,
    frequencyHz: Double,
    relativePermittivity: Double = 1.0,
    relativePermeability: Double = 1.0,
  ): EmResult<WaveguideModeResult> {
    if (!aM.isFinite() || aM <= 0.0 || !bM.isFinite() || bM <= 0.0 ||
      !frequencyHz.isFinite() || frequencyHz <= 0.0 ||
      !relativePermittivity.isFinite() || relativePermittivity < 1.0 ||
      !relativePermeability.isFinite() || relativePermeability <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require a, b, f, muR > 0 and epsR >= 1"))
    }
    if (m < 0 || n < 0 || (modeType == WaveguideModeType.TE && m == 0 && n == 0)) {
      return EmResult.Err(EmFailure.UnsupportedMode("Invalid TE mode indices ($m, $n)"))
    }
    if (modeType == WaveguideModeType.TM && (m < 1 || n < 1)) {
      return EmResult.Err(EmFailure.UnsupportedMode("TM modes require m >= 1 and n >= 1, got ($m, $n)"))
    }
    val kc = hypot(m * PI / aM, n * PI / bM)
    return evaluateWaveguideDispersion(
      modeType = modeType,
      m = m,
      n = n,
      kc = kc,
      frequencyHz = frequencyHz,
      relativePermittivity = relativePermittivity,
      relativePermeability = relativePermeability,
      besselZero = null,
    )
  }

  /**
   * Circular metallic waveguide mode (`TE_mn` or `TM_mn`) of inner radius `radiusM` (m).
   *
   * Solves the `n`-th positive zero of `J_m(x)` (`TM`) or `J'_m(x)` (`TE`) using EF-2
   * [SpecialFunctions.besselJ] and [ScalarRootFinder.brent].
   */
  fun circularWaveguideMode(
    radiusM: Double,
    modeType: WaveguideModeType,
    m: Int,
    n: Int,
    frequencyHz: Double,
    relativePermittivity: Double = 1.0,
    relativePermeability: Double = 1.0,
  ): EmResult<WaveguideModeResult> {
    if (!radiusM.isFinite() || radiusM <= 0.0 ||
      !frequencyHz.isFinite() || frequencyHz <= 0.0 ||
      !relativePermittivity.isFinite() || relativePermittivity < 1.0 ||
      !relativePermeability.isFinite() || relativePermeability <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require radiusM, f, muR > 0 and epsR >= 1"))
    }
    if (m < 0 || n < 1) {
      return EmResult.Err(EmFailure.UnsupportedMode("Circular waveguide modes require m >= 0 and n >= 1, got ($m, $n)"))
    }
    val zero = when (val r = findBesselRoot(m = m, rootIndex = n, derivative = modeType == WaveguideModeType.TE)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val kc = zero / radiusM
    return evaluateWaveguideDispersion(
      modeType = modeType,
      m = m,
      n = n,
      kc = kc,
      frequencyHz = frequencyHz,
      relativePermittivity = relativePermittivity,
      relativePermeability = relativePermeability,
      besselZero = zero,
    )
  }

  /** Computes the `rootIndex`-th positive root of `J_m(x) = 0` or `J'_m(x) = 0` via Brent's method. */
  fun findBesselRoot(
    m: Int,
    rootIndex: Int,
    derivative: Boolean,
  ): EmResult<Double> {
    if (m < 0 || rootIndex < 1) {
      return EmResult.Err(EmFailure.InvalidInput("Require m >= 0 and rootIndex >= 1"))
    }
    val fn: (Double) -> Double = if (derivative) {
      { x ->
        if (m == 0) -SpecialFunctions.besselJ(1, x)
        else 0.5 * (SpecialFunctions.besselJ(m - 1, x) - SpecialFunctions.besselJ(m + 1, x))
      }
    } else {
      { x -> SpecialFunctions.besselJ(m, x) }
    }
    val step = 0.25
    var xPrev = 1e-6
    var fPrev = fn(xPrev)
    var found = 0
    var x = step
    val maxSearch = 20.0 + m + 4.0 * rootIndex
    while (x <= maxSearch) {
      val fCurr = fn(x)
      if (fPrev * fCurr <= 0.0) {
        found++
        if (found == rootIndex) {
          return when (val sol = ScalarRootFinder.brent(fn, xPrev, x)) {
            is ScalarRootResult.Ok -> EmResult.Ok(sol.value.candidate.x)
            is ScalarRootResult.Err -> EmResult.Err(EmFailure.NonConvergent("Brent failed for Bessel root ($m,$rootIndex): ${sol.failure}"))
          }
        }
      }
      xPrev = x
      fPrev = fCurr
      x += step
    }
    return EmResult.Err(EmFailure.NonConvergent("Failed to bracket Bessel root ($m, $rootIndex) up to x=$maxSearch"))
  }

  /** Rectangular PEC resonant cavity mode `(m, n, p)` eigenfrequency `f_mnp`. */
  fun rectangularCavityMode(
    aM: Double,
    bM: Double,
    dM: Double,
    m: Int,
    n: Int,
    p: Int,
    relativePermittivity: Double = 1.0,
    relativePermeability: Double = 1.0,
  ): EmResult<CavityModeResult> {
    if (!aM.isFinite() || aM <= 0.0 || !bM.isFinite() || bM <= 0.0 || !dM.isFinite() || dM <= 0.0 ||
      !relativePermittivity.isFinite() || relativePermittivity < 1.0 ||
      !relativePermeability.isFinite() || relativePermeability <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require cavity dimensions, muR > 0 and epsR >= 1"))
    }
    val zeros = (if (m == 0) 1 else 0) + (if (n == 0) 1 else 0) + (if (p == 0) 1 else 0)
    if (m < 0 || n < 0 || p < 0 || zeros >= 2) {
      return EmResult.Err(EmFailure.UnsupportedMode("Cavity mode requires non-negative indices with at most one zero"))
    }
    val kx = m * PI / aM
    val ky = n * PI / bM
    val kz = p * PI / dM
    val k = sqrt(kx * kx + ky * ky + kz * kz)
    val cMedium = 1.0 / sqrt(
      PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity *
        PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability,
    )
    val freq = k * cMedium / (2.0 * PI)
    return EmResult.Ok(CavityModeResult(m, n, p, freq, k))
  }

  /** Hertzian (short) dipole antenna radiation summary for `lengthM << λ`. */
  fun shortDipoleAntenna(
    lengthM: Double,
    frequencyHz: Double,
    peakCurrentA: Double,
    farFieldRangeM: Double = 1.0,
  ): EmResult<DipoleAntennaResult> {
    if (!lengthM.isFinite() || lengthM <= 0.0 || !frequencyHz.isFinite() || frequencyHz <= 0.0 ||
      !peakCurrentA.isFinite() || peakCurrentA < 0.0 || !farFieldRangeM.isFinite() || farFieldRangeM <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require lengthM, f, range > 0 and current >= 0"))
    }
    val lambda = PhysicalConstants.SPEED_OF_LIGHT_C / frequencyHz
    val ratio = lengthM / lambda
    val rRad = 80.0 * PI * PI * ratio * ratio
    val directivity = 1.5
    val pRad = 0.5 * rRad * peakCurrentA * peakCurrentA
    val sPeak = pRad * directivity / (4.0 * PI * farFieldRangeM * farFieldRangeM)
    val fraunhofer = 2.0 * lengthM * lengthM / lambda
    return EmResult.Ok(
      DipoleAntennaResult(
        wavelengthM = lambda,
        radiationResistanceOhm = rRad,
        directivityLinear = directivity,
        directivityDbi = 10.0 * log10(directivity),
        radiatedPowerW = pRad,
        peakFarFieldPowerDensityWPerM2 = sPeak,
        fraunhoferDistanceM = fraunhofer,
      ),
    )
  }

  /** Half-wave dipole antenna (`L = λ/2`) radiation summary. */
  fun halfWaveDipoleAntenna(
    frequencyHz: Double,
    peakCurrentA: Double,
    farFieldRangeM: Double = 1.0,
  ): EmResult<DipoleAntennaResult> {
    if (!frequencyHz.isFinite() || frequencyHz <= 0.0 || !peakCurrentA.isFinite() || peakCurrentA < 0.0 ||
      !farFieldRangeM.isFinite() || farFieldRangeM <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require f, range > 0 and current >= 0"))
    }
    val lambda = PhysicalConstants.SPEED_OF_LIGHT_C / frequencyHz
    val lengthM = 0.5 * lambda
    val rRad = HALF_WAVE_DIPOLE_RRAD_OHM
    val d = HALF_WAVE_DIPOLE_DIRECTIVITY
    val pRad = 0.5 * rRad * peakCurrentA * peakCurrentA
    val sPeak = pRad * d / (4.0 * PI * farFieldRangeM * farFieldRangeM)
    val fraunhofer = 2.0 * lengthM * lengthM / lambda
    return EmResult.Ok(
      DipoleAntennaResult(
        wavelengthM = lambda,
        radiationResistanceOhm = rRad,
        directivityLinear = d,
        directivityDbi = 10.0 * log10(d),
        radiatedPowerW = pRad,
        peakFarFieldPowerDensityWPerM2 = sPeak,
        fraunhoferDistanceM = fraunhofer,
      ),
    )
  }

  /** Non-relativistic Larmor radiated power `P = q² a² / (6 π ε₀ c³)`. */
  fun larmorRadiatedPowerW(chargeC: Double, accelerationMps2: Double): EmResult<Double> {
    if (!chargeC.isFinite() || !accelerationMps2.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("chargeC and accelerationMps2 must be finite"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    return EmResult.Ok((chargeC * chargeC * accelerationMps2 * accelerationMps2) / (6.0 * PI * eps0 * c * c * c))
  }

  /**
   * Executes a **2D `TM_z` PEC** Yee-grid FDTD simulation by delegating directly to EF-5
   * [MaxwellFdtd2DSolver]. Does NOT implement 3D FDTD or open-boundary PML/Mur absorption.
   */
  fun simulateFdtd2DTmz(config: Fdtd2DTmzConfig): EmResult<Fdtd2DTmzSimulationResult> {
    val res = MaxwellFdtd2DSolver.simulate(
      grid = config.grid,
      dt = config.dtS,
      steps = config.steps,
      relativePermittivity = config.relativePermittivity,
      relativePermeability = config.relativePermeability,
      conductivitySPerM = config.conductivitySPerM,
      initialEz = config.initialEzVPerM,
      sourceJz = config.sourceJzAPerM2,
      boundary = config.boundary,
      allowUnstableDt = config.allowUnstableDt,
    )
    return when (res) {
      is SparseResult.Err -> {
        val failure = res.failure
        if (failure is SparseFailure.InvalidInput && failure.detail.contains("CFL", ignoreCase = true)) {
          EmResult.Err(EmFailure.StabilityViolation(failure.detail))
        } else {
          EmResult.Err(EmFailure.SparseSolverError(failure))
        }
      }
      is SparseResult.Ok -> {
        val s = res.value
        EmResult.Ok(
          Fdtd2DTmzSimulationResult(
            grid = s.grid,
            stepsCompleted = s.stepsCompleted,
            finalTimeS = s.finalTime,
            dtS = s.dt,
            cflLimitDtS = s.cflLimitDt,
            courantNumber = s.courantNumber,
            cflSatisfied = s.cflSatisfied,
            electricEnergyJPerM = s.electricEnergy,
            magneticEnergyJPerM = s.magneticEnergy,
            totalEnergyJPerM = s.totalEnergy,
            maxAbsEzVPerM = s.maxAbsEz,
            stable = s.stable,
            diagnostic = s.diagnostic,
            ezData = s.copyEz(),
            hxData = s.copyHx(),
            hyData = s.copyHy(),
            totalEnergyHistory = s.peakEnergyHistory.copyOf(),
          ),
        )
      }
    }
  }

  private fun evaluateWaveguideDispersion(
    modeType: WaveguideModeType,
    m: Int,
    n: Int,
    kc: Double,
    frequencyHz: Double,
    relativePermittivity: Double,
    relativePermeability: Double,
    besselZero: Double?,
  ): EmResult<WaveguideModeResult> {
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    val omega = 2.0 * PI * frequencyHz
    val cMedium = 1.0 / sqrt(eps * mu)
    val k = omega / cMedium
    val fc = kc / (2.0 * PI * sqrt(eps * mu))
    val diff = k * k - kc * kc
    return if (diff > 0.0) {
      val beta = sqrt(diff)
      val vp = omega / beta
      val vg = cMedium * cMedium / vp
      val lambdaG = 2.0 * PI / beta
      val zWave = if (modeType == WaveguideModeType.TE) {
        Complex.ofReal(omega * mu / beta)
      } else {
        Complex.ofReal(beta / (omega * eps))
      }
      EmResult.Ok(
        WaveguideModeResult(
          modeType = modeType,
          m = m,
          n = n,
          frequencyHz = frequencyHz,
          cutoffFrequencyHz = fc,
          cutoffWavenumberRadPerM = kc,
          isPropagating = true,
          propagationConstantBetaRadPerM = beta,
          attenuationAlphaNpPerM = 0.0,
          guideWavelengthM = lambdaG,
          phaseVelocityMps = vp,
          groupVelocityMps = vg,
          waveImpedanceOhm = zWave,
          besselZeroUsed = besselZero,
        ),
      )
    } else if (diff < 0.0) {
      val alpha = sqrt(-diff)
      val zWave = if (modeType == WaveguideModeType.TE) {
        Complex.ofImag(omega * mu / alpha)
      } else {
        Complex.ofImag(-alpha / (omega * eps))
      }
      EmResult.Ok(
        WaveguideModeResult(
          modeType = modeType,
          m = m,
          n = n,
          frequencyHz = frequencyHz,
          cutoffFrequencyHz = fc,
          cutoffWavenumberRadPerM = kc,
          isPropagating = false,
          propagationConstantBetaRadPerM = 0.0,
          attenuationAlphaNpPerM = alpha,
          guideWavelengthM = null,
          phaseVelocityMps = null,
          groupVelocityMps = null,
          waveImpedanceOhm = zWave,
          besselZeroUsed = besselZero,
        ),
      )
    } else {
      val zWave = if (modeType == WaveguideModeType.TE) Complex.ofReal(Double.POSITIVE_INFINITY) else Complex.ZERO
      EmResult.Ok(
        WaveguideModeResult(
          modeType = modeType,
          m = m,
          n = n,
          frequencyHz = frequencyHz,
          cutoffFrequencyHz = fc,
          cutoffWavenumberRadPerM = kc,
          isPropagating = false,
          propagationConstantBetaRadPerM = 0.0,
          attenuationAlphaNpPerM = 0.0,
          guideWavelengthM = null,
          phaseVelocityMps = null,
          groupVelocityMps = null,
          waveImpedanceOhm = zWave,
          besselZeroUsed = besselZero,
        ),
      )
    }
  }
}
