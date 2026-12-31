package com.example.ui.fluids

import androidx.compose.runtime.Immutable
import com.example.physics.fluids.*
import com.example.physics.mechanics.SolutionOrigin
import java.util.Locale
import kotlin.math.abs

// ---- Isolated parameter models for CI-13 Fluid Mechanics (F69–F79) ----

@Immutable data class HypersonicParams(val mach: Double = 7.0, val freestreamTempK: Double = 220.0, val noseRadiusM: Double = 0.25, val isTurbulentBL: Boolean = false)
@Immutable data class CavitationParams(val upstreamPressureKPa: Double = 120.0, val freestreamSpeedMPerS: Double = 6.0, val areaRatio: Double = 0.42, val vaporPressureKPa: Double = 2.34)
@Immutable data class FluidInstabilityParams(val growthRatePerS: Double = 0.8, val wavenumberPerM: Double = 4.0, val evalTimeS: Double = 1.5)
@Immutable data class RayleighTaylorParams(val rhoUpperKgM3: Double = 1_000.0, val rhoLowerKgM3: Double = 600.0, val wavenumberPerM: Double = 25.0, val surfaceTensionNPerM: Double = 0.05)
@Immutable data class KelvinHelmholtzParams(val shearVelocityMPerS: Double = 8.0, val wavenumberPerM: Double = 15.0, val surfaceTensionNPerM: Double = 0.0728)
@Immutable data class CfdCavityParams(val gridSize: Int = 13, val reynoldsTarget: Double = 40.0, val maxTimeSteps: Int = 200)
@Immutable data class MultiphaseParams(val kind: MultiphaseKind = MultiphaseKind.GAS_LIQUID, val dispersedFraction: Double = 0.25, val particleDiameterMm: Double = 3.0)
@Immutable data class FsiParams(val flowSpeedMPerS: Double = 8.0, val stiffnessNPerM: Double = 45.0, val dampingNsPerM: Double = 1.6)
@Immutable data class ShallowWaterParams(val leftDepthM: Double = 2.4, val rightDepthM: Double = 0.4, val evalTimeS: Double = 0.9)
@Immutable data class OpenChannelParams(val shape: ChannelShapePreset = ChannelShapePreset.RECTANGULAR, val bedSlope: Double = 0.002, val dischargeM3PerS: Double = 6.0, val manningN: Double = 0.015)
@Immutable data class HydraulicJumpParams(val depth1M: Double = 0.4, val velocity1MPerS: Double = 5.5)

/** Evaluates CI-13 modes `F69–F79` strictly via [FluidCi13Facade]. */
internal object FluidCi13Evaluator {

  private fun err(msg: String) = FluidDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  private fun fmt(v: Double): String = when {
    !v.isFinite() -> "—"
    v == 0.0 -> "0"
    abs(v) >= 1e5 || abs(v) < 1e-2 -> String.format(Locale.US, "%.2e", v)
    abs(v) >= 100.0 -> String.format(Locale.US, "%.1f", v)
    else -> String.format(Locale.US, "%.3f", v)
  }

  fun evaluate(mode: FluidMode, s: FluidUiState): FluidDisplaySnapshot = when (mode) {
    FluidMode.HYPERSONIC_FLOW -> {
      val p = s.hypersonicParams
      when (val r = FluidCi13Facade.evaluateHypersonicFlow(p.mach, p.freestreamTempK, noseRadiusM = p.noseRadiusM, isTurbulentBL = p.isTurbulentBL)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.HypersonicFlow(e),
            formattedMetrics = listOf(
              Triple("Mach M → M₂", "${fmt(e.mach)} → ${fmt(e.shockM2)}", ""),
              Triple("Stagnation T₀", fmt(e.stagnationTempK), "K"),
              Triple("Recovery T_aw", fmt(e.recoveryTempK), "K"),
              Triple("Heat flux q_s", fmt(e.illustrativeHeatFluxWm2 / 1_000.0), "kW/m²"),
            ),
            regimeLabel = e.regimeLabel,
            interpretation = "Mach cone narrows to μ = ${String.format(Locale.US, "%.1f", e.machAngleDeg)}°; ideal-gas stagnation temperature scales as M² while post-shock ρ₂/ρ₁ approaches ${(e.gamma + 1.0) / (e.gamma - 1.0)}.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.CAVITATION -> {
      val p = s.cavitationParams
      when (val r = FluidCi13Facade.evaluateCavitation(p.upstreamPressureKPa, p.freestreamSpeedMPerS, p.areaRatio, p.vaporPressureKPa)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Cavitation(e),
            formattedMetrics = listOf(
              Triple("Cavitation σ", String.format(Locale.US, "%.2f", e.cavitationNumber), ""),
              Triple("Inception σ_i", String.format(Locale.US, "%.2f", e.inceptionSigma), ""),
              Triple("Throat P_min", fmt(e.localMinPressurePa / 1_000.0), "kPa"),
              Triple("Vapor P_v", fmt(e.vaporPressureKPa), "kPa"),
            ),
            regimeLabel = if (e.isCavitating) "CAVITATION RISK" else "NON-CAVITATING",
            interpretation = if (e.isCavitating) {
              "Throat pressure drops below P_v: vapor cavities form and collapse violently downstream as pressure recovers."
            } else {
              "Local minimum pressure remains safely above vapor pressure P_v — no vapor inception predicted."
            },
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.FLUID_INSTABILITIES -> {
      val p = s.instabilityParams
      when (val r = FluidCi13Facade.evaluateFluidInstability(p.growthRatePerS, p.wavenumberPerM, evalTimeS = p.evalTimeS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.FluidInstability(e),
            formattedMetrics = listOf(
              Triple("Growth σ", fmt(e.growthRatePerS), "s⁻¹"),
              Triple("Wavelength λ", fmt(e.wavelengthM), "m"),
              Triple("Amp η(t)", fmt(e.currentAmplitudeM), "m"),
              Triple("Time t", fmt(e.evalTimeS), "s"),
            ),
            regimeLabel = e.regime.label,
            interpretation = "Sign of growth rate σ governs perturbation fate: σ < 0 decays, σ ≈ 0 persists marginally, σ > 0 grows exponentially in the linear regime.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.RAYLEIGH_TAYLOR -> {
      val p = s.rayleighTaylorParams
      when (val r = FluidCi13Facade.evaluateRayleighTaylor(p.rhoUpperKgM3, p.rhoLowerKgM3, p.wavenumberPerM, p.surfaceTensionNPerM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.RayleighTaylor(e),
            formattedMetrics = listOf(
              Triple("Atwood A", String.format(Locale.US, "%.3f", e.atwoodNumber), ""),
              Triple("Growth σ", fmt(e.growthRatePerS), "s⁻¹"),
              Triple("Cutoff k_c", e.criticalWavenumberPerM?.let { fmt(it) } ?: "—", "m⁻¹"),
              Triple("Amp η/η₀", fmt(e.amplitudeRatio), "×"),
            ),
            regimeLabel = e.regime.label,
            interpretation = if (e.atwoodNumber <= 0.0) {
              "Lighter fluid rests over denser fluid (A ≤ 0): gravitationally stable."
            } else {
              "Heavy fluid above light fluid drives instability for k < k_c; surface tension stabilizes shorter wavelengths."
            },
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.KELVIN_HELMHOLTZ -> {
      val p = s.kelvinHelmholtzParams
      when (val r = FluidCi13Facade.evaluateKelvinHelmholtz(shearVelocityMPerS = p.shearVelocityMPerS, wavenumberPerM = p.wavenumberPerM, surfaceTensionNPerM = p.surfaceTensionNPerM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.KelvinHelmholtz(e),
            formattedMetrics = listOf(
              Triple("Shear ΔU", fmt(e.shearVelocityMPerS), "m/s"),
              Triple("Critical ΔU_c", fmt(e.criticalShearVelocityMPerS), "m/s"),
              Triple("Growth ω_i", fmt(e.growthRatePerS), "s⁻¹"),
              Triple("Wavenumber k", fmt(e.wavenumberPerM), "m⁻¹"),
            ),
            regimeLabel = e.regime.label,
            interpretation = if (e.growthRatePerS > 0.0) {
              "Velocity shear exceeds critical threshold ΔU_c: linear perturbations grow (prior to nonlinear roll-up)."
            } else {
              "Gravity and surface tension stabilize the interface below ΔU_c."
            },
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.CFD -> {
      val p = s.cfdCavityParams
      when (val r = FluidCi13Facade.evaluateCfdCavity(p.gridSize, reynoldsTarget = p.reynoldsTarget, maxTimeSteps = p.maxTimeSteps)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.CfdCavity(e),
            formattedMetrics = listOf(
              Triple("Grid · Re", "${e.gridSize}×${e.gridSize} · ${fmt(e.reynoldsNumber)}", ""),
              Triple("Steps", "${e.timeStepsTaken}", if (e.converged) "conv" else "cap"),
              Triple("CFL / Diff", "${fmt(e.finalCourantNumber)} / ${fmt(e.finalDiffusionNumber)}", ""),
              Triple("Max |∇·u|", fmt(e.maxAbsDivergence), "s⁻¹"),
            ),
            regimeLabel = if (e.converged) "CONVERGED" else "STEP-LIMITED",
            interpretation = "Primary vortex center at (${String.format(Locale.US, "%.2f", e.primaryVortexCenter.x)}, ${String.format(Locale.US, "%.2f", e.primaryVortexCenter.y)}) with ψ_min = ${fmt(e.minStreamFunction)}.",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.MULTIPHASE_FLOW -> {
      val p = s.multiphaseParams
      when (val r = FluidCi13Facade.evaluateMultiphaseFlow(p.kind, p.dispersedFraction, particleDiameterMm = p.particleDiameterMm)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.MultiphaseFlow(e),
            formattedMetrics = listOf(
              Triple("Mixture ρ_m", fmt(e.mixtureDensityKgM3), "kg/m³"),
              Triple("Fraction α", String.format(Locale.US, "%.2f", e.dispersedVolumeFraction), ""),
              Triple("Slip v_slip", fmt(e.slipVelocityMPerS), "m/s"),
              Triple("Bond Bo", e.bondNumber?.let { fmt(it) } ?: "—", ""),
            ),
            regimeLabel = e.flowRegimeLabel,
            interpretation = "${e.kind.dispersedLabel} dispersed in ${e.kind.continuousLabel}; mixture velocity j_m = ${fmt(e.mixtureVelocityMPerS)} m/s.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    FluidMode.FLUID_STRUCTURE_INTERACTION -> {
      val p = s.fsiParams
      when (val r = FluidCi13Facade.evaluateFsi(p.flowSpeedMPerS, p.stiffnessNPerM, p.dampingNsPerM)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.Fsi(e),
            formattedMetrics = listOf(
              Triple("1-Way x_eq", fmt(e.oneWaySteadyDispM * 100.0), "cm"),
              Triple("2-Way Peak", fmt(e.twoWayPeakDispM * 100.0), "cm"),
              Triple("Struct f_n", fmt(e.naturalFreqHz), "Hz"),
              Triple("ω_n·dt", String.format(Locale.US, "%.2f", e.stabilityMetric), if (e.isStableStep) "OK" else "WARN"),
            ),
            regimeLabel = if (e.isStableStep) "COUPLED 1-WAY vs 2-WAY" else "STIFF STEP WARNING",
            interpretation = "Two-way coupling evaluates drag with relative wind (U − ẋ), adding aerodynamic damping compared to uncoupled one-way loading.",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.SHALLOW_WATER_EQUATIONS -> {
      val p = s.shallowWaterParams
      when (val r = FluidCi13Facade.evaluateShallowWater(p.leftDepthM, p.rightDepthM, p.evalTimeS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.ShallowWater(e),
            formattedMetrics = listOf(
              Triple("Steps · t", "${e.timeStepsTaken} · ${fmt(e.evalTimeS)} s", ""),
              Triple("Max CFL", String.format(Locale.US, "%.2f", e.maxCourantNumber), "≤ 0.4"),
              Triple("Max Fr", String.format(Locale.US, "%.2f", e.maxFroudeNumber), ""),
              Triple("Mass err", fmt(e.massErrorRel * 100.0), "%"),
            ),
            regimeLabel = "CONSERVATIVE DAM-BREAK",
            interpretation = "Dam-break releases a rarefaction fan upstream and a bore downstream while conserving total water mass within floating-point tolerance.",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.OPEN_CHANNEL_FLOW -> {
      val p = s.openChannelParams
      when (val r = FluidCi13Facade.evaluateOpenChannel(p.shape, bedSlope = p.bedSlope, manningN = p.manningN, dischargeM3PerS = p.dischargeM3PerS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.OpenChannel(e),
            formattedMetrics = listOf(
              Triple("Normal y_n", fmt(e.normalDepthM), "m"),
              Triple("Velocity v", fmt(e.velocityMPerS), "m/s"),
              Triple("Froude Fr", String.format(Locale.US, "%.2f", e.froudeNumber), ""),
              Triple("Radius R_h", fmt(e.hydraulicRadiusM), "m"),
            ),
            regimeLabel = e.flowRegimeLabel,
            interpretation = "${e.shape.label} y_n = ${fmt(e.normalDepthM)} m vs ${e.companionShapeLabel} y_n = ${fmt(e.companionNormalDepthM)} m for identical Q, S₀, and n.",
            edgeNote = e.scopeNote,
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          )
        }
      }
    }

    FluidMode.HYDRAULIC_JUMPS -> {
      val p = s.hydraulicJumpParams
      when (val r = FluidCi13Facade.evaluateHydraulicJump(p.depth1M, p.velocity1MPerS)) {
        is FluidResult.Err -> err(r.failure.toString())
        is FluidResult.Ok -> r.value.let { e ->
          FluidDisplaySnapshot(
            payload = FluidVisualPayload.HydraulicJump(e),
            formattedMetrics = listOf(
              Triple("Fr₁ → Fr₂", "${String.format(Locale.US, "%.2f", e.fr1)} → ${String.format(Locale.US, "%.2f", e.fr2)}", ""),
              Triple("y₁ → y₂", "${fmt(e.depth1M)} → ${fmt(e.depth2M)}", "m"),
              Triple("Head loss ΔE", fmt(e.headLossM), "m"),
              Triple("Power loss", fmt(e.powerDissipatedWPerM / 1_000.0), "kW/m"),
            ),
            regimeLabel = e.jumpClassification,
            interpretation = "Momentum is conserved across the jump while specific energy drops irreversibly from E₁ = ${fmt(e.specificEnergy1M)} m to E₂ = ${fmt(e.specificEnergy2M)} m.",
            edgeNote = e.scopeNote,
          )
        }
      }
    }

    else -> err("Unhandled FluidMode: $mode")
  }
}
