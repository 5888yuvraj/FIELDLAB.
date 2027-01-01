package com.example.physics.thermodynamics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.ThermalDistributions
import com.example.physics.foundations.UnitsConverter
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.ScalarRootConfig
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM macroscopic thermodynamics, heat transfer, and kinetic-theory engine covering
 * authoritative Branch T concepts **T1–T80** (Groups T-A through T-D).
 *
 * Sign convention: **`ΔU = Q - W`** (`Q > 0` heat added to system, `W > 0` work done by system).
 * Coherent SI units throughout. Reuses [PhysicalConstants], [UnitsConverter],
 * [ThermalDistributions], [Quadrature], and [ScalarRootFinder].
 *
 * Note: For 2D transient conductive heat PDEs (`∂T/∂t = α ∇²T`), reuse EF-5's
 * `com.example.physics.foundations.Heat2DSolver` rather than duplicating finite-volume solvers.
 */
object ThermodynamicsEngine {
  private val R = PhysicalConstants.MOLAR_GAS_CONSTANT_R
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val NA = PhysicalConstants.AVOGADRO_CONSTANT_NA
  private val H = PhysicalConstants.PLANCK_CONSTANT_H
  private val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private val SIGMA_SB = PhysicalConstants.STEFAN_BOLTZMANN_SIGMA
  private val C1 = PhysicalConstants.FIRST_RADIATION_C1
  private val C2 = PhysicalConstants.SECOND_RADIATION_C2
  private val WIEN_B = PhysicalConstants.WIEN_DISPLACEMENT_B

  /** Wien peak constant in frequency form: `x = 2.82143937212207889` solves `3(1 - e⁻ˣ) = x`. */
  private const val WIEN_FREQUENCY_ROOT: Double = 2.821_439_372_122_078_9

  // ---------------------------------------------------------------------------
  // Group T-A (T1–T15): Temperature, Expansion, Calorimetry, Phase Transitions
  // ---------------------------------------------------------------------------

  /** Converts temperature across Kelvin, Celsius, Fahrenheit, and Rankine via [UnitsConverter]. */
  fun convertTemperature(
    value: Double,
    from: com.example.physics.foundations.PhysicalUnit.AffineUnit,
    to: com.example.physics.foundations.PhysicalUnit.AffineUnit,
  ): ThermoResult<Double> =
    when (val res = UnitsConverter.tryConvert(value, from, to)) {
      is com.example.physics.foundations.UnitConversionResult.Ok -> ThermoResult.Ok(res.value)
      is com.example.physics.foundations.UnitConversionResult.Err ->
        ThermoResult.Err(ThermoFailure.UnphysicalState(res.failure.toString()))
    }

  /** Checks zeroth-law thermal equilibrium between two bodies within absolute tolerance [tolK]. */
  fun inThermalEquilibrium(t1K: Double, t2K: Double, tolK: Double = 1e-6): ThermoResult<Boolean> {
    if (!t1K.isFinite() || !t2K.isFinite() || !tolK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Temperatures and tolerance must be finite"))
    }
    if (t1K < 0.0 || t2K < 0.0 || tolK < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Absolute temperatures and tolerance must be >= 0"))
    }
    return ThermoResult.Ok(abs(t1K - t2K) <= tolK)
  }

  /** Linear thermal expansion `ΔL = L₀ α ΔT` (isotropic small-strain approximation). */
  fun linearExpansion(initialLengthM: Double, alphaPerK: Double, deltaTK: Double): ThermoResult<ThermalExpansionResult> =
    isotropicExpansion(initialLengthM, alphaPerK, deltaTK, multiplier = 1.0)

  /** Area thermal expansion `ΔA = A₀ (2 α) ΔT` (first-order isotropic approximation). */
  fun areaExpansion(initialAreaM2: Double, alphaPerK: Double, deltaTK: Double): ThermoResult<ThermalExpansionResult> =
    isotropicExpansion(initialAreaM2, alphaPerK, deltaTK, multiplier = 2.0)

  /** Volume thermal expansion `ΔV = V₀ β ΔT` (pass `β = 3 α` for isotropic solids). */
  fun volumeExpansion(initialVolumeM3: Double, betaPerK: Double, deltaTK: Double): ThermoResult<ThermalExpansionResult> =
    isotropicExpansion(initialVolumeM3, betaPerK, deltaTK, multiplier = 1.0)

  private fun isotropicExpansion(
    initial: Double,
    coeffPerK: Double,
    deltaTK: Double,
    multiplier: Double,
  ): ThermoResult<ThermalExpansionResult> {
    if (!initial.isFinite() || !coeffPerK.isFinite() || !deltaTK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Expansion inputs must be finite"))
    }
    if (initial < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Initial measure must be >= 0, got $initial"))
    }
    val frac = multiplier * coeffPerK * deltaTK
    val finalMeasure = initial * (1.0 + frac)
    if (finalMeasure < 0.0) {
      return ThermoResult.Err(ThermoFailure.UnphysicalState("Expansion produced negative dimension: $finalMeasure"))
    }
    return ThermoResult.Ok(
      ThermalExpansionResult(
        initialMeasure = initial,
        deltaMeasure = initial * frac,
        finalMeasure = finalMeasure,
        fractionalChange = frac,
      ),
    )
  }

  /**
   * Pure-water density near 0–40 °C at 1 atm (Kell empirical formulation — **not** an exact law;
   * accurately captures the anomalous density maximum at `≈ 3.98 °C`, T9).
   */
  fun waterDensityAt1AtmKgPerM3(temperatureC: Double): ThermoResult<Double> {
    if (!temperatureC.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("temperatureC must be finite"))
    }
    if (temperatureC < 0.0 || temperatureC > 100.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Empirical water density valid for [0, 100] °C, got $temperatureC"))
    }
    val t = temperatureC
    // Tanaka et al. (2001) CIPM standard approximation for air-free pure water at 101325 Pa
    val a1 = -3.983035
    val a2 = 301.797
    val a3 = 522528.9
    val a4 = 69.34881
    val a5 = 999.974950
    val rho = a5 * (1.0 - ((t + a1) * (t + a1) * (t + a2)) / (a3 * (t + a4)))
    return ThermoResult.Ok(rho)
  }

  /** Sensible heat transfer `Q = m c ΔT` (constant specific heat approximation). */
  fun sensibleHeatJ(massKg: Double, specificHeatJPerKgK: Double, deltaTK: Double): ThermoResult<Double> {
    if (!massKg.isFinite() || !specificHeatJPerKgK.isFinite() || !deltaTK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Inputs must be finite"))
    }
    if (massKg < 0.0 || specificHeatJPerKgK < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("mass and specificHeat must be >= 0"))
    }
    return ThermoResult.Ok(massKg * specificHeatJPerKgK * deltaTK)
  }

  /** Latent heat of phase transition `Q = m L` (`L > 0` for absorption: melting/vaporization). */
  fun latentHeatJ(massKg: Double, latentHeatJPerKg: Double): ThermoResult<Double> {
    if (!massKg.isFinite() || !latentHeatJPerKg.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Inputs must be finite"))
    }
    if (massKg < 0.0 || latentHeatJPerKg < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("mass and latent heat must be >= 0"))
    }
    return ThermoResult.Ok(massKg * latentHeatJPerKg)
  }

  /** Entropy change of a reversible isothermal phase transition `ΔS = Q / T = m L / T`. */
  fun phaseTransitionEntropyJPerK(
    massKg: Double,
    latentHeatJPerKg: Double,
    transitionTempK: Double,
  ): ThermoResult<Double> {
    if (!transitionTempK.isFinite() || transitionTempK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("transitionTempK must be finite and > 0"))
    }
    return when (val q = latentHeatJ(massKg, latentHeatJPerKg)) {
      is ThermoResult.Err -> q
      is ThermoResult.Ok -> ThermoResult.Ok(q.value / transitionTempK)
    }
  }

  /** Clausius–Clapeyron slope `dP/dT = ΔH / (T ΔV)` (Pa/K). */
  fun clausiusClapeyronSlope(
    latentHeatJ: Double,
    temperatureK: Double,
    deltaVolumeM3: Double,
  ): ThermoResult<Double> {
    if (!latentHeatJ.isFinite() || !temperatureK.isFinite() || !deltaVolumeM3.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Clausius–Clapeyron inputs must be finite"))
    }
    if (temperatureK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("temperatureK must be > 0"))
    }
    if (deltaVolumeM3 == 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("deltaVolumeM3 must be nonzero"))
    }
    return ThermoResult.Ok(latentHeatJ / (temperatureK * deltaVolumeM3))
  }

  /** Integrated Clausius–Clapeyron vapor pressure `P₂ = P₁ exp(-(ΔH_vap / R)(1/T₂ - 1/T₁))`. */
  fun clausiusClapeyronPressurePa(
    p1Pa: Double,
    t1K: Double,
    t2K: Double,
    molarEnthalpyVapJPerMol: Double,
  ): ThermoResult<Double> {
    if (!p1Pa.isFinite() || !t1K.isFinite() || !t2K.isFinite() || !molarEnthalpyVapJPerMol.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Inputs must be finite"))
    }
    if (p1Pa <= 0.0 || t1K <= 0.0 || t2K <= 0.0 || molarEnthalpyVapJPerMol <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("p1, t1, t2, and molar enthalpy must be > 0"))
    }
    val arg = -(molarEnthalpyVapJPerMol / R) * (1.0 / t2K - 1.0 / t1K)
    val p2 = p1Pa * exp(arg)
    if (!p2.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteOutput("Clausius–Clapeyron pressure overflowed"))
    }
    return ThermoResult.Ok(p2)
  }

  /** Adiabatic calorimetry equilibrium temperature `T_f = (Σ m_i c_i T_i) / (Σ m_i c_i)` (no phase change). */
  fun calorimetryEquilibriumTempK(bodies: List<CalorimetryBody>): ThermoResult<Double> {
    if (bodies.isEmpty()) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("bodies must not be empty"))
    }
    var sumCT = 0.0
    var sumC = 0.0
    for (b in bodies) {
      if (!b.massKg.isFinite() || !b.specificHeatJPerKgK.isFinite() || !b.initialTempK.isFinite()) {
        return ThermoResult.Err(ThermoFailure.NonFiniteInput("Body properties must be finite"))
      }
      if (b.massKg < 0.0 || b.specificHeatJPerKgK < 0.0 || b.initialTempK < 0.0) {
        return ThermoResult.Err(ThermoFailure.InvalidInput("Body mass, specificHeat, and T must be >= 0"))
      }
      val cap = b.massKg * b.specificHeatJPerKgK
      sumC += cap
      sumCT += cap * b.initialTempK
    }
    if (sumC <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Total heat capacity must be > 0"))
    }
    return ThermoResult.Ok(sumCT / sumC)
  }

  /** Fully constrained axial thermal stress `σ = -E α ΔT` (negative = compressive for heating `ΔT > 0`). */
  fun thermalStress(
    youngModulusPa: Double,
    alphaPerK: Double,
    deltaTK: Double,
    areaM2: Double? = null,
  ): ThermoResult<ThermalStressResult> {
    if (!youngModulusPa.isFinite() || !alphaPerK.isFinite() || !deltaTK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Inputs must be finite"))
    }
    if (youngModulusPa <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("youngModulusPa must be > 0"))
    }
    if (areaM2 != null && (!areaM2.isFinite() || areaM2 <= 0.0)) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("areaM2 must be finite and > 0"))
    }
    val strain = alphaPerK * deltaTK
    val stress = -youngModulusPa * strain
    return ThermoResult.Ok(
      ThermalStressResult(
        stressPa = stress,
        forceN = areaM2?.let { stress * it },
        unconstrainedStrain = strain,
      ),
    )
  }

  // ---------------------------------------------------------------------------
  // Group T-B (T16–T30): Heat Transfer (Conduction, Convection, Radiation, HX)
  // ---------------------------------------------------------------------------

  /** Steady 1D Fourier conduction through a planar slab `Q̇ = k A (T_hot - T_cold) / L`. */
  fun planarConduction(
    thicknessM: Double,
    conductivityWPerMK: Double,
    areaM2: Double,
    tHotK: Double,
    tColdK: Double,
  ): ThermoResult<ConductionResult> {
    if (!thicknessM.isFinite() || !conductivityWPerMK.isFinite() || !areaM2.isFinite() ||
      !tHotK.isFinite() || !tColdK.isFinite()
    ) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Conduction inputs must be finite"))
    }
    if (thicknessM <= 0.0 || conductivityWPerMK <= 0.0 || areaM2 <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("thickness, conductivity, and area must be > 0"))
    }
    if (tHotK < 0.0 || tColdK < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Absolute temperatures must be >= 0"))
    }
    val rTh = thicknessM / (conductivityWPerMK * areaM2)
    val qDot = (tHotK - tColdK) / rTh
    return ThermoResult.Ok(
      ConductionResult(
        heatRateW = qDot,
        heatFluxWPerM2 = qDot / areaM2,
        totalResistanceKPerW = rTh,
        interfaceTemperaturesK = doubleArrayOf(tHotK, tColdK),
      ),
    )
  }

  /** Steady 1D radial conduction through a composite or single-layer series wall (T19). */
  fun seriesCompositeWall(
    layers: List<ThermalLayer>,
    tHotK: Double,
    tColdK: Double,
    hHotWPerM2K: Double? = null,
    hColdWPerM2K: Double? = null,
  ): ThermoResult<ConductionResult> {
    if (layers.isEmpty()) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("layers must not be empty"))
    }
    if (!tHotK.isFinite() || !tColdK.isFinite() || tHotK < 0.0 || tColdK < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Boundary temperatures must be finite and >= 0"))
    }
    val layerR = DoubleArray(layers.size)
    var rTotal = 0.0
    for (i in layers.indices) {
      val l = layers[i]
      if (!l.thicknessM.isFinite() || !l.conductivityWPerMK.isFinite() || !l.areaM2.isFinite() ||
        l.thicknessM <= 0.0 || l.conductivityWPerMK <= 0.0 || l.areaM2 <= 0.0
      ) {
        return ThermoResult.Err(ThermoFailure.InvalidInput("Invalid layer $i"))
      }
      layerR[i] = l.thicknessM / (l.conductivityWPerMK * l.areaM2)
      rTotal += layerR[i]
    }
    val rConvHot = if (hHotWPerM2K != null) {
      if (!hHotWPerM2K.isFinite() || hHotWPerM2K <= 0.0) {
        return ThermoResult.Err(ThermoFailure.InvalidInput("hHot must be finite and > 0"))
      }
      1.0 / (hHotWPerM2K * layers.first().areaM2)
    } else 0.0
    val rConvCold = if (hColdWPerM2K != null) {
      if (!hColdWPerM2K.isFinite() || hColdWPerM2K <= 0.0) {
        return ThermoResult.Err(ThermoFailure.InvalidInput("hCold must be finite and > 0"))
      }
      1.0 / (hColdWPerM2K * layers.last().areaM2)
    } else 0.0
    rTotal += rConvHot + rConvCold
    val qDot = (tHotK - tColdK) / rTotal
    val temps = DoubleArray(layers.size + 1)
    temps[0] = tHotK - qDot * rConvHot
    for (i in layers.indices) temps[i + 1] = temps[i] - qDot * layerR[i]
    val uniformArea = layers.all { abs(it.areaM2 - layers.first().areaM2) <= 1e-12 * layers.first().areaM2 }
    return ThermoResult.Ok(
      ConductionResult(
        heatRateW = qDot,
        heatFluxWPerM2 = if (uniformArea) qDot / layers.first().areaM2 else null,
        totalResistanceKPerW = rTotal,
        interfaceTemperaturesK = temps,
      ),
    )
  }

  /** Steady radial conduction through a hollow cylindrical shell (`R_th = ln(r_o / r_i) / (2π k L)`). */
  fun cylindricalConduction(
    innerRadiusM: Double,
    outerRadiusM: Double,
    lengthM: Double,
    conductivityWPerMK: Double,
    tInnerK: Double,
    tOuterK: Double,
  ): ThermoResult<ConductionResult> {
    if (innerRadiusM <= 0.0 || outerRadiusM <= innerRadiusM || lengthM <= 0.0 || conductivityWPerMK <= 0.0 ||
      tInnerK < 0.0 || tOuterK < 0.0 || !innerRadiusM.isFinite() || !outerRadiusM.isFinite() ||
      !lengthM.isFinite() || !conductivityWPerMK.isFinite() || !tInnerK.isFinite() || !tOuterK.isFinite()
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Invalid cylindrical conduction geometry or inputs"))
    }
    val rTh = ln(outerRadiusM / innerRadiusM) / (2.0 * PI * conductivityWPerMK * lengthM)
    val qDot = (tInnerK - tOuterK) / rTh
    return ThermoResult.Ok(ConductionResult(qDot, null, rTh, doubleArrayOf(tInnerK, tOuterK)))
  }

  /** Steady radial conduction through a hollow spherical shell (`R_th = (1/r_i - 1/r_o) / (4π k)`). */
  fun sphericalConduction(
    innerRadiusM: Double,
    outerRadiusM: Double,
    conductivityWPerMK: Double,
    tInnerK: Double,
    tOuterK: Double,
  ): ThermoResult<ConductionResult> {
    if (innerRadiusM <= 0.0 || outerRadiusM <= innerRadiusM || conductivityWPerMK <= 0.0 ||
      tInnerK < 0.0 || tOuterK < 0.0 || !innerRadiusM.isFinite() || !outerRadiusM.isFinite() ||
      !conductivityWPerMK.isFinite() || !tInnerK.isFinite() || !tOuterK.isFinite()
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Invalid spherical conduction geometry or inputs"))
    }
    val rTh = (1.0 / innerRadiusM - 1.0 / outerRadiusM) / (4.0 * PI * conductivityWPerMK)
    val qDot = (tInnerK - tOuterK) / rTh
    return ThermoResult.Ok(ConductionResult(qDot, null, rTh, doubleArrayOf(tInnerK, tOuterK)))
  }

  /** Critical radius of thermal insulation (T30): cylinder `k/h`, sphere `2k/h`. */
  fun criticalInsulationRadiusM(
    insulationConductivityWPerMK: Double,
    outerConvectionCoeffWPerM2K: Double,
    isSphere: Boolean = false,
  ): ThermoResult<Double> {
    if (!insulationConductivityWPerMK.isFinite() || !outerConvectionCoeffWPerM2K.isFinite() ||
      insulationConductivityWPerMK <= 0.0 || outerConvectionCoeffWPerM2K <= 0.0
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("k and h must be finite and > 0"))
    }
    val factor = if (isSphere) 2.0 else 1.0
    return ThermoResult.Ok(factor * insulationConductivityWPerMK / outerConvectionCoeffWPerM2K)
  }

  /** Newton's law of convective heat transfer `Q̇ = h A (T_surface - T_fluid)` (T20). */
  fun convectionHeatRateW(
    hWPerM2K: Double,
    areaM2: Double,
    tSurfaceK: Double,
    tFluidK: Double,
  ): ThermoResult<Double> {
    if (!hWPerM2K.isFinite() || !areaM2.isFinite() || !tSurfaceK.isFinite() || !tFluidK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Inputs must be finite"))
    }
    if (hWPerM2K <= 0.0 || areaM2 <= 0.0 || tSurfaceK < 0.0 || tFluidK < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("h and A must be > 0, temperatures >= 0"))
    }
    return ThermoResult.Ok(hWPerM2K * areaM2 * (tSurfaceK - tFluidK))
  }

  /**
   * Forced internal turbulent convection via Dittus–Boelter empirical correlation (T22).
   * Valid for smooth pipes, `Re >= 10000`, `0.6 <= Pr <= 160`, `L/D >= 10`.
   */
  fun forcedConvectionPipeDittusBoelter(
    velocityMPerS: Double,
    diameterM: Double,
    densityKgPerM3: Double,
    dynamicViscosityPaS: Double,
    specificHeatJPerKgK: Double,
    conductivityWPerMK: Double,
    fluidBeingHeated: Boolean = true,
  ): ThermoResult<ConvectionNumbers> {
    if (velocityMPerS <= 0.0 || diameterM <= 0.0 || densityKgPerM3 <= 0.0 ||
      dynamicViscosityPaS <= 0.0 || specificHeatJPerKgK <= 0.0 || conductivityWPerMK <= 0.0
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("All fluid and pipe parameters must be > 0"))
    }
    val re = densityKgPerM3 * velocityMPerS * diameterM / dynamicViscosityPaS
    val pr = specificHeatJPerKgK * dynamicViscosityPaS / conductivityWPerMK
    val n = if (fluidBeingHeated) 0.4 else 0.3
    val nu = 0.023 * re.pow(0.8) * pr.pow(n)
    val h = nu * conductivityWPerMK / diameterM
    return ThermoResult.Ok(ConvectionNumbers(re, pr, null, null, nu, h))
  }

  /**
   * Natural convection on an isothermal vertical plate via Churchill–Chu correlation (T21).
   * Empirical correlation valid across laminar and turbulent Rayleigh numbers.
   */
  fun naturalConvectionVerticalPlate(
    heightM: Double,
    deltaTK: Double,
    expansionCoeffPerK: Double,
    kinematicViscosityM2PerS: Double,
    thermalDiffusivityM2PerS: Double,
    conductivityWPerMK: Double,
    gravityMPerS2: Double = PhysicalConstants.STANDARD_GRAVITY_G0,
  ): ThermoResult<ConvectionNumbers> {
    if (heightM <= 0.0 || expansionCoeffPerK <= 0.0 || kinematicViscosityM2PerS <= 0.0 ||
      thermalDiffusivityM2PerS <= 0.0 || conductivityWPerMK <= 0.0 || gravityMPerS2 <= 0.0 || deltaTK == 0.0
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Parameters must be positive and deltaTK nonzero"))
    }
    val pr = kinematicViscosityM2PerS / thermalDiffusivityM2PerS
    val gr = gravityMPerS2 * expansionCoeffPerK * abs(deltaTK) * heightM.pow(3) /
      (kinematicViscosityM2PerS * kinematicViscosityM2PerS)
    val ra = gr * pr
    val denom = (1.0 + (0.492 / pr).pow(9.0 / 16.0)).pow(8.0 / 27.0)
    val rootNu = 0.825 + 0.387 * ra.pow(1.0 / 6.0) / denom
    val nu = rootNu * rootNu
    val h = nu * conductivityWPerMK / heightM
    return ThermoResult.Ok(ConvectionNumbers(null, pr, gr, ra, nu, h))
  }

  /** Lumped-capacitance transient cooling (Newton's law of cooling, T28). */
  fun lumpedCooling(
    initialTempK: Double,
    ambientTempK: Double,
    timeS: Double,
    hWPerM2K: Double,
    areaM2: Double,
    massKg: Double,
    specificHeatJPerKgK: Double,
    conductivityWPerMK: Double,
    volumeM3: Double,
  ): ThermoResult<LumpedCoolingResult> {
    if (timeS < 0.0 || hWPerM2K <= 0.0 || areaM2 <= 0.0 || massKg <= 0.0 ||
      specificHeatJPerKgK <= 0.0 || conductivityWPerMK <= 0.0 || volumeM3 <= 0.0 ||
      initialTempK < 0.0 || ambientTempK < 0.0
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Invalid lumped cooling parameters"))
    }
    val tau = (massKg * specificHeatJPerKgK) / (hWPerM2K * areaM2)
    val lc = volumeM3 / areaM2
    val bi = hWPerM2K * lc / conductivityWPerMK
    val tNow = ambientTempK + (initialTempK - ambientTempK) * exp(-timeS / tau)
    return ThermoResult.Ok(
      LumpedCoolingResult(
        temperatureAtTimeK = tNow,
        timeConstantS = tau,
        biotNumber = bi,
        lumpedModelValid = bi < 0.1,
      ),
    )
  }

  /** Stefan–Boltzmann net gray-body radiation to large enclosure `Q̇ = ε σ A (T⁴ - T_env⁴)` (T24, T26). */
  fun radiationNetPowerW(
    emissivity: Double,
    areaM2: Double,
    temperatureK: Double,
    ambientTempK: Double = 0.0,
  ): ThermoResult<Double> {
    if (!emissivity.isFinite() || !areaM2.isFinite() || !temperatureK.isFinite() || !ambientTempK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Radiation inputs must be finite"))
    }
    if (emissivity !in 0.0..1.0 || areaM2 < 0.0 || temperatureK < 0.0 || ambientTempK < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("emissivity must be in [0,1], area and T >= 0"))
    }
    val t4 = temperatureK * temperatureK * temperatureK * temperatureK
    val env4 = ambientTempK * ambientTempK * ambientTempK * ambientTempK
    return ThermoResult.Ok(emissivity * SIGMA_SB * areaM2 * (t4 - env4))
  }

  /** Blackbody summary: Stefan–Boltzmann exitance, Wien peaks, energy density & radiation pressure (T24–T27). */
  fun blackbodySummary(temperatureK: Double): ThermoResult<BlackbodySummary> {
    if (!temperatureK.isFinite() || temperatureK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("temperatureK must be finite and > 0"))
    }
    val t4 = temperatureK.pow(4)
    val exitance = SIGMA_SB * t4
    val u = 4.0 * exitance / C
    return ThermoResult.Ok(
      BlackbodySummary(
        temperatureK = temperatureK,
        emissivePowerWPerM2 = exitance,
        peakWavelengthM = WIEN_B / temperatureK,
        peakFrequencyHz = WIEN_FREQUENCY_ROOT * KB * temperatureK / H,
        radiationEnergyDensityJPerM3 = u,
        radiationPressurePa = u / 3.0,
      ),
    )
  }

  /** Planck spectral hemispherical emissive power per unit wavelength `M_λ(λ, T)` in `W/m³` (T27). */
  fun planckSpectralExitanceWavelength(wavelengthM: Double, temperatureK: Double): ThermoResult<Double> {
    if (!wavelengthM.isFinite() || !temperatureK.isFinite() || wavelengthM <= 0.0 || temperatureK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("wavelengthM and temperatureK must be finite and > 0"))
    }
    val x = C2 / (wavelengthM * temperatureK)
    if (x > 709.0) return ThermoResult.Ok(0.0)
    val denom = kotlin.math.expm1(x) * wavelengthM.pow(5)
    return ThermoResult.Ok(C1 / denom)
  }

  /** Planck spectral hemispherical emissive power per unit frequency `M_ν(ν, T)` in `W/(m²·Hz)` (T27). */
  fun planckSpectralExitanceFrequency(frequencyHz: Double, temperatureK: Double): ThermoResult<Double> {
    if (!frequencyHz.isFinite() || !temperatureK.isFinite() || frequencyHz <= 0.0 || temperatureK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("frequencyHz and temperatureK must be finite and > 0"))
    }
    val x = H * frequencyHz / (KB * temperatureK)
    if (x > 709.0) return ThermoResult.Ok(0.0)
    val prefactor = (2.0 * PI * H * frequencyHz.pow(3)) / (C * C)
    return ThermoResult.Ok(prefactor / kotlin.math.expm1(x))
  }

  /** Fraction of blackbody power emitted inside `[λMin, λMax]` via [Quadrature.adaptiveSimpson]. */
  fun blackbodyBandFraction(lambdaMinM: Double, lambdaMaxM: Double, temperatureK: Double): ThermoResult<Double> {
    if (lambdaMinM <= 0.0 || lambdaMaxM <= lambdaMinM || temperatureK <= 0.0 ||
      !lambdaMinM.isFinite() || !lambdaMaxM.isFinite() || !temperatureK.isFinite()
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require 0 < lambdaMinM < lambdaMaxM and T > 0"))
    }
    val total = SIGMA_SB * temperatureK.pow(4)
    val res = Quadrature.adaptiveSimpson(
      f = { lam -> (planckSpectralExitanceWavelength(lam, temperatureK) as ThermoResult.Ok).value },
      a = lambdaMinM,
      b = lambdaMaxM,
      absTol = 1e-12 * total,
      relTol = 1e-9,
    )
    return when (res) {
      is QuadratureResult.Succeeded -> ThermoResult.Ok((res.value / total).coerceIn(0.0, 1.0))
      is QuadratureResult.Failed -> ThermoResult.Err(ThermoFailure.ConvergenceFailure(res.failure.toString()))
    }
  }

  /** Heat exchanger analysis via LMTD and effectiveness–NTU method (T29). */
  fun heatExchangerAnalysis(
    overallUWPerM2K: Double,
    areaM2: Double,
    cHotWPerK: Double,
    cColdWPerK: Double,
    tHotInK: Double,
    tColdInK: Double,
    flow: HeatExchangerFlow = HeatExchangerFlow.COUNTER,
  ): ThermoResult<HeatExchangerResult> {
    if (overallUWPerM2K <= 0.0 || areaM2 <= 0.0 || cHotWPerK <= 0.0 || cColdWPerK <= 0.0 ||
      tHotInK < 0.0 || tColdInK < 0.0
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("U, A, C_hot, C_cold must be > 0 and T >= 0"))
    }
    val cMin = min(cHotWPerK, cColdWPerK)
    val cMax = max(cHotWPerK, cColdWPerK)
    val cr = cMin / cMax
    val ntu = overallUWPerM2K * areaM2 / cMin
    val eff = when (flow) {
      HeatExchangerFlow.PARALLEL -> (1.0 - exp(-ntu * (1.0 + cr))) / (1.0 + cr)
      HeatExchangerFlow.COUNTER -> {
        if (abs(cr - 1.0) < 1e-10) {
          ntu / (1.0 + ntu)
        } else {
          val eTerm = exp(-ntu * (1.0 - cr))
          (1.0 - eTerm) / (1.0 - cr * eTerm)
        }
      }
    }
    val qDot = eff * cMin * (tHotInK - tColdInK)
    val tHotOut = tHotInK - qDot / cHotWPerK
    val tColdOut = tColdInK + qDot / cColdWPerK
    val dt1 = if (flow == HeatExchangerFlow.COUNTER) tHotInK - tColdOut else tHotInK - tColdInK
    val dt2 = if (flow == HeatExchangerFlow.COUNTER) tHotOut - tColdInK else tHotOut - tColdOut
    val lmtd = if (dt1 == 0.0 && dt2 == 0.0) {
      0.0
    } else if (abs(dt1 - dt2) <= 1e-12 * max(abs(dt1), abs(dt2))) {
      0.5 * (dt1 + dt2)
    } else if (dt1 * dt2 > 0.0) {
      (dt1 - dt2) / ln(dt1 / dt2)
    } else {
      return ThermoResult.Err(ThermoFailure.UnphysicalState("Temperature cross yielded non-positive LMTD"))
    }
    return ThermoResult.Ok(HeatExchangerResult(qDot, lmtd, ntu, eff, cr))
  }

  // ---------------------------------------------------------------------------
  // Group T-C (T31–T50): Kinetic Theory, Ideal Gases & Real Gases
  // ---------------------------------------------------------------------------

  /** Solves ideal-gas pressure `P = n R T / V`. */
  fun idealGasPressurePa(moles: Double, temperatureK: Double, volumeM3: Double): ThermoResult<Double> {
    if (moles <= 0.0 || temperatureK <= 0.0 || volumeM3 <= 0.0 ||
      !moles.isFinite() || !temperatureK.isFinite() || !volumeM3.isFinite()
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("n, T, and V must be finite and > 0"))
    }
    return ThermoResult.Ok(moles * R * temperatureK / volumeM3)
  }

  /** Kinetic-theory summary reusing EF-3 [ThermalDistributions] for `v_p`, `⟨v⟩`, and `v_rms`. */
  fun kineticTheorySummary(
    molecularMassKg: Double,
    temperatureK: Double,
    pressurePa: Double,
    collisionCrossSectionM2: Double? = null,
  ): ThermoResult<KineticTheorySummary> {
    if (molecularMassKg <= 0.0 || temperatureK <= 0.0 || pressurePa <= 0.0 ||
      !molecularMassKg.isFinite() || !temperatureK.isFinite() || !pressurePa.isFinite()
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("m, T, and P must be finite and > 0"))
    }
    val numberDensity = pressurePa / (KB * temperatureK)
    val vp = ThermalDistributions.mostProbableSpeedMPerS(molecularMassKg, temperatureK)
    val vMean = ThermalDistributions.meanSpeedMPerS(molecularMassKg, temperatureK)
    val vRms = ThermalDistributions.rmsSpeedMPerS(molecularMassKg, temperatureK)
    val keMean = 1.5 * KB * temperatureK
    val mfp = collisionCrossSectionM2?.let { sigma ->
      if (!sigma.isFinite() || sigma <= 0.0) {
        return ThermoResult.Err(ThermoFailure.InvalidInput("collisionCrossSectionM2 must be finite and > 0"))
      }
      1.0 / (sqrt(2.0) * numberDensity * sigma)
    }
    val z = mfp?.let { vMean / it }
    return ThermoResult.Ok(
      KineticTheorySummary(
        temperatureK = temperatureK,
        pressurePa = pressurePa,
        numberDensityM3 = numberDensity,
        meanMolecularKineticEnergyJ = keMean,
        mostProbableSpeedMPerS = vp,
        meanSpeedMPerS = vMean,
        rmsSpeedMPerS = vRms,
        meanFreePathM = mfp,
        collisionFrequencyHz = z,
      ),
    )
  }

  /** Dalton's law of partial pressures and ideal mixing entropy `ΔS_mix = -R Σ n_i ln(x_i)` (T47). */
  fun daltonMixture(
    components: List<GasComponent>,
    volumeM3: Double,
    temperatureK: Double,
  ): ThermoResult<GasMixtureResult> {
    if (components.isEmpty() || volumeM3 <= 0.0 || temperatureK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Non-empty components, V > 0, and T > 0 required"))
    }
    var nTot = 0.0
    for (c in components) {
      if (!c.moles.isFinite() || c.moles <= 0.0) {
        return ThermoResult.Err(ThermoFailure.InvalidInput("Component moles must be finite and > 0"))
      }
      nTot += c.moles
    }
    val pTot = nTot * R * temperatureK / volumeM3
    val xArr = DoubleArray(components.size)
    val pArr = DoubleArray(components.size)
    var sMix = 0.0
    for (i in components.indices) {
      val xi = components[i].moles / nTot
      xArr[i] = xi
      pArr[i] = xi * pTot
      if (xi > 0.0) sMix -= components[i].moles * R * ln(xi)
    }
    return ThermoResult.Ok(GasMixtureResult(nTot, pTot, xArr, pArr, sMix))
  }

  /** Van der Waals real-gas pressure `P = n R T / (V - n b) - a n² / V²` (T49). */
  fun vanDerWaalsPressurePa(
    moles: Double,
    temperatureK: Double,
    volumeM3: Double,
    params: VanDerWaalsParams,
  ): ThermoResult<Double> {
    if (moles <= 0.0 || temperatureK <= 0.0 || volumeM3 <= moles * params.bM3PerMol) {
      return ThermoResult.Err(ThermoFailure.UnphysicalState("Require n > 0, T > 0, and V > n*b"))
    }
    val vm = volumeM3 / moles
    val p = R * temperatureK / (vm - params.bM3PerMol) - params.aPaM6PerMol2 / (vm * vm)
    return ThermoResult.Ok(p)
  }

  /** Compressibility factor `Z = P V / (n R T)` (T50; `Z = 1` for an ideal gas). */
  fun compressibilityFactor(state: ThermodynamicState): ThermoResult<Double> {
    if (state.volumeM3 <= 0.0 || state.temperatureK <= 0.0 || state.moles <= 0.0 || !state.pressurePa.isFinite()) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Invalid state for compressibility factor"))
    }
    return ThermoResult.Ok((state.pressurePa * state.volumeM3) / (state.moles * R * state.temperatureK))
  }

  /** Critical point, Boyle temperature, and maximum Joule–Thomson inversion temperature of a vdW gas. */
  fun vanDerWaalsCriticalPoint(params: VanDerWaalsParams): ThermoResult<VanDerWaalsCriticalPoint> {
    if (params.aPaM6PerMol2 <= 0.0 || params.bM3PerMol <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Van der Waals critical point requires a > 0 and b > 0"))
    }
    val a = params.aPaM6PerMol2
    val b = params.bM3PerMol
    val vc = 3.0 * b
    val tc = 8.0 * a / (27.0 * R * b)
    val pc = a / (27.0 * b * b)
    val tBoyle = a / (R * b)
    return ThermoResult.Ok(
      VanDerWaalsCriticalPoint(
        criticalTempK = tc,
        criticalPressurePa = pc,
        criticalMolarVolumeM3PerMol = vc,
        criticalCompressibilityZ = 3.0 / 8.0,
        boyleTempK = tBoyle,
        maxInversionTempK = 2.0 * tBoyle,
      ),
    )
  }

  /**
   * Solves supercritical (or vapor-branch) molar volume `V_m > b` for a van der Waals gas at `(P, T)`
   * using [ScalarRootFinder.brent].
   */
  fun vanDerWaalsMolarVolume(
    pressurePa: Double,
    temperatureK: Double,
    params: VanDerWaalsParams,
  ): ThermoResult<Double> {
    if (pressurePa <= 0.0 || temperatureK <= 0.0 || !pressurePa.isFinite() || !temperatureK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("P and T must be finite and > 0"))
    }
    val b = params.bM3PerMol
    val a = params.aPaM6PerMol2
    val f: (Double) -> Double = { vm -> R * temperatureK / (vm - b) - a / (vm * vm) - pressurePa }
    val vmIdeal = R * temperatureK / pressurePa
    var lo = b + 1e-6 * max(b, 1e-6)
    while (f(lo) <= 0.0 && lo > b) {
      lo = b + 0.5 * (lo - b)
      if (lo == b) break
    }
    var hi = max(vmIdeal * 2.0, b * 10.0)
    var expand = 0
    while (f(hi) > 0.0 && expand < 40) {
      hi *= 2.0
      expand++
    }
    return when (val r = ScalarRootFinder.brent(f, lo, hi, ScalarRootConfig(xAbsTol = 1e-12, xRelTol = 1e-12))) {
      is ScalarRootResult.Ok -> ThermoResult.Ok(r.value.candidate.x)
      is ScalarRootResult.Err -> ThermoResult.Err(ThermoFailure.ConvergenceFailure("vdW volume solve failed: ${r.failure}"))
    }
  }

  // ---------------------------------------------------------------------------
  // Group T-D (T51–T80): Laws, Processes, Cycles, Entropy, Potentials, JT
  // ---------------------------------------------------------------------------

  /** Reversible isothermal ideal-gas process (`ΔT = 0`, `ΔU = 0`, `Q = W = nRT ln(V₂/V₁)`). */
  fun isothermalIdealGasProcess(
    n: Double,
    temperatureK: Double,
    v1M3: Double,
    v2M3: Double,
  ): ThermoResult<ProcessResult> {
    if (n <= 0.0 || temperatureK <= 0.0 || v1M3 <= 0.0 || v2M3 <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("n, T, v1, v2 must be > 0"))
    }
    val s1 = ThermodynamicState(n * R * temperatureK / v1M3, v1M3, temperatureK, n)
    val s2 = ThermodynamicState(n * R * temperatureK / v2M3, v2M3, temperatureK, n)
    val w = n * R * temperatureK * ln(v2M3 / v1M3)
    val ds = n * R * ln(v2M3 / v1M3)
    return ThermoResult.Ok(
      ProcessResult("Isothermal (ideal gas)", s1, s2, heatInJ = w, workBySystemJ = w, 0.0, 0.0, ds, -ds, 0.0),
    )
  }

  /** Reversible isochoric ideal-gas process (`ΔV = 0`, `W = 0`, `Q = ΔU = n C_V ΔT`). */
  fun isochoricIdealGasProcess(
    n: Double,
    volumeM3: Double,
    t1K: Double,
    t2K: Double,
    gas: IdealGasSpec,
  ): ThermoResult<ProcessResult> {
    if (n <= 0.0 || volumeM3 <= 0.0 || t1K <= 0.0 || t2K <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("n, V, t1, t2 must be > 0"))
    }
    val cv = 0.5 * gas.degreesOfFreedom * R
    val cp = cv + R
    val du = n * cv * (t2K - t1K)
    val ds = n * cv * ln(t2K / t1K)
    val s1 = ThermodynamicState(n * R * t1K / volumeM3, volumeM3, t1K, n)
    val s2 = ThermodynamicState(n * R * t2K / volumeM3, volumeM3, t2K, n)
    return ThermoResult.Ok(
      ProcessResult("Isochoric (ideal gas)", s1, s2, heatInJ = du, workBySystemJ = 0.0, du, n * cp * (t2K - t1K), ds, -ds, 0.0),
    )
  }

  /** Reversible isobaric ideal-gas process (`ΔP = 0`, `W = P ΔV`, `Q = ΔH = n C_P ΔT`). */
  fun isobaricIdealGasProcess(
    n: Double,
    pressurePa: Double,
    t1K: Double,
    t2K: Double,
    gas: IdealGasSpec,
  ): ThermoResult<ProcessResult> {
    if (n <= 0.0 || pressurePa <= 0.0 || t1K <= 0.0 || t2K <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("n, P, t1, t2 must be > 0"))
    }
    val cv = 0.5 * gas.degreesOfFreedom * R
    val cp = cv + R
    val v1 = n * R * t1K / pressurePa
    val v2 = n * R * t2K / pressurePa
    val w = pressurePa * (v2 - v1)
    val q = n * cp * (t2K - t1K)
    val du = n * cv * (t2K - t1K)
    val ds = n * cp * ln(t2K / t1K)
    return ThermoResult.Ok(
      ProcessResult(
        "Isobaric (ideal gas)",
        ThermodynamicState(pressurePa, v1, t1K, n),
        ThermodynamicState(pressurePa, v2, t2K, n),
        heatInJ = q,
        workBySystemJ = w,
        deltaInternalEnergyJ = du,
        deltaEnthalpyJ = q,
        deltaEntropySystemJPerK = ds,
        deltaEntropySurroundingsJPerK = -ds,
        deltaEntropyUniverseJPerK = 0.0,
      ),
    )
  }

  /** Reversible adiabatic ideal-gas process (`Q = 0`, `ΔS = 0`, `PV^γ = const`, `W = -ΔU`). */
  fun adiabaticIdealGasProcess(
    n: Double,
    t1K: Double,
    v1M3: Double,
    v2M3: Double,
    gas: IdealGasSpec,
  ): ThermoResult<ProcessResult> {
    if (n <= 0.0 || t1K <= 0.0 || v1M3 <= 0.0 || v2M3 <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("n, t1, v1, v2 must be > 0"))
    }
    val gamma = gas.gamma
    val cv = 0.5 * gas.degreesOfFreedom * R
    val cp = cv + R
    val t2 = t1K * (v1M3 / v2M3).pow(gamma - 1.0)
    val du = n * cv * (t2 - t1K)
    val w = -du
    val s1 = ThermodynamicState(n * R * t1K / v1M3, v1M3, t1K, n)
    val s2 = ThermodynamicState(n * R * t2 / v2M3, v2M3, t2, n)
    return ThermoResult.Ok(
      ProcessResult("Adiabatic (ideal gas)", s1, s2, heatInJ = 0.0, workBySystemJ = w, du, n * cp * (t2 - t1K), 0.0, 0.0, 0.0),
    )
  }

  /** Reversible polytropic ideal-gas process (`P V^n_p = const`; delegates to isothermal when `n_p == 1`). */
  fun polytropicIdealGasProcess(
    nMoles: Double,
    t1K: Double,
    v1M3: Double,
    v2M3: Double,
    polytropicIndex: Double,
    gas: IdealGasSpec,
  ): ThermoResult<ProcessResult> {
    if (nMoles <= 0.0 || t1K <= 0.0 || v1M3 <= 0.0 || v2M3 <= 0.0 || !polytropicIndex.isFinite()) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Invalid polytropic parameters"))
    }
    if (abs(polytropicIndex - 1.0) < 1e-12) return isothermalIdealGasProcess(nMoles, t1K, v1M3, v2M3)
    val cv = 0.5 * gas.degreesOfFreedom * R
    val cp = cv + R
    val t2 = t1K * (v1M3 / v2M3).pow(polytropicIndex - 1.0)
    val p1 = nMoles * R * t1K / v1M3
    val p2 = nMoles * R * t2 / v2M3
    val w = (p1 * v1M3 - p2 * v2M3) / (polytropicIndex - 1.0)
    val du = nMoles * cv * (t2 - t1K)
    val q = du + w
    val ds = nMoles * (cv * ln(t2 / t1K) + R * ln(v2M3 / v1M3))
    return ThermoResult.Ok(
      ProcessResult(
        "Polytropic (n=$polytropicIndex)",
        ThermodynamicState(p1, v1M3, t1K, nMoles),
        ThermodynamicState(p2, v2M3, t2, nMoles),
        heatInJ = q,
        workBySystemJ = w,
        deltaInternalEnergyJ = du,
        deltaEnthalpyJ = nMoles * cp * (t2 - t1K),
        deltaEntropySystemJPerK = ds,
        deltaEntropySurroundingsJPerK = -ds,
        deltaEntropyUniverseJPerK = 0.0,
      ),
    )
  }

  /** Irreversible free (Joule) expansion of an ideal gas into vacuum (`Q = 0, W = 0, ΔU = 0, ΔS > 0`). */
  fun irreversibleFreeExpansion(
    n: Double,
    temperatureK: Double,
    v1M3: Double,
    v2M3: Double,
  ): ThermoResult<ProcessResult> {
    if (n <= 0.0 || temperatureK <= 0.0 || v1M3 <= 0.0 || v2M3 <= v1M3) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require n > 0, T > 0, and v2 > v1 > 0"))
    }
    val s1 = ThermodynamicState(n * R * temperatureK / v1M3, v1M3, temperatureK, n)
    val s2 = ThermodynamicState(n * R * temperatureK / v2M3, v2M3, temperatureK, n)
    val ds = n * R * ln(v2M3 / v1M3)
    return ThermoResult.Ok(
      ProcessResult("Free expansion (irreversible)", s1, s2, 0.0, 0.0, 0.0, 0.0, ds, 0.0, ds),
    )
  }

  /** Ideal-gas entropy change `ΔS = n [C_V ln(T₂/T₁) + R ln(V₂/V₁)]` (T71). */
  fun idealGasEntropyChangeJPerK(
    n: Double,
    t1K: Double,
    v1M3: Double,
    t2K: Double,
    v2M3: Double,
    gas: IdealGasSpec,
  ): ThermoResult<Double> {
    if (n <= 0.0 || t1K <= 0.0 || v1M3 <= 0.0 || t2K <= 0.0 || v2M3 <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("n, T, and V must be > 0"))
    }
    val cv = 0.5 * gas.degreesOfFreedom * R
    return ThermoResult.Ok(n * (cv * ln(t2K / t1K) + R * ln(v2M3 / v1M3)))
  }

  /** Carnot heat engine / refrigerator / heat pump performance between reservoirs `T_hot > T_cold > 0` (T64–T68). */
  fun carnotCycle(tHotK: Double, tColdK: Double, heatInJ: Double): ThermoResult<CyclePerformance> {
    if (tHotK <= tColdK || tColdK <= 0.0 || heatInJ <= 0.0 || !tHotK.isFinite() || !tColdK.isFinite() || !heatInJ.isFinite()) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require T_hot > T_cold > 0 and heatInJ > 0"))
    }
    val eta = 1.0 - tColdK / tHotK
    val wNet = eta * heatInJ
    val qCold = heatInJ - wNet
    return ThermoResult.Ok(
      CyclePerformance(
        cycleName = "Carnot cycle",
        heatInJ = heatInJ,
        heatRejectedJ = qCold,
        netWorkBySystemJ = wNet,
        thermalEfficiency = eta,
        carnotUpperBoundEfficiency = eta,
        copRefrigerator = tColdK / (tHotK - tColdK),
        copHeatPump = tHotK / (tHotK - tColdK),
        entropyGeneratedJPerK = 0.0,
      ),
    )
  }

  /** Ideal air-standard Otto cycle (`η = 1 - r^{1 - γ}`). */
  fun ottoCycle(
    compressionRatioR: Double,
    t1K: Double,
    t3K: Double,
    nMoles: Double = 1.0,
    gas: IdealGasSpec = IdealGasSpec.DIATOMIC_RIGID,
  ): ThermoResult<CyclePerformance> {
    if (compressionRatioR <= 1.0 || t1K <= 0.0 || t3K <= t1K || nMoles <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require r > 1, n > 0, and T3 > T1 > 0"))
    }
    val gamma = gas.gamma
    val cv = 0.5 * gas.degreesOfFreedom * R
    val t2 = t1K * compressionRatioR.pow(gamma - 1.0)
    if (t3K <= t2) {
      return ThermoResult.Err(ThermoFailure.UnphysicalState("Peak temperature T3 ($t3K K) must exceed T2 ($t2 K)"))
    }
    val t4 = t3K / compressionRatioR.pow(gamma - 1.0)
    val qIn = nMoles * cv * (t3K - t2)
    val qOut = nMoles * cv * (t4 - t1K)
    val wNet = qIn - qOut
    val eta = 1.0 - compressionRatioR.pow(1.0 - gamma)
    val etaCarnot = 1.0 - t1K / t3K
    return ThermoResult.Ok(
      CyclePerformance("Otto cycle", qIn, qOut, wNet, eta, etaCarnot, null, null, 0.0),
    )
  }

  /** Ideal air-standard Brayton cycle (`η = 1 - r_p^{(1 - γ)/γ}`). */
  fun braytonCycle(
    pressureRatioRp: Double,
    t1K: Double,
    t3K: Double,
    nMoles: Double = 1.0,
    gas: IdealGasSpec = IdealGasSpec.DIATOMIC_RIGID,
  ): ThermoResult<CyclePerformance> {
    if (pressureRatioRp <= 1.0 || t1K <= 0.0 || t3K <= t1K || nMoles <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require r_p > 1, n > 0, and T3 > T1 > 0"))
    }
    val gamma = gas.gamma
    val cp = (0.5 * gas.degreesOfFreedom + 1.0) * R
    val rpExp = (gamma - 1.0) / gamma
    val t2 = t1K * pressureRatioRp.pow(rpExp)
    if (t3K <= t2) {
      return ThermoResult.Err(ThermoFailure.UnphysicalState("Turbine inlet T3 ($t3K K) must exceed compressor exit T2 ($t2 K)"))
    }
    val t4 = t3K / pressureRatioRp.pow(rpExp)
    val qIn = nMoles * cp * (t3K - t2)
    val qOut = nMoles * cp * (t4 - t1K)
    val wNet = qIn - qOut
    val eta = 1.0 - pressureRatioRp.pow(-rpExp)
    return ThermoResult.Ok(
      CyclePerformance("Brayton cycle", qIn, qOut, wNet, eta, 1.0 - t1K / t3K, null, null, 0.0),
    )
  }

  /** Samples a P–V curve leg for a polytropic process (`PV^{n_p} = const`, T61). */
  fun samplePolytropicPvCurve(
    label: String,
    nMoles: Double,
    t1K: Double,
    v1M3: Double,
    v2M3: Double,
    polytropicIndex: Double,
    samples: Int = 64,
  ): ThermoResult<PvCurve> {
    if (samples < 2 || nMoles <= 0.0 || t1K <= 0.0 || v1M3 <= 0.0 || v2M3 <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Invalid curve sampling inputs"))
    }
    val vs = DoubleArray(samples)
    val ps = DoubleArray(samples)
    val ts = DoubleArray(samples)
    for (i in 0 until samples) {
      val f = i.toDouble() / (samples - 1).toDouble()
      val v = v1M3 + f * (v2M3 - v1M3)
      val t = t1K * (v1M3 / v).pow(polytropicIndex - 1.0)
      vs[i] = v
      ts[i] = t
      ps[i] = nMoles * R * t / v
    }
    return ThermoResult.Ok(PvCurve(label, vs, ps, ts))
  }

  /** Computes thermodynamic potentials `(U, H, F, G)` from `(U, S, T, P, V)` (T75–T78). */
  fun thermodynamicPotentials(
    internalEnergyJ: Double,
    entropyJPerK: Double,
    temperatureK: Double,
    pressurePa: Double,
    volumeM3: Double,
  ): ThermoResult<ThermodynamicPotentials> {
    if (!internalEnergyJ.isFinite() || !entropyJPerK.isFinite() || !temperatureK.isFinite() ||
      !pressurePa.isFinite() || !volumeM3.isFinite()
    ) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Potential inputs must be finite"))
    }
    if (temperatureK < 0.0 || volumeM3 < 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("T and V must be >= 0"))
    }
    val h = internalEnergyJ + pressurePa * volumeM3
    val f = internalEnergyJ - temperatureK * entropyJPerK
    val g = h - temperatureK * entropyJPerK
    return ThermoResult.Ok(ThermodynamicPotentials(internalEnergyJ, h, f, g, entropyJPerK, temperatureK, pressurePa, volumeM3))
  }

  /**
   * Verifies the four Maxwell relations numerically via central finite differences on an ideal gas
   * or custom EOS with constant `C_V` (T79):
   * - `(∂T/∂V)_S = -(∂P/∂S)_V`
   * - `(∂S/∂V)_T = (∂P/∂T)_V`
   * - `(∂S/∂P)_T = -(∂V/∂T)_P`
   * - `(∂T/∂P)_S = (∂V/∂S)_P`
   */
  fun verifyIdealGasMaxwellRelations(
    state: ThermodynamicState,
    gas: IdealGasSpec,
  ): ThermoResult<MaxwellRelationsCheck> {
    val n = state.moles
    val t = state.temperatureK
    val v = state.volumeM3
    val p = state.pressurePa
    if (n <= 0.0 || t <= 0.0 || v <= 0.0 || p <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("State variables must be > 0"))
    }
    val cv = n * 0.5 * gas.degreesOfFreedom * R
    val cp = cv + n * R
    val gamma = gas.gamma
    val sRef = cv * ln(t) + n * R * ln(v)

    fun pOfTV(tt: Double, vv: Double) = n * R * tt / vv
    fun vOfTP(tt: Double, pp: Double) = n * R * tt / pp
    fun sOfTV(tt: Double, vv: Double) = cv * ln(tt) + n * R * ln(vv)
    fun sOfTP(tt: Double, pp: Double) = cp * ln(tt) - n * R * ln(pp)
    fun tOfSV(ss: Double, vv: Double) = exp((ss - n * R * ln(vv)) / cv)
    fun tOfSP(ss: Double, pp: Double) = exp((ss + n * R * ln(pp)) / cp)
    fun pOfSV(ss: Double, vv: Double) = n * R * tOfSV(ss, vv) / vv
    fun vOfSP(ss: Double, pp: Double) = n * R * tOfSP(ss, pp) / pp

    val eps = 1e-6
    val dv = v * eps
    val dt = t * eps
    val dp = p * eps
    val ds = max(abs(sRef), 1.0) * eps
    val sTP = sOfTP(t, p)

    val lhs1 = (tOfSV(sRef, v + dv) - tOfSV(sRef, v - dv)) / (2.0 * dv)
    val rhs1 = -((pOfSV(sRef + ds, v) - pOfSV(sRef - ds, v)) / (2.0 * ds))
    val lhs2 = (sOfTV(t, v + dv) - sOfTV(t, v - dv)) / (2.0 * dv)
    val rhs2 = (pOfTV(t + dt, v) - pOfTV(t - dt, v)) / (2.0 * dt)
    val lhs3 = (sOfTP(t, p + dp) - sOfTP(t, p - dp)) / (2.0 * dp)
    val rhs3 = -((vOfTP(t + dt, p) - vOfTP(t - dt, p)) / (2.0 * dt))
    val lhs4 = (tOfSP(sTP, p + dp) - tOfSP(sTP, p - dp)) / (2.0 * dp)
    val rhs4 = (vOfSP(sTP + ds, p) - vOfSP(sTP - ds, p)) / (2.0 * ds)

    fun relErr(a: Double, b: Double): Double = abs(a - b) / max(1e-30, max(abs(a), abs(b)))
    val maxRes = maxOf(relErr(lhs1, rhs1), relErr(lhs2, rhs2), relErr(lhs3, rhs3), relErr(lhs4, rhs4))
    // Keep gamma used cleanly to avoid dead-variable warnings if refactored
    check(gamma > 1.0)
    return ThermoResult.Ok(
      MaxwellRelationsCheck(lhs1, rhs1, lhs2, rhs2, lhs3, rhs3, lhs4, rhs4, maxRes),
    )
  }

  /**
   * Joule–Thomson coefficient `μ_JT = (∂T/∂P)_H` (K/Pa) for a van der Waals gas (T80):
   * `μ_JT = (V_m / C_p,m) * [ (2 a (V_m - b)² / (R T V_m³ - 2 a (V_m - b)²)) * ... ]`
   * Exact expression: `μ_JT = [ (2 a / (R T)) ((V_m - b)/V_m)² - b ] / [ C_p,m * (1 - 2a(V_m - b)²/(R T V_m³)) ]`.
   * Returns `0.0` exactly when `a == 0 && b == 0` (ideal gas).
   */
  fun jouleThomsonCoefficientVdW(
    molarVolumeM3PerMol: Double,
    temperatureK: Double,
    molarCpJPerMolK: Double,
    params: VanDerWaalsParams,
  ): ThermoResult<Double> {
    if (molarVolumeM3PerMol <= params.bM3PerMol || temperatureK <= 0.0 || molarCpJPerMolK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require V_m > b, T > 0, and C_p,m > 0"))
    }
    val vm = molarVolumeM3PerMol
    val a = params.aPaM6PerMol2
    val b = params.bM3PerMol
    val rT = R * temperatureK
    val vmb = vm - b
    val denomStability = 1.0 - (2.0 * a * vmb * vmb) / (rT * vm * vm * vm)
    if (abs(denomStability) < 1e-12) {
      return ThermoResult.Err(ThermoFailure.UnphysicalState("Near spinodal/critical singularity"))
    }
    val num = (2.0 * a / rT) * (vmb / vm) * (vmb / vm) - b
    return ThermoResult.Ok(num / (molarCpJPerMolK * denomStability))
  }

  /**
   * Exact finite-molar-volume Joule–Thomson inversion temperature `T_inv(V_m)` (K) for a van der
   * Waals gas, where `μ_JT(V_m, T_inv) = 0`:
   * `T_inv(V_m) = (2 a / (R b)) * ((V_m - b) / V_m)²`.
   * In the low-density limit `V_m → ∞`, this reduces to `T_inv,max = 2 a / (R b)`.
   */
  fun jouleThomsonInversionTempVdWK(
    molarVolumeM3PerMol: Double,
    params: VanDerWaalsParams,
  ): ThermoResult<Double> {
    if (!molarVolumeM3PerMol.isFinite() || molarVolumeM3PerMol <= params.bM3PerMol ||
      params.bM3PerMol <= 0.0 || params.aPaM6PerMol2 <= 0.0
    ) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require a > 0, b > 0, and V_m > b"))
    }
    val ratio = (molarVolumeM3PerMol - params.bM3PerMol) / molarVolumeM3PerMol
    return ThermoResult.Ok((2.0 * params.aPaM6PerMol2 / (R * params.bM3PerMol)) * ratio * ratio)
  }

  /**
   * Continuous, strictly monotonically increasing Debye solid entropy `S(T)` (J/K) for **T74**:
   * `S(T) = 3 n R [ (4/3) D₃(y) − ln(1 − e^(−y)) ]`, with `y = Θ_D / T` and
   * `D₃(y) = (3/y³) ∫₀ʸ x³ / (eˣ − 1) dx` evaluated via [Quadrature.adaptiveSimpson].
   *
   * Smoothly satisfies the Nernst–Planck Third Law (`S(T) → (4π⁴/5) n R (T/Θ_D)³ → 0` as `T → 0`)
   * with no piecewise discontinuity.
   */
  fun debyeSolidEntropyJPerK(
    moles: Double,
    temperatureK: Double,
    debyeTempK: Double,
  ): ThermoResult<Double> {
    if (!moles.isFinite() || !temperatureK.isFinite() || !debyeTempK.isFinite()) {
      return ThermoResult.Err(ThermoFailure.NonFiniteInput("Debye entropy inputs must be finite"))
    }
    if (moles <= 0.0 || temperatureK < 0.0 || debyeTempK <= 0.0) {
      return ThermoResult.Err(ThermoFailure.InvalidInput("Require n > 0, Θ_D > 0, and T >= 0"))
    }
    if (temperatureK == 0.0) return ThermoResult.Ok(0.0)
    val y = debyeTempK / temperatureK
    // For y > 40, e^(-y) < 5e-18 (below IEEE-754 double precision), so the integral equals π⁴/15 exactly.
    if (y > 40.0) {
      val x = 1.0 / y
      return ThermoResult.Ok(moles * R * (4.0 * PI.pow(4.0) / 5.0) * x * x * x)
    }
    val quadRes = Quadrature.adaptiveSimpson(
      f = { x -> if (x <= 1e-9) x * x else (x * x * x) / kotlin.math.expm1(x) },
      a = 0.0,
      b = y,
      absTol = 1e-11,
      relTol = 1e-11,
    )
    val integral = when (quadRes) {
      is QuadratureResult.Succeeded -> quadRes.value
      is QuadratureResult.Failed -> return ThermoResult.Err(ThermoFailure.ConvergenceFailure(quadRes.failure.toString()))
    }
    val d3 = 3.0 * integral / (y * y * y)
    val termLog = -ln(-kotlin.math.expm1(-y))
    return ThermoResult.Ok(3.0 * moles * R * ((4.0 / 3.0) * d3 + termLog))
  }
}
