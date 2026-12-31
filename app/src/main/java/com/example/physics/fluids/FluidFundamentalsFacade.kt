package com.example.physics.fluids

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// ---- Presets for F1–F8 ----

enum class MatterSamplePreset(
  val label: String,
  val isFluid: Boolean,
  val phaseLabel: String,
  val densityKgM3: Double,
  val bulkModulusPa: Double,
  val dynamicViscosityPaS: Double,
  val shearModulusPa: Double?,
  val intermolecularNote: String,
) {
  STEEL_SOLID("Solid (Steel)", false, "SOLID", 7_850.0, 1.6e11, 0.0, 7.9e10, "Strong rigid lattice resists static shear without continuous flow."),
  WATER_LIQUID("Liquid (Water)", true, "LIQUID", FluidConstants.WATER_DENSITY_20C_KG_M3, 2.18e9, FluidConstants.WATER_MU_20C_PA_S, null, "Cohesive close packing keeps volume nearly constant while flowing under any sustained shear."),
  AIR_GAS("Gas (Air)", true, "GAS", FluidConstants.AIR_DENSITY_15C_KG_M3, FluidConstants.AIR_GAMMA * FluidConstants.ATM_PA, FluidConstants.AIR_MU_15C_PA_S, null, "Weakly interacting molecules expand to fill container; highly compressible."),
}

enum class FluidSubstancePreset(
  val label: String,
  val properties: FluidProperties,
) {
  FRESH_WATER("Fresh Water", FluidProperties.WATER_20C),
  SEAWATER("Seawater", FluidProperties("Seawater", 1_025.0, 1.08e-3, 2.34e9, 2339.0, FluidPhase.LIQUID)),
  ETHANOL("Ethanol", FluidProperties("Ethanol", 789.0, 1.20e-3, 0.90e9, 5800.0, FluidPhase.LIQUID)),
  OLIVE_OIL("Olive Oil", FluidProperties("Olive Oil", 915.0, 0.084, 1.6e9, 1.0, FluidPhase.LIQUID)),
  GLYCERIN("Glycerin", FluidProperties("Glycerin", 1_260.0, 1.49, 4.35e9, 0.01, FluidPhase.LIQUID)),
  MERCURY("Mercury", FluidProperties("Mercury", 13_546.0, 1.53e-3, 2.5e10, 0.16, FluidPhase.LIQUID)),
  AIR("Air (15°C)", FluidProperties.AIR_15C),
}

enum class DensityMaterialPreset(
  val label: String,
  val densityKgM3: Double,
  val defaultMassKg: Double,
  val defaultVolumeM3: Double,
) {
  ALUMINUM("Aluminum", 2_700.0, 2.7, 0.001),
  WATER("Water", 998.2, 0.9982, 0.001),
  OAK("Oak Wood", 750.0, 0.75, 0.001),
  IRON("Iron", 7_874.0, 7.874, 0.001),
  MERCURY("Mercury", 13_546.0, 13.546, 0.001),
  AIR("Air (15°C)", 1.225, 1.225, 1.0),
}

enum class GravityEnvironmentPreset(
  val label: String,
  val gravityMPerS2: Double,
) {
  EARTH("Earth (9.81)", FluidConstants.G0),
  MOON("Moon (1.62)", 1.62),
  MARS("Mars (3.72)", 3.72),
  JUPITER("Jupiter (24.79)", 24.79),
}

// ---- Result DTOs for F1–F8 ----

data class StatesOfMatterEval(
  val preset: MatterSamplePreset,
  val compressibilityPerPa: Double,
  val shearRateSInv: Double,
  val fluidShearStressPa: Double,
  val solidShearStrain: Double,
  val responseCurve: List<Pair<Double, Double>>, // (γ̇ or γ, τ Pa)
  val comparisonCompressionPctAt1MPa: Double,
  val scopeNote: String,
)

data class DensityEval(
  val massKg: Double,
  val volumeM3: Double,
  val densityKgM3: Double,
  val densityGPerCm3: Double,
  val densityLbPerFt3: Double,
  val specificWeightNPerM3: Double,
  val stratified: Boolean,
  val bottomDensityKgM3: Double,
  val profile: List<Pair<Double, Double>>, // (depth frac 0..1, ρ kg/m³)
  val scopeNote: String,
)

data class RelativeDensityEval(
  val sampleLabel: String,
  val sampleDensityKgM3: Double,
  val referenceLabel: String,
  val referenceDensityKgM3: Double,
  val relativeDensity: Double,
  val specificWeightNPerM3: Double,
  val floatsInReference: Boolean,
  val submergedFractionIfFloating: Double?,
  val scopeNote: String,
)

data class PressureEval(
  val forceN: Double,
  val areaM2: Double,
  val referenceAtmPa: Double,
  val gaugePressurePa: Double,
  val absolutePressurePa: Double,
  val pressureKPa: Double,
  val pressureBar: Double,
  val pressureAtm: Double,
  val pressurePsi: Double,
  val comparisonCurve: List<Pair<Double, Double>>, // (area m², P kPa)
  val scopeNote: String,
)

data class FluidLayerSummary(
  val preset: FluidSubstancePreset,
  val thicknessM: Double,
  val topGaugePa: Double,
  val bottomGaugePa: Double,
)

data class HydrostaticEval(
  val surfacePressurePa: Double,
  val gravityMPerS2: Double,
  val totalDepthM: Double,
  val queryDepthM: Double,
  val gaugePressureAtQueryPa: Double,
  val absolutePressureAtQueryPa: Double,
  val layers: List<FluidLayerSummary>,
  val depthProfileGaugeKPa: List<Pair<Double, Double>>, // (depth m, gauge kPa)
  val depthProfileAbsKPa: List<Pair<Double, Double>>, // (depth m, abs kPa)
  val scopeNote: String,
)

data class PressureDepthComparisonEval(
  val primary: HydrostaticEval,
  val secondary: HydrostaticEval,
  val primaryLabel: String,
  val secondaryLabel: String,
  val gaugeDiffAtQueryPa: Double,
  val ratioAtQuery: Double,
  val scopeNote: String,
)

data class PascalLawEval(
  val inputForceN: Double,
  val inputAreaM2: Double,
  val outputAreaM2: Double,
  val inputDisplacementM: Double,
  val efficiency: Double,
  val transmittedPressurePa: Double,
  val idealOutputForceN: Double,
  val actualOutputForceN: Double,
  val outputDisplacementM: Double,
  val displacedVolumeM3: Double,
  val volumeConservationErrorM3: Double,
  val idealMechanicalAdvantage: Double,
  val scopeNote: String,
)

data class HydraulicPressEval(
  val base: PascalLawEval,
  val strokeCount: Int,
  val totalInputWorkJ: Double,
  val totalUsefulOutputWorkJ: Double,
  val energyLossJ: Double,
  val cumulativeOutputLiftM: Double,
  val actualMechanicalAdvantage: Double,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for CI-9 Fluid Fundamentals (`F1–F8`).
 * Strictly reuses EF-8 [FluidMechanicsEngine], [FluidProperties], and [FluidConstants].
 * `F6` delegates directly to `F5`, and `F8` delegates directly to `F7`.
 */
object FluidFundamentalsFacade {

  private const val PA_TO_PSI = 1.0 / 6_894.757_293
  private const val KG_M3_TO_LB_FT3 = 0.062_427_96

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  // ---- F1: States of matter and fluids ----
  fun evaluateStatesOfMatter(
    preset: MatterSamplePreset = MatterSamplePreset.WATER_LIQUID,
    shearRateSInv: Double = 50.0,
    appliedStressPa: Double = 100_000.0,
  ): FluidResult<StatesOfMatterEval> {
    if (!shearRateSInv.isFinite() || shearRateSInv !in 0.0..500.0) {
      return err("shearRateSInv must be in [0, 500] s⁻¹")
    }
    if (!appliedStressPa.isFinite() || appliedStressPa < 0.0) {
      return err("appliedStressPa must be finite and >= 0")
    }
    val beta = 1.0 / preset.bulkModulusPa
    val compressionPctAt1MPa = (1.0e6 * beta * 100.0).coerceAtMost(100.0)
    val fluidTau = if (preset.isFluid) preset.dynamicViscosityPaS * shearRateSInv else 0.0
    val solidStrain = if (!preset.isFluid && preset.shearModulusPa != null) {
      appliedStressPa / preset.shearModulusPa
    } else 0.0

    val curve = (0..20).map { i ->
      val u = i / 20.0
      if (preset.isFluid) {
        val gDot = u * 200.0
        gDot to (preset.dynamicViscosityPaS * gDot)
      } else {
        val strain = u * 0.004
        val gMod = preset.shearModulusPa ?: 0.0
        strain to (gMod * strain)
      }
    }

    return FluidResult.Ok(
      StatesOfMatterEval(
        preset = preset,
        compressibilityPerPa = beta,
        shearRateSInv = shearRateSInv,
        fluidShearStressPa = fluidTau,
        solidShearStrain = solidStrain,
        responseCurve = curve,
        comparisonCompressionPctAt1MPa = compressionPctAt1MPa,
        scopeNote = "Distinguishes Hookean elastic solids (τ = Gγ) from Newtonian fluids (τ = μγ̇) that deform continuously under any nonzero shear stress. Real materials can exhibit viscoelastic or non-Newtonian effects.",
      ),
    )
  }

  // ---- F2: Density ----
  fun evaluateDensity(
    massKg: Double = 2.7,
    volumeM3: Double = 0.001,
    stratified: Boolean = false,
    stratificationDeltaKgM3: Double = 250.0,
  ): FluidResult<DensityEval> {
    if (!massKg.isFinite() || massKg < 0.0) return err("massKg must be finite and >= 0")
    if (!volumeM3.isFinite() || volumeM3 <= 0.0) return err("volumeM3 must be finite and > 0")
    if (!stratificationDeltaKgM3.isFinite() || stratificationDeltaKgM3 < 0.0) {
      return err("stratificationDeltaKgM3 must be >= 0")
    }
    val rho = massKg / volumeM3
    val bottomRho = if (stratified) rho + 0.5 * stratificationDeltaKgM3 else rho
    val profile = (0..16).map { i ->
      val z = i / 16.0
      val rz = if (stratified) rho + stratificationDeltaKgM3 * (z - 0.5) else rho
      z to max(0.0, rz)
    }
    return FluidResult.Ok(
      DensityEval(
        massKg = massKg,
        volumeM3 = volumeM3,
        densityKgM3 = rho,
        densityGPerCm3 = rho / 1000.0,
        densityLbPerFt3 = rho * KG_M3_TO_LB_FT3,
        specificWeightNPerM3 = rho * FluidConstants.G0,
        stratified = stratified,
        bottomDensityKgM3 = max(0.0, bottomRho),
        profile = profile,
        scopeNote = "Uniform average density ρ = m/V (SI kg/m³). Optional linear stratification illustrates non-uniform ρ(z) with identical mean density.",
      ),
    )
  }

  // ---- F3: Relative density ----
  fun evaluateRelativeDensity(
    sampleDensityKgM3: Double = 789.0,
    referenceDensityKgM3: Double = FluidConstants.WATER_DENSITY_20C_KG_M3,
    sampleLabel: String = "Sample",
    referenceLabel: String = "Water (20°C)",
  ): FluidResult<RelativeDensityEval> {
    if (!sampleDensityKgM3.isFinite() || sampleDensityKgM3 <= 0.0) {
      return err("sampleDensityKgM3 must be finite and > 0")
    }
    if (!referenceDensityKgM3.isFinite() || referenceDensityKgM3 <= 0.0) {
      return err("referenceDensityKgM3 must be finite and > 0")
    }
    val rd = sampleDensityKgM3 / referenceDensityKgM3
    val floats = rd < 1.0
    val subFrac = if (floats) rd else null
    return FluidResult.Ok(
      RelativeDensityEval(
        sampleLabel = sampleLabel,
        sampleDensityKgM3 = sampleDensityKgM3,
        referenceLabel = referenceLabel,
        referenceDensityKgM3 = referenceDensityKgM3,
        relativeDensity = rd,
        specificWeightNPerM3 = sampleDensityKgM3 * FluidConstants.G0,
        floatsInReference = floats,
        submergedFractionIfFloating = subFrac,
        scopeNote = "Relative density RD = ρ/ρ_ref is dimensionless and depends on the chosen reference substance (commonly water at 4°C/20°C for liquids, air for gases).",
      ),
    )
  }

  // ---- F4: Pressure ----
  fun evaluatePressure(
    forceN: Double = 1_200.0,
    areaM2: Double = 0.04,
    referenceAtmPa: Double = FluidConstants.ATM_PA,
  ): FluidResult<PressureEval> {
    if (!forceN.isFinite() || forceN < 0.0) return err("forceN must be finite and >= 0")
    if (!areaM2.isFinite() || areaM2 <= 0.0) return err("areaM2 must be finite and > 0")
    if (!referenceAtmPa.isFinite() || referenceAtmPa < 0.0) return err("referenceAtmPa must be >= 0")
    val gaugePa = forceN / areaM2
    val absPa = referenceAtmPa + gaugePa
    val curve = (0..24).map { i ->
      val a = (0.01 + 0.19 * i / 24.0)
      a to (forceN / a / 1000.0)
    }
    return FluidResult.Ok(
      PressureEval(
        forceN = forceN,
        areaM2 = areaM2,
        referenceAtmPa = referenceAtmPa,
        gaugePressurePa = gaugePa,
        absolutePressurePa = absPa,
        pressureKPa = gaugePa / 1000.0,
        pressureBar = gaugePa / 1e5,
        pressureAtm = gaugePa / FluidConstants.ATM_PA,
        pressurePsi = gaugePa * PA_TO_PSI,
        comparisonCurve = curve,
        scopeNote = "Uniform normal stress P = F⊥/A (SI Pa = N/m²). Clearly separates gauge pressure (ΔP above ambient P₀) from absolute pressure (P₀ + ΔP).",
      ),
    )
  }

  // ---- F5: Hydrostatic pressure (reuses EF-8 FluidMechanicsEngine.hydrostaticPressure) ----
  fun evaluateHydrostaticPressure(
    layer1: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    layer1DepthM: Double = 6.0,
    queryDepthM: Double = 4.0,
    surfacePressurePa: Double = FluidConstants.ATM_PA,
    gravityMPerS2: Double = FluidConstants.G0,
    layer2: FluidSubstancePreset? = null,
    layer2DepthM: Double = 0.0,
    layer3: FluidSubstancePreset? = null,
    layer3DepthM: Double = 0.0,
  ): FluidResult<HydrostaticEval> {
    if (!layer1DepthM.isFinite() || layer1DepthM <= 0.0) return err("layer1DepthM must be > 0")
    if (!layer2DepthM.isFinite() || layer2DepthM < 0.0) return err("layer2DepthM must be >= 0")
    if (!layer3DepthM.isFinite() || layer3DepthM < 0.0) return err("layer3DepthM must be >= 0")
    if (!surfacePressurePa.isFinite() || surfacePressurePa < 0.0) return err("surfacePressurePa must be >= 0")
    if (!gravityMPerS2.isFinite() || gravityMPerS2 < 0.0) return err("gravityMPerS2 must be >= 0")

    val defs = buildList {
      add(layer1 to layer1DepthM)
      if (layer2 != null && layer2DepthM > 0.0) add(layer2 to layer2DepthM)
      if (layer3 != null && layer3DepthM > 0.0) add(layer3 to layer3DepthM)
    }
    val totalDepth = defs.sumOf { it.second }
    val clampedQuery = queryDepthM.coerceIn(0.0, totalDepth)

    val layers = mutableListOf<FluidLayerSummary>()
    var cumAbs = surfacePressurePa
    var remaining = clampedQuery
    var absAtQuery = surfacePressurePa

    for ((preset, thickness) in defs) {
      val topGauge = cumAbs - surfacePressurePa
      val botRes = FluidMechanicsEngine.hydrostaticPressure(
        densityKgM3 = preset.properties.densityKgM3,
        depthM = thickness,
        surfacePressurePa = cumAbs,
        gravityMPerS2 = gravityMPerS2,
      )
      val botAbs = when (botRes) {
        is FluidResult.Ok -> botRes.value
        is FluidResult.Err -> return botRes
      }
      if (remaining > 0.0) {
        val dz = min(remaining, thickness)
        val qRes = FluidMechanicsEngine.hydrostaticPressure(
          densityKgM3 = preset.properties.densityKgM3,
          depthM = dz,
          surfacePressurePa = cumAbs,
          gravityMPerS2 = gravityMPerS2,
        )
        if (qRes is FluidResult.Ok) absAtQuery = qRes.value
        remaining -= dz
      }
      layers.add(FluidLayerSummary(preset, thickness, topGauge, botAbs - surfacePressurePa))
      cumAbs = botAbs
    }

    val profGauge = mutableListOf<Pair<Double, Double>>()
    val profAbs = mutableListOf<Pair<Double, Double>>()
    var zStart = 0.0
    var pStart = surfacePressurePa
    profGauge.add(0.0 to 0.0)
    profAbs.add(0.0 to surfacePressurePa / 1000.0)
    for (l in layers) {
      val pEnd = surfacePressurePa + l.bottomGaugePa
      profGauge.add((zStart + l.thicknessM) to l.bottomGaugePa / 1000.0)
      profAbs.add((zStart + l.thicknessM) to pEnd / 1000.0)
      zStart += l.thicknessM
      pStart = pEnd
    }

    return FluidResult.Ok(
      HydrostaticEval(
        surfacePressurePa = surfacePressurePa,
        gravityMPerS2 = gravityMPerS2,
        totalDepthM = totalDepth,
        queryDepthM = clampedQuery,
        gaugePressureAtQueryPa = absAtQuery - surfacePressurePa,
        absolutePressureAtQueryPa = absAtQuery,
        layers = layers,
        depthProfileGaugeKPa = profGauge,
        depthProfileAbsKPa = profAbs,
        scopeNote = "Computed via EF-8 FluidMechanicsEngine.hydrostaticPressure assuming incompressible static equilibrium across up to 3 immiscible layers; independent of container shape.",
      ),
    )
  }

  // ---- F6: Pressure variation with depth (explicitly reuses F5 — zero duplication) ----
  fun evaluatePressureWithDepth(
    fluidA: FluidSubstancePreset = FluidSubstancePreset.FRESH_WATER,
    fluidB: FluidSubstancePreset = FluidSubstancePreset.SEAWATER,
    maxDepthM: Double = 20.0,
    queryDepthM: Double = 10.0,
    gravityA: Double = FluidConstants.G0,
    gravityB: Double = FluidConstants.G0,
    surfacePressurePa: Double = FluidConstants.ATM_PA,
  ): FluidResult<PressureDepthComparisonEval> {
    val resA = evaluateHydrostaticPressure(fluidA, maxDepthM, queryDepthM, surfacePressurePa, gravityA)
    val a = when (resA) {
      is FluidResult.Ok -> resA.value
      is FluidResult.Err -> return resA
    }
    val resB = evaluateHydrostaticPressure(fluidB, maxDepthM, queryDepthM, surfacePressurePa, gravityB)
    val b = when (resB) {
      is FluidResult.Ok -> resB.value
      is FluidResult.Err -> return resB
    }
    val diff = b.gaugePressureAtQueryPa - a.gaugePressureAtQueryPa
    val ratio = if (a.gaugePressureAtQueryPa > 0.0) b.gaugePressureAtQueryPa / a.gaugePressureAtQueryPa else 1.0
    return FluidResult.Ok(
      PressureDepthComparisonEval(
        primary = a,
        secondary = b,
        primaryLabel = fluidA.label,
        secondaryLabel = fluidB.label,
        gaugeDiffAtQueryPa = diff,
        ratioAtQuery = ratio,
        scopeNote = "Reuses F5 hydrostatic solver directly to compare gauge (ρgh) and absolute (P₀ + ρgh) pressure curves between two fluid/gravity configurations.",
      ),
    )
  }

  // ---- F7: Pascal's law (reuses EF-8 FluidMechanicsEngine.hydraulicPress) ----
  fun evaluatePascalLaw(
    inputForceN: Double = 250.0,
    inputAreaM2: Double = 0.01,
    outputAreaM2: Double = 0.12,
    inputDisplacementM: Double = 0.20,
    efficiency: Double = 1.0,
  ): FluidResult<PascalLawEval> {
    if (!inputForceN.isFinite() || inputForceN < 0.0) return err("inputForceN must be finite and >= 0")
    if (!inputDisplacementM.isFinite() || inputDisplacementM < 0.0) return err("inputDisplacementM must be >= 0")
    if (!efficiency.isFinite() || efficiency !in 0.50..1.0) {
      return err("efficiency must be in [0.50, 1.0]")
    }
    val res = FluidMechanicsEngine.hydraulicPress(inputForceN, inputAreaM2, outputAreaM2, inputDisplacementM)
    val press = when (res) {
      is FluidResult.Ok -> res.value
      is FluidResult.Err -> return res
    }
    val vIn = inputAreaM2 * inputDisplacementM
    val vOut = outputAreaM2 * press.outputDisplacementM
    return FluidResult.Ok(
      PascalLawEval(
        inputForceN = inputForceN,
        inputAreaM2 = inputAreaM2,
        outputAreaM2 = outputAreaM2,
        inputDisplacementM = inputDisplacementM,
        efficiency = efficiency,
        transmittedPressurePa = press.pressurePa,
        idealOutputForceN = press.outputForceN,
        actualOutputForceN = press.outputForceN * efficiency,
        outputDisplacementM = press.outputDisplacementM,
        displacedVolumeM3 = vIn,
        volumeConservationErrorM3 = abs(vIn - vOut),
        idealMechanicalAdvantage = press.forceRatio,
        scopeNote = "Reuses EF-8 FluidMechanicsEngine.hydraulicPress. Pressure ΔP = F₁/A₁ transmits equally throughout the enclosed incompressible fluid; fluid volume satisfies A₁d₁ = A₂d₂.",
      ),
    )
  }

  // ---- F8: Hydraulic press (explicitly reuses F7 — zero duplication) ----
  fun evaluateHydraulicPress(
    inputForceN: Double = 300.0,
    inputAreaM2: Double = 0.008,
    outputAreaM2: Double = 0.16,
    strokeLengthM: Double = 0.18,
    strokeCount: Int = 5,
    efficiency: Double = 0.90,
  ): FluidResult<HydraulicPressEval> {
    if (strokeCount !in 1..50) return err("strokeCount must be in 1..50")
    val baseRes = evaluatePascalLaw(inputForceN, inputAreaM2, outputAreaM2, strokeLengthM, efficiency)
    val base = when (baseRes) {
      is FluidResult.Ok -> baseRes.value
      is FluidResult.Err -> return baseRes
    }
    val wIn = inputForceN * strokeLengthM * strokeCount
    val wOut = base.actualOutputForceN * base.outputDisplacementM * strokeCount
    val ama = base.idealMechanicalAdvantage * efficiency
    return FluidResult.Ok(
      HydraulicPressEval(
        base = base,
        strokeCount = strokeCount,
        totalInputWorkJ = wIn,
        totalUsefulOutputWorkJ = wOut,
        energyLossJ = max(0.0, wIn - wOut),
        cumulativeOutputLiftM = base.outputDisplacementM * strokeCount,
        actualMechanicalAdvantage = ama,
        scopeNote = "Reuses F7 Pascal's-law model directly. Force is multiplied by A₂/A₁ while displacement shrinks by A₁/A₂ so ideal work is conserved (no free energy); η < 1 accounts for seal friction & minor compressibility.",
      ),
    )
  }
}
