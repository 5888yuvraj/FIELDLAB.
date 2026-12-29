package com.example.physics.fluids

import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.ScalarRootConfig
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM engineering Fluid Mechanics engine (EF-8).
 *
 * Covers Branch F:
 * - **F-A (`F1–F16`):** Hydrostatics, Pascal/hydraulic press, manometers, plane/curved surface
 *   forces & center of pressure, accelerating/rotating fluid statics, buoyancy, Archimedes'
 *   principle, flotation equilibrium & metacentric stability.
 * - **F-B (`F20–F33`):** Continuity, flow rates, Bernoulli vs dissipative energy equation,
 *   Venturi, Torricelli, dynamic pressure, Pitot tube, control-volume momentum.
 * - **F-C (`F35–F48`):** Newtonian/non-Newtonian shear, Couette & Hagen–Poiseuille profiles,
 *   Stokes drag & terminal velocity, Reynolds number, Darcy–Weisbach + Colebrook–White /
 *   Swamee–Jain / Haaland friction factors, minor losses, series & parallel pipe networks,
 *   flat-plate boundary layers (Blasius & Prandtl).
 * - **F-E (selected):** Ideal-gas isentropic flow & normal shocks (`F67–F68`), cavitation number
 *   (`F70`), open-channel Froude number / Manning flow / hydraulic jumps (`F77–F79`).
 *
 * **Explicitly excluded:** Group **F-D (`F50–F59`, surface tension & capillarity)** is marked
 * `POSTPONED` in the authoritative curriculum and is deliberately not implemented here.
 */
object FluidMechanicsEngine {

  // ---------------------------------------------------------------------------
  // 1. Hydrostatics, manometers, hydraulic press & buoyancy (F2–F16)
  // ---------------------------------------------------------------------------

  /** Uniform-density hydrostatic pressure `P = P₀ + ρ g h` (Pa) at depth [depthM]. */
  fun hydrostaticPressure(
    densityKgM3: Double,
    depthM: Double,
    surfacePressurePa: Double = FluidConstants.ATM_PA,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Double> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !depthM.isFinite() || !surfacePressurePa.isFinite() || !gravityMPerS2.isFinite() || gravityMPerS2 < 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid hydrostatic pressure inputs"))
    }
    return FluidResult.Ok(surfacePressurePa + densityKgM3 * gravityMPerS2 * depthM)
  }

  /** Variable-density hydrostatic pressure `P(h) = P₀ + ∫₀ʰ ρ(z) g dz` (Pa) via adaptive Simpson quadrature. */
  fun hydrostaticPressureVariableDensity(
    depthM: Double,
    densityAtDepthKgM3: (zM: Double) -> Double,
    surfacePressurePa: Double = FluidConstants.ATM_PA,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Double> {
    if (!depthM.isFinite() || depthM < 0.0 || !surfacePressurePa.isFinite() || !gravityMPerS2.isFinite() || gravityMPerS2 < 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("depthM >= 0 and finite pressure/gravity required"))
    }
    if (depthM == 0.0) return FluidResult.Ok(surfacePressurePa)
    return when (val r = Quadrature.adaptiveSimpson({ z -> densityAtDepthKgM3(z) * gravityMPerS2 }, 0.0, depthM, 1e-6, 1e-9)) {
      is QuadratureResult.Succeeded -> FluidResult.Ok(surfacePressurePa + r.value)
      is QuadratureResult.Failed -> FluidResult.Err(FluidFailure.NumericalFailure("Hydrostatic integral failed: ${r.failure}"))
    }
  }

  /** Hydrostatic differential pressure from a U-tube or inclined manometer: `ΔP = ρ g L sin(θ)` (Pa) (F10). */
  fun manometerPressureDifference(
    manometerFluidDensityKgM3: Double,
    columnLengthM: Double,
    inclinationFromHorizontalRad: Double = 0.5 * PI,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Double> {
    if (!manometerFluidDensityKgM3.isFinite() || manometerFluidDensityKgM3 <= 0.0 ||
      !columnLengthM.isFinite() || !inclinationFromHorizontalRad.isFinite() ||
      inclinationFromHorizontalRad !in 0.0..PI || !gravityMPerS2.isFinite() || gravityMPerS2 < 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid manometer inputs"))
    }
    return FluidResult.Ok(manometerFluidDensityKgM3 * gravityMPerS2 * columnLengthM * sin(inclinationFromHorizontalRad))
  }

  /** Multi-fluid U-tube manometer pressure difference `P_A - P_B` summing `(ρ_i, Δz_i)` upward-positive segments. */
  fun multiFluidManometerDeltaP(
    segmentsDensityAndDeltaZM: List<Pair<Double, Double>>,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Double> {
    if (segmentsDensityAndDeltaZM.isEmpty() || !gravityMPerS2.isFinite() || gravityMPerS2 < 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Non-empty segments and gravity >= 0 required"))
    }
    var deltaP = 0.0
    for ((rho, dz) in segmentsDensityAndDeltaZM) {
      if (!rho.isFinite() || rho <= 0.0 || !dz.isFinite()) {
        return FluidResult.Err(FluidFailure.InvalidInput("Segment density must be > 0 and Δz finite"))
      }
      // Stepping upward (+Δz) decreases pressure; downward (-Δz) increases pressure.
      // Return P_A - P_B = Σ ρ_i g Δz_i (since P_B = P_A - Σ ρ g Δz).
      deltaP += rho * gravityMPerS2 * dz
    }
    return FluidResult.Ok(deltaP)
  }

  /** Pascal's law hydraulic press calculation (F7–F8). */
  fun hydraulicPress(
    inputForceN: Double,
    inputAreaM2: Double,
    outputAreaM2: Double,
    inputDisplacementM: Double = 0.0,
  ): FluidResult<HydraulicPressResult> {
    if (!inputForceN.isFinite() || !inputAreaM2.isFinite() || inputAreaM2 <= 0.0 ||
      !outputAreaM2.isFinite() || outputAreaM2 <= 0.0 || !inputDisplacementM.isFinite()
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive areas and finite force/displacement required"))
    }
    val p = inputForceN / inputAreaM2
    val ratio = outputAreaM2 / inputAreaM2
    return FluidResult.Ok(HydraulicPressResult(p, p * outputAreaM2, inputDisplacementM / ratio, ratio))
  }

  /**
   * Hydrostatic force and center of pressure on a submerged flat plane surface inclined at angle
   * [inclinationFromHorizontalRad] to the free surface (gauge pressure, `P_atm` cancels across sides).
   */
  fun planeSurfaceForce(
    densityKgM3: Double,
    areaM2: Double,
    centroidDepthM: Double,
    centroidalSecondMomentIxxM4: Double,
    inclinationFromHorizontalRad: Double = 0.5 * PI,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<PlaneSurfaceForceResult> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !areaM2.isFinite() || areaM2 <= 0.0 ||
      !centroidDepthM.isFinite() || centroidDepthM <= 0.0 || !centroidalSecondMomentIxxM4.isFinite() || centroidalSecondMomentIxxM4 < 0.0 ||
      !inclinationFromHorizontalRad.isFinite() || inclinationFromHorizontalRad <= 0.0 || inclinationFromHorizontalRad > 0.5 * PI
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid plane surface hydrostatic inputs"))
    }
    val sinT = sin(inclinationFromHorizontalRad)
    val yc = centroidDepthM / sinT
    val pc = densityKgM3 * gravityMPerS2 * centroidDepthM
    val force = pc * areaM2
    val yCp = yc + centroidalSecondMomentIxxM4 / (yc * areaM2)
    val hCp = yCp * sinT
    return FluidResult.Ok(PlaneSurfaceForceResult(areaM2, centroidDepthM, pc, force, yCp, hCp))
  }

  /** Resultant hydrostatic force from horizontal projection force and displaced-fluid column weight. */
  fun curvedSurfaceForce(
    horizontalForceN: Double,
    verticalFluidWeightN: Double,
  ): FluidResult<CurvedSurfaceForceResult> {
    if (!horizontalForceN.isFinite() || !verticalFluidWeightN.isFinite()) {
      return FluidResult.Err(FluidFailure.NonFiniteInput("Force components must be finite"))
    }
    val r = hypot(horizontalForceN, verticalFluidWeightN)
    return FluidResult.Ok(CurvedSurfaceForceResult(horizontalForceN, verticalFluidWeightN, r, atan2(verticalFluidWeightN, horizontalForceN)))
  }

  /** Free-surface slope `tan(θ) = -a_x / (g + a_z)` for a fluid under uniform linear acceleration. */
  fun linearlyAcceleratingFluidSlope(
    axMPerS2: Double,
    azMPerS2: Double = 0.0,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Double> {
    if (!axMPerS2.isFinite() || !azMPerS2.isFinite() || !gravityMPerS2.isFinite()) {
      return FluidResult.Err(FluidFailure.NonFiniteInput("Accelerations must be finite"))
    }
    val denom = gravityMPerS2 + azMPerS2
    if (denom <= 0.0) {
      return FluidResult.Err(FluidFailure.ModelAssumptionViolated("Effective vertical gravity g + a_z <= 0 (free-fall/inverted)"))
    }
    return FluidResult.Ok(-axMPerS2 / denom)
  }

  /** Rigid-body rotating fluid free-surface height `z(r) = z₀ + ω² r² / (2 g)` and gauge pressure at depth. */
  fun rotatingFluidState(
    densityKgM3: Double,
    omegaRadPerS: Double,
    radiusM: Double,
    centerSurfaceHeightM: Double,
    evalHeightM: Double,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<RotatingFluidResult> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !omegaRadPerS.isFinite() ||
      !radiusM.isFinite() || radiusM < 0.0 || !centerSurfaceHeightM.isFinite() || !evalHeightM.isFinite() || gravityMPerS2 <= 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid rotating fluid inputs"))
    }
    val zSurf = centerSurfaceHeightM + (omegaRadPerS * omegaRadPerS * radiusM * radiusM) / (2.0 * gravityMPerS2)
    val gaugeP = densityKgM3 * gravityMPerS2 * (zSurf - evalHeightM)
    val slope = (omegaRadPerS * omegaRadPerS * radiusM) / gravityMPerS2
    return FluidResult.Ok(RotatingFluidResult(slope, zSurf, gaugeP))
  }

  /** Archimedes' principle buoyancy and equilibrium flotation fraction (F11–F14). */
  fun buoyancy(
    fluidDensityKgM3: Double,
    objectMassKg: Double,
    objectTotalVolumeM3: Double,
    submergedVolumeM3: Double = objectTotalVolumeM3,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<BuoyancyResult> {
    if (!fluidDensityKgM3.isFinite() || fluidDensityKgM3 <= 0.0 || !objectMassKg.isFinite() || objectMassKg <= 0.0 ||
      !objectTotalVolumeM3.isFinite() || objectTotalVolumeM3 <= 0.0 || !submergedVolumeM3.isFinite() || submergedVolumeM3 < 0.0 ||
      submergedVolumeM3 > objectTotalVolumeM3 * (1.0 + 1e-12)
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid buoyancy inputs (0 <= V_sub <= V_total, m > 0, ρ > 0)"))
    }
    val fb = fluidDensityKgM3 * gravityMPerS2 * submergedVolumeM3
    val w = objectMassKg * gravityMPerS2
    val rhoObj = objectMassKg / objectTotalVolumeM3
    val eqFrac = if (rhoObj <= fluidDensityKgM3) rhoObj / fluidDensityKgM3 else null
    val isFloatingEq = eqFrac != null && abs(fb - w) <= 1e-9 * max(1.0, w)
    return FluidResult.Ok(BuoyancyResult(fb, w, w - fb, fb - w, isFloatingEq, eqFrac))
  }

  /** Metacentric height `GM = I_wp / V_sub - BG` for small-angle roll stability of floating bodies (F15–F16). */
  fun floatingStability(
    waterplaneSecondMomentM4: Double,
    displacedVolumeM3: Double,
    centerOfGravityHeightM: Double,
    centerOfBuoyancyHeightM: Double,
  ): FluidResult<FloatingStabilityResult> {
    if (!waterplaneSecondMomentM4.isFinite() || waterplaneSecondMomentM4 < 0.0 ||
      !displacedVolumeM3.isFinite() || displacedVolumeM3 <= 0.0 ||
      !centerOfGravityHeightM.isFinite() || !centerOfBuoyancyHeightM.isFinite()
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid floating stability inputs"))
    }
    val bm = waterplaneSecondMomentM4 / displacedVolumeM3
    val bg = centerOfGravityHeightM - centerOfBuoyancyHeightM
    val gm = bm - bg
    val label = when {
      gm > 1e-12 -> "STABLE"
      gm < -1e-12 -> "UNSTABLE"
      else -> "NEUTRAL"
    }
    return FluidResult.Ok(FloatingStabilityResult(bm, bg, gm, gm > 0.0, label))
  }

  // ---------------------------------------------------------------------------
  // 2. Continuity, Bernoulli, Venturi, Torricelli, Pitot & CV momentum (F25–F33)
  // ---------------------------------------------------------------------------

  /** Volumetric flow rate `Q = A v` (m³/s) and mass flow rate `ṁ = ρ A v` (kg/s) (F26–F27). */
  fun flowRates(densityKgM3: Double, areaM2: Double, velocityMPerS: Double): FluidResult<Pair<Double, Double>> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !areaM2.isFinite() || areaM2 < 0.0 || !velocityMPerS.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive density, non-negative area, finite velocity required"))
    }
    val q = areaM2 * velocityMPerS
    return FluidResult.Ok(q to (densityKgM3 * q))
  }

  /** Steady incompressible continuity velocity `v₂ = v₁ (A₁ / A₂)` (m/s) (F25). */
  fun continuityVelocity(area1M2: Double, velocity1MPerS: Double, area2M2: Double): FluidResult<Double> {
    if (!area1M2.isFinite() || area1M2 <= 0.0 || !area2M2.isFinite() || area2M2 <= 0.0 || !velocity1MPerS.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Areas must be > 0 and velocity1 finite"))
    }
    return FluidResult.Ok(velocity1MPerS * (area1M2 / area2M2))
  }

  /**
   * Steady incompressible Bernoulli / extended energy equation between stations 1 and 2 (F28).
   *
   * Requires steady, incompressible flow along a streamline. For dissipative flow, supply
   * explicit [headLossM] (`>= 0`); setting `isIdealInviscid = true` rejects nonzero [headLossM].
   */
  fun bernoulliStation2(
    densityKgM3: Double,
    p1Pa: Double,
    v1MPerS: Double,
    z1M: Double,
    v2MPerS: Double,
    z2M: Double,
    headLossM: Double = 0.0,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<BernoulliResult> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !p1Pa.isFinite() || !v1MPerS.isFinite() || !v2MPerS.isFinite() ||
      !z1M.isFinite() || !z2M.isFinite() || !headLossM.isFinite() || headLossM < 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid Bernoulli station inputs (headLossM >= 0)"))
    }
    val gamma = densityKgM3 * gravityMPerS2
    val q1 = 0.5 * densityKgM3 * v1MPerS * v1MPerS
    val q2 = 0.5 * densityKgM3 * v2MPerS * v2MPerS
    val h1 = p1Pa / gamma + q1 / gamma + z1M
    val h2 = h1 - headLossM
    val p2 = (h2 - q2 / gamma - z2M) * gamma
    return FluidResult.Ok(BernoulliResult(h1, h2, q1, q2, p2, headLossM, headLossM == 0.0))
  }

  /** Ideal horizontal Venturi volumetric flow rate from pressure drop `ΔP = P₁ - P₂` (F29). */
  fun venturiFlowRate(
    densityKgM3: Double,
    area1M2: Double,
    area2M2: Double,
    deltaPPa: Double,
    dischargeCoeff: Double = 1.0,
  ): FluidResult<Double> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !area1M2.isFinite() || area1M2 <= 0.0 ||
      !area2M2.isFinite() || area2M2 <= 0.0 || area2M2 >= area1M2 || !deltaPPa.isFinite() || deltaPPa < 0.0 ||
      !dischargeCoeff.isFinite() || dischargeCoeff <= 0.0 || dischargeCoeff > 1.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Requires A1 > A2 > 0, ΔP >= 0, Cd in (0, 1]"))
    }
    val beta = area2M2 / area1M2
    val q = dischargeCoeff * area2M2 * sqrt((2.0 * deltaPPa) / (densityKgM3 * (1.0 - beta * beta)))
    return FluidResult.Ok(q)
  }

  /** Torricelli ideal efflux speed `v = C_v √(2 g h)` (m/s) (F30). */
  fun torricelliSpeed(
    headM: Double,
    velocityCoeff: Double = 1.0,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Double> {
    if (!headM.isFinite() || headM < 0.0 || !velocityCoeff.isFinite() || velocityCoeff !in 0.0..1.0 || !gravityMPerS2.isFinite() || gravityMPerS2 < 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("headM >= 0 and velocityCoeff in [0, 1] required"))
    }
    return FluidResult.Ok(velocityCoeff * sqrt(2.0 * gravityMPerS2 * headM))
  }

  /** Incompressible Pitot-static speed `v = √(2 (P₀ - P_s) / ρ)` (m/s) (F31–F32). */
  fun pitotStaticSpeed(densityKgM3: Double, stagnationPressurePa: Double, staticPressurePa: Double): FluidResult<Double> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !stagnationPressurePa.isFinite() || !staticPressurePa.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive density and finite pressures required"))
    }
    val dynP = stagnationPressurePa - staticPressurePa
    if (dynP < 0.0) {
      return FluidResult.Err(FluidFailure.ModelAssumptionViolated("Stagnation pressure must be >= static pressure"))
    }
    return FluidResult.Ok(sqrt((2.0 * dynP) / densityKgM3))
  }

  /**
   * Steady single-inlet, single-outlet control-volume linear momentum balance (jets, bends, nozzles).
   * [inletGaugePressurePa] and [outletGaugePressurePa] push inward across their respective port areas.
   */
  fun controlVolumeMomentum(
    massFlowRateKgPerS: Double,
    inletVelocityMPerS: Vec3,
    outletVelocityMPerS: Vec3,
    inletAreaM2: Double = 0.0,
    inletGaugePressurePa: Double = 0.0,
    outletAreaM2: Double = 0.0,
    outletGaugePressurePa: Double = 0.0,
    fluidWeightVectorN: Vec3 = Vec3.ZERO,
  ): FluidResult<MomentumControlVolumeResult> {
    if (!massFlowRateKgPerS.isFinite() || massFlowRateKgPerS < 0.0 ||
      !inletVelocityMPerS.isFinite() || !outletVelocityMPerS.isFinite() || !fluidWeightVectorN.isFinite() ||
      !inletAreaM2.isFinite() || inletAreaM2 < 0.0 || !outletAreaM2.isFinite() || outletAreaM2 < 0.0 ||
      !inletGaugePressurePa.isFinite() || !outletGaugePressurePa.isFinite()
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid control-volume momentum inputs"))
    }
    val uIn = if (inletAreaM2 > 0.0 && inletGaugePressurePa != 0.0) {
      inletVelocityMPerS.normalizedOrNull()
        ?: return FluidResult.Err(FluidFailure.DegenerateGeometry("Zero inlet velocity with non-zero pressure port"))
    } else Vec3.ZERO
    val uOut = if (outletAreaM2 > 0.0 && outletGaugePressurePa != 0.0) {
      outletVelocityMPerS.normalizedOrNull()
        ?: return FluidResult.Err(FluidFailure.DegenerateGeometry("Zero outlet velocity with non-zero pressure port"))
    } else Vec3.ZERO
    val fPressureIn = uIn * (inletGaugePressurePa * inletAreaM2)
    val fPressureOut = uOut * (-outletGaugePressurePa * outletAreaM2)
    val fOnFluid = (outletVelocityMPerS - inletVelocityMPerS) * massFlowRateKgPerS - fPressureIn - fPressureOut - fluidWeightVectorN
    return FluidResult.Ok(MomentumControlVolumeResult(massFlowRateKgPerS, fOnFluid, -fOnFluid))
  }

  // ---------------------------------------------------------------------------
  // 3. Viscosity, Reynolds, Stokes, pipe flow & networks, boundary layers (F35–F48)
  // ---------------------------------------------------------------------------

  /** Newtonian shear stress `τ = μ du/dy` (Pa) (F35–F38). */
  fun newtonianShearStress(dynamicViscosityPaS: Double, shearRatePerS: Double): FluidResult<Double> {
    if (!dynamicViscosityPaS.isFinite() || dynamicViscosityPaS < 0.0 || !shearRatePerS.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Viscosity >= 0 and finite shearRate required"))
    }
    return FluidResult.Ok(dynamicViscosityPaS * shearRatePerS)
  }

  /** Ostwald–de Waele power-law / Bingham plastic non-Newtonian shear stress (Pa) (F39). */
  fun nonNewtonianShearStress(
    shearRatePerS: Double,
    consistencyIndexK: Double,
    flowBehaviorIndexN: Double,
    yieldStressPa: Double = 0.0,
  ): FluidResult<Double> {
    if (!shearRatePerS.isFinite() || !consistencyIndexK.isFinite() || consistencyIndexK <= 0.0 ||
      !flowBehaviorIndexN.isFinite() || flowBehaviorIndexN <= 0.0 || !yieldStressPa.isFinite() || yieldStressPa < 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Requires K > 0, n > 0, yieldStress >= 0"))
    }
    if (shearRatePerS == 0.0) return FluidResult.Ok(0.0)
    val sign = if (shearRatePerS < 0.0) -1.0 else 1.0
    return FluidResult.Ok(sign * (yieldStressPa + consistencyIndexK * abs(shearRatePerS).pow(flowBehaviorIndexN)))
  }

  /** Reynolds number `Re = ρ v L / μ` and regime classification (F44). */
  fun reynoldsNumber(
    densityKgM3: Double,
    velocityMPerS: Double,
    characteristicLengthM: Double,
    dynamicViscosityPaS: Double,
  ): FluidResult<Double> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !velocityMPerS.isFinite() ||
      !characteristicLengthM.isFinite() || characteristicLengthM <= 0.0 ||
      !dynamicViscosityPaS.isFinite() || dynamicViscosityPaS <= 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive density, length, and viscosity required"))
    }
    return FluidResult.Ok((densityKgM3 * abs(velocityMPerS) * characteristicLengthM) / dynamicViscosityPaS)
  }

  fun classifyPipeRegime(reynoldsNumber: Double): FlowRegime = when {
    reynoldsNumber < 2300.0 -> FlowRegime.LAMINAR
    reynoldsNumber < 4000.0 -> FlowRegime.TRANSITIONAL
    else -> FlowRegime.TURBULENT
  }

  /** Hagen–Poiseuille exact laminar circular-pipe flow rate `Q = π R⁴ ΔP / (8 μ L)` (m³/s) (F40–F41). */
  fun hagenPoiseuilleFlowRate(radiusM: Double, lengthM: Double, pressureDropPa: Double, dynamicViscosityPaS: Double): FluidResult<Double> {
    if (!radiusM.isFinite() || radiusM <= 0.0 || !lengthM.isFinite() || lengthM <= 0.0 ||
      !pressureDropPa.isFinite() || pressureDropPa < 0.0 || !dynamicViscosityPaS.isFinite() || dynamicViscosityPaS <= 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive radius, length, viscosity and ΔP >= 0 required"))
    }
    val r2 = radiusM * radiusM
    return FluidResult.Ok((PI * r2 * r2 * pressureDropPa) / (8.0 * dynamicViscosityPaS * lengthM))
  }

  /** Parabolic laminar pipe velocity profile `u(r) = 2 v_mean (1 - (r/R)²)` (F41). */
  fun poiseuilleVelocityAtRadius(meanVelocityMPerS: Double, pipeRadiusM: Double, radialPositionM: Double): FluidResult<Double> {
    if (!meanVelocityMPerS.isFinite() || !pipeRadiusM.isFinite() || pipeRadiusM <= 0.0 ||
      !radialPositionM.isFinite() || abs(radialPositionM) > pipeRadiusM
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Requires pipeRadiusM > 0 and |r| <= R"))
    }
    val q = radialPositionM / pipeRadiusM
    return FluidResult.Ok(2.0 * meanVelocityMPerS * (1.0 - q * q))
  }

  /** Stokes drag `F_d = 6 π μ R v` (N) valid for creeping flow (`Re << 1`) (F42). */
  fun stokesDrag(dynamicViscosityPaS: Double, sphereRadiusM: Double, speedMPerS: Double): FluidResult<Double> {
    if (!dynamicViscosityPaS.isFinite() || dynamicViscosityPaS < 0.0 || !sphereRadiusM.isFinite() || sphereRadiusM < 0.0 || !speedMPerS.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Viscosity >= 0, radius >= 0, speed finite required"))
    }
    return FluidResult.Ok(6.0 * PI * dynamicViscosityPaS * sphereRadiusM * abs(speedMPerS))
  }

  /** Stokes terminal settling velocity `v_t = 2 (ρ_s - ρ_f) g R² / (9 μ)` (m/s) (F43). */
  fun stokesTerminalVelocity(
    sphereDensityKgM3: Double,
    fluidDensityKgM3: Double,
    sphereRadiusM: Double,
    dynamicViscosityPaS: Double,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Double> {
    if (!sphereDensityKgM3.isFinite() || !fluidDensityKgM3.isFinite() || !sphereRadiusM.isFinite() || sphereRadiusM <= 0.0 ||
      !dynamicViscosityPaS.isFinite() || dynamicViscosityPaS <= 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 < 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Invalid Stokes terminal velocity inputs"))
    }
    return FluidResult.Ok((2.0 * (sphereDensityKgM3 - fluidDensityKgM3) * gravityMPerS2 * sphereRadiusM * sphereRadiusM) / (9.0 * dynamicViscosityPaS))
  }

  /** Solves Darcy friction factor `f` using exact Poiseuille (`Re < 2300`), Colebrook–White (Brent), Swamee–Jain, or Haaland. */
  fun darcyFrictionFactor(
    reynoldsNumber: Double,
    relativeRoughnessEpsOverD: Double = 0.0,
    preferredTurbulentModel: FrictionFactorModel = FrictionFactorModel.COLEBROOK_WHITE,
  ): FluidResult<Pair<FrictionFactorModel, Double>> {
    if (!reynoldsNumber.isFinite() || reynoldsNumber <= 0.0 || !relativeRoughnessEpsOverD.isFinite() || relativeRoughnessEpsOverD < 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Re > 0 and ε/D >= 0 required"))
    }
    if (reynoldsNumber < 2300.0) {
      return FluidResult.Ok(FrictionFactorModel.POISEUILLE_EXACT to (64.0 / reynoldsNumber))
    }
    return when (preferredTurbulentModel) {
      FrictionFactorModel.POISEUILLE_EXACT -> FluidResult.Err(
        FluidFailure.ModelAssumptionViolated("Poiseuille exact f=64/Re is invalid for Re=$reynoldsNumber (>= 2300)"),
      )
      FrictionFactorModel.SWAMEE_JAIN -> {
        val term = relativeRoughnessEpsOverD / 3.7 + 5.74 / reynoldsNumber.pow(0.9)
        val l = log10(term)
        FluidResult.Ok(FrictionFactorModel.SWAMEE_JAIN to (0.25 / (l * l)))
      }
      FrictionFactorModel.HAALAND -> {
        val invSqrtF = -1.8 * log10((relativeRoughnessEpsOverD / 3.7).pow(1.11) + 6.9 / reynoldsNumber)
        FluidResult.Ok(FrictionFactorModel.HAALAND to (1.0 / (invSqrtF * invSqrtF)))
      }
      FrictionFactorModel.COLEBROOK_WHITE -> {
        val fn = { f: Double ->
          val sf = sqrt(f)
          1.0 / sf + 2.0 * log10(relativeRoughnessEpsOverD / 3.7 + 2.51 / (reynoldsNumber * sf))
        }
        val res = ScalarRootFinder.brent(fn, 1e-4, 0.25, ScalarRootConfig(xAbsTol = 1e-12, xRelTol = 1e-12))
        when (res) {
          is ScalarRootResult.Ok -> FluidResult.Ok(FrictionFactorModel.COLEBROOK_WHITE to res.value.candidate.x)
          is ScalarRootResult.Err -> FluidResult.Err(FluidFailure.ConvergenceFailure("Colebrook–White failed: ${res.failure}"))
        }
      }
    }
  }

  /** Complete Darcy–Weisbach pipe analysis with major and minor head losses. */
  fun analyzePipeFlow(
    fluid: FluidProperties,
    segment: PipeSegmentSpec,
    volumetricFlowRateM3PerS: Double,
    gravityMPerS2: Double = FluidConstants.G0,
    turbulentModel: FrictionFactorModel = FrictionFactorModel.COLEBROOK_WHITE,
  ): FluidResult<PipeFlowResult> {
    if (!volumetricFlowRateM3PerS.isFinite() || volumetricFlowRateM3PerS < 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Q >= 0 and gravity > 0 required"))
    }
    if (fluid.dynamicViscosityPaS == 0.0) {
      return FluidResult.Err(FluidFailure.ModelAssumptionViolated("Inviscid fluid (μ=0) cannot use Darcy–Weisbach friction model"))
    }
    val area = 0.25 * PI * segment.diameterM * segment.diameterM
    val v = volumetricFlowRateM3PerS / area
    if (v == 0.0) {
      return FluidResult.Ok(PipeFlowResult(0.0, 0.0, FlowRegime.LAMINAR, FrictionFactorModel.POISEUILLE_EXACT, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, "Zero flow"))
    }
    val re = (fluid.densityKgM3 * v * segment.diameterM) / fluid.dynamicViscosityPaS
    val regime = classifyPipeRegime(re)
    val (modelUsed, f) = when (val r = darcyFrictionFactor(re, segment.roughnessM / segment.diameterM, turbulentModel)) {
      is FluidResult.Ok -> r.value
      is FluidResult.Err -> return r
    }
    val vHead = (v * v) / (2.0 * gravityMPerS2)
    val hMajor = f * (segment.lengthM / segment.diameterM) * vHead
    val hMinor = segment.sumMinorLossK * vHead
    val hTot = hMajor + hMinor
    val dp = fluid.densityKgM3 * gravityMPerS2 * hTot
    val tauWall = 0.125 * f * fluid.densityKgM3 * v * v
    val note = if (regime == FlowRegime.TRANSITIONAL) "Transitional Re (2300–4000): correlation carries elevated uncertainty" else "OK"
    return FluidResult.Ok(PipeFlowResult(v, re, regime, modelUsed, f, hMajor, hMinor, hTot, dp, tauWall, note))
  }

  /** Total head loss of identical-flow pipes arranged in series. */
  fun seriesPipeHeadLoss(
    fluid: FluidProperties,
    segments: List<PipeSegmentSpec>,
    volumetricFlowRateM3PerS: Double,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<Pair<Double, List<PipeFlowResult>>> {
    if (segments.isEmpty()) return FluidResult.Err(FluidFailure.InvalidInput("segments must not be empty"))
    val results = mutableListOf<PipeFlowResult>()
    var hSum = 0.0
    for (seg in segments) {
      when (val r = analyzePipeFlow(fluid, seg, volumetricFlowRateM3PerS, gravityMPerS2)) {
        is FluidResult.Ok -> { results.add(r.value); hSum += r.value.totalHeadLossM }
        is FluidResult.Err -> return r
      }
    }
    return FluidResult.Ok(hSum to results)
  }

  /** Solves parallel pipe flow distribution sharing common head loss `h_L` so `Σ Q_i(h_L) = Q_total`. */
  fun solveParallelPipeNetwork(
    fluid: FluidProperties,
    branches: List<PipeSegmentSpec>,
    totalFlowRateM3PerS: Double,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<ParallelPipeNetworkResult> {
    if (branches.size < 2 || !totalFlowRateM3PerS.isFinite() || totalFlowRateM3PerS <= 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Requires >= 2 branches and totalFlowRate > 0"))
    }
    fun flowForHeadLoss(seg: PipeSegmentSpec, hL: Double): Double {
      // Invert hL(Q) monotonically on [0, Q_hi] via Brent.
      var qHi = totalFlowRateM3PerS
      while (qHi < 1e6) {
        val h = (analyzePipeFlow(fluid, seg, qHi, gravityMPerS2) as? FluidResult.Ok)?.value?.totalHeadLossM ?: break
        if (h >= hL) break
        qHi *= 2.0
      }
      val sol = ScalarRootFinder.brent(
        { q -> ((analyzePipeFlow(fluid, seg, q, gravityMPerS2) as FluidResult.Ok).value.totalHeadLossM) - hL },
        0.0, qHi, ScalarRootConfig(xAbsTol = 1e-12, xRelTol = 1e-9),
      )
      return (sol as ScalarRootResult.Ok).value.candidate.x
    }
    var hHigh = 1.0
    while (branches.sumOf { flowForHeadLoss(it, hHigh) } < totalFlowRateM3PerS && hHigh < 1e8) hHigh *= 2.0
    val hSol = ScalarRootFinder.brent(
      { h -> branches.sumOf { flowForHeadLoss(it, h) } - totalFlowRateM3PerS },
      1e-9, hHigh, ScalarRootConfig(xAbsTol = 1e-10, xRelTol = 1e-8),
    )
    val hCommon = when (hSol) {
      is ScalarRootResult.Ok -> hSol.value.candidate.x
      is ScalarRootResult.Err -> return FluidResult.Err(FluidFailure.ConvergenceFailure("Parallel pipe solver failed: ${hSol.failure}"))
    }
    val qMap = linkedMapOf<String, Double>()
    val rMap = linkedMapOf<String, PipeFlowResult>()
    for (b in branches) {
      val q = flowForHeadLoss(b, hCommon)
      qMap[b.id] = q
      rMap[b.id] = (analyzePipeFlow(fluid, b, q, gravityMPerS2) as FluidResult.Ok).value
    }
    return FluidResult.Ok(ParallelPipeNetworkResult(hCommon, qMap.values.sum(), qMap, rMap))
  }

  /** Flat-plate boundary layer (Blasius laminar for `Re_x < 5×10⁵`, 1/7th-power turbulent otherwise) (F46, F48). */
  fun flatPlateBoundaryLayer(
    fluid: FluidProperties,
    freeStreamSpeedMPerS: Double,
    distanceFromLeadingEdgeM: Double,
    transitionRe: Double = 5e5,
  ): FluidResult<BoundaryLayerResult> {
    if (!freeStreamSpeedMPerS.isFinite() || freeStreamSpeedMPerS <= 0.0 || !distanceFromLeadingEdgeM.isFinite() || distanceFromLeadingEdgeM <= 0.0 || fluid.dynamicViscosityPaS <= 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive U, x, and viscosity required"))
    }
    val reX = (fluid.densityKgM3 * freeStreamSpeedMPerS * distanceFromLeadingEdgeM) / fluid.dynamicViscosityPaS
    return if (reX < transitionRe) {
      val s = sqrt(reX)
      FluidResult.Ok(
        BoundaryLayerResult(
          xM = distanceFromLeadingEdgeM, reynoldsX = reX, regime = FlowRegime.LAMINAR,
          boundaryLayerThicknessM = 5.0 * distanceFromLeadingEdgeM / s,
          displacementThicknessM = 1.7208 * distanceFromLeadingEdgeM / s,
          momentumThicknessM = 0.664 * distanceFromLeadingEdgeM / s,
          localSkinFrictionCf = 0.664 / s,
          averageSkinFrictionCfBar = 1.328 / s,
        ),
      )
    } else {
      val re02 = reX.pow(0.2)
      FluidResult.Ok(
        BoundaryLayerResult(
          xM = distanceFromLeadingEdgeM, reynoldsX = reX, regime = FlowRegime.TURBULENT,
          boundaryLayerThicknessM = 0.37 * distanceFromLeadingEdgeM / re02,
          displacementThicknessM = 0.046 * distanceFromLeadingEdgeM / re02,
          momentumThicknessM = 0.036 * distanceFromLeadingEdgeM / re02,
          localSkinFrictionCf = 0.0592 / re02,
          averageSkinFrictionCfBar = 0.074 / re02,
        ),
      )
    }
  }

  // ---------------------------------------------------------------------------
  // 4. Compressible ideal-gas flow, cavitation & open-channel flow (F67–F70, F77–F79)
  // ---------------------------------------------------------------------------

  /** 1D isentropic ideal-gas flow relations at Mach number [mach] (F23, F68). */
  fun isentropicFlow(
    mach: Double,
    gamma: Double = FluidConstants.AIR_GAMMA,
    stagnationTempK: Double? = null,
    specificGasConstantJPerKgK: Double = FluidConstants.AIR_R_SPECIFIC_J_KG_K,
  ): FluidResult<IsentropicFlowResult> {
    if (!mach.isFinite() || mach < 0.0 || !gamma.isFinite() || gamma <= 1.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Requires mach >= 0 and gamma > 1"))
    }
    val factor = 1.0 + 0.5 * (gamma - 1.0) * mach * mach
    val tRatio = 1.0 / factor
    val pRatio = tRatio.pow(gamma / (gamma - 1.0))
    val rhoRatio = tRatio.pow(1.0 / (gamma - 1.0))
    val areaRatio = if (mach == 0.0) Double.POSITIVE_INFINITY else {
      (1.0 / mach) * ((2.0 / (gamma + 1.0)) * factor).pow((gamma + 1.0) / (2.0 * (gamma - 1.0)))
    }
    val a = stagnationTempK?.let { t0 -> sqrt(gamma * specificGasConstantJPerKgK * (t0 * tRatio)) }
    val v = a?.let { mach * it }
    return FluidResult.Ok(IsentropicFlowResult(mach, gamma, tRatio, pRatio, rhoRatio, areaRatio, a, v))
  }

  /** Normal shock Rankine–Hugoniot relations across a stationary shock for upstream `M₁ >= 1` (F67–F68). */
  fun normalShock(m1: Double, gamma: Double = FluidConstants.AIR_GAMMA): FluidResult<NormalShockResult> {
    if (!m1.isFinite() || m1 < 1.0 || !gamma.isFinite() || gamma <= 1.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Normal shock requires M1 >= 1 and gamma > 1"))
    }
    val m1Sq = m1 * m1
    val gp1 = gamma + 1.0
    val gm1 = gamma - 1.0
    val m2Sq = (1.0 + 0.5 * gm1 * m1Sq) / (gamma * m1Sq - 0.5 * gm1)
    val p2p1 = 1.0 + (2.0 * gamma / gp1) * (m1Sq - 1.0)
    val rho2rho1 = (gp1 * m1Sq) / (2.0 + gm1 * m1Sq)
    val t2t1 = p2p1 / rho2rho1
    val p02p01 = ((gp1 * m1Sq) / (gm1 * m1Sq + 2.0)).pow(gamma / gm1) *
      (gp1 / (2.0 * gamma * m1Sq - gm1)).pow(1.0 / gm1)
    return FluidResult.Ok(NormalShockResult(m1, sqrt(m2Sq), p2p1, rho2rho1, t2t1, p02p01))
  }

  /** Dimensionless cavitation number `σ = (P - P_v) / (½ ρ v²)` (F70). */
  fun cavitationNumber(localPressurePa: Double, vaporPressurePa: Double, densityKgM3: Double, speedMPerS: Double): FluidResult<Double> {
    if (!localPressurePa.isFinite() || !vaporPressurePa.isFinite() || !densityKgM3.isFinite() || densityKgM3 <= 0.0 || !speedMPerS.isFinite() || speedMPerS == 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive density and non-zero speed required"))
    }
    return FluidResult.Ok((localPressurePa - vaporPressurePa) / (0.5 * densityKgM3 * speedMPerS * speedMPerS))
  }

  /** Open-channel Froude number `Fr = v / √(g y_h)` (F77–F78). */
  fun froudeNumber(velocityMPerS: Double, hydraulicDepthM: Double, gravityMPerS2: Double = FluidConstants.G0): FluidResult<Double> {
    if (!velocityMPerS.isFinite() || !hydraulicDepthM.isFinite() || hydraulicDepthM <= 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive hydraulic depth and gravity required"))
    }
    return FluidResult.Ok(abs(velocityMPerS) / sqrt(gravityMPerS2 * hydraulicDepthM))
  }

  /** Manning's uniform open-channel flow rate `Q = (1/n) A R_h^(2/3) S₀^(1/2)` (SI units) (F78). */
  fun manningFlowRate(manningN: Double, areaM2: Double, hydraulicRadiusM: Double, bedSlope: Double): FluidResult<Double> {
    if (!manningN.isFinite() || manningN <= 0.0 || !areaM2.isFinite() || areaM2 <= 0.0 ||
      !hydraulicRadiusM.isFinite() || hydraulicRadiusM <= 0.0 || !bedSlope.isFinite() || bedSlope < 0.0
    ) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive n, A, R_h and bedSlope >= 0 required"))
    }
    return FluidResult.Ok((1.0 / manningN) * areaM2 * hydraulicRadiusM.pow(2.0 / 3.0) * sqrt(bedSlope))
  }

  /** Rectangular open-channel hydraulic jump sequent depth & head loss (requires `Fr₁ > 1`) (F79). */
  fun hydraulicJumpRectangular(
    depth1M: Double,
    velocity1MPerS: Double,
    densityKgM3: Double = FluidConstants.WATER_DENSITY_20C_KG_M3,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<HydraulicJumpResult> {
    if (!depth1M.isFinite() || depth1M <= 0.0 || !velocity1MPerS.isFinite() || velocity1MPerS <= 0.0 || !densityKgM3.isFinite() || densityKgM3 <= 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive depth, velocity, and density required"))
    }
    val fr1 = velocity1MPerS / sqrt(gravityMPerS2 * depth1M)
    if (fr1 <= 1.0) {
      return FluidResult.Err(FluidFailure.ModelAssumptionViolated("Hydraulic jump requires supercritical upstream flow Fr1 > 1, got Fr1=$fr1"))
    }
    val y2 = 0.5 * depth1M * (sqrt(1.0 + 8.0 * fr1 * fr1) - 1.0)
    val q = velocity1MPerS * depth1M
    val v2 = q / y2
    val fr2 = v2 / sqrt(gravityMPerS2 * y2)
    val hLoss = ((y2 - depth1M) * (y2 - depth1M) * (y2 - depth1M)) / (4.0 * depth1M * y2)
    val powerPerM = densityKgM3 * gravityMPerS2 * q * hLoss
    return FluidResult.Ok(HydraulicJumpResult(fr1, fr2, depth1M, y2, hLoss, powerPerM))
  }
}
