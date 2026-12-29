package com.example.physics.optics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class Batch47OpticsPhysicsTest {

  @Test
  fun fresnelAndFraunhofer_computeZonesValidityAndProfiles() {
    val nearField = FresnelDiffractionEngine.solve(
      FresnelParams(apertureWidthMm = 2.0, wavelengthNm = 500.0, screenDistanceM = 0.25),
    )
    // N_F = (1e-3)^2 / (5e-7 * 0.25) = 8.0
    assertEquals(8.0, nearField.fresnelNumber, 1e-4)
    assertTrue(nearField.firstZoneRadiusMm > 0.0)
    assertEquals("Near-field (Fresnel)", nearField.regimeLabel)
    assertEquals(101, nearField.radialProfile.size)

    val oddZone = FresnelDiffractionEngine.solve(
      FresnelParams(apertureWidthMm = 1.0, wavelengthNm = 500.0, screenDistanceM = 0.50),
    )
    // N_F = (0.5e-3)^2 / (5e-7 * 0.5) = 1.0 -> on-axis = 4 * sin^2(pi/2) = 4.0
    assertEquals(1.0, oddZone.fresnelNumber, 1e-4)
    assertEquals(4.0, oddZone.onAxisRelativeIntensity, 1e-3)

    val fraun = FraunhoferDiffractionEngine.solve(
      FraunhoferParams(apertureWidthMm = 0.10, wavelengthNm = 500.0, screenDistanceM = 1.0),
    )
    // z_F = 2 * (1e-4)^2 / 5e-7 = 0.04 m
    assertEquals(0.04, fraun.fraunhoferMinDistanceM, 1e-4)
    assertTrue(fraun.isValidFarField)
    // Central max width = 2 * 1.0 * (5e-7 / 1e-4) * 1000 = 10 mm
    assertEquals(10.0, fraun.centralMaxWidthMm, 1e-3)
    assertEquals(201, fraun.intensityProfile.size)
  }

  @Test
  fun resolvingPowerAndRayleigh_matchExactInstrumentLimitsAndAiryDip() {
    val scope = ResolvingPowerEngine.solve(
      ResolvingPowerParams(InstrumentKind.TELESCOPE, apertureOrNa = 100.0, wavelengthNm = 550.0),
    )
    assertEquals("arcsec", scope.limitUnit)
    assertTrue(scope.limitValue in 1.3..1.5)

    val micro = ResolvingPowerEngine.solve(
      ResolvingPowerParams(InstrumentKind.MICROSCOPE, apertureOrNa = 1.0, wavelengthNm = 550.0),
    )
    assertEquals("µm", micro.limitUnit)
    assertEquals(0.61 * 0.55, micro.limitValue, 1e-3)

    val grat = ResolvingPowerEngine.solve(
      ResolvingPowerParams(InstrumentKind.GRATING, gratingOrderTimesN = 1000, wavelengthNm = 500.0),
    )
    assertEquals(1000.0, grat.resolvingPower, 1e-4)
    assertEquals(0.50, grat.limitValue, 1e-4)

    val atRayleigh = RayleighCriterionEngine.solve(RayleighParams(separationRatioToRayleigh = 1.0))
    assertEquals(ResolutionVerdict.JUST_RESOLVED, atRayleigh.verdict)
    // Canonical Rayleigh saddle dip is ~73.5% of peak irradiance.
    assertEquals(0.735, atRayleigh.centralDipRatio, 0.03)

    val sparrow = RayleighCriterionEngine.solve(RayleighParams(separationRatioToRayleigh = 0.78))
    assertEquals(ResolutionVerdict.SPARROW_LIMIT, sparrow.verdict)
    val unresolved = RayleighCriterionEngine.solve(RayleighParams(separationRatioToRayleigh = 0.50))
    assertEquals(ResolutionVerdict.UNRESOLVED, unresolved.verdict)
  }

  @Test
  fun anisotropicAndChiralEngines_verifyWaveplatesWalkOffAndBiotLaw() {
    val calcite = BirefringenceEngine.solve(
      BirefringenceParams(crystal = CrystalPreset.CALCITE, thicknessUm = 20.0, wavelengthNm = 589.0),
    )
    assertFalse(calcite.isPositiveUniaxial)
    assertEquals(0.589 / (4.0 * 0.172), calcite.quarterWaveThicknessUm, 1e-3)
    assertEquals(calcite.quarterWaveThicknessUm * 2.0, calcite.halfWaveThicknessUm, 1e-3)

    val quartz = BirefringenceEngine.solve(
      BirefringenceParams(crystal = CrystalPreset.QUARTZ, thicknessUm = 20.0, wavelengthNm = 589.0),
    )
    assertTrue(quartz.isPositiveUniaxial)

    val split = DoubleRefractionEngine.solve(
      DoubleRefractionParams(CrystalPreset.CALCITE, incidenceAngleDeg = 35.0, slabThicknessMm = 12.0, opticAxisAngleDeg = 45.0),
    )
    assertTrue(split.angularSeparationDeg > 0.5)
    assertTrue(split.exitLateralSplitMm > 0.1)
    assertTrue(kotlin.math.abs(split.walkOffAngleDeg) > 1.0)

    val biot = OpticalActivityEngine.solve(
      OpticalActivityParams(
        substance = ChiralPreset.SUCROSE,
        pathLengthDm = 2.0,
        concentrationGPerMl = 0.25,
        wavelengthNm = 589.0,
        analyzerAngleDeg = 33.25,
      ),
    )
    // α = 66.5 * 1.0 * 2.0 * 0.25 = +33.25°
    assertEquals(33.25, biot.rotationAngleDeg, 1e-3)
    assertTrue(biot.isDextrorotatory)
    assertEquals(1.0, biot.transmittedFraction, 1e-3)

    val biotBlue = OpticalActivityEngine.solve(
      OpticalActivityParams(ChiralPreset.SUCROSE, pathLengthDm = 2.0, concentrationGPerMl = 0.25, wavelengthNm = 440.0),
    )
    assertTrue(biotBlue.ordFactor > 1.7)
    assertTrue(biotBlue.rotationAngleDeg > biot.rotationAngleDeg)
  }

  @Test
  fun laserResonatorGaussianAndDivergence_matchCanonicalEquations() {
    val confocal = LaserResonatorEngine.solve(
      LaserResonatorParams(cavityLengthCm = 100.0, radius1Cm = 100.0, radius2Cm = 100.0, mirrorReflectivity = 0.96),
    )
    assertTrue(confocal.isStable)
    assertEquals(0.0, confocal.g1, 1e-6)
    assertEquals(0.0, confocal.g2, 1e-6)
    assertEquals("Confocal", confocal.cavityTypeLabel)
    assertEquals(149.896, confocal.freeSpectralRangeMhz, 0.05)
    assertTrue(confocal.finesse > 70.0)

    val unstable = LaserResonatorEngine.solve(
      LaserResonatorParams(cavityLengthCm = 200.0, radius1Cm = 50.0, radius2Cm = 50.0),
    )
    assertFalse(unstable.isStable)
    assertTrue(unstable.gProduct > 1.0)
    assertEquals("Unstable", unstable.cavityTypeLabel)

    val base = GaussianBeamEngine.solve(GaussianBeamParams(waistRadiusMm = 0.5, wavelengthNm = 632.8, probePositionM = 0.0))
    val atZr = GaussianBeamEngine.solve(
      GaussianBeamParams(waistRadiusMm = 0.5, wavelengthNm = 632.8, probePositionM = base.rayleighRangeM),
    )
    assertEquals(0.5 * sqrt(2.0), atZr.beamRadiusAtZMm, 1e-3)
    assertEquals(45.0, atZr.gouyPhaseDeg, 1e-2)
    assertNotNull(atZr.wavefrontCurvatureM)
    assertEquals(2.0 * base.rayleighRangeM, atZr.wavefrontCurvatureM!!, 1e-3)

    val idealDiv = BeamDivergenceEngine.solve(BeamDivergenceParams(waistRadiusMm = 0.5, wavelengthNm = 532.0, mSquared = 1.0, targetRangeM = 100.0))
    val multiMode = BeamDivergenceEngine.solve(BeamDivergenceParams(waistRadiusMm = 0.5, wavelengthNm = 532.0, mSquared = 2.0, targetRangeM = 100.0))
    assertEquals(idealDiv.halfAngleMrad * 2.0, multiMode.halfAngleMrad, 1e-4)
    assertEquals(idealDiv.bppMmMrad * 2.0, multiMode.bppMmMrad, 1e-4)
  }
}
