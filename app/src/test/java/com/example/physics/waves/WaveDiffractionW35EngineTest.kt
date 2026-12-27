package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.tan

class WaveDiffractionW35EngineTest {

  @Test
  fun doubleSlitFollowsCosSquaredTimesSincSquaredAndSeparatesEnvelopeFromFringes() {
    val p = WaveDiffractionParameters.doubleSlitGeneral() // a = 0.50, d = 1.75, λ = 0.55
    val engine = WaveDiffractionEngine(p)

    // At θ = 0, both interference factor and envelope equal 1.0
    assertEquals(1.0, engine.doubleSlitInterferenceFactorAtAngle(0.0), 1e-12)
    assertEquals(1.0, engine.doubleSlitEnvelopeAtAngle(0.0), 1e-12)
    assertEquals(1.0, engine.doubleSlitNormalizedIntensityAtAngle(0.0), 1e-12)

    // At interference maximum m = 1: cos²(α) = 1, total intensity equals envelope value (< 1)
    val thetaInt1 = p.interferenceMaximumAngleRad(1)!!
    assertEquals(1.0, engine.doubleSlitInterferenceFactorAtAngle(thetaInt1), 1e-12)
    val envAtMax1 = engine.doubleSlitEnvelopeAtAngle(thetaInt1)
    assertTrue(envAtMax1 in 0.05..0.99)
    assertEquals(envAtMax1, engine.doubleSlitNormalizedIntensityAtAngle(thetaInt1), 1e-12)

    // At first envelope minimum θ₁_env: sinc²(β) = 0, so combined intensity is 0
    val thetaEnv1 = p.firstMinimumAngleRad
    assertNull(thetaEnv1) // λ = 0.55 > a = 0.50, so verify with λ = 0.45

    val pWithEnv = WaveDiffractionParameters.doubleSlitMissingOrder() // a = 0.60, d = 1.80, λ = 0.45
    val eWithEnv = WaveDiffractionEngine(pWithEnv)
    val envMin = pWithEnv.minimumAngleRad(1)!!
    assertEquals(0.0, eWithEnv.doubleSlitEnvelopeAtAngle(envMin), 1e-12)
    assertEquals(0.0, eWithEnv.doubleSlitNormalizedIntensityAtAngle(envMin), 1e-12)

    // Product identity across arbitrary angles
    for (deg in listOf(-55.0, -23.0, -7.5, 11.0, 34.0, 62.0)) {
      val rad = deg * PI / 180.0
      val expected = eWithEnv.doubleSlitInterferenceFactorAtAngle(rad) *
        eWithEnv.doubleSlitEnvelopeAtAngle(rad)
      assertEquals(expected, eWithEnv.doubleSlitNormalizedIntensityAtAngle(rad), 1e-12)
    }
  }

  @Test
  fun missingOrdersDetectedAccuratelyWhenInterferenceMaxHitsEnvelopeMin() {
    // d / a = 1.80 / 0.60 = 3.0 -> m_int = 3 coincides with m_env = 1 (sin θ = 3*0.45/1.80 = 0.75 < 1)
    val p3 = WaveDiffractionParameters.doubleSlitMissingOrder()
    val engine3 = WaveDiffractionEngine(p3)
    assertEquals(3.0, p3.slitRatioDToA, 1e-12)
    assertTrue(p3.isOrderMissing(3))
    assertFalse(p3.isOrderMissing(1))
    assertFalse(p3.isOrderMissing(2))
    assertEquals(listOf(3), p3.missingOrders())

    // At the m = 3 interference maximum, cos²(α) = 1 yet intensity is 0 due to envelope zero
    val theta3 = p3.interferenceMaximumAngleRad(3)!!
    assertEquals(1.0, engine3.doubleSlitInterferenceFactorAtAngle(theta3), 1e-12)
    assertEquals(0.0, engine3.doubleSlitNormalizedIntensityAtAngle(theta3), 1e-12)

    // Non-integer ratio d/a = 3.5 should report no missing orders
    val pNonInt = WaveDiffractionParameters(
      geometry = DiffractionGeometry.DOUBLE_SLIT,
      wavelengthM = 0.25,
      featureWidthM = 0.50,
      slitSeparationM = 1.75,
      screenDistanceM = 30.0,
    )
    assertTrue(pNonInt.missingOrders().isEmpty())
  }

  @Test
  fun besselJ1AndAiryIntensityAreAccurateStableAndRespectFirstDarkRing() {
    // Singularity-free limit at x = 0 and small x
    assertEquals(0.0, WaveDiffractionEngine.besselJ1(0.0), 1e-15)
    assertEquals(1.0, WaveDiffractionEngine.airyAmplitudeRatio(0.0), 1e-15)
    assertEquals(1.0, WaveDiffractionEngine.airyAmplitudeRatio(1e-7), 1e-12)
    assertEquals(
      -WaveDiffractionEngine.besselJ1(2.5),
      WaveDiffractionEngine.besselJ1(-2.5),
      1e-14,
    )

    // Known zeros of J₁(x) across both power-series (x <= 10) and Hankel asymptotic (x > 10) regimes
    assertEquals(0.0, WaveDiffractionEngine.besselJ1(3.8317059702075125), 1e-7)
    assertEquals(0.0, WaveDiffractionEngine.besselJ1(7.015586669815619), 1e-7)
    assertEquals(0.0, WaveDiffractionEngine.besselJ1(10.173468135062722), 1e-6)
    assertEquals(0.0, WaveDiffractionEngine.besselJ1(13.323691936314223), 1e-6)

    // Continuity across branch switch at x = 10.0
    val left = WaveDiffractionEngine.besselJ1(9.9999)
    val right = WaveDiffractionEngine.besselJ1(10.0001)
    assertTrue(abs(left - right) < 1e-3)

    // Numerical stability across wide range including extreme x
    for (x in listOf(0.0, 1e-8, 0.1, 1.0, 3.8317, 7.0156, 8.0, 10.0, 20.0, 100.0, 1000.0)) {
      val j1 = WaveDiffractionEngine.besselJ1(x)
      val ratio = WaveDiffractionEngine.airyAmplitudeRatio(x)
      assertTrue("J1($x) not finite", j1.isFinite())
      assertTrue("airy($x) out of range: $ratio", ratio.isFinite() && ratio in -1.0..1.0)
    }
    assertEquals(0.0, WaveDiffractionEngine.besselJ1(Double.NaN), 1e-15)
    assertEquals(0.0, WaveDiffractionEngine.airyAmplitudeRatio(Double.POSITIVE_INFINITY), 1e-15)
  }

  @Test
  fun airyDiscSizeAndRayleighResolutionCriterionMatchTheory() {
    val p = WaveDiffractionParameters.circularAiry() // λ = 0.55, D = 1.60, L = 30.0
    val engine = WaveDiffractionEngine(p)

    val expectedTheta1 = asin(WaveDiffractionParameters.AIRY_FACTOR * 0.55 / 1.60)
    assertEquals(expectedTheta1, p.firstAiryDarkRingAngleRad!!, 1e-12)
    assertEquals(2.0 * expectedTheta1, p.airyDiscAngularDiameterRad, 1e-12)
    assertEquals(2.0 * 30.0 * tan(expectedTheta1), p.airyDiscScreenDiameterM!!, 1e-9)

    // Intensity equals 1.0 at θ = 0 and ≈ 0 at first dark ring ±θ₁
    assertEquals(1.0, engine.airyNormalizedIntensityAtAngle(0.0), 1e-12)
    assertEquals(0.0, engine.airyNormalizedIntensityAtAngle(expectedTheta1), 1e-10)
    assertEquals(0.0, engine.airyNormalizedIntensityAtAngle(-expectedTheta1), 1e-10)

    // Rayleigh criterion states
    val justResolved = WaveDiffractionParameters.rayleighJustResolved()
    val justEngine = WaveDiffractionEngine(justResolved)
    assertEquals(RayleighResolutionStatus.JUST_RESOLVED, justResolved.rayleighResolutionStatus)
    // Wide-angle preset (θ_R ≈ 24.8°): nonlinear sin(θ_R/2) gives a slightly deeper dip (~0.697)
    val wideSaddle = justEngine.rayleighSaddleToPeakRatio()
    assertTrue("Expected clear Rayleigh dip around 0.65..0.76, got $wideSaddle", wideSaddle in 0.65..0.76)

    // Paraxial small-angle limit (λ ≪ D): exact textbook Rayleigh saddle ratio I(0)/I(±θ_R/2) ≈ 0.735
    val paraxialBase = WaveDiffractionParameters(
      geometry = DiffractionGeometry.CIRCULAR_APERTURE,
      wavelengthM = 0.05,
      featureWidthM = 1.60,
      screenDistanceM = 100.0,
    )
    val paraxialJust = paraxialBase.copy(
      sourceAngularSeparationDeg = paraxialBase.rayleighLimitAngleRad!! * 180.0 / PI,
    )
    assertEquals(0.735, WaveDiffractionEngine(paraxialJust).rayleighSaddleToPeakRatio(), 0.005)

    val resolved = justResolved.copy(sourceAngularSeparationDeg = justResolved.sourceAngularSeparationDeg * 1.4)
    assertEquals(RayleighResolutionStatus.RESOLVED, resolved.rayleighResolutionStatus)
    assertTrue(WaveDiffractionEngine(resolved).rayleighSaddleToPeakRatio() < 0.35)

    val unresolved = justResolved.copy(sourceAngularSeparationDeg = justResolved.sourceAngularSeparationDeg * 0.5)
    assertEquals(RayleighResolutionStatus.UNRESOLVED, unresolved.rayleighResolutionStatus)
    assertEquals(1.0, WaveDiffractionEngine(unresolved).rayleighSaddleToPeakRatio(), 1e-12)
  }

  @Test
  fun fresnelNumberLinksGeometryAndInvalidDoubleSlitInputsAreRejected() {
    // Double slit array Fresnel number uses d² / (λ L)
    val ds = WaveDiffractionParameters.doubleSlitMissingOrder()
    assertEquals((1.80 * 1.80) / (0.45 * 40.0), ds.doubleSlitArrayFresnelNumber, 1e-12)
    assertEquals(ds.doubleSlitArrayFresnelNumber, ds.effectiveFresnelNumber, 1e-12)
    assertNotNull(ds.doubleSlitFringeSpacingRad)

    // Circular aperture near-field when L is very small
    val nearCirc = WaveDiffractionParameters(
      geometry = DiffractionGeometry.CIRCULAR_APERTURE,
      wavelengthM = 0.50,
      featureWidthM = 2.50,
      screenDistanceM = 3.0,
    )
    assertTrue(nearCirc.effectiveFresnelNumber > 1.0)
    assertEquals(DiffractionFieldRegime.FRESNEL_NEAR_FIELD, nearCirc.fieldRegime)

    // Reject d < a in DOUBLE_SLIT mode
    var threwGap = false
    try {
      WaveDiffractionParameters(
        geometry = DiffractionGeometry.DOUBLE_SLIT,
        featureWidthM = 1.50,
        slitSeparationM = 1.00,
      )
    } catch (_: IllegalArgumentException) {
      threwGap = true
    }
    assertTrue(threwGap)

    // Reject negative separation
    var threwNegSep = false
    try {
      WaveDiffractionParameters(slitSeparationM = -1.0)
    } catch (_: IllegalArgumentException) {
      threwNegSep = true
    }
    assertTrue(threwNegSep)

    // Reject out-of-range Rayleigh separation
    var threwAngle = false
    try {
      WaveDiffractionParameters(sourceAngularSeparationDeg = 120.0)
    } catch (_: IllegalArgumentException) {
      threwAngle = true
    }
    assertTrue(threwAngle)
  }
}
