package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln

class WaveIntensityEngineTest {

  @Test
  fun intensityDefinitionAndEnergyTransferAreDimensionallyConsistent() {
    val i = WaveIntensityEngine.intensityFromPowerAndArea(powerWatts = 120.0, areaM2 = 4.0)
    assertNotNull(i)
    assertEquals(30.0, i!!, 1e-12)

    val energy = WaveIntensityEngine.energyTransferredJ(
      intensityWPerM2 = i,
      areaM2 = 2.5,
      durationSeconds = 6.0,
    )
    assertEquals(450.0, energy, 1e-12)

    // Explicit W25 line-power separation: requires explicit positive area
    assertNull(WaveIntensityEngine.intensityFromLinePowerWithExplicitArea(0.16, 0.0))
    assertEquals(160.0, WaveIntensityEngine.intensityFromLinePowerWithExplicitArea(0.16, 0.001)!!, 1e-9)
  }

  @Test
  fun planeWaveIntensityMatchesEnergyDensityTimesSpeedAndScalesWithSquareOfAAndF() {
    val params = WaveIntensityParameters(
      spreadingModel = WaveSpreadingModel.PLANE,
      mediumDensityKgPerM3 = 1.21,
      waveSpeedMPerS = 343.0,
      amplitudeM = 1.0e-5,
      frequencyHz = 500.0,
      planeAreaM2 = 4.0,
    )
    val engine = WaveIntensityEngine(params)

    val omega = 2.0 * PI * 500.0
    val expectedU = 0.5 * 1.21 * omega * omega * (1.0e-5 * 1.0e-5)
    val expectedI = expectedU * 343.0

    assertEquals(expectedU, params.planeWaveEnergyDensityJPerM3, 1e-12)
    assertEquals(expectedI, params.planeWaveAverageIntensityWPerM2, 1e-12)
    assertEquals(expectedU, WaveIntensityEngine.energyDensityFromIntensity(expectedI, 343.0)!!, 1e-12)
    assertEquals(expectedI * 4.0, params.planeWavePowerAcrossAreaWatts, 1e-12)

    val doubleAmp = engine.comparePlaneWaveScaling(amplitudeFactor = 2.0, frequencyFactor = 1.0)
    assertEquals(4.0, doubleAmp.intensityMultiplier, 1e-12)
    assertEquals(300.0, doubleAmp.percentageChange, 1e-12)

    val doubleFreq = engine.comparePlaneWaveScaling(amplitudeFactor = 1.0, frequencyFactor = 2.0)
    assertEquals(4.0, doubleFreq.intensityMultiplier, 1e-12)
    assertEquals(300.0, doubleFreq.percentageChange, 1e-12)

    val doubleBoth = engine.comparePlaneWaveScaling(amplitudeFactor = 2.0, frequencyFactor = 2.0)
    assertEquals(16.0, doubleBoth.intensityMultiplier, 1e-12)
    assertEquals(1500.0, doubleBoth.percentageChange, 1e-12)
  }

  @Test
  fun sphericalSpreadingFollowsInverseSquareLaw() {
    val engine = WaveIntensityEngine(
      WaveIntensityParameters(
        sourcePowerWatts = 100.0,
        spreadingModel = WaveSpreadingModel.SPHERICAL,
        intensityAttenuationPerM = 0.0,
        waveSpeedMPerS = 340.0,
      ),
    )

    val at2 = engine.evaluateAt(2.0)
    val at4 = engine.evaluateAt(4.0)
    assertTrue(at2.isDefined && at4.isDefined)
    assertEquals(100.0 / (4.0 * PI * 4.0), at2.netAverageIntensityWPerM2!!, 1e-12)
    assertEquals(100.0 / (4.0 * PI * 16.0), at4.netAverageIntensityWPerM2!!, 1e-12)

    val cmp = engine.compareDistances(2.0, 4.0)
    assertEquals(2.0, cmp.distanceRatio!!, 1e-12)
    assertEquals(0.25, cmp.intensityRatio!!, 1e-12)
    assertEquals(-75.0, cmp.percentageChange!!, 1e-12)
  }

  @Test
  fun cylindricalSpreadingFollowsInverseDistanceLawAndPlaneWaveIsConstantWhenLossless() {
    val cyl = WaveIntensityEngine(
      WaveIntensityParameters(
        sourcePowerWatts = 80.0,
        spreadingModel = WaveSpreadingModel.CYLINDRICAL,
        cylinderAxialLengthM = 2.0,
        intensityAttenuationPerM = 0.0,
      ),
    )
    val cylCmp = cyl.compareDistances(2.0, 6.0)
    assertEquals(80.0 / (2.0 * PI * 2.0 * 2.0), cylCmp.first.netAverageIntensityWPerM2!!, 1e-12)
    assertEquals(1.0 / 3.0, cylCmp.intensityRatio!!, 1e-12)
    assertEquals(-200.0 / 3.0, cylCmp.percentageChange!!, 1e-9)

    val plane = WaveIntensityEngine(
      WaveIntensityParameters(
        sourcePowerWatts = 100.0,
        spreadingModel = WaveSpreadingModel.PLANE,
        planeAreaM2 = 5.0,
        intensityAttenuationPerM = 0.0,
      ),
    )
    val planeCmp = plane.compareDistances(1.0, 12.0)
    assertEquals(20.0, planeCmp.first.netAverageIntensityWPerM2!!, 1e-12)
    assertEquals(20.0, planeCmp.second.netAverageIntensityWPerM2!!, 1e-12)
    assertEquals(1.0, planeCmp.intensityRatio!!, 1e-12)
    assertEquals(0.0, planeCmp.percentageChange!!, 1e-12)
  }

  @Test
  fun attenuationMatchesBeerLambertConventionAndUnitConversions() {
    val alphaI = 0.2
    val params = WaveIntensityParameters(
      sourcePowerWatts = 100.0,
      spreadingModel = WaveSpreadingModel.PLANE,
      planeAreaM2 = 2.0,
      intensityAttenuationPerM = alphaI,
    )
    assertEquals(0.1, params.amplitudeAttenuationNpPerM, 1e-12)
    assertEquals(10.0 / ln(10.0) * alphaI, params.attenuationDbPerM, 1e-12)

    val engine = WaveIntensityEngine(params)
    val at0 = engine.evaluateAt(0.0)
    val at5 = engine.evaluateAt(5.0)
    assertEquals(50.0, at0.netAverageIntensityWPerM2!!, 1e-12)
    assertEquals(50.0 * exp(-1.0), at5.netAverageIntensityWPerM2!!, 1e-12)
    assertEquals(exp(-1.0), engine.compareDistances(0.0, 5.0).relativeAttenuationFactor, 1e-12)

    val pct = WaveIntensityEngine.percentageChange(50.0, 50.0 * exp(-1.0))!!
    assertEquals((exp(-1.0) - 1.0) * 100.0, pct, 1e-10)
  }

  @Test
  fun standingWaveHasZeroNetOutwardIntensityDespiteNonzeroEnergyDensity() {
    val params = WaveIntensityParameters.standingWaveZeroNet()
    val engine = WaveIntensityEngine(params)
    val pt = engine.evaluateAt(3.0)

    assertTrue(pt.isDefined)
    assertEquals(0.0, pt.netAverageIntensityWPerM2!!, 0.0)
    assertEquals(0.0, params.planeWaveAverageIntensityWPerM2, 0.0)
    assertEquals(0.0, pt.energyTransferredJ!!, 0.0)
    assertTrue(params.planeWaveEnergyDensityJPerM3 > 0.0)
    assertNotNull(pt.diagnosticNote)
  }

  @Test
  fun zeroAndInvalidInputsAreHandledSafelyWithoutSingularities() {
    val spherical = WaveIntensityEngine(WaveIntensityParameters.sphericalPointSource())
    val origin = spherical.evaluateAt(0.0)
    assertFalse(origin.isDefined)
    assertNull(origin.geometricAreaM2)
    assertNull(origin.losslessIntensityWPerM2)
    assertNull(origin.netAverageIntensityWPerM2)
    assertNull(origin.energyTransferredJ)

    val cyl = WaveIntensityEngine(WaveIntensityParameters.cylindricalLineSource())
    assertFalse(cyl.evaluateAt(0.0).isDefined)

    assertNull(WaveIntensityEngine.intensityFromPowerAndArea(10.0, 0.0))
    assertNull(WaveIntensityEngine.intensityFromPowerAndArea(10.0, -2.0))
    assertNull(WaveIntensityEngine.energyDensityFromIntensity(10.0, 0.0))
    assertNull(WaveIntensityEngine.percentageChange(0.0, 5.0))

    val zeroPower = WaveIntensityEngine(WaveIntensityParameters(sourcePowerWatts = 0.0, amplitudeM = 0.0, frequencyHz = 0.0))
    val zp = zeroPower.evaluateAt(2.0)
    assertTrue(zp.isDefined)
    assertEquals(0.0, zp.netAverageIntensityWPerM2!!, 0.0)
    assertEquals(0.0, zp.energyTransferredJ!!, 0.0)
    assertNull(zeroPower.compareDistances(2.0, 4.0).intensityRatio)
    assertNull(zeroPower.parameters.wavelengthM)

    var threw = false
    try {
      WaveIntensityParameters(sourcePowerWatts = -1.0)
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue(threw)
  }
}
