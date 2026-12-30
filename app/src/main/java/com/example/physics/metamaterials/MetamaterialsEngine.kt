package com.example.physics.metamaterials

import com.example.physics.foundations.ComplexLaResult
import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.HermitianEigenSolver
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import com.example.physics.math.ComplexFunctions
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engine for metamaterials and advanced dispersive/anisotropic electromagnetic
 * media covering curriculum **`O86`** and directly related constitutive-media concepts.
 *
 * **Phasor & sign convention (explicit, matching EF-10/EF-11):**
 * - Harmonic time dependence **`e^{+j ω t}`** (`∂/∂t → +j ω`).
 * - Passive linear media satisfy **`ε_r = ε_r' - j ε_r''`** (`ε_r'' >= 0`) and
 *   **`μ_r = μ_r' - j μ_r''`** (`μ_r'' >= 0`).
 * - Propagation factor is **`e^{-j k z}`** with complex wavenumber `k = (ω / c) n = β - j α`,
 *   where attenuation satisfies **`α = -(ω / c) Im(n) >= 0`**.
 * - Passive wave impedance `η = Z₀ √(μ_r / ε_r)` chooses the branch with **`Re(η) >= 0`**.
 *
 * **Scope & reuse notes:**
 * - Reuses [PhysicalConstants], [Complex]/[ComplexFunctions], [ComplexMatrix], and EF-4
 *   [HermitianEigenSolver].
 * - Standard uniaxial crystal waveplates, double refraction walk-off, and optical activity
 *   (`O59–O61`) remain in `com.example.physics.optics.AnisotropicOpticsEngine` (not duplicated here).
 * - Simple constitutive models (Drude, Lorentz, SRR) describe **homogenized effective responses**
 *   and do **not** by themselves guarantee a physically realizable/fabricable metamaterial unit cell.
 */
object MetamaterialsEngine {
  private const val EPS_TOL = 1e-12
  private const val MODEL_NOTE =
    "Homogenized effective constitutive model (e^{+jωt}); requires subwavelength lattice a << λ₀ and does not prove fabrication realizability."

  // -------------------------------------------------------------------------
  // Dispersive constitutive models (Drude, Lorentz, SRR, DNG)
  // -------------------------------------------------------------------------

  /** Drude relative permittivity `ε_r(ω) = ε_∞ - ω_p² / (ω (ω - j γ))` (`e^{+jωt}`). */
  fun drudePermittivity(omegaRadPerS: Double, params: DrudeParams): MetamaterialResult<Complex> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !params.omegaPRadPerS.isFinite() || params.omegaPRadPerS < 0.0 ||
      !params.gammaRadPerS.isFinite() || params.gammaRadPerS < 0.0 ||
      !params.epsInfinity.isFinite() || params.epsInfinity < 1.0
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require ω > 0, ω_p >= 0, γ >= 0, ε_∞ >= 1"))
    }
    val denom = Complex(omegaRadPerS * omegaRadPerS, -omegaRadPerS * params.gammaRadPerS)
    val wp2 = params.omegaPRadPerS * params.omegaPRadPerS
    return MetamaterialResult.Ok(Complex.ofReal(params.epsInfinity) - (Complex.ofReal(wp2) / denom))
  }

  /** Analytic derivative `dε_r/dω` for the Drude permittivity model (`e^{+jωt}`). */
  fun drudePermittivityDerivative(omegaRadPerS: Double, params: DrudeParams): MetamaterialResult<Complex> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !params.omegaPRadPerS.isFinite() || params.omegaPRadPerS < 0.0 ||
      !params.gammaRadPerS.isFinite() || params.gammaRadPerS < 0.0
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require ω > 0, ω_p >= 0, γ >= 0"))
    }
    val w = Complex(omegaRadPerS, 0.0)
    val wMinusJg = Complex(omegaRadPerS, -params.gammaRadPerS)
    val denom = (w * wMinusJg) * (w * wMinusJg)
    val dDenom = Complex(2.0 * omegaRadPerS, -params.gammaRadPerS)
    val wp2 = params.omegaPRadPerS * params.omegaPRadPerS
    return MetamaterialResult.Ok(dDenom * (wp2) / denom)
  }

  /** Lorentz oscillator relative permittivity `ε_r(ω) = ε_∞ + ω_p² / (ω₀² - ω² + j γ ω)` (`e^{+jωt}`). */
  fun lorentzPermittivity(omegaRadPerS: Double, params: LorentzParams): MetamaterialResult<Complex> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !params.omega0RadPerS.isFinite() || params.omega0RadPerS <= 0.0 ||
      !params.omegaPRadPerS.isFinite() || params.omegaPRadPerS < 0.0 ||
      !params.gammaRadPerS.isFinite() || params.gammaRadPerS < 0.0 ||
      !params.epsInfinity.isFinite() || params.epsInfinity < 1.0
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require ω, ω₀ > 0, ω_p, γ >= 0, ε_∞ >= 1"))
    }
    val denom = Complex(
      params.omega0RadPerS * params.omega0RadPerS - omegaRadPerS * omegaRadPerS,
      params.gammaRadPerS * omegaRadPerS,
    )
    if (denom.abs() == 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.Singularity("Undamped Lorentz pole at ω = ω₀"))
    }
    return MetamaterialResult.Ok(Complex.ofReal(params.epsInfinity) + Complex.ofReal(params.omegaPRadPerS * params.omegaPRadPerS) / denom)
  }

  /**
   * Split-ring resonator effective relative permeability (`e^{+jωt}`):
   * `μ_r(ω) = 1 - F ω² / (ω² - ω₀² - j γ ω)`.
   */
  fun splitRingPermeability(
    omegaRadPerS: Double,
    params: SplitRingPermeabilityParams,
  ): MetamaterialResult<Complex> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !params.fillingFactorF.isFinite() || params.fillingFactorF <= 0.0 || params.fillingFactorF >= 1.0 ||
      !params.omega0RadPerS.isFinite() || params.omega0RadPerS <= 0.0 ||
      !params.gammaRadPerS.isFinite() || params.gammaRadPerS < 0.0
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require ω, ω₀ > 0, F in (0, 1), γ >= 0"))
    }
    val w2 = omegaRadPerS * omegaRadPerS
    val denom = Complex(w2 - params.omega0RadPerS * params.omega0RadPerS, -params.gammaRadPerS * omegaRadPerS)
    if (denom.abs() == 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.Singularity("Undamped SRR resonance pole at ω = ω₀"))
    }
    return MetamaterialResult.Ok(Complex.ONE - Complex.ofReal(params.fillingFactorF * w2) / denom)
  }

  /** Analytic derivative `dμ_r/dω` for the split-ring resonator permeability model. */
  fun splitRingPermeabilityDerivative(
    omegaRadPerS: Double,
    params: SplitRingPermeabilityParams,
  ): MetamaterialResult<Complex> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !params.fillingFactorF.isFinite() || params.fillingFactorF <= 0.0 || params.fillingFactorF >= 1.0 ||
      !params.omega0RadPerS.isFinite() || params.omega0RadPerS <= 0.0 ||
      !params.gammaRadPerS.isFinite() || params.gammaRadPerS < 0.0
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require ω, ω₀ > 0, F in (0, 1), γ >= 0"))
    }
    val w02 = params.omega0RadPerS * params.omega0RadPerS
    val w2 = omegaRadPerS * omegaRadPerS
    val denom = Complex(w2 - w02, -params.gammaRadPerS * omegaRadPerS)
    if (denom.abs() == 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.Singularity("Undamped SRR pole at ω = ω₀"))
    }
    val num = Complex(2.0 * w02, params.gammaRadPerS * omegaRadPerS) * (params.fillingFactorF * omegaRadPerS)
    return MetamaterialResult.Ok(num / (denom * denom))
  }

  /**
   * Evaluates a general isotropic dispersive medium `(ε_r, μ_r)` at angular frequency `ω`,
   * selecting the physically passive branch (`Im(n) <= 0`, `Re(η) >= 0` under `e^{+jωt}`).
   *
   * Correctly distinguishes:
   * - `ENG` (`ε' < 0, μ' > 0`): evanescent metal/plasmonic, **NOT** negative-index propagation.
   * - `DNG` (`ε' < 0, μ' < 0`): backward wave where `Re(n) < 0` and `k · S < 0`.
   * - Exact Depine–Lakhtakia condition `ε_r'|μ_r| + μ_r'|ε_r| < 0` for lossy negative index.
   */
  fun analyzeConstitutivePoint(
    epsR: Complex,
    muR: Complex,
    omegaRadPerS: Double,
    dEpsDOmega: Complex? = null,
    dMuDOmega: Complex? = null,
  ): MetamaterialResult<ConstitutiveResponse> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !epsR.re.isFinite() || !epsR.im.isFinite() ||
      !muR.re.isFinite() || !muR.im.isFinite()
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require finite ω > 0 and finite ε_r, μ_r"))
    }
    if (epsR.abs() == 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.Singularity("ε_r == 0 (epsilon-near-zero pole in impedance η)"))
    }

    val quadrant = when {
      epsR.re >= 0.0 && muR.re >= 0.0 -> MediaQuadrant.DPS
      epsR.re < 0.0 && muR.re >= 0.0 -> MediaQuadrant.ENG
      epsR.re >= 0.0 && muR.re < 0.0 -> MediaQuadrant.MNG
      else -> MediaQuadrant.DNG
    }

    // Depine-Lakhtakia exact negative-index condition (invariant under phasor sign convention)
    val dlValue = epsR.re * muR.abs() + muR.re * epsR.abs()
    val negIndex = dlValue < -EPS_TOL

    // Select passive branch of sqrt(epsR * muR): under e^{+jωt}, Im(n) <= 0; if lossless, match sign of Re(n)
    var n = ComplexFunctions.sqrt(epsR * muR)
    if (n.im > EPS_TOL) {
      n = -n
    } else if (abs(n.im) <= EPS_TOL) {
      if (quadrant == MediaQuadrant.DNG && n.re > 0.0) n = -n
      if (quadrant == MediaQuadrant.DPS && n.re < 0.0) n = -n
    }
    // For passive lossy media, ensure Im(n) <= 0 strictly
    if (n.im > 0.0 && abs(n.im) <= EPS_TOL) {
      n = Complex(n.re, 0.0)
    }

    // Passive impedance branch Re(η) >= 0 (or Im(η) > 0 for lossless reactive ENG/MNG)
    var eta = ComplexFunctions.sqrt(muR / epsR) * PhysicalConstants.VACUUM_IMPEDANCE_Z0
    if (eta.re < -EPS_TOL || (abs(eta.re) <= EPS_TOL && quadrant == MediaQuadrant.ENG && eta.im < 0.0)) {
      eta = -eta
    }

    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val beta = omegaRadPerS * n.re / c
    val alpha = maxOf(0.0, -omegaRadPerS * n.im / c)
    val vp = if (abs(beta) > 0.0) omegaRadPerS / beta else Double.POSITIVE_INFINITY

    val vg = if (dEpsDOmega != null && dMuDOmega != null &&
      dEpsDOmega.re.isFinite() && dEpsDOmega.im.isFinite() &&
      dMuDOmega.re.isFinite() && dMuDOmega.im.isFinite()
    ) {
      // Lossless/low-loss real-part group velocity: dn/dω = (μ' dε'/dω + ε' dμ'/dω) / (2 n')
      if (abs(n.re) > EPS_TOL) {
        val dndw = (muR.re * dEpsDOmega.re + epsR.re * dMuDOmega.re) / (2.0 * n.re)
        val nGroup = n.re + omegaRadPerS * dndw
        if (abs(nGroup) > EPS_TOL) c / nGroup else Double.POSITIVE_INFINITY
      } else {
        null
      }
    } else {
      null
    }

    val isPassive = epsR.im <= EPS_TOL && muR.im <= EPS_TOL && eta.re >= -EPS_TOL
    val alignment = if (negIndex || quadrant == MediaQuadrant.DNG) -1 else +1

    return MetamaterialResult.Ok(
      ConstitutiveResponse(
        omegaRadPerS = omegaRadPerS,
        epsR = epsR,
        muR = muR,
        quadrant = quadrant,
        refractiveIndex = n,
        impedanceOhm = eta,
        betaRadPerM = beta,
        alphaNpPerM = alpha,
        phaseVelocityMps = vp,
        groupVelocityMps = vg,
        satisfiesNegativeIndexCriterion = negIndex,
        isPassive = isPassive,
        wavevectorPoyntingAlignment = alignment,
        modelNote = MODEL_NOTE,
      ),
    )
  }

  /** Evaluates a Drude-electric + SRR-magnetic left-handed metamaterial candidate at `ω`. */
  fun analyzeDrudeSrrMedium(
    omegaRadPerS: Double,
    drude: DrudeParams,
    srr: SplitRingPermeabilityParams,
  ): MetamaterialResult<ConstitutiveResponse> {
    val eps = when (val r = drudePermittivity(omegaRadPerS, drude)) {
      is MetamaterialResult.Ok -> r.value
      is MetamaterialResult.Err -> return r
    }
    val dEps = when (val r = drudePermittivityDerivative(omegaRadPerS, drude)) {
      is MetamaterialResult.Ok -> r.value
      is MetamaterialResult.Err -> return r
    }
    val mu = when (val r = splitRingPermeability(omegaRadPerS, srr)) {
      is MetamaterialResult.Ok -> r.value
      is MetamaterialResult.Err -> return r
    }
    val dMu = when (val r = splitRingPermeabilityDerivative(omegaRadPerS, srr)) {
      is MetamaterialResult.Ok -> r.value
      is MetamaterialResult.Err -> return r
    }
    return analyzeConstitutivePoint(eps, mu, omegaRadPerS, dEps, dMu)
  }

  // -------------------------------------------------------------------------
  // Negative refraction & wavevector vs Poynting-vector distinction
  // -------------------------------------------------------------------------

  /**
   * Computes Snell's law refraction for a planar interface in the `x–z` plane (normal `+z`,
   * incident wave in medium 1 from `z < 0` with `x`-component `sin θ₁ >= 0`).
   *
   * When `n₂ < 0` (DNG), the Poynting energy ray bends to the **same side** of the normal
   * (`S₂.x < 0` when `n₁ > 0`), while the wavevector points backward toward the interface (`k₂.z < 0`).
   */
  fun negativeRefractionSnell(
    n1Real: Double,
    n2Real: Double,
    theta1Rad: Double,
  ): MetamaterialResult<NegativeRefractionResult> {
    if (!n1Real.isFinite() || n1Real == 0.0 || !n2Real.isFinite() || n2Real == 0.0 ||
      !theta1Rad.isFinite() || theta1Rad !in 0.0..(PI / 2.0)
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require finite non-zero indices and θ₁ in [0, π/2]"))
    }
    val sin2 = (n1Real / n2Real) * sin(theta1Rad)
    if (abs(sin2) > 1.0) {
      return MetamaterialResult.Ok(
        NegativeRefractionResult(
          n1Real = n1Real,
          n2Real = n2Real,
          incidentAngleRad = theta1Rad,
          isTotalInternalReflection = true,
          refractedRayAngleRad = null,
          refractedWavevectorDir = null,
          refractedPoyntingDir = null,
          isNegativeRefraction = false,
        ),
      )
    }
    val theta2 = asin(sin2) // signed: negative when n1*n2 < 0
    val sDir = Vec3(sin(theta2), 0.0, cos(theta2)) // energy always moves into +z (cos >= 0)
    val kDir = if (n2Real < 0.0) -sDir else sDir
    return MetamaterialResult.Ok(
      NegativeRefractionResult(
        n1Real = n1Real,
        n2Real = n2Real,
        incidentAngleRad = theta1Rad,
        isTotalInternalReflection = false,
        refractedRayAngleRad = theta2,
        refractedWavevectorDir = kDir,
        refractedPoyntingDir = sDir,
        isNegativeRefraction = (n1Real * n2Real) < 0.0,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Homogenization & Effective-Medium Approximations (EMT)
  // -------------------------------------------------------------------------

  /** Checks whether lattice period `a` is sufficiently subwavelength relative to `λ₀`. */
  fun checkHomogenizationValidity(
    latticePeriodM: Double,
    freeSpaceWavelengthM: Double,
    maxAllowedRatio: Double = 0.1,
  ): MetamaterialResult<HomogenizationCheck> {
    if (!latticePeriodM.isFinite() || latticePeriodM <= 0.0 ||
      !freeSpaceWavelengthM.isFinite() || freeSpaceWavelengthM <= 0.0 ||
      !maxAllowedRatio.isFinite() || maxAllowedRatio <= 0.0 || maxAllowedRatio >= 1.0
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require a > 0, λ₀ > 0, maxAllowedRatio in (0, 1)"))
    }
    val ratio = latticePeriodM / freeSpaceWavelengthM
    val regime = when {
      ratio <= 0.05 -> "Deep-subwavelength (homogenization strongly valid)"
      ratio <= maxAllowedRatio -> "Subwavelength (homogenization approximately valid)"
      ratio < 0.5 -> "Resonant/mesoscopic (spatial dispersion likely; EMT unreliable)"
      else -> "Diffractive/photonic-crystal regime (EMT invalid)"
    }
    return MetamaterialResult.Ok(
      HomogenizationCheck(
        latticePeriodM = latticePeriodM,
        freeSpaceWavelengthM = freeSpaceWavelengthM,
        sizeToWavelengthRatio = ratio,
        maxAllowedRatio = maxAllowedRatio,
        isHomogenizationValid = ratio <= maxAllowedRatio,
        regimeLabel = regime,
      ),
    )
  }

  /** Maxwell–Garnett effective permittivity for dilute spherical inclusions (`f << 1`). */
  fun maxwellGarnett(
    epsHost: Complex,
    epsInclusion: Complex,
    fillFraction: Double,
  ): MetamaterialResult<EffectiveMediumResult> {
    if (!fillFraction.isFinite() || fillFraction !in 0.0..1.0) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("fillFraction must be in [0, 1]"))
    }
    val delta = epsInclusion - epsHost
    val sum = epsInclusion + epsHost * 2.0
    val denom = sum - delta * fillFraction
    if (denom.abs() == 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.Singularity("Maxwell-Garnett Fröhlich resonance denominator is zero"))
    }
    val epsEff = epsHost * ((sum + delta * (2.0 * fillFraction)) / denom)
    val valid = fillFraction <= 0.3
    return MetamaterialResult.Ok(
      EffectiveMediumResult(
        epsEffective = epsEff,
        modelName = "Maxwell-Garnett (3D spherical inclusions)",
        fillFraction = fillFraction,
        withinTypicalValidityLimit = valid,
        validityNote = if (valid) "Dilute limit satisfied (f <= 0.3)" else "Warning: f > 0.3 violates dilute-inclusion assumption",
      ),
    )
  }

  /** Bruggeman symmetric effective-medium approximation for two-component mixtures (3D spheres). */
  fun bruggemanEffectivePermittivity(
    eps1: Complex,
    eps2: Complex,
    fillFraction1: Double,
  ): MetamaterialResult<EffectiveMediumResult> {
    if (!fillFraction1.isFinite() || fillFraction1 !in 0.0..1.0) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("fillFraction1 must be in [0, 1]"))
    }
    val f1 = fillFraction1
    val f2 = 1.0 - f1
    // 2 ε² + b ε - ε1 ε2 = 0, where b = (3 f1 - 1) ε1 + (3 f2 - 1) ε2  -> negate linear coeff:
    val b = eps1 * (-(3.0 * f1 - 1.0)) + eps2 * (-(3.0 * f2 - 1.0))
    val disc = ComplexFunctions.sqrt(b * b + (eps1 * eps2) * 8.0)
    val r1 = (-b + disc) / 4.0
    val r2 = (-b - disc) / 4.0
    // Select passive branch under e^{+jωt} (Im <= 0, Re > 0 preference for dielectric mixtures)
    val epsEff = when {
      r1.im <= EPS_TOL && r2.im > EPS_TOL -> r1
      r2.im <= EPS_TOL && r1.im > EPS_TOL -> r2
      r1.re >= r2.re -> r1
      else -> r2
    }
    return MetamaterialResult.Ok(
      EffectiveMediumResult(
        epsEffective = epsEff,
        modelName = "Bruggeman symmetric EMT (3D spherical inclusions)",
        fillFraction = f1,
        withinTypicalValidityLimit = true,
        validityNote = "Valid across full fill fraction for subwavelength random two-phase media (a << λ₀)",
      ),
    )
  }

  /** Subwavelength periodic bilayer effective uniaxial tensor `(ε_∥, ε_⊥)` (hyperbolic check). */
  fun multilayerEffectiveMedium(
    eps1: Complex,
    eps2: Complex,
    thickness1M: Double,
    thickness2M: Double,
    omegaRadPerS: Double,
  ): MetamaterialResult<MultilayerEffectiveMediumResult> {
    if (!thickness1M.isFinite() || thickness1M <= 0.0 || !thickness2M.isFinite() || thickness2M <= 0.0 ||
      !omegaRadPerS.isFinite() || omegaRadPerS <= 0.0
    ) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Require positive layer thicknesses and ω > 0"))
    }
    val period = thickness1M + thickness2M
    val f1 = thickness1M / period
    val f2 = thickness2M / period
    val epsPar = eps1 * f1 + eps2 * f2
    val invSum = (Complex.ONE / eps1) * f1 + (Complex.ONE / eps2) * f2
    if (invSum.abs() == 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.Singularity("Harmonic mean denominator is zero"))
    }
    val epsPerp = Complex.ONE / invSum
    val lambda0 = 2.0 * PI * PhysicalConstants.SPEED_OF_LIGHT_C / omegaRadPerS
    val homog = when (val h = checkHomogenizationValidity(period, lambda0)) {
      is MetamaterialResult.Ok -> h.value
      is MetamaterialResult.Err -> return h
    }
    val isHmm = (epsPar.re * epsPerp.re) < 0.0
    return MetamaterialResult.Ok(
      MultilayerEffectiveMediumResult(
        epsParallel = epsPar,
        epsPerpendicular = epsPerp,
        isHyperbolicCandidate = isHmm,
        homogenization = homog,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Layered-media 2×2 Characteristic Transfer Matrix (normal incidence)
  // -------------------------------------------------------------------------

  /**
   * Computes exact normal-incidence reflection, transmission, and absorptance through an arbitrary
   * stack of homogeneous (DPS, ENG, MNG, or DNG) slabs using the 2×2 characteristic transfer matrix.
   */
  fun layeredSlabTransferMatrix(
    layers: List<LayerSpec>,
    omegaRadPerS: Double,
    incidentImpedanceOhm: Complex = Complex.ofReal(PhysicalConstants.VACUUM_IMPEDANCE_Z0),
    substrateImpedanceOhm: Complex = Complex.ofReal(PhysicalConstants.VACUUM_IMPEDANCE_Z0),
  ): MetamaterialResult<LayeredTmmResult> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("omegaRadPerS must be finite and > 0"))
    }
    var m = ComplexMatrix.identity(2)
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    for (layer in layers) {
      if (!layer.thicknessM.isFinite() || layer.thicknessM < 0.0) {
        return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Layer thickness must be finite and >= 0"))
      }
      val props = when (val r = analyzeConstitutivePoint(layer.epsR, layer.muR, omegaRadPerS)) {
        is MetamaterialResult.Ok -> r.value
        is MetamaterialResult.Err -> return r
      }
      val k = props.refractiveIndex * (omegaRadPerS / c)
      val delta = k * layer.thicknessM
      val cosD = ComplexFunctions.cos(delta)
      val sinD = ComplexFunctions.sin(delta)
      val eta = props.impedanceOhm
      val layerMat = ComplexMatrix.fromRows(
        arrayOf(
          arrayOf(cosD, Complex(0.0, 1.0) * eta * sinD),
          arrayOf(Complex(0.0, 1.0) * sinD / eta, cosD),
        ),
      )
      m = m * layerMat
    }
    val m11 = m[0, 0]
    val m12 = m[0, 1]
    val m21 = m[1, 0]
    val m22 = m[1, 1]
    val eta0 = incidentImpedanceOhm
    val etaS = substrateImpedanceOhm
    val denom = m11 + m12 / etaS + m21 * eta0 + m22 * (eta0 / etaS)
    if (denom.abs() == 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.Singularity("TMM denominator vanished"))
    }
    val gamma = (m11 + m12 / etaS - m21 * eta0 - m22 * (eta0 / etaS)) / denom
    val tau = Complex.ofReal(2.0) / denom
    val reflectance = gamma.absSquared()
    val y0Re = (Complex.ONE / eta0.conj()).re
    val ySRe = (Complex.ONE / etaS.conj()).re
    val transmittance = (ySRe / y0Re) * tau.absSquared()
    val absorptance = 1.0 - reflectance - transmittance
    return MetamaterialResult.Ok(
      LayeredTmmResult(
        reflectionCoeff = gamma,
        transmissionCoeff = tau,
        reflectanceR = reflectance,
        transmittanceT = transmittance,
        absorptanceA = absorptance,
        isPassiveConsistent = reflectance + transmittance <= 1.0 + 1e-9,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Anisotropic & gyrotropic tensor eigenmodes (reusing EF-4 HermitianEigenSolver)
  // -------------------------------------------------------------------------

  /**
   * Computes principal constitutive values and orthonormal polarization eigenvectors of a 3×3
   * Hermitian permittivity/permeability tensor via EF-4 [HermitianEigenSolver].
   */
  fun anisotropicHermitianEigenmodes(tensor3x3: ComplexMatrix): MetamaterialResult<AnisotropicTensorResult> {
    if (tensor3x3.rows != 3 || tensor3x3.cols != 3) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Expected 3×3 constitutive tensor"))
    }
    val eig = when (val r = HermitianEigenSolver.solve(tensor3x3)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return MetamaterialResult.Err(MetamaterialFailure.EigenSolverError(r.failure.toString()))
    }
    val vals = eig.copyEigenvalues()
    val vecs = Array(3) { i -> eig.copyEigenvector(i) }
    val spread = abs(vals[2] - vals[0])
    val scale = maxOf(1.0, abs(vals[0]), abs(vals[2]))
    val isBirefringent = spread > 1e-6 * scale
    val isIndefinite = vals[0] < 0.0 && vals[2] > 0.0
    var maxImagOff = 0.0
    for (r in 0..2) {
      for (c in 0..2) {
        if (r != c) maxImagOff = maxOf(maxImagOff, abs(tensor3x3[r, c].im))
      }
    }
    val vMat = eig.copyEigenvectors()
    val vd = vMat.adjoint() * vMat
    var unitarityRes = 0.0
    for (i in 0..2) for (j in 0..2) {
      val expected = if (i == j) 1.0 else 0.0
      unitarityRes = maxOf(unitarityRes, hypot(vd[i, j].re - expected, vd[i, j].im))
    }
    return MetamaterialResult.Ok(
      AnisotropicTensorResult(
        eigenvaluesData = vals,
        eigenvectorsData = vecs,
        unitarityResidual = unitarityRes,
        isBirefringent = isBirefringent,
        isIndefiniteOrHyperbolic = isIndefinite,
        isGyrotropic = maxImagOff > 1e-9 * scale,
      ),
    )
  }

  /**
   * Circularly polarized eigenmodes `n_± = √(ε_d ± g)` for propagation parallel to the bias axis
   * in a gyrotropic medium `ε = [[ε_d, j g, 0], [-j g, ε_d, 0], [0, 0, ε_zz]]`.
   */
  fun gyrotropicFaradayModes(
    epsDiagonal: Complex,
    epsGyrotropicG: Complex,
    omegaRadPerS: Double,
  ): MetamaterialResult<GyrotropicEigenmodeResult> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("omegaRadPerS must be finite and > 0"))
    }
    val nPlus = ComplexFunctions.sqrt(epsDiagonal + epsGyrotropicG)
    val nMinus = ComplexFunctions.sqrt(epsDiagonal - epsGyrotropicG)
    val k0 = omegaRadPerS / PhysicalConstants.SPEED_OF_LIGHT_C
    val dk = k0 * (nPlus.re - nMinus.re)
    return MetamaterialResult.Ok(
      GyrotropicEigenmodeResult(
        nPlus = nPlus,
        nMinus = nMinus,
        specificRotationRadPerM = 0.5 * dk,
        wavevectorSplitRadPerM = dk,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Passivity & Kramers–Kronig discrete consistency check
  // -------------------------------------------------------------------------

  /**
   * Verifies passivity (`Im(ε_r) <= 0` for `e^{+jωt}`) across sampled positive frequencies and
   * estimates the subtracted principal-value Kramers–Kronig relation at interior index [probeIndex]:
   *
   * `ε'(ω₀) - ε_∞ ≈ -(2 / π) ∫ [ω Im(ε(ω)) - ω₀ Im(ε(ω₀))] / (ω² - ω₀²) dω`
   * (minus sign arises from the `e^{+jωt}` convention where `Im(ε) <= 0` for lossy media).
   */
  fun checkPassivityAndKramersKronig(
    omegasRadPerS: DoubleArray,
    epsSamples: Array<Complex>,
    epsInfinity: Double = 1.0,
    probeIndex: Int = omegasRadPerS.size / 2,
  ): MetamaterialResult<PassivityCausalityReport> {
    if (omegasRadPerS.size < 5 || omegasRadPerS.size != epsSamples.size) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("Need >= 5 matching frequency/permittivity samples"))
    }
    if (probeIndex !in 1 until omegasRadPerS.size - 1) {
      return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("probeIndex must be an interior index"))
    }
    var maxViolation = 0.0
    for (i in omegasRadPerS.indices) {
      if (i > 0 && omegasRadPerS[i] <= omegasRadPerS[i - 1]) {
        return MetamaterialResult.Err(MetamaterialFailure.InvalidInput("omegasRadPerS must be strictly increasing"))
      }
      if (epsSamples[i].im > maxViolation) maxViolation = epsSamples[i].im
    }
    val w0 = omegasRadPerS[probeIndex]
    val im0 = epsSamples[probeIndex].im
    val integrand = DoubleArray(omegasRadPerS.size) { i ->
      val w = omegasRadPerS[i]
      if (i == probeIndex) {
        // Finite-difference L'Hopital limit at w = w0: [Im(w0) + w0 * dIm/dw] / (2 w0)
        val dw = omegasRadPerS[i + 1] - omegasRadPerS[i - 1]
        val dIm = (epsSamples[i + 1].im - epsSamples[i - 1].im) / dw
        (im0 + w0 * dIm) / (2.0 * w0)
      } else {
        (w * epsSamples[i].im - w0 * im0) / (w * w - w0 * w0)
      }
    }
    var integral = 0.0
    for (i in 0 until omegasRadPerS.size - 1) {
      val dw = omegasRadPerS[i + 1] - omegasRadPerS[i]
      integral += 0.5 * (integrand[i] + integrand[i + 1]) * dw
    }
    val epsRealKk = epsInfinity - (2.0 / PI) * integral
    val actual = epsSamples[probeIndex].re
    val relRes = abs(actual - epsRealKk) / maxOf(1.0, abs(actual))
    return MetamaterialResult.Ok(
      PassivityCausalityReport(
        allPassive = maxViolation <= EPS_TOL,
        maxLossViolation = maxViolation,
        probedOmegaRadPerS = w0,
        epsRealActual = actual,
        epsRealFromKramersKronig = epsRealKk,
        kkRelativeResidual = relRes,
        note = "Truncated finite-band trapezoidal Kramers-Kronig check under e^{+jωt}; accuracy depends on bandwidth coverage.",
      ),
    )
  }
}
