package com.example.physics.astrophysics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.OdeSystem
import com.example.physics.relativity.RelativityEngine
import com.example.physics.relativity.RelativityResult
import com.example.physics.statmech.StatMechResult
import com.example.physics.statmech.StatisticalMechanicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM bounded astrophysics engine (`Branch A`, group **`A-A`**, `A1–A9, A13–A15`
 * educational scope; `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` — no fabricated A concept IDs).
 *
 * Reuses EF-2 [PhysicalConstants], EF-5 [AdaptiveOdeSolver], EF-9 [StatisticalMechanicsEngine],
 * and EF-13 [RelativityEngine].
 */
object AstrophysicsEngine {
  private val G = PhysicalConstants.GRAVITATIONAL_CONSTANT_G
  private val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private val HBAR = PhysicalConstants.REDUCED_PLANCK_HBAR
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val SIGMA = PhysicalConstants.STEFAN_BOLTZMANN_SIGMA
  private val ME = PhysicalConstants.ELECTRON_MASS_KG
  private val MU = PhysicalConstants.ATOMIC_MASS_CONSTANT_KG

  /** Exact `n = 3` Lane–Emden dimensionless mass factor `-ξ₁² θ'(ξ₁)` (Chandrasekhar 1939). */
  private const val OMEGA_3_CHANDRASEKHAR = 2.018_235_95

  /** Exact `n = 3/2` Lane–Emden parameters for non-relativistic polytropic white dwarfs. */
  private const val XI_1_POLY_1P5 = 3.653_753_74
  private const val OMEGA_1P5 = 2.714_055_12

  // ---- Hydrostatic equilibrium, radiative transport & Eddington scaling (A1–A3) ----

  /** Computes order-of-magnitude hydrostatic, virial, free-fall, and Kelvin–Helmholtz estimates. */
  fun stellarStructureEstimates(
    massKg: Double,
    radiusM: Double,
    luminosityW: Double,
    meanMolecularWeightMu: Double = 0.61,
  ): AstroResult<StellarHydrostaticSummary> {
    if (!massKg.isFinite() || massKg <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0 ||
      !luminosityW.isFinite() || luminosityW <= 0.0 || !meanMolecularWeightMu.isFinite() || meanMolecularWeightMu <= 0.0
    ) {
      return errInvalid("massKg, radiusM, luminosityW, and meanMolecularWeightMu must be finite and > 0")
    }
    val volume = (4.0 / 3.0) * PI * radiusM * radiusM * radiusM
    val rhoMean = massKg / volume
    val gSurf = G * massKg / (radiusM * radiusM)
    val pCentral = (3.0 * G * massKg * massKg) / (8.0 * PI * radiusM.pow(4))
    // Ideal monatomic virial theorem: 3/2 N k_B T = (1/2) (3/5 G M^2 / R) -> T_vir = G M μ m_u / (5 k_B R)
    val tVirial = (G * massKg * meanMolecularWeightMu * MU) / (5.0 * KB * radiusM)
    val tFreeFall = sqrt((3.0 * PI) / (32.0 * G * rhoMean))
    val tKhSec = (3.0 * G * massKg * massKg) / (5.0 * radiusM * luminosityW)
    return AstroResult.Ok(
      StellarHydrostaticSummary(
        tier = AstroModelTier.ORDER_OF_MAGNITUDE_SCALING,
        massKg = massKg,
        radiusM = radiusM,
        luminosityW = luminosityW,
        meanDensityKgM3 = rhoMean,
        surfaceGravityMps2 = gSurf,
        uniformSphereCentralPressurePa = pCentral,
        virialMeanTemperatureK = tVirial,
        freeFallTimeS = tFreeFall,
        kelvinHelmholtzTimeGyr = tKhSec / AstroConstants.GYR_S,
        scopeNote = "Uniform-density / virial scaling estimates; real stars require radial opacity, EOS, and nuclear network integration",
      ),
    )
  }

  /** Effective blackbody temperature `T_eff = (L / (4π R² σ))^{1/4}` (K). */
  fun effectiveTemperatureK(luminosityW: Double, radiusM: Double): AstroResult<Double> {
    if (!luminosityW.isFinite() || luminosityW <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0) {
      return errInvalid("luminosityW and radiusM must be finite and > 0")
    }
    return AstroResult.Ok((luminosityW / (4.0 * PI * radiusM * radiusM * SIGMA)).pow(0.25))
  }

  /** Radiative diffusion temperature gradient `dT/dr = -3 κ ρ L / (16 π a_rad c T³ r²)` (K/m). */
  fun radiativeTemperatureGradient(
    opacityM2PerKg: Double,
    densityKgM3: Double,
    luminosityW: Double,
    temperatureK: Double,
    radiusM: Double,
  ): AstroResult<Double> {
    if (opacityM2PerKg <= 0.0 || densityKgM3 <= 0.0 || luminosityW < 0.0 || temperatureK <= 0.0 || radiusM <= 0.0 ||
      !opacityM2PerKg.isFinite() || !densityKgM3.isFinite() || !luminosityW.isFinite() ||
      !temperatureK.isFinite() || !radiusM.isFinite()
    ) {
      return errInvalid("Require finite positive opacity, density, temperature, radius, and non-negative luminosity")
    }
    val denom = 16.0 * PI * AstroConstants.RADIATION_CONSTANT_A * C * temperatureK.pow(3) * radiusM * radiusM
    return AstroResult.Ok((-3.0 * opacityM2PerKg * densityKgM3 * luminosityW) / denom)
  }

  /** Educational nuclear energy-generation scaling ratio relative to solar core (`pp ~ T⁴`, `CNO ~ T¹⁷`). */
  fun relativeNuclearGenerationRate(temperatureK: Double, referenceTempK: Double = 1.57e7): AstroResult<Pair<Double, Double>> {
    if (!temperatureK.isFinite() || temperatureK <= 0.0 || !referenceTempK.isFinite() || referenceTempK <= 0.0) {
      return errInvalid("Temperatures must be finite and > 0")
    }
    val ratio = temperatureK / referenceTempK
    return AstroResult.Ok(ratio.pow(4.0) to ratio.pow(17.0))
  }

  /** Eddington luminosity `L_Edd = 4π G M c / κ` (defaults to pure-H Thomson electron scattering). */
  fun eddingtonLuminosity(
    massKg: Double,
    opacityM2PerKg: Double = AstroConstants.THOMSON_OPACITY_PURE_H_M2_KG,
  ): AstroResult<EddingtonResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !opacityM2PerKg.isFinite() || opacityM2PerKg <= 0.0) {
      return errInvalid("massKg and opacityM2PerKg must be finite and > 0")
    }
    val lEdd = (4.0 * PI * G * massKg * C) / opacityM2PerKg
    return AstroResult.Ok(
      EddingtonResult(
        tier = AstroModelTier.ORDER_OF_MAGNITUDE_SCALING,
        massKg = massKg,
        opacityM2PerKg = opacityM2PerKg,
        eddingtonLuminosityW = lEdd,
        eddingtonLuminositySolar = lEdd / AstroConstants.SOLAR_LUMINOSITY_W,
        scopeNote = "Spherical steady radiative equilibrium limit assuming grey Thomson opacity",
      ),
    )
  }

  // ---- Lane–Emden polytropic ODE solver (A1–A3) ----

  /**
   * Solves the Lane–Emden equation `θ'' + (2/ξ)θ' + θ^n = 0` (`θ(0) = 1`, `θ'(0) = 0`) using a
   * Taylor-series startup near `ξ = 0` and EF-5 [AdaptiveOdeSolver] (Dormand–Prince 5(4)).
   */
  fun solveLaneEmden(
    polytropicIndexN: Double,
    xiMax: Double = 20.0,
    xiStart: Double = 1e-3,
    absTol: Double = 1e-10,
    relTol: Double = 1e-8,
  ): AstroResult<LaneEmdenResult> {
    if (!polytropicIndexN.isFinite() || polytropicIndexN < 0.0 || polytropicIndexN > 5.0) {
      return errInvalid("polytropicIndexN must be in [0, 5], got $polytropicIndexN")
    }
    if (!xiMax.isFinite() || xiMax <= xiStart || xiStart <= 0.0 || xiStart > 0.1) {
      return errInvalid("Require 0 < xiStart <= 0.1 and xiMax > xiStart")
    }
    val n = polytropicIndexN
    // Taylor series startup avoiding coordinate singularity at ξ = 0
    val x2 = xiStart * xiStart
    val x4 = x2 * x2
    val theta0 = 1.0 - x2 / 6.0 + (n / 120.0) * x4
    val dTheta0 = -xiStart / 3.0 + (n / 30.0) * xiStart * x2

    val ode = OdeSystem { xi, y, out ->
      val th = y[0]
      val dth = y[1]
      out[0] = dth
      val thPow = if (th <= 0.0) 0.0 else th.pow(n)
      out[1] = -thPow - (2.0 / xi) * dth
    }
    val cfg = AdaptiveOdeConfig(absTol = absTol, relTol = relTol, maxStepSize = 0.1)
    val sol = when (val r = AdaptiveOdeSolver.solve(ode, xiStart, doubleArrayOf(theta0, dTheta0), xiMax, cfg)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return AstroResult.Err(AstroFailure.NumericalFailure("Lane–Emden ODE failed: ${r.failure}"))
    }
    val traj = sol.trajectory ?: return AstroResult.Err(AstroFailure.NumericalFailure("Trajectory missing"))
    val m = traj.sampleCount
    val xiArr = traj.copyTimes()
    val thArr = DoubleArray(m) { i -> traj.stateAt(i).copyValues()[0] }
    val dthArr = DoubleArray(m) { i -> traj.stateAt(i).copyValues()[1] }

    var xi1: Double? = null
    var dTh1: Double? = null
    var maxRes = 0.0
    for (i in 0 until m) {
      if (i > 0 && i < m - 1 && thArr[i - 1] > 0.0 && thArr[i] > 0.0 && thArr[i + 1] > 0.0) {
        val h1 = xiArr[i] - xiArr[i - 1]
        val h2 = xiArr[i + 1] - xiArr[i]
        // Second-order Lagrange-interpolated derivative of dtheta/dxi on non-uniform grid
        val d2 = (((dthArr[i + 1] - dthArr[i]) / h2) * h1 + ((dthArr[i] - dthArr[i - 1]) / h1) * h2) / (h1 + h2)
        val rVal = abs(d2 + (2.0 / xiArr[i]) * dthArr[i] + thArr[i].pow(n))
        if (rVal.isFinite() && rVal > maxRes) maxRes = rVal
      }
      if (i > 0 && thArr[i - 1] > 0.0 && thArr[i] <= 0.0) {
        // Linear interpolation then refine via fine RK45 step if strictly crossing
        val frac = thArr[i - 1] / (thArr[i - 1] - thArr[i])
        val xiGuess = xiArr[i - 1] + frac * (xiArr[i] - xiArr[i - 1])
        val refined = refineLaneEmdenRoot(ode, xiArr[i - 1], doubleArrayOf(thArr[i - 1], dthArr[i - 1]), xiGuess, xiArr[i])
        xi1 = refined.first
        dTh1 = refined.second
        break
      }
    }
    val omega = if (xi1 != null && dTh1 != null) -xi1 * xi1 * dTh1 else null
    val rhoRatio = if (xi1 != null && dTh1 != null && dTh1 != 0.0) -xi1 / (3.0 * dTh1) else null
    val note = if (xi1 == null) {
      "No finite surface zero found within xiMax=$xiMax (expected for n = 5 infinite-radius polytrope)."
    } else {
      "Numerical Lane–Emden polytrope solved via Taylor startup + Dormand–Prince 5(4)."
    }
    return AstroResult.Ok(
      LaneEmdenResult(
        AstroModelTier.POLYTROPIC_ODE, n, xi1, dTh1, omega, rhoRatio, maxRes, xiArr, thArr, note,
      ),
    )
  }

  private fun refineLaneEmdenRoot(
    ode: OdeSystem,
    xiLo: Double,
    yLo: DoubleArray,
    xiGuess: Double,
    xiHi: Double,
  ): Pair<Double, Double> {
    var lo = xiLo
    var hi = xiHi
    var mid = xiGuess
    var dTh = yLo[1]
    val cfg = AdaptiveOdeConfig(absTol = 1e-12, relTol = 1e-10, recordTrajectory = false)
    repeat(30) {
      mid = 0.5 * (lo + hi)
      val r = AdaptiveOdeSolver.solve(ode, xiLo, yLo, mid, cfg)
      if (r is AnalysisResult.Ok) {
        val v = r.value.finalState.copyValues()
        dTh = v[1]
        if (v[0] > 0.0) lo = mid else hi = mid
      } else {
        return mid to dTh
      }
      if (hi - lo < 1e-10) return mid to dTh
    }
    return mid to dTh
  }

  // ---- White dwarfs, Chandrasekhar limit & bounded compact-object estimates (A4–A6) ----

  /** Exact ideal ultra-relativistic Chandrasekhar mass limit `M_Ch = ω_3 (√3π / 2) (ℏc/G)^{3/2} / (μ_e m_u)²`. */
  fun chandrasekharLimitKg(meanMolecularWeightPerElectronMuE: Double = 2.0): AstroResult<Double> {
    if (!meanMolecularWeightPerElectronMuE.isFinite() || meanMolecularWeightPerElectronMuE <= 0.0) {
      return errInvalid("mu_e must be finite and > 0")
    }
    val planckMassCubed = (HBAR * C / G).pow(1.5)
    val muTerm = (meanMolecularWeightPerElectronMuE * MU) * (meanMolecularWeightPerElectronMuE * MU)
    // Exact derivation: K_UR = (ℏc/4)(3π²)^(1/3)/(μ_e m_u)^(4/3)
    // M_Ch = 4π ω_3 (K_UR / (π G))^(3/2) = ω_3 (√(3π)/2) (ℏc/G)^(3/2) / (μ_e m_u)^2
    val coeff = OMEGA_3_CHANDRASEKHAR * sqrt(3.0 * PI) * 0.5
    return AstroResult.Ok(coeff * planckMassCubed / muTerm)
  }

  /** Ideal non-relativistic (`n = 3/2`) white-dwarf mass–radius estimate with Chandrasekhar-limit warning. */
  fun whiteDwarfMassRadius(
    massKg: Double,
    meanMolecularWeightPerElectronMuE: Double = 2.0,
  ): AstroResult<WhiteDwarfResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !meanMolecularWeightPerElectronMuE.isFinite() || meanMolecularWeightPerElectronMuE <= 0.0) {
      return errInvalid("massKg and mu_e must be finite and > 0")
    }
    val mCh = chandrasekharLimitKg(meanMolecularWeightPerElectronMuE).getOrThrow()
    // Non-relativistic electron degeneracy constant K_NR = (ℏ^2 / (5 m_e)) (3π^2)^(2/3) (1 / (μ_e m_u))^(5/3)
    val kNr = ((HBAR * HBAR) / (5.0 * ME)) * (3.0 * PI * PI).pow(2.0 / 3.0) * (1.0 / (meanMolecularWeightPerElectronMuE * MU)).pow(5.0 / 3.0)
    // Polytropic n=3/2 radius: R = (2.5 K_NR / (π G))^(3/2 - ... ) = (5 K_NR / (8π G)) ... standard exact formula:
    // a = sqrt(5 K_NR / (8π G)) * ρ_c^(-1/6), M = 4π ω_{3/2} a^3 ρ_c -> R = ξ_1 a
    // Eliminating ρ_c yields: R = ξ_1 * ω_{3/2}^(1/3) * (5 K_NR / (8π G)) * (4π / M)^(1/3)
    val rNr = XI_1_POLY_1P5 * OMEGA_1P5.pow(1.0 / 3.0) * ((5.0 * kNr) / (8.0 * PI * G)) * ((4.0 * PI) / massKg).pow(1.0 / 3.0)
    val rhoMean = massKg / ((4.0 / 3.0) * PI * rNr * rNr * rNr)
    val frac = massKg / mCh
    return AstroResult.Ok(
      WhiteDwarfResult(
        tier = AstroModelTier.DEGENERATE_EOS_APPROX,
        massKg = massKg,
        massSolar = massKg / AstroConstants.SOLAR_MASS_KG,
        meanMolecularWeightPerElectron = meanMolecularWeightPerElectronMuE,
        nonRelativisticRadiusM = rNr,
        meanDensityKgM3 = rhoMean,
        chandrasekharLimitKg = mCh,
        chandrasekharLimitSolar = mCh / AstroConstants.SOLAR_MASS_KG,
        fractionOfChandrasekhar = frac,
        relativisticWarning = frac >= 0.5,
        scopeNote = "Non-relativistic n=3/2 polytrope radius; relativistic softening shrinks R -> 0 as M -> M_Ch (use caution for M > 0.5 M_Ch)",
      ),
    )
  }

  /** Non-relativistic electron degeneracy pressure delegated to EF-9 [StatisticalMechanicsEngine.degenerateFermiGas3D]. */
  fun electronDegeneracyPressurePa(electronNumberDensityM3: Double): AstroResult<Double> =
    when (val res = StatisticalMechanicsEngine.degenerateFermiGas3D(electronNumberDensityM3, ME, spinDegeneracyG = 2.0)) {
      is StatMechResult.Ok -> AstroResult.Ok(res.value.degeneracyPressurePa)
      is StatMechResult.Err -> errInvalid("Degenerate Fermi gas failed: ${res.failure}")
    }

  /**
   * Bounded compact-object / neutron-star diagnostics delegating Schwarzschild horizon properties
   * directly to EF-13 [RelativityEngine.schwarzschildDiagnostics].
   */
  fun neutronStarEstimate(massKg: Double, radiusM: Double): AstroResult<NeutronStarEstimateResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0) {
      return errInvalid("massKg and radiusM must be finite and > 0")
    }
    val schw = when (val r = RelativityEngine.schwarzschildDiagnostics(massKg)) {
      is RelativityResult.Ok -> r.value
      is RelativityResult.Err -> return errInvalid("Schwarzschild diagnostics failed: ${r.failure}")
    }
    val rs = schw.schwarzschildRadiusM
    val compactness = rs / (2.0 * radiusM) // GM / (R c²)
    if (radiusM <= rs) {
      return AstroResult.Err(AstroFailure.OutOfValidityDomain("radiusM ($radiusM) <= Schwarzschild radius ($rs): black-hole regime"))
    }
    val vol = (4.0 / 3.0) * PI * radiusM * radiusM * radiusM
    val rhoMean = massKg / vol
    val gSurf = G * massKg / (radiusM * radiusM)
    val vEscC = sqrt(2.0 * G * massKg / radiusM) / C
    return AstroResult.Ok(
      NeutronStarEstimateResult(
        tier = AstroModelTier.COMPACT_OBJECT_NEWTONIAN,
        massKg = massKg,
        radiusM = radiusM,
        meanDensityKgM3 = rhoMean,
        ratioToNuclearSaturation = rhoMean / AstroConstants.NUCLEAR_SATURATION_DENSITY_KG_M3,
        surfaceGravityMps2 = gSurf,
        newtonianEscapeSpeedFractionC = vEscC,
        compactnessRsOver2R = compactness,
        satisfiesBuchdahlBound = compactness < (4.0 / 9.0),
        schwarzschild = schw,
        scopeNote = "Bounded dimensional neutron-star estimate with Buchdahl bound (GM/Rc² < 4/9); NOT a relativistic TOV nuclear-EOS solver",
      ),
    )
  }

  // ---- Galactic rotation curves & dark-matter halo profiles (A7–A9, A13–A15) ----

  /** Keplerian circular orbital speed `v_c = √(G M_enc / r)` (outside luminous mass). */
  fun keplerianRotationVelocity(radiusM: Double, enclosedMassKg: Double): AstroResult<Double> {
    if (!radiusM.isFinite() || radiusM <= 0.0 || !enclosedMassKg.isFinite() || enclosedMassKg < 0.0) {
      return errInvalid("Require radiusM > 0 and enclosedMassKg >= 0")
    }
    return AstroResult.Ok(sqrt((G * enclosedMassKg) / radiusM))
  }

  /** Pseudo-isothermal cored dark-matter halo `ρ(r) = ρ_0 / (1 + (r/r_c)²)` yielding flat asymptotic `v_∞`. */
  fun pseudoIsothermalHalo(radiusM: Double, vInfinityMps: Double, coreRadiusM: Double): AstroResult<HaloRotationResult> {
    if (!radiusM.isFinite() || radiusM <= 0.0 || !vInfinityMps.isFinite() || vInfinityMps <= 0.0 ||
      !coreRadiusM.isFinite() || coreRadiusM <= 0.0
    ) {
      return errInvalid("radiusM, vInfinityMps, and coreRadiusM must be finite and > 0")
    }
    val x = radiusM / coreRadiusM
    val rho0 = (vInfinityMps * vInfinityMps) / (4.0 * PI * G * coreRadiusM * coreRadiusM)
    val rho = rho0 / (1.0 + x * x)
    val mEnc = 4.0 * PI * rho0 * coreRadiusM * coreRadiusM * coreRadiusM * (x - kotlin.math.atan(x))
    val vCirc = sqrt((G * mEnc) / radiusM)
    return AstroResult.Ok(
      HaloRotationResult(AstroModelTier.HALO_ANALYTICAL_PROFILE, "Pseudo-isothermal halo", radiusM, mEnc, vCirc, rho),
    )
  }

  /** Navarro–Frenk–White (NFW) spherical dark-matter halo `ρ(r) = ρ_s / [(r/r_s)(1 + r/r_s)²]`. */
  fun nfwHalo(radiusM: Double, rhoSKgM3: Double, scaleRadiusM: Double): AstroResult<HaloRotationResult> {
    if (!radiusM.isFinite() || radiusM <= 0.0 || !rhoSKgM3.isFinite() || rhoSKgM3 <= 0.0 ||
      !scaleRadiusM.isFinite() || scaleRadiusM <= 0.0
    ) {
      return errInvalid("radiusM, rhoSKgM3, and scaleRadiusM must be finite and > 0")
    }
    val x = radiusM / scaleRadiusM
    val rho = rhoSKgM3 / (x * (1.0 + x) * (1.0 + x))
    val mEnc = 4.0 * PI * rhoSKgM3 * scaleRadiusM * scaleRadiusM * scaleRadiusM * (ln(1.0 + x) - x / (1.0 + x))
    val vCirc = sqrt((G * mEnc) / radiusM)
    return AstroResult.Ok(
      HaloRotationResult(AstroModelTier.HALO_ANALYTICAL_PROFILE, "NFW halo", radiusM, mEnc, vCirc, rho),
    )
  }

  private fun errInvalid(msg: String): AstroResult.Err = AstroResult.Err(AstroFailure.InvalidInput(msg))
}
