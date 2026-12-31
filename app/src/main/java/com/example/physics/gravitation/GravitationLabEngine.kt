package com.example.physics.gravitation

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.NewtonianGravitation
import com.example.physics.mechanics.SolutionOrigin
import kotlin.math.PI
import kotlin.math.sqrt

// ---- Result DTOs for G1–G3 ----

data class UniversalGravitationEval(
  val gConstant: Double,
  val m1Kg: Double,
  val m2Kg: Double,
  val distanceM: Double,
  val forceMagN: Double,
  val doubledDistanceForceN: Double,
  val inverseSquareRatio: Double,
  val curvePoints: List<Pair<Double, Double>>, // (rM, forceN)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class TwoBodyGravityEval(
  val m1Kg: Double,
  val m2Kg: Double,
  val pos1M: Vec3,
  val pos2M: Vec3,
  val separationM: Double,
  val forceOnBody2N: Vec3,
  val forceOnBody1N: Vec3,
  val forceMagnitudeN: Double,
  val thirdLawResidualN: Double,
  val potentialEnergyJ: Double,
  val circularOrbitSpeedMPerS: Double,
  val circularOrbitPeriodS: Double,
  val escapeSpeedMPerS: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class GravityFieldSample(
  val xM: Double,
  val yM: Double,
  val gx: Double,
  val gy: Double,
  val magnitude: Double,
)

data class GravitationalFieldEval(
  val source1MassKg: Double,
  val source1PosM: Vec3,
  val source2MassKg: Double?,
  val source2PosM: Vec3?,
  val probePosM: Vec3,
  val fieldAtProbe: Vec3,
  val fieldMagnitudeMPerS2: Double,
  val potentialAtProbeJPerKg: Double,
  val samples: List<GravityFieldSample>,
  val radialCurve: List<Pair<Double, Double>>, // (rM, |g(r)|)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

/**
 * Thin, stateless integration facade for Gravitation **`G1–G3`** (`GROUP G-A: Fundamentals of gravitation`).
 * Strictly reuses accepted [NewtonianGravitation] and [PhysicalConstants.GRAVITATIONAL_CONSTANT_G].
 */
object GravitationLabEngine {

  const val G: Double = PhysicalConstants.GRAVITATIONAL_CONSTANT_G

  // ---- G1: Newton's law of universal gravitation ----
  fun evaluateUniversalGravitation(
    m1Kg: Double,
    m2Kg: Double,
    distanceM: Double,
  ): MechanicsResult<UniversalGravitationEval> {
    if (!distanceM.isFinite() || distanceM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("Separation distance r must be finite and > 0 m"))
    }
    val fVec = when (
      val r = NewtonianGravitation.forceOnBody2(m1Kg, Vec3.ZERO, m2Kg, Vec3(distanceM, 0.0, 0.0))
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val f2Vec = when (
      val r = NewtonianGravitation.forceOnBody2(m1Kg, Vec3.ZERO, m2Kg, Vec3(2.0 * distanceM, 0.0, 0.0))
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fMag = fVec.magnitude()
    val f2Mag = f2Vec.magnitude()
    val curve = (0..32).map { i ->
      val r = distanceM * (0.4 + 3.0 * i / 32.0)
      val f = (NewtonianGravitation.forceOnBody2(m1Kg, Vec3.ZERO, m2Kg, Vec3(r, 0.0, 0.0)) as MechanicsResult.Ok).value.magnitude()
      r to f
    }
    return MechanicsResult.Ok(
      UniversalGravitationEval(
        gConstant = G,
        m1Kg = m1Kg,
        m2Kg = m2Kg,
        distanceM = distanceM,
        forceMagN = fMag,
        doubledDistanceForceN = f2Mag,
        inverseSquareRatio = if (f2Mag > 0.0) fMag / f2Mag else Double.NaN,
        curvePoints = curve,
        scopeNote = "Classical inverse-square point-mass (or spherically symmetric exterior) law using CODATA G = ${String.format("%.5e", G)} N·m²/kg². Relativistic GR corrections excluded.",
      ),
    )
  }

  // ---- G2: Gravitational force between two bodies ----
  fun evaluateTwoBodyForce(
    m1Kg: Double,
    pos1M: Vec3,
    m2Kg: Double,
    pos2M: Vec3,
  ): MechanicsResult<TwoBodyGravityEval> {
    val f12 = when (val r = NewtonianGravitation.forceOnBody2(m1Kg, pos1M, m2Kg, pos2M)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val f21 = when (val r = NewtonianGravitation.forceOnBody2(m2Kg, pos2M, m1Kg, pos1M)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val dist = (pos2M - pos1M).magnitude()
    val u = when (val r = NewtonianGravitation.potentialEnergy(m1Kg, m2Kg, dist)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val orbit = when (val r = NewtonianGravitation.circularOrbit(m1Kg, dist)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val esc = when (val r = NewtonianGravitation.escapeSpeed(m1Kg, dist)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      TwoBodyGravityEval(
        m1Kg = m1Kg,
        m2Kg = m2Kg,
        pos1M = pos1M,
        pos2M = pos2M,
        separationM = dist,
        forceOnBody2N = f12,
        forceOnBody1N = f21,
        forceMagnitudeN = f12.magnitude(),
        thirdLawResidualN = (f12 + f21).magnitude(),
        potentialEnergyJ = u,
        circularOrbitSpeedMPerS = orbit.first,
        circularOrbitPeriodS = orbit.second,
        escapeSpeedMPerS = esc,
        scopeNote = "Attractive pair obeys Newton's 3rd law F₁→₂ = −F₂→₁ with U = −Gm₁m₂/r. Orbit/escape references treat m₁ as fixed central source.",
      ),
    )
  }

  // ---- G3: Gravitational field ----
  fun evaluateGravitationalField(
    source1MassKg: Double,
    source1PosM: Vec3,
    probePosM: Vec3,
    source2MassKg: Double? = null,
    source2PosM: Vec3? = null,
    gridExtentM: Double = 10.0,
    gridCount: Int = 7,
  ): MechanicsResult<GravitationalFieldEval> {
    if (!gridExtentM.isFinite() || gridExtentM <= 0.0 || gridCount < 3) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("gridExtentM must be > 0 and gridCount >= 3"))
    }
    val g1 = when (val r = NewtonianGravitation.fieldAt(source1MassKg, source1PosM, probePosM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val g2 = if (source2MassKg != null && source2PosM != null) {
      when (val r = NewtonianGravitation.fieldAt(source2MassKg, source2PosM, probePosM)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    } else Vec3.ZERO
    val gNet = g1 + g2

    val d1 = (probePosM - source1PosM).magnitude()
    val phi1 = when (val r = NewtonianGravitation.potential(source1MassKg, d1)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val phi2 = if (source2MassKg != null && source2PosM != null) {
      val d2 = (probePosM - source2PosM).magnitude()
      when (val r = NewtonianGravitation.potential(source2MassKg, d2)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    } else 0.0

    val softening = gridExtentM * 0.14
    val samples = ArrayList<GravityFieldSample>(gridCount * gridCount)
    for (iy in 0 until gridCount) {
      val y = -gridExtentM + 2.0 * gridExtentM * iy / (gridCount - 1)
      for (ix in 0 until gridCount) {
        val x = -gridExtentM + 2.0 * gridExtentM * ix / (gridCount - 1)
        val pt = Vec3(x, y, 0.0)
        val gv1 = (NewtonianGravitation.fieldAt(source1MassKg, source1PosM, pt, softening) as? MechanicsResult.Ok)?.value ?: Vec3.ZERO
        val gv2 = if (source2MassKg != null && source2PosM != null) {
          (NewtonianGravitation.fieldAt(source2MassKg, source2PosM, pt, softening) as? MechanicsResult.Ok)?.value ?: Vec3.ZERO
        } else Vec3.ZERO
        val gSum = gv1 + gv2
        samples.add(GravityFieldSample(x, y, gSum.x, gSum.y, gSum.magnitude()))
      }
    }
    val rRef = maxOf(1.0, d1)
    val radial = (0..28).map { i ->
      val r = rRef * (0.35 + 2.65 * i / 28.0)
      val gm = (NewtonianGravitation.fieldAt(source1MassKg, Vec3.ZERO, Vec3(r, 0.0, 0.0)) as MechanicsResult.Ok).value.magnitude()
      r to gm
    }
    return MechanicsResult.Ok(
      GravitationalFieldEval(
        source1MassKg = source1MassKg,
        source1PosM = source1PosM,
        source2MassKg = source2MassKg,
        source2PosM = source2PosM,
        probePosM = probePosM,
        fieldAtProbe = gNet,
        fieldMagnitudeMPerS2 = gNet.magnitude(),
        potentialAtProbeJPerKg = phi1 + phi2,
        samples = samples,
        radialCurve = radial,
        scopeNote = "Gravitational field g(r) = F/m₀ = −GM r̂/r² (m/s² or N/kg). Field exists independent of test mass; arrows use small visual softening only to avoid r=0 overflow.",
      ),
    )
  }

  // ---- G4–G15 delegations (GravitationFieldFacade) ----
  fun evaluateFieldStrength(sourceMassKg: Double, distanceM: Double) =
    GravitationFieldFacade.evaluateFieldStrength(sourceMassKg, distanceM)

  fun evaluatePotential(source1MassKg: Double, distance1M: Double, source2MassKg: Double? = null, distance2M: Double? = null) =
    GravitationFieldFacade.evaluatePotential(source1MassKg, distance1M, source2MassKg, distance2M)

  fun evaluatePotentialEnergy(m1Kg: Double, m2Kg: Double, r1M: Double, r2M: Double) =
    GravitationFieldFacade.evaluatePotentialEnergy(m1Kg, m2Kg, r1M, r2M)

  fun evaluateFieldLines(source1MassKg: Double, source1PosM: Vec3, source2MassKg: Double? = null, source2PosM: Vec3? = null, extentM: Double = 8.0, seedCountPerSource: Int = 12) =
    GravitationFieldFacade.evaluateFieldLines(source1MassKg, source1PosM, source2MassKg, source2PosM, extentM, seedCountPerSource)

  fun evaluateFieldSuperposition(sourcesInput: List<Triple<String, Double, Vec3>>, probePosM: Vec3) =
    GravitationFieldFacade.evaluateFieldSuperposition(sourcesInput, probePosM)

  fun evaluateGravitationalAcceleration(body: GravityBodyPreset, testMassKg: Double, fallDurationS: Double) =
    GravitationFieldFacade.evaluateGravitationalAcceleration(body, testMassKg, fallDurationS)

  fun evaluateAltitudeGravity(body: GravityBodyPreset, altitudeKm: Double) =
    GravitationFieldFacade.evaluateAltitudeGravity(body, altitudeKm)

  fun evaluateDepthGravity(depthKm: Double, coreDensityRatio: Double = 2.4) =
    GravitationFieldFacade.evaluateDepthGravity(depthKm, coreDensityRatio)

  fun evaluateLatitudeGravity(latitudeDeg: Double, rotationScale: Double = 1.0) =
    GravitationFieldFacade.evaluateLatitudeGravity(latitudeDeg, rotationScale)

  fun evaluateShieldingMisconception(sourceMassKg: Double, barrierEnabled: Boolean, barrierMassKg: Double, probeXM: Double) =
    GravitationFieldFacade.evaluateShieldingMisconception(sourceMassKg, barrierEnabled, barrierMassKg, probeXM)

  fun evaluateSphericalPotential(massKg: Double, radiusM: Double, queryRatioR: Double) =
    GravitationFieldFacade.evaluateSphericalPotential(massKg, radiusM, queryRatioR)

  fun evaluateUniformSphereField(massKg: Double, radiusM: Double, queryRatioR: Double) =
    GravitationFieldFacade.evaluateUniformSphereField(massKg, radiusM, queryRatioR)

  // ---- G16–G23 delegations (GravitationOrbitalFacade -> EF-7 OrbitalMechanicsEngine) ----
  fun evaluateKeplerFirst(semiMajorAxisAu: Double, eccentricity: Double, probeTrueAnomalyDeg: Double) =
    GravitationOrbitalFacade.evaluateKeplerFirst(semiMajorAxisAu, eccentricity, probeTrueAnomalyDeg)

  fun evaluateKeplerSecond(semiMajorAxisAu: Double, eccentricity: Double, sweepFractionOfPeriod: Double = 0.08, phaseOffsetFraction: Double = 0.0) =
    GravitationOrbitalFacade.evaluateKeplerSecond(semiMajorAxisAu, eccentricity, sweepFractionOfPeriod, phaseOffsetFraction)

  fun evaluateKeplerThird(centralMassSolar: Double, customSemiMajorAxisAu: Double) =
    GravitationOrbitalFacade.evaluateKeplerThird(centralMassSolar, customSemiMajorAxisAu)

  fun evaluateCircularOrbit(body: GravityBodyPreset, altitudeKm: Double, probePhaseDeg: Double) =
    GravitationOrbitalFacade.evaluateCircularOrbit(body, altitudeKm, probePhaseDeg)

  fun evaluateEllipticalOrbit(body: GravityBodyPreset, periapsisAltitudeKm: Double, eccentricity: Double, meanAnomalyDeg: Double) =
    GravitationOrbitalFacade.evaluateEllipticalOrbit(body, periapsisAltitudeKm, eccentricity, meanAnomalyDeg)

  fun evaluateOrbitalVelocity(body: GravityBodyPreset, altitudeKm: Double, launchSpeedRatioToCircular: Double) =
    GravitationOrbitalFacade.evaluateOrbitalVelocity(body, altitudeKm, launchSpeedRatioToCircular)

  fun evaluateOrbitalPeriod(body: GravityBodyPreset, altitudeKm: Double) =
    GravitationOrbitalFacade.evaluateOrbitalPeriod(body, altitudeKm)

  fun evaluateGeostationary(inclinationDeg: Double, eccentricity: Double, periodRatioToSidereal: Double, prograde: Boolean) =
    GravitationOrbitalFacade.evaluateGeostationary(inclinationDeg, eccentricity, periodRatioToSidereal, prograde)

  // ---- G24–G35 delegations (GravitationCelestialFacade -> EF-7) ----
  fun evaluatePolarSatellite(altitudeKm: Double = 700.0, inclinationDeg: Double = 98.2, orbitCount: Int = 3) =
    GravitationCelestialFacade.evaluatePolarSatellite(altitudeKm, inclinationDeg, orbitCount)

  fun evaluateLeoOrbit(body: GravityBodyPreset = GravityBodyPreset.EARTH, altitudeKm: Double = 400.0, inclinationDeg: Double = 51.6) =
    GravitationCelestialFacade.evaluateLeoOrbit(body, altitudeKm, inclinationDeg)

  fun evaluateMeoOrbit(body: GravityBodyPreset = GravityBodyPreset.EARTH, altitudeKm: Double = 20_200.0, inclinationDeg: Double = 55.0) =
    GravitationCelestialFacade.evaluateMeoOrbit(body, altitudeKm, inclinationDeg)

  fun evaluateGeosynchronous(inclinationDeg: Double = 35.0, eccentricity: Double = 0.12, argPeriapsisDeg: Double = 270.0, periodRatioToSidereal: Double = 1.0, prograde: Boolean = true) =
    GravitationCelestialFacade.evaluateGeosynchronous(inclinationDeg, eccentricity, argPeriapsisDeg, periodRatioToSidereal, prograde)

  fun evaluateEscapeVelocity(body: GravityBodyPreset = GravityBodyPreset.EARTH, altitudeKm: Double = 0.0, launchSpeedRatioToEscape: Double = 1.0) =
    GravitationCelestialFacade.evaluateEscapeVelocity(body, altitudeKm, launchSpeedRatioToEscape)

  fun evaluateEscapeEnergy(body: GravityBodyPreset = GravityBodyPreset.EARTH, altitudeKm: Double = 400.0, spacecraftMassKg: Double = 1000.0, speedRatioToEscape: Double = 1.0) =
    GravitationCelestialFacade.evaluateEscapeEnergy(body, altitudeKm, spacecraftMassKg, speedRatioToEscape)

  fun evaluateOrbitalEnergy(body: GravityBodyPreset = GravityBodyPreset.EARTH, periapsisAltitudeKm: Double = 500.0, eccentricity: Double = 0.45) =
    GravitationCelestialFacade.evaluateOrbitalEnergy(body, periapsisAltitudeKm, eccentricity)

  fun evaluateTransferOrbit(body: GravityBodyPreset = GravityBodyPreset.EARTH, r1AltKm: Double = 400.0, r2AltKm: Double = 35_786.0, biEllipticRatio: Double = 1.8) =
    GravitationCelestialFacade.evaluateTransferOrbit(body, r1AltKm, r2AltKm, biEllipticRatio)

  fun evaluateHohmannTransfer(body: GravityBodyPreset = GravityBodyPreset.EARTH, r1AltKm: Double = 400.0, r2AltKm: Double = 35_786.0, ispS: Double = 320.0) =
    GravitationCelestialFacade.evaluateHohmannTransfer(body, r1AltKm, r2AltKm, ispS)

  fun evaluateOrbitalInclination(body: GravityBodyPreset = GravityBodyPreset.EARTH, altitudeKm: Double = 400.0, inclinationDeg: Double = 28.5, deltaInclinationDeg: Double = 15.0) =
    GravitationCelestialFacade.evaluateOrbitalInclination(body, altitudeKm, inclinationDeg, deltaInclinationDeg)

  fun evaluateEccentricity(periapsisAltKm: Double = 600.0, eccentricity: Double = 0.55) =
    GravitationCelestialFacade.evaluateEccentricity(periapsisAltKm, eccentricity)

  fun evaluatePerturbation(model: PerturbationModelKind = PerturbationModelKind.J2_OBLATENESS, altitudeKm: Double = 600.0, inclinationDeg: Double = 55.0, eccentricity: Double = 0.25, durationOrbits: Double = 3.0) =
    GravitationCelestialFacade.evaluatePerturbation(model, altitudeKm, inclinationDeg, eccentricity, durationOrbits)

  // ---- G36–G43 delegations (GravitationMultiBodyFacade -> EF-7 / EF-6A) ----
  fun evaluateTidalForces(pair: TidalPairPreset = TidalPairPreset.MOON_ON_EARTH, distanceScale: Double = 1.0) =
    GravitationMultiBodyFacade.evaluateTidalForces(pair, distanceScale)

  fun evaluateRocheLimit(preset: RochePreset = RochePreset.EARTH_MOON, primaryDensityKgM3: Double = preset.primaryDensity, satelliteDensityKgM3: Double = preset.satelliteDensity, queryDistanceInRadii: Double = 2.6) =
    GravitationMultiBodyFacade.evaluateRocheLimit(preset, primaryDensityKgM3, satelliteDensityKgM3, queryDistanceInRadii)

  fun evaluateHillSphere(preset: HillPreset = HillPreset.SUN_EARTH, eccentricity: Double = preset.defaultEcc, massRatioScale: Double = 1.0) =
    GravitationMultiBodyFacade.evaluateHillSphere(preset, eccentricity, massRatioScale)

  fun evaluateLagrangePoints(log10MuStar: Double = -1.915) =
    GravitationMultiBodyFacade.evaluateLagrangePoints(log10MuStar)

  fun evaluateSlingshot(preset: FlybyPreset = FlybyPreset.JUPITER_VOYAGER, vInfSpeedKmPerS: Double = preset.defaultVInfKmS, incomingAngleDeg: Double = preset.defaultInAngleDeg, periapsisRadii: Double = 2.0, passBehind: Boolean = true) =
    GravitationMultiBodyFacade.evaluateSlingshot(preset, vInfSpeedKmPerS, incomingAngleDeg, periapsisRadii, passBehind)

  fun evaluateTwoBodyProblem(massRatioM2OverM1: Double = 0.4, eccentricity: Double = 0.45, separationAu: Double = 1.0, phaseFraction: Double = 0.0) =
    GravitationMultiBodyFacade.evaluateTwoBodyProblem(massRatioM2OverM1, eccentricity, separationAu, phaseFraction)

  fun evaluateThreeBodyProblem(preset: ThreeBodyPreset = ThreeBodyPreset.FIGURE_EIGHT, durationScale: Double = 1.0, useSymplectic: Boolean = true, phaseFraction: Double = 1.0) =
    GravitationMultiBodyFacade.evaluateThreeBodyProblem(preset, durationScale, useSymplectic, phaseFraction)

  fun evaluateRestrictedThreeBody(preset: Cr3bpPreset = Cr3bpPreset.EARTH_MOON_LYAP, perturbationOffset: Double = 0.015, durationDim: Double = 8.0, phaseFraction: Double = 1.0) =
    GravitationMultiBodyFacade.evaluateRestrictedThreeBody(preset, perturbationOffset, durationDim, phaseFraction)

  // ---- G44–G50 & G63 delegations (GravitationNBodyGalaxyFacade -> EF-7/EF-19/EF-20) ----
  fun evaluateChaoticOrbits(preset: ChaosSystemPreset = ChaosSystemPreset.PYTHAGOREAN, log10Perturbation: Double = -4.0, steps: Int = 500, durationScale: Double = 1.0, includeLorenzRef: Boolean = true) =
    GravitationNBodyGalaxyFacade.evaluateChaoticOrbits(preset, log10Perturbation, steps, durationScale, includeLorenzRef)

  fun evaluateOrbitPrecession(preset: PrecessionPreset = PrecessionPreset.MERCURY, eccentricityOverride: Double = preset.eccentricity, inclinationDeg: Double = 28.5, orbitsToShow: Int = 8) =
    GravitationNBodyGalaxyFacade.evaluateOrbitPrecession(preset, eccentricityOverride, inclinationDeg, orbitsToShow)

  fun evaluateNBodySim(preset: NBodyPreset = NBodyPreset.RING_FIVE, integrator: NBodyIntegratorChoice = NBodyIntegratorChoice.YOSHIDA_4, softening: Double = 0.08, durationScale: Double = 1.0, phaseFraction: Double = 1.0) =
    GravitationNBodyGalaxyFacade.evaluateNBodySim(preset, integrator, softening, durationScale, phaseFraction)

  fun evaluateBarycenter(preset: BarycenterPreset = BarycenterPreset.EARTH_MOON, massRatioScale: Double = 1.0) =
    GravitationNBodyGalaxyFacade.evaluateBarycenter(preset, massRatioScale)

  fun evaluateBinaryStar(m1Solar: Double = 1.4, m2Solar: Double = 0.7, semiMajorAu: Double = 1.8, eccentricity: Double = 0.4, phaseFraction: Double = 0.2) =
    GravitationNBodyGalaxyFacade.evaluateBinaryStar(m1Solar, m2Solar, semiMajorAu, eccentricity, phaseFraction)

  fun evaluateStarCluster(starCount: Int = 14, virialScale: Double = 0.85, softening: Double = 0.22, phaseFraction: Double = 1.0, seed: Long = 42L) =
    GravitationNBodyGalaxyFacade.evaluateStarCluster(starCount, virialScale, softening, phaseFraction, seed)

  fun evaluateGalacticRotation(haloKind: HaloProfileKind = HaloProfileKind.NFW, baryonicMass10e10Solar: Double = 6.0, diskScaleKpc: Double = 3.2, haloScaleKpc: Double = 14.0, vInfKmS: Double = 210.0, queryRadiusKpc: Double = 12.0) =
    GravitationNBodyGalaxyFacade.evaluateGalacticRotation(haloKind, baryonicMass10e10Solar, diskScaleKpc, haloScaleKpc, vInfKmS, queryRadiusKpc)

  fun evaluateSolarSystem(preset: SolarSystemPreset = SolarSystemPreset.INNER_SYSTEM, integrator: NBodyIntegratorChoice = NBodyIntegratorChoice.YOSHIDA_4, durationScale: Double = 1.0, phaseFraction: Double = 1.0) =
    GravitationNBodyGalaxyFacade.evaluateSolarSystem(preset, integrator, durationScale, phaseFraction)

  // ---- G51–G60 & G62 delegations (GravitationRelativityCosmosFacade -> EF-13/EF-20) ----
  fun evaluateGrFundamentals(massSolar: Double = 1.0, radiusInRs: Double = 6.0) =
    GravitationRelativityCosmosFacade.evaluateGrFundamentals(massSolar, radiusInRs)

  fun evaluateCurvedSpacetime(massSolar: Double = 10.0, queryRadiusInRs: Double = 3.0, angularMomentumDim: Double = 2.0) =
    GravitationRelativityCosmosFacade.evaluateCurvedSpacetime(massSolar, queryRadiusInRs, angularMomentumDim)

  fun evaluateGravitationalTimeDilation(preset: CompactBodyPreset = CompactBodyPreset.EARTH, emitterAltScale: Double = 1.0, orbitSpeedKmS: Double = 3.874) =
    GravitationRelativityCosmosFacade.evaluateGravitationalTimeDilation(preset, emitterAltScale, orbitSpeedKmS)

  fun evaluateGravitationalLensing(lensMassSolar: Double = 1.0e11, impactParamInRs: Double = 1.0e5, sourceOffsetBetaNorm: Double = 0.45) =
    GravitationRelativityCosmosFacade.evaluateGravitationalLensing(lensMassSolar, impactParamInRs, sourceOffsetBetaNorm)

  fun evaluateSchwarzschildRadius(preset: CompactBodyPreset = CompactBodyPreset.SUN, log10MassSolar: Double = kotlin.math.log10(preset.massKg / com.example.physics.astrophysics.AstroConstants.SOLAR_MASS_KG)) =
    GravitationRelativityCosmosFacade.evaluateSchwarzschildRadius(preset, log10MassSolar)

  fun evaluateBlackHole(log10MassSolar: Double = 1.0, probeRadiusInRs: Double = 4.0) =
    GravitationRelativityCosmosFacade.evaluateBlackHole(log10MassSolar, probeRadiusInRs)

  fun evaluateEventHorizon(massSolar: Double = 10.0, probeRadiusInRs: Double = 2.2) =
    GravitationRelativityCosmosFacade.evaluateEventHorizon(massSolar, probeRadiusInRs)

  fun evaluateNeutronStar(massSolar: Double = 1.4, radiusKm: Double = 12.0) =
    GravitationRelativityCosmosFacade.evaluateNeutronStar(massSolar, radiusKm)

  fun evaluateGravitationalWaves(polarization: GwPolarization = GwPolarization.PLUS, amplitude1e21: Double = 1.2, frequencyHz: Double = 2.0, chirpMassSolar: Double = 28.0, phaseFraction: Double = 0.25) =
    GravitationRelativityCosmosFacade.evaluateGravitationalWaves(polarization, amplitude1e21, frequencyHz, chirpMassSolar, phaseFraction)

  fun evaluateCosmologicalExpansion(preset: CosmologyModelPreset = CosmologyModelPreset.PLANCK_LCDM, redshiftZ: Double = 1.5) =
    GravitationRelativityCosmosFacade.evaluateCosmologicalExpansion(preset, redshiftZ)

  fun evaluateDarkEnergyCompare(omegaLambda: Double = 0.685) =
    GravitationRelativityCosmosFacade.evaluateDarkEnergyCompare(omegaLambda)

  // ---- G64–G75 delegations (GravitationSpaceFlightFacade -> EF-7/EF-2) ----
  fun evaluatePlanetaryMotion(preset: PlanetPreset = PlanetPreset.MARS, semiMajorAu: Double = preset.semiMajorAu, eccentricity: Double = preset.eccentricity, includeJupiterPerturb: Boolean = true, phaseFraction: Double = 0.25) =
    GravitationSpaceFlightFacade.evaluatePlanetaryMotion(preset, semiMajorAu, eccentricity, includeJupiterPerturb, phaseFraction)

  fun evaluateMoonMotion(preset: MoonSystemPreset = MoonSystemPreset.EARTH_MOON, eccentricity: Double = preset.eccentricity, inclinationDeg: Double = preset.inclinationDeg, phaseFraction: Double = 0.25) =
    GravitationSpaceFlightFacade.evaluateMoonMotion(preset, eccentricity, inclinationDeg, phaseFraction)

  fun evaluateEclipse(phaseAngleDeg: Double = 0.0, nodalInclinationDeg: Double = 0.0, earthMoonDistanceScale: Double = 1.0) =
    GravitationSpaceFlightFacade.evaluateEclipse(phaseAngleDeg, nodalInclinationDeg, earthMoonDistanceScale)

  fun evaluateTidalLocking(preset: MoonSystemPreset = MoonSystemPreset.EARTH_MOON, spinPeriodHours: Double = 24.0, bulgeLagDeg: Double = 2.9) =
    GravitationSpaceFlightFacade.evaluateTidalLocking(preset, spinPeriodHours, bulgeLagDeg)

  fun evaluateSmallBody(preset: SmallBodyPreset = SmallBodyPreset.HALLEY, semiMajorAu: Double = preset.semiMajorAu, eccentricity: Double = preset.eccentricity, inclinationDeg: Double = preset.inclinationDeg, phaseFraction: Double = 0.08) =
    GravitationSpaceFlightFacade.evaluateSmallBody(preset, semiMajorAu, eccentricity, inclinationDeg, phaseFraction)

  fun evaluateMeteorTrajectory(entrySpeedKmS: Double = 18.0, entryAngleDeg: Double = 28.0, initialMassKg: Double = 10.0) =
    GravitationSpaceFlightFacade.evaluateMeteorTrajectory(entrySpeedKmS, entryAngleDeg, initialMassKg)

  fun evaluateSpacecraftTrajectory(perturbChoice: SpacecraftPerturbChoice = SpacecraftPerturbChoice.J2_OBLATENESS, altitudeKm: Double = 450.0, eccentricity: Double = 0.08, inclinationDeg: Double = 51.6, phaseFraction: Double = 0.25) =
    GravitationSpaceFlightFacade.evaluateSpacecraftTrajectory(perturbChoice, altitudeKm, eccentricity, inclinationDeg, phaseFraction)

  fun evaluateRocketPropulsion(dryMassKg: Double = 2_000.0, propellantMassKg: Double = 8_000.0, ispS: Double = 320.0, massFlowKgS: Double = 80.0, pressureThrustTermN: Double = 0.0) =
    GravitationSpaceFlightFacade.evaluateRocketPropulsion(dryMassKg, propellantMassKg, ispS, massFlowKgS, pressureThrustTermN)

  fun evaluateMultiStageRocket(payloadMassKg: Double = 1_000.0, stage1DryKg: Double = 6_000.0, stage1PropKg: Double = 54_000.0, stage1IspS: Double = 285.0, stage2DryKg: Double = 2_000.0, stage2PropKg: Double = 16_000.0, stage2IspS: Double = 340.0, stageCount: Int = 2, stage3DryKg: Double = 800.0, stage3PropKg: Double = 4_200.0, stage3IspS: Double = 450.0) =
    GravitationSpaceFlightFacade.evaluateMultiStageRocket(payloadMassKg, stage1DryKg, stage1PropKg, stage1IspS, stage2DryKg, stage2PropKg, stage2IspS, stageCount, stage3DryKg, stage3PropKg, stage3IspS)

  fun evaluateInterplanetary(preset: InterplanetaryMissionPreset = InterplanetaryMissionPreset.EARTH_MARS, phaseFraction: Double = 0.5) =
    GravitationSpaceFlightFacade.evaluateInterplanetary(preset, phaseFraction)

  fun evaluateReentry(preset: ReentryPreset = ReentryPreset.LEO_CAPSULE, flightPathAngleDeg: Double = preset.flightPathAngleDeg, ballisticCoeffKgM2: Double = preset.ballisticCoeffKgM2, entrySpeedKmS: Double = preset.entrySpeedKmS) =
    GravitationSpaceFlightFacade.evaluateReentry(preset, flightPathAngleDeg, ballisticCoeffKgM2, entrySpeedKmS)

  fun evaluateSpaceDebris(targetAltKm: Double = 550.0, debrisAltOffsetKm: Double = 1.2, relInclinationDeg: Double = 18.0, positionSigmaM: Double = 800.0, phaseFraction: Double = 0.5) =
    GravitationSpaceFlightFacade.evaluateSpaceDebris(targetAltKm, debrisAltOffsetKm, relInclinationDeg, positionSigmaM, phaseFraction)
}



