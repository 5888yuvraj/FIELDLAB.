package com.example.physics.biophysics

import com.example.physics.fluids.FluidMechanicsEngine
import com.example.physics.fluids.FluidResult
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.OdeSystem
import com.example.physics.statmech.StatMechResult
import com.example.physics.statmech.StatisticalMechanicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM biophysics engine (`Branch A`, group **`A-D`**, `A46–A60` educational scope;
 * `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` — no fabricated individual A concept IDs).
 *
 * Covers Nernst equilibrium potentials, Goldman–Hodgkin–Katz (GHK) membrane voltage,
 * Ohmic ion-channel currents & reversal equilibrium, classic 4-state Hodgkin–Huxley axon ODE,
 * idealized Poiseuille/Windkessel/Moens–Korteweg hemodynamics, and two-state biomolecular
 * folding equilibrium.
 *
 * Reuses EF-2 [PhysicalConstants], EF-5 [AdaptiveOdeSolver],
 * EF-9 [StatisticalMechanicsEngine.twoLevelSystem], and
 * EF-10 [FluidMechanicsEngine.hagenPoiseuilleFlowRate].
 * Radiation dose remains in EF-15 `NuclearPhysicsEngine.radiationDose`.
 *
 * Strictly educational physical models — NOT clinical, diagnostic, or patient-specific.
 */
object BiophysicsEngine {
  private val R_GAS = PhysicalConstants.MOLAR_GAS_CONSTANT_R
  private val FARADAY = PhysicalConstants.FARADAY_CONSTANT_F
  private val AVOGADRO = PhysicalConstants.AVOGADRO_CONSTANT_NA

  // ---- Cell membrane electrochemistry (A49–A51) ----

  /** Nernst equilibrium potential `E_ion = (R T / (z F)) ln([ion]_out / [ion]_in)` in volts. */
  fun nernstPotentialV(
    intracellularConc: Double,
    extracellularConc: Double,
    valenceZ: Int,
    temperatureK: Double = BiophysicsConstants.BODY_TEMP_K,
  ): BiophysicsResult<Double> {
    if (!intracellularConc.isFinite() || intracellularConc <= 0.0 ||
      !extracellularConc.isFinite() || extracellularConc <= 0.0 ||
      valenceZ == 0 || !temperatureK.isFinite() || temperatureK <= 0.0
    ) {
      return errInvalid("Require finite positive concentrations and temperature, and non-zero ion valence z")
    }
    return BiophysicsResult.Ok(((R_GAS * temperatureK) / (valenceZ * FARADAY)) * ln(extracellularConc / intracellularConc))
  }

  /**
   * Goldman–Hodgkin–Katz (GHK) voltage equation for monovalent cations (`K⁺, Na⁺`) and anion (`Cl⁻`):
   * `V_m = (R T / F) ln((P_K [K]_o + P_Na [Na]_o + P_Cl [Cl]_i) / (P_K [K]_i + P_Na [Na]_i + P_Cl [Cl]_o))`.
   * Concentrations may use any consistent positive unit (e.g., mM or mol/m³); permeabilities must be `>= 0`
   * with at least one strictly positive.
   */
  fun goldmanHodgkinKatzVoltageV(
    pK: Double,
    kIn: Double,
    kOut: Double,
    pNa: Double,
    naIn: Double,
    naOut: Double,
    pCl: Double,
    clIn: Double,
    clOut: Double,
    temperatureK: Double = BiophysicsConstants.BODY_TEMP_K,
  ): BiophysicsResult<Double> {
    val perms = doubleArrayOf(pK, pNa, pCl)
    val concs = doubleArrayOf(kIn, kOut, naIn, naOut, clIn, clOut)
    if (perms.any { !it.isFinite() || it < 0.0 } || perms.sum() <= 0.0) {
      return errInvalid("Permeabilities must be finite, >= 0, and not all zero")
    }
    if (concs.any { !it.isFinite() || it <= 0.0 } || !temperatureK.isFinite() || temperatureK <= 0.0) {
      return errInvalid("All concentrations and temperatureK must be finite and > 0")
    }
    val num = pK * kOut + pNa * naOut + pCl * clIn
    val den = pK * kIn + pNa * naIn + pCl * clOut
    if (num <= 0.0 || den <= 0.0) return errInvalid("GHK concentration ratio must be strictly positive")
    return BiophysicsResult.Ok(((R_GAS * temperatureK) / FARADAY) * ln(num / den))
  }

  /** Computes Ohmic membrane current densities `I_i = g_i (V_m - E_i)` and zero-current resting voltage. */
  fun membraneCurrents(
    membranePotentialV: Double,
    channels: List<IonChannelSpec>,
    temperatureK: Double = BiophysicsConstants.BODY_TEMP_K,
  ): BiophysicsResult<MembraneCurrentSummary> {
    if (!membranePotentialV.isFinite() || channels.isEmpty() || !temperatureK.isFinite() || temperatureK <= 0.0) {
      return errInvalid("Require finite V_m, non-empty channels, and temperatureK > 0")
    }
    val components = mutableListOf<IonCurrentComponent>()
    var gSum = 0.0
    var gESum = 0.0
    var iSum = 0.0
    for (ch in channels) {
      if (!ch.conductanceSPerM2.isFinite() || ch.conductanceSPerM2 < 0.0) {
        return errInvalid("Channel '${ch.name}' conductance must be finite and >= 0")
      }
      val eIon = when (val r = nernstPotentialV(ch.intracellularMolPerM3, ch.extracellularMolPerM3, ch.valenceZ, temperatureK)) {
        is BiophysicsResult.Ok -> r.value
        is BiophysicsResult.Err -> return r
      }
      val iIon = ch.conductanceSPerM2 * (membranePotentialV - eIon)
      components += IonCurrentComponent(ch.name, eIon, ch.conductanceSPerM2, iIon)
      gSum += ch.conductanceSPerM2
      gESum += ch.conductanceSPerM2 * eIon
      iSum += iIon
    }
    if (gSum <= 0.0) return errInvalid("At least one channel must have conductance > 0")
    return BiophysicsResult.Ok(
      MembraneCurrentSummary(
        tier = BiophysicsModelTier.MEMBRANE_ELECTROCHEMISTRY,
        membranePotentialV = membranePotentialV,
        totalCurrentDensityAPerM2 = iSum,
        zeroCurrentPotentialV = gESum / gSum,
        components = components,
        scopeNote = "Linear Ohmic chord-conductance model at constant intracellular/extracellular concentrations",
      ),
    )
  }

  /** Membrane passive RC charging time constant `τ_m = R_m C_m` (s). */
  fun membraneTimeConstantS(specificResistanceOhmM2: Double, specificCapacitanceFPerM2: Double): BiophysicsResult<Double> {
    if (!specificResistanceOhmM2.isFinite() || specificResistanceOhmM2 <= 0.0 ||
      !specificCapacitanceFPerM2.isFinite() || specificCapacitanceFPerM2 <= 0.0
    ) {
      return errInvalid("specificResistanceOhmM2 and specificCapacitanceFPerM2 must be finite and > 0")
    }
    return BiophysicsResult.Ok(specificResistanceOhmM2 * specificCapacitanceFPerM2)
  }

  // ---- Classic Hodgkin–Huxley action-potential dynamics (A55–A57) ----

  private fun alphaM(vMv: Double): Double = vTrap(0.1 * (vMv + 40.0), 1.0)
  private fun betaM(vMv: Double): Double = 4.0 * exp(-(vMv + 65.0) / 18.0)
  private fun alphaH(vMv: Double): Double = 0.07 * exp(-(vMv + 65.0) / 20.0)
  private fun betaH(vMv: Double): Double = 1.0 / (1.0 + exp(-(vMv + 35.0) / 10.0))
  private fun alphaN(vMv: Double): Double = 0.1 * vTrap(0.1 * (vMv + 55.0), 1.0)
  private fun betaN(vMv: Double): Double = 0.125 * exp(-(vMv + 65.0) / 80.0)

  /** Numerically stable `x / (1 - exp(-x))` near `x = 0` avoiding `0/0` removable singularity. */
  private fun vTrap(x: Double, scale: Double): Double =
    if (abs(x) < 1e-6) scale * (1.0 + 0.5 * x) else scale * x / (1.0 - exp(-x))

  /** Steady-state Hodgkin–Huxley gating variables `(m_∞, h_∞, n_∞)` at clamped voltage [voltageMv]. */
  fun hodgkinHuxleySteadyStateGates(voltageMv: Double): BiophysicsResult<Triple<Double, Double, Double>> {
    if (!voltageMv.isFinite()) return errInvalid("voltageMv must be finite")
    val mInf = alphaM(voltageMv) / (alphaM(voltageMv) + betaM(voltageMv))
    val hInf = alphaH(voltageMv) / (alphaH(voltageMv) + betaH(voltageMv))
    val nInf = alphaN(voltageMv) / (alphaN(voltageMv) + betaN(voltageMv))
    return BiophysicsResult.Ok(Triple(mInf, hInf, nInf))
  }

  /**
   * Integrates the 4-state Hodgkin–Huxley ODE system `(V, m, h, n)` from `0` to [durationMs]
   * using EF-5 [AdaptiveOdeSolver] (Dormand–Prince 5(4)).
   */
  fun simulateHodgkinHuxley(
    params: HodgkinHuxleyParams = HodgkinHuxleyParams(),
    durationMs: Double = 40.0,
    initialVoltageMv: Double = -65.0,
    absTol: Double = 1e-7,
    relTol: Double = 1e-6,
  ): BiophysicsResult<HodgkinHuxleyTrajectory> {
    if (!durationMs.isFinite() || durationMs <= 0.0 || durationMs > 500.0 ||
      !initialVoltageMv.isFinite() || !params.capacitanceUfPerCm2.isFinite() || params.capacitanceUfPerCm2 <= 0.0 ||
      params.gNaMaxMSPerCm2 < 0.0 || params.gKMaxMSPerCm2 < 0.0 || params.gLeakMSPerCm2 < 0.0 ||
      !params.stimulusCurrentUaPerCm2.isFinite() || !params.stimulusStartMs.isFinite() || !params.stimulusEndMs.isFinite()
    ) {
      return errInvalid("Require durationMs in (0, 500], C_m > 0, non-negative conductances, and finite parameters")
    }
    val (m0, h0, n0) = hodgkinHuxleySteadyStateGates(initialVoltageMv).getOrThrow()
    val ode = OdeSystem { t, y, out ->
      val v = y[0]
      val m = y[1].coerceIn(0.0, 1.0)
      val h = y[2].coerceIn(0.0, 1.0)
      val n = y[3].coerceIn(0.0, 1.0)
      val iStim = if (t in params.stimulusStartMs..params.stimulusEndMs) params.stimulusCurrentUaPerCm2 else 0.0
      val iNa = params.gNaMaxMSPerCm2 * m * m * m * h * (v - params.eNaMv)
      val iK = params.gKMaxMSPerCm2 * n * n * n * n * (v - params.eKMv)
      val iL = params.gLeakMSPerCm2 * (v - params.eLeakMv)
      out[0] = (iStim - iNa - iK - iL) / params.capacitanceUfPerCm2
      out[1] = alphaM(v) * (1.0 - m) - betaM(v) * m
      out[2] = alphaH(v) * (1.0 - h) - betaH(v) * h
      out[3] = alphaN(v) * (1.0 - n) - betaN(v) * n
    }
    val cfg = AdaptiveOdeConfig(absTol = absTol, relTol = relTol, maxStepSize = 0.05)
    val sol = when (val r = AdaptiveOdeSolver.solve(ode, 0.0, doubleArrayOf(initialVoltageMv, m0, h0, n0), durationMs, cfg)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return BiophysicsResult.Err(BiophysicsFailure.NumericalFailure("Hodgkin–Huxley ODE failed: ${r.failure}"))
    }
    val traj = sol.trajectory ?: return BiophysicsResult.Err(BiophysicsFailure.NumericalFailure("HH trajectory missing"))
    val count = traj.sampleCount
    val times = traj.copyTimes()
    val vArr = DoubleArray(count)
    val mArr = DoubleArray(count)
    val hArr = DoubleArray(count)
    val nArr = DoubleArray(count)
    var vMax = Double.NEGATIVE_INFINITY
    var vMin = Double.POSITIVE_INFINITY
    var spikes = 0
    var inSpike = false
    for (i in 0 until count) {
      val st = traj.stateAt(i).copyValues()
      vArr[i] = st[0]
      mArr[i] = st[1]
      hArr[i] = st[2]
      nArr[i] = st[3]
      if (st[0] > vMax) vMax = st[0]
      if (st[0] < vMin) vMin = st[0]
      if (!inSpike && st[0] > 0.0) {
        spikes++
        inSpike = true
      } else if (inSpike && st[0] < -20.0) {
        inSpike = false
      }
    }
    return BiophysicsResult.Ok(
      HodgkinHuxleyTrajectory(
        tier = BiophysicsModelTier.HODGKIN_HUXLEY_ODE,
        timesMs = times,
        voltageMv = vArr,
        mGate = mArr,
        hGate = hArr,
        nGate = nArr,
        peakVoltageMv = vMax,
        minVoltageMv = vMin,
        spikeCount = spikes,
        scopeNote = "Single-compartment classic 1952 HH model at 6.3 °C; excludes dendritic cables and ion-concentration drift",
      ),
    )
  }

  // ---- Hemodynamics: Poiseuille (EF-10), Moens–Korteweg PWV & Windkessel (A52–A54) ----

  /**
   * Computes laminar vessel flow delegating to EF-10 [FluidMechanicsEngine.hagenPoiseuilleFlowRate],
   * hydraulic resistance `R = 8 μ L / (π r⁴)`, Reynolds number, optional Moens–Korteweg pulse-wave
   * velocity `√(E h / (2 ρ r))`, and optional 2-element Windkessel time constant `τ = R C`.
   */
  fun analyzeVascularSegment(
    vesselRadiusM: Double,
    vesselLengthM: Double,
    pressureDropPa: Double,
    dynamicViscosityPaS: Double = BiophysicsConstants.BLOOD_VISCOSITY_PA_S,
    bloodDensityKgM3: Double = BiophysicsConstants.BLOOD_DENSITY_KG_M3,
    wallYoungsModulusPa: Double? = null,
    wallThicknessM: Double? = null,
    arterialComplianceM3PerPa: Double? = null,
  ): BiophysicsResult<HemodynamicsResult> {
    if (!bloodDensityKgM3.isFinite() || bloodDensityKgM3 <= 0.0) {
      return errInvalid("bloodDensityKgM3 must be finite and > 0")
    }
    val qFlow = when (
      val r = FluidMechanicsEngine.hagenPoiseuilleFlowRate(vesselRadiusM, vesselLengthM, pressureDropPa, dynamicViscosityPaS)
    ) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return errInvalid("Poiseuille flow failed: ${r.failure}")
    }
    val resistance = (8.0 * dynamicViscosityPaS * vesselLengthM) / (PI * vesselRadiusM * vesselRadiusM * vesselRadiusM * vesselRadiusM)
    val area = PI * vesselRadiusM * vesselRadiusM
    val vMean = qFlow / area
    val re = (bloodDensityKgM3 * vMean * (2.0 * vesselRadiusM)) / dynamicViscosityPaS
    val pwv = if (wallYoungsModulusPa != null && wallThicknessM != null) {
      if (!wallYoungsModulusPa.isFinite() || wallYoungsModulusPa <= 0.0 ||
        !wallThicknessM.isFinite() || wallThicknessM <= 0.0
      ) {
        return errInvalid("wallYoungsModulusPa and wallThicknessM must be finite and > 0")
      }
      sqrt((wallYoungsModulusPa * wallThicknessM) / (2.0 * bloodDensityKgM3 * vesselRadiusM))
    } else null
    val tauWk = if (arterialComplianceM3PerPa != null) {
      if (!arterialComplianceM3PerPa.isFinite() || arterialComplianceM3PerPa <= 0.0) {
        return errInvalid("arterialComplianceM3PerPa must be finite and > 0")
      }
      resistance * arterialComplianceM3PerPa
    } else null
    return BiophysicsResult.Ok(
      HemodynamicsResult(
        tier = BiophysicsModelTier.HEMODYNAMICS_IDEALIZED,
        vesselRadiusM = vesselRadiusM,
        vesselLengthM = vesselLengthM,
        pressureDropPa = pressureDropPa,
        flowRateM3PerS = qFlow,
        hydraulicResistancePaSPerM3 = resistance,
        meanVelocityMps = vMean,
        reynoldsNumber = re,
        pulseWaveVelocityMps = pwv,
        windkesselTimeConstantS = tauWk,
        scopeNote = "Rigid-tube Newtonian steady Poiseuille model; excludes non-Newtonian blood rheology and branching networks",
      ),
    )
  }

  // ---- Biomolecular two-state folding equilibrium (A46–A48, EF-9 delegation) ----

  /**
   * Two-state conformational/folding equilibrium (`folded ⇌ unfolded`) with molar free-energy
   * difference [deltaGUnfoldJPerMol] (`G_unfolded - G_folded >= 0`), delegating Boltzmann statistics
   * directly to EF-9 [StatisticalMechanicsEngine.twoLevelSystem].
   */
  fun twoStateBiomolecularEquilibrium(
    deltaGUnfoldJPerMol: Double,
    temperatureK: Double = BiophysicsConstants.BODY_TEMP_K,
    unfoldedDegeneracy: Double = 1.0,
  ): BiophysicsResult<BiomolecularTwoStateResult> {
    if (!deltaGUnfoldJPerMol.isFinite() || deltaGUnfoldJPerMol < 0.0 ||
      !temperatureK.isFinite() || temperatureK <= 0.0 ||
      !unfoldedDegeneracy.isFinite() || unfoldedDegeneracy <= 0.0
    ) {
      return errInvalid("Require deltaGUnfoldJPerMol >= 0, temperatureK > 0, and unfoldedDegeneracy > 0")
    }
    val gapPerMoleculeJ = deltaGUnfoldJPerMol / AVOGADRO
    val ens = when (val r = StatisticalMechanicsEngine.twoLevelSystem(gapPerMoleculeJ, temperatureK, 1.0, unfoldedDegeneracy)) {
      is StatMechResult.Ok -> r.value
      is StatMechResult.Err -> return errInvalid("Two-level stat-mech failed: ${r.failure}")
    }
    val pFold = ens.probabilities[0]
    val pUnfold = ens.probabilities[1]
    val kEq = if (pFold > 0.0) pUnfold / pFold else Double.POSITIVE_INFINITY
    return BiophysicsResult.Ok(
      BiomolecularTwoStateResult(
        tier = BiophysicsModelTier.BIOMOLECULAR_TWO_STATE,
        temperatureK = temperatureK,
        deltaGJPerMol = deltaGUnfoldJPerMol,
        foldedFraction = pFold,
        unfoldedFraction = pUnfold,
        equilibriumConstantK = kEq,
        ensemble = ens,
        scopeNote = "Ideal two-state equilibrium omitting intermediates, solvent kinetics, and molecular dynamics",
      ),
    )
  }

  private fun errInvalid(msg: String): BiophysicsResult.Err = BiophysicsResult.Err(BiophysicsFailure.InvalidInput(msg))
}
