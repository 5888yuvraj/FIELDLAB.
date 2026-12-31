package com.example.physics.fluids

import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.IterativeSolverConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Presets & DTOs for F29–F34 ----

enum class EulerCasePreset(val label: String) {
  HORIZONTAL_NOZZLE("Horizontal Nozzle"),
  VERTICAL_JET("Vertical Jet (Gravity)"),
}

enum class NavierStokesCasePreset(val label: String) {
  COUETTE_POISEUILLE_1D("1D Couette–Poiseuille"),
  LID_DRIVEN_CAVITY_2D("2D Lid-Driven Cavity (EF-8)"),
}

data class VenturiEval(
  val fluid: FluidSubstancePreset,
  val d1M: Double,
  val d2M: Double,
  val area1M2: Double,
  val area2M2: Double,
  val p1KPa: Double,
  val deltaP12KPa: Double,
  val dischargeCoeff: Double,
  val pressureRecoveryFactor: Double,
  val idealFlowRateM3PerS: Double,
  val actualFlowRateM3PerS: Double,
  val v1MPerS: Double,
  val v2MPerS: Double,
  val p2KPa: Double,
  val p3RecoveredKPa: Double,
  val permanentLossKPa: Double,
  val pressureProfileXToKPa: List<Pair<Double, Double>>,
  val velocityProfileXToMps: List<Pair<Double, Double>>,
  val cavitationRisk: Boolean,
  val warningNote: String?,
  val scopeNote: String,
)

data class TorricelliEval(
  val fluid: FluidSubstancePreset,
  val headM: Double,
  val orificeDiameterM: Double,
  val nozzleDropM: Double,
  val tankAreaM2: Double,
  val cv: Double,
  val cc: Double,
  val cd: Double,
  val idealSpeedMPerS: Double,
  val actualSpeedMPerS: Double,
  val idealDischargeM3PerS: Double,
  val actualDischargeM3PerS: Double,
  val jetHorizontalRangeM: Double,
  val drainHalfTimeS: Double,
  val idealJetTrajectory: List<Pair<Double, Double>>,
  val actualJetTrajectory: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

data class DynamicPressureEval(
  val fluid: FluidSubstancePreset,
  val staticPressureKPa: Double,
  val speedMPerS: Double,
  val dynamicPressurePa: Double,
  val stagnationPressureKPa: Double,
  val machNumber: Double,
  val dynamicSharePct: Double,
  val speedCurveToDynamicKPa: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

data class PitotTubeEval(
  val fluid: FluidSubstancePreset,
  val stagnationMinusStaticPa: Double,
  val inferredSpeedMPerS: Double,
  val speedOfSoundMPerS: Double,
  val machNumber: Double,
  val waterColumnHeadMm: Double,
  val speedCurveDeltaPToV: List<Pair<Double, Double>>,
  val isLowMachValid: Boolean,
  val warningNote: String?,
  val scopeNote: String,
)

data class EulerEquationEval(
  val preset: EulerCasePreset,
  val fluid: FluidSubstancePreset,
  val inletSpeedMPerS: Double,
  val contractionRatio: Double,
  val ductLengthM: Double,
  val evalFractionS: Double,
  val localSpeedMPerS: Double,
  val inertialTermNPerM3: Double, // ρ v ∂v/∂s
  val pressureGradForceNPerM3: Double, // −∂p/∂s
  val bodyForceNPerM3: Double, // ρ g_s
  val momentumResidualNPerM3: Double, // ρ v ∂v/∂s + ∂p/∂s - ρ g_s
  val pressureProfileSToKPa: List<Pair<Double, Double>>,
  val speedProfileSToMps: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class NavierStokesEval(
  val preset: NavierStokesCasePreset,
  val reynoldsNumber: Double,
  val dynamicViscosityPaS: Double,
  val densityKgM3: Double,
  // 1D Couette–Poiseuille exact balance terms (N/m³)
  val inertialTermNPerM3: Double,
  val pressureGradForceNPerM3: Double,
  val viscousTermNPerM3: Double,
  val bodyForceNPerM3: Double,
  val residualNPerM3: Double,
  val channelProfileYToU: List<Pair<Double, Double>>,
  // Optional 2D cavity diagnostics (EF-8 ω–ψ bounded educational solve)
  val cavityGridN: Int?,
  val cavityConverged: Boolean?,
  val cavityStepsTaken: Int?,
  val cavityCenterU: List<Pair<Double, Double>>?, // (y/L, u/U_lid)
  val cavityStreamlines: List<Pair<Double, Double>>?, // normalized vortex center & psi grid preview
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for CI-11 F-B completion (`F29–F34`).
 * Reuses EF-8 [FluidMechanicsEngine] and [PotentialFlowAndCfdEngine] without duplication.
 */
object FluidFlowEquationsFacade {

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  private fun soundSpeed(fluid: FluidSubstancePreset): Double =
    if (fluid.properties.phase == FluidPhase.GAS) {
      sqrt(FluidConstants.AIR_GAMMA * FluidConstants.AIR_R_SPECIFIC_J_KG_K * 288.15)
    } else {
      sqrt((fluid.properties.bulkModulusPa ?: 2.18e9) / fluid.properties.densityKgM3)
    }

  // ---- F29: Venturi effect (reuses EF-8 venturiFlowRate, continuityVelocity, bernoulliStation2) ----
  fun evaluateVenturi(
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    inletDiameterM: Double = 0.16,
    throatDiameterM: Double = 0.08,
    inletPressureKPa: Double = 180.0,
    deltaP12KPa: Double = 45.0,
    dischargeCoeff: Double = 0.98,
    pressureRecoveryFactor: Double = 0.88,
  ): FluidResult<VenturiEval> {
    if (!inletDiameterM.isFinite() || inletDiameterM !in 0.02..0.5) return err("inletDiameterM must be in [0.02, 0.5] m")
    if (!throatDiameterM.isFinite() || throatDiameterM <= 0.0 || throatDiameterM >= inletDiameterM * 0.95) {
      return err("throatDiameterM must be > 0 and < 0.95 * inletDiameterM")
    }
    if (!inletPressureKPa.isFinite() || inletPressureKPa <= 0.0) return err("inletPressureKPa must be > 0")
    if (!deltaP12KPa.isFinite() || deltaP12KPa < 0.0) return err("deltaP12KPa must be >= 0")
    if (!dischargeCoeff.isFinite() || dischargeCoeff !in 0.5..1.0) return err("dischargeCoeff must be in [0.5, 1.0]")
    if (!pressureRecoveryFactor.isFinite() || pressureRecoveryFactor !in 0.0..1.0) return err("pressureRecoveryFactor must be in [0, 1]")

    val rho = fluid.properties.densityKgM3
    val a1 = 0.25 * PI * inletDiameterM * inletDiameterM
    val a2 = 0.25 * PI * throatDiameterM * throatDiameterM
    val dpPa = deltaP12KPa * 1_000.0

    val qIdeal = when (val r = FluidMechanicsEngine.venturiFlowRate(rho, a1, a2, dpPa, 1.0)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val qActual = when (val r = FluidMechanicsEngine.venturiFlowRate(rho, a1, a2, dpPa, dischargeCoeff)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val v1 = qActual / a1
    val v2 = when (val r = FluidMechanicsEngine.continuityVelocity(a1, v1, a2)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val p1Pa = inletPressureKPa * 1_000.0
    val p2Pa = p1Pa - dpPa
    val p3Pa = p2Pa + pressureRecoveryFactor * dpPa
    val permLossKPa = (p1Pa - p3Pa) / 1_000.0

    // Smooth axial profile x in [0, 1] (0..0.38 converge, 0.38..0.52 throat, 0.52..1.0 diverge)
    val pProf = ArrayList<Pair<Double, Double>>(25)
    val vProf = ArrayList<Pair<Double, Double>>(25)
    for (i in 0..24) {
      val s = i / 24.0
      val shape = when {
        s < 0.42 -> 0.5 * (1.0 - kotlin.math.cos(PI * s / 0.42))
        s <= 0.56 -> 1.0
        else -> 0.5 * (1.0 + kotlin.math.cos(PI * (s - 0.56) / 0.44))
      }
      val d = inletDiameterM + (throatDiameterM - inletDiameterM) * shape
      val a = 0.25 * PI * d * d
      val vs = qActual / a
      val bern = (FluidMechanicsEngine.bernoulliStation2(rho, p1Pa, v1, 0.0, vs, 0.0) as FluidResult.Ok).value
      val recoveryLoss = if (s > 0.56) (1.0 - pressureRecoveryFactor) * dpPa * ((s - 0.56) / 0.44) else 0.0
      pProf.add(s to ((bern.staticPressure2Pa - recoveryLoss) / 1_000.0))
      vProf.add(s to vs)
    }

    val pVapor = fluid.properties.vaporPressurePa ?: 0.0
    val cav = fluid.properties.phase == FluidPhase.LIQUID && p2Pa <= pVapor
    val warn = when {
      cav -> "Throat pressure (${String.format("%.1f", p2Pa / 1000.0)} kPa) ≤ vapor pressure: cavitation onset!"
      p2Pa < 0.0 -> "Predicted throat P₂ < 0 Pa (unphysical vacuum for liquid; lower ΔP or raise P₁)."
      fluid.properties.phase == FluidPhase.GAS && v2 / soundSpeed(fluid) > 0.3 ->
        "High throat Mach number (M > 0.3): incompressible Venturi equation loses accuracy."
      else -> null
    }
    return FluidResult.Ok(
      VenturiEval(
        fluid = fluid,
        d1M = inletDiameterM,
        d2M = throatDiameterM,
        area1M2 = a1,
        area2M2 = a2,
        p1KPa = inletPressureKPa,
        deltaP12KPa = deltaP12KPa,
        dischargeCoeff = dischargeCoeff,
        pressureRecoveryFactor = pressureRecoveryFactor,
        idealFlowRateM3PerS = qIdeal,
        actualFlowRateM3PerS = qActual,
        v1MPerS = v1,
        v2MPerS = v2,
        p2KPa = p2Pa / 1_000.0,
        p3RecoveredKPa = p3Pa / 1_000.0,
        permanentLossKPa = permLossKPa,
        pressureProfileXToKPa = pProf,
        velocityProfileXToMps = vProf,
        cavitationRisk = cav || p2Pa < 0.0,
        warningNote = warn,
        scopeNote = "Reuses EF-8 venturiFlowRate, continuityVelocity & bernoulliStation2. Steady, horizontal, incompressible flow with empirical C_d and diffuser recovery factor.",
      ),
    )
  }

  // ---- F30: Torricelli's theorem (reuses EF-8 torricelliSpeed & flowRates) ----
  fun evaluateTorricelli(
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    headM: Double = 3.2,
    orificeDiameterM: Double = 0.04,
    nozzleDropM: Double = 1.5,
    velocityCoeffCv: Double = 0.97,
    contractionCoeffCc: Double = 0.64,
    tankDiameterM: Double = 1.2,
  ): FluidResult<TorricelliEval> {
    if (!headM.isFinite() || headM !in 0.0..25.0) return err("headM must be in [0, 25] m")
    if (!orificeDiameterM.isFinite() || orificeDiameterM !in 0.005..0.25) return err("orificeDiameterM must be in [0.005, 0.25] m")
    if (!nozzleDropM.isFinite() || nozzleDropM !in 0.1..10.0) return err("nozzleDropM must be in [0.1, 10] m")
    if (!velocityCoeffCv.isFinite() || velocityCoeffCv !in 0.5..1.0) return err("velocityCoeffCv must be in [0.5, 1.0]")
    if (!contractionCoeffCc.isFinite() || contractionCoeffCc !in 0.5..1.0) return err("contractionCoeffCc must be in [0.5, 1.0]")
    if (!tankDiameterM.isFinite() || tankDiameterM <= orificeDiameterM) return err("tankDiameterM must exceed orificeDiameterM")

    val vIdeal = when (val r = FluidMechanicsEngine.torricelliSpeed(headM, 1.0)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val vActual = when (val r = FluidMechanicsEngine.torricelliSpeed(headM, velocityCoeffCv)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val cd = velocityCoeffCv * contractionCoeffCc
    val aOrifice = 0.25 * PI * orificeDiameterM * orificeDiameterM
    val aTank = 0.25 * PI * tankDiameterM * tankDiameterM
    val qIdeal = (FluidMechanicsEngine.flowRates(fluid.properties.densityKgM3, aOrifice, vIdeal) as FluidResult.Ok).value.first
    val qActual = cd * qIdeal
    val tFall = sqrt(2.0 * nozzleDropM / FluidConstants.G0)
    val range = vActual * tFall
    // Time for head to fall from h to h/2: t = (2 A_t / (Cd A_o sqrt(2g))) * (sqrt(h) - sqrt(h/2))
    val halfTime = if (headM > 0.0) {
      (2.0 * aTank / (cd * aOrifice * sqrt(2.0 * FluidConstants.G0))) * (sqrt(headM) - sqrt(0.5 * headM))
    } else 0.0

    val idealTraj = (0..20).map { i ->
      val tau = tFall * i / 20.0
      (vIdeal * tau) to (nozzleDropM - 0.5 * FluidConstants.G0 * tau * tau).coerceAtLeast(0.0)
    }
    val actualTraj = (0..20).map { i ->
      val tau = tFall * i / 20.0
      (vActual * tau) to (nozzleDropM - 0.5 * FluidConstants.G0 * tau * tau).coerceAtLeast(0.0)
    }
    val areaRatio = aOrifice / aTank
    val warn = if (areaRatio > 0.05) {
      "Orifice/tank area ratio (${String.format("%.1f", areaRatio * 100)}%) > 5%: negligible top-surface velocity assumption is weakened."
    } else if (headM == 0.0) {
      "Zero fluid head h = 0 m: efflux velocity is zero."
    } else null

    return FluidResult.Ok(
      TorricelliEval(
        fluid = fluid,
        headM = headM,
        orificeDiameterM = orificeDiameterM,
        nozzleDropM = nozzleDropM,
        tankAreaM2 = aTank,
        cv = velocityCoeffCv,
        cc = contractionCoeffCc,
        cd = cd,
        idealSpeedMPerS = vIdeal,
        actualSpeedMPerS = vActual,
        idealDischargeM3PerS = qIdeal,
        actualDischargeM3PerS = qActual,
        jetHorizontalRangeM = range,
        drainHalfTimeS = halfTime,
        idealJetTrajectory = idealTraj,
        actualJetTrajectory = actualTraj,
        warningNote = warn,
        scopeNote = "Reuses EF-8 torricelliSpeed (v = C_v √(2gh)) with C_d = C_c · C_v. Assumes large open tank (A_tank ≫ A_orifice) and atmospheric exit jet.",
      ),
    )
  }

  // ---- F31: Dynamic pressure ----
  fun evaluateDynamicPressure(
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    staticPressureKPa: Double = 101.325,
    speedMPerS: Double = 45.0,
  ): FluidResult<DynamicPressureEval> {
    if (!staticPressureKPa.isFinite() || staticPressureKPa < 0.0) return err("staticPressureKPa must be >= 0")
    if (!speedMPerS.isFinite() || speedMPerS !in 0.0..300.0) return err("speedMPerS must be in [0, 300] m/s")
    val rho = fluid.properties.densityKgM3
    val qPa = 0.5 * rho * speedMPerS * speedMPerS
    val p0KPa = staticPressureKPa + qPa / 1_000.0
    val mach = speedMPerS / soundSpeed(fluid)
    val share = if (p0KPa > 0.0) (qPa / 1_000.0) / p0KPa * 100.0 else 0.0
    val maxV = max(speedMPerS * 1.4, 60.0).coerceAtMost(300.0)
    val curve = (0..24).map { i ->
      val v = maxV * i / 24.0
      v to (0.5 * rho * v * v / 1_000.0)
    }
    val warn = if (fluid.properties.phase == FluidPhase.GAS && mach > 0.3) {
      "M = ${String.format("%.2f", mach)} > 0.3: compressible stagnation pressure exceeds P_s + ½ρv²."
    } else null
    return FluidResult.Ok(
      DynamicPressureEval(
        fluid = fluid,
        staticPressureKPa = staticPressureKPa,
        speedMPerS = speedMPerS,
        dynamicPressurePa = qPa,
        stagnationPressureKPa = p0KPa,
        machNumber = mach,
        dynamicSharePct = share,
        speedCurveToDynamicKPa = curve,
        warningNote = warn,
        scopeNote = "Separates static (P_s), dynamic (q = ½ρv²), and stagnation (P₀ = P_s + q) pressures for steady incompressible flow.",
      ),
    )
  }

  // ---- F32: Pitot tube (reuses EF-8 pitotStaticSpeed) ----
  fun evaluatePitotTube(
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    deltaPPa: Double = 1_500.0,
    staticPressureKPa: Double = 101.325,
  ): FluidResult<PitotTubeEval> {
    if (!deltaPPa.isFinite() || deltaPPa < 0.0) return err("P₀ − P_s must be >= 0")
    if (!staticPressureKPa.isFinite() || staticPressureKPa < 0.0) return err("staticPressureKPa must be >= 0")
    val pStat = staticPressureKPa * 1_000.0
    val v = when (val r = FluidMechanicsEngine.pitotStaticSpeed(fluid.properties.densityKgM3, pStat + deltaPPa, pStat)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val a = soundSpeed(fluid)
    val mach = v / a
    val lowMach = fluid.properties.phase != FluidPhase.GAS || mach <= 0.3
    val mmH2O = deltaPPa / (FluidConstants.WATER_DENSITY_20C_KG_M3 * FluidConstants.G0) * 1_000.0
    val maxDp = max(deltaPPa * 1.6, 500.0)
    val curve = (0..24).map { i ->
      val dp = maxDp * i / 24.0
      dp to (FluidMechanicsEngine.pitotStaticSpeed(fluid.properties.densityKgM3, pStat + dp, pStat) as FluidResult.Ok).value
    }
    val warn = when {
      deltaPPa == 0.0 -> "Zero pressure difference: inferred speed v = 0 m/s."
      !lowMach -> "M = ${String.format("%.2f", mach)} > 0.3: incompressible Pitot formula overestimates true airspeed; compressible isentropic correction required."
      else -> null
    }
    return FluidResult.Ok(
      PitotTubeEval(
        fluid = fluid,
        stagnationMinusStaticPa = deltaPPa,
        inferredSpeedMPerS = v,
        speedOfSoundMPerS = a,
        machNumber = mach,
        waterColumnHeadMm = mmH2O,
        speedCurveDeltaPToV = curve,
        isLowMachValid = lowMach,
        warningNote = warn,
        scopeNote = "Reuses EF-8 pitotStaticSpeed v = √(2(P₀−P_s)/ρ). Valid for steady, inviscid, aligned Pitot-static probe at M ≤ 0.3.",
      ),
    )
  }

  // ---- F33: Euler's equation of fluid motion (inviscid 1D streamline balance) ----
  fun evaluateEulerEquation(
    preset: EulerCasePreset = EulerCasePreset.HORIZONTAL_NOZZLE,
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    inletSpeedMPerS: Double = 2.0,
    contractionRatio: Double = 2.0,
    ductLengthM: Double = 2.0,
    evalFractionS: Double = 0.5,
  ): FluidResult<EulerEquationEval> {
    if (!inletSpeedMPerS.isFinite() || inletSpeedMPerS !in 0.1..15.0) return err("inletSpeedMPerS must be in [0.1, 15] m/s")
    if (!contractionRatio.isFinite() || contractionRatio !in 1.0..4.0) return err("contractionRatio must be in [1.0, 4.0]")
    if (!ductLengthM.isFinite() || ductLengthM !in 0.2..10.0) return err("ductLengthM must be in [0.2, 10] m")
    if (!evalFractionS.isFinite() || evalFractionS !in 0.0..1.0) return err("evalFractionS must be in [0, 1]")

    val rho = fluid.properties.densityKgM3
    val p0Pa = 250_000.0
    val gs = if (preset == EulerCasePreset.VERTICAL_JET) -FluidConstants.G0 else 0.0
    val dvdsConst = if (preset == EulerCasePreset.HORIZONTAL_NOZZLE) {
      inletSpeedMPerS * (contractionRatio - 1.0) / ductLengthM
    } else 0.0

    fun vAt(frac: Double): Double = when (preset) {
      EulerCasePreset.HORIZONTAL_NOZZLE -> inletSpeedMPerS + dvdsConst * (frac * ductLengthM)
      EulerCasePreset.VERTICAL_JET -> {
        val s = frac * ductLengthM
        sqrt(max(0.0, inletSpeedMPerS * inletSpeedMPerS - 2.0 * FluidConstants.G0 * s))
      }
    }

    val vLocal = vAt(evalFractionS)
    val inertial = when (preset) {
      EulerCasePreset.HORIZONTAL_NOZZLE -> rho * vLocal * dvdsConst
      EulerCasePreset.VERTICAL_JET -> if (vLocal > 0.0) rho * gs else 0.0
    }
    val bodyForce = rho * gs
    // Euler's equation along streamline: ρ v ∂v/∂s = −∂p/∂s + ρ g_s => −∂p/∂s = inertial − bodyForce
    val pressureGradForce = inertial - bodyForce
    val residual = inertial - pressureGradForce - bodyForce

    val pProf = (0..20).map { i ->
      val f = i / 20.0
      val vf = vAt(f)
      val zf = if (preset == EulerCasePreset.VERTICAL_JET) f * ductLengthM else 0.0
      val pf = p0Pa + 0.5 * rho * (inletSpeedMPerS * inletSpeedMPerS - vf * vf) - rho * FluidConstants.G0 * zf
      f to (pf / 1_000.0)
    }
    val vProf = (0..20).map { i ->
      val f = i / 20.0
      f to vAt(f)
    }

    return FluidResult.Ok(
      EulerEquationEval(
        preset = preset,
        fluid = fluid,
        inletSpeedMPerS = inletSpeedMPerS,
        contractionRatio = contractionRatio,
        ductLengthM = ductLengthM,
        evalFractionS = evalFractionS,
        localSpeedMPerS = vLocal,
        inertialTermNPerM3 = inertial,
        pressureGradForceNPerM3 = pressureGradForce,
        bodyForceNPerM3 = bodyForce,
        momentumResidualNPerM3 = residual,
        pressureProfileSToKPa = pProf,
        speedProfileSToMps = vProf,
        scopeNote = "Steady inviscid Euler balance ρ(v·∇)v = −∇p + ρg (μ = 0, no viscous shear). Demonstrates force-density equilibrium along a 1D streamline.",
      ),
    )
  }

  // ---- F34: Navier–Stokes equations (1D exact Couette–Poiseuille + bounded EF-8 2D cavity) ----
  fun evaluateNavierStokes(
    preset: NavierStokesCasePreset = NavierStokesCasePreset.COUETTE_POISEUILLE_1D,
    fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL,
    pressureGradPaPerM: Double = -80.0,
    topWallSpeedMPerS: Double = 0.5,
    gapHeightM: Double = 0.02,
    gravityTiltDeg: Double = 0.0,
  ): FluidResult<NavierStokesEval> {
    if (!pressureGradPaPerM.isFinite() || pressureGradPaPerM !in -500.0..500.0) return err("pressureGradPaPerM must be in [-500, 500] Pa/m")
    if (!topWallSpeedMPerS.isFinite() || topWallSpeedMPerS !in 0.0..5.0) return err("topWallSpeedMPerS must be in [0, 5] m/s")
    if (!gapHeightM.isFinite() || gapHeightM !in 0.004..0.1) return err("gapHeightM must be in [0.004, 0.1] m")
    if (!gravityTiltDeg.isFinite() || gravityTiltDeg !in -30.0..30.0) return err("gravityTiltDeg must be in [-30, 30] deg")

    val rho = fluid.properties.densityKgM3
    val mu = fluid.properties.dynamicViscosityPaS
    val gx = FluidConstants.G0 * sin(Math.toRadians(gravityTiltDeg))
    val bodyForce = rho * gx
    val effGrad = pressureGradPaPerM - bodyForce // dp/dx - ρ g_x
    val pressureForce = -pressureGradPaPerM
    // Fully developed steady 1D NS: 0 = -dp/dx + μ d²u/dy² + ρ g_x  =>  μ d²u/dy² = dp/dx - ρ g_x
    val viscousTerm = effGrad
    val residual = 0.0 - (pressureForce + viscousTerm + bodyForce)

    val prof = (0..20).map { i ->
      val eta = i / 20.0
      val y = eta * gapHeightM
      val u = topWallSpeedMPerS * eta + (effGrad / (2.0 * mu)) * (y * y - gapHeightM * y)
      eta to u
    }
    val uMax = prof.maxOf { abs(it.second) }.coerceAtLeast(abs(topWallSpeedMPerS))
    val reChannel = rho * uMax * gapHeightM / max(1e-9, mu)

    return if (preset == NavierStokesCasePreset.COUETTE_POISEUILLE_1D) {
      FluidResult.Ok(
        NavierStokesEval(
          preset = preset,
          reynoldsNumber = reChannel,
          dynamicViscosityPaS = mu,
          densityKgM3 = rho,
          inertialTermNPerM3 = 0.0,
          pressureGradForceNPerM3 = pressureForce,
          viscousTermNPerM3 = viscousTerm,
          bodyForceNPerM3 = bodyForce,
          residualNPerM3 = residual,
          channelProfileYToU = prof,
          cavityGridN = null,
          cavityConverged = null,
          cavityStepsTaken = null,
          cavityCenterU = null,
          cavityStreamlines = null,
          scopeNote = "Exact steady 1D incompressible Navier–Stokes solution (Couette–Poiseuille channel flow): inertial term vanishes and −∂p/∂x + μ∂²u/∂y² + ρg_x = 0. Educational analytical case, not general-purpose CFD.",
        ),
      )
    } else {
      // Bounded educational EF-8 2D lid-driven cavity solve (small 11x11 grid, low step cap for instant offline response)
      val nGrid = 11
      val uLid = max(0.2, topWallSpeedMPerS)
      val reTarget = 40.0
      val muEff = (rho * uLid * 1.0 / reTarget).coerceAtLeast(1e-4)
      val cfg = LidDrivenCavityConfig(
        grid = Grid2D(nx = nGrid, ny = nGrid, dx = 1.0 / (nGrid - 1), dy = 1.0 / (nGrid - 1)),
        lidVelocityMPerS = uLid,
        densityKgM3 = rho,
        dynamicViscosityPaS = muEff,
        maxTimeSteps = 120,
        steadyTolDeltaOmega = 5e-3,
        computePressureField = false,
        poissonSolverConfig = IterativeSolverConfig(absTol = 1e-6, relTol = 1e-5, maxIterations = 400),
      )
      val sol = when (val r = PotentialFlowAndCfdEngine.solveLidDrivenCavity2D(cfg)) {
        is FluidResult.Ok -> r.value
        is FluidResult.Err -> return r
      }
      val midIx = nGrid / 2
      val centerU = (0 until nGrid).map { iy ->
        (iy.toDouble() / (nGrid - 1)) to (sol.uAt(midIx, iy) / uLid)
      }
      val samples = listOf(sol.primaryVortexCenter.x to sol.primaryVortexCenter.y)
      FluidResult.Ok(
        NavierStokesEval(
          preset = preset,
          reynoldsNumber = sol.reynoldsNumber,
          dynamicViscosityPaS = muEff,
          densityKgM3 = rho,
          inertialTermNPerM3 = rho * uLid * uLid,
          pressureGradForceNPerM3 = pressureForce,
          viscousTermNPerM3 = muEff * uLid,
          bodyForceNPerM3 = 0.0,
          residualNPerM3 = sol.maxAbsDivergence,
          channelProfileYToU = prof,
          cavityGridN = nGrid,
          cavityConverged = sol.converged,
          cavityStepsTaken = sol.timeStepsTaken,
          cavityCenterU = centerU,
          cavityStreamlines = samples,
          scopeNote = "Bounded 11×11 educational ω–ψ lid-driven cavity solve reusing EF-8 PotentialFlowAndCfdEngine (Re ≈ 40, capped at 120 steps). Not a general-purpose or high-Re CFD solver.",
        ),
      )
    }
  }
}
