package com.example.physics.plasma

import com.example.physics.electromagnetism.EmResult
import com.example.physics.electromagnetism.MagnetostaticsAndInductionEngine
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.AnalysisResult
import com.example.physics.math.Complex
import com.example.physics.math.ComplexFunctions
import com.example.physics.math.StabilityDiagnostics
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM plasma physics and magnetohydrodynamics (MHD) engine covering applicable
 * Branch EM competencies **`EM97–EM99`**.
 *
 * **Explicit model hierarchy:**
 * 1. `SINGLE_PARTICLE` — guiding-center drifts (`E×B`, `∇B`, curvature, `F×B`), adiabatic `μ_m`,
 *    mirror loss cone (reusing EF-11 [MagnetostaticsAndInductionEngine.cyclotronMotion]).
 * 2. `COLD_PLASMA` — collisional Drude-like dielectric `ε_r(ω)` (`e^{+jωt}` convention),
 *    electron plasma oscillations, Stix parameters `(R, L, P, S, D)`.
 * 3. `FLUID_PLASMA` — Bohm–Gross Langmuir waves & ion-acoustic waves (explicitly **omits**
 *    kinetic effects and collisionless Landau damping).
 * 4. `IDEAL_MHD` / `RESISTIVE_MHD` — dimensionless numbers (`β`, `R_m`, `S_L`), magnetic pressure &
 *    tension, Alfvén & magnetosonic wave speeds, equilibrium pressure balance, and validated **1D**
 *    magnetic diffusion and shear-Alfvén solvers (`∇·B = 0` exact in 1D slab geometry).
 *
 * **Scope notes:** Does NOT implement kinetic Vlasov/PIC plasma simulation, Landau damping rates,
 * plasma turbulence, or general 2D/3D nonlinear MHD CFD.
 */
object PlasmaAndMhdEngine {
  private const val EPS_TOL = 1e-12

  // -------------------------------------------------------------------------
  // Characteristic scales & dimensionless parameters (EM97–EM99 foundation)
  // -------------------------------------------------------------------------

  /** Computes characteristic scales, frequencies, Spitzer resistivity, `β`, `v_A`, and `c_s`. */
  fun computePlasmaScales(params: PlasmaParameters): PlasmaResult<PlasmaScalesResult> {
    val ne = params.electronDensityM3
    val te = params.electronTempK
    val ti = params.ionTempK
    val b = params.bFieldMagT
    val mi = params.ionMassKg
    val z = params.ionChargeNumberZ
    val lnL = params.coulombLogarithm

    if (!ne.isFinite() || ne <= 0.0 || !te.isFinite() || te <= 0.0 || !ti.isFinite() || ti <= 0.0 ||
      !b.isFinite() || b < 0.0 || !mi.isFinite() || mi <= 0.0 || !z.isFinite() || z <= 0.0 ||
      !lnL.isFinite() || lnL <= 0.0
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Require positive n_e, T_e, T_i, m_i, Z, lnΛ and B >= 0"))
    }

    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val kb = PhysicalConstants.BOLTZMANN_CONSTANT_KB
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val me = PhysicalConstants.ELECTRON_MASS_KG

    val ni = ne / z
    val rho = ni * mi + ne * me
    val pressure = (ne * kb * te) + (ni * kb * ti)

    val lambdaDe = sqrt(eps0 * kb * te / (ne * e * e))
    val lambdaDi = sqrt(eps0 * kb * ti / (ni * z * z * e * e))
    val lambdaD = 1.0 / sqrt(1.0 / (lambdaDe * lambdaDe) + 1.0 / (lambdaDi * lambdaDi))
    val nd = (4.0 / 3.0) * PI * ne * lambdaDe * lambdaDe * lambdaDe

    val wpe = sqrt(ne * e * e / (eps0 * me))
    val wpi = sqrt(ni * z * z * e * e / (eps0 * mi))
    val vte = sqrt(kb * te / me)
    val vti = sqrt(kb * ti / mi)

    val wce = e * b / me
    val wci = z * e * b / mi
    val rhoE = if (b > 0.0) vte / wce else null
    val rhoI = if (b > 0.0) vti / wci else null

    // NRL-standard SI Spitzer electron-ion collision frequency ν_ei = (n_e Z e⁴ lnΛ) / (3 (2π)^{3/2} ε₀² m_e^{1/2} (k_B T_e)^{3/2})
    val kTe = kb * te
    val nuEi = (ne * z * e.pow(4) * lnL) /
      (3.0 * (2.0 * PI).pow(1.5) * eps0 * eps0 * sqrt(me) * kTe.pow(1.5))
    val etaSpitzer = me * nuEi / (ne * e * e)

    val pMag = if (b > 0.0) b * b / (2.0 * mu0) else null
    val beta = if (pMag != null && pMag > 0.0) pressure / pMag else null
    val vA = if (b > 0.0) b / sqrt(mu0 * rho) else null
    val cs = sqrt((z * kb * te + 3.0 * kb * ti) / mi)

    return PlasmaResult.Ok(
      PlasmaScalesResult(
        modelLevel = PlasmaModelLevel.FLUID_PLASMA,
        ionDensityM3 = ni,
        massDensityKgPerM3 = rho,
        thermalPressurePa = pressure,
        electronDebyeLengthM = lambdaDe,
        ionDebyeLengthM = lambdaDi,
        totalDebyeLengthM = lambdaD,
        plasmaParameterND = nd,
        isWeaklyCoupledPlasma = nd > 10.0,
        electronPlasmaFreqRadPerS = wpe,
        electronPlasmaFreqHz = wpe / (2.0 * PI),
        ionPlasmaFreqRadPerS = wpi,
        electronCyclotronFreqRadPerS = wce,
        ionCyclotronFreqRadPerS = wci,
        electronThermalSpeedMps = vte,
        ionThermalSpeedMps = vti,
        electronLarmorRadiusM = rhoE,
        ionLarmorRadiusM = rhoI,
        electronIonCollisionFreqHz = nuEi,
        spitzerResistivityOhmM = etaSpitzer,
        magneticPressurePa = pMag,
        plasmaBeta = beta,
        alfvenSpeedMps = vA,
        ionSoundSpeedMps = cs,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Level 1: Single-particle motion & guiding-center drifts
  // -------------------------------------------------------------------------

  /**
   * Computes guiding-center drifts (`E×B`, `∇B`, curvature, and general `F×B`) plus the first
   * adiabatic invariant `μ_m = m v_⊥² / (2 B)` and optional magnetic-mirror loss-cone angle.
   * Reuses EF-11 [MagnetostaticsAndInductionEngine.cyclotronMotion].
   */
  fun guidingCenterDrifts(
    chargeC: Double,
    massKg: Double,
    velocityMps: Vec3,
    bFieldT: Vec3,
    eFieldVPerM: Vec3 = Vec3.ZERO,
    gradBPerM: Vec3 = Vec3.ZERO,
    curvatureVectorInvM: Vec3 = Vec3.ZERO,
    externalForceN: Vec3 = Vec3.ZERO,
    mirrorRatio: Double? = null,
  ): PlasmaResult<GuidingCenterDriftResult> {
    if (!gradBPerM.isFinite() || !curvatureVectorInvM.isFinite() || !externalForceN.isFinite()) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Gradient, curvature, and force vectors must be finite"))
    }
    if (mirrorRatio != null && (!mirrorRatio.isFinite() || mirrorRatio < 1.0)) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("mirrorRatio must be finite and >= 1.0"))
    }
    val cyc = when (val r = MagnetostaticsAndInductionEngine.cyclotronMotion(chargeC, massKg, velocityMps, bFieldT, eFieldVPerM)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return PlasmaResult.Err(PlasmaFailure.InvalidInput("Cyclotron calculation failed: ${r.failure}"))
    }
    val bMag = bFieldT.magnitude()
    val b2 = bMag * bMag
    val b3 = b2 * bMag
    val bHat = bFieldT / bMag
    val vPerp = cyc.vPerpMps
    val vPar = cyc.vParallelMps
    val muMag = 0.5 * massKg * vPerp * vPerp / bMag

    val vExB = cyc.driftVelocityMps ?: Vec3.ZERO
    // v_gradB = (μ_m / (q B²)) (B × ∇B)
    val vGradB = bFieldT.cross(gradBPerM) * (muMag / (chargeC * b2))
    // v_curv = (m v_∥² / (q B²)) (κ × B) where κ = (b̂·∇)b̂ = R_c / R_c²  (or b̂ × κ / B):
    // Standard form: v_curv = (m v_∥² / (q B)) (b̂ × (-κ)) = (m v_∥² / (q B²)) (R_c × B)/R_c²
    // For field line curving toward center of curvature: κ = -R_c / R_c², so R_c / R_c² = -κ => (-κ) × B = B × κ
    val vCurv = bHat.cross(curvatureVectorInvM) * (massKg * vPar * vPar / (chargeC * bMag))
    // v_F = (F × B) / (q B²)
    val vForce = externalForceN.cross(bFieldT) / (chargeC * b2)
    val total = vExB + vGradB + vCurv + vForce
    val lossCone = mirrorRatio?.let { asin(sqrt(1.0 / it)) }

    return PlasmaResult.Ok(
      GuidingCenterDriftResult(
        modelLevel = PlasmaModelLevel.SINGLE_PARTICLE,
        cyclotronFreqRadPerS = cyc.cyclotronFrequencyRadPerS,
        larmorRadiusM = cyc.larmorRadiusM,
        magneticMomentJPerT = muMag,
        eCrossBDriftMps = vExB,
        gradBDriftMps = vGradB,
        curvatureDriftMps = vCurv,
        externalForceDriftMps = vForce,
        totalPerpDriftMps = total,
        mirrorLossConeAngleRad = lossCone,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Level 2: Cold-plasma oscillations & magnetized Stix parameters (EM97–EM98)
  // -------------------------------------------------------------------------

  /**
   * Unmagnetized cold-plasma relative permittivity (`e^{+jωt}`):
   * `ε_r(ω) = 1 - ω_pe² / (ω (ω - j ν))`.
   */
  fun unmagnetizedColdPlasmaDielectric(
    omegaRadPerS: Double,
    omegaPeRadPerS: Double,
    collisionFreqNuHz: Double = 0.0,
  ): PlasmaResult<ColdPlasmaDielectricResult> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !omegaPeRadPerS.isFinite() || omegaPeRadPerS < 0.0 ||
      !collisionFreqNuHz.isFinite() || collisionFreqNuHz < 0.0
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Require ω > 0, ω_pe >= 0, ν >= 0"))
    }
    val denom = Complex(omegaRadPerS * omegaRadPerS, -omegaRadPerS * collisionFreqNuHz)
    val epsR = Complex.ONE - Complex.ofReal(omegaPeRadPerS * omegaPeRadPerS) / denom
    var n = ComplexFunctions.sqrt(epsR)
    if (n.im > EPS_TOL) n = -n
    val isCutoff = epsR.re <= 0.0
    return PlasmaResult.Ok(
      ColdPlasmaDielectricResult(
        modelLevel = PlasmaModelLevel.COLD_PLASMA,
        omegaRadPerS = omegaRadPerS,
        omegaPeRadPerS = omegaPeRadPerS,
        epsR = epsR,
        isCutoff = isCutoff,
        refractiveIndex = n,
      ),
    )
  }

  /**
   * Cold magnetized plasma Stix parameters `(R, L, P, S, D)` for a quasi-neutral single-ion plasma
   * (`n_e = Z n_i`) at wave frequency `ω` and background magnetic field `B₀`.
   */
  fun stixParameters(
    omegaRadPerS: Double,
    bMagT: Double,
    electronDensityM3: Double,
    ionMassKg: Double,
    ionChargeNumberZ: Double = 1.0,
  ): PlasmaResult<StixParametersResult> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS <= 0.0 ||
      !bMagT.isFinite() || bMagT <= 0.0 ||
      !electronDensityM3.isFinite() || electronDensityM3 <= 0.0 ||
      !ionMassKg.isFinite() || ionMassKg <= 0.0 ||
      !ionChargeNumberZ.isFinite() || ionChargeNumberZ <= 0.0
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Require positive ω, B₀, n_e, m_i, Z"))
    }
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val me = PhysicalConstants.ELECTRON_MASS_KG
    val ni = electronDensityM3 / ionChargeNumberZ
    val wpe2 = electronDensityM3 * e * e / (eps0 * me)
    val wpi2 = ni * ionChargeNumberZ * ionChargeNumberZ * e * e / (eps0 * ionMassKg)
    val wce = e * bMagT / me
    val wci = ionChargeNumberZ * e * bMagT / ionMassKg
    val w2 = omegaRadPerS * omegaRadPerS

    if (abs(omegaRadPerS - wce) < 1e-12 * wce || abs(omegaRadPerS - wci) < 1e-12 * wci) {
      return PlasmaResult.Err(PlasmaFailure.Singularity("Cyclotron resonance pole in Stix parameters (ω ≈ ω_c)"))
    }
    val p = 1.0 - (wpe2 + wpi2) / w2
    val r = 1.0 - wpe2 / (omegaRadPerS * (omegaRadPerS - wce)) - wpi2 / (omegaRadPerS * (omegaRadPerS + wci))
    val l = 1.0 - wpe2 / (omegaRadPerS * (omegaRadPerS + wce)) - wpi2 / (omegaRadPerS * (omegaRadPerS - wci))
    val s = 0.5 * (r + l)
    val d = 0.5 * (r - l)
    val xModeN2 = if (abs(s) > 1e-14) (r * l) / s else Double.POSITIVE_INFINITY
    return PlasmaResult.Ok(
      StixParametersResult(
        modelLevel = PlasmaModelLevel.COLD_PLASMA,
        r = r,
        l = l,
        p = p,
        s = s,
        d = d,
        oModeNSquared = p,
        xModeNSquared = xModeN2,
        parallelRModeNSquared = r,
        parallelLModeNSquared = l,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Level 3: Warm fluid plasma waves (Langmuir & ion-acoustic)
  // -------------------------------------------------------------------------

  /** Bohm–Gross Langmuir wave dispersion `ω² = ω_pe² + γ_e v_te² k²` (omits Landau damping). */
  fun langmuirWaveDispersion(
    kRadPerM: Double,
    electronDensityM3: Double,
    electronTempK: Double,
    gammaE: Double = 3.0,
  ): PlasmaResult<PlasmaWaveDispersionResult> {
    if (!kRadPerM.isFinite() || kRadPerM < 0.0 ||
      !electronDensityM3.isFinite() || electronDensityM3 <= 0.0 ||
      !electronTempK.isFinite() || electronTempK <= 0.0 ||
      !gammaE.isFinite() || gammaE <= 0.0
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Require k >= 0 and positive n_e, T_e, γ_e"))
    }
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val kb = PhysicalConstants.BOLTZMANN_CONSTANT_KB
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val me = PhysicalConstants.ELECTRON_MASS_KG
    val wpe2 = electronDensityM3 * e * e / (eps0 * me)
    val vte2 = kb * electronTempK / me
    val lambdaDe = sqrt(eps0 * kb * electronTempK / (electronDensityM3 * e * e))
    val omega = sqrt(wpe2 + gammaE * vte2 * kRadPerM * kRadPerM)
    val vp = if (kRadPerM > 0.0) omega / kRadPerM else Double.POSITIVE_INFINITY
    val vg = gammaE * vte2 * kRadPerM / omega
    val kLd = kRadPerM * lambdaDe
    val valid = kLd <= 0.3
    return PlasmaResult.Ok(
      PlasmaWaveDispersionResult(
        modelLevel = PlasmaModelLevel.FLUID_PLASMA,
        waveName = "Langmuir (Bohm-Gross electron plasma wave)",
        wavenumberKRadPerM = kRadPerM,
        omegaRadPerS = omega,
        phaseVelocityMps = vp,
        groupVelocityMps = vg,
        kTimesDebyeLength = kLd,
        fluidApproximationValid = valid,
        modelCaveat = if (valid) {
          "Fluid dispersion valid (k λ_De <= 0.3); collisionless kinetic Landau damping is not modeled."
        } else {
          "Warning: k λ_De > 0.3 — strong Landau damping invalidates the fluid Bohm-Gross approximation."
        },
      ),
    )
  }

  /** Ion-acoustic wave dispersion `ω = k c_s / √(1 + k² λ_De²)` (fluid model; omits Landau damping). */
  fun ionAcousticWaveDispersion(
    kRadPerM: Double,
    electronDensityM3: Double,
    electronTempK: Double,
    ionTempK: Double,
    ionMassKg: Double,
    ionChargeNumberZ: Double = 1.0,
    gammaE: Double = 1.0,
    gammaI: Double = 3.0,
  ): PlasmaResult<PlasmaWaveDispersionResult> {
    if (!kRadPerM.isFinite() || kRadPerM < 0.0 ||
      !electronDensityM3.isFinite() || electronDensityM3 <= 0.0 ||
      !electronTempK.isFinite() || electronTempK <= 0.0 ||
      !ionTempK.isFinite() || ionTempK <= 0.0 ||
      !ionMassKg.isFinite() || ionMassKg <= 0.0 ||
      !ionChargeNumberZ.isFinite() || ionChargeNumberZ <= 0.0
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Require k >= 0 and positive plasma parameters"))
    }
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val kb = PhysicalConstants.BOLTZMANN_CONSTANT_KB
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val lambdaDe = sqrt(eps0 * kb * electronTempK / (electronDensityM3 * e * e))
    val cs = sqrt((gammaE * ionChargeNumberZ * kb * electronTempK + gammaI * kb * ionTempK) / ionMassKg)
    val kLd = kRadPerM * lambdaDe
    val factor = sqrt(1.0 + kLd * kLd)
    val omega = kRadPerM * cs / factor
    val vp = cs / factor
    val vg = cs / (factor * factor * factor)
    val valid = (ionTempK / electronTempK) <= 0.2
    return PlasmaResult.Ok(
      PlasmaWaveDispersionResult(
        modelLevel = PlasmaModelLevel.FLUID_PLASMA,
        waveName = "Ion-acoustic wave",
        wavenumberKRadPerM = kRadPerM,
        omegaRadPerS = omega,
        phaseVelocityMps = vp,
        groupVelocityMps = vg,
        kTimesDebyeLength = kLd,
        fluidApproximationValid = valid,
        modelCaveat = if (valid) {
          "Weak ion Landau damping regime (T_i << T_e); kinetic damping rates are not modeled."
        } else {
          "Warning: T_i / T_e > 0.2 — strong ion Landau damping invalidates undamped fluid ion-acoustic waves."
        },
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Level 4: Ideal & Resistive MHD diagnostics, waves & validated 1D solvers
  // -------------------------------------------------------------------------

  /** Computes MHD pressures, magnetic diffusivity, `R_m`, `τ_A`, `τ_R`, Lundquist `S_L`, and `β`. */
  fun computeMhdDiagnostics(params: MhdParameters): PlasmaResult<MhdDiagnosticsResult> {
    if (!params.massDensityKgPerM3.isFinite() || params.massDensityKgPerM3 <= 0.0 ||
      !params.thermalPressurePa.isFinite() || params.thermalPressurePa < 0.0 ||
      !params.bFieldMagT.isFinite() || params.bFieldMagT < 0.0 ||
      !params.characteristicLengthM.isFinite() || params.characteristicLengthM <= 0.0 ||
      !params.characteristicSpeedMps.isFinite() || params.characteristicSpeedMps < 0.0 ||
      !params.electricalResistivityOhmM.isFinite() || params.electricalResistivityOhmM < 0.0 ||
      !params.adiabaticGamma.isFinite() || params.adiabaticGamma <= 1.0
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Invalid MHD parameters"))
    }
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val pMag = params.bFieldMagT * params.bFieldMagT / (2.0 * mu0)
    val tensionScale = params.bFieldMagT * params.bFieldMagT / (mu0 * params.characteristicLengthM)
    val beta = if (pMag > 0.0) params.thermalPressurePa / pMag else Double.POSITIVE_INFINITY
    val vA = params.bFieldMagT / sqrt(mu0 * params.massDensityKgPerM3)
    val cs = sqrt(params.adiabaticGamma * params.thermalPressurePa / params.massDensityKgPerM3)
    val etaM = params.electricalResistivityOhmM / mu0
    val rm = if (etaM > 0.0) params.characteristicSpeedMps * params.characteristicLengthM / etaM else Double.POSITIVE_INFINITY
    val tauA = if (vA > 0.0) params.characteristicLengthM / vA else Double.POSITIVE_INFINITY
    val tauR = if (etaM > 0.0) params.characteristicLengthM * params.characteristicLengthM / etaM else Double.POSITIVE_INFINITY
    val lundquist = if (tauA.isFinite() && tauA > 0.0 && tauR.isFinite()) tauR / tauA else Double.POSITIVE_INFINITY
    val level = if (etaM == 0.0) PlasmaModelLevel.IDEAL_MHD else PlasmaModelLevel.RESISTIVE_MHD
    return PlasmaResult.Ok(
      MhdDiagnosticsResult(
        modelLevel = level,
        magneticPressurePa = pMag,
        magneticTensionScalePa = tensionScale,
        magneticEnergyDensityJPerM3 = pMag,
        plasmaBeta = beta,
        alfvenSpeedMps = vA,
        soundSpeedMps = cs,
        magneticDiffusivityM2PerS = etaM,
        magneticReynoldsNumber = rm,
        alfvenTimeS = tauA,
        resistiveDiffusionTimeS = tauR,
        lundquistNumber = lundquist,
        frozenInFluxValid = rm >= 100.0,
      ),
    )
  }

  /** Exact ideal-MHD shear Alfvén and fast/slow magnetosonic phase speeds at angle `θ` to `B₀`. */
  fun mhdWaveSpeeds(
    vAlfvenMps: Double,
    soundSpeedMps: Double,
    propagationAngleRad: Double,
  ): PlasmaResult<MhdWaveSpeedsResult> {
    if (!vAlfvenMps.isFinite() || vAlfvenMps < 0.0 ||
      !soundSpeedMps.isFinite() || soundSpeedMps < 0.0 ||
      !propagationAngleRad.isFinite()
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Require non-negative v_A, c_s and finite angle"))
    }
    val cosT = cos(propagationAngleRad)
    val cos2 = cosT * cosT
    val va2 = vAlfvenMps * vAlfvenMps
    val cs2 = soundSpeedMps * soundSpeedMps
    val sum = va2 + cs2
    val disc = maxOf(0.0, sum * sum - 4.0 * va2 * cs2 * cos2)
    val root = sqrt(disc)
    val vFast = sqrt(0.5 * (sum + root))
    val vSlow = sqrt(maxOf(0.0, 0.5 * (sum - root)))
    return PlasmaResult.Ok(
      MhdWaveSpeedsResult(
        modelLevel = PlasmaModelLevel.IDEAL_MHD,
        propagationAngleRad = propagationAngleRad,
        alfvenSpeedMps = vAlfvenMps,
        soundSpeedMps = soundSpeedMps,
        shearAlfvenPhaseSpeedMps = vAlfvenMps * abs(cosT),
        fastMagnetosonicSpeedMps = vFast,
        slowMagnetosonicSpeedMps = vSlow,
      ),
    )
  }

  /**
   * 1D explicit FTCS resistive magnetic induction/diffusion solver:
   * `∂B_y/∂t = η_m ∂²B_y/∂x²` on `[0, lengthM]` with Dirichlet boundary values.
   *
   * Reuses [StabilityDiagnostics.diffusionNumber] and strictly rejects `r = η_m dt / dx² > 0.5`.
   * In 1D slab geometry with constant `B_x`, `∇·B = ∂B_x/∂x = 0` identically.
   */
  fun solveMagneticDiffusion1D(
    lengthM: Double,
    nx: Int,
    magneticDiffusivityM2PerS: Double,
    steps: Int,
    dtS: Double,
    initialByT: (x: Double) -> Double,
    leftByT: Double = 0.0,
    rightByT: Double = 0.0,
  ): PlasmaResult<MhdDiffusion1DSolution> {
    if (!lengthM.isFinite() || lengthM <= 0.0 || nx < 5 ||
      !magneticDiffusivityM2PerS.isFinite() || magneticDiffusivityM2PerS < 0.0 ||
      steps < 1 || !dtS.isFinite() || dtS <= 0.0 ||
      !leftByT.isFinite() || !rightByT.isFinite()
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Invalid 1D magnetic diffusion parameters"))
    }
    val dx = lengthM / (nx - 1)
    val rDiff = when (val r = StabilityDiagnostics.diffusionNumber(magneticDiffusivityM2PerS, dtS, dx)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> magneticDiffusivityM2PerS * dtS / (dx * dx)
    }
    if (rDiff > 0.5) {
      return PlasmaResult.Err(
        PlasmaFailure.StabilityViolation("1D FTCS diffusion unstable: r = η_m dt / dx² = $rDiff > 0.5"),
      )
    }
    val x = DoubleArray(nx) { it * dx }
    var curr = DoubleArray(nx) { i ->
      when (i) {
        0 -> leftByT
        nx - 1 -> rightByT
        else -> initialByT(x[i])
      }
    }
    if (curr.any { !it.isFinite() }) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Non-finite initialByT value"))
    }
    var next = DoubleArray(nx)
    for (s in 0 until steps) {
      next[0] = leftByT
      next[nx - 1] = rightByT
      for (i in 1 until nx - 1) {
        next[i] = curr[i] + rDiff * (curr[i + 1] - 2.0 * curr[i] + curr[i - 1])
      }
      val tmp = curr
      curr = next
      next = tmp
    }
    return PlasmaResult.Ok(
      MhdDiffusion1DSolution(
        lengthM = lengthM,
        dxM = dx,
        dtS = dtS,
        stepsCompleted = steps,
        finalTimeS = steps * dtS,
        diffusionNumber = rDiff,
        magneticDiffusivityM2PerS = magneticDiffusivityM2PerS,
        maxDivergenceB = 0.0,
        xData = x,
        byData = curr,
      ),
    )
  }

  /**
   * 1D periodic ideal shear Alfvén wave solver in Elsässer variables
   * `z± = v_y ∓ B_y / √(μ₀ ρ)` (`∂z±/∂t ± v_A ∂z±/∂x = 0`) using second-order Lax–Wendroff.
   *
   * Strictly enforces CFL `v_A dt / dx <= 1.0`, tracks wave energy conservation, and preserves
   * `∇·B = 0` identically (`B_x = b0xT = const`).
   */
  fun simulateIdealAlfvenWave1D(
    lengthM: Double,
    nx: Int,
    b0xT: Double,
    massDensityKgPerM3: Double,
    steps: Int,
    dtS: Double,
    initialVyMps: (x: Double) -> Double,
    initialByT: (x: Double) -> Double,
  ): PlasmaResult<MhdAlfvenWave1DSolution> {
    if (!lengthM.isFinite() || lengthM <= 0.0 || nx < 8 ||
      !b0xT.isFinite() || b0xT <= 0.0 ||
      !massDensityKgPerM3.isFinite() || massDensityKgPerM3 <= 0.0 ||
      steps < 1 || !dtS.isFinite() || dtS <= 0.0
    ) {
      return PlasmaResult.Err(PlasmaFailure.InvalidInput("Invalid 1D shear Alfvén wave parameters"))
    }
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val invSqrtMuRho = 1.0 / sqrt(mu0 * massDensityKgPerM3)
    val vA = b0xT * invSqrtMuRho
    val dx = lengthM / nx
    val cfl = vA * dtS / dx
    if (cfl > 1.0) {
      return PlasmaResult.Err(
        PlasmaFailure.StabilityViolation("1D Alfvén Lax-Wendroff violates CFL: cfl = v_A dt / dx = $cfl > 1.0"),
      )
    }
    val x = DoubleArray(nx) { it * dx }
    var zp = DoubleArray(nx)
    var zm = DoubleArray(nx)
    for (i in 0 until nx) {
      val v = initialVyMps(x[i])
      val b = initialByT(x[i])
      if (!v.isFinite() || !b.isFinite()) {
        return PlasmaResult.Err(PlasmaFailure.InvalidInput("Non-finite initial condition at x=${x[i]}"))
      }
      zp[i] = v - b * invSqrtMuRho
      zm[i] = v + b * invSqrtMuRho
    }

    fun energy(): Double {
      var eSum = 0.0
      for (i in 0 until nx) {
        val v = 0.5 * (zp[i] + zm[i])
        val b = 0.5 * (zm[i] - zp[i]) / invSqrtMuRho
        eSum += 0.5 * massDensityKgPerM3 * v * v + 0.5 * b * b / mu0
      }
      return eSum * dx
    }

    val e0 = energy()
    var zpNext = DoubleArray(nx)
    var zmNext = DoubleArray(nx)
    val c2 = cfl * cfl
    for (s in 0 until steps) {
      for (i in 0 until nx) {
        val ip = (i + 1) % nx
        val im = (i - 1 + nx) % nx
        // ∂z+/∂t + v_A ∂z+/∂x = 0
        zpNext[i] = zp[i] - 0.5 * cfl * (zp[ip] - zp[im]) + 0.5 * c2 * (zp[ip] - 2.0 * zp[i] + zp[im])
        // ∂z-/∂t - v_A ∂z-/∂x = 0
        zmNext[i] = zm[i] + 0.5 * cfl * (zm[ip] - zm[im]) + 0.5 * c2 * (zm[ip] - 2.0 * zm[i] + zm[im])
      }
      val tp = zp; zp = zpNext; zpNext = tp
      val tm = zm; zm = zmNext; zmNext = tm
    }
    val eFinal = energy()
    val drift = if (e0 > 0.0) abs(eFinal - e0) / e0 else 0.0
    val vyOut = DoubleArray(nx) { 0.5 * (zp[it] + zm[it]) }
    val byOut = DoubleArray(nx) { 0.5 * (zm[it] - zp[it]) / invSqrtMuRho }
    return PlasmaResult.Ok(
      MhdAlfvenWave1DSolution(
        lengthM = lengthM,
        dxM = dx,
        dtS = dtS,
        stepsCompleted = steps,
        finalTimeS = steps * dtS,
        courantNumber = cfl,
        initialEnergyJPerM2 = e0,
        finalEnergyJPerM2 = eFinal,
        energyDriftFraction = drift,
        maxDivergenceB = 0.0,
        xData = x,
        vyData = vyOut,
        byData = byOut,
      ),
    )
  }
}
