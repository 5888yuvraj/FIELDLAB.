package com.example.physics.optics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.sqrt

class Batch46OpticsPhysicsTest {

  @Test
  fun wavefronts_scaleAmplitudeAndIntensityByGeometry() {
    val plane = WavefrontEngine.solve(WavefrontParams(geometry = WavefrontGeometry.PLANE, probeRadiusMm = 2.0, refractiveIndex = 1.5))
    val sph = WavefrontEngine.solve(WavefrontParams(geometry = WavefrontGeometry.SPHERICAL, probeRadiusMm = 2.0, refractiveIndex = 1.0))
    val cyl = WavefrontEngine.solve(WavefrontParams(geometry = WavefrontGeometry.CYLINDRICAL, probeRadiusMm = 2.0, refractiveIndex = 1.0))

    assertEquals(1.0, plane.relativeIntensityAtProbe, 1e-9)
    assertEquals(0.0, plane.wavefrontCurvaturePerM, 1e-9)
    assertEquals(3.0, plane.opticalPathLengthMm, 1e-9)
    assertEquals(0.25, sph.relativeIntensityAtProbe, 1e-9)
    assertEquals(0.50, cyl.relativeIntensityAtProbe, 1e-9)
  }

  @Test
  fun huygensPrinciple_matchesSnellLawAndDetectsTir() {
    val refr = HuygensPrincipleEngine.solve(HuygensParams(mode = HuygensMode.REFRACTION_BOUNDARY, incidenceAngleDeg = 30.0, n1 = 1.0, n2 = 1.5))
    val expectedDeg = asin(1.0 / 3.0) * 180.0 / PI
    assertEquals(expectedDeg, refr.refractedAngleDeg!!, 1e-6)
    assertEquals(1.0 / 1.5, refr.waveletRadiusRatio, 1e-9)
    assertTrue(refr.snellResidual!! < 1e-9)
    assertFalse(refr.isTotalInternalReflection)

    val tir = HuygensPrincipleEngine.solve(HuygensParams(mode = HuygensMode.REFRACTION_BOUNDARY, incidenceAngleDeg = 60.0, n1 = 1.5, n2 = 1.0))
    assertTrue(tir.isTotalInternalReflection)
  }

  @Test
  fun ydseAndFringeWidth_matchBetaAndSlabShiftFormulas() {
    val base = YoungDoubleSlitEngine.solve(YdseParams(wavelengthNm = 500.0, slitSeparationMm = 0.50, screenDistanceM = 1.50, slabThicknessUm = 0.0))
    assertEquals(1.50, base.fringeWidthMm, 1e-6)
    assertEquals(0.0, base.centralMaximumShiftMm, 1e-9)

    val shifted = YoungDoubleSlitEngine.solve(YdseParams(wavelengthNm = 500.0, slitSeparationMm = 0.50, screenDistanceM = 1.50, slabThicknessUm = 2.0, slabIndex = 1.50))
    // ΔOPL = 0.5 * 2 um = 1 um = 2 wavelengths -> shift = 2 * beta = 3.0 mm
    assertEquals(2.0, shifted.fringeOrderShift, 1e-6)
    assertEquals(3.0, shifted.centralMaximumShiftMm, 1e-6)

    val immersed = FringeWidthEngine.solve(FringeWidthParams(wavelengthNm = 600.0, slitSeparationMm = 0.60, screenDistanceM = 1.50, mediumIndex = 1.50))
    assertEquals(1.50, immersed.airFringeWidthMm, 1e-6)
    assertEquals(1.00, immersed.mediumFringeWidthMm, 1e-6)
    assertEquals(10.0, immersed.fringesPerCm, 1e-6)
  }

  @Test
  fun coherentSources_ordersCoherenceLengthAndVisibility() {
    val laser = CoherentSourcesEngine.solve(CoherentSourcesParams(sourcePreset = LightSourcePreset.HE_NE_LASER, pathDifferenceUm = 10.0))
    val white = CoherentSourcesEngine.solve(CoherentSourcesParams(sourcePreset = LightSourcePreset.WHITE_LAMP, pathDifferenceUm = 10.0))
    val unequal = CoherentSourcesEngine.solve(CoherentSourcesParams(sourcePreset = LightSourcePreset.HE_NE_LASER, intensity1 = 1.0, intensity2 = 0.25, pathDifferenceUm = 0.0))

    assertTrue(laser.coherenceLengthUm > white.coherenceLengthUm * 1000.0)
    assertTrue(laser.visibility > 0.99)
    assertTrue(white.visibility < 0.05)
    // Equal phase, I1=1, I2=0.25 -> V = 2*sqrt(0.25)/(1.25) = 0.8
    assertEquals(0.80, unequal.visibility, 1e-4)
  }

  @Test
  fun thinFilmAndNewtonsRings_followAiryPhaseAndWedgeGeometry() {
    val arQuarter = ThinFilmEngine.solve(
      ThinFilmParams(preset = ThinFilmPreset.AR_COATING, thicknessNm = 550.0 / (4.0 * 1.38), incidenceAngleDeg = 0.0, targetWavelengthNm = 550.0),
    )
    assertFalse("MgF2 on glass has zero net half-wave shift", arQuarter.hasHalfWaveShift)
    assertTrue("Quarter-wave AR coating minimizes reflectance near 550 nm", arQuarter.reflectanceAtTarget < 0.02)

    val soap = ThinFilmEngine.solve(ThinFilmParams(preset = ThinFilmPreset.SOAP_BUBBLE, thicknessNm = 240.0, incidenceAngleDeg = 15.0))
    assertTrue("Soap film in air has net pi phase shift", soap.hasHalfWaveShift)

    val rings = NewtonsRingsEngine.solve(NewtonsRingsParams(wavelengthNm = 500.0, lensRadiusM = 1.0, gapIndex = 1.0, highlightOrder = 4))
    assertEquals(sqrt(4.0 * 500e-9 * 1.0) * 1000.0, rings.darkRadiiMm[3], 1e-6)
    assertEquals(2.0, rings.dmSquaredSlopeMm2, 1e-6)
  }

  @Test
  fun michelsonAndGrating_computeExactShiftAndResolvingPower() {
    val mich = MichelsonEngine.solve(MichelsonParams(wavelengthNm = 500.0, mirrorShiftUm = 1.25, cellIndex = 1.0))
    // OPD = 2 * 1.25 = 2.50 um -> N = 2.50 / 0.50 = 5.0 fringes -> constructive center I = 1.0
    assertEquals(5.0, mich.fringeShiftCount, 1e-6)
    assertEquals(1.0, mich.centerIntensity, 1e-6)

    val grat = DiffractionGratingEngine.solve(GratingParams(linesPerMm = 500.0, slitCountN = 10, wavelengthNm = 500.0, diffractionOrder = 2))
    // d = 2 um, sin(theta) = 2 * 0.5 / 2 = 0.5 -> theta = 30 deg, R = m*N = 20
    assertNotNull(grat.orderAngleDeg)
    assertEquals(30.0, grat.orderAngleDeg!!, 1e-5)
    assertEquals(20, grat.resolvingPowerR)
    assertEquals(4, grat.maxVisibleOrder)
  }
}
