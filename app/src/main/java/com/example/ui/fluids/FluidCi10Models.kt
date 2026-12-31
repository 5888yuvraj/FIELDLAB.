package com.example.ui.fluids

import androidx.compose.runtime.Immutable
import com.example.physics.fluids.*
import com.example.physics.mechanics.SolutionOrigin
import java.util.Locale
import kotlin.math.abs

// ---- Isolated parameter models for CI-10 (F9–F28) ----

@Immutable data class AtmosphericPressureParams(val altitudeM: Double = 2_500.0, val gaugeOffsetPa: Double = 0.0)
@Immutable data class ManometerParams(val kind: ManometerKind = ManometerKind.OPEN_U_TUBE, val manometerFluid: FluidSubstancePreset = FluidSubstancePreset.MERCURY, val processFluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val readingLengthM: Double = 0.25, val inclinationDeg: Double = 30.0)
@Immutable data class BuoyancyParams(val objectPreset: FloatingObjectPreset = FloatingObjectPreset.OAK_BLOCK, val fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val objectDensityKgM3: Double = 750.0, val objectVolumeM3: Double = 0.01, val submergedFraction: Double = 1.0)
@Immutable data class ArchimedesParams(val objectPreset: FloatingObjectPreset = FloatingObjectPreset.ALUMINUM, val fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val objectVolumeM3: Double = 0.005, val submergedFraction: Double = 1.0)
@Immutable data class FloatingSinkingParams(val objectPreset: FloatingObjectPreset = FloatingObjectPreset.ICE, val fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val objectDensityKgM3: Double = 917.0)
@Immutable data class ApparentWeightParams(val objectPreset: FloatingObjectPreset = FloatingObjectPreset.STEEL, val fluidPreset: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val objectVolumeM3: Double = 0.002, val submergedFraction: Double = 1.0)
@Immutable data class CentreOfBuoyancyParams(val beamM: Double = 4.0, val draftM: Double = 0.85, val kgHeightM: Double = 0.95, val heelAngleDeg: Double = 6.0)
@Immutable data class FloatingStabilityParams(val beamM: Double = 4.0, val draftM: Double = 0.85, val kgHeightM: Double = 0.95, val heelAngleDeg: Double = 8.0)

@Immutable data class StreamlinesParams(val preset: StreamlineFlowPreset = StreamlineFlowPreset.CYLINDER, val freeStreamU: Double = 2.0, val strength: Double = 1.5)
@Immutable data class PathlinesParams(val preset: UnsteadyFieldPreset = UnsteadyFieldPreset.OSCILLATING_CROSSFLOW, val baseSpeedU: Double = 1.0, val oscillationAmpV: Double = 0.85, val omegaRadS: Double = 2.2)
@Immutable data class StreaklinesParams(val preset: UnsteadyFieldPreset = UnsteadyFieldPreset.OSCILLATING_CROSSFLOW, val baseSpeedU: Double = 1.0, val oscillationAmpV: Double = 0.85, val omegaRadS: Double = 2.2)
@Immutable data class SteadyUnsteadyParams(val preset: UnsteadyFieldPreset = UnsteadyFieldPreset.TRAVELLING_WAVE, val baseSpeedU: Double = 1.5, val ampV: Double = 0.9, val omegaRadS: Double = 2.0)
@Immutable data class LaminarFlowParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.GLYCERIN, val pipeDiameterM: Double = 0.04, val meanVelocityMPerS: Double = 0.8, val pipeLengthM: Double = 2.0)
@Immutable data class TurbulentFlowParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val pipeDiameterM: Double = 0.08, val meanVelocityMPerS: Double = 2.2, val relativeRoughness: Double = 0.0005)
@Immutable data class CompressibleFlowParams(val mach: Double = 0.85, val gamma: Double = FluidConstants.AIR_GAMMA, val stagnationTempK: Double = 300.0)
@Immutable data class IncompressibleFlowParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val speedMPerS: Double = 60.0)
@Immutable data class ContinuityParams(val area1M2: Double = 0.08, val area2M2: Double = 0.025, val velocity1MPerS: Double = 1.8, val compressible: Boolean = false)
@Immutable data class VolumeFlowRateParams(val ductShape: DuctShapePreset = DuctShapePreset.CIRCULAR, val dim1M: Double = 0.16, val dim2M: Double = 0.12, val meanVelocityMPerS: Double = 2.5, val tankVolumeM3: Double = 1.5)
@Immutable data class MassFlowRateParams(val density1KgM3: Double = FluidConstants.AIR_DENSITY_15C_KG_M3, val area1M2: Double = 0.25, val velocity1MPerS: Double = 8.0, val density2KgM3: Double = 2.45, val area2M2: Double = 0.16)
@Immutable data class BernoulliParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER, val p1KPa: Double = 220.0, val v1MPerS: Double = 2.0, val z1M: Double = 1.0, val area2M2: Double = 0.04, val z2M: Double = 2.0, val headLossM: Double = 0.0)

/** Evaluates CI-10 modes `F9–F28` strictly via [FluidStaticsBuoyancyFacade] and [FluidDynamicsFacade]. */
internal object FluidCi10Evaluator {

  private fun err(msg: String) = FluidDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  private fun fmt(v: Double): String = when {
    !v.isFinite() -> "—"
    v == 0.0 -> "0"
    abs(v) >= 1e5 || abs(v) < 1e-2 -> String.format(Locale.US, "%.2e", v)
    abs(v) >= 100.0 -> String.format(Locale.US, "%.1f", v)
    else -> String.format(Locale.US, "%.3f", v)
  }

  fun evaluate(mode: FluidMode, s: FluidUiState): FluidDisplaySnapshot = when (mode) {
    FluidMode.ATMOSPHERIC_PRESSURE -> {
      val p = s.atmosParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateAtmosphericPressure(p.altitudeM, p.gaugeOffsetPa)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.AtmosphericPressure(e),
            formattedMetrics = listOf(
              Triple("P_atm (abs)", fmt(e.absoluteAtmPressurePa / 1000.0), "kPa"),
              Triple("P_atm / P₀", String.format(Locale.US, "%.3f", e.pressureRatioP0), ""),
              Triple("Air temp / ρ", "${String.format(Locale.US, "%.1f", e.temperatureK)} K / ${fmt(e.airDensityKgM3)}", "kg/m³"),
              Triple("In mmHg / bar", "${String.format(Locale.US, "%.0f", e.pressureMmHg)} / ${fmt(e.pressureBar)}", ""),
            ),
            regimeLabel = if (e.altitudeM <= 11_000.0) "TROPOSPHERE" else "STRATOSPHERE",
            interpretation = "At ${String.format(Locale.US, "%.1f", e.altitudeM / 1000.0)} km, P_abs + gauge = ${fmt(e.pressureWithGaugeAbsPa / 1000.0)} kPa (hydrostatic cross-check ${fmt(e.hydrostaticCheckPa / 1000.0)} kPa).",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.MANOMETERS -> {
      val p = s.manometerParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateManometer(p.kind, p.manometerFluid, p.processFluid, p.readingLengthM, p.inclinationDeg)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Manometer(e),
            formattedMetrics = listOf(
              Triple("P_A − P_B", fmt(e.deltaPPa / 1000.0), "kPa"),
              Triple("Vertical h", String.format(Locale.US, "%.3f", e.verticalHeadM), "m"),
              Triple("In mmHg", String.format(Locale.US, "%.1f", e.pressureAMmHg), "mmHg"),
              Triple("Angle θ", String.format(Locale.US, "%.0f", e.inclinationDeg), "°"),
            ),
            regimeLabel = e.kind.label.uppercase(Locale.US),
            interpretation = e.signInterpretation,
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.BUOYANCY -> {
      val p = s.buoyancyParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateBuoyancy(p.objectPreset, p.fluidPreset, p.objectDensityKgM3, p.objectVolumeM3, p.submergedFraction)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Buoyancy(e),
            formattedMetrics = listOf(
              Triple("Buoyant F_b", fmt(e.base.buoyantForceN), "N"),
              Triple("Weight W", fmt(e.base.objectWeightN), "N"),
              Triple("Net (F_b−W)", fmt(e.base.netVerticalForceN), "N"),
              Triple("V_sub", fmt(e.displacedVolumeM3 * 1000.0), "L"),
            ),
            regimeLabel = e.regime.label,
            interpretation = "F_b acts upward at the displaced-volume centroid; equilibrium fraction = ${e.equilibriumSubmergedFraction?.let { String.format(Locale.US, "%.0f%%", it * 100) } ?: "sinks (100%)"}.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.ARCHIMEDES_PRINCIPLE -> {
      val p = s.archimedesParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateArchimedes(p.objectPreset, p.fluidPreset, p.objectPreset.densityKgM3, p.objectVolumeM3, p.submergedFraction)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Archimedes(e),
            formattedMetrics = listOf(
              Triple("Buoyant F_b", fmt(e.base.base.buoyantForceN), "N"),
              Triple("W_displaced", fmt(e.displacedFluidWeightN), "N"),
              Triple("m_displaced", fmt(e.displacedFluidMassKg), "kg"),
              Triple("Residual", String.format(Locale.US, "%.2e", e.principleResidualPct), "%"),
            ),
            regimeLabel = "F_b = W_DISP",
            interpretation = "Displaced ${e.base.fluidPreset.label} weighs ${fmt(e.displacedFluidWeightN)} N, matching upward buoyancy F_b exactly.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.FLOATING_SINKING -> {
      val p = s.floatingSinkingParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateFloatingSinking(p.objectPreset, p.fluidPreset, p.objectDensityKgM3)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.FloatingSinking(e),
            formattedMetrics = listOf(
              Triple("Ratio ρ_o/ρ_f", String.format(Locale.US, "%.3f", e.densityRatio), ""),
              Triple("Eq. draft", String.format(Locale.US, "%.1f", e.equilibriumDraftFraction * 100.0), "%"),
              Triple("Init. a_y", String.format(Locale.US, "%.2f", e.initialAccelerationMPerS2), "m/s²"),
              Triple("Outcome", e.base.regime.label, ""),
            ),
            regimeLabel = e.base.regime.label,
            interpretation = when (e.base.regime) {
              BuoyancyRegime.FLOATS -> "ρ_obj < ρ_fluid: rises if submerged and floats at ${String.format(Locale.US, "%.0f%%", e.equilibriumDraftFraction * 100)} draft."
              BuoyancyRegime.NEUTRAL -> "ρ_obj ≈ ρ_fluid: neutrally buoyant at any depth."
              BuoyancyRegime.SINKS -> "ρ_obj > ρ_fluid: weight exceeds max buoyancy and body sinks."
            },
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.APPARENT_WEIGHT -> {
      val p = s.apparentWeightParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateApparentWeight(p.objectPreset, p.fluidPreset, p.objectPreset.densityKgM3, p.objectVolumeM3, p.submergedFraction)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.ApparentWeight(e),
            formattedMetrics = listOf(
              Triple("True weight W", fmt(e.trueWeightN), "N"),
              Triple("Buoyancy F_b", fmt(e.buoyantForceN), "N"),
              Triple("Apparent W_app", fmt(e.apparentWeightN), "N"),
              Triple("Scale mass", String.format(Locale.US, "%.2f", e.scaleApparentMassKg), "kg"),
            ),
            regimeLabel = "−${String.format(Locale.US, "%.0f", e.weightReductionPct)}% LOAD",
            interpretation = "Submerging reduces apparent weight from ${fmt(e.trueWeightN)} N to ${fmt(e.apparentWeightN)} N (true mass ${String.format(Locale.US, "%.2f", e.trueMassKg)} kg unchanged).",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.CENTRE_OF_BUOYANCY -> {
      val p = s.centreOfBuoyancyParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateCentreOfBuoyancy(p.beamM, 2.0, p.draftM, 10.0, p.kgHeightM, p.heelAngleDeg)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.CentreOfBuoyancy(e),
            formattedMetrics = listOf(
              Triple("KB (centroid)", String.format(Locale.US, "%.3f", e.kbHeightM), "m"),
              Triple("KG", String.format(Locale.US, "%.3f", e.kgHeightM), "m"),
              Triple("BM = I/V", String.format(Locale.US, "%.3f", e.stability.bmM), "m"),
              Triple("Lateral Δx_B", String.format(Locale.US, "%.3f", e.bLateralShiftM), "m"),
            ),
            regimeLabel = "GM = ${String.format(Locale.US, "%.2f", e.stability.metacentricHeightGmM)} m",
            interpretation = "Tilting shifts the displaced-volume centroid B laterally toward the immersed side by ${String.format(Locale.US, "%.2f", abs(e.bLateralShiftM))} m.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.STABILITY_FLOATING_BODIES -> {
      val p = s.floatingStabilityParams
      when (val r = FluidStaticsBuoyancyFacade.evaluateFloatingStability(p.beamM, 2.0, p.draftM, 10.0, p.kgHeightM, p.heelAngleDeg)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.FloatingStability(e),
            formattedMetrics = listOf(
              Triple("GM", String.format(Locale.US, "%.3f", e.base.stability.metacentricHeightGmM), "m"),
              Triple("GZ righting arm", String.format(Locale.US, "%.3f", e.rightingArmGzM), "m"),
              Triple("Moment M_R", fmt(e.rightingMomentNm / 1000.0), "kN·m"),
              Triple("Status", e.base.stability.statusLabel, ""),
            ),
            regimeLabel = e.base.stability.statusLabel,
            interpretation = e.warningNote ?: "Positive GM produces a restoring couple returning the hull toward upright equilibrium.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.STREAMLINES -> {
      val p = s.streamlinesParams
      when (val r = FluidDynamicsFacade.evaluateStreamlines(p.preset, p.freeStreamU, p.strength)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Streamlines(e),
            formattedMetrics = listOf(
              Triple("Preset", e.preset.label.substringBefore(" "), ""),
              Triple("U_∞", String.format(Locale.US, "%.2f", e.freeStreamU), "m/s"),
              Triple("Curves traced", "${e.streamlines.size}", ""),
              Triple("Strength/Γ", String.format(Locale.US, "%.2f", e.strength), "m²/s"),
            ),
            regimeLabel = "DP54 TRACE",
            interpretation = "Every instantaneous velocity vector lies tangent to its local streamline curve (EF-8 potential flow).",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.PATHLINES -> {
      val p = s.pathlinesParams
      val tNow = 0.8 + s.playbackPhase * 4.4
      when (val r = FluidDynamicsFacade.evaluatePathlines(p.preset, p.baseSpeedU, p.oscillationAmpV, p.omegaRadS, tNow)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Pathlines(e),
            formattedMetrics = listOf(
              Triple("Field", if (e.isSteady) "STEADY" else "UNSTEADY", ""),
              Triple("Time t", String.format(Locale.US, "%.2f", e.currentTimeS), "s"),
              Triple("Particles", "${e.pathlines.size}", ""),
              Triple("Amp V_a", String.format(Locale.US, "%.2f", e.oscillationAmpV), "m/s"),
            ),
            regimeLabel = if (e.isSteady) "STEADY = STREAM" else "LAGRANGIAN PATH",
            interpretation = "Tracks individual particles launched at staggered t₀. Compare solid pathlines vs dashed instantaneous streamline.",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.STREAKLINES -> {
      val p = s.streaklinesParams
      val tNow = 1.0 + s.playbackPhase * 4.2
      when (val r = FluidDynamicsFacade.evaluateStreaklines(p.preset, p.baseSpeedU, p.oscillationAmpV, p.omegaRadS, tNow)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Streaklines(e),
            formattedMetrics = listOf(
              Triple("Coincide?", if (e.allThreeCoincide) "YES (steady)" else "NO (unsteady)", ""),
              Triple("Time t", String.format(Locale.US, "%.2f", e.currentTimeS), "s"),
              Triple("Dye tracers", "${e.streakline.size}", ""),
              Triple("Amp V_a", String.format(Locale.US, "%.2f", e.oscillationAmpV), "m/s"),
            ),
            regimeLabel = if (e.allThreeCoincide) "ALL 3 MATCH" else "DYE LOCUS",
            interpretation = "Connects particles currently in flow that passed the nozzle (orange). Distinct from pathline (cyan) and streamline (dashed).",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.STEADY_UNSTEADY -> {
      val p = s.steadyUnsteadyParams
      val tNow = s.playbackPhase * 6.0
      when (val r = FluidDynamicsFacade.evaluateSteadyUnsteady(p.preset, p.baseSpeedU, p.ampV, p.omegaRadS, tNow)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.SteadyUnsteady(e),
            formattedMetrics = listOf(
              Triple("Steady |v|", String.format(Locale.US, "%.2f", e.steadySpeedMPerS), "m/s"),
              Triple("Unsteady |v|", String.format(Locale.US, "%.2f", e.unsteadySpeedMPerS), "m/s"),
              Triple("Local ∂v/∂t", String.format(Locale.US, "%.2f", e.localAccelY), "m/s²"),
              Triple("Conv. u∂v/∂x", String.format(Locale.US, "%.2f", e.convectiveAccelY), "m/s²"),
            ),
            regimeLabel = if (e.ampV == 0.0) "STEADY ONLY" else "∂v/∂t ≠ 0",
            interpretation = "At a fixed probe, steady flow has constant velocity (∂v/∂t = 0) while unsteady flow oscillates in time.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.LAMINAR_FLOW -> {
      val p = s.laminarFlowParams
      when (val r = FluidDynamicsFacade.evaluateLaminarFlow(p.fluid, p.pipeDiameterM, p.meanVelocityMPerS, p.pipeLengthM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.LaminarFlow(e),
            formattedMetrics = listOf(
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
              Triple("u_max / U", "2.00", "×"),
              Triple("Flow Q", fmt(e.volumetricFlowRateM3PerS * 1000.0), "L/s"),
              Triple("ΔP loss", fmt(e.requiredPressureDropPa / 1000.0), "kPa"),
            ),
            regimeLabel = e.regime.name,
            interpretation = e.assumptionWarning ?: "Orderly concentric fluid layers with exact parabolic Poiseuille velocity profile.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.TURBULENT_FLOW -> {
      val p = s.turbulentFlowParams
      when (val r = FluidDynamicsFacade.evaluateTurbulentFlow(p.fluid, p.pipeDiameterM, p.meanVelocityMPerS, p.relativeRoughness, s.playbackPhase)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.TurbulentFlow(e),
            formattedMetrics = listOf(
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
              Triple("Darcy f", String.format(Locale.US, "%.4f", e.frictionFactor), ""),
              Triple("Wall τ_w", fmt(e.wallShearStressPa), "Pa"),
              Triple("Intensity I", String.format(Locale.US, "%.1f", e.turbulentIntensityPct), "%"),
            ),
            regimeLabel = "${e.regime.name} (MODEL)",
            interpretation = e.assumptionWarning ?: "Blunter mean profile increases wall shear vs laminar. Fluctuation trace is illustrative (not DNS/CFD).",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.COMPRESSIBLE_FLOW -> {
      val p = s.compressibleFlowParams
      when (val r = FluidDynamicsFacade.evaluateCompressibleFlow(p.mach, p.gamma, p.stagnationTempK)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.CompressibleFlow(e),
            formattedMetrics = listOf(
              Triple("Mach M", String.format(Locale.US, "%.2f", e.mach), ""),
              Triple("ρ / ρ₀", String.format(Locale.US, "%.3f", e.isentropic.rhoOverRho0), ""),
              Triple("p / p₀", String.format(Locale.US, "%.3f", e.isentropic.pOverP0), ""),
              Triple("A / A*", if (e.isentropic.areaOverAStar.isFinite()) fmt(e.isentropic.areaOverAStar) else "∞", ""),
            ),
            regimeLabel = e.regimeLabel,
            interpretation = e.normalShock?.let { "Normal shock at M₁=${String.format(Locale.US, "%.2f", it.m1)}: M₂=${String.format(Locale.US, "%.2f", it.m2)}, p₂/p₁=${String.format(Locale.US, "%.2f", it.p2OverP1)}." }
              ?: "Density varies by ${String.format(Locale.US, "%.1f", e.densityDropPct)}% from stagnation.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.INCOMPRESSIBLE_FLOW -> {
      val p = s.incompressibleFlowParams
      when (val r = FluidDynamicsFacade.evaluateIncompressibleFlow(p.fluid, p.speedMPerS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.IncompressibleFlow(e),
            formattedMetrics = listOf(
              Triple("Mach M", String.format(Locale.US, "%.3f", e.machNumber), ""),
              Triple("Sound speed a", String.format(Locale.US, "%.0f", e.speedOfSoundMPerS), "m/s"),
              Triple("Δρ / ρ", String.format(Locale.US, "%.2f", e.densityChangePct), "%"),
              Triple("Valid (M≤0.3)", if (e.isIncompressibleValid) "YES" else "NO", ""),
            ),
            regimeLabel = if (e.isIncompressibleValid) "INCOMPRESSIBLE OK" else "COMPRESSIBLE!",
            interpretation = e.warningNote ?: "Density change is negligible (${String.format(Locale.US, "%.2f", e.densityChangePct)}%); constant-ρ equations apply cleanly.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.EQUATION_OF_CONTINUITY -> {
      val p = s.continuityParams
      val rho2 = if (p.compressible) 0.55 * FluidConstants.WATER_DENSITY_20C_KG_M3 else FluidConstants.WATER_DENSITY_20C_KG_M3
      when (val r = FluidDynamicsFacade.evaluateContinuity(p.area1M2, p.area2M2, p.velocity1MPerS, FluidConstants.WATER_DENSITY_20C_KG_M3, rho2)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Continuity(e),
            formattedMetrics = listOf(
              Triple("Speed v₂", String.format(Locale.US, "%.2f", e.velocity2MPerS), "m/s"),
              Triple("v₂ / v₁", String.format(Locale.US, "%.2f", e.speedRatio), "×"),
              Triple("Mass flow ṁ", fmt(e.massFlow1KgPerS), "kg/s"),
              Triple("Residual", String.format(Locale.US, "%.1e", e.massResidualKgPerS), "kg/s"),
            ),
            regimeLabel = if (p.compressible) "ρ₁A₁v₁=ρ₂A₂v₂" else "A₁v₁ = A₂v₂",
            interpretation = "Narrowing the duct accelerates the fluid inversely with area (and ρ if compressible) to conserve mass.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.VOLUME_FLOW_RATE -> {
      val p = s.volumeFlowRateParams
      when (val r = FluidDynamicsFacade.evaluateVolumeFlowRate(p.ductShape, p.dim1M, p.dim2M, p.meanVelocityMPerS, p.tankVolumeM3)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.VolumeFlowRate(e),
            formattedMetrics = listOf(
              Triple("Q (m³/s)", fmt(e.qM3PerS), "m³/s"),
              Triple("Q (L/s)", fmt(e.qLPerS), "L/s"),
              Triple("Q (US GPM)", String.format(Locale.US, "%.0f", e.qGpm), "gpm"),
              Triple("Fill time", if (e.fillTimeS.isFinite()) String.format(Locale.US, "%.1f", e.fillTimeS) else "∞", "s"),
            ),
            regimeLabel = e.ductShape.label.uppercase(Locale.US),
            interpretation = "Q = A·v_mean = ${String.format(Locale.US, "%.1f", e.qLPerMin)} L/min (${String.format(Locale.US, "%.1f", e.qM3PerHr)} m³/h).",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.MASS_FLOW_RATE -> {
      val p = s.massFlowRateParams
      when (val r = FluidDynamicsFacade.evaluateMassFlowRate(p.density1KgM3, p.area1M2, p.velocity1MPerS, p.density2KgM3, p.area2M2)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.MassFlowRate(e),
            formattedMetrics = listOf(
              Triple("Mass flow ṁ", String.format(Locale.US, "%.3f", e.massFlowKgPerS), "kg/s"),
              Triple("Q₁ → Q₂", "${fmt(e.q1M3PerS)} → ${fmt(e.q2M3PerS)}", "m³/s"),
              Triple("v₂", String.format(Locale.US, "%.2f", e.velocity2MPerS), "m/s"),
              Triple("Residual", String.format(Locale.US, "%.1e", e.conservationResidualPct), "%"),
            ),
            regimeLabel = "ṁ CONSERVED",
            interpretation = "Even when density changes (Q₁ ≠ Q₂), steady mass flow ṁ = ${String.format(Locale.US, "%.0f", e.massFlowKgPerHr)} kg/h stays invariant.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.BERNOULLIS_PRINCIPLE -> {
      val p = s.bernoulliParams
      when (val r = FluidDynamicsFacade.evaluateBernoulli(p.fluid, p.p1KPa, p.v1MPerS, p.z1M, 0.08, p.area2M2, p.z2M, p.headLossM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Bernoulli(e),
            formattedMetrics = listOf(
              Triple("P₂ static", fmt(e.result.staticPressure2Pa / 1000.0), "kPa"),
              Triple("Speed v₂", String.format(Locale.US, "%.2f", e.v2MPerS), "m/s"),
              Triple("Total head H₁", String.format(Locale.US, "%.2f", e.result.totalHead1M), "m"),
              Triple("Total head H₂", String.format(Locale.US, "%.2f", e.result.totalHead2M), "m"),
            ),
            regimeLabel = if (e.result.isIdealInviscid) "IDEAL BERNOULLI" else "HEAD LOSS h_L",
            interpretation = e.warningNote ?: "Energy trades cleanly among pressure, kinetic, and elevation heads along the streamline.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    else -> FluidCi11Evaluator.evaluate(mode, s)
  }
}
