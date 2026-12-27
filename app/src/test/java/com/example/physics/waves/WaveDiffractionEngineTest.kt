package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.asin

class WaveDiffractionEngineTest {

  @Test
  fun sincAndZeroAngleLimitAreSingularityFreeAndExact() {
    assertEquals(1.0, WaveDiffractionEngine.sinc(0.0), 1e-15)
    assertEquals(1.0, WaveDiffractionEngine.sinc(1e-7), 1e-12)
    assertEquals(0.0, WaveDiffractionEngine.sinc(PI), 1e-12)

    val engine = WaveDiffractionEngine(WaveDiffractionParameters.comparableSlit())
    assertEquals(1.0, engine.normalizedIntensityAtAngle(0.0), 1e-12)
    assertEquals(1.0, engine.intensityAtAngle(0.0), 1e-12)
    assertEquals(1.0, engine.normalizedIntensityAtAngle(1e-8), 1e-12)
  }

  @Test
  fun minimaPositionsAndCentralMaxWidthMatchFraunhoferLaw() {
    // λ = 0.60, a = 1.20 => λ/a = 0.5 => θ₁ = 30°, full central width = 60°, only m=1 accessible
    val comp = WaveDiffractionParameters.comparableSlit()
    val engine = WaveDiffractionEngine(comp)
    assertEquals(listOf(1), comp.accessibleMinimaOrders)
    assertEquals(PI / 6.0, comp.firstMinimumAngleRad!!, 1e-12)
    assertEquals(PI / 3.0, comp.centralMaxFullWidthRad, 1e-12)
    assertEquals(0.0, engine.normalizedIntensityAtAngle(PI / 6.0), 1e-12)
    assertEquals(0.0, engine.normalizedIntensityAtAngle(-PI / 6.0), 1e-12)
    assertNull(comp.minimumAngleRad(2)) // sinθ = 1.0 boundary excluded
    assertNotNull(comp.centralMaxScreenWidthM)

    // Wide slit: λ/a = 0.2 => m = 1, 2, 3, 4 accessible
    val wide = WaveDiffractionParameters.wideSlit()
    assertEquals(listOf(1, 2, 3, 4), wide.accessibleMinimaOrders)
    assertEquals(asin(0.4), wide.minimumAngleRad(2)!!, 1e-12)
    assertTrue(wide.centralMaxFullWidthRad < comp.centralMaxFullWidthRad)
  }

  @Test
  fun narrowSlitSpreadsAcrossFullForwardHemisphereAndRatioComparisonHolds() {
    val narrow = WaveDiffractionParameters.narrowSlit()
    val wide = WaveDiffractionParameters.wideSlit()
    assertTrue(narrow.wavelengthToWidthRatio >= 1.0)
    assertNull(narrow.firstMinimumAngleRad)
    assertEquals(PI, narrow.centralMaxFullWidthRad, 1e-12)
    assertEquals(DiffractionRegime.STRONG_SPREADING, narrow.diffractionRegime)
    assertEquals(DiffractionRegime.WEAK_GEOMETRIC, wide.diffractionRegime)

    val cmp = WaveDiffractionEngine(narrow).compareWith(wide)
    assertTrue(cmp.widthFactor > 4.0)
  }

  @Test
  fun fresnelNumberClassifiesFarFieldAndNearFieldRegimes() {
    val farField = WaveDiffractionParameters(wavelengthM = 0.5, featureWidthM = 1.0, screenDistanceM = 50.0)
    assertEquals(0.04, farField.fresnelNumber, 1e-12)
    assertEquals(DiffractionFieldRegime.FRAUNHOFER_FAR_FIELD, farField.fieldRegime)

    val nearField = WaveDiffractionParameters(wavelengthM = 0.5, featureWidthM = 3.0, screenDistanceM = 5.0)
    assertTrue(nearField.fresnelNumber > 1.0)
    assertEquals(DiffractionFieldRegime.FRESNEL_NEAR_FIELD, nearField.fieldRegime)
  }

  @Test
  fun huygensSuperpositionAndObstacleModeProducePhysicallyCoherentEnvelopes() {
    val slitEngine = WaveDiffractionEngine(WaveDiffractionParameters.huygensMode())
    val slitEmitters = slitEngine.huygensEmitterPositionsY()
    assertEquals(9, slitEmitters.size)
    // On-axis constructive interference equals 1.0 at far distance
    val onAxis = slitEngine.huygensEnvelopeAt(xM = 6.0, yM = 0.0, emittersY = slitEmitters)
    assertTrue(onAxis > 0.85)

    // Obstacle mode splits emitters symmetrically outside the obstacle width
    val obstacleEngine = WaveDiffractionEngine(WaveDiffractionParameters.obstacleMode())
    val obsEmitters = obstacleEngine.huygensEmitterPositionsY()
    val halfW = obstacleEngine.parameters.featureWidthM * 0.5
    assertTrue(obsEmitters.all { kotlin.math.abs(it) >= halfW - 1e-9 })
    // Even behind center of obstacle, diffracted waves bend into the shadow region
    val shadowCenter = obstacleEngine.huygensEnvelopeAt(xM = 5.0, yM = 0.0, emittersY = obsEmitters)
    assertTrue(shadowCenter > 0.0)
  }

  @Test
  fun invalidParametersAreRejectedSafely() {
    var threwLambda = false
    try {
      WaveDiffractionParameters(wavelengthM = 0.0)
    } catch (_: IllegalArgumentException) {
      threwLambda = true
    }
    assertTrue(threwLambda)

    var threwWidth = false
    try {
      WaveDiffractionParameters(featureWidthM = -0.5)
    } catch (_: IllegalArgumentException) {
      threwWidth = true
    }
    assertTrue(threwWidth)

    val engine = WaveDiffractionEngine()
    assertTrue(!engine.step(0.0))
    assertTrue(!engine.step(-1.0))
  }
}
