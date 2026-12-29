package com.example.physics.orbits

import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.MathTolerances
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class OrbitalAndCelestialEngineTest {

  private fun <T> requireOk(result: OrbitResult<T>): T = when (result) {
    is OrbitResult.Ok -> result.value
    is OrbitResult.Err -> throw AssertionError("Expected Ok, got Err(${result.failure})")
  }

  private fun assertErr(result: OrbitResult<*>) {
    assertTrue("Expected Err, got $result", result is OrbitResult.Err)
  }

  @Test
  fun orbital_circularEllipticalKeplerLawsAndRegimes() {
    val mu = OrbitalConstants.GM_EARTH
    val rGeo = requireOk(OrbitalMechanicsEngine.geostationaryRadius(mu))
    // GEO radius ≈ 42,164 km
    assertEquals(42_164_140.0, rGeo, 2_000.0)
    val vGeo = requireOk(OrbitalMechanicsEngine.circularOrbitSpeed(rGeo, mu))
    val tGeo = requireOk(OrbitalMechanicsEngine.orbitalPeriod(rGeo, mu))
    assertEquals(OrbitalConstants.SIDEREAL_DAY_S, tGeo, 1.0)
    assertEquals(vGeo, requireOk(OrbitalMechanicsEngine.visVivaSpeed(rGeo, rGeo, mu)), 1e-9)

    // Kepler's third law inverse round-trip
    assertEquals(rGeo, requireOk(OrbitalMechanicsEngine.semiMajorAxisFromPeriod(tGeo, mu)), 1e-6)

    // Escape velocity & energy relation: v_esc = √2 * v_circ, ε_esc = v_esc²/2 = μ/r
    val vEsc = requireOk(OrbitalMechanicsEngine.escapeVelocity(rGeo, mu))
    assertEquals(sqrt(2.0) * vGeo, vEsc, 1e-9)
    val eEsc = requireOk(OrbitalMechanicsEngine.specificEscapeEnergy(rGeo, mu))
    assertEquals(0.5 * vEsc * vEsc, eEsc, 1e-3)

    // Elliptical orbit: perigee 6778 km, apogee 13556 km (e = 1/3)
    val rp = 6_778_000.0
    val ra = 13_556_000.0
    val a = 0.5 * (rp + ra)
    val e = (ra - rp) / (ra + rp)
    val vp = requireOk(OrbitalMechanicsEngine.visVivaSpeed(rp, a, mu))
    val va = requireOk(OrbitalMechanicsEngine.visVivaSpeed(ra, a, mu))
    // Kepler's second law: areal velocity equal at periapsis and apoapsis
    val dAdtP = requireOk(OrbitalMechanicsEngine.arealVelocity(Vec3(rp, 0.0, 0.0), Vec3(0.0, vp, 0.0)))
    val dAdtA = requireOk(OrbitalMechanicsEngine.arealVelocity(Vec3(-ra, 0.0, 0.0), Vec3(0.0, -va, 0.0)))
    assertEquals(dAdtP, dAdtA, 1e-3)
    // Conic equation matches periapsis & apoapsis
    val p = a * (1.0 - e * e)
    assertEquals(rp, requireOk(OrbitalMechanicsEngine.conicRadius(p, e, 0.0)), 1e-6)
    assertEquals(ra, requireOk(OrbitalMechanicsEngine.conicRadius(p, e, PI)), 1e-6)

    // Regime classification
    val rEq = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    assertEquals(
      EarthOrbitRegime.GEO,
      requireOk(OrbitalMechanicsEngine.classifyEarthOrbitRegime(rGeo - rEq, rGeo - rEq, 0.001, 0.01)),
    )
    assertEquals(
      EarthOrbitRegime.POLAR_LEO,
      requireOk(OrbitalMechanicsEngine.classifyEarthOrbitRegime(600_000.0, 620_000.0, 0.001, MathTolerances.degreesToRadians(97.8))),
    )
    assertEquals(
      EarthOrbitRegime.ESCAPE,
      requireOk(OrbitalMechanicsEngine.classifyEarthOrbitRegime(300_000.0, null, 1.1, 0.5)),
    )

    // Shared EF-6A Newton mass-based helpers match μ = G*M
    val earthMass = 5.9722e24
    val vEscMass = requireOk(OrbitalMechanicsEngine.escapeVelocityFromMass(earthMass, rEq))
    val vEscMu = requireOk(OrbitalMechanicsEngine.escapeVelocity(rEq, OrbitalConstants.G * earthMass))
    assertEquals(vEscMu, vEscMass, 1e-9)
  }

  @Test
  fun orbital_keplerSolversAndAnomalyConversions() {
    // Elliptic across low, moderate, and high eccentricity (including e = 0.99)
    val eccs = listOf(0.0, 0.1, 0.5, 0.9, 0.99)
    val meanAnoms = listOf(0.0, 0.05, 0.7, 1.8, PI, 4.2, 6.1)
    for (e in eccs) {
      for (m in meanAnoms) {
        val eSol = requireOk(OrbitalMechanicsEngine.solveEllipticKepler(m, e))
        val mCheck = requireOk(OrbitalMechanicsEngine.meanAnomalyFromEccentric(eSol, e))
        val diff = MathTolerances.normalizeAzimuthRad(mCheck - m)
        assertEquals("Elliptic residual failed for e=$e, M=$m", 0.0, diff, 1e-11)

        val nu = requireOk(OrbitalMechanicsEngine.eccentricToTrueAnomaly(eSol, e))
        val eBack = requireOk(OrbitalMechanicsEngine.trueToEccentricAnomaly(nu, e))
        assertEquals("E->ν->E round-trip failed for e=$e, M=$m", 0.0, MathTolerances.normalizeAzimuthRad(eBack - eSol), 1e-11)
      }
    }

    // Parabolic Barker equation exact round-trip
    for (nu in listOf(-2.5, -1.0, 0.0, 0.8, 2.2)) {
      val mp = requireOk(OrbitalMechanicsEngine.meanAnomalyFromParabolicTrueAnomaly(nu))
      val nuBack = requireOk(OrbitalMechanicsEngine.solveParabolicBarker(mp))
      assertEquals("Barker round-trip failed for ν=$nu", nu, nuBack, 1e-12)
    }

    // Hyperbolic Kepler equation & anomaly conversions
    for (e in listOf(1.05, 1.5, 3.0)) {
      for (h in listOf(-2.5, -0.5, 0.0, 0.4, 2.0, 4.0)) {
        val mh = requireOk(OrbitalMechanicsEngine.meanAnomalyFromHyperbolic(h, e))
        val hBack = requireOk(OrbitalMechanicsEngine.solveHyperbolicKepler(mh, e))
        assertEquals("Hyperbolic residual failed for e=$e, H=$h", h, hBack, 1e-10)

        val nu = requireOk(OrbitalMechanicsEngine.hyperbolicToTrueAnomaly(h, e))
        val hFromNu = requireOk(OrbitalMechanicsEngine.trueToHyperbolicAnomaly(nu, e))
        assertEquals("H->ν->H failed for e=$e, H=$h", h, hFromNu, 1e-10)
      }
    }
  }

  @Test
  fun orbital_stateElementRoundTripsSingularAndNearParabolic() {
    val mu = OrbitalConstants.GM_EARTH

    // 1. General inclined elliptical orbit
    val r1 = Vec3(6_524_834.0, 6_862_875.0, 6_448_296.0)
    val v1 = Vec3(4_901.327, 5_533.756, -1_976.341)
    val s1 = StateVector(r1, v1, epochS = 123.0)
    val el1 = requireOk(OrbitalMechanicsEngine.stateToElements(s1, mu))
    assertEquals(OrbitType.ELLIPTICAL, el1.orbitType)
    assertTrue(el1.singularities.isEmpty())
    val s1Back = requireOk(OrbitalMechanicsEngine.elementsToState(el1, mu))
    assertEquals(0.0, (s1Back.positionM - r1).magnitude(), 1e-5)
    assertEquals(0.0, (s1Back.velocityMPerS - v1).magnitude(), 1e-8)

    // 2. Circular equatorial orbit: Ω, ω, ν MUST be null; trueLongitude populated; round-trip exact
    val rCirc = 7_000_000.0
    val vCirc = requireOk(OrbitalMechanicsEngine.circularOrbitSpeed(rCirc, mu))
    val sCircEq = StateVector(Vec3(0.0, rCirc, 0.0), Vec3(-vCirc, 0.0, 0.0))
    val elCircEq = requireOk(OrbitalMechanicsEngine.stateToElements(sCircEq, mu))
    assertEquals(OrbitType.CIRCULAR, elCircEq.orbitType)
    assertTrue(elCircEq.singularities.contains(OrbitSingularity.CIRCULAR))
    assertTrue(elCircEq.singularities.contains(OrbitSingularity.EQUATORIAL))
    assertNull(elCircEq.raanRad)
    assertNull(elCircEq.argPeriapsisRad)
    assertNull(elCircEq.trueAnomalyRad)
    assertNotNull(elCircEq.trueLongitudeRad)
    val sCircEqBack = requireOk(OrbitalMechanicsEngine.elementsToState(elCircEq, mu))
    assertEquals(0.0, (sCircEqBack.positionM - sCircEq.positionM).magnitude(), 1e-5)
    assertEquals(0.0, (sCircEqBack.velocityMPerS - sCircEq.velocityMPerS).magnitude(), 1e-8)

    // 3. Circular inclined orbit: ω, ν null; argLatitude populated
    val inc = MathTolerances.degreesToRadians(51.6)
    val sCircInc = StateVector(
      Vec3(rCirc, 0.0, 0.0),
      Vec3(0.0, vCirc * cos(inc), vCirc * sin(inc)),
    )
    val elCircInc = requireOk(OrbitalMechanicsEngine.stateToElements(sCircInc, mu))
    assertEquals(OrbitType.CIRCULAR, elCircInc.orbitType)
    assertNull(elCircInc.argPeriapsisRad)
    assertNull(elCircInc.trueAnomalyRad)
    assertNotNull(elCircInc.argLatitudeRad)
    val sCircIncBack = requireOk(OrbitalMechanicsEngine.elementsToState(elCircInc, mu))
    assertEquals(0.0, (sCircIncBack.positionM - sCircInc.positionM).magnitude(), 1e-5)
    assertEquals(0.0, (sCircIncBack.velocityMPerS - sCircInc.velocityMPerS).magnitude(), 1e-8)

    // 4. Equatorial elliptical: Ω, ω null; longitudePeriapsis populated
    val rp = 7_000_000.0
    val vp = requireOk(OrbitalMechanicsEngine.visVivaSpeed(rp, 10_000_000.0, mu))
    val sEqEll = StateVector(Vec3(0.0, rp, 0.0), Vec3(-vp, 0.0, 0.0))
    val elEqEll = requireOk(OrbitalMechanicsEngine.stateToElements(sEqEll, mu))
    assertEquals(OrbitType.ELLIPTICAL, elEqEll.orbitType)
    assertNull(elEqEll.raanRad)
    assertNull(elEqEll.argPeriapsisRad)
    assertNotNull(elEqEll.longitudePeriapsisRad)
    val sEqEllBack = requireOk(OrbitalMechanicsEngine.elementsToState(elEqEll, mu))
    assertEquals(0.0, (sEqEllBack.positionM - sEqEll.positionM).magnitude(), 1e-5)

    // 5. Exact parabolic escape trajectory (flagged NEAR_PARABOLIC, a = +∞, apoapsis = null, period = null)
    val vEsc = requireOk(OrbitalMechanicsEngine.escapeVelocity(rp, mu))
    val sPara = StateVector(Vec3(rp, 0.0, 0.0), Vec3(0.0, vEsc, 0.0))
    val elPara = requireOk(OrbitalMechanicsEngine.stateToElements(sPara, mu))
    assertEquals(OrbitType.PARABOLIC, elPara.orbitType)
    assertTrue(elPara.singularities.contains(OrbitSingularity.NEAR_PARABOLIC))
    assertTrue(elPara.semiMajorAxisM.isInfinite())
    assertNull(elPara.apoapsisM)
    assertNull(elPara.periodS)
    // Analytical parabolic propagation forward and backward recovers initial state
    val sParaFwd = requireOk(OrbitalMechanicsEngine.propagateKeplerian(elPara, 1_200.0, mu))
    val elParaFwd = requireOk(OrbitalMechanicsEngine.stateToElements(sParaFwd, mu))
    val sParaRet = requireOk(OrbitalMechanicsEngine.propagateKeplerian(elParaFwd, -1_200.0, mu))
    assertEquals(0.0, (sParaRet.positionM - sPara.positionM).magnitude(), 1.0)

    // 6. Hyperbolic trajectory round-trip & propagation
    val sHyp = StateVector(Vec3(rp, 0.0, 0.0), Vec3(0.0, 1.3 * vEsc, 0.0))
    val elHyp = requireOk(OrbitalMechanicsEngine.stateToElements(sHyp, mu))
    assertEquals(OrbitType.HYPERBOLIC, elHyp.orbitType)
    assertTrue(elHyp.semiMajorAxisM < 0.0)
    assertNull(elHyp.apoapsisM)
    val sHypFwd = requireOk(OrbitalMechanicsEngine.propagateKeplerian(elHyp, 600.0, mu))
    val elHypFwd = requireOk(OrbitalMechanicsEngine.stateToElements(sHypFwd, mu))
    assertEquals(elHyp.specificEnergyJPerKg, elHypFwd.specificEnergyJPerKg, 1e-3)
    assertEquals(elHyp.eccentricity, elHypFwd.eccentricity, 1e-10)

    // 7. Full-period elliptic propagation returns to initial state
    val sPeriod = requireOk(OrbitalMechanicsEngine.propagateKeplerian(el1, el1.periodS!!, mu))
    assertEquals(0.0, (sPeriod.positionM - s1.positionM).magnitude(), 1e-3)
    assertEquals(0.0, (sPeriod.velocityMPerS - s1.velocityMPerS).magnitude(), 1e-6)

    // 8. Rectilinear radial state rejected explicitly
    assertErr(OrbitalMechanicsEngine.stateToElements(StateVector(Vec3(rp, 0.0, 0.0), Vec3(1000.0, 0.0, 0.0)), mu))
  }

  @Test
  fun orbital_transfersPlaneChangesFlybyAndRelativeGeometry() {
    val mu = OrbitalConstants.GM_EARTH
    val rLeo = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M + 200_000.0
    val rGeo = requireOk(OrbitalMechanicsEngine.geostationaryRadius(mu))

    // Classic LEO -> GEO Hohmann transfer: Δv_total ≈ 3.93 km/s, TOF ≈ 5.26 h
    val hohmann = requireOk(OrbitalMechanicsEngine.hohmannTransfer(rLeo, rGeo, mu))
    assertEquals(3935.0, hohmann.totalDeltaVMPerS, 15.0)
    assertEquals(18_950.0, hohmann.transferTimeS, 100.0)

    // Bi-elliptic transfer beats Hohmann for r2/r1 > 15.58 with large intermediate radius
    val rBig = 20.0 * rLeo
    val biEll = requireOk(OrbitalMechanicsEngine.biEllipticTransfer(rLeo, rBig, 60.0 * rLeo, mu))
    assertTrue("Expected bi-elliptic to save Δv for r2/r1=20", biEll.isLowerDeltaVThanHohmann)

    // Plane change at constant speed: 60° plane change requires Δv == v
    val pc60 = requireOk(OrbitalMechanicsEngine.planeChangeDeltaV(7_500.0, PI / 3.0))
    assertEquals(7_500.0, pc60.deltaVMPerS, 1e-9)

    // Combined LEO->GEO + 28.5° inclination change at apoapsis saves Δv over separate burn
    val di = MathTolerances.degreesToRadians(28.5)
    val comb = requireOk(OrbitalMechanicsEngine.combinedHohmannPlaneChange(rLeo, rGeo, di, mu, firstBurnFraction = 0.0))
    val separate = hohmann.totalDeltaVMPerS + requireOk(OrbitalMechanicsEngine.planeChangeDeltaV(hohmann.v2CircularMPerS, di)).deltaVMPerS
    assertTrue(comb.totalDeltaVMPerS < separate)

    // Hyperbolic excess & C3
    val rp = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M + 300_000.0
    val hyp = requireOk(OrbitalMechanicsEngine.hyperbolicExcessAndC3(rp, 12_000.0, mu))
    assertEquals(hyp.vInfinityMPerS * hyp.vInfinityMPerS, hyp.characteristicEnergyC3M2PerS2, 1e-3)
    assertTrue(hyp.eccentricity > 1.0 && hyp.turningAngleRad > 0.0)

    // Gravity assist flyby conserves |v_∞| in planet frame while changing heliocentric speed
    val flyby = requireOk(
      OrbitalMechanicsEngine.gravityAssistFlyby(
        vSpacecraftInHelioMPerS = Vec3(10_000.0, 20_000.0, 0.0),
        vPlanetHelioMPerS = Vec3(0.0, 13_000.0, 0.0),
        periapsisM = 1.5e8,
        planetMu = OrbitalConstants.GM_JUPITER,
      ),
    )
    assertEquals(flyby.vInfInHelioMPerS.magnitude(), flyby.vInfOutHelioMPerS.magnitude(), 1e-6)
    assertTrue(flyby.heliocentricDeltaVMPerS > 0.0)

    // Relative geometry in RSW frame
    val target = StateVector(Vec3(7_000_000.0, 0.0, 0.0), Vec3(0.0, 7_500.0, 0.0))
    val chaser = StateVector(Vec3(7_000_100.0, 200.0, -50.0), Vec3(1.0, 7_502.0, 0.5))
    val rel = requireOk(OrbitalMechanicsEngine.relativeOrbitGeometry(target, chaser))
    assertEquals(100.0, rel.relativePositionRswM.x, 1e-9)
    assertEquals(200.0, rel.relativePositionRswM.y, 1e-9)
    assertEquals(-50.0, rel.relativePositionRswM.z, 1e-9)

    // Synodic period (Earth-Mars ≈ 779.9 days)
    val tSyn = requireOk(OrbitalMechanicsEngine.synodicPeriod(365.256 * OrbitalConstants.DAY_S, 686.98 * OrbitalConstants.DAY_S))
    assertEquals(779.9 * OrbitalConstants.DAY_S, tSyn, 1.5 * OrbitalConstants.DAY_S)
    assertErr(OrbitalMechanicsEngine.synodicPeriod(1000.0, 1000.0))
  }

  @Test
  fun celestial_twoBodyPropagationConservationSymplecticVsAdaptiveAndBarycenter() {
    val m1 = 2.0e30
    val m2 = 1.0e30
    val aRel = 1.5e11
    val muTot = OrbitalConstants.G * (m1 + m2)
    val vRel = sqrt(muTot / aRel)
    val (b1, b2) = requireOk(
      CelestialMechanicsEngine.binaryStarBarycentricBodies(
        m1, m2, StateVector(Vec3(aRel, 0.0, 0.0), Vec3(0.0, vRel, 0.0)),
      ),
    )
    val bary = requireOk(CelestialMechanicsEngine.computeBarycenter(listOf(b1, b2)))
    assertEquals(0.0, bary.positionM.magnitude(), 1e-3)
    assertEquals(0.0, bary.velocityMPerS.magnitude(), 1e-10)

    val period = requireOk(OrbitalMechanicsEngine.orbitalPeriod(aRel, muTot))
    val sym = requireOk(
      CelestialMechanicsEngine.propagateNBody(
        initialBodies = listOf(b1, b2),
        tStartS = 0.0,
        tEndS = period,
        method = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
        symplecticSteps = 400,
      ),
    )
    assertTrue(sym.isSymplectic)
    assertTrue(sym.conservation.isPotentialExact)
    assertTrue(sym.conservation.maxRelEnergyError!! < 1e-8)
    assertTrue(sym.conservation.maxLinearMomentumErrorKgMPerS < 1e-6 * (m1 * vRel))
    assertTrue(sym.conservation.maxAngularMomentumErrorKgM2PerS < 1e-9 * sym.conservation.initialAngularMomentum.magnitude())
    // Returns to initial separation after 1 exact orbital period
    val endRelPos = sym.snapshots.last().bodies[1].positionM - sym.snapshots.last().bodies[0].positionM
    assertEquals(0.0, (endRelPos - Vec3(aRel, 0.0, 0.0)).magnitude() / aRel, 1e-6)

    // Adaptive DOPRI5 explicitly reports isSymplectic == false
    val adapt = requireOk(
      CelestialMechanicsEngine.propagateNBody(
        initialBodies = listOf(b1, b2),
        tStartS = 0.0,
        tEndS = period,
        method = NBodyPropagationMethod.ADAPTIVE_DOPRI5,
        adaptiveConfig = AdaptiveOdeConfig(absTol = 1e-3, relTol = 1e-10, recordTrajectory = true),
      ),
    )
    assertFalse(adapt.isSymplectic)
    assertTrue(adapt.conservation.maxRelEnergyError!! < 1e-7)
  }

  @Test
  fun celestial_j2ThirdBodyCr3bpLagrangeAndLimits() {
    // 1. J2 oblateness perturbation: conserves total energy, linear momentum, and L_z when back-reaction is enabled
    val mEarth = OrbitalConstants.GM_EARTH / OrbitalConstants.G
    val earth = CelestialBody(
      id = "Earth",
      massKg = mEarth,
      positionM = Vec3.ZERO,
      velocityMPerS = Vec3.ZERO,
      radiusM = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M,
      j2 = OrbitalConstants.EARTH_J2,
      equatorialRadiusM = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M,
    )
    val rSat = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M + 500_000.0
    val vSat = requireOk(OrbitalMechanicsEngine.circularOrbitSpeed(rSat, OrbitalConstants.GM_EARTH))
    val inc = MathTolerances.degreesToRadians(51.6)
    val sat = CelestialBody(
      id = "Sat",
      massKg = 1_000.0,
      positionM = Vec3(rSat, 0.0, 0.0),
      velocityMPerS = Vec3(0.0, vSat * cos(inc), vSat * sin(inc)),
    )
    val model = CompositeForceModel(listOf(NewtonianNBodyForceModel, J2OblatenessForceModel(centralBodyIndex = 0)))
    val j2Sim = requireOk(
      CelestialMechanicsEngine.propagateNBody(
        initialBodies = listOf(earth, sat),
        tStartS = 0.0,
        tEndS = 6_000.0,
        method = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
        forceModel = model,
        symplecticSteps = 300,
      ),
    )
    assertTrue(j2Sim.conservation.maxRelEnergyError!! < 1e-8)
    val lz0 = j2Sim.conservation.initialAngularMomentum.z
    val lzEnd = j2Sim.conservation.finalAngularMomentum.z
    assertEquals(lz0, lzEnd, abs(lz0) * 1e-9)

    // J2 secular rates: sun-synchronous inclination (~97.8°) yields positive nodal drift (~0.9856°/day),
    // critical inclination (cos²i = 1/5) yields zero apsidal drift
    val ssoRates = requireOk(
      CelestialMechanicsEngine.j2SecularRates(
        semiMajorAxisM = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M + 600_000.0,
        eccentricity = 0.001,
        inclinationRad = MathTolerances.degreesToRadians(97.8),
      ),
    )
    assertTrue("SSO nodal drift must be positive (eastward)", ssoRates.raanDotRadPerS > 0.0)
    val degPerDay = MathTolerances.radiansToDegrees(ssoRates.raanDotRadPerS) * OrbitalConstants.DAY_S
    assertEquals(0.9856, degPerDay, 0.05)
    val critRates = requireOk(
      CelestialMechanicsEngine.j2SecularRates(
        semiMajorAxisM = 26_560_000.0,
        eccentricity = 0.74,
        inclinationRad = kotlin.math.acos(sqrt(0.2)),
      ),
    )
    assertEquals(0.0, critRates.argPeriapsisDotRadPerS, 1e-18)

    // 2. Third-body perturbation model reports non-conservative & non-zero tidal acceleration
    val third = ThirdBodyPerturbationModel(
      centralBodyIndex = 0,
      perturberMassKg = OrbitalConstants.GM_MOON / OrbitalConstants.G,
      perturberPositionAt = { Vec3(3.844e8, 0.0, 0.0) },
    )
    assertFalse(third.isConservative)
    val a3 = requireOk(third.accelerationOn(1, 0.0, listOf(earth, sat), GravityConfig()))
    assertTrue(a3.x > 0.0) // Satellite on near side pulled harder toward Moon than Earth center

    // 3. CR3BP Lagrange points & Jacobi constant conservation
    val muEm = 0.0121505856 // Earth-Moon mass ratio
    val lps = requireOk(CelestialMechanicsEngine.computeLagrangePoints(muEm))
    assertTrue(lps.l1.x > -muEm && lps.l1.x < 1.0 - muEm)
    assertTrue(lps.l2.x > 1.0 - muEm)
    assertTrue(lps.l3.x < -muEm)
    assertEquals(0.5 - muEm, lps.l4.x, 1e-12)
    assertEquals(0.5 * sqrt(3.0), lps.l4.y, 1e-12)
    // Equilibrium check: acceleration at L1 and L4 is ~0
    assertEquals(0.0, requireOk(CelestialMechanicsEngine.cr3bpAcceleration(lps.l1, Vec3.ZERO, muEm)).magnitude(), 1e-10)
    assertEquals(0.0, requireOk(CelestialMechanicsEngine.cr3bpAcceleration(lps.l4, Vec3.ZERO, muEm)).magnitude(), 1e-12)

    val cr3bpTraj = requireOk(
      CelestialMechanicsEngine.propagateCr3bp(
        pos0Dim = Vec3(0.8, 0.1, 0.0),
        vel0Dim = Vec3(0.0, 0.2, 0.0),
        muStar = muEm,
        tEndDim = 2.0,
      ),
    )
    assertTrue("Jacobi constant drift too large: ${cr3bpTraj.maxAbsJacobiError}", cr3bpTraj.maxAbsJacobiError < 1e-8)

    // 4. Roche limit, Hill sphere & tidal acceleration sanity checks
    val rHillEarth = requireOk(
      CelestialMechanicsEngine.hillSphereRadius(
        OrbitalConstants.AU_M, 0.0167, OrbitalConstants.GM_SUN / OrbitalConstants.G, mEarth,
      ),
    )
    assertEquals(1.47e9, rHillEarth, 5e7) // Earth Hill sphere ≈ 1.47 million km
    val rocheRigid = requireOk(CelestialMechanicsEngine.rocheLimitRigid(OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M, 5514.0, 3344.0))
    val rocheFluid = requireOk(CelestialMechanicsEngine.rocheLimitFluid(OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M, 5514.0, 3344.0))
    assertTrue(rocheFluid > rocheRigid)
    assertTrue(requireOk(CelestialMechanicsEngine.tidalAccelerationGradient(mEarth, 3.844e8, 1_737_400.0)) > 0.0)
  }

  @Test
  fun engines_invalidInputsCloseEncountersAndDivergence() {
    val mu = OrbitalConstants.GM_EARTH
    // Invalid inputs
    assertErr(OrbitalMechanicsEngine.orbitalPeriod(-100.0, mu))
    assertErr(OrbitalMechanicsEngine.visVivaSpeed(7_000_000.0, 1_000_000.0, mu))
    assertErr(OrbitalMechanicsEngine.solveEllipticKepler(1.0, 1.2))
    assertErr(OrbitalMechanicsEngine.solveHyperbolicKepler(1.0, 0.8))
    assertErr(OrbitalMechanicsEngine.hyperbolicExcessAndC3(7_000_000.0, 5_000.0, mu))
    assertErr(OrbitalMechanicsEngine.hohmannTransfer(Double.NaN, 7_000_000.0, mu))
    assertErr(CelestialMechanicsEngine.computeLagrangePoints(0.8))
    assertErr(CelestialMechanicsEngine.computeBarycenter(emptyList()))

    // Close-encounter abort returns typed OrbitFailure.CloseEncounter
    val bA = CelestialBody("A", 1e24, Vec3(-5e5, 0.0, 0.0), Vec3(500.0, 0.0, 0.0), radiusM = 1e5)
    val bB = CelestialBody("B", 1e24, Vec3(5e5, 0.0, 0.0), Vec3(-500.0, 0.0, 0.0), radiusM = 1e5)
    val encRes = CelestialMechanicsEngine.propagateNBody(
      initialBodies = listOf(bA, bB),
      tStartS = 0.0,
      tEndS = 2_000.0,
      method = NBodyPropagationMethod.SYMPLECTIC_VELOCITY_VERLET,
      gravityConfig = GravityConfig(closeEncounterMinRadiusFactor = 1.5, abortOnCloseEncounter = true),
      symplecticSteps = 200,
    )
    assertTrue(encRes is OrbitResult.Err && encRes.failure is OrbitFailure.CloseEncounter)

    // Finite-time divergence rate executes cleanly on slightly perturbed initial conditions
    val bB2 = bB.copy(positionM = bB.positionM + Vec3(0.0, 1.0, 0.0), velocityMPerS = Vec3(0.0, 5_000.0, 0.0))
    val bB1 = bB.copy(positionM = Vec3(5e7, 0.0, 0.0), velocityMPerS = Vec3(0.0, 5_000.0, 0.0))
    val bA1 = bA.copy(positionM = Vec3(-5e7, 0.0, 0.0), velocityMPerS = Vec3(0.0, -5_000.0, 0.0))
    val divRate = requireOk(
      CelestialMechanicsEngine.estimateFiniteTimeDivergenceRate(
        listOf(bA1, bB1),
        listOf(bA1, bB1.copy(positionM = bB1.positionM + Vec3(0.0, 1.0, 0.0))),
        tEndS = 100.0,
        symplecticSteps = 50,
      ),
    )
    assertTrue(divRate.isFinite())
    // Unused helper check to avoid dead variable
    assertTrue(bB2.massKg > 0.0)
  }
}
