package com.example.physics.optics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class Batch45OpticsPhysicsTest {

  @Test
  fun chromaticAberration_achromaticDoubletCollapsesFCFocalSpread() {
    val singlet = ChromaticAberrationEngine.solve(
      ChromaticAberrationParams(
        glass = PrismGlassPreset.FLINT_SF10,
        focalLengthDM = 0.40,
        apertureDiameterMm = 40.0,
        isAchromaticDoublet = false,
      ),
    )
    val doublet = ChromaticAberrationEngine.solve(
      ChromaticAberrationParams(
        glass = PrismGlassPreset.FLINT_SF10,
        focalLengthDM = 0.40,
        apertureDiameterMm = 40.0,
        isAchromaticDoublet = true,
      ),
    )

    assertTrue("Singlet must focus blue closer than red", singlet.focalBlueFM < singlet.focalRedM)
    assertTrue("Singlet axial spread should exceed 5 mm", singlet.longitudinalSpreadMm > 5.0)
    assertTrue(
      "Achromatic doublet must dramatically reduce F-C axial spread",
      doublet.longitudinalSpreadMm < singlet.longitudinalSpreadMm * 0.05,
    )
    assertNotNull(doublet.doubletCrownPowerD)
    assertNotNull(doublet.doubletFlintPowerD)
    assertTrue(doublet.doubletCrownPowerD!! > 0.0 && doublet.doubletFlintPowerD!! < 0.0)
    assertEquals(21, singlet.focusCurve.size)
  }

  @Test
  fun sphericalAberration_bestFormBeatsPlanoFlatAndScalesWithAperture() {
    val flatFirst = SphericalAberrationEngine.solve(
      SphericalAberrationParams(orientation = LensOrientation.PLANO_FLAT_FIRST),
    )
    val biconvex = SphericalAberrationEngine.solve(
      SphericalAberrationParams(orientation = LensOrientation.BICONVEX),
    )
    val curvedFirst = SphericalAberrationEngine.solve(
      SphericalAberrationParams(orientation = LensOrientation.PLANO_CURVED_FIRST),
    )
    val bestForm = SphericalAberrationEngine.solve(
      SphericalAberrationParams(orientation = LensOrientation.BEST_FORM),
    )
    val stoppedDown = SphericalAberrationEngine.solve(
      SphericalAberrationParams(orientation = LensOrientation.BICONVEX, apertureRadiusMm = 14.0),
    )

    assertTrue(bestForm.longitudinalSaMm < curvedFirst.longitudinalSaMm)
    assertTrue(curvedFirst.longitudinalSaMm < biconvex.longitudinalSaMm)
    assertTrue(biconvex.longitudinalSaMm < flatFirst.longitudinalSaMm)
    assertEquals(0.75 * biconvex.longitudinalSaMm, biconvex.leastConfusionPositionMm, 1e-6)
    assertEquals(0.5 * biconvex.transverseSaMm, biconvex.circleOfLeastConfusionMm, 1e-6)
    // Halving aperture reduces third-order LSA by factor of 4.
    assertEquals(biconvex.longitudinalSaMm / 4.0, stoppedDown.longitudinalSaMm, 1e-6)
  }

  @Test
  fun compoundMicroscope_computesTwoStageMagnificationAndRayleighLimit() {
    val relaxed = CompoundMicroscopeEngine.solve(
      CompoundMicroscopeParams(
        objectiveFocalMm = 8.0,
        eyepieceFocalMm = 25.0,
        tubeLengthMm = 160.0,
        numericalAperture = 0.65,
        wavelengthNm = 550.0,
        nearPointAccommodated = false,
      ),
    )
    val accom = CompoundMicroscopeEngine.solve(
      CompoundMicroscopeParams(
        objectiveFocalMm = 8.0,
        eyepieceFocalMm = 25.0,
        tubeLengthMm = 160.0,
        numericalAperture = 0.65,
        wavelengthNm = 550.0,
        nearPointAccommodated = true,
      ),
    )

    assertEquals(-20.0, relaxed.objectiveMagnification, 1e-6)
    assertEquals(10.0, relaxed.eyepieceMagnification, 1e-6)
    assertEquals(-200.0, relaxed.totalMagnification, 1e-6)
    assertEquals(-220.0, accom.totalMagnification, 1e-6)
    assertEquals(0.61 * 0.55 / 0.65, relaxed.rayleighResolutionUm, 1e-4)
    assertTrue(relaxed.workingDistanceMm > 8.0)
  }

  @Test
  fun astronomicalAndReflectingTelescopes_satisfyApertureAndAchromaticLaws() {
    val astro = AstronomicalTelescopeEngine.solve(
      AstronomicalTelescopeParams(objectiveFocalMm = 1000.0, eyepieceFocalMm = 25.0, objectiveDiameterMm = 100.0),
    )
    assertEquals(-40.0, astro.angularMagnification, 1e-6)
    assertEquals(1025.0, astro.tubeLengthMm, 1e-6)
    assertEquals(2.5, astro.exitPupilMm, 1e-6)
    assertTrue(astro.isImageInverted)
    assertTrue(astro.lightGatheringFactor > 200.0)

    val newt = ReflectingTelescopeEngine.solve(
      ReflectingTelescopeParams(design = ReflectorDesign.NEWTONIAN, primaryDiameterMm = 200.0, primaryFocalMm = 1000.0, obstructionRatio = 0.20),
    )
    val cass = ReflectingTelescopeEngine.solve(
      ReflectingTelescopeParams(design = ReflectorDesign.CASSEGRAIN, primaryDiameterMm = 200.0, primaryFocalMm = 1000.0, secondaryMultiplier = 3.0, obstructionRatio = 0.30),
    )
    assertEquals(0.0, newt.chromaticAberrationMm, 0.0)
    assertEquals(0.0, cass.chromaticAberrationMm, 0.0)
    assertEquals(4.0, newt.obstructionLossPercent, 1e-6)
    assertEquals(9.0, cass.obstructionLossPercent, 1e-6)
    assertEquals(3000.0, cass.effectiveFocalMm, 1e-6)
  }

  @Test
  fun humanEyeAndVisionDefects_predictAccommodationAndPrescriptions() {
    val farEye = HumanEyeEngine.solve(HumanEyeParams(objectDistanceM = 4.0, maxAccommodationD = 4.0))
    val nearBlur = HumanEyeEngine.solve(HumanEyeParams(objectDistanceM = 0.15, maxAccommodationD = 4.0))
    assertTrue(farEye.isFocusedOnRetina)
    assertEquals(25.0, farEye.nearPointCm, 1e-4)
    assertTrue(!nearBlur.isFocusedOnRetina)

    val myopia = VisionDefectEngine.solve(VisionDefectParams(defect = VisionDefectType.MYOPIA, farPointM = 0.50, correctiveLensEnabled = true))
    assertEquals(-2.0, myopia.requiredPrescriptionD, 1e-6)
    assertEquals(-50.0, myopia.focalLengthCm!!, 1e-4)
    assertTrue(myopia.isRetinalFocusRestored)

    val hyperopia = VisionDefectEngine.solve(VisionDefectParams(defect = VisionDefectType.HYPEROPIA, nearPointM = 0.50, correctiveLensEnabled = false))
    assertEquals(2.0, hyperopia.requiredPrescriptionD, 1e-6)
    assertTrue(!hyperopia.isRetinalFocusRestored)
  }

  @Test
  fun cameraAndProjector_followHyperfocalAndInverseSquareLaws() {
    val camNear = CameraOpticsEngine.solve(CameraOpticsParams(focalLengthMm = 50.0, fNumber = 8.0, focusDistanceM = 3.0))
    val camHyper = CameraOpticsEngine.solve(CameraOpticsParams(focalLengthMm = 50.0, fNumber = 8.0, focusDistanceM = camNear.hyperfocalDistanceM + 0.5))
    assertNotNull(camNear.farDofM)
    assertNull(camHyper.farDofM)
    assertTrue(camNear.horizontalFovDeg in 38.0..42.0)

    val p1 = ProjectorEngine.solve(ProjectorParams(focalLengthMm = 90.0, throwDistanceM = 3.0, luminousFluxLm = 2000.0))
    val p2 = ProjectorEngine.solve(ProjectorParams(focalLengthMm = 90.0, throwDistanceM = 6.0, luminousFluxLm = 2000.0))
    assertTrue("Doubling throw distance roughly quarters illuminance", p2.illuminanceLux < p1.illuminanceLux * 0.28)
    assertTrue(p1.screenWidthM > 0.5 && p1.slideDistanceMm > 90.0)
  }

  @Test
  fun abcdMatrix_preservesUnitDeterminantAndMatchesGullstrandFocalLength() {
    val sys = AbcdMatrixEngine.solve(
      AbcdSystemParams(focal1M = 0.40, focal2M = 0.50, gapDistanceM = 0.30, inputHeightMm = 12.0, inputAngleDeg = 1.5),
    )
    assertEquals(1.0, sys.determinant, 1e-9)

    // Gullstrand check: 1/f_eff = 1/f1 + 1/f2 - d/(f1*f2) = 2.5 + 2.0 - 0.3/0.2 = 3.0 -> f_eff = 1/3 m
    assertEquals(1.0 / 3.0, sys.effectiveFocalLengthM!!, 1e-6)
    assertEquals(4, sys.primaryRayPath.size)
    assertEquals(4, sys.parallelRayPath.size)

    // Afocal telescope check: gap = f1 + f2 -> C = 0 -> f_eff == null
    val afocal = AbcdMatrixEngine.solve(
      AbcdSystemParams(focal1M = 0.40, focal2M = 0.50, gapDistanceM = 0.90),
    )
    assertEquals(1.0, afocal.determinant, 1e-9)
    assertTrue(abs(afocal.systemMatrix.c) < 1e-6)
    assertNull(afocal.effectiveFocalLengthM)
  }
}
