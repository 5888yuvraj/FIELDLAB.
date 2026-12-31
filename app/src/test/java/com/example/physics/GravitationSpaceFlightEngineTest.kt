package com.example.physics

import com.example.physics.gravitation.*
import com.example.physics.mechanics.MechanicsResult
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class GravitationSpaceFlightEngineTest {

  @Test
  fun g64_planetaryMotion_keplerAndJupiterPerturbation() {
    val r = GravitationSpaceFlightFacade.evaluatePlanetaryMotion(PlanetPreset.MARS, includeJupiterPerturb = true)
    assertTrue(r is MechanicsResult.Ok)
    val e = (r as MechanicsResult.Ok).value
    assertEquals(1.88, e.periodYears, 0.05)
    assertTrue(e.perihelionAu < e.aphelionAu)
    assertTrue(e.perihelionSpeedKmS > e.aphelionSpeedKmS)
    assertTrue(e.maxPerturbOffsetAu >= 0.0)
    assertTrue(GravitationSpaceFlightFacade.evaluatePlanetaryMotion(eccentricity = 1.0) is MechanicsResult.Err)
  }

  @Test
  fun g65_moonMotion_earthMoonBarycenterInsideEarth() {
    val r = GravitationSpaceFlightFacade.evaluateMoonMotion(MoonSystemPreset.EARTH_MOON)
    assertTrue(r is MechanicsResult.Ok)
    val e = (r as MechanicsResult.Ok).value
    assertEquals(27.32, e.periodDays, 0.2)
    assertTrue(e.barycenterInsidePrimary)
    assertTrue(e.barycenterFromPrimaryKm in 4_000.0..5_200.0)
    assertTrue(GravitationSpaceFlightFacade.evaluateMoonMotion(eccentricity = -0.1) is MechanicsResult.Err)
  }

  @Test
  fun g66_eclipse_classifiesTotalAnnularLunarAndNone() {
    val totalSolar = (GravitationSpaceFlightFacade.evaluateEclipse(0.0, 0.0, 0.94) as MechanicsResult.Ok).value
    assertEquals(EclipseClassification.TOTAL_SOLAR, totalSolar.classification)

    val annularSolar = (GravitationSpaceFlightFacade.evaluateEclipse(0.0, 0.0, 1.06) as MechanicsResult.Ok).value
    assertEquals(EclipseClassification.ANNULAR_SOLAR, annularSolar.classification)

    val totalLunar = (GravitationSpaceFlightFacade.evaluateEclipse(180.0, 0.0, 1.0) as MechanicsResult.Ok).value
    assertEquals(EclipseClassification.TOTAL_LUNAR, totalLunar.classification)

    val noEclipse = (GravitationSpaceFlightFacade.evaluateEclipse(0.0, 5.1, 1.0) as MechanicsResult.Ok).value
    assertEquals(EclipseClassification.NONE, noEclipse.classification)

    assertTrue(GravitationSpaceFlightFacade.evaluateEclipse(nodalInclinationDeg = 12.0) is MechanicsResult.Err)
  }

  @Test
  fun g67_tidalLocking_detectsSynchronousStateAndPositiveGradient() {
    val unlocked = (GravitationSpaceFlightFacade.evaluateTidalLocking(MoonSystemPreset.EARTH_MOON, 24.0, 2.9) as MechanicsResult.Ok).value
    assertFalse(unlocked.isSynchronouslyLocked)
    assertTrue(unlocked.tidalAccelMPerS2 > 0.0)

    val locked = (GravitationSpaceFlightFacade.evaluateTidalLocking(MoonSystemPreset.EARTH_MOON, unlocked.orbitalPeriodHours, 2.9) as MechanicsResult.Ok).value
    assertTrue(locked.isSynchronouslyLocked)
    assertTrue(GravitationSpaceFlightFacade.evaluateTidalLocking(spinPeriodHours = 0.0) is MechanicsResult.Err)
  }

  @Test
  fun g68_smallBodies_halleyCrossesFrostLineCeresDoesNot() {
    val halley = (GravitationSpaceFlightFacade.evaluateSmallBody(SmallBodyPreset.HALLEY) as MechanicsResult.Ok).value
    assertTrue(halley.crossesFrostLine)
    assertTrue(halley.perihelionAu < 1.0)

    val ceres = (GravitationSpaceFlightFacade.evaluateSmallBody(SmallBodyPreset.CERES) as MechanicsResult.Ok).value
    assertFalse(ceres.crossesFrostLine)
    assertTrue(GravitationSpaceFlightFacade.evaluateSmallBody(eccentricity = 1.2) is MechanicsResult.Err)
  }

  @Test
  fun g69_meteorTrajectory_boundedEntryAndValidOutcome() {
    val r = (GravitationSpaceFlightFacade.evaluateMeteorTrajectory(18.0, 28.0, 10.0) as MechanicsResult.Ok).value
    assertTrue(r.peakDecelG > 0.0)
    assertTrue(r.peakHeatFluxMwM2 > 0.0)
    assertTrue(r.remainingMassFraction in 0.0..1.0)
    assertTrue(GravitationSpaceFlightFacade.evaluateMeteorTrajectory(entrySpeedKmS = 100.0) is MechanicsResult.Err)
  }

  @Test
  fun g70_spacecraftTrajectory_j2RegressionAndDragDecay() {
    val kep = (GravitationSpaceFlightFacade.evaluateSpacecraftTrajectory(SpacecraftPerturbChoice.KEPLERIAN) as MechanicsResult.Ok).value
    assertEquals(0.0, kep.raanDriftDegPerDay, 1e-12)
    assertEquals(0.0, kep.finalAltitudeDropKm, 1e-12)

    val j2d = (GravitationSpaceFlightFacade.evaluateSpacecraftTrajectory(SpacecraftPerturbChoice.J2_AND_DRAG, inclinationDeg = 51.6) as MechanicsResult.Ok).value
    assertTrue(j2d.raanDriftDegPerDay < 0.0) // prograde nodal regression
    assertTrue(j2d.deltaVToRaise100KmMPerS > 0.0)
    assertTrue(j2d.finalAltitudeDropKm > 0.0)
  }

  @Test
  fun g71_rocketPropulsion_tsiolkovskyExact() {
    val e = (GravitationSpaceFlightFacade.evaluateRocketPropulsion(2000.0, 8000.0, 320.0, 80.0, 0.0) as MechanicsResult.Ok).value
    val expectedVe = 320.0 * 9.80665
    val expectedDv = expectedVe * kotlin.math.ln(5.0)
    assertEquals(expectedVe, e.exhaustVelocityMPerS, 1e-6)
    assertEquals(expectedDv, e.idealDeltaVMPerS, 1e-3)
    assertTrue(e.netDeltaVMPerS < e.idealDeltaVMPerS)
    assertTrue(GravitationSpaceFlightFacade.evaluateRocketPropulsion(dryMassKg = 0.0) is MechanicsResult.Err)
  }

  @Test
  fun g72_multiStageRocket_beatsEquivalentSsto() {
    val e = (GravitationSpaceFlightFacade.evaluateMultiStageRocket(stageCount = 2) as MechanicsResult.Ok).value
    assertEquals(2, e.stages.size)
    assertTrue(e.stagingAdvantageMPerS > 0.0)
    assertTrue(e.payloadFraction in 0.0..1.0)
    assertTrue(GravitationSpaceFlightFacade.evaluateMultiStageRocket(stageCount = 4) is MechanicsResult.Err)
  }

  @Test
  fun g73_interplanetary_earthToMarsHohmannWindow() {
    val e = (GravitationSpaceFlightFacade.evaluateInterplanetary(InterplanetaryMissionPreset.EARTH_MARS) as MechanicsResult.Ok).value
    assertEquals(258.9, e.transferTimeDays, 3.0)
    assertEquals(779.9, e.synodicPeriodDays, 3.0)
    assertTrue(e.departureC3Km2S2 > 0.0)
    assertTrue(abs(e.departureVInfKmS * e.departureVInfKmS - e.departureC3Km2S2) < 1e-3)
  }

  @Test
  fun g74_reentry_steeperAngleIncreasesPeakGLoad() {
    val shallow = (GravitationSpaceFlightFacade.evaluateReentry(ReentryPreset.LEO_CAPSULE, flightPathAngleDeg = -2.0) as MechanicsResult.Ok).value
    val steep = (GravitationSpaceFlightFacade.evaluateReentry(ReentryPreset.LEO_CAPSULE, flightPathAngleDeg = -10.0) as MechanicsResult.Ok).value
    assertTrue(steep.peakGLoad > shallow.peakGLoad)
    assertTrue(steep.peakHeatFluxMwM2 > shallow.peakHeatFluxMwM2)
    assertTrue(GravitationSpaceFlightFacade.evaluateReentry(flightPathAngleDeg = 5.0) is MechanicsResult.Err)
  }

  @Test
  fun g75_spaceDebris_conjunctionAndProbabilityMonotonicity() {
    val close = (GravitationSpaceFlightFacade.evaluateSpaceDebris(550.0, 0.2, 18.0, 500.0) as MechanicsResult.Ok).value
    val far = (GravitationSpaceFlightFacade.evaluateSpaceDebris(550.0, 20.0, 18.0, 500.0) as MechanicsResult.Ok).value
    assertTrue(close.collisionProbability > far.collisionProbability)
    assertTrue(close.relativeSpeedKmS > 1.0)
    assertTrue(GravitationSpaceFlightFacade.evaluateSpaceDebris(positionSigmaM = -10.0) is MechanicsResult.Err)
  }
}
