package com.example.ui.fluids

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.fluids.*
import com.example.physics.mechanics.SolutionOrigin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

@Immutable data class StatesOfMatterParams(val preset: MatterSamplePreset = MatterSamplePreset.WATER_LIQUID, val shearRateSInv: Double = 50.0, val appliedStressPa: Double = 100_000.0)
@Immutable data class DensityParams(val preset: DensityMaterialPreset = DensityMaterialPreset.ALUMINUM, val massKg: Double = 2.7, val volumeM3: Double = 0.001, val stratified: Boolean = false)
@Immutable data class RelativeDensityParams(val samplePreset: DensityMaterialPreset = DensityMaterialPreset.OAK, val sampleDensityKgM3: Double = 750.0, val refPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER)
@Immutable data class PressureParams(val forceN: Double = 1_200.0, val areaM2: Double = 0.04, val referenceAtmPa: Double = FluidConstants.ATM_PA)
@Immutable data class HydrostaticParams(val layer1: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val layer1DepthM: Double = 6.0, val layer2Enabled: Boolean = true, val layer2: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL, val layer2DepthM: Double = 2.0, val queryDepthM: Double = 4.0, val gravity: GravityEnvironmentPreset = GravityEnvironmentPreset.EARTH)
@Immutable data class PressureDepthParams(val fluidA: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val fluidB: FluidSubstancePreset = FluidSubstancePreset.SEAWATER, val maxDepthM: Double = 20.0, val queryDepthM: Double = 10.0, val gravityA: GravityEnvironmentPreset = GravityEnvironmentPreset.EARTH, val gravityB: GravityEnvironmentPreset = GravityEnvironmentPreset.EARTH)
@Immutable data class PascalParams(val inputForceN: Double = 250.0, val inputAreaM2: Double = 0.01, val outputAreaM2: Double = 0.12, val inputDispM: Double = 0.20, val efficiency: Double = 1.0)
@Immutable data class HydraulicPressParams(val inputForceN: Double = 300.0, val inputAreaM2: Double = 0.008, val outputAreaM2: Double = 0.16, val strokeLengthM: Double = 0.18, val strokeCount: Int = 5, val efficiency: Double = 0.90)

@Immutable
data class FluidUiState(
  val matterParams: StatesOfMatterParams = StatesOfMatterParams(),
  val densityParams: DensityParams = DensityParams(),
  val relativeDensityParams: RelativeDensityParams = RelativeDensityParams(),
  val pressureParams: PressureParams = PressureParams(),
  val hydrostaticParams: HydrostaticParams = HydrostaticParams(),
  val pressureDepthParams: PressureDepthParams = PressureDepthParams(),
  val pascalParams: PascalParams = PascalParams(),
  val hydraulicPressParams: HydraulicPressParams = HydraulicPressParams(),
  // CI-10 (F9–F28)
  val atmosParams: AtmosphericPressureParams = AtmosphericPressureParams(),
  val manometerParams: ManometerParams = ManometerParams(),
  val buoyancyParams: BuoyancyParams = BuoyancyParams(),
  val archimedesParams: ArchimedesParams = ArchimedesParams(),
  val floatingSinkingParams: FloatingSinkingParams = FloatingSinkingParams(),
  val apparentWeightParams: ApparentWeightParams = ApparentWeightParams(),
  val centreOfBuoyancyParams: CentreOfBuoyancyParams = CentreOfBuoyancyParams(),
  val floatingStabilityParams: FloatingStabilityParams = FloatingStabilityParams(),
  val streamlinesParams: StreamlinesParams = StreamlinesParams(),
  val pathlinesParams: PathlinesParams = PathlinesParams(),
  val streaklinesParams: StreaklinesParams = StreaklinesParams(),
  val steadyUnsteadyParams: SteadyUnsteadyParams = SteadyUnsteadyParams(),
  val laminarFlowParams: LaminarFlowParams = LaminarFlowParams(),
  val turbulentFlowParams: TurbulentFlowParams = TurbulentFlowParams(),
  val compressibleFlowParams: CompressibleFlowParams = CompressibleFlowParams(),
  val incompressibleFlowParams: IncompressibleFlowParams = IncompressibleFlowParams(),
  val continuityParams: ContinuityParams = ContinuityParams(),
  val volumeFlowRateParams: VolumeFlowRateParams = VolumeFlowRateParams(),
  val massFlowRateParams: MassFlowRateParams = MassFlowRateParams(),
  val bernoulliParams: BernoulliParams = BernoulliParams(),
  // CI-11 (F29–F48)
  val venturiParams: VenturiParams = VenturiParams(),
  val torricelliParams: TorricelliParams = TorricelliParams(),
  val dynamicPressureParams: DynamicPressureParams = DynamicPressureParams(),
  val pitotParams: PitotTubeParams = PitotTubeParams(),
  val eulerParams: EulerEquationParams = EulerEquationParams(),
  val navierStokesParams: NavierStokesParams = NavierStokesParams(),
  val viscosityParams: ViscosityCouetteParams = ViscosityCouetteParams(),
  val dynamicViscosityParams: DynamicViscosityParams = DynamicViscosityParams(),
  val kinematicViscosityParams: KinematicViscosityParams = KinematicViscosityParams(),
  val newtonianParams: NewtonianFluidParams = NewtonianFluidParams(),
  val nonNewtonianParams: NonNewtonianFluidParams = NonNewtonianFluidParams(),
  val poiseuilleParams: PoiseuilleLawParams = PoiseuilleLawParams(),
  val hagenPoiseuilleParams: HagenPoiseuilleParams = HagenPoiseuilleParams(),
  val stokesParams: StokesLawParams = StokesLawParams(),
  val terminalVelocityParams: TerminalVelocityParams = TerminalVelocityParams(),
  val reynoldsParams: ReynoldsNumberParams = ReynoldsNumberParams(),
  val dragParams: DragCoefficientParams = DragCoefficientParams(),
  val boundaryLayerParams: BoundaryLayerParams = BoundaryLayerParams(),
  val flowSeparationParams: FlowSeparationParams = FlowSeparationParams(),
  val skinFrictionParams: SkinFrictionParams = SkinFrictionParams(),
  // CI-12 (F49–F68)
  val turbulenceVorticesParams: TurbulenceVorticesParams = TurbulenceVorticesParams(),
  val surfaceTensionParams: SurfaceTensionParams = SurfaceTensionParams(),
  val surfaceEnergyParams: SurfaceEnergyParams = SurfaceEnergyParams(),
  val cohesionAdhesionParams: CohesionAdhesionParams = CohesionAdhesionParams(),
  val contactAngleParams: ContactAngleParams = ContactAngleParams(),
  val capillaryRiseParams: CapillaryRiseParams = CapillaryRiseParams(),
  val meniscusParams: MeniscusParams = MeniscusParams(),
  val liquidDropParams: LiquidDropPressureParams = LiquidDropPressureParams(),
  val soapBubbleParams: SoapBubblePressureParams = SoapBubblePressureParams(),
  val soapFilmParams: SoapFilmParams = SoapFilmParams(),
  val capillaryTubesParams: CapillaryTubesParams = CapillaryTubesParams(),
  val vorticityParams: VorticityParams = VorticityParams(),
  val circulationParams: CirculationParams = CirculationParams(),
  val rotationalCompParams: RotationalCompParams = RotationalCompParams(),
  val potentialFlowParams: PotentialFlowParams = PotentialFlowParams(),
  val liftDragParams: LiftDragParams = LiftDragParams(),
  val magnusParams: MagnusParams = MagnusParams(),
  val aerofoilParams: AerofoilParams = AerofoilParams(),
  val shockWaveParams: ShockWaveParams = ShockWaveParams(),
  val supersonicParams: SupersonicParams = SupersonicParams(),
  // CI-13 (F69–F79)
  val hypersonicParams: HypersonicParams = HypersonicParams(),
  val cavitationParams: CavitationParams = CavitationParams(),
  val instabilityParams: FluidInstabilityParams = FluidInstabilityParams(),
  val rayleighTaylorParams: RayleighTaylorParams = RayleighTaylorParams(),
  val kelvinHelmholtzParams: KelvinHelmholtzParams = KelvinHelmholtzParams(),
  val cfdCavityParams: CfdCavityParams = CfdCavityParams(),
  val multiphaseParams: MultiphaseParams = MultiphaseParams(),
  val fsiParams: FsiParams = FsiParams(),
  val shallowWaterParams: ShallowWaterParams = ShallowWaterParams(),
  val openChannelParams: OpenChannelParams = OpenChannelParams(),
  val hydraulicJumpParams: HydraulicJumpParams = HydraulicJumpParams(),
  val playbackPhase: Double = 0.65,
)

sealed interface FluidVisualPayload {
  data class StatesOfMatter(val eval: StatesOfMatterEval) : FluidVisualPayload
  data class Density(val eval: DensityEval) : FluidVisualPayload
  data class RelativeDensity(val eval: RelativeDensityEval) : FluidVisualPayload
  data class Pressure(val eval: PressureEval) : FluidVisualPayload
  data class Hydrostatic(val eval: HydrostaticEval, val phase: Double) : FluidVisualPayload
  data class PressureDepth(val eval: PressureDepthComparisonEval) : FluidVisualPayload
  data class Pascal(val eval: PascalLawEval, val phase: Double) : FluidVisualPayload
  data class HydraulicPress(val eval: HydraulicPressEval, val phase: Double) : FluidVisualPayload
  // CI-10 (F9–F28)
  data class AtmosphericPressure(val eval: AtmosphericPressureEval) : FluidVisualPayload
  data class Manometer(val eval: ManometerEval) : FluidVisualPayload
  data class Buoyancy(val eval: BuoyancyEval) : FluidVisualPayload
  data class Archimedes(val eval: ArchimedesEval) : FluidVisualPayload
  data class FloatingSinking(val eval: FloatingSinkingEval) : FluidVisualPayload
  data class ApparentWeight(val eval: ApparentWeightEval) : FluidVisualPayload
  data class CentreOfBuoyancy(val eval: CentreOfBuoyancyEval) : FluidVisualPayload
  data class FloatingStability(val eval: FloatingStabilityEval) : FluidVisualPayload
  data class Streamlines(val eval: StreamlinesEval) : FluidVisualPayload
  data class Pathlines(val eval: PathlinesEval) : FluidVisualPayload
  data class Streaklines(val eval: StreaklinesEval) : FluidVisualPayload
  data class SteadyUnsteady(val eval: SteadyUnsteadyEval) : FluidVisualPayload
  data class LaminarFlow(val eval: LaminarFlowEval) : FluidVisualPayload
  data class TurbulentFlow(val eval: TurbulentFlowEval) : FluidVisualPayload
  data class CompressibleFlow(val eval: CompressibleFlowEval) : FluidVisualPayload
  data class IncompressibleFlow(val eval: IncompressibleFlowEval) : FluidVisualPayload
  data class Continuity(val eval: ContinuityEval) : FluidVisualPayload
  data class VolumeFlowRate(val eval: VolumeFlowRateEval) : FluidVisualPayload
  data class MassFlowRate(val eval: MassFlowRateEval) : FluidVisualPayload
  data class Bernoulli(val eval: BernoulliEval) : FluidVisualPayload
  // CI-11 (F29–F48)
  data class Venturi(val eval: VenturiEval) : FluidVisualPayload
  data class Torricelli(val eval: TorricelliEval) : FluidVisualPayload
  data class DynamicPressure(val eval: DynamicPressureEval) : FluidVisualPayload
  data class PitotTube(val eval: PitotTubeEval) : FluidVisualPayload
  data class EulerEquation(val eval: EulerEquationEval) : FluidVisualPayload
  data class NavierStokes(val eval: NavierStokesEval) : FluidVisualPayload
  data class ViscosityCouette(val eval: ViscosityCouetteEval, val phase: Double) : FluidVisualPayload
  data class DynamicViscosity(val eval: DynamicViscosityEval) : FluidVisualPayload
  data class KinematicViscosity(val eval: KinematicViscosityEval) : FluidVisualPayload
  data class NewtonianFluid(val eval: NewtonianFluidEval) : FluidVisualPayload
  data class NonNewtonianFluid(val eval: NonNewtonianFluidEval) : FluidVisualPayload
  data class PoiseuilleLaw(val eval: PoiseuilleLawEval) : FluidVisualPayload
  data class HagenPoiseuille(val eval: HagenPoiseuilleEval) : FluidVisualPayload
  data class StokesLaw(val eval: StokesLawEval) : FluidVisualPayload
  data class TerminalVelocity(val eval: TerminalVelocityEval) : FluidVisualPayload
  data class ReynoldsNumber(val eval: ReynoldsNumberEval) : FluidVisualPayload
  data class DragCoefficient(val eval: DragCoefficientEval) : FluidVisualPayload
  data class BoundaryLayer(val eval: BoundaryLayerEval) : FluidVisualPayload
  data class FlowSeparation(val eval: FlowSeparationEval, val phase: Double) : FluidVisualPayload
  data class SkinFriction(val eval: SkinFrictionEval) : FluidVisualPayload
  // CI-12 (F49–F68)
  data class TurbulenceVortices(val eval: TurbulenceVorticesEval) : FluidVisualPayload
  data class SurfaceTension(val eval: SurfaceTensionEval) : FluidVisualPayload
  data class SurfaceEnergy(val eval: SurfaceEnergyEval) : FluidVisualPayload
  data class CohesionAdhesion(val eval: CohesionAdhesionEval) : FluidVisualPayload
  data class ContactAngle(val eval: ContactAngleEval) : FluidVisualPayload
  data class CapillaryRise(val eval: CapillaryRiseEval) : FluidVisualPayload
  data class Meniscus(val eval: MeniscusEval) : FluidVisualPayload
  data class LaplacePressure(val eval: LaplacePressureEval) : FluidVisualPayload
  data class SoapFilm(val eval: SoapFilmEval) : FluidVisualPayload
  data class CapillaryComparison(val eval: CapillaryComparisonEval) : FluidVisualPayload
  data class Vorticity(val eval: VorticityEval) : FluidVisualPayload
  data class Circulation(val eval: CirculationEval) : FluidVisualPayload
  data class RotationalComparison(val eval: RotationalComparisonEval) : FluidVisualPayload
  data class PotentialFlow(val eval: PotentialFlowEval) : FluidVisualPayload
  data class LiftDrag(val eval: LiftDragEval) : FluidVisualPayload
  data class Magnus(val eval: MagnusEval) : FluidVisualPayload
  data class Aerofoil(val eval: AerofoilEval) : FluidVisualPayload
  data class NormalShock(val eval: NormalShockEval) : FluidVisualPayload
  data class SupersonicFlow(val eval: SupersonicFlowEval) : FluidVisualPayload
  // CI-13 (F69–F79)
  data class HypersonicFlow(val eval: HypersonicFlowEval) : FluidVisualPayload
  data class Cavitation(val eval: CavitationEval) : FluidVisualPayload
  data class FluidInstability(val eval: FluidInstabilityEval) : FluidVisualPayload
  data class RayleighTaylor(val eval: RayleighTaylorEval) : FluidVisualPayload
  data class KelvinHelmholtz(val eval: KelvinHelmholtzEval) : FluidVisualPayload
  data class CfdCavity(val eval: CfdCavityEval) : FluidVisualPayload
  data class MultiphaseFlow(val eval: MultiphaseFlowEval) : FluidVisualPayload
  data class Fsi(val eval: FsiEval) : FluidVisualPayload
  data class ShallowWater(val eval: ShallowWaterEval) : FluidVisualPayload
  data class OpenChannel(val eval: OpenChannelEval) : FluidVisualPayload
  data class HydraulicJump(val eval: HydraulicJumpEval) : FluidVisualPayload
}

@Immutable
data class FluidDisplaySnapshot(
  val payload: FluidVisualPayload? = null,
  val formattedMetrics: List<Triple<String, String, String>> = emptyList(),
  val regimeLabel: String = "READY",
  val interpretation: String = "",
  val edgeNote: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val errorMessage: String? = null,
)

/**
 * ViewModel driving Branch `F`, `F1–F79` via the pure Kotlin/JVM fluid facades.
 */
class FluidViewModel : ViewModel() {

  private val _uiState = MutableStateFlow(FluidUiState())
  val uiState: StateFlow<FluidUiState> = _uiState.asStateFlow()

  private fun err(msg: String) = FluidDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  private fun fmt(v: Double): String = when {
    !v.isFinite() -> "—"
    v == 0.0 -> "0"
    kotlin.math.abs(v) >= 1e5 || kotlin.math.abs(v) < 1e-2 -> String.format(Locale.US, "%.2e", v)
    kotlin.math.abs(v) >= 100.0 -> String.format(Locale.US, "%.1f", v)
    else -> String.format(Locale.US, "%.3f", v)
  }

  fun evaluate(mode: FluidMode, s: FluidUiState): FluidDisplaySnapshot = when (mode) {
    FluidMode.STATES_OF_MATTER -> {
      val p = s.matterParams
      when (val r = FluidFundamentalsFacade.evaluateStatesOfMatter(p.preset, p.shearRateSInv, p.appliedStressPa)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.StatesOfMatter(e),
            formattedMetrics = listOf(
              Triple("Phase", e.preset.phaseLabel, ""),
              Triple("Compressibility β", fmt(e.compressibilityPerPa), "Pa⁻¹"),
              Triple("ΔV/V at 1 MPa", String.format(Locale.US, "%.4f", e.comparisonCompressionPctAt1MPa), "%"),
              Triple(if (e.preset.isFluid) "Shear stress τ" else "Elastic strain γ", if (e.preset.isFluid) fmt(e.fluidShearStressPa) else fmt(e.solidShearStrain), if (e.preset.isFluid) "Pa" else ""),
            ),
            regimeLabel = if (e.preset.isFluid) "FLOWS UNDER SHEAR" else "ELASTIC SOLID",
            interpretation = e.preset.intermolecularNote,
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.DENSITY -> {
      val p = s.densityParams
      when (val r = FluidFundamentalsFacade.evaluateDensity(p.massKg, p.volumeM3, p.stratified)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Density(e),
            formattedMetrics = listOf(
              Triple("Density ρ", fmt(e.densityKgM3), "kg/m³"),
              Triple("In g/cm³", fmt(e.densityGPerCm3), "g/cm³"),
              Triple("In lb/ft³", fmt(e.densityLbPerFt3), "lb/ft³"),
              Triple("Specific wt γ", fmt(e.specificWeightNPerM3), "N/m³"),
            ),
            regimeLabel = if (e.stratified) "STRATIFIED" else "UNIFORM",
            interpretation = "Density is an intensive property (m/V) unchanged by scaling mass and volume proportionally.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.RELATIVE_DENSITY -> {
      val p = s.relativeDensityParams
      when (val r = FluidFundamentalsFacade.evaluateRelativeDensity(p.sampleDensityKgM3, p.refPreset.properties.densityKgM3, p.samplePreset.label, p.refPreset.label)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.RelativeDensity(e),
            formattedMetrics = listOf(
              Triple("Relative density", String.format(Locale.US, "%.3f", e.relativeDensity), ""),
              Triple("Sample ρ", fmt(e.sampleDensityKgM3), "kg/m³"),
              Triple("Ref. ρ", fmt(e.referenceDensityKgM3), "kg/m³"),
              Triple("Buoyancy", if (e.floatsInReference) "FLOATS (${String.format(Locale.US, "%.0f", (e.submergedFractionIfFloating ?: 0.0) * 100)}%)" else "SINKS", ""),
            ),
            regimeLabel = if (e.floatsInReference) "RD < 1 (FLOATS)" else "RD ≥ 1 (SINKS)",
            interpretation = "Comparing ρ against ${e.referenceLabel} yields a dimensionless ratio predicting flotation.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.PRESSURE -> {
      val p = s.pressureParams
      when (val r = FluidFundamentalsFacade.evaluatePressure(p.forceN, p.areaM2, p.referenceAtmPa)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Pressure(e),
            formattedMetrics = listOf(
              Triple("Gauge P", fmt(e.pressureKPa), "kPa"),
              Triple("Absolute P", fmt(e.absolutePressurePa / 1000.0), "kPa"),
              Triple("In bar / atm", "${fmt(e.pressureBar)} / ${fmt(e.pressureAtm)}", ""),
              Triple("In psi", fmt(e.pressurePsi), "psi"),
            ),
            regimeLabel = "P = F / A",
            interpretation = "Concentrating the same normal force over a smaller area raises pressure hyperbolically (1/A).",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.HYDROSTATIC_PRESSURE -> {
      val p = s.hydrostaticParams
      val l1 = if (p.layer2Enabled) p.layer2 else p.layer1
      val d1 = if (p.layer2Enabled) p.layer2DepthM else p.layer1DepthM
      val l2 = if (p.layer2Enabled) p.layer1 else null
      val d2 = if (p.layer2Enabled) p.layer1DepthM else 0.0
      when (val r = FluidFundamentalsFacade.evaluateHydrostaticPressure(l1, d1, p.queryDepthM, FluidConstants.ATM_PA, p.gravity.gravityMPerS2, l2, d2)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Hydrostatic(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Query depth h", String.format(Locale.US, "%.2f", e.queryDepthM), "m"),
              Triple("Gauge ρgh", fmt(e.gaugePressureAtQueryPa / 1000.0), "kPa"),
              Triple("Absolute P", fmt(e.absolutePressureAtQueryPa / 1000.0), "kPa"),
              Triple("Gravity g", String.format(Locale.US, "%.2f", e.gravityMPerS2), "m/s²"),
            ),
            regimeLabel = if (e.layers.size > 1) "${e.layers.size}-LAYER STATIC" else "SINGLE FLUID",
            interpretation = "Static fluid pressure increases piecewise-linearly with depth independent of container width.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.PRESSURE_DEPTH -> {
      val p = s.pressureDepthParams
      when (val r = FluidFundamentalsFacade.evaluatePressureWithDepth(p.fluidA, p.fluidB, p.maxDepthM, p.queryDepthM, p.gravityA.gravityMPerS2, p.gravityB.gravityMPerS2)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.PressureDepth(e),
            formattedMetrics = listOf(
              Triple("${e.primaryLabel} ΔP", fmt(e.primary.gaugePressureAtQueryPa / 1000.0), "kPa"),
              Triple("${e.secondaryLabel} ΔP", fmt(e.secondary.gaugePressureAtQueryPa / 1000.0), "kPa"),
              Triple("Difference", fmt(e.gaugeDiffAtQueryPa / 1000.0), "kPa"),
              Triple("Ratio B / A", String.format(Locale.US, "%.2f", e.ratioAtQuery), "×"),
            ),
            regimeLabel = "DEPTH COMPARE",
            interpretation = "Steeper P(h) slope corresponds directly to higher ρ·g product.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.PASCALS_LAW -> {
      val p = s.pascalParams
      when (val r = FluidFundamentalsFacade.evaluatePascalLaw(p.inputForceN, p.inputAreaM2, p.outputAreaM2, p.inputDispM, p.efficiency)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Pascal(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Transmitted ΔP", fmt(e.transmittedPressurePa / 1000.0), "kPa"),
              Triple("Output F₂", fmt(e.actualOutputForceN), "N"),
              Triple("IMA (A₂/A₁)", String.format(Locale.US, "%.2f", e.idealMechanicalAdvantage), "×"),
              Triple("Output d₂", fmt(e.outputDisplacementM * 100.0), "cm"),
            ),
            regimeLabel = "UNIFORM ΔP",
            interpretation = "Displaced volume is conserved (ΔV = ${fmt(e.displacedVolumeM3 * 1e3)} L); err = ${String.format(Locale.US, "%.1e", e.volumeConservationErrorM3)} m³.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.HYDRAULIC_PRESS -> {
      val p = s.hydraulicPressParams
      when (val r = FluidFundamentalsFacade.evaluateHydraulicPress(p.inputForceN, p.inputAreaM2, p.outputAreaM2, p.strokeLengthM, p.strokeCount, p.efficiency)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.HydraulicPress(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Output F₂", fmt(e.base.actualOutputForceN), "N"),
              Triple("AMA / IMA", "${String.format(Locale.US, "%.1f", e.actualMechanicalAdvantage)} / ${String.format(Locale.US, "%.1f", e.base.idealMechanicalAdvantage)}", "×"),
              Triple("Total lift (${e.strokeCount}×)", String.format(Locale.US, "%.2f", e.cumulativeOutputLiftM * 100.0), "cm"),
              Triple("W_out / W_in", "${fmt(e.totalUsefulOutputWorkJ)} / ${fmt(e.totalInputWorkJ)}", "J"),
            ),
            regimeLabel = if (e.base.efficiency >= 0.999) "IDEAL PRESS" else "η = ${(e.base.efficiency * 100).toInt()}%",
            interpretation = "Loss energy (${fmt(e.energyLossJ)} J) reflects friction/compressibility; hydraulic presses never create free work.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    else -> FluidCi10Evaluator.evaluate(mode, s)
  }

  fun updateMatter(t: (StatesOfMatterParams) -> StatesOfMatterParams) = _uiState.update { it.copy(matterParams = t(it.matterParams)) }
  fun updateDensity(t: (DensityParams) -> DensityParams) = _uiState.update { it.copy(densityParams = t(it.densityParams)) }
  fun updateRelativeDensity(t: (RelativeDensityParams) -> RelativeDensityParams) = _uiState.update { it.copy(relativeDensityParams = t(it.relativeDensityParams)) }
  fun updatePressure(t: (PressureParams) -> PressureParams) = _uiState.update { it.copy(pressureParams = t(it.pressureParams)) }
  fun updateHydrostatic(t: (HydrostaticParams) -> HydrostaticParams) = _uiState.update { it.copy(hydrostaticParams = t(it.hydrostaticParams)) }
  fun updatePressureDepth(t: (PressureDepthParams) -> PressureDepthParams) = _uiState.update { it.copy(pressureDepthParams = t(it.pressureDepthParams)) }
  fun updatePascal(t: (PascalParams) -> PascalParams) = _uiState.update { it.copy(pascalParams = t(it.pascalParams)) }
  fun updateHydraulicPress(t: (HydraulicPressParams) -> HydraulicPressParams) = _uiState.update { it.copy(hydraulicPressParams = t(it.hydraulicPressParams)) }
  // CI-10 updaters
  fun updateAtmos(t: (AtmosphericPressureParams) -> AtmosphericPressureParams) = _uiState.update { it.copy(atmosParams = t(it.atmosParams)) }
  fun updateManometer(t: (ManometerParams) -> ManometerParams) = _uiState.update { it.copy(manometerParams = t(it.manometerParams)) }
  fun updateBuoyancy(t: (BuoyancyParams) -> BuoyancyParams) = _uiState.update { it.copy(buoyancyParams = t(it.buoyancyParams)) }
  fun updateArchimedes(t: (ArchimedesParams) -> ArchimedesParams) = _uiState.update { it.copy(archimedesParams = t(it.archimedesParams)) }
  fun updateFloatingSinking(t: (FloatingSinkingParams) -> FloatingSinkingParams) = _uiState.update { it.copy(floatingSinkingParams = t(it.floatingSinkingParams)) }
  fun updateApparentWeight(t: (ApparentWeightParams) -> ApparentWeightParams) = _uiState.update { it.copy(apparentWeightParams = t(it.apparentWeightParams)) }
  fun updateCentreOfBuoyancy(t: (CentreOfBuoyancyParams) -> CentreOfBuoyancyParams) = _uiState.update { it.copy(centreOfBuoyancyParams = t(it.centreOfBuoyancyParams)) }
  fun updateFloatingStability(t: (FloatingStabilityParams) -> FloatingStabilityParams) = _uiState.update { it.copy(floatingStabilityParams = t(it.floatingStabilityParams)) }
  fun updateStreamlines(t: (StreamlinesParams) -> StreamlinesParams) = _uiState.update { it.copy(streamlinesParams = t(it.streamlinesParams)) }
  fun updatePathlines(t: (PathlinesParams) -> PathlinesParams) = _uiState.update { it.copy(pathlinesParams = t(it.pathlinesParams)) }
  fun updateStreaklines(t: (StreaklinesParams) -> StreaklinesParams) = _uiState.update { it.copy(streaklinesParams = t(it.streaklinesParams)) }
  fun updateSteadyUnsteady(t: (SteadyUnsteadyParams) -> SteadyUnsteadyParams) = _uiState.update { it.copy(steadyUnsteadyParams = t(it.steadyUnsteadyParams)) }
  fun updateLaminarFlow(t: (LaminarFlowParams) -> LaminarFlowParams) = _uiState.update { it.copy(laminarFlowParams = t(it.laminarFlowParams)) }
  fun updateTurbulentFlow(t: (TurbulentFlowParams) -> TurbulentFlowParams) = _uiState.update { it.copy(turbulentFlowParams = t(it.turbulentFlowParams)) }
  fun updateCompressibleFlow(t: (CompressibleFlowParams) -> CompressibleFlowParams) = _uiState.update { it.copy(compressibleFlowParams = t(it.compressibleFlowParams)) }
  fun updateIncompressibleFlow(t: (IncompressibleFlowParams) -> IncompressibleFlowParams) = _uiState.update { it.copy(incompressibleFlowParams = t(it.incompressibleFlowParams)) }
  fun updateContinuity(t: (ContinuityParams) -> ContinuityParams) = _uiState.update { it.copy(continuityParams = t(it.continuityParams)) }
  fun updateVolumeFlowRate(t: (VolumeFlowRateParams) -> VolumeFlowRateParams) = _uiState.update { it.copy(volumeFlowRateParams = t(it.volumeFlowRateParams)) }
  fun updateMassFlowRate(t: (MassFlowRateParams) -> MassFlowRateParams) = _uiState.update { it.copy(massFlowRateParams = t(it.massFlowRateParams)) }
  fun updateBernoulli(t: (BernoulliParams) -> BernoulliParams) = _uiState.update { it.copy(bernoulliParams = t(it.bernoulliParams)) }
  // CI-11 updaters
  fun updateVenturi(t: (VenturiParams) -> VenturiParams) = _uiState.update { it.copy(venturiParams = t(it.venturiParams)) }
  fun updateTorricelli(t: (TorricelliParams) -> TorricelliParams) = _uiState.update { it.copy(torricelliParams = t(it.torricelliParams)) }
  fun updateDynamicPressure(t: (DynamicPressureParams) -> DynamicPressureParams) = _uiState.update { it.copy(dynamicPressureParams = t(it.dynamicPressureParams)) }
  fun updatePitot(t: (PitotTubeParams) -> PitotTubeParams) = _uiState.update { it.copy(pitotParams = t(it.pitotParams)) }
  fun updateEuler(t: (EulerEquationParams) -> EulerEquationParams) = _uiState.update { it.copy(eulerParams = t(it.eulerParams)) }
  fun updateNavierStokes(t: (NavierStokesParams) -> NavierStokesParams) = _uiState.update { it.copy(navierStokesParams = t(it.navierStokesParams)) }
  fun updateViscosity(t: (ViscosityCouetteParams) -> ViscosityCouetteParams) = _uiState.update { it.copy(viscosityParams = t(it.viscosityParams)) }
  fun updateDynamicViscosity(t: (DynamicViscosityParams) -> DynamicViscosityParams) = _uiState.update { it.copy(dynamicViscosityParams = t(it.dynamicViscosityParams)) }
  fun updateKinematicViscosity(t: (KinematicViscosityParams) -> KinematicViscosityParams) = _uiState.update { it.copy(kinematicViscosityParams = t(it.kinematicViscosityParams)) }
  fun updateNewtonian(t: (NewtonianFluidParams) -> NewtonianFluidParams) = _uiState.update { it.copy(newtonianParams = t(it.newtonianParams)) }
  fun updateNonNewtonian(t: (NonNewtonianFluidParams) -> NonNewtonianFluidParams) = _uiState.update { it.copy(nonNewtonianParams = t(it.nonNewtonianParams)) }
  fun updatePoiseuille(t: (PoiseuilleLawParams) -> PoiseuilleLawParams) = _uiState.update { it.copy(poiseuilleParams = t(it.poiseuilleParams)) }
  fun updateHagenPoiseuille(t: (HagenPoiseuilleParams) -> HagenPoiseuilleParams) = _uiState.update { it.copy(hagenPoiseuilleParams = t(it.hagenPoiseuilleParams)) }
  fun updateStokes(t: (StokesLawParams) -> StokesLawParams) = _uiState.update { it.copy(stokesParams = t(it.stokesParams)) }
  fun updateTerminalVelocity(t: (TerminalVelocityParams) -> TerminalVelocityParams) = _uiState.update { it.copy(terminalVelocityParams = t(it.terminalVelocityParams)) }
  fun updateReynolds(t: (ReynoldsNumberParams) -> ReynoldsNumberParams) = _uiState.update { it.copy(reynoldsParams = t(it.reynoldsParams)) }
  fun updateDrag(t: (DragCoefficientParams) -> DragCoefficientParams) = _uiState.update { it.copy(dragParams = t(it.dragParams)) }
  fun updateBoundaryLayer(t: (BoundaryLayerParams) -> BoundaryLayerParams) = _uiState.update { it.copy(boundaryLayerParams = t(it.boundaryLayerParams)) }
  fun updateFlowSeparation(t: (FlowSeparationParams) -> FlowSeparationParams) = _uiState.update { it.copy(flowSeparationParams = t(it.flowSeparationParams)) }
  fun updateSkinFriction(t: (SkinFrictionParams) -> SkinFrictionParams) = _uiState.update { it.copy(skinFrictionParams = t(it.skinFrictionParams)) }
  // CI-12 updaters (F49–F68)
  fun updateTurbulenceVortices(t: (TurbulenceVorticesParams) -> TurbulenceVorticesParams) = _uiState.update { it.copy(turbulenceVorticesParams = t(it.turbulenceVorticesParams)) }
  fun updateSurfaceTension(t: (SurfaceTensionParams) -> SurfaceTensionParams) = _uiState.update { it.copy(surfaceTensionParams = t(it.surfaceTensionParams)) }
  fun updateSurfaceEnergy(t: (SurfaceEnergyParams) -> SurfaceEnergyParams) = _uiState.update { it.copy(surfaceEnergyParams = t(it.surfaceEnergyParams)) }
  fun updateCohesionAdhesion(t: (CohesionAdhesionParams) -> CohesionAdhesionParams) = _uiState.update { it.copy(cohesionAdhesionParams = t(it.cohesionAdhesionParams)) }
  fun updateContactAngle(t: (ContactAngleParams) -> ContactAngleParams) = _uiState.update { it.copy(contactAngleParams = t(it.contactAngleParams)) }
  fun updateCapillaryRise(t: (CapillaryRiseParams) -> CapillaryRiseParams) = _uiState.update { it.copy(capillaryRiseParams = t(it.capillaryRiseParams)) }
  fun updateMeniscus(t: (MeniscusParams) -> MeniscusParams) = _uiState.update { it.copy(meniscusParams = t(it.meniscusParams)) }
  fun updateLiquidDrop(t: (LiquidDropPressureParams) -> LiquidDropPressureParams) = _uiState.update { it.copy(liquidDropParams = t(it.liquidDropParams)) }
  fun updateSoapBubble(t: (SoapBubblePressureParams) -> SoapBubblePressureParams) = _uiState.update { it.copy(soapBubbleParams = t(it.soapBubbleParams)) }
  fun updateSoapFilm(t: (SoapFilmParams) -> SoapFilmParams) = _uiState.update { it.copy(soapFilmParams = t(it.soapFilmParams)) }
  fun updateCapillaryTubes(t: (CapillaryTubesParams) -> CapillaryTubesParams) = _uiState.update { it.copy(capillaryTubesParams = t(it.capillaryTubesParams)) }
  fun updateVorticity(t: (VorticityParams) -> VorticityParams) = _uiState.update { it.copy(vorticityParams = t(it.vorticityParams)) }
  fun updateCirculation(t: (CirculationParams) -> CirculationParams) = _uiState.update { it.copy(circulationParams = t(it.circulationParams)) }
  fun updateRotationalComp(t: (RotationalCompParams) -> RotationalCompParams) = _uiState.update { it.copy(rotationalCompParams = t(it.rotationalCompParams)) }
  fun updatePotentialFlow(t: (PotentialFlowParams) -> PotentialFlowParams) = _uiState.update { it.copy(potentialFlowParams = t(it.potentialFlowParams)) }
  fun updateLiftDrag(t: (LiftDragParams) -> LiftDragParams) = _uiState.update { it.copy(liftDragParams = t(it.liftDragParams)) }
  fun updateMagnus(t: (MagnusParams) -> MagnusParams) = _uiState.update { it.copy(magnusParams = t(it.magnusParams)) }
  fun updateAerofoil(t: (AerofoilParams) -> AerofoilParams) = _uiState.update { it.copy(aerofoilParams = t(it.aerofoilParams)) }
  fun updateShockWave(t: (ShockWaveParams) -> ShockWaveParams) = _uiState.update { it.copy(shockWaveParams = t(it.shockWaveParams)) }
  fun updateSupersonic(t: (SupersonicParams) -> SupersonicParams) = _uiState.update { it.copy(supersonicParams = t(it.supersonicParams)) }
  // CI-13 updaters (F69–F79)
  fun updateHypersonic(t: (HypersonicParams) -> HypersonicParams) = _uiState.update { it.copy(hypersonicParams = t(it.hypersonicParams)) }
  fun updateCavitation(t: (CavitationParams) -> CavitationParams) = _uiState.update { it.copy(cavitationParams = t(it.cavitationParams)) }
  fun updateInstability(t: (FluidInstabilityParams) -> FluidInstabilityParams) = _uiState.update { it.copy(instabilityParams = t(it.instabilityParams)) }
  fun updateRayleighTaylor(t: (RayleighTaylorParams) -> RayleighTaylorParams) = _uiState.update { it.copy(rayleighTaylorParams = t(it.rayleighTaylorParams)) }
  fun updateKelvinHelmholtz(t: (KelvinHelmholtzParams) -> KelvinHelmholtzParams) = _uiState.update { it.copy(kelvinHelmholtzParams = t(it.kelvinHelmholtzParams)) }
  fun updateCfdCavity(t: (CfdCavityParams) -> CfdCavityParams) = _uiState.update { it.copy(cfdCavityParams = t(it.cfdCavityParams)) }
  fun updateMultiphase(t: (MultiphaseParams) -> MultiphaseParams) = _uiState.update { it.copy(multiphaseParams = t(it.multiphaseParams)) }
  fun updateFsi(t: (FsiParams) -> FsiParams) = _uiState.update { it.copy(fsiParams = t(it.fsiParams)) }
  fun updateShallowWater(t: (ShallowWaterParams) -> ShallowWaterParams) = _uiState.update { it.copy(shallowWaterParams = t(it.shallowWaterParams)) }
  fun updateOpenChannel(t: (OpenChannelParams) -> OpenChannelParams) = _uiState.update { it.copy(openChannelParams = t(it.openChannelParams)) }
  fun updateHydraulicJump(t: (HydraulicJumpParams) -> HydraulicJumpParams) = _uiState.update { it.copy(hydraulicJumpParams = t(it.hydraulicJumpParams)) }
  fun setPlaybackPhase(phase: Double) = _uiState.update { it.copy(playbackPhase = phase.coerceIn(0.0, 1.0)) }

  fun resetMode(mode: FluidMode) {
    val d = FluidUiState()
    _uiState.update { s ->
      when (mode) {
        FluidMode.STATES_OF_MATTER -> s.copy(matterParams = d.matterParams)
        FluidMode.DENSITY -> s.copy(densityParams = d.densityParams)
        FluidMode.RELATIVE_DENSITY -> s.copy(relativeDensityParams = d.relativeDensityParams)
        FluidMode.PRESSURE -> s.copy(pressureParams = d.pressureParams)
        FluidMode.HYDROSTATIC_PRESSURE -> s.copy(hydrostaticParams = d.hydrostaticParams, playbackPhase = 0.65)
        FluidMode.PRESSURE_DEPTH -> s.copy(pressureDepthParams = d.pressureDepthParams)
        FluidMode.PASCALS_LAW -> s.copy(pascalParams = d.pascalParams, playbackPhase = 0.65)
        FluidMode.HYDRAULIC_PRESS -> s.copy(hydraulicPressParams = d.hydraulicPressParams, playbackPhase = 0.65)
        FluidMode.ATMOSPHERIC_PRESSURE -> s.copy(atmosParams = d.atmosParams)
        FluidMode.MANOMETERS -> s.copy(manometerParams = d.manometerParams)
        FluidMode.BUOYANCY -> s.copy(buoyancyParams = d.buoyancyParams)
        FluidMode.ARCHIMEDES_PRINCIPLE -> s.copy(archimedesParams = d.archimedesParams)
        FluidMode.FLOATING_SINKING -> s.copy(floatingSinkingParams = d.floatingSinkingParams)
        FluidMode.APPARENT_WEIGHT -> s.copy(apparentWeightParams = d.apparentWeightParams)
        FluidMode.CENTRE_OF_BUOYANCY -> s.copy(centreOfBuoyancyParams = d.centreOfBuoyancyParams)
        FluidMode.STABILITY_FLOATING_BODIES -> s.copy(floatingStabilityParams = d.floatingStabilityParams)
        FluidMode.STREAMLINES -> s.copy(streamlinesParams = d.streamlinesParams)
        FluidMode.PATHLINES -> s.copy(pathlinesParams = d.pathlinesParams, playbackPhase = 0.5)
        FluidMode.STREAKLINES -> s.copy(streaklinesParams = d.streaklinesParams, playbackPhase = 0.5)
        FluidMode.STEADY_UNSTEADY -> s.copy(steadyUnsteadyParams = d.steadyUnsteadyParams, playbackPhase = 0.25)
        FluidMode.LAMINAR_FLOW -> s.copy(laminarFlowParams = d.laminarFlowParams)
        FluidMode.TURBULENT_FLOW -> s.copy(turbulentFlowParams = d.turbulentFlowParams, playbackPhase = 0.25)
        FluidMode.COMPRESSIBLE_FLOW -> s.copy(compressibleFlowParams = d.compressibleFlowParams)
        FluidMode.INCOMPRESSIBLE_FLOW -> s.copy(incompressibleFlowParams = d.incompressibleFlowParams)
        FluidMode.EQUATION_OF_CONTINUITY -> s.copy(continuityParams = d.continuityParams)
        FluidMode.VOLUME_FLOW_RATE -> s.copy(volumeFlowRateParams = d.volumeFlowRateParams)
        FluidMode.MASS_FLOW_RATE -> s.copy(massFlowRateParams = d.massFlowRateParams)
        FluidMode.BERNOULLIS_PRINCIPLE -> s.copy(bernoulliParams = d.bernoulliParams)
        FluidMode.VENTURI_EFFECT -> s.copy(venturiParams = d.venturiParams)
        FluidMode.TORRICELLIS_THEOREM -> s.copy(torricelliParams = d.torricelliParams)
        FluidMode.DYNAMIC_PRESSURE -> s.copy(dynamicPressureParams = d.dynamicPressureParams)
        FluidMode.PITOT_TUBE -> s.copy(pitotParams = d.pitotParams)
        FluidMode.EULERS_EQUATION -> s.copy(eulerParams = d.eulerParams)
        FluidMode.NAVIER_STOKES -> s.copy(navierStokesParams = d.navierStokesParams)
        FluidMode.VISCOSITY -> s.copy(viscosityParams = d.viscosityParams, playbackPhase = 0.5)
        FluidMode.DYNAMIC_VISCOSITY -> s.copy(dynamicViscosityParams = d.dynamicViscosityParams)
        FluidMode.KINEMATIC_VISCOSITY -> s.copy(kinematicViscosityParams = d.kinematicViscosityParams)
        FluidMode.NEWTONIAN_FLUIDS -> s.copy(newtonianParams = d.newtonianParams)
        FluidMode.NON_NEWTONIAN_FLUIDS -> s.copy(nonNewtonianParams = d.nonNewtonianParams)
        FluidMode.POISEUILLES_LAW -> s.copy(poiseuilleParams = d.poiseuilleParams)
        FluidMode.HAGEN_POISEUILLE_FLOW -> s.copy(hagenPoiseuilleParams = d.hagenPoiseuilleParams)
        FluidMode.STOKES_LAW -> s.copy(stokesParams = d.stokesParams)
        FluidMode.TERMINAL_VELOCITY -> s.copy(terminalVelocityParams = d.terminalVelocityParams)
        FluidMode.REYNOLDS_NUMBER -> s.copy(reynoldsParams = d.reynoldsParams)
        FluidMode.DRAG_COEFFICIENT -> s.copy(dragParams = d.dragParams)
        FluidMode.BOUNDARY_LAYERS -> s.copy(boundaryLayerParams = d.boundaryLayerParams)
        FluidMode.FLOW_SEPARATION -> s.copy(flowSeparationParams = d.flowSeparationParams, playbackPhase = 0.5)
        FluidMode.SKIN_FRICTION -> s.copy(skinFrictionParams = d.skinFrictionParams)
        FluidMode.TURBULENCE_VORTICES -> s.copy(turbulenceVorticesParams = d.turbulenceVorticesParams, playbackPhase = 0.25)
        FluidMode.SURFACE_TENSION -> s.copy(surfaceTensionParams = d.surfaceTensionParams)
        FluidMode.SURFACE_ENERGY -> s.copy(surfaceEnergyParams = d.surfaceEnergyParams)
        FluidMode.COHESION_ADHESION -> s.copy(cohesionAdhesionParams = d.cohesionAdhesionParams)
        FluidMode.CONTACT_ANGLE -> s.copy(contactAngleParams = d.contactAngleParams)
        FluidMode.CAPILLARY_RISE -> s.copy(capillaryRiseParams = d.capillaryRiseParams)
        FluidMode.MENISCUS_FORMATION -> s.copy(meniscusParams = d.meniscusParams)
        FluidMode.LIQUID_DROP_PRESSURE -> s.copy(liquidDropParams = d.liquidDropParams)
        FluidMode.SOAP_BUBBLE_PRESSURE -> s.copy(soapBubbleParams = d.soapBubbleParams)
        FluidMode.SOAP_FILMS -> s.copy(soapFilmParams = d.soapFilmParams)
        FluidMode.CAPILLARY_TUBES -> s.copy(capillaryTubesParams = d.capillaryTubesParams)
        FluidMode.VORTICITY -> s.copy(vorticityParams = d.vorticityParams)
        FluidMode.CIRCULATION -> s.copy(circulationParams = d.circulationParams)
        FluidMode.IRROTATIONAL_ROTATIONAL -> s.copy(rotationalCompParams = d.rotationalCompParams)
        FluidMode.POTENTIAL_FLOW -> s.copy(potentialFlowParams = d.potentialFlowParams)
        FluidMode.LIFT_AND_DRAG -> s.copy(liftDragParams = d.liftDragParams)
        FluidMode.MAGNUS_EFFECT -> s.copy(magnusParams = d.magnusParams)
        FluidMode.AEROFOIL_WING_DYNAMICS -> s.copy(aerofoilParams = d.aerofoilParams)
        FluidMode.SHOCK_WAVES -> s.copy(shockWaveParams = d.shockWaveParams)
        FluidMode.SUPERSONIC_FLOW -> s.copy(supersonicParams = d.supersonicParams)
        FluidMode.HYPERSONIC_FLOW -> s.copy(hypersonicParams = d.hypersonicParams)
        FluidMode.CAVITATION -> s.copy(cavitationParams = d.cavitationParams)
        FluidMode.FLUID_INSTABILITIES -> s.copy(instabilityParams = d.instabilityParams)
        FluidMode.RAYLEIGH_TAYLOR -> s.copy(rayleighTaylorParams = d.rayleighTaylorParams)
        FluidMode.KELVIN_HELMHOLTZ -> s.copy(kelvinHelmholtzParams = d.kelvinHelmholtzParams)
        FluidMode.CFD -> s.copy(cfdCavityParams = d.cfdCavityParams)
        FluidMode.MULTIPHASE_FLOW -> s.copy(multiphaseParams = d.multiphaseParams)
        FluidMode.FLUID_STRUCTURE_INTERACTION -> s.copy(fsiParams = d.fsiParams)
        FluidMode.SHALLOW_WATER_EQUATIONS -> s.copy(shallowWaterParams = d.shallowWaterParams)
        FluidMode.OPEN_CHANNEL_FLOW -> s.copy(openChannelParams = d.openChannelParams)
        FluidMode.HYDRAULIC_JUMPS -> s.copy(hydraulicJumpParams = d.hydraulicJumpParams)
      }
    }
  }
}
