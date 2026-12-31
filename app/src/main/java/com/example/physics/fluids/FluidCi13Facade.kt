package com.example.physics.fluids

import com.example.physics.Vec2
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.IterativeSolverConfig
import com.example.physics.math.ScalarRootConfig
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

// ---- DTOs & Presets for CI-13 Fluid Mechanics (F69–F79) ----

// F69: Hypersonic flow
data class HypersonicFlowEval(
  val mach: Double,
  val gamma: Double,
  val freestreamTempK: Double,
  val freestreamPressurePa: Double,
  val stagnationTempK: Double,
  val stagnationPressureRatio: Double,
  val recoveryTempK: Double,
  val recoveryFactor: Double,
  val isTurbulentBL: Boolean,
  val shockM2: Double,
  val shockP2OverP1: Double,
  val shockT2OverT1: Double,
  val shockRho2OverRho1: Double,
  val shockP02OverP01: Double,
  val machAngleDeg: Double,
  val illustrativeHeatFluxWm2: Double,
  val regimeLabel: String,
  val curveMachToT0Ratio: List<Pair<Double, Double>>,
  val scopeNote: String,
)

// F70: Cavitation
data class CavitationEval(
  val fluidLabel: String,
  val upstreamPressurePa: Double,
  val vaporPressurePa: Double,
  val localMinPressurePa: Double,
  val freestreamSpeedMPerS: Double,
  val throatSpeedMPerS: Double,
  val cavitationNumber: Double,
  val inceptionSigma: Double,
  val isCavitating: Boolean,
  val stationCurveToPressureKPa: List<Pair<Double, Double>>,
  val vaporPressureKPa: Double,
  val scopeNote: String,
)

// F71: Fluid instabilities
enum class InstabilityRegime(val label: String) {
  STABLE("STABLE (DECAYING)"),
  MARGINAL("MARGINAL (NEUTRAL)"),
  UNSTABLE("UNSTABLE (GROWING)"),
}

data class FluidInstabilityEval(
  val growthRatePerS: Double,
  val wavenumberPerM: Double,
  val wavelengthM: Double,
  val initialAmplitudeM: Double,
  val evalTimeS: Double,
  val currentAmplitudeM: Double,
  val regime: InstabilityRegime,
  val timeCurveToAmplitude: List<Pair<Double, Double>>,
  val interfaceXToEta: List<Pair<Double, Double>>,
  val scopeNote: String,
)

// F72: Rayleigh-Taylor instability
data class RayleighTaylorEval(
  val rhoUpperKgM3: Double,
  val rhoLowerKgM3: Double,
  val atwoodNumber: Double,
  val gravityMPerS2: Double,
  val surfaceTensionNPerM: Double,
  val wavenumberPerM: Double,
  val wavelengthM: Double,
  val criticalWavenumberPerM: Double?,
  val growthRatePerS: Double,
  val regime: InstabilityRegime,
  val timeS: Double,
  val amplitudeRatio: Double,
  val kCurveToSigma: List<Pair<Double, Double>>,
  val interfaceXToEta: List<Pair<Double, Double>>,
  val scopeNote: String,
)

// F73: Kelvin-Helmholtz instability
data class KelvinHelmholtzEval(
  val rhoUpperKgM3: Double,
  val rhoLowerKgM3: Double,
  val shearVelocityMPerS: Double,
  val criticalShearVelocityMPerS: Double,
  val gravityMPerS2: Double,
  val surfaceTensionNPerM: Double,
  val wavenumberPerM: Double,
  val growthRatePerS: Double,
  val regime: InstabilityRegime,
  val shearCurveToGrowth: List<Pair<Double, Double>>,
  val interfaceXToEta: List<Pair<Double, Double>>,
  val scopeNote: String,
)

// F74: Computational fluid dynamics (CFD)
data class CfdCavityEval(
  val gridSize: Int,
  val lidVelocityMPerS: Double,
  val reynoldsNumber: Double,
  val converged: Boolean,
  val timeStepsTaken: Int,
  val maxAbsDivergence: Double,
  val finalCourantNumber: Double,
  val finalDiffusionNumber: Double,
  val lastPoissonRelativeResidual: Double,
  val minStreamFunction: Double,
  val primaryVortexCenter: Vec2,
  val residualHistory: List<Double>,
  val psiGrid: DoubleArray,
  val speedGrid: DoubleArray,
  val pressureGrid: DoubleArray?,
  val uGrid: DoubleArray,
  val vGrid: DoubleArray,
  val scopeNote: String,
)

// F75: Multiphase flow
enum class MultiphaseKind(
  val label: String,
  val dispersedLabel: String,
  val continuousLabel: String,
  val defaultRhoDispersed: Double,
  val defaultRhoContinuous: Double,
  val defaultSigma: Double,
) {
  GAS_LIQUID("Gas–Liquid", "Air Bubbles", "Water", 1.2, 998.2, 0.0728),
  LIQUID_LIQUID("Liquid–Liquid", "Oil Droplets", "Water", 880.0, 998.2, 0.032),
  SOLID_FLUID("Solid–Fluid", "Sand Particles", "Water", 2_650.0, 998.2, 0.0),
}

data class MultiphaseFlowEval(
  val kind: MultiphaseKind,
  val dispersedVolumeFraction: Double,
  val mixtureDensityKgM3: Double,
  val superficialDispersedMPerS: Double,
  val superficialContinuousMPerS: Double,
  val mixtureVelocityMPerS: Double,
  val slipVelocityMPerS: Double,
  val bondNumber: Double?,
  val flowRegimeLabel: String,
  val particleDiameterMm: Double,
  val scopeNote: String,
)

// F76: Fluid-structure interaction
data class FsiEval(
  val flowSpeedMPerS: Double,
  val stiffnessNPerM: Double,
  val dampingNsPerM: Double,
  val massKg: Double,
  val naturalFreqHz: Double,
  val dtS: Double,
  val stabilityMetric: Double,
  val isStableStep: Boolean,
  val oneWaySteadyDispM: Double,
  val twoWayPeakDispM: Double,
  val oneWayTimeToX: List<Pair<Double, Double>>,
  val twoWayTimeToX: List<Pair<Double, Double>>,
  val scopeNote: String,
)

// F77: Shallow-water equations (1D conservative dam-break)
data class ShallowWaterEval(
  val cellCount: Int,
  val leftDepthM: Double,
  val rightDepthM: Double,
  val evalTimeS: Double,
  val timeStepsTaken: Int,
  val maxCourantNumber: Double,
  val maxFroudeNumber: Double,
  val initialMassPerM: Double,
  val finalMassPerM: Double,
  val massErrorRel: Double,
  val profileXToDepth: List<Pair<Double, Double>>,
  val profileXToVelocity: List<Pair<Double, Double>>,
  val profileXToDischarge: List<Pair<Double, Double>>,
  val scopeNote: String,
)

// F78: Open-channel flow
enum class ChannelShapePreset(val label: String) {
  RECTANGULAR("Rectangular"),
  TRAPEZOIDAL("Trapezoidal (1:1)"),
}

data class OpenChannelEval(
  val shape: ChannelShapePreset,
  val bottomWidthM: Double,
  val bedSlope: Double,
  val manningN: Double,
  val dischargeM3PerS: Double,
  val normalDepthM: Double,
  val flowAreaM2: Double,
  val wettedPerimeterM: Double,
  val hydraulicRadiusM: Double,
  val hydraulicDepthM: Double,
  val velocityMPerS: Double,
  val froudeNumber: Double,
  val flowRegimeLabel: String,
  val companionNormalDepthM: Double,
  val companionShapeLabel: String,
  val depthCurveToQ: List<Pair<Double, Double>>,
  val scopeNote: String,
)

// F79: Hydraulic jumps
data class HydraulicJumpEval(
  val depth1M: Double,
  val velocity1MPerS: Double,
  val fr1: Double,
  val fr2: Double,
  val depth2M: Double,
  val velocity2MPerS: Double,
  val specificEnergy1M: Double,
  val specificEnergy2M: Double,
  val headLossM: Double,
  val powerDissipatedWPerM: Double,
  val jumpClassification: String,
  val profileXToDepth: List<Pair<Double, Double>>,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade covering CI-13 Fluid Mechanics **`F69–F79`**.
 *
 * Reuses EF-8 [FluidMechanicsEngine] (`normalShock`, `isentropicFlow`, `cavitationNumber`,
 * `froudeNumber`, `manningFlowRate`, `hydraulicJumpRectangular`) and [PotentialFlowAndCfdEngine]
 * (`solveLidDrivenCavity2D` on EF-5 `Grid2D`/`Poisson2DSolver`). Zero Android/Compose imports.
 */
object FluidCi13Facade {

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  // ---- F69: Hypersonic flow (ideal-gas educational model reusing EF-8) ----
  fun evaluateHypersonicFlow(
    mach: Double = 7.0,
    freestreamTempK: Double = 220.0,
    freestreamPressurePa: Double = 1_200.0,
    noseRadiusM: Double = 0.25,
    isTurbulentBL: Boolean = false,
    gamma: Double = FluidConstants.AIR_GAMMA,
  ): FluidResult<HypersonicFlowEval> {
    if (!mach.isFinite() || mach !in 1.0..20.0) return err("mach must be in [1.0, 20.0]")
    if (!freestreamTempK.isFinite() || freestreamTempK !in 50.0..1_000.0) return err("freestreamTempK must be in [50, 1000] K")
    if (!freestreamPressurePa.isFinite() || freestreamPressurePa !in 1.0..200_000.0) return err("freestreamPressurePa must be in [1, 2e5] Pa")
    if (!noseRadiusM.isFinite() || noseRadiusM !in 0.02..5.0) return err("noseRadiusM must be in [0.02, 5.0] m")
    if (!gamma.isFinite() || gamma <= 1.0 || gamma > 1.7) return err("gamma must be in (1.0, 1.7]")

    val iso = when (val r = FluidMechanicsEngine.isentropicFlow(mach, gamma, freestreamTempK)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val shock = when (val r = FluidMechanicsEngine.normalShock(mach, gamma)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val t0K = freestreamTempK / iso.tOverT0
    val p0Ratio = 1.0 / iso.pOverP0
    val prAir = 0.71
    val recFactor = if (isTurbulentBL) prAir.pow(1.0 / 3.0) else sqrt(prAir)
    val tAw = freestreamTempK * (1.0 + recFactor * 0.5 * (gamma - 1.0) * mach * mach)
    val rhoInf = freestreamPressurePa / (FluidConstants.AIR_R_SPECIFIC_J_KG_K * freestreamTempK)
    val aInf = sqrt(gamma * FluidConstants.AIR_R_SPECIFIC_J_KG_K * freestreamTempK)
    val vInf = mach * aInf
    // Illustrative Sutton–Graves convective stagnation-point heat flux correlation for Earth air (k_SG ≈ 1.7415e-4)
    val qSg = 1.7415e-4 * sqrt(rhoInf / noseRadiusM) * vInf.pow(3.0)
    val muDeg = Math.toDegrees(asin(1.0 / mach))
    val regime = when {
      mach < 5.0 -> "SUPERSONIC (M < 5)"
      mach < 10.0 -> "LOW HYPERSONIC (5 ≤ M < 10)"
      else -> "HIGH HYPERSONIC (M ≥ 10 — real-gas limits!)"
    }
    val curve = (0..24).map { i ->
      val m = 1.0 + 19.0 * i / 24.0
      m to (1.0 + 0.5 * (gamma - 1.0) * m * m)
    }
    return FluidResult.Ok(
      HypersonicFlowEval(
        mach = mach,
        gamma = gamma,
        freestreamTempK = freestreamTempK,
        freestreamPressurePa = freestreamPressurePa,
        stagnationTempK = t0K,
        stagnationPressureRatio = p0Ratio,
        recoveryTempK = tAw,
        recoveryFactor = recFactor,
        isTurbulentBL = isTurbulentBL,
        shockM2 = shock.m2,
        shockP2OverP1 = shock.p2OverP1,
        shockT2OverT1 = shock.t2OverT1,
        shockRho2OverRho1 = shock.rho2OverRho1,
        shockP02OverP01 = shock.p02OverP01,
        machAngleDeg = muDeg,
        illustrativeHeatFluxWm2 = qSg,
        regimeLabel = regime,
        curveMachToT0Ratio = curve,
        scopeNote = "Reuses EF-8 normalShock & isentropicFlow under calorically perfect ideal-gas assumptions (constant γ). Sutton–Graves heat flux is illustrative only; real-gas dissociation, ionization, vibration & radiation are omitted.",
      ),
    )
  }

  // ---- F70: Cavitation (reuses EF-8 cavitationNumber) ----
  fun evaluateCavitation(
    upstreamPressureKPa: Double = 120.0,
    freestreamSpeedMPerS: Double = 6.0,
    areaRatio: Double = 0.42, // A_throat / A_upstream
    vaporPressureKPa: Double = 2.34,
    densityKgM3: Double = FluidConstants.WATER_DENSITY_20C_KG_M3,
  ): FluidResult<CavitationEval> {
    if (!upstreamPressureKPa.isFinite() || upstreamPressureKPa !in 5.0..1_000.0) return err("upstreamPressureKPa must be in [5, 1000] kPa")
    if (!freestreamSpeedMPerS.isFinite() || freestreamSpeedMPerS !in 0.5..40.0) return err("freestreamSpeedMPerS must be in [0.5, 40] m/s")
    if (!areaRatio.isFinite() || areaRatio !in 0.2..0.95) return err("areaRatio must be in [0.2, 0.95]")
    if (!vaporPressureKPa.isFinite() || vaporPressureKPa !in 0.1..100.0) return err("vaporPressureKPa must be in [0.1, 100] kPa")
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0) return err("densityKgM3 must be > 0")

    val p1 = upstreamPressureKPa * 1_000.0
    val pv = vaporPressureKPa * 1_000.0
    val vThroat = freestreamSpeedMPerS / areaRatio
    val pThroat = p1 + 0.5 * densityKgM3 * (freestreamSpeedMPerS * freestreamSpeedMPerS - vThroat * vThroat)
    val sigma = when (val r = FluidMechanicsEngine.cavitationNumber(p1, pv, densityKgM3, freestreamSpeedMPerS)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    // Ideal Venturi inception index: σ_i = (v_throat / v_1)² - 1
    val sigmaInception = (1.0 / (areaRatio * areaRatio)) - 1.0
    val isCav = pThroat <= pv
    val profile = (0..32).map { i ->
      val s = i / 32.0
      val bump = exp(-((s - 0.42) / 0.16) * ((s - 0.42) / 0.16))
      val aLocal = 1.0 - (1.0 - areaRatio) * bump
      val vLocal = freestreamSpeedMPerS / aLocal
      val lossPa = if (s > 0.42) 0.12 * 0.5 * densityKgM3 * (vThroat * vThroat - freestreamSpeedMPerS * freestreamSpeedMPerS) * ((s - 0.42) / 0.58) else 0.0
      val pLocal = (p1 + 0.5 * densityKgM3 * (freestreamSpeedMPerS * freestreamSpeedMPerS - vLocal * vLocal) - lossPa) / 1_000.0
      s to pLocal
    }
    return FluidResult.Ok(
      CavitationEval(
        fluidLabel = "Water (20 °C)",
        upstreamPressurePa = p1,
        vaporPressurePa = pv,
        localMinPressurePa = pThroat,
        freestreamSpeedMPerS = freestreamSpeedMPerS,
        throatSpeedMPerS = vThroat,
        cavitationNumber = sigma,
        inceptionSigma = sigmaInception,
        isCavitating = isCav,
        stationCurveToPressureKPa = profile,
        vaporPressureKPa = vaporPressureKPa,
        scopeNote = "Simplified Bernoulli + EF-8 cavitationNumber inception criterion (P_min ≤ P_v). Vapor cavities form at low throat pressure and collapse violently during downstream recovery; not a resolved multiphase cavitating-flow solver.",
      ),
    )
  }

  // ---- F71: Fluid instabilities (general linear perturbation growth/decay) ----
  fun evaluateFluidInstability(
    growthRatePerS: Double = 0.8,
    wavenumberPerM: Double = 4.0,
    initialAmplitudeM: Double = 0.02,
    evalTimeS: Double = 1.5,
  ): FluidResult<FluidInstabilityEval> {
    if (!growthRatePerS.isFinite() || growthRatePerS !in -3.0..3.0) return err("growthRatePerS must be in [-3, 3] s⁻¹")
    if (!wavenumberPerM.isFinite() || wavenumberPerM !in 0.5..20.0) return err("wavenumberPerM must be in [0.5, 20] m⁻¹")
    if (!initialAmplitudeM.isFinite() || initialAmplitudeM !in 0.002..0.1) return err("initialAmplitudeM must be in [0.002, 0.1] m")
    if (!evalTimeS.isFinite() || evalTimeS !in 0.0..4.0) return err("evalTimeS must be in [0, 4] s")

    val regime = when {
      growthRatePerS > 0.05 -> InstabilityRegime.UNSTABLE
      growthRatePerS < -0.05 -> InstabilityRegime.STABLE
      else -> InstabilityRegime.MARGINAL
    }
    val rawAmp = initialAmplitudeM * exp(growthRatePerS * evalTimeS)
    val cappedAmp = rawAmp.coerceAtMost(0.45)
    val lambda = 2.0 * PI / wavenumberPerM
    val tCurve = (0..28).map { i ->
      val t = 4.0 * i / 28.0
      t to (initialAmplitudeM * exp(growthRatePerS * t)).coerceAtMost(0.5)
    }
    val wave = (0..48).map { i ->
      val x = i / 48.0 * (2.0 * PI)
      x to (cappedAmp * cos(wavenumberPerM * 0.5 * x))
    }
    return FluidResult.Ok(
      FluidInstabilityEval(
        growthRatePerS = growthRatePerS,
        wavenumberPerM = wavenumberPerM,
        wavelengthM = lambda,
        initialAmplitudeM = initialAmplitudeM,
        evalTimeS = evalTimeS,
        currentAmplitudeM = rawAmp,
        regime = regime,
        timeCurveToAmplitude = tCurve,
        interfaceXToEta = wave,
        scopeNote = "Illustrative linear normal-mode model η(x,t) = η₀ exp(σt) cos(kx) distinguishing stable (σ<0), marginal (σ≈0), and unstable (σ>0) growth. Visual amplitude capped; not a universal nonlinear instability solver.",
      ),
    )
  }

  // ---- F72: Rayleigh-Taylor instability ----
  fun evaluateRayleighTaylor(
    rhoUpperKgM3: Double = 1_000.0,
    rhoLowerKgM3: Double = 600.0,
    wavenumberPerM: Double = 25.0,
    surfaceTensionNPerM: Double = 0.05,
    gravityMPerS2: Double = FluidConstants.G0,
    timeS: Double = 0.18,
  ): FluidResult<RayleighTaylorEval> {
    if (!rhoUpperKgM3.isFinite() || rhoUpperKgM3 !in 10.0..15_000.0) return err("rhoUpperKgM3 must be in [10, 15000] kg/m³")
    if (!rhoLowerKgM3.isFinite() || rhoLowerKgM3 !in 10.0..15_000.0) return err("rhoLowerKgM3 must be in [10, 15000] kg/m³")
    if (!wavenumberPerM.isFinite() || wavenumberPerM !in 1.0..150.0) return err("wavenumberPerM must be in [1, 150] m⁻¹")
    if (!surfaceTensionNPerM.isFinite() || surfaceTensionNPerM !in 0.0..1.0) return err("surfaceTensionNPerM must be in [0, 1] N/m")
    if (!timeS.isFinite() || timeS !in 0.0..0.6) return err("timeS must be in [0, 0.6] s")

    val rhoSum = rhoUpperKgM3 + rhoLowerKgM3
    val deltaRho = rhoUpperKgM3 - rhoLowerKgM3
    val atwood = deltaRho / rhoSum
    val sigmaSq = gravityMPerS2 * wavenumberPerM * atwood - (surfaceTensionNPerM * wavenumberPerM * wavenumberPerM * wavenumberPerM) / rhoSum
    val kc = if (deltaRho > 0.0 && surfaceTensionNPerM > 0.0) sqrt((deltaRho * gravityMPerS2) / surfaceTensionNPerM) else null
    val growth = if (sigmaSq > 0.0) sqrt(sigmaSq) else 0.0
    val regime = when {
      sigmaSq > 1e-3 -> InstabilityRegime.UNSTABLE
      deltaRho <= 0.0 || (kc != null && wavenumberPerM > kc) -> InstabilityRegime.STABLE
      else -> InstabilityRegime.MARGINAL
    }
    val kMax = max(120.0, (kc ?: 80.0) * 1.4).coerceAtMost(400.0)
    val curve = (0..32).map { i ->
      val k = 1.0 + (kMax - 1.0) * i / 32.0
      val s2 = gravityMPerS2 * k * atwood - (surfaceTensionNPerM * k * k * k) / rhoSum
      k to (if (s2 > 0.0) sqrt(s2) else 0.0)
    }
    val ampRatio = if (growth > 0.0) exp(min(4.0, growth * timeS)) else 1.0
    val visAmp = (0.04 * ampRatio).coerceAtMost(0.42)
    val wave = (0..48).map { i ->
      val x = i / 48.0 * 2.0 * PI
      x to (visAmp * cos(3.0 * x))
    }
    return FluidResult.Ok(
      RayleighTaylorEval(
        rhoUpperKgM3 = rhoUpperKgM3,
        rhoLowerKgM3 = rhoLowerKgM3,
        atwoodNumber = atwood,
        gravityMPerS2 = gravityMPerS2,
        surfaceTensionNPerM = surfaceTensionNPerM,
        wavenumberPerM = wavenumberPerM,
        wavelengthM = 2.0 * PI / wavenumberPerM,
        criticalWavenumberPerM = kc,
        growthRatePerS = growth,
        regime = regime,
        timeS = timeS,
        amplitudeRatio = ampRatio,
        kCurveToSigma = curve,
        interfaceXToEta = wave,
        scopeNote = "Linear inviscid Rayleigh–Taylor dispersion σ² = g·k·A − γ·k³/(ρ₁+ρ₂) with Atwood number A = (ρ₂−ρ₁)/(ρ₂+ρ₁). Valid only for small amplitudes (k·η ≪ 1); excludes nonlinear spikes/bubbles.",
      ),
    )
  }

  // ---- F73: Kelvin-Helmholtz instability ----
  fun evaluateKelvinHelmholtz(
    rhoUpperKgM3: Double = 1.2,
    rhoLowerKgM3: Double = 998.2,
    shearVelocityMPerS: Double = 8.0,
    wavenumberPerM: Double = 15.0,
    surfaceTensionNPerM: Double = 0.0728,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<KelvinHelmholtzEval> {
    if (!rhoUpperKgM3.isFinite() || rhoUpperKgM3 !in 0.5..15_000.0) return err("rhoUpperKgM3 must be in [0.5, 15000] kg/m³")
    if (!rhoLowerKgM3.isFinite() || rhoLowerKgM3 !in 0.5..15_000.0) return err("rhoLowerKgM3 must be in [0.5, 15000] kg/m³")
    if (!shearVelocityMPerS.isFinite() || shearVelocityMPerS !in 0.0..30.0) return err("shearVelocityMPerS must be in [0, 30] m/s")
    if (!wavenumberPerM.isFinite() || wavenumberPerM !in 0.5..100.0) return err("wavenumberPerM must be in [0.5, 100] m⁻¹")
    if (!surfaceTensionNPerM.isFinite() || surfaceTensionNPerM !in 0.0..1.0) return err("surfaceTensionNPerM must be in [0, 1] N/m")

    val rhoSum = rhoUpperKgM3 + rhoLowerKgM3
    val rhoProd = rhoUpperKgM3 * rhoLowerKgM3
    val shearTerm = (rhoProd * wavenumberPerM * wavenumberPerM * shearVelocityMPerS * shearVelocityMPerS) / (rhoSum * rhoSum)
    val stabTerm = (gravityMPerS2 * (rhoLowerKgM3 - rhoUpperKgM3) * wavenumberPerM + surfaceTensionNPerM * wavenumberPerM * wavenumberPerM * wavenumberPerM) / rhoSum
    val growthSq = shearTerm - stabTerm
    val growth = if (growthSq > 0.0) sqrt(growthSq) else 0.0
    val duCrit = if (stabTerm > 0.0) sqrt(stabTerm * rhoSum * rhoSum / (rhoProd * wavenumberPerM * wavenumberPerM)) else 0.0
    val regime = when {
      growthSq > 1e-3 -> InstabilityRegime.UNSTABLE
      stabTerm > 0.0 && shearVelocityMPerS < duCrit -> InstabilityRegime.STABLE
      else -> InstabilityRegime.MARGINAL
    }
    val maxU = max(20.0, duCrit * 1.6).coerceAtMost(60.0)
    val curve = (0..28).map { i ->
      val du = maxU * i / 28.0
      val st = (rhoProd * wavenumberPerM * wavenumberPerM * du * du) / (rhoSum * rhoSum) - stabTerm
      du to (if (st > 0.0) sqrt(st) else 0.0)
    }
    val amp = if (growth > 0.0) (0.08 + 0.025 * min(growth, 12.0)) else 0.05
    val wave = (0..48).map { i ->
      val x = i / 48.0 * 2.0 * PI
      val phaseSkew = if (growth > 0.0) 0.35 * sin(2.0 * x) else 0.0
      x to (amp * sin(3.0 * x + phaseSkew))
    }
    return FluidResult.Ok(
      KelvinHelmholtzEval(
        rhoUpperKgM3 = rhoUpperKgM3,
        rhoLowerKgM3 = rhoLowerKgM3,
        shearVelocityMPerS = shearVelocityMPerS,
        criticalShearVelocityMPerS = duCrit,
        gravityMPerS2 = gravityMPerS2,
        surfaceTensionNPerM = surfaceTensionNPerM,
        wavenumberPerM = wavenumberPerM,
        growthRatePerS = growth,
        regime = regime,
        shearCurveToGrowth = curve,
        interfaceXToEta = wave,
        scopeNote = "Linear inviscid two-layer Kelvin–Helmholtz theory with gravity and surface-tension stabilization. Clearly separates threshold ΔU_crit from nonlinear vortex roll-up (which is not simulated).",
      ),
    )
  }

  // ---- F74: Computational fluid dynamics (CFD) — reuses EF-8/EF-5 lid-driven cavity ----
  fun evaluateCfdCavity(
    gridSize: Int = 13,
    lidVelocityMPerS: Double = 1.0,
    reynoldsTarget: Double = 40.0,
    maxTimeSteps: Int = 220,
  ): FluidResult<CfdCavityEval> {
    val n = gridSize.coerceIn(9, 21)
    if (!lidVelocityMPerS.isFinite() || lidVelocityMPerS !in 0.2..5.0) return err("lidVelocityMPerS must be in [0.2, 5.0] m/s")
    if (!reynoldsTarget.isFinite() || reynoldsTarget !in 5.0..150.0) return err("reynoldsTarget must be in [5, 150]")
    val steps = maxTimeSteps.coerceIn(20, 600)
    val dx = 1.0 / (n - 1)
    val mu = (1.0 * abs(lidVelocityMPerS) * 1.0) / reynoldsTarget
    val cfg = LidDrivenCavityConfig(
      grid = Grid2D(nx = n, ny = n, dx = dx, dy = dx),
      lidVelocityMPerS = lidVelocityMPerS,
      densityKgM3 = 1.0,
      dynamicViscosityPaS = mu,
      maxTimeSteps = steps,
      steadyTolDeltaOmega = 5e-3,
      stabilitySafetyFactor = 0.35,
      poissonSolverConfig = IterativeSolverConfig(absTol = 1e-6, relTol = 1e-5, maxIterations = 800),
      computePressureField = true,
      recordHistoryStride = 10,
    )
    val sol = when (val r = PotentialFlowAndCfdEngine.solveLidDrivenCavity2D(cfg)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val u = sol.copyU()
    val v = sol.copyV()
    val speed = DoubleArray(u.size) { i -> sqrt(u[i] * u[i] + v[i] * v[i]) }
    return FluidResult.Ok(
      CfdCavityEval(
        gridSize = n,
        lidVelocityMPerS = lidVelocityMPerS,
        reynoldsNumber = sol.reynoldsNumber,
        converged = sol.converged,
        timeStepsTaken = sol.timeStepsTaken,
        maxAbsDivergence = sol.maxAbsDivergence,
        finalCourantNumber = sol.finalCourantNumber,
        finalDiffusionNumber = sol.finalDiffusionNumber,
        lastPoissonRelativeResidual = sol.lastPoissonRelativeResidual,
        minStreamFunction = sol.minStreamFunction,
        primaryVortexCenter = sol.primaryVortexCenter,
        residualHistory = sol.copyDeltaOmegaHistory().toList(),
        psiGrid = sol.copyPsi(),
        speedGrid = speed,
        pressureGrid = sol.copyPressure(),
        uGrid = u,
        vGrid = v,
        scopeNote = "Bounded 2D ω–ψ lid-driven cavity benchmark reusing EF-8 PotentialFlowAndCfdEngine + EF-5 Poisson2DSolver (grid ${n}×${n}, max ${steps} steps). Educational CFD workflow; not a production-grade general solver.",
      ),
    )
  }

  // ---- F75: Multiphase flow ----
  fun evaluateMultiphaseFlow(
    kind: MultiphaseKind = MultiphaseKind.GAS_LIQUID,
    dispersedVolumeFraction: Double = 0.25,
    superficialDispersedMPerS: Double = 0.6,
    superficialContinuousMPerS: Double = 1.4,
    particleDiameterMm: Double = 3.0,
  ): FluidResult<MultiphaseFlowEval> {
    if (!dispersedVolumeFraction.isFinite() || dispersedVolumeFraction !in 0.01..0.95) return err("dispersedVolumeFraction must be in [0.01, 0.95]")
    if (!superficialDispersedMPerS.isFinite() || superficialDispersedMPerS !in 0.0..10.0) return err("superficialDispersedMPerS must be in [0, 10] m/s")
    if (!superficialContinuousMPerS.isFinite() || superficialContinuousMPerS !in 0.0..10.0) return err("superficialContinuousMPerS must be in [0, 10] m/s")
    if (!particleDiameterMm.isFinite() || particleDiameterMm !in 0.2..20.0) return err("particleDiameterMm must be in [0.2, 20] mm")

    val alpha = dispersedVolumeFraction
    val rhoD = kind.defaultRhoDispersed
    val rhoC = kind.defaultRhoContinuous
    val rhoMix = alpha * rhoD + (1.0 - alpha) * rhoC
    val jMix = superficialDispersedMPerS + superficialContinuousMPerS
    val dM = particleDiameterMm / 1_000.0
    val bo = if (kind.defaultSigma > 0.0) abs(rhoC - rhoD) * FluidConstants.G0 * dM * dM / kind.defaultSigma else null
    // Simple drift/slip estimate separating buoyancy-driven rise/settling
    val slip = when (kind) {
      MultiphaseKind.GAS_LIQUID -> 1.53 * (FluidConstants.G0 * kind.defaultSigma * abs(rhoC - rhoD) / (rhoC * rhoC)).pow(0.25)
      MultiphaseKind.LIQUID_LIQUID -> sqrt(max(0.0, 4.0 * abs(rhoC - rhoD) * FluidConstants.G0 * dM / (3.0 * 0.44 * rhoC)))
      MultiphaseKind.SOLID_FLUID -> -sqrt(max(0.0, 4.0 * abs(rhoD - rhoC) * FluidConstants.G0 * dM / (3.0 * 0.44 * rhoC)))
    }
    val regime = when (kind) {
      MultiphaseKind.GAS_LIQUID -> when {
        alpha < 0.25 -> "BUBBLY FLOW"
        alpha < 0.60 -> "SLUG / CHURN FLOW"
        else -> "ANNULAR / MIST"
      }
      MultiphaseKind.LIQUID_LIQUID -> when {
        alpha < 0.30 -> "DISPERSED DROPLETS"
        alpha < 0.65 -> "STRATIFIED / INTERMIXED"
        else -> "PHASE-INVERTED"
      }
      MultiphaseKind.SOLID_FLUID -> when {
        alpha < 0.15 -> "DILUTE SUSPENSION"
        alpha < 0.40 -> "SLURRY / HETEROGENEOUS"
        else -> "DENSE PACKED BED"
      }
    }
    return FluidResult.Ok(
      MultiphaseFlowEval(
        kind = kind,
        dispersedVolumeFraction = alpha,
        mixtureDensityKgM3 = rhoMix,
        superficialDispersedMPerS = superficialDispersedMPerS,
        superficialContinuousMPerS = superficialContinuousMPerS,
        mixtureVelocityMPerS = jMix,
        slipVelocityMPerS = slip,
        bondNumber = bo,
        flowRegimeLabel = regime,
        particleDiameterMm = particleDiameterMm,
        scopeNote = "Homogeneous/drift-flux mixture model with buoyancy and surface-tension Eötvös/Bond indicator. Illustrative flow-regime classification only — does not perform resolved interface tracking or industrial multiphase CFD.",
      ),
    )
  }

  // ---- F76: Fluid-structure interaction (1-way vs 2-way reduced-order RK4) ----
  fun evaluateFsi(
    flowSpeedMPerS: Double = 8.0,
    stiffnessNPerM: Double = 45.0,
    dampingNsPerM: Double = 1.6,
    massKg: Double = 2.0,
  ): FluidResult<FsiEval> {
    if (!flowSpeedMPerS.isFinite() || flowSpeedMPerS !in 0.5..30.0) return err("flowSpeedMPerS must be in [0.5, 30] m/s")
    if (!stiffnessNPerM.isFinite() || stiffnessNPerM !in 5.0..400.0) return err("stiffnessNPerM must be in [5, 400] N/m")
    if (!dampingNsPerM.isFinite() || dampingNsPerM !in 0.0..20.0) return err("dampingNsPerM must be in [0, 20] N·s/m")
    if (!massKg.isFinite() || massKg !in 0.2..20.0) return err("massKg must be in [0.2, 20] kg")

    val rho = 1.225 // air kg/m³
    val cdA = 1.15 * 0.45 // C_d * A
    val omegaN = sqrt(stiffnessNPerM / massKg)
    val tEnd = 4.0
    val steps = 200
    val dt = tEnd / steps
    val stab = omegaN * dt
    val stable = stab <= 0.6

    fun load(t: Double, xDot: Double, twoWay: Boolean): Double {
      val gust = 1.0 + 0.35 * sin(omegaN * 0.85 * t)
      val uEff = if (twoWay) flowSpeedMPerS * gust - xDot else flowSpeedMPerS * gust
      return 0.5 * rho * cdA * uEff * abs(uEff)
    }

    fun integrate(twoWay: Boolean): Pair<List<Pair<Double, Double>>, Double> {
      var x = 0.0; var v = 0.0; var peak = 0.0
      val pts = ArrayList<Pair<Double, Double>>(steps / 4 + 2)
      pts.add(0.0 to 0.0)
      for (i in 1..steps) {
        val t = (i - 1) * dt
        val k1x = v; val k1v = (load(t, v, twoWay) - dampingNsPerM * v - stiffnessNPerM * x) / massKg
        val k2x = v + 0.5 * dt * k1v; val k2v = (load(t + 0.5 * dt, k2x, twoWay) - dampingNsPerM * k2x - stiffnessNPerM * (x + 0.5 * dt * k1x)) / massKg
        val k3x = v + 0.5 * dt * k2v; val k3v = (load(t + 0.5 * dt, k3x, twoWay) - dampingNsPerM * k3x - stiffnessNPerM * (x + 0.5 * dt * k2x)) / massKg
        val k4x = v + dt * k3v; val k4v = (load(t + dt, k4x, twoWay) - dampingNsPerM * k4x - stiffnessNPerM * (x + dt * k3x)) / massKg
        x += (dt / 6.0) * (k1x + 2.0 * k2x + 2.0 * k3x + k4x)
        v += (dt / 6.0) * (k1v + 2.0 * k2v + 2.0 * k3v + k4v)
        peak = max(peak, abs(x))
        if (i % 4 == 0) pts.add((i * dt) to x)
      }
      return pts to peak
    }

    val oneWay = integrate(false)
    val twoWay = integrate(true)
    val steadyOneWay = (0.5 * rho * cdA * flowSpeedMPerS * flowSpeedMPerS) / stiffnessNPerM
    return FluidResult.Ok(
      FsiEval(
        flowSpeedMPerS = flowSpeedMPerS,
        stiffnessNPerM = stiffnessNPerM,
        dampingNsPerM = dampingNsPerM,
        massKg = massKg,
        naturalFreqHz = omegaN / (2.0 * PI),
        dtS = dt,
        stabilityMetric = stab,
        isStableStep = stable,
        oneWaySteadyDispM = steadyOneWay,
        twoWayPeakDispM = twoWay.second,
        oneWayTimeToX = oneWay.first,
        twoWayTimeToX = twoWay.first,
        scopeNote = "Reduced-order 1-DOF flexible body integrated via bounded RK4 (ω_n·dt check). Two-way coupling introduces aerodynamic damping via relative speed (U_eff = U − ẋ); not a general 3D FSI solver.",
      ),
    )
  }

  // ---- F77: Shallow-water equations (1D conservative Rusanov dam-break) ----
  fun evaluateShallowWater(
    leftDepthM: Double = 2.4,
    rightDepthM: Double = 0.4,
    evalTimeS: Double = 0.9,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<ShallowWaterEval> {
    if (!leftDepthM.isFinite() || leftDepthM !in 0.2..6.0) return err("leftDepthM must be in [0.2, 6.0] m")
    if (!rightDepthM.isFinite() || rightDepthM !in 0.0..5.0) return err("rightDepthM must be in [0.0, 5.0] m")
    if (!evalTimeS.isFinite() || evalTimeS !in 0.0..2.2) return err("evalTimeS must be in [0.0, 2.2] s")

    val n = 48
    val domainLen = 20.0
    val dx = domainLen / n
    val h = DoubleArray(n) { i -> if (i < n / 2) leftDepthM else rightDepthM }
    val hu = DoubleArray(n) { 0.0 }
    val hNew = DoubleArray(n)
    val huNew = DoubleArray(n)
    val initMass = h.sum() * dx

    var t = 0.0
    var steps = 0
    var maxCfl = 0.0
    val epsDry = 1e-6

    fun vel(hi: Double, hui: Double): Double = if (hi > epsDry) hui / hi else 0.0

    while (t < evalTimeS - 1e-9 && steps < 400) {
      var sMax = 1e-3
      for (i in 0 until n) {
        val u = vel(h[i], hu[i])
        sMax = max(sMax, abs(u) + sqrt(gravityMPerS2 * max(h[i], 0.0)))
      }
      val dt = min(evalTimeS - t, 0.4 * dx / sMax)
      val cfl = sMax * dt / dx
      maxCfl = max(maxCfl, cfl)
      // Rusanov (local Lax-Friedrichs) fluxes at cell interfaces 0..n
      val fH = DoubleArray(n + 1)
      val fHu = DoubleArray(n + 1)
      for (j in 0..n) {
        val hL: Double; val huL: Double; val hR: Double; val huR: Double
        when (j) {
          0 -> { hL = h[0]; huL = -hu[0]; hR = h[0]; huR = hu[0] } // reflective wall
          n -> { hL = h[n - 1]; huL = hu[n - 1]; hR = h[n - 1]; huR = -hu[n - 1] }
          else -> { hL = h[j - 1]; huL = hu[j - 1]; hR = h[j]; huR = hu[j] }
        }
        val uL = vel(hL, huL); val uR = vel(hR, huR)
        val aMax = max(abs(uL) + sqrt(gravityMPerS2 * max(hL, 0.0)), abs(uR) + sqrt(gravityMPerS2 * max(hR, 0.0)))
        val flH = huL; val frH = huR
        val flHu = huL * uL + 0.5 * gravityMPerS2 * hL * hL
        val frHu = huR * uR + 0.5 * gravityMPerS2 * hR * hR
        fH[j] = 0.5 * (flH + frH) - 0.5 * aMax * (hR - hL)
        fHu[j] = 0.5 * (flHu + frHu) - 0.5 * aMax * (huR - huL)
      }
      for (i in 0 until n) {
        val hi = max(0.0, h[i] - (dt / dx) * (fH[i + 1] - fH[i]))
        val hui = if (hi > epsDry) hu[i] - (dt / dx) * (fHu[i + 1] - fHu[i]) else 0.0
        hNew[i] = hi; huNew[i] = hui
      }
      hNew.copyInto(h); huNew.copyInto(hu)
      t += dt; steps++
    }
    val finalMass = h.sum() * dx
    var maxFr = 0.0
    val depthPts = ArrayList<Pair<Double, Double>>(n)
    val velPts = ArrayList<Pair<Double, Double>>(n)
    val qPts = ArrayList<Pair<Double, Double>>(n)
    for (i in 0 until n) {
      val x = (i + 0.5) * dx
      val u = vel(h[i], hu[i])
      if (h[i] > 1e-3) {
        val fr = (FluidMechanicsEngine.froudeNumber(u, h[i], gravityMPerS2) as? FluidResult.Ok)?.value ?: 0.0
        maxFr = max(maxFr, fr)
      }
      depthPts.add(x to h[i])
      velPts.add(x to u)
      qPts.add(x to hu[i])
    }
    return FluidResult.Ok(
      ShallowWaterEval(
        cellCount = n,
        leftDepthM = leftDepthM,
        rightDepthM = rightDepthM,
        evalTimeS = t,
        timeStepsTaken = steps,
        maxCourantNumber = maxCfl,
        maxFroudeNumber = maxFr,
        initialMassPerM = initMass,
        finalMassPerM = finalMass,
        massErrorRel = if (initMass > 0.0) abs(finalMass - initMass) / initMass else 0.0,
        profileXToDepth = depthPts,
        profileXToVelocity = velPts,
        profileXToDischarge = qPts,
        scopeNote = "1D conservative finite-volume shallow-water equations (Rusanov flux, $n cells, CFL ≤ 0.4, wet/dry positivity floor). Flat frictionless bed with reflective end walls.",
      ),
    )
  }

  // ---- F78: Open-channel flow (reuses EF-8 manningFlowRate & froudeNumber) ----
  fun evaluateOpenChannel(
    shape: ChannelShapePreset = ChannelShapePreset.RECTANGULAR,
    bottomWidthM: Double = 3.0,
    bedSlope: Double = 0.002,
    manningN: Double = 0.015,
    dischargeM3PerS: Double = 6.0,
  ): FluidResult<OpenChannelEval> {
    if (!bottomWidthM.isFinite() || bottomWidthM !in 0.5..20.0) return err("bottomWidthM must be in [0.5, 20] m")
    if (!bedSlope.isFinite() || bedSlope !in 0.0001..0.05) return err("bedSlope must be in [1e-4, 0.05]")
    if (!manningN.isFinite() || manningN !in 0.008..0.1) return err("manningN must be in [0.008, 0.1]")
    if (!dischargeM3PerS.isFinite() || dischargeM3PerS !in 0.1..100.0) return err("dischargeM3PerS must be in [0.1, 100] m³/s")

    fun area(s: ChannelShapePreset, y: Double) = if (s == ChannelShapePreset.RECTANGULAR) bottomWidthM * y else (bottomWidthM + y) * y
    fun perim(s: ChannelShapePreset, y: Double) = if (s == ChannelShapePreset.RECTANGULAR) bottomWidthM + 2.0 * y else bottomWidthM + 2.0 * y * sqrt(2.0)
    fun topW(s: ChannelShapePreset, y: Double) = if (s == ChannelShapePreset.RECTANGULAR) bottomWidthM else bottomWidthM + 2.0 * y
    fun manningQ(s: ChannelShapePreset, y: Double): Double {
      val a = area(s, y); val p = perim(s, y)
      return (FluidMechanicsEngine.manningFlowRate(manningN, a, a / p, bedSlope) as? FluidResult.Ok)?.value ?: 0.0
    }
    fun solveDepth(s: ChannelShapePreset): Double {
      val res = ScalarRootFinder.brent(
        { y -> manningQ(s, y) - dischargeM3PerS },
        0.01, 25.0,
        ScalarRootConfig(xAbsTol = 1e-6, xRelTol = 1e-6),
      )
      return (res as? ScalarRootResult.Ok)?.value?.candidate?.x ?: 1.0
    }
    val yn = solveDepth(shape)
    val other = if (shape == ChannelShapePreset.RECTANGULAR) ChannelShapePreset.TRAPEZOIDAL else ChannelShapePreset.RECTANGULAR
    val ynOther = solveDepth(other)
    val a = area(shape, yn); val p = perim(shape, yn)
    val rh = a / p; val yh = a / topW(shape, yn)
    val v = dischargeM3PerS / a
    val fr = when (val r = FluidMechanicsEngine.froudeNumber(v, yh)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val regime = when {
      fr < 0.98 -> "SUBCRITICAL (Fr < 1)"
      fr <= 1.02 -> "CRITICAL (Fr ≈ 1)"
      else -> "SUPERCRITICAL (Fr > 1)"
    }
    val yMax = max(yn * 1.8, 2.0).coerceAtMost(8.0)
    val curve = (1..24).map { i ->
      val y = yMax * i / 24.0
      y to manningQ(shape, y)
    }
    return FluidResult.Ok(
      OpenChannelEval(
        shape = shape,
        bottomWidthM = bottomWidthM,
        bedSlope = bedSlope,
        manningN = manningN,
        dischargeM3PerS = dischargeM3PerS,
        normalDepthM = yn,
        flowAreaM2 = a,
        wettedPerimeterM = p,
        hydraulicRadiusM = rh,
        hydraulicDepthM = yh,
        velocityMPerS = v,
        froudeNumber = fr,
        flowRegimeLabel = regime,
        companionNormalDepthM = ynOther,
        companionShapeLabel = other.label,
        depthCurveToQ = curve,
        scopeNote = "Steady uniform Manning open-channel flow Q = (1/n) A R_h^(2/3) S₀^(1/2) via EF-8, solved for normal depth y_n with Brent root-finding. Compares rectangular vs 1:1 trapezoidal geometry.",
      ),
    )
  }

  // ---- F79: Hydraulic jumps (reuses EF-8 hydraulicJumpRectangular) ----
  fun evaluateHydraulicJump(
    depth1M: Double = 0.4,
    velocity1MPerS: Double = 5.5,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<HydraulicJumpEval> {
    if (!depth1M.isFinite() || depth1M !in 0.05..5.0) return err("depth1M must be in [0.05, 5.0] m")
    if (!velocity1MPerS.isFinite() || velocity1MPerS !in 0.5..25.0) return err("velocity1MPerS must be in [0.5, 25.0] m/s")

    val jump = when (val r = FluidMechanicsEngine.hydraulicJumpRectangular(depth1M, velocity1MPerS, gravityMPerS2 = gravityMPerS2)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val q = depth1M * velocity1MPerS
    val v2 = q / jump.sequentDepth2M
    val e1 = depth1M + (velocity1MPerS * velocity1MPerS) / (2.0 * gravityMPerS2)
    val e2 = jump.sequentDepth2M + (v2 * v2) / (2.0 * gravityMPerS2)
    val cls = when {
      jump.froude1 < 1.7 -> "UNDULAR JUMP"
      jump.froude1 < 2.5 -> "WEAK JUMP"
      jump.froude1 < 4.5 -> "OSCILLATING JUMP"
      jump.froude1 < 9.0 -> "STEADY JUMP"
      else -> "STRONG JUMP"
    }
    val prof = (0..40).map { i ->
      val x = i / 40.0
      val y = jump.depth1M + (jump.sequentDepth2M - jump.depth1M) * 0.5 * (1.0 + tanh((x - 0.45) / 0.06))
      x to y
    }
    return FluidResult.Ok(
      HydraulicJumpEval(
        depth1M = jump.depth1M,
        velocity1MPerS = velocity1MPerS,
        fr1 = jump.froude1,
        fr2 = jump.froude2,
        depth2M = jump.sequentDepth2M,
        velocity2MPerS = v2,
        specificEnergy1M = e1,
        specificEnergy2M = e2,
        headLossM = jump.headLossM,
        powerDissipatedWPerM = jump.powerDissipatedPerUnitWidthWPerM,
        jumpClassification = cls,
        profileXToDepth = prof,
        scopeNote = "Rectangular momentum balance (Bélanger equation) via EF-8 hydraulicJumpRectangular. Requires supercritical upstream flow Fr₁ > 1; jump profile is an illustrative tanh transition.",
      ),
    )
  }
}
