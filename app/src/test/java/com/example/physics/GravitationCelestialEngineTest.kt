package com.example.physics

import com.example.physics.gravitation.Cr3bpPreset
import com.example.physics.gravitation.FlybyPreset
import com.example.physics.gravitation.GravitationCelestialFacade
import com.example.physics.gravitation.GravitationMultiBodyFacade
import com.example.physics.gravitation.GravityBodyPreset
import com.example.physics.gravitation.HillPreset
import com.example.physics.gravitation.PerturbationModelKind
import com.example.physics.gravitation.RochePreset
import com.example.physics.gravitation.ThreeBodyPreset
import com.example.physics.gravitation.TidalPairPreset
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.orbits.CelestialMechanicsEngine
import com.example.physics.orbits.OrbitResult
import com.example.physics.orbits.OrbitType
import com.example.physics.orbits.OrbitalConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class GravitationCelestialEngineTest {

  private fun <T> requireOk(res: MechanicsResult<T>, label: String): T {
    assertTrue("Expected Ok for $label but got $res", res is MechanicsResult.Ok)
    return (res as MechanicsResult.Ok).value
  }

  private fun requireErr(res: MechanicsResult<*>, label: String) {
    assertTrue("Expected Err for $label but got $res", res is MechanicsResult.Err)
  }

  @Test
  fun g24_polarSunSyncPrecessionAndInvalidBounds() {
    val sso = requireOk(GravitationCelestialFacade.evaluatePolarSatellite(altitudeKm = 700.0, inclinationDeg = 98.2, orbitCount = 3), "G24 SSO")
    assertTrue("Expected SSO nodal rate near +0.986 deg/day, got ${sso.nodalPrecessionDegPerDay}", abs(sso.nodalPrecessionDegPerDay - 0.9856) < 0.1)
    assertTrue(sso.isNearSunSync)
    assertEquals(81.8, sso.maxLatitudeDeg, 1e-6)
    assertTrue(sso.groundTrackDeg.isNotEmpty())

    requireErr(GravitationCelestialFacade.evaluatePolarSatellite(altitudeKm = 50.0), "G24 low alt")
    requireErr(GravitationCelestialFacade.evaluatePolarSatellite(inclinationDeg = 20.0), "G24 non-polar inc")
  }

  @Test
  fun g25_g26_leoVsMeoPeriodAndSpeedOrdering() {
    val leo = requireOk(GravitationCelestialFacade.evaluateLeoOrbit(altitudeKm = 400.0), "G25 LEO")
    val meo = requireOk(GravitationCelestialFacade.evaluateMeoOrbit(altitudeKm = 20_200.0), "G26 MEO")
    assertTrue("LEO speed > MEO speed", leo.speedMPerS > meo.speedMPerS)
    assertTrue("LEO period < MEO period", leo.periodS < meo.periodS)
    assertTrue("LEO period ~92.5 min", abs(leo.periodS / 60.0 - 92.5) < 1.5)
    assertTrue("MEO GPS period ~11.97 h", abs(meo.periodS / 3600.0 - 11.97) < 0.15)
    assertNotNull(leo.atmDensityKgM3)
    assertNull(meo.atmDensityKgM3)

    requireErr(GravitationCelestialFacade.evaluateLeoOrbit(altitudeKm = 50.0), "G25 low alt")
    requireErr(GravitationCelestialFacade.evaluateMeoOrbit(altitudeKm = 500.0), "G26 low alt")
  }

  @Test
  fun g27_geosynchronousStrictlyDistinguishesGeoVsGso() {
    val geo = requireOk(
      GravitationCelestialFacade.evaluateGeosynchronous(
        inclinationDeg = 0.0,
        eccentricity = 0.0,
        periodRatioToSidereal = 1.0,
        prograde = true,
      ),
      "G27 GEO",
    )
    assertTrue(geo.isGeosynchronous)
    assertTrue(geo.isTrueGeostationary)
    assertTrue(geo.classification.contains("GEOSTATIONARY"))

    val gsoInclined = requireOk(
      GravitationCelestialFacade.evaluateGeosynchronous(
        inclinationDeg = 35.0,
        eccentricity = 0.0,
        periodRatioToSidereal = 1.0,
        prograde = true,
      ),
      "G27 inclined GSO",
    )
    assertTrue(gsoInclined.isGeosynchronous)
    assertFalse(gsoInclined.isTrueGeostationary)
    assertEquals(35.0, gsoInclined.maxLatitudeDeg, 1.0)

    val gsoEcc = requireOk(
      GravitationCelestialFacade.evaluateGeosynchronous(
        inclinationDeg = 0.0,
        eccentricity = 0.15,
        periodRatioToSidereal = 1.0,
        prograde = true,
      ),
      "G27 eccentric GSO",
    )
    assertTrue(gsoEcc.isGeosynchronous)
    assertFalse(gsoEcc.isTrueGeostationary)

    val retro = requireOk(
      GravitationCelestialFacade.evaluateGeosynchronous(
        inclinationDeg = 0.0,
        eccentricity = 0.0,
        periodRatioToSidereal = 1.0,
        prograde = false,
      ),
      "G27 retrograde",
    )
    assertFalse(retro.isGeosynchronous)
    assertFalse(retro.isTrueGeostationary)
  }

  @Test
  fun g28_g29_g30_escapeVelocityEnergyAndConicClassification() {
    val esc = requireOk(GravitationCelestialFacade.evaluateEscapeVelocity(GravityBodyPreset.EARTH, altitudeKm = 0.0, launchSpeedRatioToEscape = 1.0), "G28")
    assertEquals(sqrt(2.0) * esc.circularSpeedMPerS, esc.escapeSpeedMPerS, 1e-3)
    assertTrue(abs(esc.specificEnergyJPerKg) < 1.0)

    val escE1 = requireOk(GravitationCelestialFacade.evaluateEscapeEnergy(spacecraftMassKg = 1000.0, speedRatioToEscape = 1.0), "G29 m1")
    val escE2 = requireOk(GravitationCelestialFacade.evaluateEscapeEnergy(spacecraftMassKg = 2500.0, speedRatioToEscape = 0.8), "G29 m2")
    assertTrue(escE1.isParabolicLimit)
    assertEquals(escE2.spacecraftMassKg * escE2.specificTotalEnergyJPerKg, escE2.totalMechanicalEnergyJ, 1e-3)
    assertTrue(escE2.totalMechanicalEnergyJ < 0.0)

    val circ = requireOk(GravitationCelestialFacade.evaluateOrbitalEnergy(eccentricity = 0.0), "G30 circ")
    val ell = requireOk(GravitationCelestialFacade.evaluateOrbitalEnergy(eccentricity = 0.5), "G30 ell")
    val para = requireOk(GravitationCelestialFacade.evaluateOrbitalEnergy(eccentricity = 1.0), "G30 para")
    val hyp = requireOk(GravitationCelestialFacade.evaluateOrbitalEnergy(eccentricity = 1.5), "G30 hyp")

    assertEquals(OrbitType.CIRCULAR, circ.orbitType)
    assertTrue(circ.specificEnergyJPerKg < 0.0)
    assertEquals(OrbitType.ELLIPTICAL, ell.orbitType)
    assertNotNull(ell.periodS)
    assertEquals(OrbitType.PARABOLIC, para.orbitType)
    assertTrue(para.semiMajorAxisM.isInfinite() && para.semiMajorAxisM > 0.0)
    assertEquals(0.0, para.specificEnergyJPerKg, 1e-9)
    assertNull(para.periodS)
    assertEquals(OrbitType.HYPERBOLIC, hyp.orbitType)
    assertTrue(hyp.semiMajorAxisM < 0.0)
    assertTrue(hyp.specificEnergyJPerKg > 0.0)
  }

  @Test
  fun g31_g32_hohmannSymmetryAndBiEllipticCrossover() {
    val raise = requireOk(GravitationCelestialFacade.evaluateHohmannTransfer(GravityBodyPreset.EARTH, r1AltKm = 400.0, r2AltKm = 35_786.0), "G32 raise")
    val lower = requireOk(GravitationCelestialFacade.evaluateHohmannTransfer(GravityBodyPreset.EARTH, r1AltKm = 35_786.0, r2AltKm = 400.0), "G32 lower")
    assertTrue(raise.isRaising)
    assertFalse(lower.isRaising)
    assertEquals(raise.totalDeltaVMPerS, lower.totalDeltaVMPerS, 1e-4)
    assertEquals(raise.transferTimeS, lower.transferTimeS, 1e-4)
    assertTrue(raise.idealPropellantFraction in 0.0..1.0)

    val same = requireOk(GravitationCelestialFacade.evaluateHohmannTransfer(GravityBodyPreset.EARTH, r1AltKm = 500.0, r2AltKm = 500.0), "G32 same")
    assertTrue(same.isSameOrbit)
    assertEquals(0.0, same.totalDeltaVMPerS, 1e-6)

    val biHigh = requireOk(
      GravitationCelestialFacade.evaluateTransferOrbit(
        GravityBodyPreset.EARTH,
        r1AltKm = 200.0,
        r2AltKm = 120_000.0, // r2/r1 ~ 19 > 11.94
        biEllipticRatio = 3.0,
      ),
      "G31 bi-elliptic",
    )
    assertTrue("Expected bi-elliptic cheaper than Hohmann for r2/r1 >> 11.94", biHigh.isBiEllipticCheaper)
    assertTrue(biHigh.biEllipticTimeS > biHigh.hohmannTimeS)

    requireErr(GravitationCelestialFacade.evaluateTransferOrbit(r1AltKm = -10.0), "G31 neg alt")
    requireErr(GravitationCelestialFacade.evaluateHohmannTransfer(ispS = 10.0), "G32 low isp")
  }

  @Test
  fun g33_g34_g35_inclinationEccentricityAndPerturbations() {
    val inc = requireOk(GravitationCelestialFacade.evaluateOrbitalInclination(altitudeKm = 400.0, inclinationDeg = 28.5, deltaInclinationDeg = 30.0), "G33")
    val expectedDv = 2.0 * inc.orbitalSpeedMPerS * sin((30.0 * PI / 180.0) / 2.0)
    assertEquals(expectedDv, inc.planeChangeDeltaVMPerS, 1e-3)
    assertTrue(inc.orbitPoints3D.isNotEmpty())

    val ecc = requireOk(GravitationCelestialFacade.evaluateEccentricity(periapsisAltKm = 600.0, eccentricity = 1.6), "G34 hyp")
    assertEquals(OrbitType.HYPERBOLIC, ecc.orbitType)
    assertNotNull(ecc.asymptoteAngleDeg)
    assertEquals(4, ecc.ghostConics.size)

    val j2 = requireOk(GravitationCelestialFacade.evaluatePerturbation(PerturbationModelKind.J2_OBLATENESS, altitudeKm = 600.0, durationOrbits = 2.0), "G35 J2")
    val third = requireOk(GravitationCelestialFacade.evaluatePerturbation(PerturbationModelKind.THIRD_BODY_LUNAR, altitudeKm = 12_000.0, durationOrbits = 2.0), "G35 3rd")
    val drag = requireOk(GravitationCelestialFacade.evaluatePerturbation(PerturbationModelKind.ATMOSPHERIC_DRAG, altitudeKm = 260.0, eccentricity = 0.01, durationOrbits = 2.0), "G35 drag")

    assertTrue(j2.isConservative)
    assertFalse(drag.isConservative)
    assertTrue(j2.perturbedPointsM.size > 20 && j2.perturbedPointsM.all { it.first.isFinite() && it.second.isFinite() })
    assertTrue(third.perturbedPointsM.size > 20 && third.perturbedPointsM.all { it.first.isFinite() && it.second.isFinite() })
    assertTrue(drag.perturbedPointsM.size > 20 && drag.perturbedPointsM.all { it.first.isFinite() && it.second.isFinite() })
    assertTrue("Expected drag altitude decay (<= 0), got ${drag.altitudeDriftKm}", drag.altitudeDriftKm < 0.0)
    assertTrue("Expected J2 energy error < drag energy change", j2.energyChangeRel < abs(drag.energyChangeRel) + 1e-6)
  }

  @Test
  fun g36_g37_g38_tidalRocheAndHillSphereScaling() {
    val t1 = requireOk(GravitationMultiBodyFacade.evaluateTidalForces(TidalPairPreset.MOON_ON_EARTH, distanceScale = 1.0), "G36 d1")
    val t2 = requireOk(GravitationMultiBodyFacade.evaluateTidalForces(TidalPairPreset.MOON_ON_EARTH, distanceScale = 2.0), "G36 d2")
    assertEquals(8.0, t1.tidalAccelMPerS2 / t2.tidalAccelMPerS2, 1e-6)
    assertEquals(8, t1.rimVectors.size)

    val roche = requireOk(GravitationMultiBodyFacade.evaluateRocheLimit(RochePreset.EARTH_MOON), "G37")
    assertTrue("Fluid Roche limit > rigid Roche limit", roche.fluidLimitM > roche.rigidLimitM)

    val h0 = requireOk(GravitationMultiBodyFacade.evaluateHillSphere(HillPreset.SUN_EARTH, eccentricity = 0.0), "G38 e=0")
    val he = requireOk(GravitationMultiBodyFacade.evaluateHillSphere(HillPreset.SUN_EARTH, eccentricity = 0.3), "G38 e=0.3")
    assertEquals(h0.hillRadiusCircM * 0.7, he.hillRadiusPeriM, 1e-2)
    assertTrue(he.hillRadiusPeriM < h0.hillRadiusPeriM)
  }

  @Test
  fun g39_g40_lagrangeStationarityRouthAndSlingshotConservation() {
    val below = requireOk(GravitationMultiBodyFacade.evaluateLagrangePoints(log10MuStar = -1.915), "G39 Earth-Moon")
    assertTrue(below.triangularStable)
    val above = requireOk(GravitationMultiBodyFacade.evaluateLagrangePoints(log10MuStar = -1.0), "G39 heavy binary")
    assertFalse(above.triangularStable)
    assertEquals(29 * 23, below.potentialGrid.size)

    // Verify equilibrium points satisfy |∇Ω| ≈ 0 via finite differences against EF-7 potential.
    val eps = 1e-6
    val mu = below.muStar
    listOf(below.points.l1, below.points.l2, below.points.l3, below.points.l4, below.points.l5).forEach { p ->
      val opx = (CelestialMechanicsEngine.cr3bpEffectivePotential(Vec3(p.x + eps, p.y, 0.0), mu) as OrbitResult.Ok).value
      val omx = (CelestialMechanicsEngine.cr3bpEffectivePotential(Vec3(p.x - eps, p.y, 0.0), mu) as OrbitResult.Ok).value
      val opy = (CelestialMechanicsEngine.cr3bpEffectivePotential(Vec3(p.x, p.y + eps, 0.0), mu) as OrbitResult.Ok).value
      val omy = (CelestialMechanicsEngine.cr3bpEffectivePotential(Vec3(p.x, p.y - eps, 0.0), mu) as OrbitResult.Ok).value
      val gradMag = sqrt(((opx - omx) / (2 * eps)).let { it * it } + ((opy - omy) / (2 * eps)).let { it * it })
      assertTrue("Expected |∇Ω| ≈ 0 at $p, got $gradMag", gradMag < 1e-4)
    }

    val gain = requireOk(GravitationMultiBodyFacade.evaluateSlingshot(FlybyPreset.JUPITER_VOYAGER, passBehind = true), "G40 behind")
    val brake = requireOk(GravitationMultiBodyFacade.evaluateSlingshot(FlybyPreset.JUPITER_VOYAGER, passBehind = false), "G40 ahead")
    assertTrue("Planet-frame |v_∞| energy conserved (behind)", abs(gain.planetFrameEnergyDeltaJPerKg) < 1e-2)
    assertTrue("Planet-frame |v_∞| energy conserved (ahead)", abs(brake.planetFrameEnergyDeltaJPerKg) < 1e-2)
    assertTrue("Passing behind gains energy", gain.specificInertialEnergyChangeJPerKg > 0.0 && gain.isEnergyGain)
    assertTrue("Passing ahead brakes", brake.specificInertialEnergyChangeJPerKg < 0.0 && !brake.isEnergyGain)
  }

  @Test
  fun g41_g42_g43_twoBodyThreeBodyAndCr3bp() {
    val two = requireOk(GravitationMultiBodyFacade.evaluateTwoBodyProblem(massRatioM2OverM1 = 0.4, eccentricity = 0.45, phaseFraction = 0.25), "G41")
    val expectedMuRed = two.m1Kg * two.m2Kg / (two.m1Kg + two.m2Kg)
    assertEquals(expectedMuRed, two.reducedMassKg, expectedMuRed * 1e-12)
    assertTrue("Barycenter offset near zero, got ${two.barycenterOffsetM}", two.barycenterOffsetM < OrbitalConstants.AU_M * 1e-10)
    assertTrue(two.totalAngularMomentumZ > 0.0)

    val figSym = requireOk(GravitationMultiBodyFacade.evaluateThreeBodyProblem(ThreeBodyPreset.FIGURE_EIGHT, durationScale = 1.0, useSymplectic = true), "G42 sym")
    val figDop = requireOk(GravitationMultiBodyFacade.evaluateThreeBodyProblem(ThreeBodyPreset.FIGURE_EIGHT, durationScale = 1.0, useSymplectic = false), "G42 dopri")
    assertTrue(figSym.isSymplectic)
    assertFalse(figDop.isSymplectic)
    assertEquals(3, figSym.trajectories.size)
    assertTrue("Expected Figure-8 symplectic energy error < 1e-4, got ${figSym.maxRelEnergyError}", figSym.maxRelEnergyError < 1e-4)
    assertTrue("Expected Figure-8 DOPRI5 energy error < 1e-4, got ${figDop.maxRelEnergyError}", figDop.maxRelEnergyError < 1e-4)

    val cr3 = requireOk(GravitationMultiBodyFacade.evaluateRestrictedThreeBody(Cr3bpPreset.EARTH_MOON_LYAP, durationDim = 5.0), "G43")
    assertEquals(29 * 23, cr3.forbiddenMask.size)
    assertTrue(cr3.trajectoryDim.size > 10)
    assertTrue("Expected CR3BP Jacobi drift < 1e-4, got ${cr3.maxAbsJacobiError}", cr3.maxAbsJacobiError < 1e-4)

    requireErr(GravitationMultiBodyFacade.evaluateTwoBodyProblem(eccentricity = 0.99), "G41 bad e")
    requireErr(GravitationMultiBodyFacade.evaluateRestrictedThreeBody(durationDim = 50.0), "G43 bad dur")
  }
}
