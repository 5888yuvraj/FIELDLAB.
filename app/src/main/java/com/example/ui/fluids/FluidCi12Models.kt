package com.example.ui.fluids

import androidx.compose.runtime.Immutable
import com.example.physics.fluids.*
import com.example.physics.mechanics.SolutionOrigin
import java.util.Locale
import kotlin.math.abs

// ---- Isolated parameter models for CI-12 (F49–F68) ----

@Immutable data class TurbulenceVorticesParams(val reynoldsNumber: Double = 6_500.0, val circulation: Double = 3.0, val coreRadiusM: Double = 0.25)
@Immutable data class SurfaceTensionParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER, val temperatureC: Double = 20.0, val filmLengthM: Double = 0.08)
@Immutable data class SurfaceEnergyParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER, val initialRadiusMm: Double = 1.0, val finalRadiusMm: Double = 2.5)
@Immutable data class CohesionAdhesionParams(val cohesion: Double = 1.0, val adhesion: Double = 1.35)
@Immutable data class ContactAngleParams(val gammaLv: Double = 0.0728, val gammaSv: Double = 0.080, val gammaSl: Double = 0.030)
@Immutable data class CapillaryRiseParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER, val tubeRadiusMm: Double = 0.6, val contactAngleDeg: Double = 20.0)
@Immutable data class MeniscusParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER, val tubeRadiusMm: Double = 2.0, val contactAngleDeg: Double = 20.0)
@Immutable data class LiquidDropPressureParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER, val radiusMm: Double = 0.8)
@Immutable data class SoapBubblePressureParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.SOAP_SOLUTION, val radiusMm: Double = 8.0)
@Immutable data class SoapFilmParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.SOAP_SOLUTION, val widthM: Double = 0.06, val extensionM: Double = 0.03)
@Immutable data class CapillaryTubesParams(val liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER, val contactAngleDeg: Double = 20.0, val radiusAMm: Double = 0.4, val radiusBMm: Double = 1.2)
@Immutable data class VorticityParams(val preset: FlowFieldPreset = FlowFieldPreset.SOLID_BODY_ROTATION, val strength: Double = 2.0, val probeX: Double = 0.5, val probeY: Double = 0.25)
@Immutable data class CirculationParams(val preset: FlowFieldPreset = FlowFieldPreset.FREE_VORTEX, val strength: Double = 3.0, val contourRadiusM: Double = 0.7)
@Immutable data class RotationalCompParams(val strength: Double = 2.5, val probeRadiusM: Double = 0.6)
@Immutable data class PotentialFlowParams(val preset: PotentialPreset = PotentialPreset.CYLINDER_FLOW, val freeStreamU: Double = 2.0, val strength: Double = 4.0)
@Immutable data class LiftDragParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val speedMPerS: Double = 35.0, val refAreaM2: Double = 12.0, val cl: Double = 0.85, val cd: Double = 0.06)
@Immutable data class MagnusParams(val fluid: FluidSubstancePreset = FluidSubstancePreset.AIR, val radiusM: Double = 0.12, val freeStreamU: Double = 18.0, val spinRpm: Double = 1_200.0)
@Immutable data class AerofoilParams(val alphaDeg: Double = 6.0, val speedMPerS: Double = 45.0, val aspectRatio: Double = 8.0)
@Immutable data class ShockWaveParams(val m1: Double = 2.0, val gamma: Double = FluidConstants.AIR_GAMMA)
@Immutable data class SupersonicParams(val mach: Double = 2.2, val stagnationTempK: Double = 300.0)

/** Evaluates CI-12 modes `F49–F68` strictly via [FluidSurfaceTensionFacade] and [FluidAdvancedFacade]. */
internal object FluidCi12Evaluator {

  private fun err(msg: String) = FluidDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  private fun fmt(v: Double): String = when {
    !v.isFinite() -> "—"
    v == 0.0 -> "0"
    abs(v) >= 1e5 || abs(v) < 1e-2 -> String.format(Locale.US, "%.2e", v)
    abs(v) >= 100.0 -> String.format(Locale.US, "%.1f", v)
    else -> String.format(Locale.US, "%.3f", v)
  }

  fun evaluate(mode: FluidMode, s: FluidUiState): FluidDisplaySnapshot = when (mode) {
    FluidMode.TURBULENCE_VORTICES -> {
      val p = s.turbulenceVorticesParams
      when (val r = FluidAdvancedFacade.evaluateTurbulenceVortices(p.reynoldsNumber, p.circulation, p.coreRadiusM, s.playbackPhase)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.TurbulenceVortices(e),
            formattedMetrics = listOf(
              Triple("Reynolds Re", fmt(e.reynoldsNumber), ""),
              Triple("Circulation Γ", fmt(e.vortexCirculation), "m²/s"),
              Triple("Fluct. u'/U", String.format(Locale.US, "%.1f", e.fluctuationIntensityPct), "%"),
              Triple("Core r_c", fmt(e.coreRadiusM), "m"),
            ),
            regimeLabel = if (e.isTurbulentRegime) "TURBULENT EDDIES" else "LAMINAR VORTEX",
            interpretation = e.warningNote ?: "Coherent Rankine vortex rotates smoothly with zero turbulent fluctuation intensity.",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.SURFACE_TENSION -> {
      val p = s.surfaceTensionParams
      when (val r = FluidSurfaceTensionFacade.evaluateSurfaceTension(p.liquid, p.temperatureC, p.filmLengthM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.SurfaceTension(e),
            formattedMetrics = listOf(
              Triple("γ (mN/m)", fmt(e.gammaMNPerM), "mN/m"),
              Triple("Single F = γL", fmt(e.singleInterfaceForceN * 1e3), "mN"),
              Triple("Film F = 2γL", fmt(e.twoInterfaceForceN * 1e3), "mN"),
              Triple("Temp T", String.format(Locale.US, "%.0f", e.temperatureC), "°C"),
            ),
            regimeLabel = e.liquid.label.uppercase(),
            interpretation = "Rising temperature weakens intermolecular cohesion and lowers surface tension γ.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.SURFACE_ENERGY -> {
      val p = s.surfaceEnergyParams
      when (val r = FluidSurfaceTensionFacade.evaluateSurfaceEnergy(p.liquid, p.initialRadiusMm, p.finalRadiusMm)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.SurfaceEnergy(e),
            formattedMetrics = listOf(
              Triple("Drop ΔE (1×)", fmt(e.energyChangeDropJ * 1e6), "µJ"),
              Triple("Bubble ΔE (2×)", fmt(e.energyChangeFilmJ * 1e6), "µJ"),
              Triple("ΔA (1 side)", fmt(e.deltaAreaSingleM2 * 1e4), "cm²"),
              Triple("Density γ", fmt(e.gammaNPerM * 1e3), "mJ/m²"),
            ),
            regimeLabel = "ΔE = γ · ΔA",
            interpretation = "Expanding a soap bubble costs twice the surface energy of expanding a same-radius liquid drop.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.COHESION_ADHESION -> {
      val p = s.cohesionAdhesionParams
      when (val r = FluidSurfaceTensionFacade.evaluateCohesionAdhesion(p.cohesion, p.adhesion)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.CohesionAdhesion(e),
            formattedMetrics = listOf(
              Triple("Adh / Coh", String.format(Locale.US, "%.2f", e.adhesionToCohesionRatio), ""),
              Triple("Contact θ", String.format(Locale.US, "%.1f", e.predictedContactAngleDeg), "°"),
              Triple("Cohesion", String.format(Locale.US, "%.2f", e.cohesionStrength), ""),
              Triple("Adhesion", String.format(Locale.US, "%.2f", e.adhesionStrength), ""),
            ),
            regimeLabel = if (e.predictedContactAngleDeg < 90.0) "WETTING" else if (e.predictedContactAngleDeg > 90.0) "NON-WETTING" else "NEUTRAL",
            interpretation = e.wettingLabel,
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.CONTACT_ANGLE -> {
      val p = s.contactAngleParams
      when (val r = FluidSurfaceTensionFacade.evaluateContactAngle(p.gammaLv, p.gammaSv, p.gammaSl)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.ContactAngle(e),
            formattedMetrics = listOf(
              Triple("Angle θ", String.format(Locale.US, "%.1f", e.contactAngleDeg), "°"),
              Triple("cos θ (raw)", String.format(Locale.US, "%.3f", e.cosThetaYoung), ""),
              Triple("γ_SV − γ_SL", fmt((e.gammaSv - e.gammaSl) * 1e3), "mN/m"),
              Triple("γ_LV", fmt(e.gammaLv * 1e3), "mN/m"),
            ),
            regimeLabel = e.classification,
            interpretation = "Young's balance aligns the triple-phase line where solid, liquid, and vapor tensions equilibrate.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.CAPILLARY_RISE -> {
      val p = s.capillaryRiseParams
      when (val r = FluidSurfaceTensionFacade.evaluateCapillaryRise(p.liquid, p.tubeRadiusMm, p.contactAngleDeg)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.CapillaryRise(e),
            formattedMetrics = listOf(
              Triple("Height h", fmt(e.capillaryHeightMm), "mm"),
              Triple("Bond Bo", fmt(e.bondNumber), ""),
              Triple("Radius r", String.format(Locale.US, "%.2f", e.tubeRadiusMm), "mm"),
              Triple("Angle θ", String.format(Locale.US, "%.0f", e.contactAngleDeg), "°"),
            ),
            regimeLabel = if (e.capillaryHeightMm > 0.05) "CAPILLARY RISE" else if (e.capillaryHeightMm < -0.05) "DEPRESSION" else "LEVEL",
            interpretation = e.warningNote ?: "Jurin's law scales inversely with tube radius r; θ < 90° lifts liquid while θ > 90° depresses it.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.MENISCUS_FORMATION -> {
      val p = s.meniscusParams
      when (val r = FluidSurfaceTensionFacade.evaluateMeniscus(p.liquid, p.tubeRadiusMm, p.contactAngleDeg)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Meniscus(e),
            formattedMetrics = listOf(
              Triple("Curvature R_m", if (e.meniscusRadiusOfCurvatureMm.isFinite()) fmt(e.meniscusRadiusOfCurvatureMm) else "∞", "mm"),
              Triple("Edge sag", fmt(e.meniscusSagMm), "mm"),
              Triple("Angle θ", String.format(Locale.US, "%.0f", e.contactAngleDeg), "°"),
              Triple("Shape", if (e.contactAngleDeg < 88.0) "Concave" else if (e.contactAngleDeg > 92.0) "Convex" else "Flat", ""),
            ),
            regimeLabel = e.meniscusKind,
            interpretation = "Meniscus curves up toward wetting walls (concave) and away from non-wetting walls (convex).",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.LIQUID_DROP_PRESSURE -> {
      val p = s.liquidDropParams
      when (val r = FluidSurfaceTensionFacade.evaluateLiquidDropPressure(p.liquid, p.radiusMm)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.LaplacePressure(e),
            formattedMetrics = listOf(
              Triple("Drop ΔP = 2γ/r", fmt(e.excessPressurePa), "Pa"),
              Triple("Bubble ref 4γ/r", fmt(e.companionPressurePa), "Pa"),
              Triple("Interfaces", "1 (single)", ""),
              Triple("Radius r", String.format(Locale.US, "%.2f", e.radiusMm), "mm"),
            ),
            regimeLabel = "DROP: ΔP = 2γ / r",
            interpretation = "A solid liquid drop has ONLY ONE liquid–air interface, giving half the ΔP of a same-radius soap bubble.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.SOAP_BUBBLE_PRESSURE -> {
      val p = s.soapBubbleParams
      when (val r = FluidSurfaceTensionFacade.evaluateSoapBubblePressure(p.liquid, p.radiusMm)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.LaplacePressure(e),
            formattedMetrics = listOf(
              Triple("Bubble ΔP = 4γ/r", fmt(e.excessPressurePa), "Pa"),
              Triple("Drop ref 2γ/r", fmt(e.companionPressurePa), "Pa"),
              Triple("Interfaces", "2 (in + out)", ""),
              Triple("Radius r", String.format(Locale.US, "%.1f", e.radiusMm), "mm"),
            ),
            regimeLabel = "BUBBLE: ΔP = 4γ / r",
            interpretation = "A hollow soap bubble has TWO liquid–air interfaces (inner + outer), doubling Laplace pressure.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.SOAP_FILMS -> {
      val p = s.soapFilmParams
      when (val r = FluidSurfaceTensionFacade.evaluateSoapFilm(p.liquid, p.widthM, 0.08, p.extensionM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.SoapFilm(e),
            formattedMetrics = listOf(
              Triple("Force F = 2γL", fmt(e.tensionForceN * 1e3), "mN"),
              Triple("Work W = FΔx", fmt(e.workDoneJ * 1e6), "µJ"),
              Triple("Total Area 2A", fmt(e.totalSurfaceAreaM2 * 1e4), "cm²"),
              Triple("Energy E", fmt(e.totalSurfaceEnergyJ * 1e6), "µJ"),
            ),
            regimeLabel = "2-SURFACE FILM",
            interpretation = "Two air–liquid faces pull inward simultaneously, requiring W = 2γLΔx to extend the movable wire.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.CAPILLARY_TUBES -> {
      val p = s.capillaryTubesParams
      when (val r = FluidSurfaceTensionFacade.evaluateCapillaryComparison(p.liquid, p.contactAngleDeg, p.radiusAMm, p.radiusBMm)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.CapillaryComparison(e),
            formattedMetrics = listOf(
              Triple("Tube A h", fmt(e.riseAMm), "mm"),
              Triple("Tube B h", fmt(e.riseBMm), "mm"),
              Triple("Ratio h_A/h_B", String.format(Locale.US, "%.2f", e.ratioAOverB), "×"),
              Triple("Bond A / B", "${fmt(e.bondA)} / ${fmt(e.bondB)}", ""),
            ),
            regimeLabel = "h_A / h_B = r_B / r_A",
            interpretation = e.warningNote ?: "Narrower bore lifts (or depresses) the meniscus higher in exact inverse proportion to radius.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.VORTICITY -> {
      val p = s.vorticityParams
      when (val r = FluidAdvancedFacade.evaluateVorticity(p.preset, p.strength, p.probeX, p.probeY)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Vorticity(e),
            formattedMetrics = listOf(
              Triple("ω_z = ∇×u", fmt(e.omegaZ), "s⁻¹"),
              Triple("Exact ω_z", fmt(e.exactOmegaZ), "s⁻¹"),
              Triple("Irrotational?", if (e.isIrrotational) "YES (0)" else "NO", ""),
              Triple("Probe", "(${fmt(e.probeX)}, ${fmt(e.probeY)})", "m"),
            ),
            regimeLabel = if (e.isIrrotational) "IRROTATIONAL (ω=0)" else "ROTATIONAL (ω≠0)",
            interpretation = "Vorticity measures twice the local angular spin rate of an infinitesimal fluid element.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.CIRCULATION -> {
      val p = s.circulationParams
      when (val r = FluidAdvancedFacade.evaluateCirculation(p.preset, p.strength, p.contourRadiusM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Circulation(e),
            formattedMetrics = listOf(
              Triple("Γ = ∮u·ds", fmt(e.circulationCcw), "m²/s"),
              Triple("Stokes ref", fmt(e.expectedStokesGamma), "m²/s"),
              Triple("|ΔΓ| error", String.format(Locale.US, "%.1e", e.stokesDifference), ""),
              Triple("Contour R", String.format(Locale.US, "%.2f", e.contourRadiusM), "m"),
            ),
            regimeLabel = if (e.isSingularCoreEnclosed) "CORE ENCLOSED" else "STOKES EXACT",
            interpretation = "CCW line integral around the closed circle equals the enclosed vorticity flux per Stokes' theorem.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.IRROTATIONAL_ROTATIONAL -> {
      val p = s.rotationalCompParams
      when (val r = FluidAdvancedFacade.evaluateRotationalComparison(p.strength, p.probeRadiusM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.RotationalComparison(e),
            formattedMetrics = listOf(
              Triple("Free ω_z", fmt(e.freeVortexOmegaZ), "s⁻¹"),
              Triple("Free Γ", fmt(e.freeVortexGamma), "m²/s"),
              Triple("Solid ω_z", fmt(e.solidBodyOmegaZ), "s⁻¹"),
              Triple("Solid Γ", fmt(e.solidBodyGamma), "m²/s"),
            ),
            regimeLabel = "FREE VS SOLID",
            interpretation = "A fluid parcel orbiting in a free vortex does NOT spin about its own axis (ω = 0), yet Γ ≠ 0.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.POTENTIAL_FLOW -> {
      val p = s.potentialFlowParams
      when (val r = FluidAdvancedFacade.evaluatePotentialFlow(p.preset, p.freeStreamU, p.strength)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.PotentialFlow(e),
            formattedMetrics = listOf(
              Triple("Potential φ", fmt(e.samplePhi), "m²/s"),
              Triple("Stream ψ", fmt(e.samplePsi), "m²/s"),
              Triple("Speed |v|", fmt(e.sampleSpeed), "m/s"),
              Triple("Stagn. pts", "${e.stagnationPoints.size}", ""),
            ),
            regimeLabel = e.preset.label.uppercase(),
            interpretation = "Linear superposition solves ∇²φ = 0 and ∇²ψ = 0 simultaneously for inviscid 2D flow.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.LIFT_AND_DRAG -> {
      val p = s.liftDragParams
      when (val r = FluidAdvancedFacade.evaluateLiftDrag(p.fluid, p.speedMPerS, p.refAreaM2, p.cl, p.cd)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.LiftDrag(e),
            formattedMetrics = listOf(
              Triple("Lift L", fmt(e.liftForceN), "N"),
              Triple("Drag D", fmt(e.dragForceN), "N"),
              Triple("L / D ratio", e.lOverD?.let { String.format(Locale.US, "%.2f", it) } ?: "—", ""),
              Triple("Dynamic q", fmt(e.dynamicPressurePa), "Pa"),
            ),
            regimeLabel = "FORCE DECOMP.",
            interpretation = "Lift acts perpendicular to the freestream while drag opposes motion; both scale as ½ρv²A.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.MAGNUS_EFFECT -> {
      val p = s.magnusParams
      when (val r = FluidAdvancedFacade.evaluateMagnus(p.fluid, p.radiusM, p.freeStreamU, p.spinRpm)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Magnus(e),
            formattedMetrics = listOf(
              Triple("Lift / span", fmt(e.liftPerUnitSpanNPerM), "N/m"),
              Triple("Circ. Γ_cw", fmt(e.circulationCwM2PerS), "m²/s"),
              Triple("Spin", String.format(Locale.US, "%.0f", e.spinRpm), "rpm"),
              Triple("Direction", if (e.spinRpm > 5.0) "UP (+Y)" else if (e.spinRpm < -5.0) "DOWN (−Y)" else "ZERO", ""),
            ),
            regimeLabel = e.deflectionDirection,
            interpretation = "Spin speeds flow on one side and slows the other, generating transverse Kutta–Joukowski lift.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.AEROFOIL_WING_DYNAMICS -> {
      val p = s.aerofoilParams
      when (val r = FluidAdvancedFacade.evaluateAerofoil(p.alphaDeg, p.speedMPerS, 14.0, p.aspectRatio)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Aerofoil(e),
            formattedMetrics = listOf(
              Triple("C_L / C_D", "${String.format(Locale.US, "%.2f", e.cl)} / ${String.format(Locale.US, "%.3f", e.cdTotal)}", ""),
              Triple("L / D ratio", String.format(Locale.US, "%.1f", e.lOverD), ""),
              Triple("Induced C_Di", String.format(Locale.US, "%.4f", e.cdInduced), ""),
              Triple("Lift L", fmt(e.liftForceN), "N"),
            ),
            regimeLabel = if (e.isStalled) "STALL (α > 14°)" else "ATTACHED WING",
            interpretation = e.warningNote ?: "Higher aspect ratio AR reduces finite-wing induced drag C_Di = C_L²/(π·e·AR).",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.SHOCK_WAVES -> {
      val p = s.shockWaveParams
      when (val r = FluidAdvancedFacade.evaluateNormalShock(p.m1, p.gamma)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.NormalShock(e),
            formattedMetrics = listOf(
              Triple("M₁ → M₂", "${String.format(Locale.US, "%.2f", e.m1)} → ${String.format(Locale.US, "%.2f", e.m2)}", ""),
              Triple("P₂ / P₁", String.format(Locale.US, "%.2f", e.p2OverP1), ""),
              Triple("T₂/T₁ · ρ₂/ρ₁", "${String.format(Locale.US, "%.2f", e.t2OverT1)} · ${String.format(Locale.US, "%.2f", e.rho2OverRho1)}", ""),
              Triple("Δs / R", String.format(Locale.US, "%.3f", e.entropyJumpOverR), "≥ 0"),
            ),
            regimeLabel = "NORMAL SHOCK",
            interpretation = "Normal shocks compress supersonic flow abruptly to subsonic M₂ < 1 with irreversible entropy rise.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.SUPERSONIC_FLOW -> {
      val p = s.supersonicParams
      when (val r = FluidAdvancedFacade.evaluateSupersonicFlow(p.mach, FluidConstants.AIR_GAMMA, p.stagnationTempK)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.SupersonicFlow(e),
            formattedMetrics = listOf(
              Triple("Mach M", String.format(Locale.US, "%.2f", e.mach), ""),
              Triple("Mach angle μ", e.machAngleDeg?.let { String.format(Locale.US, "%.1f", it) } ?: "—", "°"),
              Triple("Flow speed v", fmt(e.flowSpeedMPerS), "m/s"),
              Triple("P / P₀", String.format(Locale.US, "%.3f", e.pOverP0), ""),
            ),
            regimeLabel = if (e.isSupersonic) "SUPERSONIC (M>1)" else if (e.mach == 1.0) "SONIC (M=1)" else "SUBSONIC (M<1)",
            interpretation = e.machAngleDeg?.let { "Acoustic waves coalesce into a Mach cone of half-angle μ = arcsin(1/M) = ${String.format(Locale.US, "%.1f", it)}°." }
              ?: "Subsonic disturbances propagate ahead of the body — no Mach cone forms.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    else -> FluidCi13Evaluator.evaluate(mode, s)
  }
}
