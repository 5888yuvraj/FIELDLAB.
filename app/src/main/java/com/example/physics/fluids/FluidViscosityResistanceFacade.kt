package com.example.physics.fluids

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

// ---- Presets & DTOs for F35–F48 ----

enum class NonNewtonianPreset(
  val label: String,
  val k: Double,
  val n: Double,
  val yieldStressPa: Double,
  val description: String,
) {
  SHEAR_THINNING("Shear-Thinning (n=0.55)", 1.2, 0.55, 0.0, "Apparent viscosity decreases with shear rate (e.g., paint, ketchup)."),
  SHEAR_THICKENING("Shear-Thickening (n=1.45)", 0.35, 1.45, 0.0, "Apparent viscosity rises sharply under rapid shear (e.g., cornstarch)."),
  BINGHAM_PLASTIC("Bingham Plastic", 0.5, 1.0, 25.0, "Rigid below yield stress τ_y; flows linearly once τ > τ_y (e.g., toothpaste)."),
  HERSCHEL_BULKLEY("Herschel–Bulkley", 0.9, 0.7, 15.0, "Combines yield stress τ_y with shear-thinning flow behaviour."),
}

enum class SphereMaterialPreset(val label: String, val densityKgM3: Double) {
  CORK("Cork", 240.0),
  AIR_BUBBLE("Air Bubble", 1.225),
  NYLON("Nylon", 1_140.0),
  GLASS("Glass", 2_500.0),
  STEEL("Steel", 7_850.0),
}

enum class ReynoldsGeometryPreset(
  val label: String,
  val charLengthName: String,
  val critLow: Double,
  val critHigh: Double,
  val regimeGuidance: String,
) {
  INTERNAL_PIPE("Circular Pipe", "Diameter D", 2_300.0, 4_000.0, "Pipe flow: laminar < 2300, transitional 2300–4000, turbulent > 4000."),
  FLAT_PLATE("Flat Plate", "Distance x", 3.5e5, 5.0e5, "Zero-pressure-gradient plate: transition typically occurs near Re_x ≈ 5×10⁵."),
  SPHERE("Sphere (External)", "Diameter d", 0.5, 2.0e5, "Sphere: Stokes creeping < 0.5, steady/unsteady wake up to drag crisis ≈ 2×10⁵–4×10⁵."),
}

enum class DragBodyPreset(val label: String, val highReCd: Double) {
  SPHERE("Sphere", 0.47),
  CYLINDER("Cylinder (⊥)", 1.15),
  FLAT_PLATE("Flat Plate (⊥)", 1.98),
  STREAMLINED_FOIL("Streamlined Foil", 0.045),
}

data class ViscosityCouetteEval(
  val fluid: FluidSubstancePreset,
  val plateSpeedMPerS: Double,
  val gapHeightM: Double,
  val plateAreaM2: Double,
  val shearRateSInv: Double,
  val shearStressPa: Double,
  val shearForceN: Double,
  val velocityProfileYToU: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class DynamicViscosityEval(
  val fluid: FluidSubstancePreset,
  val shearRateSInv: Double,
  val muPaS: Double,
  val muMPaS: Double, // = cP
  val muPoise: Double,
  val shearStressPa: Double,
  val comparisonMuBars: List<Pair<String, Double>>, // log-friendly mPa·s values
  val scopeNote: String,
)

data class KinematicViscosityEval(
  val fluid: FluidSubstancePreset,
  val muPaS: Double,
  val densityKgM3: Double,
  val nuM2PerS: Double,
  val nuMm2PerS: Double, // = cSt
  val nuStokes: Double,
  val comparisonNuBars: List<Pair<String, Double>>, // cSt values
  val scopeNote: String,
)

data class NewtonianFluidEval(
  val fluid: FluidSubstancePreset,
  val shearRateSInv: Double,
  val shearStressPa: Double,
  val muPaS: Double,
  val stressCurve: List<Pair<Double, Double>>,
  val viscosityCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class NonNewtonianFluidEval(
  val preset: NonNewtonianPreset,
  val shearRateSInv: Double,
  val shearStressPa: Double,
  val apparentViscosityPaS: Double,
  val newtonianRefCurve: List<Pair<Double, Double>>,
  val modelCurve: List<Pair<Double, Double>>,
  val apparentViscCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class PoiseuilleLawEval(
  val fluid: FluidSubstancePreset,
  val radiusM: Double,
  val lengthM: Double,
  val pressureDropKPa: Double,
  val flowRateM3PerS: Double,
  val flowRateLPerMin: Double,
  val hydraulicResistance: Double,
  val reynoldsNumber: Double,
  val isLaminarValid: Boolean,
  val r4CurveMmToLpm: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

data class HagenPoiseuilleEval(
  val fluid: FluidSubstancePreset,
  val radiusM: Double,
  val lengthM: Double,
  val pressureDropKPa: Double,
  val flowRateM3PerS: Double,
  val meanVelocityMPerS: Double,
  val maxVelocityMPerS: Double,
  val wallShearStressPa: Double,
  val reynoldsNumber: Double,
  val isLaminarValid: Boolean,
  val velocityProfile: List<Pair<Double, Double>>, // (r/R, u/u_max)
  val shearProfile: List<Pair<Double, Double>>, // (r/R, τ/τ_w)
  val warningNote: String?,
  val scopeNote: String,
)

data class StokesLawEval(
  val fluid: FluidSubstancePreset,
  val sphereRadiusM: Double,
  val speedMPerS: Double,
  val stokesDragN: Double,
  val schillerNaumannDragN: Double,
  val sphereRe: Double,
  val isCreepingValid: Boolean,
  val speedCurveToDrag: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

data class TerminalVelocityEval(
  val sphereMaterial: SphereMaterialPreset,
  val fluid: FluidSubstancePreset,
  val sphereRadiusM: Double,
  val isRising: Boolean,
  val stokesTerminalSpeedMPerS: Double, // signed (+ upward rising, - downward settling)
  val terminalRe: Double,
  val isStokesValid: Boolean,
  val buoyancyForceN: Double,
  val weightForceN: Double,
  val netBuoyantWeightN: Double,
  val velocityTimeHistory: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

data class ReynoldsNumberEval(
  val geometry: ReynoldsGeometryPreset,
  val fluid: FluidSubstancePreset,
  val speedMPerS: Double,
  val charLengthM: Double,
  val reynoldsNumber: Double,
  val inertialScalePa: Double,
  val viscousScalePa: Double,
  val regimeLabel: String,
  val scopeNote: String,
)

data class DragCoefficientEval(
  val body: DragBodyPreset,
  val fluid: FluidSubstancePreset,
  val speedMPerS: Double,
  val refAreaM2: Double,
  val charLengthM: Double,
  val reynoldsNumber: Double,
  val cdUsed: Double,
  val dragForceN: Double,
  val dynamicPressurePa: Double,
  val logReToCdCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class BoundaryLayerEval(
  val fluid: FluidSubstancePreset,
  val freeStreamU: Double,
  val plateLengthM: Double,
  val evalXM: Double,
  val result: BoundaryLayerResult,
  val laminarProfileYToU: List<Pair<Double, Double>>, // (y/δ, u/U)
  val turbulentProfileYToU: List<Pair<Double, Double>>, // (y/δ, u/U)
  val deltaEnvelopeXToMm: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class FlowSeparationEval(
  val adverseGradientStrength: Double, // 0..1 normalized
  val separationFracX: Double?, // null = stays attached
  val isSeparated: Boolean,
  val profiles: List<Pair<Double, List<Pair<Double, Double>>>>, // (x/L, [(y/δ, u/U)])
  val scopeNote: String,
)

data class SkinFrictionEval(
  val fluid: FluidSubstancePreset,
  val freeStreamU: Double,
  val plateLengthM: Double,
  val evalXM: Double,
  val result: BoundaryLayerResult,
  val localWallShearPa: Double,
  val totalFrictionDragBothSidesN: Double,
  val cfCurveXToCf: List<Pair<Double, Double>>,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for CI-11 Viscosity & Resistance (`F35–F48`).
 * Strictly reuses EF-8 [FluidMechanicsEngine] and [PotentialFlowAndCfdEngine].
 * Stops strictly after `F48` (`Skin friction`).
 */
object FluidViscosityResistanceFacade {

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  private fun schillerNaumannCd(re: Double): Double = when {
    re <= 1e-6 -> 24.0 / 1e-6
    re <= 1000.0 -> (24.0 / re) * (1.0 + 0.15 * re.pow(0.687))
    re < 2e5 -> 0.44
    else -> 0.20 // post drag-crisis indicative value for smooth sphere
  }

  // ---- F35: Viscosity (Couette shear gradient) ----
  fun evaluateViscosityCouette(
    fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL,
    plateSpeedMPerS: Double = 0.8,
    gapHeightM: Double = 0.01,
    plateAreaM2: Double = 0.25,
  ): FluidResult<ViscosityCouetteEval> {
    if (!plateSpeedMPerS.isFinite() || plateSpeedMPerS !in 0.0..5.0) return err("plateSpeedMPerS must be in [0, 5] m/s")
    if (!gapHeightM.isFinite() || gapHeightM !in 0.001..0.05) return err("gapHeightM must be in [0.001, 0.05] m")
    if (!plateAreaM2.isFinite() || plateAreaM2 <= 0.0) return err("plateAreaM2 must be > 0")

    val gDot = plateSpeedMPerS / gapHeightM
    val tau = when (val r = FluidMechanicsEngine.newtonianShearStress(fluid.properties.dynamicViscosityPaS, gDot)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val prof = (0..10).map { i ->
      val eta = i / 10.0
      eta to (eta * plateSpeedMPerS)
    }
    return FluidResult.Ok(
      ViscosityCouetteEval(
        fluid = fluid,
        plateSpeedMPerS = plateSpeedMPerS,
        gapHeightM = gapHeightM,
        plateAreaM2 = plateAreaM2,
        shearRateSInv = gDot,
        shearStressPa = tau,
        shearForceN = tau * plateAreaM2,
        velocityProfileYToU = prof,
        scopeNote = "Couette steady laminar shear between parallel plates reusing EF-8 newtonianShearStress (τ = μ·U/h).",
      ),
    )
  }

  // ---- F36: Dynamic viscosity ----
  fun evaluateDynamicViscosity(
    fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL,
    shearRateSInv: Double = 100.0,
  ): FluidResult<DynamicViscosityEval> {
    if (!shearRateSInv.isFinite() || shearRateSInv !in 0.0..1000.0) return err("shearRateSInv must be in [0, 1000] s⁻¹")
    val mu = fluid.properties.dynamicViscosityPaS
    val tau = (FluidMechanicsEngine.newtonianShearStress(mu, shearRateSInv) as FluidResult.Ok).value
    val bars = listOf(
      FluidSubstancePreset.AIR,
      FluidSubstancePreset.FRESH_WATER,
      FluidSubstancePreset.ETHANOL,
      FluidSubstancePreset.MERCURY,
      FluidSubstancePreset.OLIVE_OIL,
      FluidSubstancePreset.GLYCERIN,
    ).map { it.label.take(6) to (it.properties.dynamicViscosityPaS * 1_000.0) }
    return FluidResult.Ok(
      DynamicViscosityEval(
        fluid = fluid,
        shearRateSInv = shearRateSInv,
        muPaS = mu,
        muMPaS = mu * 1_000.0,
        muPoise = mu * 10.0,
        shearStressPa = tau,
        comparisonMuBars = bars,
        scopeNote = "Newton's law of viscosity τ = μ·du/dy (1 Pa·s = 10 Poise = 1000 cP). Assumes isothermal Newtonian fluid.",
      ),
    )
  }

  // ---- F37: Kinematic viscosity ----
  fun evaluateKinematicViscosity(
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
  ): FluidResult<KinematicViscosityEval> {
    val mu = fluid.properties.dynamicViscosityPaS
    val rho = fluid.properties.densityKgM3
    val nu = fluid.properties.kinematicViscosityM2PerS
    val bars = listOf(
      FluidSubstancePreset.MERCURY,
      FluidSubstancePreset.FRESH_WATER,
      FluidSubstancePreset.ETHANOL,
      FluidSubstancePreset.AIR,
      FluidSubstancePreset.OLIVE_OIL,
      FluidSubstancePreset.GLYCERIN,
    ).map { it.label.take(6) to (it.properties.kinematicViscosityM2PerS * 1e6) }
    return FluidResult.Ok(
      KinematicViscosityEval(
        fluid = fluid,
        muPaS = mu,
        densityKgM3 = rho,
        nuM2PerS = nu,
        nuMm2PerS = nu * 1e6,
        nuStokes = nu * 1e4,
        comparisonNuBars = bars,
        scopeNote = "Kinematic viscosity ν = μ/ρ (1 m²/s = 10⁴ Stokes = 10⁶ cSt). Note air has higher ν than water because ρ_air ≪ ρ_water.",
      ),
    )
  }

  // ---- F38: Newtonian fluids ----
  fun evaluateNewtonian(
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    shearRateSInv: Double = 250.0,
  ): FluidResult<NewtonianFluidEval> {
    if (!shearRateSInv.isFinite() || shearRateSInv !in 0.0..1000.0) return err("shearRateSInv must be in [0, 1000] s⁻¹")
    val mu = fluid.properties.dynamicViscosityPaS
    val tau = (FluidMechanicsEngine.newtonianShearStress(mu, shearRateSInv) as FluidResult.Ok).value
    val sCurve = (0..20).map { i -> val g = i * 50.0; g to (mu * g) }
    val vCurve = (0..20).map { i -> val g = i * 50.0; g to mu }
    return FluidResult.Ok(
      NewtonianFluidEval(
        fluid = fluid,
        shearRateSInv = shearRateSInv,
        shearStressPa = tau,
        muPaS = mu,
        stressCurve = sCurve,
        viscosityCurve = vCurve,
        scopeNote = "Linear τ = μ·γ̇ with constant μ at fixed temperature and pressure (EF-8 newtonianShearStress).",
      ),
    )
  }

  // ---- F39: Non-Newtonian fluids (reuses EF-8 nonNewtonianShearStress) ----
  fun evaluateNonNewtonian(
    preset: NonNewtonianPreset = NonNewtonianPreset.SHEAR_THINNING,
    shearRateSInv: Double = 40.0,
  ): FluidResult<NonNewtonianFluidEval> {
    if (!shearRateSInv.isFinite() || shearRateSInv !in 0.0..200.0) return err("shearRateSInv must be in [0, 200] s⁻¹")
    val tau = when (val r = FluidMechanicsEngine.nonNewtonianShearStress(shearRateSInv, preset.k, preset.n, preset.yieldStressPa)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val muApp = if (shearRateSInv > 1e-6) tau / shearRateSInv else Double.POSITIVE_INFINITY
    val newtCurve = (0..25).map { i -> val g = i * 8.0; g to (0.6 * g) }
    val mCurve = (0..25).map { i ->
      val g = i * 8.0
      val t = (FluidMechanicsEngine.nonNewtonianShearStress(g, preset.k, preset.n, preset.yieldStressPa) as FluidResult.Ok).value
      g to t
    }
    val viscCurve = (1..25).map { i ->
      val g = i * 8.0
      val t = (FluidMechanicsEngine.nonNewtonianShearStress(g, preset.k, preset.n, preset.yieldStressPa) as FluidResult.Ok).value
      g to (t / g).coerceAtMost(20.0)
    }
    return FluidResult.Ok(
      NonNewtonianFluidEval(
        preset = preset,
        shearRateSInv = shearRateSInv,
        shearStressPa = tau,
        apparentViscosityPaS = muApp,
        newtonianRefCurve = newtCurve,
        modelCurve = mCurve,
        apparentViscCurve = viscCurve,
        scopeNote = "Reuses EF-8 Ostwald–de Waele / Herschel–Bulkley / Bingham constitutive relation: τ = τ_y + K|γ̇|ⁿ·sgn(γ̇). Omits thixotropy and viscoelastic memory.",
      ),
    )
  }

  // ---- F40: Poiseuille's law (reuses EF-8 hagenPoiseuilleFlowRate & reynoldsNumber) ----
  fun evaluatePoiseuillesLaw(
    fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL,
    radiusM: Double = 0.01,
    lengthM: Double = 2.0,
    pressureDropKPa: Double = 15.0,
  ): FluidResult<PoiseuilleLawEval> {
    if (!radiusM.isFinite() || radiusM !in 0.001..0.05) return err("radiusM must be in [0.001, 0.05] m")
    if (!lengthM.isFinite() || lengthM !in 0.1..20.0) return err("lengthM must be in [0.1, 20] m")
    if (!pressureDropKPa.isFinite() || pressureDropKPa < 0.0) return err("pressureDropKPa must be >= 0")

    val mu = fluid.properties.dynamicViscosityPaS
    val dpPa = pressureDropKPa * 1_000.0
    val q = when (val r = FluidMechanicsEngine.hagenPoiseuilleFlowRate(radiusM, lengthM, dpPa, mu)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val vMean = q / (PI * radiusM * radiusM)
    val re = (FluidMechanicsEngine.reynoldsNumber(fluid.properties.densityKgM3, vMean, 2.0 * radiusM, mu) as FluidResult.Ok).value
    val lamOk = re < 2_300.0
    val rHyd = (8.0 * mu * lengthM) / (PI * radiusM.pow(4.0))
    val curve = (1..20).map { i ->
      val rM = 0.001 + (0.029 * i / 20.0)
      val qr = (FluidMechanicsEngine.hagenPoiseuilleFlowRate(rM, lengthM, dpPa, mu) as FluidResult.Ok).value
      (rM * 1_000.0) to (qr * 60_000.0)
    }
    val warn = if (!lamOk) "Re = ${re.toInt()} ≥ 2300: Poiseuille's R⁴ law is invalid outside laminar pipe flow!" else null
    return FluidResult.Ok(
      PoiseuilleLawEval(
        fluid = fluid,
        radiusM = radiusM,
        lengthM = lengthM,
        pressureDropKPa = pressureDropKPa,
        flowRateM3PerS = q,
        flowRateLPerMin = q * 60_000.0,
        hydraulicResistance = rHyd,
        reynoldsNumber = re,
        isLaminarValid = lamOk,
        r4CurveMmToLpm = curve,
        warningNote = warn,
        scopeNote = "Reuses EF-8 hagenPoiseuilleFlowRate: Q = πR⁴ΔP/(8μL). Valid strictly for steady, fully developed, laminar Newtonian pipe flow (Re < 2300).",
      ),
    )
  }

  // ---- F41: Hagen–Poiseuille flow (profile + wall shear) ----
  fun evaluateHagenPoiseuille(
    fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN,
    radiusM: Double = 0.02,
    lengthM: Double = 2.0,
    pressureDropKPa: Double = 25.0,
  ): FluidResult<HagenPoiseuilleEval> {
    if (!radiusM.isFinite() || radiusM !in 0.002..0.1) return err("radiusM must be in [0.002, 0.1] m")
    if (!lengthM.isFinite() || lengthM !in 0.1..20.0) return err("lengthM must be in [0.1, 20] m")
    if (!pressureDropKPa.isFinite() || pressureDropKPa < 0.0) return err("pressureDropKPa must be >= 0")

    val mu = fluid.properties.dynamicViscosityPaS
    val dpPa = pressureDropKPa * 1_000.0
    val q = when (val r = FluidMechanicsEngine.hagenPoiseuilleFlowRate(radiusM, lengthM, dpPa, mu)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val vMean = q / (PI * radiusM * radiusM)
    val re = (FluidMechanicsEngine.reynoldsNumber(fluid.properties.densityKgM3, vMean, 2.0 * radiusM, mu) as FluidResult.Ok).value
    val lamOk = re < 2_300.0
    val tauW = radiusM * dpPa / (2.0 * lengthM)
    val vProf = (-12..12).map { i ->
      val rf = i / 12.0
      val u = (FluidMechanicsEngine.poiseuilleVelocityAtRadius(vMean, radiusM, rf * radiusM) as FluidResult.Ok).value
      rf to (if (vMean > 0.0) u / (2.0 * vMean) else 0.0)
    }
    val sProf = (-12..12).map { i ->
      val rf = i / 12.0
      rf to rf
    }
    val warn = if (!lamOk) "Re = ${re.toInt()} ≥ 2300: parabolic Hagen–Poiseuille velocity profile is invalid!" else null
    return FluidResult.Ok(
      HagenPoiseuilleEval(
        fluid = fluid,
        radiusM = radiusM,
        lengthM = lengthM,
        pressureDropKPa = pressureDropKPa,
        flowRateM3PerS = q,
        meanVelocityMPerS = vMean,
        maxVelocityMPerS = 2.0 * vMean,
        wallShearStressPa = tauW,
        reynoldsNumber = re,
        isLaminarValid = lamOk,
        velocityProfile = vProf,
        shearProfile = sProf,
        warningNote = warn,
        scopeNote = "Fully developed laminar profile u(r) = 2U(1−r²/R²) and linear shear τ(r) = τ_w·(r/R) via EF-8.",
      ),
    )
  }

  // ---- F42: Stokes' law ----
  fun evaluateStokesLaw(
    fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN,
    sphereRadiusMm: Double = 4.0,
    speedMPerS: Double = 0.08,
  ): FluidResult<StokesLawEval> {
    if (!sphereRadiusMm.isFinite() || sphereRadiusMm !in 0.05..30.0) return err("sphereRadiusMm must be in [0.05, 30] mm")
    if (!speedMPerS.isFinite() || speedMPerS !in 0.0..2.0) return err("speedMPerS must be in [0, 2] m/s")

    val rM = sphereRadiusMm / 1_000.0
    val rho = fluid.properties.densityKgM3
    val mu = fluid.properties.dynamicViscosityPaS
    val fd = when (val r = FluidMechanicsEngine.stokesDrag(mu, rM, speedMPerS)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val re = (FluidMechanicsEngine.reynoldsNumber(rho, speedMPerS, 2.0 * rM, mu) as FluidResult.Ok).value
    val snFd = if (speedMPerS > 0.0) {
      0.5 * rho * speedMPerS * speedMPerS * (PI * rM * rM) * schillerNaumannCd(re)
    } else 0.0
    val valid = re <= 0.5
    val maxV = max(speedMPerS * 1.6, 0.2)
    val curve = (0..20).map { i ->
      val v = maxV * i / 20.0
      v to (FluidMechanicsEngine.stokesDrag(mu, rM, v) as FluidResult.Ok).value
    }
    val warn = if (!valid) {
      "Re_d = ${String.format("%.2f", re)} > 0.5: outside Stokes creeping-flow regime! Inertial wake adds extra drag (Schiller–Naumann shown)."
    } else null
    return FluidResult.Ok(
      StokesLawEval(
        fluid = fluid,
        sphereRadiusM = rM,
        speedMPerS = speedMPerS,
        stokesDragN = fd,
        schillerNaumannDragN = snFd,
        sphereRe = re,
        isCreepingValid = valid,
        speedCurveToDrag = curve,
        warningNote = warn,
        scopeNote = "Reuses EF-8 stokesDrag F_d = 6πμRv. Strictly accurate for creeping sphere flow (Re_d ≪ 1).",
      ),
    )
  }

  // ---- F43: Terminal velocity in fluids ----
  fun evaluateTerminalVelocity(
    sphereMaterial: SphereMaterialPreset = SphereMaterialPreset.STEEL,
    fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN,
    sphereRadiusMm: Double = 3.0,
  ): FluidResult<TerminalVelocityEval> {
    if (!sphereRadiusMm.isFinite() || sphereRadiusMm !in 0.1..20.0) return err("sphereRadiusMm must be in [0.1, 20] mm")
    val rM = sphereRadiusMm / 1_000.0
    val rhoS = sphereMaterial.densityKgM3
    val rhoF = fluid.properties.densityKgM3
    val mu = fluid.properties.dynamicViscosityPaS
    val vol = (4.0 / 3.0) * PI * rM * rM * rM
    val w = rhoS * vol * FluidConstants.G0
    val fb = rhoF * vol * FluidConstants.G0
    // EF-8 stokesTerminalVelocity returns + when sinking (ρ_s > ρ_f); negate so + is upward, - is downward
    val vtDown = when (val r = FluidMechanicsEngine.stokesTerminalVelocity(rhoS, rhoF, rM, mu)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val vtSigned = -vtDown
    val rising = rhoS < rhoF
    val re = (FluidMechanicsEngine.reynoldsNumber(rhoF, abs(vtSigned), 2.0 * rM, mu) as FluidResult.Ok).value
    val stokesOk = re <= 0.5
    // Analytic Stokes relaxation: tau = m / (6πμR), v(t) = v_t * (1 - exp(-t/tau))
    val m = max(1e-9, rhoS * vol)
    val tau = m / (6.0 * PI * mu * rM)
    val tEnd = (5.0 * tau).coerceIn(0.05, 10.0)
    val hist = (0..24).map { i ->
      val t = tEnd * i / 24.0
      t to (vtSigned * (1.0 - exp(-t / tau)))
    }
    val warn = if (!stokesOk) {
      "Re_d = ${String.format("%.1f", re)} > 0.5: Stokes terminal speed overpredicts settling/rising speed; turbulent/wake drag lowers |v_t|."
    } else null
    return FluidResult.Ok(
      TerminalVelocityEval(
        sphereMaterial = sphereMaterial,
        fluid = fluid,
        sphereRadiusM = rM,
        isRising = rising,
        stokesTerminalSpeedMPerS = vtSigned,
        terminalRe = re,
        isStokesValid = stokesOk,
        buoyancyForceN = fb,
        weightForceN = w,
        netBuoyantWeightN = fb - w,
        velocityTimeHistory = hist,
        warningNote = warn,
        scopeNote = "Reuses EF-8 stokesTerminalVelocity balancing gravity, buoyancy & Stokes drag. Positive = rising, negative = settling.",
      ),
    )
  }

  // ---- F44: Reynolds number ----
  fun evaluateReynoldsNumber(
    geometry: ReynoldsGeometryPreset = ReynoldsGeometryPreset.INTERNAL_PIPE,
    fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    speedMPerS: Double = 1.2,
    charLengthM: Double = 0.05,
  ): FluidResult<ReynoldsNumberEval> {
    if (!speedMPerS.isFinite() || speedMPerS !in 0.0..50.0) return err("speedMPerS must be in [0, 50] m/s")
    if (!charLengthM.isFinite() || charLengthM !in 0.001..5.0) return err("charLengthM must be in [0.001, 5.0] m")
    val rho = fluid.properties.densityKgM3
    val mu = fluid.properties.dynamicViscosityPaS
    val re = when (val r = FluidMechanicsEngine.reynoldsNumber(rho, speedMPerS, charLengthM, mu)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val regime = when (geometry) {
      ReynoldsGeometryPreset.INTERNAL_PIPE -> FluidMechanicsEngine.classifyPipeRegime(re).name
      ReynoldsGeometryPreset.FLAT_PLATE -> when {
        re < geometry.critLow -> "LAMINAR"
        re < geometry.critHigh -> "TRANSITIONAL"
        else -> "TURBULENT"
      }
      ReynoldsGeometryPreset.SPHERE -> when {
        re < 0.5 -> "CREEPING (STOKES)"
        re < geometry.critHigh -> "SUBCRITICAL WAKE"
        else -> "SUPERCRITICAL"
      }
    }
    return FluidResult.Ok(
      ReynoldsNumberEval(
        geometry = geometry,
        fluid = fluid,
        speedMPerS = speedMPerS,
        charLengthM = charLengthM,
        reynoldsNumber = re,
        inertialScalePa = rho * speedMPerS * speedMPerS,
        viscousScalePa = mu * speedMPerS / charLengthM,
        regimeLabel = regime,
        scopeNote = "Re = ρvL/μ via EF-8. Critical thresholds depend on geometry & disturbances — no single Re_crit applies everywhere. ${geometry.regimeGuidance}",
      ),
    )
  }

  // ---- F45: Drag coefficient (reuses EF-8 liftAndDrag & reynoldsNumber) ----
  fun evaluateDragCoefficient(
    body: DragBodyPreset = DragBodyPreset.SPHERE,
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    speedMPerS: Double = 18.0,
    refAreaM2: Double = 0.08,
  ): FluidResult<DragCoefficientEval> {
    if (!speedMPerS.isFinite() || speedMPerS !in 0.0..120.0) return err("speedMPerS must be in [0, 120] m/s")
    if (!refAreaM2.isFinite() || refAreaM2 !in 0.001..2.0) return err("refAreaM2 must be in [0.001, 2.0] m²")
    val charLen = sqrt(4.0 * refAreaM2 / PI)
    val rho = fluid.properties.densityKgM3
    val mu = fluid.properties.dynamicViscosityPaS
    val re = (FluidMechanicsEngine.reynoldsNumber(rho, max(1e-6, speedMPerS), charLen, mu) as FluidResult.Ok).value
    val cd = if (body == DragBodyPreset.SPHERE) schillerNaumannCd(re) else body.highReCd
    val ld = (PotentialFlowAndCfdEngine.liftAndDrag(rho, speedMPerS, refAreaM2, 0.0, cd) as FluidResult.Ok).value
    val curve = (0..28).map { i ->
      val logRe = -0.5 + 6.5 * i / 28.0 // Re ~ 0.3 .. 1e6
      val rVal = 10.0.pow(logRe)
      val cVal = if (body == DragBodyPreset.SPHERE) schillerNaumannCd(rVal) else body.highReCd
      logRe to cVal.coerceAtMost(10.0)
    }
    return FluidResult.Ok(
      DragCoefficientEval(
        body = body,
        fluid = fluid,
        speedMPerS = speedMPerS,
        refAreaM2 = refAreaM2,
        charLengthM = charLen,
        reynoldsNumber = re,
        cdUsed = cd,
        dragForceN = ld.dragForceN,
        dynamicPressurePa = 0.5 * rho * speedMPerS * speedMPerS,
        logReToCdCurve = curve,
        scopeNote = "Reuses EF-8 liftAndDrag: F_D = ½ρv²A·C_D. Sphere uses Schiller–Naumann correlation with indicative drag crisis above Re ≈ 2×10⁵.",
      ),
    )
  }

  // ---- F46: Boundary layers (reuses EF-8 flatPlateBoundaryLayer) ----
  fun evaluateBoundaryLayer(
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    freeStreamU: Double = 6.0,
    plateLengthM: Double = 2.0,
    evalXM: Double = 1.0,
  ): FluidResult<BoundaryLayerEval> {
    if (!freeStreamU.isFinite() || freeStreamU !in 0.2..50.0) return err("freeStreamU must be in [0.2, 50] m/s")
    if (!plateLengthM.isFinite() || plateLengthM !in 0.2..10.0) return err("plateLengthM must be in [0.2, 10] m")
    val xSafe = evalXM.coerceIn(0.05, plateLengthM)
    val bl = when (val r = FluidMechanicsEngine.flatPlateBoundaryLayer(fluid.properties, freeStreamU, xSafe)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    // Pohlhausen-style laminar profile vs 1/7th turbulent profile (y/δ in 0..1)
    val lamProf = (0..16).map { i ->
      val eta = i / 16.0
      eta to (1.5 * eta - 0.5 * eta * eta * eta)
    }
    val turbProf = (0..16).map { i ->
      val eta = i / 16.0
      eta to eta.pow(1.0 / 7.0)
    }
    val env = (1..20).map { i ->
      val x = plateLengthM * i / 20.0
      val r = (FluidMechanicsEngine.flatPlateBoundaryLayer(fluid.properties, freeStreamU, x) as FluidResult.Ok).value
      x to (r.boundaryLayerThicknessM * 1_000.0)
    }
    return FluidResult.Ok(
      BoundaryLayerEval(
        fluid = fluid,
        freeStreamU = freeStreamU,
        plateLengthM = plateLengthM,
        evalXM = xSafe,
        result = bl,
        laminarProfileYToU = lamProf,
        turbulentProfileYToU = turbProf,
        deltaEnvelopeXToMm = env,
        scopeNote = "Reuses EF-8 flatPlateBoundaryLayer (Blasius Re_x < 5×10⁵, 1/7th-power turbulent above). Zero-pressure-gradient flat plate; profiles are educational.",
      ),
    )
  }

  // ---- F47: Flow separation (illustrative adverse-pressure-gradient model) ----
  fun evaluateFlowSeparation(
    adverseGradientStrength: Double = 0.65,
  ): FluidResult<FlowSeparationEval> {
    if (!adverseGradientStrength.isFinite() || adverseGradientStrength !in 0.0..1.0) {
      return err("adverseGradientStrength must be in [0, 1]")
    }
    val isSep = adverseGradientStrength >= 0.42
    val xSep = if (isSep) (0.95 - (adverseGradientStrength - 0.42) * 1.15).coerceIn(0.28, 0.92) else null
    val stations = listOf(0.15, 0.40, 0.65, 0.88)
    // Illustrative Falkner-Skan-like polynomial shape u(η) = (2 - α)η - (1 - α)η³ where α > 2 gives reverse flow
    val profs = stations.map { xs ->
      val alpha = adverseGradientStrength * 3.6 * (xs / 0.88)
      val pts = (0..14).map { i ->
        val eta = i / 14.0
        val uNorm = (1.5 * eta - 0.5 * eta * eta * eta) - alpha * eta * (1.0 - eta) * (1.0 - eta)
        eta to uNorm.coerceIn(-0.35, 1.05)
      }
      xs to pts
    }
    return FluidResult.Ok(
      FlowSeparationEval(
        adverseGradientStrength = adverseGradientStrength,
        separationFracX = xSep,
        isSeparated = isSep,
        profiles = profs,
        scopeNote = "Illustrative adverse-pressure-gradient (dp/dx > 0) educational model showing inflection and (∂u/∂y)_w = 0 separation onset. Not a validated CFD wake simulation.",
      ),
    )
  }

  // ---- F48: Skin friction (reuses EF-8 flatPlateBoundaryLayer) ----
  fun evaluateSkinFriction(
    fluid: FluidSubstancePreset = FluidSubstancePreset.AIR,
    freeStreamU: Double = 10.0,
    plateLengthM: Double = 2.0,
    evalXM: Double = 1.0,
  ): FluidResult<SkinFrictionEval> {
    if (!freeStreamU.isFinite() || freeStreamU !in 0.2..60.0) return err("freeStreamU must be in [0.2, 60] m/s")
    if (!plateLengthM.isFinite() || plateLengthM !in 0.2..10.0) return err("plateLengthM must be in [0.2, 10] m")
    val xSafe = evalXM.coerceIn(0.05, plateLengthM)
    val bl = when (val r = FluidMechanicsEngine.flatPlateBoundaryLayer(fluid.properties, freeStreamU, xSafe)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val blEnd = (FluidMechanicsEngine.flatPlateBoundaryLayer(fluid.properties, freeStreamU, plateLengthM) as FluidResult.Ok).value
    val q = 0.5 * fluid.properties.densityKgM3 * freeStreamU * freeStreamU
    val tauW = q * bl.localSkinFrictionCf
    val fDragBothSides = 2.0 * q * plateLengthM * blEnd.averageSkinFrictionCfBar // per unit width (b = 1 m)
    val curve = (1..20).map { i ->
      val x = plateLengthM * i / 20.0
      val r = (FluidMechanicsEngine.flatPlateBoundaryLayer(fluid.properties, freeStreamU, x) as FluidResult.Ok).value
      x to (r.localSkinFrictionCf * 1_000.0) // ×10⁻³ for clear plotting
    }
    return FluidResult.Ok(
      SkinFrictionEval(
        fluid = fluid,
        freeStreamU = freeStreamU,
        plateLengthM = plateLengthM,
        evalXM = xSafe,
        result = bl,
        localWallShearPa = tauW,
        totalFrictionDragBothSidesN = fDragBothSides,
        cfCurveXToCf = curve,
        scopeNote = "Reuses EF-8 flatPlateBoundaryLayer for local C_f(x), average C̄_f, wall shear τ_w = ½ρU²C_f, and drag per unit span (both sides).",
      ),
    )
  }
}
