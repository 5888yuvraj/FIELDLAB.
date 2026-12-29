package com.example.physics.optics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class Batch44OpticsPhysicsTest {

  @Test
  fun apparentDepth_matchesParaxialAndObliqueLimits() {
    val normal = ApparentDepthEngine.solve(
      ApparentDepthParams(realDepthMeters = 2.0, objectMediumN1 = 1.333, observerMediumN2 = 1.0, viewingAngleDeg = 0.0),
    )
    assertTrue(normal.isAppearsShallower)
    assertEquals(2.0 / 1.333, normal.paraxialApparentDepthM, 1e-6)
    assertEquals(normal.paraxialApparentDepthM, normal.obliqueRayApparentDepthM, 1e-6)
    assertEquals(normal.paraxialApparentDepthM, normal.meridionalApparentDepthM, 1e-6)

    val oblique = ApparentDepthEngine.solve(
      ApparentDepthParams(realDepthMeters = 2.0, objectMediumN1 = 1.333, observerMediumN2 = 1.0, viewingAngleDeg = 40.0),
    )
    assertTrue(oblique.obliqueRayApparentDepthM < oblique.paraxialApparentDepthM)
    assertTrue(oblique.meridionalApparentDepthM < oblique.obliqueRayApparentDepthM)
  }

  @Test
  fun tirApplications_validatesIndexThresholdAndMetallicComparison() {
    val prism = TotalInternalReflectionEngine.solve(
      TirApplicationParams(application = TirApplicationType.RIGHT_ANGLE_90, coreIndexN1 = 1.52, surroundingIndexN2 = 1.0),
    )
    assertTrue(prism.isTirAchieved)
    assertEquals(1, prism.bounceCount)
    assertEquals(sqrt(2.0), prism.minimumIndexForTir, 1e-4)
    assertEquals(1.0, prism.totalReflectance, 1e-12)
    assertEquals(0.90, prism.metallicMirrorComparisonReflectance, 1e-9)

    val lowIndex = TotalInternalReflectionEngine.solve(
      TirApplicationParams(application = TirApplicationType.PORRO_180, coreIndexN1 = 1.33, surroundingIndexN2 = 1.0),
    )
    assertFalse(lowIndex.isTirAchieved)
    assertEquals(2, lowIndex.bounceCount)
    assertTrue(lowIndex.totalReflectance < 1.0)
    assertEquals(0.81, lowIndex.metallicMirrorComparisonReflectance, 1e-9)

    val slab = TotalInternalReflectionEngine.solve(
      TirApplicationParams(application = TirApplicationType.SLAB_WAVEGUIDE, coreIndexN1 = 1.52, slabIncidenceDeg = 55.0),
    )
    assertTrue(slab.isTirAchieved)
    assertTrue(slab.bounceCount >= 1)
    assertNotNull(slab.bounceSpacingM)
  }

  @Test
  fun opticalFibre_computesNaAcceptanceSingleModeAndDispersion() {
    val mm = OpticalFibreEngine.solve(
      OpticalFibreParams(coreIndex = 1.48, claddingIndex = 1.46, launchAngleDeg = 10.0, coreDiameterUm = 50.0, wavelengthNm = 850.0),
    )
    val expectedNa = sqrt(1.48 * 1.48 - 1.46 * 1.46)
    assertEquals(expectedNa, mm.numericalAperture, 1e-6)
    assertTrue(mm.isGuided)
    assertFalse(mm.isSingleMode)
    assertTrue(mm.approxGuidedModes > 10)
    assertTrue(mm.intermodalDispersionNs > 10.0)

    val rejected = OpticalFibreEngine.solve(
      OpticalFibreParams(coreIndex = 1.48, claddingIndex = 1.46, launchAngleDeg = 25.0),
    )
    assertFalse(rejected.isGuided)

    val sm = OpticalFibreEngine.solve(
      OpticalFibreParams(coreIndex = 1.468, claddingIndex = 1.463, coreDiameterUm = 9.0, wavelengthNm = 1550.0),
    )
    assertTrue(sm.isSingleMode)
    assertEquals(1, sm.approxGuidedModes)
  }

  @Test
  fun prismDispersion_violetDeviatesMoreThanRedAndAbbeMatchesGlassClass() {
    val bk7 = PrismDispersionEngine.solve(PrismDispersionParams(PrismGlassPreset.CROWN_BK7, apexAngleDeg = 60.0, incidenceAngleDeg = 58.0))
    val sf10 = PrismDispersionEngine.solve(PrismDispersionParams(PrismGlassPreset.FLINT_SF10, apexAngleDeg = 60.0, incidenceAngleDeg = 58.0))

    assertTrue(bk7.nViolet > bk7.nRed)
    assertTrue(bk7.abbeNumberVd > sf10.abbeNumberVd) // Crown glass has much higher Abbe number (lower dispersion).
    assertNotNull(bk7.angularSpreadDeg)
    assertNotNull(sf10.angularSpreadDeg)
    assertTrue(sf10.angularSpreadDeg!! > bk7.angularSpreadDeg!!)
    assertEquals(8, bk7.spectralRays.size)

    // At 48 deg on high-index SF10 (A=60 deg), violet hits real total internal reflection at exit face.
    val sf10Tir = PrismDispersionEngine.solve(PrismDispersionParams(PrismGlassPreset.FLINT_SF10, apexAngleDeg = 60.0, incidenceAngleDeg = 48.0))
    assertTrue(sf10Tir.spectralRays.first().isTirAtExit)
    assertNull(sf10Tir.angularSpreadDeg)
  }

  @Test
  fun thinLensAndPower_coversConvexZonesConcaveAndDiopters() {
    val beyond2F = ThinLensEngine.solve(ThinLensParams(ThinLensType.CONVERGING_CONVEX, 0.5, 1.5))
    assertEquals(ThinLensRegime.BEYOND_2F_REAL_DIMINISHED, beyond2F.regime)
    assertEquals(0.75, beyond2F.imageDistanceSignedM!!, 1e-9)

    val at2F = ThinLensEngine.solve(ThinLensParams(ThinLensType.CONVERGING_CONVEX, 0.5, 1.0))
    assertEquals(ThinLensRegime.AT_2F_REAL_SAME_SIZE, at2F.regime)
    assertEquals(-1.0, at2F.magnification!!, 1e-9)

    val atF = ThinLensEngine.solve(ThinLensParams(ThinLensType.CONVERGING_CONVEX, 0.5, 0.5))
    assertEquals(ThinLensRegime.AT_FOCUS_INFINITY, atF.regime)
    assertNull(atF.imageDistanceSignedM)

    val insideF = ThinLensEngine.solve(ThinLensParams(ThinLensType.CONVERGING_CONVEX, 0.5, 0.25))
    assertEquals(ThinLensRegime.INSIDE_F_VIRTUAL_MAGNIFIED, insideF.regime)
    assertEquals(2.0, insideF.magnification!!, 1e-9)

    val concave = ThinLensEngine.solve(ThinLensParams(ThinLensType.DIVERGING_CONCAVE, 0.5, 1.0))
    assertEquals(ThinLensRegime.DIVERGING_VIRTUAL_DIMINISHED, concave.regime)
    assertEquals(-1.0 / 3.0, concave.imageDistanceSignedM!!, 1e-9)

    val power = ThinLensEngine.solvePower(powerDiopters = 4.0, marginalRayHeightCm = 2.0)
    assertTrue(power.isConverging)
    assertEquals(0.25, power.focalLengthMeters!!, 1e-9)
    assertEquals(25.0, power.focalLengthCm!!, 1e-9)
    assertTrue(power.deflectionAngleDeg > 0.0)
  }

  @Test
  fun lensMakersAndCombination_validatesImmersionFlipAndGullstrandAfocal() {
    val air = LensMakersEngine.solve(LensMakersParams(lensIndex = 1.52, mediumIndex = 1.0))
    assertTrue(air.isConverging)
    assertFalse(air.isFlippedByImmersion)

    val immersed = LensMakersEngine.solve(LensMakersParams(lensIndex = 1.52, mediumIndex = 1.75))
    assertFalse(immersed.isConverging)
    assertTrue(immersed.isFlippedByImmersion)

    val contact = LensCombinationEngine.solve(LensCombinationParams(power1Diopters = 4.0, power2Diopters = 2.0, separationM = 0.0))
    assertTrue(contact.isInContact)
    assertEquals(6.0, contact.equivalentPowerDiopters, 1e-9)
    assertEquals(1.0 / 6.0, contact.equivalentFocalM!!, 1e-9)

    // Afocal telescope: f1=0.5 (2D), f2=0.25 (4D), d = f1+f2 = 0.75 m -> P_eq = 0.
    val afocal = LensCombinationEngine.solve(LensCombinationParams(power1Diopters = 2.0, power2Diopters = 4.0, separationM = 0.75))
    assertTrue(afocal.isAfocal)
    assertEquals(0.0, afocal.equivalentPowerDiopters, 1e-9)
    assertNull(afocal.equivalentFocalM)
  }
}
