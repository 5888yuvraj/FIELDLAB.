package com.example.physics

import com.example.physics.gravitation.GravitationLabEngine
import com.example.physics.gravitation.GravityBodyPreset
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.orbits.OrbitalConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class GravitationExtendedEngineTest {

  @Test
  fun g4_to_g6_fieldStrengthPotentialAndPotentialEnergy_matchAnalyticalReferences() {
    val mEarth = OrbitalConstants.GM_EARTH / OrbitalConstants.G
    val rEarth = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M

    // G4: Surface gravity and 1/r^2 scaling
    val g4 = (GravitationLabEngine.evaluateFieldStrength(mEarth, rEarth) as MechanicsResult.Ok).value
    assertEquals(9.798, g4.magnitudeMPerS2, 0.01)
    assertEquals(4.0, g4.magnitudeMPerS2 / g4.doubledDistanceMagMPerS2, 1e-9)
    assertTrue(g4.fieldVector.x < 0.0)
    assertTrue(GravitationLabEngine.evaluateFieldStrength(mEarth, 0.0) is MechanicsResult.Err)

    // G5: Signed potential and -dΦ/dr = g_r check
    val g5 = (GravitationLabEngine.evaluatePotential(mEarth, rEarth) as MechanicsResult.Ok).value
    assertTrue(g5.potentialJPerKg < 0.0)
    assertTrue(g5.gradientCheckError < 1e-5)
    assertEquals(sqrt(-2.0 * g5.potentialJPerKg), g5.escapeSpeedMPerS, 1e-6)
    assertTrue(GravitationLabEngine.evaluatePotential(-1.0, rEarth) is MechanicsResult.Err)

    // G6: Potential energy deltaU vs near-surface mgh
    val g6 = (GravitationLabEngine.evaluatePotentialEnergy(mEarth, 1000.0, rEarth, rEarth + 100.0) as MechanicsResult.Ok).value
    assertTrue(g6.u1J < 0.0 && g6.deltaUJ > 0.0)
    val relDiff = abs(g6.deltaUJ - g6.nearSurfaceApproxDeltaUJ) / g6.deltaUJ
    assertTrue("Expected mgh to match exact ΔU closely at 100 m, got $relDiff", relDiff < 1e-4)
  }

  @Test
  fun g7_to_g9_fieldLinesSuperpositionAndAcceleration() {
    // G7: RK2 streamlines generated for binary sources + saddle point
    val g7 = (GravitationLabEngine.evaluateFieldLines(1e11, Vec3(-3.0, 0.0, 0.0), 1e11, Vec3(3.0, 0.0, 0.0)) as MechanicsResult.Ok).value
    assertTrue(g7.streamlines.size >= 16)
    assertEquals(0.0, g7.saddlePointM!!.first, 1e-9)
    assertTrue(GravitationLabEngine.evaluateFieldLines(0.0, Vec3.ZERO) is MechanicsResult.Err)

    // G8: Equal opposing sources cancel to zero at midpoint
    val g8 = (
      GravitationLabEngine.evaluateFieldSuperposition(
        listOf(
          Triple("M1", 1e11, Vec3(-2.0, 0.0, 0.0)),
          Triple("M2", 1e11, Vec3(2.0, 0.0, 0.0)),
        ),
        Vec3.ZERO,
      ) as MechanicsResult.Ok
    ).value
    assertEquals(0.0, g8.netMagnitudeMPerS2, 1e-12)
    assertTrue(g8.scalarMagnitudeSumMPerS2 > 0.0)
    assertTrue(g8.potentialNetJPerKg < 0.0)

    // G9: Equivalence principle (acceleration independent of test mass)
    val a1 = (GravitationLabEngine.evaluateGravitationalAcceleration(GravityBodyPreset.EARTH, 1.0, 4.0) as MechanicsResult.Ok).value
    val a2 = (GravitationLabEngine.evaluateGravitationalAcceleration(GravityBodyPreset.EARTH, 50.0, 4.0) as MechanicsResult.Ok).value
    assertEquals(a1.accelerationMPerS2, a2.accelerationMPerS2, 1e-12)
    assertEquals(50.0, a2.forceOnTestMassN / a1.forceOnTestMassN, 1e-9)
  }

  @Test
  fun g10_to_g12_altitudeDepthAndLatitudeModels() {
    // G10: Altitude exact vs linear
    val altLow = (GravitationLabEngine.evaluateAltitudeGravity(GravityBodyPreset.EARTH, 10.0) as MechanicsResult.Ok).value
    val altIss = (GravitationLabEngine.evaluateAltitudeGravity(GravityBodyPreset.EARTH, 400.0) as MechanicsResult.Ok).value
    assertTrue(altLow.approxRelativeError < 1e-5)
    assertTrue(altIss.fractionalGravity in 0.85..0.91)
    assertTrue(GravitationLabEngine.evaluateAltitudeGravity(GravityBodyPreset.EARTH, -5.0) is MechanicsResult.Err)

    // G11: Depth center limit g = 0 and surface continuity
    val dSurf = (GravitationLabEngine.evaluateDepthGravity(0.0) as MechanicsResult.Ok).value
    val dCent = (GravitationLabEngine.evaluateDepthGravity(OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M / 1000.0) as MechanicsResult.Ok).value
    assertEquals(dSurf.surfaceGMPerS2, dSurf.uniformSphereGMPerS2, 1e-9)
    assertEquals(0.0, dCent.uniformSphereGMPerS2, 1e-9)
    assertEquals(0.0, dCent.twoLayerGMPerS2, 1e-9)

    // G12: Pole > Equator due to centrifugal + oblateness
    val eq = (GravitationLabEngine.evaluateLatitudeGravity(0.0, 1.0) as MechanicsResult.Ok).value
    val pole = (GravitationLabEngine.evaluateLatitudeGravity(90.0, 1.0) as MechanicsResult.Ok).value
    assertTrue(pole.sphericalRotatingGMPerS2 > eq.sphericalRotatingGMPerS2)
    assertTrue(pole.ellipsoidReferenceGMPerS2 > eq.ellipsoidReferenceGMPerS2)
    assertTrue(eq.centrifugalReductionMPerS2 > 0.03)
    assertEquals(0.0, pole.centrifugalReductionMPerS2, 1e-12)
  }

  @Test
  fun g13_to_g15_noShieldingAndSphericalContinuityAndLimits() {
    // G13: Passive barrier always increases attractive magnitude (never shields)
    val s = (GravitationLabEngine.evaluateShieldingMisconception(1e12, true, 1e11, 3.0) as MechanicsResult.Ok).value
    assertTrue(s.deltaMagnitudeMPerS2 > 0.0)
    assertTrue(s.gWithBarrier.magnitude() > s.gWithoutBarrier.magnitude())
    assertEquals(0.0, s.shellInternalSelfFieldMPerS2, 1e-12)
    assertEquals(s.gWithoutBarrier.magnitude(), s.externalFieldInsideShellMPerS2, 1e-12)

    val mEarth = OrbitalConstants.GM_EARTH / OrbitalConstants.G
    val rEarth = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M

    // G14: Solid sphere Φ(0) = 1.5 Φ(R), hollow shell Φ(0) = Φ(R), continuity at r = R
    val p0 = (GravitationLabEngine.evaluateSphericalPotential(mEarth, rEarth, 0.0) as MechanicsResult.Ok).value
    assertEquals(1.5 * p0.surfacePotentialJPerKg, p0.solidPotentialJPerKg, 1e-4)
    assertEquals(p0.surfacePotentialJPerKg, p0.shellPotentialJPerKg, 1e-4)
    assertTrue(p0.boundaryContinuityError / abs(p0.surfacePotentialJPerKg) < 1e-8)

    // G15: Solid sphere linear interior, zero at center, hollow shell zero inside, continuity at R
    val f0 = (GravitationLabEngine.evaluateUniformSphereField(mEarth, rEarth, 0.0) as MechanicsResult.Ok).value
    val fHalf = (GravitationLabEngine.evaluateUniformSphereField(mEarth, rEarth, 0.5) as MechanicsResult.Ok).value
    assertEquals(0.0, f0.solidFieldMPerS2, 1e-12)
    assertEquals(0.5 * fHalf.surfaceFieldMPerS2, fHalf.solidFieldMPerS2, 1e-9)
    assertEquals(0.0, fHalf.shellFieldMPerS2, 1e-12)
    assertTrue(fHalf.continuityErrorAtSurface < 1e-6)
  }

  @Test
  fun g16_to_g18_keplersLaws_matchEf7AnalyticalRelations() {
    // G16: Focus sum r1 + r2 = 2a and rejects unbound e >= 1
    val k1 = (GravitationLabEngine.evaluateKeplerFirst(1.5, 0.6, 120.0) as MechanicsResult.Ok).value
    assertTrue(k1.focusDistanceSumResidualM / k1.semiMajorAxisM < 1e-12)
    assertTrue(GravitationLabEngine.evaluateKeplerFirst(1.0, 1.0, 30.0) is MechanicsResult.Err)
    assertTrue(GravitationLabEngine.evaluateKeplerFirst(1.0, 1.2, 30.0) is MechanicsResult.Err)

    // G17: Equal time wedges sweep equal areas at periapsis and apoapsis
    val k2 = (GravitationLabEngine.evaluateKeplerSecond(1.0, 0.55, 0.06) as MechanicsResult.Ok).value
    assertTrue("Expected equal areas within 1%, got ${k2.areaDifferenceRel}", k2.areaDifferenceRel < 0.01)
    assertTrue(k2.periapsisWedge.meanSpeedMPerS > k2.apoapsisWedge.meanSpeedMPerS)

    // G18: Solar System T^2 / a^3 ≈ 1.000 yr^2/AU^3
    val k3 = (GravitationLabEngine.evaluateKeplerThird(1.0, 2.5) as MechanicsResult.Ok).value
    assertEquals(1.0, k3.customT2OverA3Solar, 1e-3)
    k3.planets.forEach { p ->
      assertEquals("Planet ${p.name} T^2/a^3", 1.0, p.t2OverA3, 1e-2)
    }
  }

  @Test
  fun g19_to_g23_orbitsVelocityPeriodAndGeostationary() {
    // G19: Circular virial ratio K/|U| = 0.5 and v_esc / v_c = sqrt(2)
    val c = (GravitationLabEngine.evaluateCircularOrbit(GravityBodyPreset.EARTH, 400.0, 30.0) as MechanicsResult.Ok).value
    assertEquals(sqrt(2.0), c.speedRatioToEscape, 1e-9)
    assertEquals(0.5, c.specificKineticJPerKg / abs(c.specificPotentialJPerKg), 1e-9)

    // G20: Elliptical rejects e == 0 and e >= 1 (never silently turns into circular)
    assertTrue(GravitationLabEngine.evaluateEllipticalOrbit(GravityBodyPreset.EARTH, 500.0, 0.0, 0.0) is MechanicsResult.Err)
    assertTrue(GravitationLabEngine.evaluateEllipticalOrbit(GravityBodyPreset.EARTH, 500.0, 1.05, 0.0) is MechanicsResult.Err)
    val el = (GravitationLabEngine.evaluateEllipticalOrbit(GravityBodyPreset.EARTH, 500.0, 0.5, 90.0) as MechanicsResult.Ok).value
    assertTrue(el.periapsisSpeedMPerS > el.apoapsisSpeedMPerS)
    assertEquals(el.elements.specificEnergyJPerKg, el.specificTotalEnergyJPerKg, 1e2)

    // G21: Orbital velocity regimes
    val vPar = (GravitationLabEngine.evaluateOrbitalVelocity(GravityBodyPreset.EARTH, 400.0, sqrt(2.0)) as MechanicsResult.Ok).value
    assertTrue(vPar.launchRegime.startsWith("PARABOLIC"))
    assertEquals(0.0, vPar.specificEnergyJPerKg, 1.0)

    // G22: Orbital period scales monotonically with altitude
    val tLeo = (GravitationLabEngine.evaluateOrbitalPeriod(GravityBodyPreset.EARTH, 400.0) as MechanicsResult.Ok).value
    val tGeo = (GravitationLabEngine.evaluateOrbitalPeriod(GravityBodyPreset.EARTH, 35_786.0) as MechanicsResult.Ok).value
    assertTrue(tGeo.periodS > tLeo.periodS)
    assertEquals(OrbitalConstants.SIDEREAL_DAY_S, tGeo.periodS, 60.0)

    // G23: True GEO vs inclined GSO vs retrograde
    val geo = (GravitationLabEngine.evaluateGeostationary(0.0, 0.0, 1.0, true) as MechanicsResult.Ok).value
    assertTrue(geo.isTrueGeostationary)
    assertEquals(35_786.0, geo.geoAltitudeM / 1000.0, 5.0)
    assertEquals(3_075.0, geo.geoSpeedMPerS, 5.0)

    val gsoIncl = (GravitationLabEngine.evaluateGeostationary(25.0, 0.0, 1.0, true) as MechanicsResult.Ok).value
    assertFalse(gsoIncl.isTrueGeostationary)
    assertTrue(gsoIncl.classification.contains("GEOSYNCHRONOUS"))

    val retro = (GravitationLabEngine.evaluateGeostationary(0.0, 0.0, 1.0, false) as MechanicsResult.Ok).value
    assertFalse(retro.isTrueGeostationary)
    assertTrue(retro.classification.contains("RETROGRADE"))
  }
}
