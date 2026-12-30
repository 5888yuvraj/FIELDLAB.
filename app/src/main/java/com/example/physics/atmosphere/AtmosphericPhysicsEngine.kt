package com.example.physics.atmosphere

import com.example.physics.astrophysics.AstrophysicsEngine
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Pure Kotlin/JVM atmospheric and environmental physics engine (`Branch A`, group **`A-F`**,
 * `A76–A90` educational scope; `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` —
 * no fabricated individual A concept IDs).
 *
 * Covers isothermal & piecewise-linear barometric profiles, hydrostatic consistency checks,
 * dry/moist adiabatic lapse rates, 0D radiative equilibrium & grey-atmosphere greenhouse models,
 * empirical CO₂ forcing, and aerosol optical-depth/Beer–Lambert/optically-thin forcing estimates.
 *
 * Reuses EF-2 [PhysicalConstants] & [Quadrature.adaptiveSimpson], EF-9 [ThermodynamicsEngine]
 * (`idealGasPressurePa`, `clausiusClapeyronPressurePa`, `blackbodySummary`), and
 * EF-20 [AstrophysicsEngine.effectiveTemperatureK].
 *
 * Excludes full weather forecasting, 3D general circulation models (GCMs), spectral line-by-line
 * radiative transfer, detailed cloud microphysics, lightning, and coupled Earth-system chemistry.
 */
object AtmosphericPhysicsEngine {
  private val R_GAS = PhysicalConstants.MOLAR_GAS_CONSTANT_R

  // ---- Barometric structure & hydrostatic consistency (A76–A78) ----

  /** Ideal-gas isothermal atmosphere profile `P(z) = P_0 exp(-z / H)`. */
  fun isothermalBarometricState(
    altitudeM: Double,
    temperatureK: Double = AtmosphereConstants.STANDARD_TEMP_K,
    surfacePressurePa: Double = AtmosphereConstants.STANDARD_PRESSURE_PA,
    molarMassKgPerMol: Double = AtmosphereConstants.DRY_AIR_MOLAR_MASS_KG_MOL,
    gravityMps2: Double = AtmosphereConstants.G0_MPS2,
  ): AtmosphereResult<AtmosphericState> {
    if (!altitudeM.isFinite() || altitudeM < 0.0 || !temperatureK.isFinite() || temperatureK <= 0.0 ||
      !surfacePressurePa.isFinite() || surfacePressurePa <= 0.0 ||
      !molarMassKgPerMol.isFinite() || molarMassKgPerMol <= 0.0 ||
      !gravityMps2.isFinite() || gravityMps2 <= 0.0
    ) {
      return errInvalid("Require altitude >= 0 and strictly positive finite T, P0, molarMass, and gravity")
    }
    val scaleH = (R_GAS * temperatureK) / (molarMassKgPerMol * gravityMps2)
    val p = surfacePressurePa * exp(-altitudeM / scaleH)
    val rho = (p * molarMassKgPerMol) / (R_GAS * temperatureK)
    val residual = idealGasResidual(p, rho, temperatureK, molarMassKgPerMol)
    return AtmosphereResult.Ok(
      AtmosphericState(
        tier = AtmosphereModelTier.BAROMETRIC_IDEAL_GAS,
        altitudeM = altitudeM,
        temperatureK = temperatureK,
        pressurePa = p,
        densityKgM3 = rho,
        scaleHeightM = scaleH,
        layerName = "Isothermal",
        idealGasResidualPa = residual,
      ),
    )
  }

  /** Piecewise-linear temperature barometric profile (defaults to US Standard Atmosphere 1976 layers). */
  fun layeredBarometricState(
    altitudeM: Double,
    layers: List<AtmosphereLayer> = AtmosphereLayer.US_STANDARD_1976_LAYERS,
    surfaceTemperatureK: Double = AtmosphereConstants.STANDARD_TEMP_K,
    surfacePressurePa: Double = AtmosphereConstants.STANDARD_PRESSURE_PA,
    molarMassKgPerMol: Double = AtmosphereConstants.DRY_AIR_MOLAR_MASS_KG_MOL,
    gravityMps2: Double = AtmosphereConstants.G0_MPS2,
  ): AtmosphereResult<AtmosphericState> {
    if (layers.isEmpty() || !altitudeM.isFinite() || !surfaceTemperatureK.isFinite() || surfaceTemperatureK <= 0.0 ||
      !surfacePressurePa.isFinite() || surfacePressurePa <= 0.0 ||
      !molarMassKgPerMol.isFinite() || molarMassKgPerMol <= 0.0 ||
      !gravityMps2.isFinite() || gravityMps2 <= 0.0
    ) {
      return errInvalid("Require non-empty layers, finite altitude, and positive finite T0, P0, molarMass, gravity")
    }
    val zMin = layers.first().baseAltitudeM
    val zMax = layers.last().topAltitudeM
    if (altitudeM < zMin || altitudeM > zMax) {
      return errDomain("altitudeM ($altitudeM) outside layered atmosphere range [$zMin, $zMax] m")
    }
    var tBase = surfaceTemperatureK
    var pBase = surfacePressurePa
    var prevTop = zMin
    for (layer in layers) {
      if (!layer.baseAltitudeM.isFinite() || !layer.topAltitudeM.isFinite() || !layer.lapseRateKPerM.isFinite() ||
        layer.topAltitudeM <= layer.baseAltitudeM || abs(layer.baseAltitudeM - prevTop) > 1e-6
      ) {
        return errInvalid("Layers must be contiguous, finite, and strictly increasing at '${layer.name}'")
      }
      val zEnd = minOf(altitudeM, layer.topAltitudeM)
      val dz = zEnd - layer.baseAltitudeM
      val l = layer.lapseRateKPerM
      val tEnd = tBase + l * dz
      if (tEnd <= 0.0) {
        return errDomain("Non-positive temperature ($tEnd K) reached inside layer '${layer.name}'")
      }
      val pEnd = if (abs(l) < 1e-12) {
        pBase * exp((-gravityMps2 * molarMassKgPerMol * dz) / (R_GAS * tBase))
      } else {
        val exponent = -(gravityMps2 * molarMassKgPerMol) / (R_GAS * l)
        pBase * (tEnd / tBase).pow(exponent)
      }
      if (altitudeM <= layer.topAltitudeM) {
        val rho = (pEnd * molarMassKgPerMol) / (R_GAS * tEnd)
        val scaleH = (R_GAS * tEnd) / (molarMassKgPerMol * gravityMps2)
        val residual = idealGasResidual(pEnd, rho, tEnd, molarMassKgPerMol)
        return AtmosphereResult.Ok(
          AtmosphericState(
            tier = AtmosphereModelTier.BAROMETRIC_IDEAL_GAS,
            altitudeM = altitudeM,
            temperatureK = tEnd,
            pressurePa = pEnd,
            densityKgM3 = rho,
            scaleHeightM = scaleH,
            layerName = layer.name,
            idealGasResidualPa = residual,
          ),
        )
      }
      tBase = tEnd
      pBase = pEnd
      prevTop = layer.topAltitudeM
    }
    return errDomain("altitudeM ($altitudeM) exceeded final layer top")
  }

  /**
   * Checks hydrostatic consistency `P(zLow) - P(zHigh) ≈ ∫_{zLow}^{zHigh} ρ(z) g dz` using
   * EF-2 [Quadrature.adaptiveSimpson].
   */
  fun verifyHydrostaticConsistency(
    zLowM: Double,
    zHighM: Double,
    layers: List<AtmosphereLayer> = AtmosphereLayer.US_STANDARD_1976_LAYERS,
    surfaceTemperatureK: Double = AtmosphereConstants.STANDARD_TEMP_K,
    surfacePressurePa: Double = AtmosphereConstants.STANDARD_PRESSURE_PA,
    molarMassKgPerMol: Double = AtmosphereConstants.DRY_AIR_MOLAR_MASS_KG_MOL,
    gravityMps2: Double = AtmosphereConstants.G0_MPS2,
  ): AtmosphereResult<HydrostaticCheckResult> {
    if (!zLowM.isFinite() || !zHighM.isFinite() || zHighM <= zLowM) {
      return errInvalid("Require finite zHighM > zLowM")
    }
    val sLow = when (val r = layeredBarometricState(zLowM, layers, surfaceTemperatureK, surfacePressurePa, molarMassKgPerMol, gravityMps2)) {
      is AtmosphereResult.Ok -> r.value
      is AtmosphereResult.Err -> return r
    }
    val sHigh = when (val r = layeredBarometricState(zHighM, layers, surfaceTemperatureK, surfacePressurePa, molarMassKgPerMol, gravityMps2)) {
      is AtmosphereResult.Ok -> r.value
      is AtmosphereResult.Err -> return r
    }
    val pDrop = sLow.pressurePa - sHigh.pressurePa
    var weight = 0.0
    var failedEval = false
    for (layer in layers) {
      val a = maxOf(zLowM, layer.baseAltitudeM)
      val b = minOf(zHighM, layer.topAltitudeM)
      if (b <= a) continue
      val q = Quadrature.adaptiveSimpson(
        f = { z ->
          when (val r = layeredBarometricState(z, layers, surfaceTemperatureK, surfacePressurePa, molarMassKgPerMol, gravityMps2)) {
            is AtmosphereResult.Ok -> r.value.densityKgM3 * gravityMps2
            is AtmosphereResult.Err -> {
              failedEval = true
              Double.NaN
            }
          }
        },
        a = a,
        b = b,
        absTol = 1e-4,
        relTol = 1e-9,
      )
      if (failedEval) return errDomain("Atmosphere profile evaluation failed inside [$a, $b] m")
      when (q) {
        is QuadratureResult.Succeeded -> weight += q.value
        is QuadratureResult.Failed -> return AtmosphereResult.Err(AtmosphereFailure.NumericalFailure("Hydrostatic quadrature failed on [$a, $b]: ${q.failure}"))
      }
    }
    val relRes = if (pDrop > 0.0) abs(pDrop - weight) / pDrop else abs(pDrop - weight)
    return AtmosphereResult.Ok(
      HydrostaticCheckResult(
        tier = AtmosphereModelTier.BAROMETRIC_IDEAL_GAS,
        zLowM = zLowM,
        zHighM = zHighM,
        pressureDropPa = pDrop,
        integratedColumnWeightPa = weight,
        relativeResidual = relRes,
      ),
    )
  }

  // ---- Dry & moist adiabatic lapse rates (A76–A78) ----

  /**
   * Computes dry (`Γ_d = g / c_p`) and moist adiabatic lapse rates at `(T, P)`, delegating
   * saturation vapor pressure `e_s(T)` to EF-9 [ThermodynamicsEngine.clausiusClapeyronPressurePa].
   */
  fun adiabaticLapseRates(
    temperatureK: Double,
    pressurePa: Double,
    gravityMps2: Double = AtmosphereConstants.G0_MPS2,
    cpDryJPerKgK: Double = AtmosphereConstants.DRY_AIR_CP_J_KG_K,
    latentHeatVapJPerKg: Double = AtmosphereConstants.WATER_LATENT_HEAT_VAP_J_KG,
  ): AtmosphereResult<LapseRateResult> {
    if (!temperatureK.isFinite() || temperatureK <= 0.0 || !pressurePa.isFinite() || pressurePa <= 0.0 ||
      !gravityMps2.isFinite() || gravityMps2 <= 0.0 || !cpDryJPerKgK.isFinite() || cpDryJPerKgK <= 0.0 ||
      !latentHeatVapJPerKg.isFinite() || latentHeatVapJPerKg <= 0.0
    ) {
      return errInvalid("All lapse-rate inputs must be finite and > 0")
    }
    val molarLv = latentHeatVapJPerKg * AtmosphereConstants.WATER_VAPOR_MOLAR_MASS_KG_MOL
    val es = when (
      val r = ThermodynamicsEngine.clausiusClapeyronPressurePa(
        p1Pa = AtmosphereConstants.REF_SAT_VAPOR_PRESSURE_0C_PA,
        t1K = AtmosphereConstants.REF_TEMP_0C_K,
        t2K = temperatureK,
        molarEnthalpyVapJPerMol = molarLv,
      )
    ) {
      is ThermoResult.Ok -> r.value
      is ThermoResult.Err -> return errInvalid("Clausius–Clapeyron failed: ${r.failure}")
    }
    if (pressurePa <= es) {
      return errDomain("pressurePa ($pressurePa) <= saturation vapor pressure ($es): boiling/superheated regime")
    }
    val eps = AtmosphereConstants.WATER_VAPOR_MOLAR_MASS_KG_MOL / AtmosphereConstants.DRY_AIR_MOLAR_MASS_KG_MOL
    val rDry = R_GAS / AtmosphereConstants.DRY_AIR_MOLAR_MASS_KG_MOL
    val rVap = R_GAS / AtmosphereConstants.WATER_VAPOR_MOLAR_MASS_KG_MOL
    val rSat = (eps * es) / (pressurePa - es)
    val gammaDry = gravityMps2 / cpDryJPerKgK
    val num = 1.0 + (latentHeatVapJPerKg * rSat) / (rDry * temperatureK)
    val den = 1.0 + (latentHeatVapJPerKg * latentHeatVapJPerKg * rSat) / (cpDryJPerKgK * rVap * temperatureK * temperatureK)
    val gammaMoist = gammaDry * (num / den)
    return AtmosphereResult.Ok(
      LapseRateResult(
        tier = AtmosphereModelTier.ADIABATIC_LAPSE_APPROX,
        temperatureK = temperatureK,
        pressurePa = pressurePa,
        dryLapseRateKPerM = gammaDry,
        moistLapseRateKPerM = gammaMoist,
        saturationVaporPressurePa = es,
        saturationMixingRatioKgPerKg = rSat,
        scopeNote = "Constant-L_v Clausius–Clapeyron liquid-water moist adiabat; omits ice-phase latent heat and condensate loading",
      ),
    )
  }

  // ---- Radiative equilibrium, grey greenhouse & empirical CO₂ forcing (A79–A81) ----

  /** Bare-rock 0D planetary radiative equilibrium temperature `T_eq = [(1 - α) S_0 / (4 σ)]^(1/4)`. */
  fun bareRockEquilibriumTempK(
    solarConstantWm2: Double = AtmosphereConstants.SOLAR_CONSTANT_1AU_WM2,
    bondAlbedo: Double = AtmosphereConstants.EARTH_REF_ALBEDO,
  ): AtmosphereResult<Double> {
    if (!solarConstantWm2.isFinite() || solarConstantWm2 <= 0.0 ||
      !bondAlbedo.isFinite() || bondAlbedo < 0.0 || bondAlbedo >= 1.0
    ) {
      return errInvalid("Require solarConstantWm2 > 0 and bondAlbedo in [0, 1)")
    }
    val fAbs = 0.25 * (1.0 - bondAlbedo) * solarConstantWm2
    // Cross-reuse EF-20 AstrophysicsEngine.effectiveTemperatureK with unit-radius proxy (L = 4π fAbs)
    return when (val r = AstrophysicsEngine.effectiveTemperatureK(4.0 * PI * fAbs, 1.0)) {
      is com.example.physics.astrophysics.AstroResult.Ok -> AtmosphereResult.Ok(r.value)
      is com.example.physics.astrophysics.AstroResult.Err -> errInvalid("Effective temperature failed: ${r.failure.message}")
    }
  }

  /**
   * Single-layer grey-atmosphere radiative balance (`SW`-transparent, `LW` emissivity [longwaveEmissivity] ∈ `[0, 1]`):
   * exact solution `T_s = T_eq / (1 - ε / 2)^(1/4)`.
   */
  fun singleLayerGreyGreenhouse(
    longwaveEmissivity: Double,
    solarConstantWm2: Double = AtmosphereConstants.SOLAR_CONSTANT_1AU_WM2,
    bondAlbedo: Double = AtmosphereConstants.EARTH_REF_ALBEDO,
  ): AtmosphereResult<RadiativeBalanceResult> {
    if (!longwaveEmissivity.isFinite() || longwaveEmissivity < 0.0 || longwaveEmissivity > 1.0) {
      return errInvalid("longwaveEmissivity must be in [0, 1], got $longwaveEmissivity")
    }
    val tEq = when (val r = bareRockEquilibriumTempK(solarConstantWm2, bondAlbedo)) {
      is AtmosphereResult.Ok -> r.value
      is AtmosphereResult.Err -> return r
    }
    val fAbs = 0.25 * (1.0 - bondAlbedo) * solarConstantWm2
    val tSurf = tEq / (1.0 - 0.5 * longwaveEmissivity).pow(0.25)
    return buildBalanceResult(
      modelName = "1-layer grey greenhouse (ε=$longwaveEmissivity)",
      solarConstantWm2 = solarConstantWm2,
      bondAlbedo = bondAlbedo,
      absorbedSolarFluxWm2 = fAbs,
      tEq = tEq,
      tSurf = tSurf,
      scopeNote = "Idealized 1-layer SW-transparent/LW-grey model; excludes convection, clouds, latent heat, and spectral bands",
    )
  }

  /**
   * Exact `N`-layer opaque (`ε = 1`) grey-atmosphere greenhouse model: `T_s = (N + 1)^(1/4) T_eq`.
   */
  fun opaqueNLayerGreenhouse(
    layerCountN: Int,
    solarConstantWm2: Double = AtmosphereConstants.SOLAR_CONSTANT_1AU_WM2,
    bondAlbedo: Double = AtmosphereConstants.EARTH_REF_ALBEDO,
  ): AtmosphereResult<RadiativeBalanceResult> {
    if (layerCountN < 0) return errInvalid("layerCountN must be >= 0, got $layerCountN")
    val tEq = when (val r = bareRockEquilibriumTempK(solarConstantWm2, bondAlbedo)) {
      is AtmosphereResult.Ok -> r.value
      is AtmosphereResult.Err -> return r
    }
    val fAbs = 0.25 * (1.0 - bondAlbedo) * solarConstantWm2
    val tSurf = tEq * (layerCountN + 1.0).pow(0.25)
    return buildBalanceResult(
      modelName = "$layerCountN-layer opaque grey greenhouse",
      solarConstantWm2 = solarConstantWm2,
      bondAlbedo = bondAlbedo,
      absorbedSolarFluxWm2 = fAbs,
      tEq = tEq,
      tSurf = tSurf,
      scopeNote = "Pure radiative equilibrium with N opaque blackbody layers; ignores convective adjustment",
    )
  }

  /** Two-stream Eddington grey optical-depth radiative equilibrium: `T_s = (1 + τ_IR / 2)^(1/4) T_eq`. */
  fun greyOpticalDepthGreenhouse(
    longwaveOpticalDepthTau: Double,
    solarConstantWm2: Double = AtmosphereConstants.SOLAR_CONSTANT_1AU_WM2,
    bondAlbedo: Double = AtmosphereConstants.EARTH_REF_ALBEDO,
  ): AtmosphereResult<RadiativeBalanceResult> {
    if (!longwaveOpticalDepthTau.isFinite() || longwaveOpticalDepthTau < 0.0) {
      return errInvalid("longwaveOpticalDepthTau must be finite and >= 0")
    }
    val tEq = when (val r = bareRockEquilibriumTempK(solarConstantWm2, bondAlbedo)) {
      is AtmosphereResult.Ok -> r.value
      is AtmosphereResult.Err -> return r
    }
    val fAbs = 0.25 * (1.0 - bondAlbedo) * solarConstantWm2
    val tSurf = tEq * (1.0 + 0.5 * longwaveOpticalDepthTau).pow(0.25)
    return buildBalanceResult(
      modelName = "Two-stream grey optical depth (τ=$longwaveOpticalDepthTau)",
      solarConstantWm2 = solarConstantWm2,
      bondAlbedo = bondAlbedo,
      absorbedSolarFluxWm2 = fAbs,
      tEq = tEq,
      tSurf = tSurf,
      scopeNote = "Continuous two-stream radiative-equilibrium limit T_s⁴ = (1 + τ/2) T_eq⁴; excludes convection",
    )
  }

  /** Empirical IPCC/Myhre CO₂ radiative forcing estimate `ΔF = 5.35 ln(C / C_0)` (W/m²). */
  fun co2RadiativeForcingWm2(concentrationPpm: Double, referencePpm: Double = 280.0): AtmosphereResult<Double> {
    if (!concentrationPpm.isFinite() || concentrationPpm <= 0.0 || !referencePpm.isFinite() || referencePpm <= 0.0) {
      return errInvalid("CO₂ concentrations must be finite and > 0 ppm")
    }
    return AtmosphereResult.Ok(5.35 * ln(concentrationPpm / referencePpm))
  }

  // ---- Aerosol optical depth, Beer–Lambert attenuation & direct forcing (A82–A84) ----

  /**
   * Computes Angstrom-scaled aerosol optical depth `τ(λ) = τ_ref (λ / λ_ref)^(-α)`,
   * plane-parallel Beer–Lambert direct transmittance `exp(-τ / cos θ_z)`, and optional
   * optically thin direct aerosol radiative forcing estimate (Haywood & Shine 1995 form).
   */
  fun aerosolOptics(
    referenceTau: Double,
    referenceWavelengthNm: Double = 550.0,
    wavelengthNm: Double = 550.0,
    angstromExponent: Double = 1.3,
    solarZenithRad: Double = 0.0,
    singleScatteringAlbedo: Double? = null,
    upscatterFraction: Double = 0.25,
    surfaceAlbedo: Double = 0.15,
    cloudFraction: Double = 0.6,
    atmTransmittance: Double = 0.76,
    solarConstantWm2: Double = AtmosphereConstants.SOLAR_CONSTANT_1AU_WM2,
  ): AtmosphereResult<AerosolOpticsResult> {
    if (!referenceTau.isFinite() || referenceTau < 0.0 ||
      !referenceWavelengthNm.isFinite() || referenceWavelengthNm <= 0.0 ||
      !wavelengthNm.isFinite() || wavelengthNm <= 0.0 ||
      !angstromExponent.isFinite() || !solarZenithRad.isFinite() ||
      solarZenithRad < 0.0 || solarZenithRad >= (85.0 * PI / 180.0)
    ) {
      return errInvalid("Require tau >= 0, wavelengths > 0, finite Angstrom exponent, and zenith angle in [0, 85°)")
    }
    val tau = referenceTau * (wavelengthNm / referenceWavelengthNm).pow(-angstromExponent)
    val airMass = 1.0 / cos(solarZenithRad)
    val trans = exp(-tau * airMass)
    val forcing = if (singleScatteringAlbedo != null) {
      if (!singleScatteringAlbedo.isFinite() || singleScatteringAlbedo !in 0.0..1.0 ||
        !upscatterFraction.isFinite() || upscatterFraction !in 0.0..1.0 ||
        !surfaceAlbedo.isFinite() || surfaceAlbedo !in 0.0..1.0 ||
        !cloudFraction.isFinite() || cloudFraction !in 0.0..1.0 ||
        !atmTransmittance.isFinite() || atmTransmittance !in 0.0..1.0 ||
        !solarConstantWm2.isFinite() || solarConstantWm2 <= 0.0
      ) {
        return errInvalid("Aerosol forcing fractions/albedos must lie in [0, 1] and S0 > 0")
      }
      val rS = surfaceAlbedo
      val omega0 = singleScatteringAlbedo
      val bracket = omega0 * upscatterFraction * (1.0 - rS) * (1.0 - rS) - 2.0 * (1.0 - omega0) * rS
      -0.25 * solarConstantWm2 * atmTransmittance * atmTransmittance * (1.0 - cloudFraction) * bracket * tau
    } else {
      null
    }
    return AtmosphereResult.Ok(
      AerosolOpticsResult(
        tier = AtmosphereModelTier.AEROSOL_BEER_LAMBERT,
        wavelengthNm = wavelengthNm,
        opticalDepthAtLambda = tau,
        airMassFactor = airMass,
        directTransmittance = trans,
        attenuationFraction = 1.0 - trans,
        directRadiativeForcingWm2 = forcing,
        scopeNote = "Plane-parallel Beer–Lambert extinction (θ_z < 85°); forcing uses optically thin Haywood–Shine approximation (τ ≪ 1)",
      ),
    )
  }

  // ---- Helpers ----

  private fun idealGasResidual(pressurePa: Double, densityKgM3: Double, temperatureK: Double, molarMassKgPerMol: Double): Double {
    val molarVolume = molarMassKgPerMol / densityKgM3
    return when (val r = ThermodynamicsEngine.idealGasPressurePa(1.0, temperatureK, molarVolume)) {
      is ThermoResult.Ok -> abs(pressurePa - r.value)
      is ThermoResult.Err -> Double.NaN
    }
  }

  private fun buildBalanceResult(
    modelName: String,
    solarConstantWm2: Double,
    bondAlbedo: Double,
    absorbedSolarFluxWm2: Double,
    tEq: Double,
    tSurf: Double,
    scopeNote: String,
  ): AtmosphereResult<RadiativeBalanceResult> {
    val bb = when (val r = ThermodynamicsEngine.blackbodySummary(tSurf)) {
      is ThermoResult.Ok -> r.value
      is ThermoResult.Err -> return errInvalid("Blackbody summary failed: ${r.failure}")
    }
    return AtmosphereResult.Ok(
      RadiativeBalanceResult(
        tier = AtmosphereModelTier.RADIATIVE_GREY_BALANCE,
        modelName = modelName,
        solarConstantWm2 = solarConstantWm2,
        bondAlbedo = bondAlbedo,
        absorbedSolarFluxWm2 = absorbedSolarFluxWm2,
        bareRockEquilibriumTempK = tEq,
        surfaceTempK = tSurf,
        greenhouseWarmingK = tSurf - tEq,
        surfaceBlackbody = bb,
        scopeNote = scopeNote,
      ),
    )
  }

  private fun errInvalid(msg: String): AtmosphereResult.Err = AtmosphereResult.Err(AtmosphereFailure.InvalidInput(msg))
  private fun errDomain(msg: String): AtmosphereResult.Err = AtmosphereResult.Err(AtmosphereFailure.OutOfValidityDomain(msg))
}
