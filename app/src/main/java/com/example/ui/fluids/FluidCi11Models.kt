package com.example.ui.fluids

import androidx.compose.runtime.Immutable
import com.example.physics.fluids.*
import com.example.physics.mechanics.SolutionOrigin
import java.util.Locale
import kotlin.math.abs

// ---- Isolated parameter models for CI-11 (F29–F48) ----

@Immutable data class VenturiParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val throatDiameterM: Double = 0.08, val inletPressureKPa: Double = 180.0, val deltaP12KPa: Double = 45.0, val dischargeCoeff: Double = 0.98, val recoveryFactor: Double = 0.88)
@Immutable data class TorricelliParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val headM: Double = 3.2, val orificeDiameterM: Double = 0.04, val nozzleDropM: Double = 1.5, val cv: Double = 0.97, val cc: Double = 0.64)
@Immutable data class DynamicPressureParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val staticPressureKPa: Double = 101.325, val speedMPerS: Double = 45.0)
@Immutable data class PitotTubeParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val deltaPPa: Double = 1_500.0)
@Immutable data class EulerEquationParams(val preset: EulerCasePreset = EulerCasePreset.HORIZONTAL_NOZZLE, val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val inletSpeedMPerS: Double = 2.0, val contractionRatio: Double = 2.0, val evalFrac: Double = 0.5)
@Immutable data class NavierStokesParams(val preset: NavierStokesCasePreset = NavierStokesCasePreset.COUETTE_POISEUILLE_1D, val fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL, val pressureGradPaPerM: Double = -80.0, val topWallSpeedMPerS: Double = 0.5)

@Immutable data class ViscosityCouetteParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL, val plateSpeedMPerS: Double = 0.8, val gapHeightM: Double = 0.01)
@Immutable data class DynamicViscosityParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL, val shearRateSInv: Double = 100.0)
@Immutable data class KinematicViscosityParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER)
@Immutable data class NewtonianFluidParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val shearRateSInv: Double = 250.0)
@Immutable data class NonNewtonianFluidParams(val preset: NonNewtonianPreset = NonNewtonianPreset.SHEAR_THINNING, val shearRateSInv: Double = 40.0)
@Immutable data class PoiseuilleLawParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.OLIVE_OIL, val radiusMm: Double = 10.0, val lengthM: Double = 2.0, val pressureDropKPa: Double = 15.0)
@Immutable data class HagenPoiseuilleParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN, val radiusMm: Double = 20.0, val lengthM: Double = 2.0, val pressureDropKPa: Double = 25.0)
@Immutable data class StokesLawParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN, val sphereRadiusMm: Double = 4.0, val speedMPerS: Double = 0.08)
@Immutable data class TerminalVelocityParams(val material: SphereMaterialPreset = SphereMaterialPreset.STEEL, val fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN, val sphereRadiusMm: Double = 3.0)
@Immutable data class ReynoldsNumberParams(val geometry: ReynoldsGeometryPreset = ReynoldsGeometryPreset.INTERNAL_PIPE, val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val speedMPerS: Double = 1.2, val charLengthM: Double = 0.05)
@Immutable data class DragCoefficientParams(val body: DragBodyPreset = DragBodyPreset.SPHERE, val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val speedMPerS: Double = 18.0, val refAreaM2: Double = 0.08)
@Immutable data class BoundaryLayerParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val freeStreamU: Double = 6.0, val evalXM: Double = 1.0)
@Immutable data class FlowSeparationParams(val adverseGradient: Double = 0.65)
@Immutable data class SkinFrictionParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val freeStreamU: Double = 10.0, val evalXM: Double = 1.0)

/** Evaluates CI-11 modes `F29–F48` strictly via [FluidFlowEquationsFacade] and [FluidViscosityResistanceFacade]. */
internal object FluidCi11Evaluator {

  private fun err(msg: String) = FluidDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  private fun fmt(v: Double): String = when {
    !v.isFinite() -> "—"
    v == 0.0 -> "0"
    abs(v) >= 1e5 || abs(v) < 1e-2 -> String.format(Locale.US, "%.2e", v)
    abs(v) >= 100.0 -> String.format(Locale.US, "%.1f", v)
    else -> String.format(Locale.US, "%.3f", v)
  }

  fun evaluate(mode: FluidMode, s: FluidUiState): FluidDisplaySnapshot = when (mode) {
    FluidMode.VENTURI_EFFECT -> {
      val p = s.venturiParams
      when (val r = FluidFlowEquationsFacade.evaluateVenturi(p.fluid, 0.16, p.throatDiameterM, p.inletPressureKPa, p.deltaP12KPa, p.dischargeCoeff, p.recoveryFactor)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Venturi(e),
            formattedMetrics = listOf(
              Triple("Actual Q", fmt(e.actualFlowRateM3PerS * 1_000.0), "L/s"),
              Triple("v₁ → v₂", "${fmt(e.v1MPerS)} → ${fmt(e.v2MPerS)}", "m/s"),
              Triple("Throat P₂", fmt(e.p2KPa), "kPa"),
              Triple("Recovered P₃", fmt(e.p3RecoveredKPa), "kPa"),
            ),
            regimeLabel = if (e.cavitationRisk) "CAVITATION RISK" else "VENTURI ACTIVE",
            interpretation = e.warningNote ?: "Throat acceleration converts pressure to kinetic energy; diffuser recovers ${(e.pressureRecoveryFactor * 100).toInt()}% of ΔP.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.TORRICELLIS_THEOREM -> {
      val p = s.torricelliParams
      when (val r = FluidFlowEquationsFacade.evaluateTorricelli(p.fluid, p.headM, p.orificeDiameterM, p.nozzleDropM, p.cv, p.cc)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Torricelli(e),
            formattedMetrics = listOf(
              Triple("Ideal √(2gh)", fmt(e.idealSpeedMPerS), "m/s"),
              Triple("Actual C_v·v", fmt(e.actualSpeedMPerS), "m/s"),
              Triple("C_d = C_c·C_v", String.format(Locale.US, "%.3f", e.cd), ""),
              Triple("Discharge Q", fmt(e.actualDischargeM3PerS * 1_000.0), "L/s"),
            ),
            regimeLabel = if (e.headM <= 0.0) "EMPTY HEAD" else "EFFLUX JET",
            interpretation = e.warningNote ?: "Jet range ≈ ${fmt(e.jetHorizontalRangeM)} m; tank half-drain ≈ ${fmt(e.drainHalfTimeS)} s.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.DYNAMIC_PRESSURE -> {
      val p = s.dynamicPressureParams
      when (val r = FluidFlowEquationsFacade.evaluateDynamicPressure(p.fluid, p.staticPressureKPa, p.speedMPerS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.DynamicPressure(e),
            formattedMetrics = listOf(
              Triple("Dynamic q", fmt(e.dynamicPressurePa / 1_000.0), "kPa"),
              Triple("Static P_s", fmt(e.staticPressureKPa), "kPa"),
              Triple("Stagnation P₀", fmt(e.stagnationPressureKPa), "kPa"),
              Triple("Mach M", String.format(Locale.US, "%.3f", e.machNumber), ""),
            ),
            regimeLabel = if (e.warningNote != null) "HIGH MACH" else "P₀ = P_s + ½ρv²",
            interpretation = e.warningNote ?: "Dynamic pressure represents kinetic energy density per unit volume and scales as v².",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.PITOT_TUBE -> {
      val p = s.pitotParams
      when (val r = FluidFlowEquationsFacade.evaluatePitotTube(p.fluid, p.deltaPPa)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.PitotTube(e),
            formattedMetrics = listOf(
              Triple("Speed v", fmt(e.inferredSpeedMPerS), "m/s"),
              Triple("ΔP = P₀−P_s", fmt(e.stagnationMinusStaticPa), "Pa"),
              Triple("Head equiv.", fmt(e.waterColumnHeadMm), "mmH₂O"),
              Triple("Mach M", String.format(Locale.US, "%.3f", e.machNumber), ""),
            ),
            regimeLabel = if (e.isLowMachValid) "LOW-MACH OK" else "M > 0.3 WARN",
            interpretation = e.warningNote ?: "Aligned Pitot-static probe recovers stagnation pressure P₀ to infer speed directly from √(2ΔP/ρ).",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.EULERS_EQUATION -> {
      val p = s.eulerParams
      when (val r = FluidFlowEquationsFacade.evaluateEulerEquation(p.preset, p.fluid, p.inletSpeedMPerS, p.contractionRatio, 2.0, p.evalFrac)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.EulerEquation(e),
            formattedMetrics = listOf(
              Triple("Inertial ρv·dv/ds", fmt(e.inertialTermNPerM3), "N/m³"),
              Triple("Pressure −∂p/∂s", fmt(e.pressureGradForceNPerM3), "N/m³"),
              Triple("Body ρg_s", fmt(e.bodyForceNPerM3), "N/m³"),
              Triple("Residual", String.format(Locale.US, "%.1e", e.momentumResidualNPerM3), "N/m³"),
            ),
            regimeLabel = "INVISCID (μ = 0)",
            interpretation = "Streamline momentum balance closes identically with zero viscous shear term.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.NAVIER_STOKES -> {
      val p = s.navierStokesParams
      when (val r = FluidFlowEquationsFacade.evaluateNavierStokes(p.preset, p.fluid, p.pressureGradPaPerM, p.topWallSpeedMPerS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          val is2D = e.cavityGridN != null
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.NavierStokes(e),
            formattedMetrics = listOf(
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
              Triple("Pressure −∂p/∂x", fmt(e.pressureGradForceNPerM3), "N/m³"),
              Triple("Viscous μ∇²u", fmt(e.viscousTermNPerM3), "N/m³"),
              Triple(if (is2D) "Grid / Steps" else "Residual", if (is2D) "${e.cavityGridN}×${e.cavityGridN} (${e.cavityStepsTaken})" else String.format(Locale.US, "%.1e", e.residualNPerM3), if (is2D) "" else "N/m³"),
            ),
            regimeLabel = if (is2D) "BOUNDED 2D ω–ψ" else "1D EXACT NS",
            interpretation = if (is2D) "Bounded 11×11 lid-driven cavity demo reusing EF-8 (educational, not general-purpose CFD)." else "Steady 1D channel flow balances pressure gradient directly against viscous diffusion.",
            edgeNote = e.scopeNote,
            origin = if (is2D) SolutionOrigin.NUMERICAL_APPROXIMATION else SolutionOrigin.EXACT_ANALYTICAL,
          )
        }
      }
    }

    FluidMode.VISCOSITY -> {
      val p = s.viscosityParams
      when (val r = FluidViscosityResistanceFacade.evaluateViscosityCouette(p.fluid, p.plateSpeedMPerS, p.gapHeightM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.ViscosityCouette(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Shear rate γ̇", fmt(e.shearRateSInv), "s⁻¹"),
              Triple("Shear stress τ", fmt(e.shearStressPa), "Pa"),
              Triple("Plate force F", fmt(e.shearForceN), "N"),
              Triple("Viscosity μ", fmt(e.fluid.properties.dynamicViscosityPaS * 1_000.0), "cP"),
            ),
            regimeLabel = "COUETTE SHEAR",
            interpretation = "Moving top plate drags fluid layers via viscous momentum transfer from wall to wall.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.DYNAMIC_VISCOSITY -> {
      val p = s.dynamicViscosityParams
      when (val r = FluidViscosityResistanceFacade.evaluateDynamicViscosity(p.fluid, p.shearRateSInv)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.DynamicViscosity(e),
            formattedMetrics = listOf(
              Triple("μ (SI)", fmt(e.muPaS), "Pa·s"),
              Triple("μ (cP / mPa·s)", fmt(e.muMPaS), "cP"),
              Triple("μ (Poise)", fmt(e.muPoise), "P"),
              Triple("Stress τ", fmt(e.shearStressPa), "Pa"),
            ),
            regimeLabel = "τ = μ du/dy",
            interpretation = "${e.fluid.label} resists shear proportionally to μ; note 1 Pa·s = 10 Poise = 1000 cP.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.KINEMATIC_VISCOSITY -> {
      val p = s.kinematicViscosityParams
      when (val r = FluidViscosityResistanceFacade.evaluateKinematicViscosity(p.fluid)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.KinematicViscosity(e),
            formattedMetrics = listOf(
              Triple("ν = μ/ρ", fmt(e.nuM2PerS), "m²/s"),
              Triple("ν (cSt)", fmt(e.nuMm2PerS), "cSt"),
              Triple("Dynamic μ", fmt(e.muPaS * 1_000.0), "mPa·s"),
              Triple("Density ρ", fmt(e.densityKgM3), "kg/m³"),
            ),
            regimeLabel = "ν = μ / ρ",
            interpretation = "Kinematic viscosity divides internal friction μ by inertia ρ — air has higher ν than water!",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.NEWTONIAN_FLUIDS -> {
      val p = s.newtonianParams
      when (val r = FluidViscosityResistanceFacade.evaluateNewtonian(p.fluid, p.shearRateSInv)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.NewtonianFluid(e),
            formattedMetrics = listOf(
              Triple("Constant μ", fmt(e.muPaS * 1_000.0), "mPa·s"),
              Triple("Shear rate γ̇", fmt(e.shearRateSInv), "s⁻¹"),
              Triple("Stress τ", fmt(e.shearStressPa), "Pa"),
              Triple("Slope dτ/dγ̇", fmt(e.muPaS * 1_000.0), "cP"),
            ),
            regimeLabel = "LINEAR τ–γ̇",
            interpretation = "Newtonian fluids hold a flat viscosity curve μ(γ̇) independent of applied shear rate.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.NON_NEWTONIAN_FLUIDS -> {
      val p = s.nonNewtonianParams
      when (val r = FluidViscosityResistanceFacade.evaluateNonNewtonian(p.preset, p.shearRateSInv)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.NonNewtonianFluid(e),
            formattedMetrics = listOf(
              Triple("Stress τ", fmt(e.shearStressPa), "Pa"),
              Triple("Apparent μ", if (e.apparentViscosityPaS.isFinite()) fmt(e.apparentViscosityPaS) else "∞", "Pa·s"),
              Triple("Index n", String.format(Locale.US, "%.2f", e.preset.n), ""),
              Triple("Yield τ_y", fmt(e.preset.yieldStressPa), "Pa"),
            ),
            regimeLabel = if (e.preset.n < 1.0) "SHEAR-THINNING" else if (e.preset.n > 1.0) "SHEAR-THICKENING" else "YIELD PLASTIC",
            interpretation = e.preset.description,
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.POISEUILLES_LAW -> {
      val p = s.poiseuilleParams
      when (val r = FluidViscosityResistanceFacade.evaluatePoiseuillesLaw(p.fluid, p.radiusMm / 1_000.0, p.lengthM, p.pressureDropKPa)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.PoiseuilleLaw(e),
            formattedMetrics = listOf(
              Triple("Flow Q", fmt(e.flowRateLPerMin), "L/min"),
              Triple("Resistance R_h", fmt(e.hydraulicResistance), "Pa·s/m³"),
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
              Triple("Radius R", String.format(Locale.US, "%.1f", e.radiusM * 1_000.0), "mm"),
            ),
            regimeLabel = if (e.isLaminarValid) "Q ∝ R⁴ VALID" else "Re ≥ 2300 WARN",
            interpretation = e.warningNote ?: "Doubling pipe radius multiplies laminar flow rate by 16× at fixed ΔP and length.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.HAGEN_POISEUILLE_FLOW -> {
      val p = s.hagenPoiseuilleParams
      when (val r = FluidViscosityResistanceFacade.evaluateHagenPoiseuille(p.fluid, p.radiusMm / 1_000.0, p.lengthM, p.pressureDropKPa)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.HagenPoiseuille(e),
            formattedMetrics = listOf(
              Triple("u_max (center)", fmt(e.maxVelocityMPerS), "m/s"),
              Triple("U_mean", fmt(e.meanVelocityMPerS), "m/s"),
              Triple("Wall shear τ_w", fmt(e.wallShearStressPa), "Pa"),
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
            ),
            regimeLabel = if (e.isLaminarValid) "PARABOLIC OK" else "Re ≥ 2300 WARN",
            interpretation = e.warningNote ?: "Parabolic velocity peaks at 2U on centerline while shear stress rises linearly to τ_w at the wall.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.STOKES_LAW -> {
      val p = s.stokesParams
      when (val r = FluidViscosityResistanceFacade.evaluateStokesLaw(p.fluid, p.sphereRadiusMm, p.speedMPerS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.StokesLaw(e),
            formattedMetrics = listOf(
              Triple("Stokes F_d", fmt(e.stokesDragN), "N"),
              Triple("Schiller–N F_d", fmt(e.schillerNaumannDragN), "N"),
              Triple("Sphere Re_d", fmt(e.sphereRe), ""),
              Triple("Radius R", String.format(Locale.US, "%.1f", e.sphereRadiusM * 1_000.0), "mm"),
            ),
            regimeLabel = if (e.isCreepingValid) "CREEPING (Re≤0.5)" else "Re_d > 0.5 WARN",
            interpretation = e.warningNote ?: "Stokes drag scales linearly with μ, R, and v inside the low-Reynolds-number creeping regime.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.TERMINAL_VELOCITY -> {
      val p = s.terminalVelocityParams
      when (val r = FluidViscosityResistanceFacade.evaluateTerminalVelocity(p.material, p.fluid, p.sphereRadiusMm)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.TerminalVelocity(e),
            formattedMetrics = listOf(
              Triple("Terminal v_t", fmt(abs(e.stokesTerminalSpeedMPerS)), if (e.isRising) "m/s ↑" else "m/s ↓"),
              Triple("Sphere Re_d", fmt(e.terminalRe), ""),
              Triple("Weight W", fmt(e.weightForceN), "N"),
              Triple("Buoyancy F_b", fmt(e.buoyancyForceN), "N"),
            ),
            regimeLabel = if (e.isRising) "RISING (ρ_s<ρ_f)" else "SETTLING (ρ_s>ρ_f)",
            interpretation = e.warningNote ?: "Net buoyant weight balances drag force at steady terminal speed v_t.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.REYNOLDS_NUMBER -> {
      val p = s.reynoldsParams
      when (val r = FluidViscosityResistanceFacade.evaluateReynoldsNumber(p.geometry, p.fluid, p.speedMPerS, p.charLengthM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.ReynoldsNumber(e),
            formattedMetrics = listOf(
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
              Triple("Inertial ρv²", fmt(e.inertialScalePa), "Pa"),
              Triple("Viscous μv/L", fmt(e.viscousScalePa), "Pa"),
              Triple("Geometry", e.geometry.charLengthName, ""),
            ),
            regimeLabel = e.regimeLabel,
            interpretation = e.geometry.regimeGuidance,
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.DRAG_COEFFICIENT -> {
      val p = s.dragParams
      when (val r = FluidViscosityResistanceFacade.evaluateDragCoefficient(p.body, p.fluid, p.speedMPerS, p.refAreaM2)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.DragCoefficient(e),
            formattedMetrics = listOf(
              Triple("Drag force F_D", fmt(e.dragForceN), "N"),
              Triple("Coeff C_D", String.format(Locale.US, "%.3f", e.cdUsed), ""),
              Triple("Dynamic q", fmt(e.dynamicPressurePa), "Pa"),
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
            ),
            regimeLabel = e.body.label.uppercase(),
            interpretation = "Streamlining dramatically reduces pressure wake drag compared with bluff flat plates.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.BOUNDARY_LAYERS -> {
      val p = s.boundaryLayerParams
      when (val r = FluidViscosityResistanceFacade.evaluateBoundaryLayer(p.fluid, p.freeStreamU, 2.0, p.evalXM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.BoundaryLayer(e),
            formattedMetrics = listOf(
              Triple("Thickness δ", fmt(e.result.boundaryLayerThicknessM * 1_000.0), "mm"),
              Triple("Displ. δ*", fmt(e.result.displacementThicknessM * 1_000.0), "mm"),
              Triple("Momentum θ", fmt(e.result.momentumThicknessM * 1_000.0), "mm"),
              Triple("Local Re_x", fmt(e.result.reynoldsX), ""),
            ),
            regimeLabel = "${e.result.regime.name} BL",
            interpretation = "Turbulent boundary layers grow thicker and fuller near the wall than laminar Blasius layers.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.FLOW_SEPARATION -> {
      val p = s.flowSeparationParams
      when (val r = FluidViscosityResistanceFacade.evaluateFlowSeparation(p.adverseGradient)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.FlowSeparation(e, s.playbackPhase),
            formattedMetrics = listOf(
              Triple("Status", if (e.isSeparated) "SEPARATED" else "ATTACHED", ""),
              Triple("x_sep / L", e.separationFracX?.let { String.format(Locale.US, "%.2f", it) } ?: "—", ""),
              Triple("Adverse dp/dx", String.format(Locale.US, "%.2f", e.adverseGradientStrength), "norm."),
              Triple("Wall shear", if (e.isSeparated) "≤ 0 (rev.)" else "> 0", ""),
            ),
            regimeLabel = if (e.isSeparated) "RECIRCULATION" else "ATTACHED FLOW",
            interpretation = "Strong adverse pressure gradients slow near-wall flow until (∂u/∂y)_w = 0 and flow reverses.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.SKIN_FRICTION -> {
      val p = s.skinFrictionParams
      when (val r = FluidViscosityResistanceFacade.evaluateSkinFriction(p.fluid, p.freeStreamU, 2.0, p.evalXM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.SkinFriction(e),
            formattedMetrics = listOf(
              Triple("Local C_f(x)", fmt(e.result.localSkinFrictionCf), ""),
              Triple("Avg C̄_f", fmt(e.result.averageSkinFrictionCfBar), ""),
              Triple("Wall τ_w(x)", fmt(e.localWallShearPa), "Pa"),
              Triple("Drag/span (2×)", fmt(e.totalFrictionDragBothSidesN), "N/m"),
            ),
            regimeLabel = "${e.result.regime.name} C_f",
            interpretation = "Thin leading-edge boundary layers create the highest wall shear stress τ_w; turbulent C_f exceeds laminar.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    else -> FluidCi12Evaluator.evaluate(mode, s)
  }
}
