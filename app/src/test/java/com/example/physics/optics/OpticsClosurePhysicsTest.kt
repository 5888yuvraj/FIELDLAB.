package com.example.physics.optics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.SpecialFunctions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class OpticsClosurePhysicsTest {

  private val c = PhysicalConstants.SPEED_OF_LIGHT_C
  private val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
  private val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0

  @Test
  fun o1_natureOfLight_fixedWindowMonotonicCyclesAndPlanckRelations() {
    val uv = NatureOfLightEngine.solve(NatureOfLightParams(wavelengthNm = 150.0, intensityWPerM2 = 100.0))
    val vis = NatureOfLightEngine.solve(NatureOfLightParams(wavelengthNm = 550.0, intensityWPerM2 = 100.0))
    val ir = NatureOfLightEngine.solve(NatureOfLightParams(wavelengthNm = 1500.0, intensityWPerM2 = 100.0))

    assertEquals("Ultraviolet (UV)", uv.bandLabel)
    assertEquals("Visible", vis.bandLabel)
    assertEquals("Infrared (IR)", ir.bandLabel)

    assertEquals(1500.0, uv.windowWavelengthNm, 1e-9)
    assertEquals(10.0, uv.visibleCycles, 1e-9)
    assertEquals(1500.0 / 550.0, vis.visibleCycles, 1e-9)
    assertEquals(1.0, ir.visibleCycles, 1e-9)
    assertTrue(uv.visibleCycles > vis.visibleCycles && vis.visibleCycles > ir.visibleCycles)

    val r500 = NatureOfLightEngine.solve(NatureOfLightParams(wavelengthNm = 500.0, intensityWPerM2 = 100.0))
    assertEquals(2.4797, r500.photonEnergyEv, 0.01)
    assertEquals(r500.photonEnergyJ / c, r500.photonMomentumKgMps, 1e-34)
    assertEquals(100.0 / r500.photonEnergyJ, r500.photonFluxPerM2S, r500.photonFluxPerM2S * 1e-9)
  }

  @Test
  fun o2_rectilinearPropagation_shadowUmbraApexAndPinhole() {
    // S < D -> persistent umbra cone on screen
    val shUmbra = RectilinearPropagationEngine.solve(
      RectilinearParams(RectilinearMode.SHADOW, sourceDiameterCm = 4.0, apertureOrObstacleCm = 6.0, sourceToMaskCm = 40.0, maskToScreenCm = 60.0),
    )
    assertTrue(shUmbra.hasUmbraOnScreen)
    assertEquals(9.0, shUmbra.umbraDiameterCm, 1e-9)
    assertEquals(21.0, shUmbra.penumbraDiameterCm, 1e-9)
    assertEquals(101, shUmbra.intensityProfileCm.size)
    assertEquals(-shUmbra.halfSpanCm, shUmbra.intensityProfileCm.first().first, 1e-9)
    assertEquals(shUmbra.halfSpanCm, shUmbra.intensityProfileCm.last().first, 1e-9)

    // S > D beyond umbra apex -> no umbra on screen (antumbra/penumbra only)
    val shNoUmbra = RectilinearPropagationEngine.solve(
      RectilinearParams(RectilinearMode.SHADOW, sourceDiameterCm = 10.0, apertureOrObstacleCm = 4.0, sourceToMaskCm = 20.0, maskToScreenCm = 60.0),
    )
    assertFalse(shNoUmbra.hasUmbraOnScreen)
    assertEquals(0.0, shNoUmbra.umbraDiameterCm, 1e-9)
    assertEquals(46.0, shNoUmbra.penumbraDiameterCm, 1e-9)

    // Pinhole magnification and blur
    val pin = RectilinearPropagationEngine.solve(
      RectilinearParams(RectilinearMode.PINHOLE, sourceDiameterCm = 4.0, apertureOrObstacleCm = 1.0, sourceToMaskCm = 20.0, maskToScreenCm = 40.0),
    )
    assertEquals(-2.0, pin.magnification, 1e-9)
    assertEquals(3.0, pin.geometricBlurCm, 1e-9)
  }

  @Test
  fun o3_o4_speedOfLightAndAreaNormalizedReflection() {
    val speed = SpeedOfLightEngine.solve(SpeedOfLightParams(toothedWheelTeeth = 720, wheelSpeedRevPerS = 12.6, roundTripOneWayKm = 8.63, mediumIndex = 1.5))
    assertEquals(4.0 * 720 * 8630.0 * 12.6, speed.fizeauMeasuredMps, 1e-6)
    assertEquals(c / (4.0 * 720 * 8630.0), speed.fizeauExactRevPerS, 1e-9)
    assertEquals(c / 1.5, speed.mediumSpeedMps, 1.0)
    assertEquals((2.0 * 8630.0 / (c / 1.5)) * 1e6, speed.roundTripTimeUs, 1e-6)
    assertTrue(speed.fizeauSweepCurve.isNotEmpty() && speed.mediumSpeedCurve.isNotEmpty())
    assertTrue(abs(speed.fractionalErrorPercent) < 8.0)

    val mirror = ReflectionTypesEngine.solve(ReflectionTypesParams(incidenceAngleDeg = 40.0, surfaceRoughnessDeg = 0.8))
    val matte = ReflectionTypesEngine.solve(ReflectionTypesParams(incidenceAngleDeg = 40.0, surfaceRoughnessDeg = 35.0))
    assertEquals(1.0, mirror.integratedLobeSum, 1e-6)
    assertEquals(1.0, matte.integratedLobeSum, 1e-6)
    assertEquals(exp(-((0.8 / 10.0).pow(2))), mirror.specularFraction, 1e-9)
    assertEquals(exp(-((35.0 / 10.0).pow(2))), matte.specularFraction, 1e-9)
    assertTrue(mirror.specularFraction > matte.specularFraction)
    assertEquals(40.0, mirror.baseReflection.reflectionAngleDeg, 1e-9)
  }

  @Test
  fun o7_o8_o9_o11_mirrorsBranchesAndMagnification() {
    val rCm = 60.0
    val yCm = 15.0
    val cosAlpha = sqrt(1.0 - (yCm / rCm).pow(2))
    val expectedSag = rCm - sqrt(rCm * rCm - yCm * yCm)
    val expectedMarg = rCm - rCm / (2.0 * cosAlpha)

    val concaveGeo = SphericalMirrorGeometryEngine.solve(SphericalMirrorGeoParams(SphericalMirrorType.CONCAVE, rCm, yCm))
    assertEquals(30.0, concaveGeo.paraxialFocalCm, 1e-9)
    assertEquals(expectedSag, concaveGeo.sagittaCm, 1e-9)
    assertEquals(expectedMarg, concaveGeo.marginalFocusCm, 1e-9)
    assertEquals(30.0 - expectedMarg, concaveGeo.longitudinalErrorCm, 1e-9)

    val convexGeo = SphericalMirrorGeometryEngine.solve(SphericalMirrorGeoParams(SphericalMirrorType.CONVEX, rCm, yCm))
    assertEquals(-30.0, convexGeo.paraxialFocalCm, 1e-9)
    assertEquals(-expectedMarg, convexGeo.marginalFocusCm, 1e-9)

    val clamped = SphericalMirrorGeometryEngine.solve(SphericalMirrorGeoParams(SphericalMirrorType.CONCAVE, 40.0, 38.0))
    assertEquals(40.0 * SphericalMirrorGeometryEngine.MAX_APERTURE_RATIO, clamped.effectiveApertureCm, 1e-9)

    // O8 concave: real, virtual, infinity, and split branches
    val concaveReal = SpecificMirrorFacade.solveConcave(focalM = 0.5, objectDistM = 1.0)
    assertEquals(1.0, concaveReal.mirror.imageDistanceSignedM!!, 1e-6)
    assertEquals(-1.0, concaveReal.mirror.magnification!!, 1e-6)
    assertTrue(concaveReal.diVirtualBranchCm.isNotEmpty() && concaveReal.diVirtualBranchCm.all { it.second < 0.0 })
    assertTrue(concaveReal.diRealBranchCm.isNotEmpty() && concaveReal.diRealBranchCm.all { it.second > 0.0 })

    val concaveVirt = SpecificMirrorFacade.solveConcave(focalM = 0.5, objectDistM = 0.25)
    assertTrue(!concaveVirt.mirror.isReal && concaveVirt.mirror.imageDistanceSignedM!! < 0.0)

    val concaveInf = SpecificMirrorFacade.solveConcave(focalM = 0.5, objectDistM = 0.5)
    assertTrue(concaveInf.mirror.isAtInfinity)

    // O9 convex: exact d_i = -1/3 m, m = +1/3, custom aperture FOV
    val convex = SpecificMirrorFacade.solveConvex(focalM = 0.5, objectDistM = 1.0, apertureDiameterM = 0.80)
    assertEquals(-1.0 / 3.0, convex.mirror.imageDistanceSignedM!!, 1e-6)
    assertEquals(1.0 / 3.0, convex.mirror.magnification!!, 1e-6)
    assertEquals(0.80, convex.mirrorApertureM, 1e-9)
    assertEquals(2.0 * atan(0.40 / 0.5) * 180.0 / PI, convex.fieldOfViewDeg, 1e-6)
    assertTrue(convex.diRealBranchCm.isEmpty() && convex.diVirtualBranchCm.isNotEmpty())

    // O11 magnification: real, virtual, infinity, angular & split branches
    val magReal = MagnificationEngine.solve(MagnificationParams(focalLengthCm = 20.0, objectDistanceCm = 40.0, nearPointCm = 25.0))
    assertEquals(-1.0, magReal.lateralMagnification!!, 1e-6)
    assertEquals(-1.0, magReal.longitudinalMagnification!!, 1e-6)
    assertEquals(25.0 / 20.0, magReal.angularMagnificationRelaxed, 1e-9)
    assertEquals(1.0 + 25.0 / 20.0, magReal.angularMagnificationNearPoint, 1e-9)
    assertTrue(magReal.virtualBranchCurve.all { it.second > 0.0 })
    assertTrue(magReal.realBranchCurve.all { it.second < 0.0 })

    val magVirt = MagnificationEngine.solve(MagnificationParams(focalLengthCm = 20.0, objectDistanceCm = 10.0))
    assertTrue(magVirt.imageDistanceCm!! < 0.0 && magVirt.lateralMagnification!! > 1.0)

    val magInf = MagnificationEngine.solve(MagnificationParams(focalLengthCm = 20.0, objectDistanceCm = 20.0))
    assertNull(magInf.imageDistanceCm)
    assertNull(magInf.lateralMagnification)
  }

  @Test
  fun o12_o13_o20_o27_o32_refractionTirDispersionMieAberrationsRefractors() {
    // O12 ordinary refraction Fermat minimum
    val fermat = RefractionBoundaryEngine.solve(FermatRefractionParams(n1 = 1.0, n2 = 1.5, incidenceAngleDeg = 40.0))
    assertFalse(fermat.isTotalInternalReflection)
    assertNotNull(fermat.optimalInterceptNorm)
    val minSample = fermat.oplCurve.minBy { it.second }
    assertEquals(minSample.first, fermat.optimalInterceptNorm!!, 0.03)

    // O12 normal incidence
    val normal = RefractionBoundaryEngine.solve(FermatRefractionParams(n1 = 1.0, n2 = 1.5, incidenceAngleDeg = 0.0))
    assertFalse(normal.isTotalInternalReflection)
    assertEquals(0.0, normal.optimalInterceptNorm!!, 1e-6)

    // O12 total internal reflection (no fake OPL curve)
    val tir = RefractionBoundaryEngine.solve(FermatRefractionParams(n1 = 1.52, n2 = 1.0, incidenceAngleDeg = 55.0))
    assertTrue(tir.isTotalInternalReflection)
    assertEquals(asin(1.0 / 1.52) * 180.0 / PI, tir.criticalAngleDeg!!, 1e-4)
    assertNull(tir.optimalInterceptNorm)
    assertNull(tir.minimumOplUnits)
    assertTrue(tir.oplCurve.isEmpty())

    // O13 exact Cauchy
    val bk7 = RefractiveIndexEngine.solve(RefractiveIndexParams(OpticalIndexMedium.CROWN_GLASS, OpticalIndexMedium.WATER, wavelengthNm = 589.0))
    val expectedBk7 = OpticalIndexMedium.CROWN_GLASS.a + OpticalIndexMedium.CROWN_GLASS.bUm2 / (0.589 * 0.589)
    val expectedWater = OpticalIndexMedium.WATER.a + OpticalIndexMedium.WATER.bUm2 / (0.589 * 0.589)
    assertEquals(expectedBk7, bk7.absoluteIndex, 1e-9)
    assertEquals(expectedBk7 / expectedWater, bk7.relativeIndex, 1e-9)
    assertEquals(589.0 / expectedBk7, bk7.wavelengthInMediumNm, 1e-9)
    assertEquals(c / expectedBk7, bk7.phaseSpeedMps, 1.0)

    // O20: Rayleigh limit matches exact Mie solver for small x.
    val small = OpticalScatteringEngine.solve(OpticalScatteringParams(particleRadiusNm = 8.0, wavelengthNm = 600.0, relativeIndex = 1.5))
    assertTrue(small.sizeParameterX < 0.1)
    assertEquals(small.qRayleigh, small.qScaExactMie, small.qRayleigh * 0.03)
    val blue = OpticalScatteringEngine.solve(OpticalScatteringParams(particleRadiusNm = 15.0, wavelengthNm = 420.0, relativeIndex = 1.5))
    val red = OpticalScatteringEngine.solve(OpticalScatteringParams(particleRadiusNm = 15.0, wavelengthNm = 680.0, relativeIndex = 1.5))
    assertTrue(blue.qScaExactMie > red.qScaExactMie * 4.0)

    // O27 lens aberrations: glass preset updates n_d and chromatic/Petzval/combined spot
    val abBk7 = LensAberrationsEngine.solve(LensAberrationsParams(focalLengthCm = 12.0, apertureMm = 36.0, fieldHeightMm = 10.0, glass = PrismGlassPreset.CROWN_BK7))
    val abSf10 = LensAberrationsEngine.solve(LensAberrationsParams(focalLengthCm = 12.0, apertureMm = 36.0, fieldHeightMm = 10.0, glass = PrismGlassPreset.FLINT_SF10))
    assertEquals(PrismDispersionEngine.refractiveIndexAt(PrismGlassPreset.CROWN_BK7, 587.6), abBk7.indexNd, 1e-9)
    assertTrue(abSf10.indexNd > abBk7.indexNd)
    assertTrue(abSf10.chromatic.longitudinalSpreadMm > abBk7.chromatic.longitudinalSpreadMm)
    assertTrue(abBk7.spherical.longitudinalSaMm > 0.0 && abBk7.petzvalSagMm < 0.0)
    assertEquals(21, abBk7.sphericalBlurVsApertureUm.size)
    assertTrue(abBk7.combinedSpotUm > abBk7.chromatic.transverseBlurMm * 1000.0)

    // O32 refractors: Keplerian vs Galilean, aperture D updates exit pupil & Rayleigh limit
    val kep90 = RefractingTelescopeEngine.solve(RefractingTelescopeParams(RefractorType.KEPLERIAN, 800.0, 20.0, 90.0))
    val kep180 = RefractingTelescopeEngine.solve(RefractingTelescopeParams(RefractorType.KEPLERIAN, 800.0, 20.0, 180.0))
    val gal = RefractingTelescopeEngine.solve(RefractingTelescopeParams(RefractorType.GALILEAN, 800.0, 20.0, 90.0))
    assertEquals(-40.0, kep90.angularMagnification, 1e-6)
    assertEquals(+40.0, gal.angularMagnification, 1e-6)
    assertEquals(820.0, kep90.tubeLengthMm, 1e-6)
    assertEquals(780.0, gal.tubeLengthMm, 1e-6)
    assertEquals(90.0 / 40.0, kep90.exitPupilMm, 1e-6)
    assertEquals(90.0 / 40.0, gal.exitPupilMm, 1e-6)
    assertEquals(180.0 / 40.0, kep180.exitPupilMm, 1e-6)
    assertTrue(kep180.baseKeplerian.rayleighLimitArcsec < kep90.baseKeplerian.rayleighLimitArcsec)
    assertTrue(gal.isErect && !kep90.isErect)
    assertTrue(kep90.signedMagCurve.all { it.second < 0.0 } && gal.signedMagCurve.all { it.second > 0.0 })
  }

  @Test
  fun o41_o48_o51_o52_interferenceAndDiffractionMatchTheory() {
    // O41 equal & unequal intensity visibility
    val cons = InterferenceSuperpositionEngine.solve(InterferenceParams(1.0, 1.0, 0.0))
    val dest = InterferenceSuperpositionEngine.solve(InterferenceParams(1.0, 1.0, 180.0))
    assertEquals(4.0, cons.iResultant, 1e-6)
    assertEquals(0.0, dest.iResultant, 1e-6)
    assertEquals(1.0, cons.visibility, 1e-6)
    val unequal = InterferenceSuperpositionEngine.solve(InterferenceParams(1.0, 4.0, 0.0))
    assertEquals(2.0 * sqrt(4.0) / 5.0, unequal.visibility, 1e-9)

    // O48 domain-aligned Fresnel near-field vs Fraunhofer far-field
    val near = DiffractionApertureEngine.solve(DiffractionApertureParams(apertureWidthMm = 1.0, wavelengthNm = 550.0, screenDistanceM = 0.2))
    assertTrue(near.isNearFieldActive)
    assertTrue(near.fresnel.fresnelNumber > 1.0)
    val far = DiffractionApertureEngine.solve(DiffractionApertureParams(apertureWidthMm = 0.2, wavelengthNm = 550.0, screenDistanceM = 4.0))
    assertFalse(far.isNearFieldActive)
    assertTrue(far.fresnel.fresnelNumber < 0.1)
    assertEquals(0.2, far.effectiveApertureMm, 1e-9)
    val clamped = DiffractionApertureEngine.solve(DiffractionApertureParams(apertureWidthMm = 0.05, wavelengthNm = 550.0, screenDistanceM = 0.05))
    assertEquals(DiffractionApertureEngine.MIN_APERTURE_MM, clamped.effectiveApertureMm, 1e-9)
    assertEquals(DiffractionApertureEngine.MIN_DISTANCE_M, clamped.effectiveDistanceM, 1e-9)

    // O51 single-slit physical angular window & narrowing with larger slit
    val narrowSlit = SingleSlitDiffractionEngine.solve(SingleSlitParams(0.08, 550.0, 1.5))
    val wideSlit = SingleSlitDiffractionEngine.solve(SingleSlitParams(0.24, 550.0, 1.5))
    assertEquals(asin((550e-9) / (0.08e-3)) * 180.0 / PI, narrowSlit.firstMinAngleDeg, 1e-6)
    assertEquals(2.0 * 1.5 * (550e-9 / 0.08e-3) * 1000.0, narrowSlit.centralWidthMm, 1e-6)
    assertEquals(0.0472, narrowSlit.firstSecondaryRatio, 0.002)
    assertTrue(wideSlit.firstMinAngleDeg < narrowSlit.firstMinAngleDeg)
    assertEquals(-SingleSlitDiffractionEngine.ANGULAR_WINDOW_DEG, narrowSlit.profile.first().first, 1e-9)
    assertEquals(SingleSlitDiffractionEngine.ANGULAR_WINDOW_DEG, narrowSlit.profile.last().first, 1e-9)

    // O52 double slit missing order
    val dbl = DoubleSlitDiffractionEngine.solve(DoubleSlitDiffParams(slitWidthMm = 0.08, slitSeparationMm = 0.24))
    assertTrue(dbl.missingOrderLabel.contains("±3"))
  }

  @Test
  fun o56_o57_o58_o62_polarizationMalusBrewsterStokes() {
    // O56 all 4 states with consistent analyzer angle
    val unpol = PolarizationStateEngine.solve(PolarizationKind.UNPOLARIZED, analyzerAngleDeg = 60.0)
    assertEquals(0.0, unpol.degreeOfPolarization, 1e-9)
    assertEquals(0.5, unpol.polarizerTransmission, 1e-9)
    assertTrue(unpol.locusPoints.isEmpty())

    val lin = PolarizationStateEngine.solve(PolarizationKind.LINEAR, analyzerAngleDeg = 60.0)
    assertEquals(1.0, lin.s1, 1e-9)
    assertEquals(cos(60.0 * PI / 180.0).pow(2), lin.polarizerTransmission, 1e-9)

    val circ56 = PolarizationStateEngine.solve(PolarizationKind.CIRCULAR, analyzerAngleDeg = 60.0)
    assertEquals(1.0, circ56.s3, 1e-9)
    assertEquals(0.5, circ56.polarizerTransmission, 1e-9)

    val ell = PolarizationStateEngine.solve(PolarizationKind.ELLIPTICAL, analyzerAngleDeg = 35.0)
    val ex = 1.0
    val ey = PolarizationStateEngine.ELLIPSE_EY
    val d = PolarizationStateEngine.ELLIPSE_DELTA_RAD
    val s0 = ex * ex + ey * ey
    val s1 = (ex * ex - ey * ey) / s0
    val s2 = (2.0 * ex * ey * cos(d)) / s0
    val s3 = (2.0 * ex * ey * sin(d)) / s0
    assertEquals(s1, ell.s1, 1e-9)
    assertEquals(s2, ell.s2, 1e-9)
    assertEquals(s3, ell.s3, 1e-9)
    val aRad = 35.0 * PI / 180.0
    assertEquals(0.5 * (1.0 + s1 * cos(2.0 * aRad) + s2 * sin(2.0 * aRad)), ell.polarizerTransmission, 1e-9)

    // O57 Malus
    val crossed = MalusLawEngine.solve(MalusParams(analyzerAngleDeg = 90.0, useMiddlePolarizer = false))
    assertEquals(0.0, crossed.transmittedFraction, 1e-9)
    val threeSheet = MalusLawEngine.solve(MalusParams(analyzerAngleDeg = 90.0, useMiddlePolarizer = true, middleAngleDeg = 45.0))
    assertEquals(0.25, threeSheet.transmittedFraction, 1e-9)

    // O58 Brewster
    val tb = atan(1.52) * 180.0 / PI
    val brew = BrewstersLawEngine.solve(BrewsterParams(1.0, 1.52, tb))
    assertEquals(0.0, brew.rP, 1e-6)
    assertEquals(1.0, brew.dolpReflected, 1e-3)

    // O62 circular/elliptical
    val circ = EllipticalPolarizationEngine.solve(EllipticalPolParams(1.0, 1.0, 90.0))
    assertEquals("Circular (LH)", circ.stateLabel)
    assertEquals(1.0, circ.s1Norm.pow(2) + circ.s2Norm.pow(2) + circ.s3Norm.pow(2), 1e-9)
  }

  @Test
  fun o63_o64_o65_o66_o85_o86_advancedOpticsAndBesselStability() {
    // O63 EM wave in vacuum and medium n = 1.5
    val emVac = EmNatureOfLightEngine.solve(EmLightParams(eFieldVPerM = 300.0, mediumIndex = 1.0))
    assertEquals(sqrt(mu0 / eps0), emVac.waveImpedanceOhm, 0.1)
    assertEquals(2.0 * emVac.radiationPressurePaAbs, emVac.radiationPressurePaRefl, 1e-18)

    val emMed = EmNatureOfLightEngine.solve(EmLightParams(eFieldVPerM = 300.0, mediumIndex = 1.5))
    val vMed = c / 1.5
    assertEquals(vMed, emMed.mediumSpeedMps, 1.0)
    assertEquals((300.0 / vMed) * 1e9, emMed.bFieldNT, 1e-6)
    val expectedS = 0.5 * c * 1.5 * eps0 * 300.0 * 300.0
    assertEquals(expectedS, emMed.poyntingIrWPerM2, 1e-6)
    assertEquals(expectedS / vMed, emMed.radiationPressurePaAbs, 1e-15)

    // O64/O65 Sellmeier SF11 & curves
    val dispSf11 = DispersionRelationsEngine.solve(DispersiveGlass.SF11, 589.0)
    val wlUm = 0.589
    val l2 = wlUm * wlUm
    val g = DispersiveGlass.SF11
    val expectedN = sqrt(1.0 + g.b1 * l2 / (l2 - g.c1Um2) + g.b2 * l2 / (l2 - g.c2Um2) + g.b3 * l2 / (l2 - g.c3Um2))
    assertEquals(expectedN, dispSf11.indexN, 1e-9)
    assertTrue(dispSf11.dnDLambdaPerUm < 0.0)
    assertTrue(dispSf11.groupIndexNg > dispSf11.indexN)
    assertTrue(dispSf11.groupVelocityRatioC < dispSf11.phaseVelocityRatioC)
    assertEquals(dispSf11.indexCurve.size, dispSf11.phaseVelocityCurve.size)
    assertEquals(dispSf11.indexCurve.size, dispSf11.groupVelocityCurve.size)
    assertTrue(dispSf11.groupVelocityCurve.all { it.second.isFinite() && it.second > 0.0 && it.second < 1.0 })

    // O66 Bessel J1 stability across series / Miller / Hankel boundaries & high arguments
    val testXs = listOf(0.0, 7.9, 8.1, 14.0, 24.9, 25.1, 28.0, 40.0, 54.8)
    assertEquals(1.0, OpticalCoherenceEngine.signedJinc(0.0), 1e-9)
    assertEquals(0.0, RayleighCriterionEngine.besselJ1(0.0), 1e-12)
    testXs.drop(1).forEach { x ->
      val j = SpecialFunctions.besselJ1(x)
      assertEquals(j, RayleighCriterionEngine.besselJ1(x), 1e-15)
      assertTrue("J1($x) not finite", j.isFinite())
      assertEquals((2.0 * j) / x, OpticalCoherenceEngine.signedJinc(x), 1e-15)
      // Verify Bessel's differential equation: x² J1'' + x J1' + (x² - 1) J1 = 0
      val h = 1e-4
      val jp = (SpecialFunctions.besselJ1(x + h) - SpecialFunctions.besselJ1(x - h)) / (2.0 * h)
      val jpp = (SpecialFunctions.besselJ1(x + h) - 2.0 * j + SpecialFunctions.besselJ1(x - h)) / (h * h)
      val residual = abs(x * x * jpp + x * jp + (x * x - 1.0) * j) / (x * x)
      assertTrue("Bessel ODE residual too large at x=$x: $residual", residual < 1e-4)
    }
    // Continuity across piecewise transitions x = 8 and x = 25
    assertEquals(SpecialFunctions.besselJ1(7.9999), SpecialFunctions.besselJ1(8.0001), 1e-3)
    assertEquals(SpecialFunctions.besselJ1(24.9999), SpecialFunctions.besselJ1(25.0001), 1e-3)

    // O66 coherence first zero and temporal preset dependence
    val cohLaser = OpticalCoherenceEngine.solve(OpticalCoherenceParams(LightSourcePreset.HE_NE_LASER, 0.8, 1.0, 0.05))
    val cohWhite = OpticalCoherenceEngine.solve(OpticalCoherenceParams(LightSourcePreset.WHITE_LAMP, 0.8, 1.0, 0.05))
    assertTrue(cohLaser.temporal.coherenceLengthUm > cohWhite.temporal.coherenceLengthUm)
    assertTrue(cohLaser.temporalCurveUm.isNotEmpty() && cohWhite.temporalCurveUm.isNotEmpty())
    val wCoh = cohLaser.spatialCoherenceWidthMm
    val cohAtZero = OpticalCoherenceEngine.solve(OpticalCoherenceParams(LightSourcePreset.HE_NE_LASER, 0.8, 1.0, wCoh))
    assertTrue("Expected |gamma12| near 0 at d = w_coh, got ${cohAtZero.spatialGamma12}", cohAtZero.spatialGamma12 < 0.02)

    // O85 photonic crystal stop-band exact width
    val pc = PhotonicCrystalEngine.solve(PhotonicCrystalParams(nLow = 1.46, nHigh = 2.15, centerWavelengthNm = 600.0, periods = 8))
    val expectedGap = (4.0 / PI) * asin((2.15 - 1.46) / (2.15 + 1.46))
    assertEquals(expectedGap, pc.fractionalGapWidth, 1e-9)
    assertTrue("Expected strong Bragg stop-band reflectance, got ${pc.peakReflectance}", pc.peakReflectance > 0.95)

    // O86 metamaterials: DNG, ENG, DPS regimes & homogenization validity
    val mmDng = MetamaterialsLabEngine.solve(MetamaterialsLabParams(frequencyRatioWp = 0.55, incidentAngleDeg = 35.0))!!
    assertTrue(mmDng.response.refractiveIndex.re < 0.0)
    assertTrue(mmDng.response.wavevectorPoyntingAlignment < 0)
    assertTrue(mmDng.snell.isNegativeRefraction)
    assertTrue(mmDng.homogenization.isHomogenizationValid)

    val mmEng = MetamaterialsLabEngine.solve(MetamaterialsLabParams(frequencyRatioWp = 0.85, incidentAngleDeg = 35.0))!!
    assertEquals("ENG", mmEng.response.quadrant.name)

    val mmDps = MetamaterialsLabEngine.solve(MetamaterialsLabParams(frequencyRatioWp = 1.25, incidentAngleDeg = 35.0))!!
    assertEquals("DPS", mmDps.response.quadrant.name)
    assertFalse(mmDps.snell.isNegativeRefraction)
  }
}
