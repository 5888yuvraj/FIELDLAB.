package com.example.physics.fluids

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Presets & DTOs for F50–F59 (F-D: Surface tension and capillarity) ----

/** Liquid presets with reference surface tension γ at 20°C and linear dγ/dT temperature sensitivity. */
enum class SurfaceLiquidPreset(
  val label: String,
  val gamma20C: Double, // N/m
  val dGammaPerK: Double, // N/(m·K), negative for ordinary liquids
  val densityKgM3: Double,
  val defaultContactAngleDeg: Double, // on clean glass
  val criticalTempC: Double,
) {
  WATER("Water", 0.0728, -1.52e-4, 998.2, 20.0, 373.9),
  SOAP_SOLUTION("Soap Solution", 0.0250, -0.80e-4, 1_000.0, 12.0, 373.9),
  ETHANOL("Ethanol", 0.0221, -0.83e-4, 789.0, 0.0, 241.0),
  OLIVE_OIL("Olive Oil", 0.0320, -0.70e-4, 910.0, 28.0, 420.0),
  MERCURY("Mercury", 0.4865, -2.05e-4, 13_546.0, 140.0, 1_477.0),
}

enum class InterfaceSurfacePreset(val label: String, val contactAngleDeg: Double, val adhesionRatio: Double) {
  SUPERHYDROPHILIC("Clean Glass (Wetting)", 10.0, 1.85),
  HYDROPHILIC("Treated Glass", 38.0, 1.40),
  NEUTRAL("Waxed Quartz", 90.0, 1.00),
  HYDROPHOBIC("PTFE / Teflon", 112.0, 0.62),
  SUPERHYDROPHOBIC("Lotus Coating", 152.0, 0.20),
}

data class SurfaceTensionEval(
  val liquid: SurfaceLiquidPreset,
  val temperatureC: Double,
  val gammaNPerM: Double,
  val gammaMNPerM: Double,
  val filmLengthM: Double,
  val singleInterfaceForceN: Double, // γ·L
  val twoInterfaceForceN: Double, // 2·γ·L (e.g. wire frame film)
  val tempCurveToGammaMN: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class SurfaceEnergyEval(
  val liquid: SurfaceLiquidPreset,
  val gammaNPerM: Double,
  val initialRadiusMm: Double,
  val finalRadiusMm: Double,
  val deltaAreaSingleM2: Double,
  val deltaAreaFilmM2: Double,
  val energyChangeDropJ: Double,
  val energyChangeFilmJ: Double,
  val energyCurveRadiusToUJ: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class CohesionAdhesionEval(
  val cohesionStrength: Double, // normalized 0.1..2.0
  val adhesionStrength: Double, // normalized 0.1..2.0
  val adhesionToCohesionRatio: Double,
  val predictedContactAngleDeg: Double,
  val wettingLabel: String,
  val meniscusProfileXToZ: List<Pair<Double, Double>>, // normalized x in [-1,1]
  val scopeNote: String,
)

data class ContactAngleEval(
  val gammaLv: Double, // N/m
  val gammaSv: Double, // N/m
  val gammaSl: Double, // N/m
  val cosThetaYoung: Double,
  val contactAngleDeg: Double,
  val classification: String,
  val isCompleteWetting: Boolean,
  val isCompleteDewetting: Boolean,
  val dropletOutline: List<Pair<Double, Double>>, // normalized (x, y)
  val scopeNote: String,
)

data class CapillaryRiseEval(
  val liquid: SurfaceLiquidPreset,
  val tubeRadiusMm: Double,
  val contactAngleDeg: Double,
  val gravityMPerS2: Double,
  val capillaryHeightMm: Double, // + rise, - depression
  val bondNumber: Double,
  val isEquilibriumValid: Boolean,
  val radiusCurveMmToHeightMm: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

data class MeniscusEval(
  val liquid: SurfaceLiquidPreset,
  val tubeRadiusMm: Double,
  val contactAngleDeg: Double,
  val meniscusRadiusOfCurvatureMm: Double, // positive = concave, negative = convex, null/inf = flat
  val meniscusSagMm: Double, // edge minus center (+ concave, - convex)
  val meniscusKind: String,
  val profileXToZ: List<Pair<Double, Double>>, // (r/R in [-1,1], z/R)
  val scopeNote: String,
)

data class LaplacePressureEval(
  val liquid: SurfaceLiquidPreset,
  val radiusMm: Double,
  val gammaNPerM: Double,
  val interfaceCount: Int, // 1 for liquid drop, 2 for soap bubble
  val excessPressurePa: Double,
  val companionPressurePa: Double, // the opposite case for clear drop vs bubble comparison
  val internalGaugePressurePa: Double,
  val externalRefPressurePa: Double,
  val radiusCurveMmToPa: List<Pair<Double, Double>>,
  val scopeNote: String,
)

data class SoapFilmEval(
  val liquid: SurfaceLiquidPreset,
  val gammaNPerM: Double,
  val widthM: Double,
  val lengthM: Double,
  val extensionM: Double,
  val totalSurfaceAreaM2: Double, // 2 * width * length
  val tensionForceN: Double, // 2 * gamma * width
  val workDoneJ: Double, // F * extension = 2 * gamma * width * extension
  val totalSurfaceEnergyJ: Double, // 2 * gamma * width * (length + extension)
  val scopeNote: String,
)

data class CapillaryComparisonEval(
  val liquid: SurfaceLiquidPreset,
  val contactAngleDeg: Double,
  val radiusAMm: Double,
  val radiusBMm: Double,
  val riseAMm: Double,
  val riseBMm: Double,
  val ratioAOverB: Double,
  val bondA: Double,
  val bondB: Double,
  val curvesMmToHeight: List<Pair<Double, Double>>,
  val warningNote: String?,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade for Branch `F`, Group **`F-D` (`F50–F59`)**:
 * Surface tension, surface energy, cohesion/adhesion, Young's contact angle,
 * Jurin's capillary rise/depression, meniscus curvature, liquid drop vs soap bubble
 * Laplace excess pressures, and two-surface soap films.
 */
object FluidSurfaceTensionFacade {

  private fun err(msg: String) = FluidResult.Err(FluidFailure.InvalidInput(msg))

  fun gammaAtTemperature(liquid: SurfaceLiquidPreset, temperatureC: Double): Double {
    val clampedT = temperatureC.coerceIn(0.0, liquid.criticalTempC)
    return max(0.0, liquid.gamma20C + liquid.dGammaPerK * (clampedT - 20.0))
  }

  // ---- F50: Surface tension ----
  fun evaluateSurfaceTension(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER,
    temperatureC: Double = 20.0,
    filmLengthM: Double = 0.08,
  ): FluidResult<SurfaceTensionEval> {
    if (!temperatureC.isFinite() || temperatureC !in 0.0..120.0) return err("temperatureC must be in [0, 120] °C")
    if (!filmLengthM.isFinite() || filmLengthM !in 0.005..0.5) return err("filmLengthM must be in [0.005, 0.5] m")
    val g = gammaAtTemperature(liquid, temperatureC)
    val curve = (0..24).map { i ->
      val t = i * 5.0
      t to (gammaAtTemperature(liquid, t) * 1_000.0)
    }
    return FluidResult.Ok(
      SurfaceTensionEval(
        liquid = liquid,
        temperatureC = temperatureC,
        gammaNPerM = g,
        gammaMNPerM = g * 1_000.0,
        filmLengthM = filmLengthM,
        singleInterfaceForceN = g * filmLengthM,
        twoInterfaceForceN = 2.0 * g * filmLengthM,
        tempCurveToGammaMN = curve,
        scopeNote = "Linearized liquid-vapor surface tension γ(T) near 20°C; single interface F = γL vs two-surface wire film F = 2γL. Ignores surfactant transport and evaporation.",
      ),
    )
  }

  // ---- F51: Surface energy ----
  fun evaluateSurfaceEnergy(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER,
    initialRadiusMm: Double = 1.0,
    finalRadiusMm: Double = 2.5,
  ): FluidResult<SurfaceEnergyEval> {
    if (!initialRadiusMm.isFinite() || initialRadiusMm !in 0.1..20.0) return err("initialRadiusMm must be in [0.1, 20] mm")
    if (!finalRadiusMm.isFinite() || finalRadiusMm !in 0.1..25.0) return err("finalRadiusMm must be in [0.1, 25] mm")
    val r1 = initialRadiusMm / 1_000.0
    val r2 = finalRadiusMm / 1_000.0
    val g = liquid.gamma20C
    val dASingle = 4.0 * PI * (r2 * r2 - r1 * r1)
    val dAFilm = 2.0 * dASingle
    val curve = (0..24).map { i ->
      val rMm = 0.2 + 19.8 * i / 24.0
      val rM = rMm / 1_000.0
      rMm to (g * 4.0 * PI * rM * rM * 1e6) // µJ
    }
    return FluidResult.Ok(
      SurfaceEnergyEval(
        liquid = liquid,
        gammaNPerM = g,
        initialRadiusMm = initialRadiusMm,
        finalRadiusMm = finalRadiusMm,
        deltaAreaSingleM2 = dASingle,
        deltaAreaFilmM2 = dAFilm,
        energyChangeDropJ = g * dASingle,
        energyChangeFilmJ = g * dAFilm,
        energyCurveRadiusToUJ = curve,
        scopeNote = "Surface energy density equals surface tension γ (J/m² = N/m). Spherical drop uses 1 interface (4πr²); thin soap bubble/film uses 2 interfaces (8πr²).",
      ),
    )
  }

  // ---- F52: Cohesion and adhesion ----
  fun evaluateCohesionAdhesion(
    cohesionStrength: Double = 1.0,
    adhesionStrength: Double = 1.35,
  ): FluidResult<CohesionAdhesionEval> {
    if (!cohesionStrength.isFinite() || cohesionStrength !in 0.1..2.0) return err("cohesionStrength must be in [0.1, 2.0]")
    if (!adhesionStrength.isFinite() || adhesionStrength !in 0.1..2.0) return err("adhesionStrength must be in [0.1, 2.0]")
    val ratio = adhesionStrength / cohesionStrength
    // Educational mapping: W_SL / W_LL = ratio -> cos θ = 2*(adhesion/(2*cohesion)) - 1 = ratio - 1, clamped to [-1, 1]
    val cosTheta = (ratio - 1.0).coerceIn(-1.0, 1.0)
    val thetaDeg = Math.toDegrees(kotlin.math.acos(cosTheta))
    val label = when {
      thetaDeg < 15.0 -> "STRONGLY WETTING (ADHESION ≫ COHESION)"
      thetaDeg < 85.0 -> "WETTING (ADHESION > COHESION)"
      thetaDeg <= 95.0 -> "NEUTRAL (BALANCED)"
      thetaDeg <= 150.0 -> "NON-WETTING (COHESION > ADHESION)"
      else -> "SUPER-NON-WETTING (COHESION ≫ ADHESION)"
    }
    val sag = cosTheta * 0.42
    val prof = (-12..12).map { i ->
      val x = i / 12.0
      x to (sag * x * x)
    }
    return FluidResult.Ok(
      CohesionAdhesionEval(
        cohesionStrength = cohesionStrength,
        adhesionStrength = adhesionStrength,
        adhesionToCohesionRatio = ratio,
        predictedContactAngleDeg = thetaDeg,
        wettingLabel = label,
        meniscusProfileXToZ = prof,
        scopeNote = "Simplified Young–Dupré illustration: cos θ ≈ (W_SL/W_LL) − 1 showing how stronger solid–liquid adhesion vs liquid–liquid cohesion switches concave wetting to convex non-wetting.",
      ),
    )
  }

  // ---- F53: Contact angle (Young's equation) ----
  fun evaluateContactAngle(
    gammaLv: Double = 0.0728,
    gammaSv: Double = 0.080,
    gammaSl: Double = 0.030,
  ): FluidResult<ContactAngleEval> {
    if (!gammaLv.isFinite() || gammaLv !in 0.005..0.6) return err("gammaLv must be in [0.005, 0.6] N/m")
    if (!gammaSv.isFinite() || gammaSv !in 0.0..0.8) return err("gammaSv must be in [0, 0.8] N/m")
    if (!gammaSl.isFinite() || gammaSl !in 0.0..0.8) return err("gammaSl must be in [0, 0.8] N/m")
    val rawCos = (gammaSv - gammaSl) / gammaLv
    val completeWet = rawCos >= 1.0
    val completeDewet = rawCos <= -1.0
    val cosC = rawCos.coerceIn(-1.0, 1.0)
    val thetaDeg = Math.toDegrees(kotlin.math.acos(cosC))
    val cls = when {
      completeWet -> "COMPLETE SPREADING (θ = 0°)"
      thetaDeg < 10.0 -> "SUPERHYDROPHILIC"
      thetaDeg < 90.0 -> "WETTING / HYDROPHILIC"
      abs(thetaDeg - 90.0) <= 1.5 -> "NEUTRAL (90°)"
      completeDewet -> "COMPLETE DEWETTING (θ = 180°)"
      thetaDeg < 150.0 -> "NON-WETTING / HYDROPHOBIC"
      else -> "SUPERHYDROPHOBIC"
    }
    // Normalized sessile spherical-cap droplet profile on y = 0
    val thetaRad = Math.toRadians(thetaDeg.coerceIn(8.0, 172.0))
    val capHalfW = 1.0
    val rc = capHalfW / sin(thetaRad)
    val yc = -rc * cos(thetaRad)
    val outline = (0..32).map { i ->
      val ang = (PI / 2.0 - thetaRad) + (2.0 * thetaRad) * (i / 32.0)
      (rc * cos(ang)) to max(0.0, yc + rc * sin(ang))
    }
    return FluidResult.Ok(
      ContactAngleEval(
        gammaLv = gammaLv,
        gammaSv = gammaSv,
        gammaSl = gammaSl,
        cosThetaYoung = rawCos,
        contactAngleDeg = thetaDeg,
        classification = cls,
        isCompleteWetting = completeWet,
        isCompleteDewetting = completeDewet,
        dropletOutline = outline,
        scopeNote = "Young's equilibrium equation: cos θ = (γ_SV − γ_SL) / γ_LV on an ideal flat, rigid, chemically homogeneous surface (no contact-angle hysteresis).",
      ),
    )
  }

  // ---- F54: Capillary rise and depression (Jurin's law) ----
  fun evaluateCapillaryRise(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER,
    tubeRadiusMm: Double = 0.6,
    contactAngleDeg: Double = liquid.defaultContactAngleDeg,
    gravityMPerS2: Double = FluidConstants.G0,
  ): FluidResult<CapillaryRiseEval> {
    if (!tubeRadiusMm.isFinite() || tubeRadiusMm !in 0.05..20.0) return err("tubeRadiusMm must be in [0.05, 20] mm")
    if (!contactAngleDeg.isFinite() || contactAngleDeg !in 0.0..180.0) return err("contactAngleDeg must be in [0, 180] deg")
    if (!gravityMPerS2.isFinite() || gravityMPerS2 !in 0.5..25.0) return err("gravityMPerS2 must be in [0.5, 25] m/s²")
    val rM = tubeRadiusMm / 1_000.0
    val rho = liquid.densityKgM3
    val g = liquid.gamma20C
    val hM = (2.0 * g * cos(Math.toRadians(contactAngleDeg))) / (rho * gravityMPerS2 * rM)
    val bo = (rho * gravityMPerS2 * rM * rM) / g
    val valid = bo < 1.0
    val warn = if (!valid) {
      "Bond number Bo = ${String.format("%.2f", bo)} ≥ 1: gravity dominates over capillarity; spherical-meniscus Jurin approximation weakens."
    } else null
    val curve = (0..24).map { i ->
      val radMm = 0.15 + 4.85 * i / 24.0
      val hMm = (2.0 * g * cos(Math.toRadians(contactAngleDeg))) / (rho * gravityMPerS2 * (radMm / 1_000.0)) * 1_000.0
      radMm to hMm.coerceIn(-120.0, 120.0)
    }
    return FluidResult.Ok(
      CapillaryRiseEval(
        liquid = liquid,
        tubeRadiusMm = tubeRadiusMm,
        contactAngleDeg = contactAngleDeg,
        gravityMPerS2 = gravityMPerS2,
        capillaryHeightMm = hM * 1_000.0,
        bondNumber = bo,
        isEquilibriumValid = valid,
        radiusCurveMmToHeightMm = curve,
        warningNote = warn,
        scopeNote = "Jurin's law h = 2γ cosθ / (ρ g r): positive rise for θ < 90° (wetting), negative depression for θ > 90° (non-wetting). Equilibrium vertical circular tube.",
      ),
    )
  }

  // ---- F55: Meniscus formation ----
  fun evaluateMeniscus(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER,
    tubeRadiusMm: Double = 2.0,
    contactAngleDeg: Double = liquid.defaultContactAngleDeg,
  ): FluidResult<MeniscusEval> {
    if (!tubeRadiusMm.isFinite() || tubeRadiusMm !in 0.2..20.0) return err("tubeRadiusMm must be in [0.2, 20] mm")
    if (!contactAngleDeg.isFinite() || contactAngleDeg !in 0.0..180.0) return err("contactAngleDeg must be in [0, 180] deg")
    val cosT = cos(Math.toRadians(contactAngleDeg))
    val rCurvMm = if (abs(cosT) < 1e-4) Double.POSITIVE_INFINITY else tubeRadiusMm / cosT
    val kind = when {
      abs(contactAngleDeg - 90.0) <= 2.0 -> "FLAT (θ ≈ 90°)"
      contactAngleDeg < 90.0 -> "CONCAVE UPWARD (WETTING)"
      else -> "CONVEX UPWARD (NON-WETTING)"
    }
    // Spherical-cap cross section normalized by tubeRadius
    val prof = (-16..16).map { i ->
      val xn = i / 16.0
      val zn = if (abs(cosT) < 1e-4) {
        0.0
      } else {
        val rc = 1.0 / cosT
        // z(0) = 0 at centerline; rises at wall for cosT > 0 (concave), drops at wall for cosT < 0 (convex)
        val sign = if (cosT > 0.0) 1.0 else -1.0
        val rad = abs(rc)
        sign * (rad - sqrt(max(0.0, rad * rad - xn * xn)))
      }
      xn to zn
    }
    val sagMm = (prof.last().second) * tubeRadiusMm
    return FluidResult.Ok(
      MeniscusEval(
        liquid = liquid,
        tubeRadiusMm = tubeRadiusMm,
        contactAngleDeg = contactAngleDeg,
        meniscusRadiusOfCurvatureMm = rCurvMm,
        meniscusSagMm = sagMm,
        meniscusKind = kind,
        profileXToZ = prof,
        scopeNote = "Small-Bond-number spherical-cap meniscus R_m = r / cosθ showing concave wetting (θ < 90°), flat neutral (90°), and convex non-wetting (θ > 90°) profiles.",
      ),
    )
  }

  // ---- F56: Excess pressure inside liquid drops (ΔP = 2γ / r, 1 interface) ----
  fun evaluateLiquidDropPressure(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER,
    radiusMm: Double = 0.8,
  ): FluidResult<LaplacePressureEval> = evaluateLaplace(liquid, radiusMm, interfaces = 1)

  // ---- F57: Excess pressure inside soap bubbles (ΔP = 4γ / r, 2 interfaces) ----
  fun evaluateSoapBubblePressure(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.SOAP_SOLUTION,
    radiusMm: Double = 8.0,
  ): FluidResult<LaplacePressureEval> = evaluateLaplace(liquid, radiusMm, interfaces = 2)

  private fun evaluateLaplace(
    liquid: SurfaceLiquidPreset,
    radiusMm: Double,
    interfaces: Int,
  ): FluidResult<LaplacePressureEval> {
    if (!radiusMm.isFinite() || radiusMm !in 0.05..50.0) return err("radiusMm must be in [0.05, 50] mm")
    val rM = radiusMm / 1_000.0
    val g = liquid.gamma20C
    val dp = 2.0 * interfaces * g / rM
    val other = 2.0 * (if (interfaces == 1) 2 else 1) * g / rM
    val maxR = max(radiusMm * 2.2, 5.0).coerceAtMost(50.0)
    val curve = (1..24).map { i ->
      val rm = max(0.08, maxR * i / 24.0)
      rm to (2.0 * interfaces * g / (rm / 1_000.0))
    }
    return FluidResult.Ok(
      LaplacePressureEval(
        liquid = liquid,
        radiusMm = radiusMm,
        gammaNPerM = g,
        interfaceCount = interfaces,
        excessPressurePa = dp,
        companionPressurePa = other,
        internalGaugePressurePa = dp,
        externalRefPressurePa = FluidConstants.ATM_PA,
        radiusCurveMmToPa = curve,
        scopeNote = if (interfaces == 1) {
          "Young–Laplace spherical liquid drop (SINGLE liquid–air interface): ΔP = 2γ/r. Exactly half the excess pressure of a same-radius soap bubble."
        } else {
          "Young–Laplace thin soap bubble (TWO liquid–air interfaces — inner & outer): ΔP = 4γ/r. Exactly double a same-radius liquid drop."
        },
      ),
    )
  }

  // ---- F58: Soap films ----
  fun evaluateSoapFilm(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.SOAP_SOLUTION,
    widthM: Double = 0.06,
    lengthM: Double = 0.08,
    extensionM: Double = 0.03,
  ): FluidResult<SoapFilmEval> {
    if (!widthM.isFinite() || widthM !in 0.01..0.3) return err("widthM must be in [0.01, 0.3] m")
    if (!lengthM.isFinite() || lengthM !in 0.01..0.3) return err("lengthM must be in [0.01, 0.3] m")
    if (!extensionM.isFinite() || extensionM !in 0.0..0.2) return err("extensionM must be in [0, 0.2] m")
    val g = liquid.gamma20C
    val f = 2.0 * g * widthM
    val w = f * extensionM
    val totalArea = 2.0 * widthM * (lengthM + extensionM)
    val energy = g * totalArea
    return FluidResult.Ok(
      SoapFilmEval(
        liquid = liquid,
        gammaNPerM = g,
        widthM = widthM,
        lengthM = lengthM,
        extensionM = extensionM,
        totalSurfaceAreaM2 = totalArea,
        tensionForceN = f,
        workDoneJ = w,
        totalSurfaceEnergyJ = energy,
        scopeNote = "Rectangular wire-frame soap film has TWO air–liquid surfaces: restoring force F = 2γL, stretching work W = 2γLΔx, total surface energy E = 2γA.",
      ),
    )
  }

  // ---- F59: Capillary action in tubes (comparison of two tube radii) ----
  fun evaluateCapillaryComparison(
    liquid: SurfaceLiquidPreset = SurfaceLiquidPreset.WATER,
    contactAngleDeg: Double = liquid.defaultContactAngleDeg,
    radiusAMm: Double = 0.4,
    radiusBMm: Double = 1.2,
  ): FluidResult<CapillaryComparisonEval> {
    if (!radiusAMm.isFinite() || radiusAMm !in 0.1..15.0) return err("radiusAMm must be in [0.1, 15] mm")
    if (!radiusBMm.isFinite() || radiusBMm !in 0.1..15.0) return err("radiusBMm must be in [0.1, 15] mm")
    if (!contactAngleDeg.isFinite() || contactAngleDeg !in 0.0..180.0) return err("contactAngleDeg must be in [0, 180] deg")
    val a = when (val r = evaluateCapillaryRise(liquid, radiusAMm, contactAngleDeg)) { is FluidResult.Ok -> r.value; is FluidResult.Err -> return r }
    val b = when (val r = evaluateCapillaryRise(liquid, radiusBMm, contactAngleDeg)) { is FluidResult.Ok -> r.value; is FluidResult.Err -> return r }
    val ratio = if (abs(b.capillaryHeightMm) > 1e-6) a.capillaryHeightMm / b.capillaryHeightMm else 0.0
    val warn = if (!a.isEquilibriumValid || !b.isEquilibriumValid) {
      "At least one tube has Bo ≥ 1 — wide-tube height deviates below ideal Jurin prediction."
    } else null
    return FluidResult.Ok(
      CapillaryComparisonEval(
        liquid = liquid,
        contactAngleDeg = contactAngleDeg,
        radiusAMm = radiusAMm,
        radiusBMm = radiusBMm,
        riseAMm = a.capillaryHeightMm,
        riseBMm = b.capillaryHeightMm,
        ratioAOverB = ratio,
        bondA = a.bondNumber,
        bondB = b.bondNumber,
        curvesMmToHeight = a.radiusCurveMmToHeightMm,
        warningNote = warn,
        scopeNote = "Side-by-side Jurin comparison h_A / h_B = r_B / r_A illustrating inverse-radius capillary scaling under identical liquid & contact-angle assumptions.",
      ),
    )
  }
}
