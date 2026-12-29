package com.example.physics.fluids

import com.example.physics.Vec2
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3

/**
 * Typed failure taxonomy for FIELDLAB Fluid Mechanics, Potential Flow & CFD engines (EF-8).
 *
 * All quantities use coherent **SI units**:
 * - length `m`, area `m²`, volume `m³`, time `s`
 * - mass `kg`, density `kg/m³`, specific weight `N/m³`
 * - pressure/stress/modulus `Pa` (`N/m²`), force `N`
 * - velocity `m/s`, volumetric flow rate `m³/s`, mass flow rate `kg/s`
 * - dynamic viscosity `μ`: `Pa·s`, kinematic viscosity `ν = μ/ρ`: `m²/s`
 * - circulation `Γ`: `m²/s`, vorticity `ω`: `s⁻¹`, potential `φ`/stream function `ψ`: `m²/s`
 */
sealed interface FluidFailure {
  data class InvalidInput(val detail: String) : FluidFailure
  data class NonFiniteInput(val detail: String) : FluidFailure
  data class NonFiniteOutput(val detail: String) : FluidFailure
  data class ModelAssumptionViolated(val detail: String) : FluidFailure
  data class DegenerateGeometry(val detail: String) : FluidFailure
  data class IncompatibleBoundary(val detail: String) : FluidFailure
  data class SingularityEncountered(val detail: String) : FluidFailure
  data class StabilityViolation(val detail: String) : FluidFailure
  data class ConvergenceFailure(val detail: String) : FluidFailure
  data class NumericalFailure(val detail: String) : FluidFailure
}

/** Result wrapper shared across EF-8 fluid, potential-flow, and CFD APIs. */
sealed interface FluidResult<out T> {
  data class Ok<T>(val value: T) : FluidResult<T>
  data class Err(val failure: FluidFailure) : FluidResult<Nothing>
}

/** Standard SI reference constants for fluid mechanics calculations. */
object FluidConstants {
  const val G0: Double = PhysicalConstants.STANDARD_GRAVITY_G0
  const val ATM_PA: Double = PhysicalConstants.STANDARD_ATMOSPHERE_ATM
  const val WATER_DENSITY_20C_KG_M3: Double = 998.2
  const val WATER_MU_20C_PA_S: Double = 1.002e-3
  const val AIR_DENSITY_15C_KG_M3: Double = 1.225
  const val AIR_MU_15C_PA_S: Double = 1.81e-5
  const val AIR_GAMMA: Double = 1.4
  const val AIR_R_SPECIFIC_J_KG_K: Double = 287.058
}

/** Broad fluid phase / rheological classification (F1, F38–F39). */
enum class FluidPhase {
  LIQUID,
  GAS,
  SUPERCRITICAL,
}

/** Pipe or general flow regime classification based on Reynolds number (F21–F22, F44). */
enum class FlowRegime {
  LAMINAR,
  TRANSITIONAL,
  TURBULENT,
}

/** Friction-factor correlation selector for internal pipe flow. */
enum class FrictionFactorModel {
  POISEUILLE_EXACT,
  COLEBROOK_WHITE,
  SWAMEE_JAIN,
  HAALAND,
}

/** Immutable bulk thermophysical properties of a Newtonian continuum fluid (F2–F3, F35–F38). */
data class FluidProperties(
  val name: String = "fluid",
  val densityKgM3: Double,
  val dynamicViscosityPaS: Double,
  val bulkModulusPa: Double? = null,
  val vaporPressurePa: Double? = null,
  val phase: FluidPhase = FluidPhase.LIQUID,
) {
  init {
    require(densityKgM3.isFinite() && densityKgM3 > 0.0) { "densityKgM3 must be finite and > 0" }
    require(dynamicViscosityPaS.isFinite() && dynamicViscosityPaS >= 0.0) { "dynamicViscosityPaS must be >= 0" }
    if (bulkModulusPa != null) require(bulkModulusPa.isFinite() && bulkModulusPa > 0.0) { "bulkModulusPa must be > 0" }
    if (vaporPressurePa != null) require(vaporPressurePa.isFinite() && vaporPressurePa >= 0.0) { "vaporPressurePa must be >= 0" }
  }

  /** Kinematic viscosity `ν = μ / ρ` (m²/s) (F37). */
  val kinematicViscosityM2PerS: Double get() = dynamicViscosityPaS / densityKgM3

  /** Specific weight `γ = ρ g₀` (N/m³). */
  fun specificWeightNPerM3(gravityMPerS2: Double = FluidConstants.G0): Double = densityKgM3 * gravityMPerS2

  /** Specific gravity relative to water at 1000 kg/m³ (F3). */
  val specificGravity: Double get() = densityKgM3 / 1000.0

  /** Isothermal compressibility `β = 1 / K` (Pa⁻¹), if bulk modulus is known. */
  val compressibilityPerPa: Double? get() = bulkModulusPa?.let { 1.0 / it }

  companion object {
    val WATER_20C = FluidProperties("Water (20°C)", FluidConstants.WATER_DENSITY_20C_KG_M3, FluidConstants.WATER_MU_20C_PA_S, bulkModulusPa = 2.18e9, vaporPressurePa = 2339.0)
    val AIR_15C = FluidProperties("Air (15°C)", FluidConstants.AIR_DENSITY_15C_KG_M3, FluidConstants.AIR_MU_15C_PA_S, bulkModulusPa = FluidConstants.AIR_GAMMA * FluidConstants.ATM_PA, phase = FluidPhase.GAS)
  }
}

/** Hydrostatic force and center of pressure on a submerged plane surface (F5–F6). */
data class PlaneSurfaceForceResult(
  val areaM2: Double,
  val centroidDepthM: Double,
  val centroidPressurePa: Double,
  val resultantForceN: Double,
  /** Slant distance from the free-surface intersection line to the center of pressure `y_cp`. */
  val slantCenterOfPressureM: Double,
  /** Vertical depth from the free surface to the center of pressure `h_cp`. */
  val verticalCenterOfPressureDepthM: Double,
)

/** Resultant hydrostatic force on a curved surface (horizontal + vertical components). */
data class CurvedSurfaceForceResult(
  val horizontalForceN: Double,
  val verticalForceN: Double,
  val resultantForceN: Double,
  val forceAngleFromHorizontalRad: Double,
)

/** Hydraulic press mechanical advantage summary (F7–F8). */
data class HydraulicPressResult(
  val pressurePa: Double,
  val outputForceN: Double,
  val outputDisplacementM: Double,
  val forceRatio: Double,
)

/** Fluid statics free-surface slope/pressure in uniform linear acceleration or rigid-body rotation. */
data class RotatingFluidResult(
  val surfaceSlopeTanTheta: Double?,
  val surfaceHeightAtRadiusM: Double,
  val gaugePressurePa: Double,
)

/** Buoyancy and Archimedes' principle result (F11–F14). */
data class BuoyancyResult(
  val buoyantForceN: Double,
  val objectWeightN: Double,
  val apparentWeightN: Double,
  val netVerticalForceN: Double,
  val isFloatingInEquilibrium: Boolean,
  val equilibriumSubmergedFraction: Double?,
)

/** Floating-body stability assessment using metacentric height `GM = BM - BG` (F15–F16). */
data class FloatingStabilityResult(
  val bmM: Double,
  val bgM: Double,
  val metacentricHeightGmM: Double,
  val isStable: Boolean,
  val statusLabel: String,
)

/** Steady ideal-inviscid Bernoulli comparison between two streamline stations (F28–F32). */
data class BernoulliResult(
  val totalHead1M: Double,
  val totalHead2M: Double,
  val dynamicPressure1Pa: Double,
  val dynamicPressure2Pa: Double,
  val staticPressure2Pa: Double,
  val headLossM: Double,
  val isIdealInviscid: Boolean,
)

/** Control-volume steady linear momentum force result (jets, bends, nozzles). */
data class MomentumControlVolumeResult(
  val massFlowRateKgPerS: Double,
  /** Force exerted **ON the fluid** by solid walls/supports (N). */
  val forceOnFluidN: Vec3,
  /** Anchoring reaction force exerted **BY the fluid** on the bend/nozzle/vane (N). */
  val forceOnStructureN: Vec3,
)

/** Pipe flow analysis result including regime, friction factor, major/minor losses, and pressure drop (F40–F44). */
data class PipeFlowResult(
  val meanVelocityMPerS: Double,
  val reynoldsNumber: Double,
  val regime: FlowRegime,
  val frictionFactorModel: FrictionFactorModel,
  val darcyFrictionFactor: Double,
  val majorHeadLossM: Double,
  val minorHeadLossM: Double,
  val totalHeadLossM: Double,
  val pressureDropPa: Double,
  val wallShearStressPa: Double,
  val assumptionNote: String,
)

/** Specification of a single pipe branch for series/parallel network calculations. */
data class PipeSegmentSpec(
  val id: String,
  val lengthM: Double,
  val diameterM: Double,
  val roughnessM: Double = 0.0,
  val sumMinorLossK: Double = 0.0,
) {
  init {
    require(id.isNotBlank()) { "Pipe segment id must not be blank" }
    require(lengthM.isFinite() && lengthM > 0.0) { "lengthM must be > 0" }
    require(diameterM.isFinite() && diameterM > 0.0) { "diameterM must be > 0" }
    require(roughnessM.isFinite() && roughnessM >= 0.0) { "roughnessM must be >= 0" }
    require(sumMinorLossK.isFinite() && sumMinorLossK >= 0.0) { "sumMinorLossK must be >= 0" }
  }
}

/** Flow-distribution result for a parallel pipe network. */
data class ParallelPipeNetworkResult(
  val commonHeadLossM: Double,
  val totalFlowRateM3PerS: Double,
  val branchFlowRatesM3PerS: Map<String, Double>,
  val branchResults: Map<String, PipeFlowResult>,
)

/** Boundary-layer thickness and skin-friction estimates on a flat plate (F46, F48). */
data class BoundaryLayerResult(
  val xM: Double,
  val reynoldsX: Double,
  val regime: FlowRegime,
  val boundaryLayerThicknessM: Double,
  val displacementThicknessM: Double,
  val momentumThicknessM: Double,
  val localSkinFrictionCf: Double,
  val averageSkinFrictionCfBar: Double,
)

/** 1D isentropic ideal-gas compressible flow ratios at Mach [mach] (F23, F68). */
data class IsentropicFlowResult(
  val mach: Double,
  val gamma: Double,
  val tOverT0: Double,
  val pOverP0: Double,
  val rhoOverRho0: Double,
  val areaOverAStar: Double,
  val speedOfSoundMPerS: Double?,
  val velocityMPerS: Double?,
)

/** Normal shock wave Rankine–Hugoniot jump relations across a stationary shock (F67–F68). */
data class NormalShockResult(
  val m1: Double,
  val m2: Double,
  val p2OverP1: Double,
  val rho2OverRho1: Double,
  val t2OverT1: Double,
  val p02OverP01: Double,
)

/** Rectangular open-channel hydraulic jump result (F77–F79). */
data class HydraulicJumpResult(
  val froude1: Double,
  val froude2: Double,
  val depth1M: Double,
  val sequentDepth2M: Double,
  val headLossM: Double,
  val powerDissipatedPerUnitWidthWPerM: Double,
)

/** Diagnostic summary for 2D analytical potential flow evaluations (F60–F66). */
data class PotentialFlowSample2D(
  val point: Vec2,
  val potentialPhi: Double,
  val streamFunctionPsi: Double,
  val velocity: Vec2,
  val speedMPerS: Double,
  val pressurePa: Double?,
)

/** Lift and drag result for an immersed body or lifting cylinder/aerofoil (F64–F66). */
data class LiftDragResult(
  val liftForceN: Double,
  val dragForceN: Double,
  val resultantForceN: Double,
  val liftToDragRatio: Double?,
)
