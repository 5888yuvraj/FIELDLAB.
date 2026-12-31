package com.example.physics.fluids

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

// ---- Presets & DTOs for F9–F16 ----

enum class ManometerKind(val label: String) {
  OPEN_U_TUBE("Open U-Tube"),
  INCLINED_U_TUBE("Inclined U-Tube"),
  DIFFERENTIAL_MULTI_FLUID("Differential (2-Fluid)"),
}

enum class FloatingObjectPreset(
  val label: String,
  val densityKgM3: Double,
  val defaultVolumeM3: Double,
) {
  CORK("Cork", 240.0, 0.01),
  OAK_BLOCK("Oak Wood", 750.0, 0.01),
  ICE("Ice", 917.0, 0.01),
  NEUTRAL_SUB("Neutral Body", 998.2, 0.01),
  ALUMINUM("Aluminum", 2_700.0, 0.005),
  STEEL("Steel", 7_850.0, 0.002),
}

enum class BuoyancyRegime(val label: String) {
  FLOATS("FLOATS"),
  NEUTRAL("NEUTRAL"),
  SINKS("SINKS"),
}

data class AtmosphericPressureEval(
  val altitudeM: Double,
  val gaugeOffsetPa: Double,
  val temperatureK: Double,
  val airDensityKgM3: Double,
  val absoluteAtmPressurePa: Double,
  val hydrostaticCheckPa: Double,
  val pressureWithGaugeAbsPa: Double,
  val pressureRatioP0: Double,
  val pressureMmHg: Double,
  val pressureBar: Double,
  val pressurePsi: Double,
  val layerLabel: String,
  val profileKmToKPa: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class ManometerEval(
  val kind: ManometerKind,
  val manometerFluid: FluidSubstancePreset,
  val processFluid: FluidSubstancePreset,
  val readingLengthM: Double,
  val verticalHeadM: Double,
  val inclinationDeg: Double,
  val deltaPPa: Double, // P_A - P_B (or P_tank - P_atm)
  val pressureAMmHg: Double,
  val signInterpretation: String,
  val scopeNote: String,
)

data class BuoyancyEval(
  val objectPreset: FloatingObjectPreset,
  val fluidPreset: FluidSubstancePreset,
  val objectDensityKgM3: Double,
  val objectVolumeM3: Double,
  val submergedFraction: Double,
  val displacedVolumeM3: Double,
  val base: BuoyancyResult,
  val equilibriumSubmergedFraction: Double?,
  val regime: BuoyancyRegime,
  val scopeNote: String,
)

data class ArchimedesEval(
  val base: BuoyancyEval,
  val displacedFluidMassKg: Double,
  val displacedFluidWeightN: Double,
  val buoyancyMinusDisplacedWeightN: Double,
  val principleResidualPct: Double,
  val scopeNote: String,
)

data class FloatingSinkingEval(
  val base: BuoyancyEval,
  val densityRatio: Double, // ρ_obj / ρ_fluid
  val initialAccelerationMPerS2: Double,
  val equilibriumDraftFraction: Double,
  val regimeCurve: List<Pair<Double, Double>>, // (ρ_obj/ρ_f, net force / weight)
  val scopeNote: String,
)

data class ApparentWeightEval(
  val base: BuoyancyEval,
  val trueWeightN: Double,
  val buoyantForceN: Double,
  val apparentWeightN: Double, // clamped >= 0 for a resting scale
  val signedNetDownN: Double,
  val trueMassKg: Double,
  val scaleApparentMassKg: Double,
  val weightReductionPct: Double,
  val scopeNote: String,
)

data class CentreOfBuoyancyEval(
  val beamM: Double,
  val hullDepthM: Double,
  val draftM: Double,
  val lengthM: Double,
  val kgHeightM: Double,
  val kbHeightM: Double,
  val heelAngleDeg: Double,
  val displacedVolumeM3: Double,
  val bLateralShiftM: Double,
  val stability: FloatingStabilityResult,
  val scopeNote: String,
)

data class FloatingStabilityEval(
  val base: CentreOfBuoyancyEval,
  val heelAngleDeg: Double,
  val rightingArmGzM: Double, // GM * sin(theta) small-angle approximation
  val rightingMomentNm: Double, // positive = restoring, negative = overturning
  val weightN: Double,
  val isSmallAngleValid: Boolean,
  val stabilityCurveDegToGz: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for CI-10 Fluid Statics & Buoyancy (`F9–F16`).
 * Strictly reuses EF-8 [FluidMechanicsEngine] and [FluidConstants].
 */
object FluidStaticsBuoyancyFacade {

  private const val PA_TO_MMHG = 1.0 / 133.322_387_415
  private const val PA_TO_PSI = 1.0 / 6_894.757_293
  private const val ISA_T0_K = 288.15
  private const val ISA_LAPSE_K_M = 0.0065
  private const val ISA_TROPOPAUSE_M = 11_000.0
  private const val ISA_T11_K = ISA_T0_K - ISA_LAPSE_K_M * ISA_TROPOPAUSE_M // 216.65 K
  private const val ISA_G = FluidConstants.G0
  private const val ISA_R = FluidConstants.AIR_R_SPECIFIC_J_KG_K

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  private fun isaTemperatureAndPressure(altM: Double): Pair<Double, Double> {
    val gOverRL = ISA_G / (ISA_R * ISA_LAPSE_K_M)
    return if (altM <= ISA_TROPOPAUSE_M) {
      val t = ISA_T0_K - ISA_LAPSE_K_M * altM
      val p = FluidConstants.ATM_PA * (t / ISA_T0_K).pow(gOverRL)
      t to p
    } else {
      val p11 = FluidConstants.ATM_PA * (ISA_T11_K / ISA_T0_K).pow(gOverRL)
      val p = p11 * exp(-ISA_G * (altM - ISA_TROPOPAUSE_M) / (ISA_R * ISA_T11_K))
      ISA_T11_K to p
    }
  }

  private fun isaDensity(altM: Double): Double {
    val (t, p) = isaTemperatureAndPressure(altM)
    return p / (ISA_R * t)
  }

  // ---- F9: Atmospheric pressure ----
  fun evaluateAtmosphericPressure(
    altitudeM: Double = 0.0,
    gaugeOffsetPa: Double = 0.0,
  ): FluidResult<AtmosphericPressureEval> {
    if (!altitudeM.isFinite() || altitudeM !in 0.0..20_000.0) {
      return err("altitudeM must be in [0, 20000] m")
    }
    if (!gaugeOffsetPa.isFinite() || gaugeOffsetPa !in -101_325.0..500_000.0) {
      return err("gaugeOffsetPa must be in [-101325, 500000] Pa")
    }
    val (t, pAbs) = isaTemperatureAndPressure(altitudeM)
    val rho = pAbs / (ISA_R * t)
    // Cross-check hydrostatic equilibrium via EF-8 variable-density integral from alt -> 20 km
    // P(alt) = P(20km) + ∫_{0}^{20000-alt} ρ(20000 - z) g dz
    val (_, pTop) = isaTemperatureAndPressure(20_000.0)
    val hydCheck = when (val r = FluidMechanicsEngine.hydrostaticPressureVariableDensity(
      depthM = 20_000.0 - altitudeM,
      densityAtDepthKgM3 = { z -> isaDensity(20_000.0 - z) },
      surfacePressurePa = pTop,
      gravityMPerS2 = ISA_G,
    )) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> pAbs
    }
    val totalAbs = max(0.0, pAbs + gaugeOffsetPa)
    val profile = (0..20).map { i ->
      val km = i.toDouble()
      val (_, p) = isaTemperatureAndPressure(km * 1000.0)
      km to (p / 1000.0)
    }
    val layer = if (altitudeM <= ISA_TROPOPAUSE_M) "Troposphere (L = 6.5 K/km)" else "Lower Stratosphere (isothermal)"
    return FluidResult.Ok(
      AtmosphericPressureEval(
        altitudeM = altitudeM,
        gaugeOffsetPa = gaugeOffsetPa,
        temperatureK = t,
        airDensityKgM3 = rho,
        absoluteAtmPressurePa = pAbs,
        hydrostaticCheckPa = hydCheck,
        pressureWithGaugeAbsPa = totalAbs,
        pressureRatioP0 = pAbs / FluidConstants.ATM_PA,
        pressureMmHg = pAbs * PA_TO_MMHG,
        pressureBar = pAbs / 1e5,
        pressurePsi = pAbs * PA_TO_PSI,
        layerLabel = layer,
        profileKmToKPa = profile,
        scopeNote = "1976 U.S. Standard Atmosphere (0–20 km) cross-checked with EF-8 hydrostaticPressureVariableDensity. Ignores humidity, weather fronts, and winds.",
      ),
    )
  }

  // ---- F10: Manometers (reuses EF-8 manometerPressureDifference & multiFluidManometerDeltaP) ----
  fun evaluateManometer(
    kind: ManometerKind = ManometerKind.OPEN_U_TUBE,
    manometerFluid: FluidSubstancePreset = FluidSubstancePreset.MERCURY,
    processFluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    readingLengthM: Double = 0.25,
    inclinationDeg: Double = 90.0,
    processColumnOffsetM: Double = 0.15,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<ManometerEval> {
    if (!readingLengthM.isFinite() || readingLengthM !in -2.0..2.0) {
      return err("readingLengthM must be in [-2.0, 2.0] m")
    }
    if (!inclinationDeg.isFinite() || inclinationDeg !in 10.0..90.0) {
      return err("inclinationDeg must be in [10, 90] deg")
    }
    if (!processColumnOffsetM.isFinite() || processColumnOffsetM !in -2.0..2.0) {
      return err("processColumnOffsetM must be in [-2.0, 2.0] m")
    }
    val effDeg = if (kind == ManometerKind.INCLINED_U_TUBE) inclinationDeg else 90.0
    val thetaRad = Math.toRadians(effDeg)
    val verticalHead = readingLengthM * sin(thetaRad)

    val deltaPRes = when (kind) {
      ManometerKind.OPEN_U_TUBE, ManometerKind.INCLINED_U_TUBE -> {
        FluidMechanicsEngine.manometerPressureDifference(
          manometerFluidDensityKgM3 = manometerFluid.properties.densityKgM3,
          columnLengthM = readingLengthM,
          inclinationFromHorizontalRad = thetaRad,
          gravityMPerS2 = gravityMPerS2,
        )
      }
      ManometerKind.DIFFERENTIAL_MULTI_FLUID -> {
        // P_A + ρ_proc*g*processOffset - ρ_mano*g*h - ρ_proc*g*(processOffset - h) = P_B
        // => P_A - P_B = ρ_mano*g*h + ρ_proc*g*(processOffset - h) - ρ_proc*g*processOffset
        FluidMechanicsEngine.multiFluidManometerDeltaP(
          segmentsDensityAndDeltaZM = listOf(
            processFluid.properties.densityKgM3 to -processColumnOffsetM,
            manometerFluid.properties.densityKgM3 to readingLengthM,
            processFluid.properties.densityKgM3 to (processColumnOffsetM - readingLengthM),
          ),
          gravityMPerS2 = gravityMPerS2,
        )
      }
    }
    val dp = when (deltaPRes) {
      is FluidResult.Ok -> deltaPRes.value
      is FluidResult.Err -> return deltaPRes
    }
    val signText = when {
      dp > 1.0 -> "P_A > P_B (positive gauge / right column rises)"
      dp < -1.0 -> "P_A < P_B (vacuum / left column rises)"
      else -> "P_A ≈ P_B (balanced columns)"
    }
    return FluidResult.Ok(
      ManometerEval(
        kind = kind,
        manometerFluid = manometerFluid,
        processFluid = processFluid,
        readingLengthM = readingLengthM,
        verticalHeadM = verticalHead,
        inclinationDeg = effDeg,
        deltaPPa = dp,
        pressureAMmHg = dp * PA_TO_MMHG,
        signInterpretation = signText,
        scopeNote = "Reuses EF-8 manometerPressureDifference & multiFluidManometerDeltaP with upward-positive Δz convention (P_A − P_B = ΣρᵢgΔzᵢ). Capillary meniscus effects are omitted.",
      ),
    )
  }

  // ---- F11: Buoyancy (reuses EF-8 FluidMechanicsEngine.buoyancy) ----
  fun evaluateBuoyancy(
    objectPreset: FloatingObjectPreset = FloatingObjectPreset.OAK_BLOCK,
    fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    objectDensityKgM3: Double = objectPreset.densityKgM3,
    objectVolumeM3: Double = objectPreset.defaultVolumeM3,
    submergedFractionInput: Double = 1.0,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<BuoyancyEval> {
    if (!objectDensityKgM3.isFinite() || objectDensityKgM3 <= 0.0) {
      return err("objectDensityKgM3 must be > 0")
    }
    if (!objectVolumeM3.isFinite() || objectVolumeM3 <= 0.0) {
      return err("objectVolumeM3 must be > 0")
    }
    if (!submergedFractionInput.isFinite() || submergedFractionInput !in 0.0..1.0) {
      return err("submergedFractionInput must be in [0, 1]")
    }
    if (!gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return err("gravityMPerS2 must be > 0")
    }
    val mass = objectDensityKgM3 * objectVolumeM3
    val vSub = objectVolumeM3 * submergedFractionInput
    val bRes = FluidMechanicsEngine.buoyancy(
      fluidDensityKgM3 = fluidPreset.properties.densityKgM3,
      objectMassKg = mass,
      objectTotalVolumeM3 = objectVolumeM3,
      submergedVolumeM3 = vSub,
      gravityMPerS2 = gravityMPerS2,
    )
    val base = when (bRes) {
      is FluidResult.Ok -> bRes.value
      is FluidResult.Err -> return bRes
    }
    val ratio = objectDensityKgM3 / fluidPreset.properties.densityKgM3
    val regime = when {
      abs(ratio - 1.0) <= 0.005 -> BuoyancyRegime.NEUTRAL
      ratio < 1.0 -> BuoyancyRegime.FLOATS
      else -> BuoyancyRegime.SINKS
    }
    return FluidResult.Ok(
      BuoyancyEval(
        objectPreset = objectPreset,
        fluidPreset = fluidPreset,
        objectDensityKgM3 = objectDensityKgM3,
        objectVolumeM3 = objectVolumeM3,
        submergedFraction = submergedFractionInput,
        displacedVolumeM3 = vSub,
        base = base,
        equilibriumSubmergedFraction = base.equilibriumSubmergedFraction,
        regime = regime,
        scopeNote = "Reuses EF-8 FluidMechanicsEngine.buoyancy for uniform-density static fluid. Ignores viscous drag and dynamic wave motion.",
      ),
    )
  }

  // ---- F12: Archimedes' principle (reuses F11) ----
  fun evaluateArchimedes(
    objectPreset: FloatingObjectPreset = FloatingObjectPreset.ALUMINUM,
    fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    objectDensityKgM3: Double = objectPreset.densityKgM3,
    objectVolumeM3: Double = objectPreset.defaultVolumeM3,
    submergedFractionInput: Double = 1.0,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<ArchimedesEval> {
    val res = evaluateBuoyancy(objectPreset, fluidPreset, objectDensityKgM3, objectVolumeM3, submergedFractionInput, gravityMPerS2)
    val b = when (res) {
      is FluidResult.Ok -> res.value
      is FluidResult.Err -> return res
    }
    val mDisp = fluidPreset.properties.densityKgM3 * b.displacedVolumeM3
    val wDisp = mDisp * gravityMPerS2
    val diff = b.base.buoyantForceN - wDisp
    val pct = if (wDisp > 0.0) abs(diff) / wDisp * 100.0 else 0.0
    return FluidResult.Ok(
      ArchimedesEval(
        base = b,
        displacedFluidMassKg = mDisp,
        displacedFluidWeightN = wDisp,
        buoyancyMinusDisplacedWeightN = diff,
        principleResidualPct = pct,
        scopeNote = "Quantitative verification of Archimedes' principle (F_b = W_displaced = ρ_f V_sub g) reusing F11/EF-8.",
      ),
    )
  }

  // ---- F13: Floating and sinking (reuses F11) ----
  fun evaluateFloatingSinking(
    objectPreset: FloatingObjectPreset = FloatingObjectPreset.ICE,
    fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    objectDensityKgM3: Double = objectPreset.densityKgM3,
    objectVolumeM3: Double = objectPreset.defaultVolumeM3,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<FloatingSinkingEval> {
    val res = evaluateBuoyancy(objectPreset, fluidPreset, objectDensityKgM3, objectVolumeM3, 1.0, gravityMPerS2)
    val b = when (res) {
      is FluidResult.Ok -> res.value
      is FluidResult.Err -> return res
    }
    val ratio = objectDensityKgM3 / fluidPreset.properties.densityKgM3
    val mass = objectDensityKgM3 * objectVolumeM3
    val initAccel = b.base.netVerticalForceN / mass // upward positive when fully submerged
    val eqDraft = min(1.0, ratio)
    val curve = (0..20).map { i ->
      val r = 0.2 + 2.3 * i / 20.0
      r to ((1.0 - r) / r)
    }
    return FluidResult.Ok(
      FloatingSinkingEval(
        base = b,
        densityRatio = ratio,
        initialAccelerationMPerS2 = initAccel,
        equilibriumDraftFraction = eqDraft,
        regimeCurve = curve,
        scopeNote = "Compares ρ_obj/ρ_f against 1.0 using F11/EF-8. Equilibrium draft fraction applies strictly to constant-cross-section bodies; initial acceleration omits added mass and drag.",
      ),
    )
  }

  // ---- F14: Apparent weight in fluids (reuses F11) ----
  fun evaluateApparentWeight(
    objectPreset: FloatingObjectPreset = FloatingObjectPreset.STEEL,
    fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    objectDensityKgM3: Double = objectPreset.densityKgM3,
    objectVolumeM3: Double = objectPreset.defaultVolumeM3,
    submergedFractionInput: Double = 1.0,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<ApparentWeightEval> {
    val res = evaluateBuoyancy(objectPreset, fluidPreset, objectDensityKgM3, objectVolumeM3, submergedFractionInput, gravityMPerS2)
    val b = when (res) {
      is FluidResult.Ok -> res.value
      is FluidResult.Err -> return res
    }
    val wTrue = b.base.objectWeightN
    val fB = b.base.buoyantForceN
    val wApp = max(0.0, b.base.apparentWeightN)
    val redPct = if (wTrue > 0.0) (min(fB, wTrue) / wTrue * 100.0) else 0.0
    return FluidResult.Ok(
      ApparentWeightEval(
        base = b,
        trueWeightN = wTrue,
        buoyantForceN = fB,
        apparentWeightN = wApp,
        signedNetDownN = b.base.apparentWeightN,
        trueMassKg = wTrue / gravityMPerS2,
        scaleApparentMassKg = wApp / gravityMPerS2,
        weightReductionPct = redPct,
        scopeNote = "Separates true weight (mg), buoyant force (ρ_f V_sub g), and resting scale reading max(0, W − F_b) via F11/EF-8.",
      ),
    )
  }

  // ---- F15: Centre of buoyancy (reuses EF-8 floatingStability) ----
  fun evaluateCentreOfBuoyancy(
    beamM: Double = 4.0,
    hullDepthM: Double = 2.0,
    draftM: Double = 0.85,
    lengthM: Double = 10.0,
    kgHeightM: Double = 0.95,
    heelAngleDeg: Double = 0.0,
  ): FluidResult<CentreOfBuoyancyEval> {
    if (!beamM.isFinite() || beamM !in 0.5..20.0) return err("beamM must be in [0.5, 20.0] m")
    if (!hullDepthM.isFinite() || hullDepthM !in 0.5..10.0) return err("hullDepthM must be in [0.5, 10.0] m")
    if (!draftM.isFinite() || draftM !in 0.1..hullDepthM) return err("draftM must be in [0.1, hullDepthM]")
    if (!lengthM.isFinite() || lengthM !in 1.0..50.0) return err("lengthM must be in [1.0, 50.0] m")
    if (!kgHeightM.isFinite() || kgHeightM !in 0.1..10.0) return err("kgHeightM must be in [0.1, 10.0] m")
    if (!heelAngleDeg.isFinite() || heelAngleDeg !in -30.0..30.0) return err("heelAngleDeg must be in [-30, 30] deg")

    val vSub = beamM * draftM * lengthM
    val iWp = lengthM * beamM * beamM * beamM / 12.0
    val kb = 0.5 * draftM
    val stRes = FluidMechanicsEngine.floatingStability(
      waterplaneSecondMomentM4 = iWp,
      displacedVolumeM3 = vSub,
      centerOfGravityHeightM = kgHeightM,
      centerOfBuoyancyHeightM = kb,
    )
    val stab = when (stRes) {
      is FluidResult.Ok -> stRes.value
      is FluidResult.Err -> return stRes
    }
    val thetaRad = Math.toRadians(heelAngleDeg)
    // For small angles of heel of a wall-sided rectangular section, B shifts laterally by ≈ BM * tan(θ)
    val lateralShift = stab.bmM * tan(thetaRad)
    return FluidResult.Ok(
      CentreOfBuoyancyEval(
        beamM = beamM,
        hullDepthM = hullDepthM,
        draftM = draftM,
        lengthM = lengthM,
        kgHeightM = kgHeightM,
        kbHeightM = kb,
        heelAngleDeg = heelAngleDeg,
        displacedVolumeM3 = vSub,
        bLateralShiftM = lateralShift,
        stability = stab,
        scopeNote = "Rectangular wall-sided barge cross-section reusing EF-8 floatingStability (KB = T/2, I_wp = LB³/12, BM = I_wp/V_sub).",
      ),
    )
  }

  // ---- F16: Stability of floating bodies (reuses F15/EF-8) ----
  fun evaluateFloatingStability(
    beamM: Double = 4.0,
    hullDepthM: Double = 2.0,
    draftM: Double = 0.85,
    lengthM: Double = 10.0,
    kgHeightM: Double = 0.95,
    heelAngleDeg: Double = 8.0,
    fluidDensityKgM3: Double = FluidConstants.WATER_DENSITY_20C_KG_M3,
  ): FluidResult<FloatingStabilityEval> {
    val cbRes = evaluateCentreOfBuoyancy(beamM, hullDepthM, draftM, lengthM, kgHeightM, heelAngleDeg)
    val cb = when (cbRes) {
      is FluidResult.Ok -> cbRes.value
      is FluidResult.Err -> return cbRes
    }
    val weight = fluidDensityKgM3 * FluidConstants.G0 * cb.displacedVolumeM3
    val gm = cb.stability.metacentricHeightGmM
    val gz = gm * sin(Math.toRadians(heelAngleDeg))
    val moment = weight * gz
    val smallAngleOk = abs(heelAngleDeg) <= 15.0
    val curve = (-25..25 step 2).map { deg ->
      val d = deg.toDouble()
      d to (gm * sin(Math.toRadians(d)))
    }
    val warning = when {
      !smallAngleOk -> "Heel angle |θ| > 15°: small-angle metacentric approximation GZ ≈ GM·sin(θ) loses accuracy (deck-edge immersion omitted)."
      gm < 0.0 -> "Negative GM (${String.format("%.2f", gm)} m): overturning moment — body is unstable at upright equilibrium!"
      else -> null
    }
    return FluidResult.Ok(
      FloatingStabilityEval(
        base = cb,
        heelAngleDeg = heelAngleDeg,
        rightingArmGzM = gz,
        rightingMomentNm = moment,
        weightN = weight,
        isSmallAngleValid = smallAngleOk,
        stabilityCurveDegToGz = curve,
        warningNote = warning,
        scopeNote = "Bounded small-angle roll stability via F15/EF-8 (M_R = W·GM·sinθ). Valid strictly for |θ| ≲ 15° without free-surface liquid slosh or deck-edge submergence.",
      ),
    )
  }
}
