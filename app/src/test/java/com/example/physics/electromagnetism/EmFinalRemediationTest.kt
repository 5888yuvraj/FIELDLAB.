package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.ui.magnetism.MagnetismAdvState
import com.example.ui.magnetism.MagnetismMode
import com.example.ui.magnetism.resetAdvStateForMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Direct physics, boundary-condition, and state-isolation tests for the EM29-EM105
 * final targeted remediation (EM36, EM44, EM52, EM53, EM54, EM55, EM64, EM77, EM93, EM104,
 * plus state-isolation checks for EM71-EM75 and EM100-EM101).
 */
class EmFinalRemediationTest {

  @Test
  fun em36_squareLoop_matchesAnalyticalFormulaAndIsolatesFromEm37() {
    val atCenter = (CurrentFieldsAndInductionFacade.evaluateSquareLoop(8.0, 10.0, 0.0, 1.0) as EmResult.Ok).value
    val atOffset = (CurrentFieldsAndInductionFacade.evaluateSquareLoop(8.0, 10.0, 4.5, 1.0) as EmResult.Ok).value
    val scaledSide = (CurrentFieldsAndInductionFacade.evaluateSquareLoop(8.0, 20.0, 0.0, 1.0) as EmResult.Ok).value

    assertEquals(atCenter.bCenterMt, atCenter.bAtZMt, 1e-9)
    assertEquals(atCenter.bAnalyticalAtZMt, atCenter.bAtZMt, 1e-6 * abs(atCenter.bAnalyticalAtZMt))
    assertEquals(atOffset.bAnalyticalAtZMt, atOffset.bAtZMt, 1e-6 * abs(atOffset.bAnalyticalAtZMt))
    assertTrue(atOffset.bAtZMt < atCenter.bCenterMt)
    // For z = 0, B_center ∝ 1/side
    assertEquals(atCenter.bCenterMt * 0.5, scaledSide.bCenterMt, 1e-6 * atCenter.bCenterMt)
    assertEquals(atCenter.zSweepCm.size, atCenter.bCurveMt.size)
    assertTrue(atCenter.bCurveMt.all { it.isFinite() })

    assertTrue(CurrentFieldsAndInductionFacade.evaluateSquareLoop(8.0, 0.2, 0.0) is EmResult.Err)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateSquareLoop(Double.NaN, 10.0, 0.0) is EmResult.Err)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateSquareLoop(8.0, 10.0, 0.0, 0.0) is EmResult.Err)

    // State isolation: resetting EM36 must not touch EM37 fields, and vice versa
    val dirty = MagnetismAdvState(
      sqLoopSideCm = 14.0,
      sqLoopZCm = 6.0,
      wireSepCm = 16.0,
      probeXCm = 5.0,
      current2A = 12.0,
    )
    val after36 = resetAdvStateForMode(MagnetismMode.MAGNETIC_FIELD_CURRENT_DISTRIBUTIONS, dirty)
    val defaults = MagnetismAdvState()
    assertEquals(defaults.sqLoopSideCm, after36.sqLoopSideCm, 1e-9)
    assertEquals(defaults.sqLoopZCm, after36.sqLoopZCm, 1e-9)
    assertEquals(16.0, after36.wireSepCm, 1e-9)
    assertEquals(5.0, after36.probeXCm, 1e-9)
    assertEquals(12.0, after36.current2A, 1e-9)

    val after37 = resetAdvStateForMode(MagnetismMode.SUPERPOSITION_MAGNETIC_FIELDS, dirty)
    assertEquals(14.0, after37.sqLoopSideCm, 1e-9)
    assertEquals(6.0, after37.sqLoopZCm, 1e-9)
    assertEquals(defaults.wireSepCm, after37.wireSepCm, 1e-9)
    assertEquals(defaults.probeXCm, after37.probeXCm, 1e-9)
  }

  @Test
  fun em44_inducedElectricField_hasSignedFaradaySlopeAndReversesWithDbDt() {
    val pos = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(100.0, 5.0, 20.0, 10.0, 4.0, 6.0) as EmResult.Ok).value
    val neg = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(100.0, 5.0, 20.0, 10.0, -4.0, 6.0) as EmResult.Ok).value
    val dbl = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(100.0, 5.0, 20.0, 10.0, 4.0, 12.0) as EmResult.Ok).value
    val zero = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(100.0, 5.0, 20.0, 10.0, 0.0, 6.0) as EmResult.Ok).value

    assertEquals(-0.5 * 0.06 * 4.0, pos.inducedEFieldVPerM, 1e-12)
    assertEquals(-pos.inducedEFieldVPerM, neg.inducedEFieldVPerM, 1e-12)
    assertEquals(2.0 * pos.inducedEFieldVPerM, dbl.inducedEFieldVPerM, 1e-12)
    assertEquals(0.0, zero.inducedEFieldVPerM, 1e-12)
    assertTrue(pos.eCurveVPerM.all { it < 0.0 })
    assertTrue(neg.eCurveVPerM.all { it > 0.0 })
    assertEquals(-0.5 * (pos.rSweepCm.last() * 1e-2) * 4.0, pos.eCurveVPerM.last(), 1e-12)

    assertTrue(CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(100.0, 5.0, 20.0, 10.0, Double.NaN, 6.0) is EmResult.Err)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(100.0, 5.0, 20.0, 10.0, 4.0, 0.0) is EmResult.Err)
  }

  @Test
  fun em52_generator_scalesCorrectlyAndHandlesZeroSpeedAndZeroField() {
    val g1 = (CurrentFieldsAndInductionFacade.evaluateGenerator(100, 200.0, 50.0, 600.0) as EmResult.Ok).value
    val g2 = (CurrentFieldsAndInductionFacade.evaluateGenerator(100, 200.0, 50.0, 1200.0) as EmResult.Ok).value
    val expectedFreq = 10.0
    val expectedPeak = 100 * 0.2 * 0.005 * (2.0 * PI * expectedFreq)
    assertEquals(expectedFreq, g1.freqHz, 1e-9)
    assertEquals(expectedPeak, g1.peakEmfV, 1e-9)
    assertEquals(expectedPeak / sqrt(2.0), g1.rmsEmfV, 1e-9)
    assertEquals(2.0 * g1.peakEmfV, g2.peakEmfV, 1e-9)
    assertEquals(2.0 * g1.freqHz, g2.freqHz, 1e-9)

    // Verify curve matches engine generatorEmf sign and values
    val tCheckS = g1.tSweepMs[10] * 1e-3
    val engineEmf = (MagnetostaticsAndInductionEngine.generatorEmf(100, 0.2, 0.005, 2.0 * PI * expectedFreq, tCheckS) as EmResult.Ok).value
    assertEquals(engineEmf, g1.emfCurveV[10], 1e-9)
    assertEquals(0.0, g1.emfCurveV[0], 1e-9)

    val gZeroRpm = (CurrentFieldsAndInductionFacade.evaluateGenerator(100, 200.0, 50.0, 0.0) as EmResult.Ok).value
    assertEquals(0.0, gZeroRpm.freqHz, 1e-12)
    assertEquals(0.0, gZeroRpm.peakEmfV, 1e-12)
    assertEquals(0.0, gZeroRpm.rmsEmfV, 1e-12)
    assertTrue(gZeroRpm.emfCurveV.all { it == 0.0 })

    val gZeroB = (CurrentFieldsAndInductionFacade.evaluateGenerator(100, 0.0, 50.0, 600.0) as EmResult.Ok).value
    assertEquals(0.0, gZeroB.peakEmfV, 1e-12)
    assertTrue(gZeroB.emfCurveV.all { it == 0.0 })

    assertTrue(CurrentFieldsAndInductionFacade.evaluateGenerator(100, Double.NaN, 50.0, 600.0) is EmResult.Err)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateGenerator(100, 200.0, 50.0, -60.0) is EmResult.Err)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateGenerator(0, 200.0, 50.0, 600.0) is EmResult.Err)
  }

  @Test
  fun em53_electromagnetGap_respectsSaturationCapAndInputGuards() {
    val normal = (EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(100, 2.0, 20.0, 2.0) as EmResult.Ok).value
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val expectedB = mu0 * 100 * 2.0 / 0.002
    assertEquals(expectedB, normal.gapFieldT, 1e-9)
    assertEquals(expectedB * expectedB * 0.002 / (2.0 * mu0), normal.actuator.attractiveForceN, 1e-6)

    val wider = (EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(100, 2.0, 20.0, 4.0) as EmResult.Ok).value
    assertTrue(wider.actuator.attractiveForceN < normal.actuator.attractiveForceN)

    val saturated = (EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(1000, 15.0, 20.0, 0.5) as EmResult.Ok).value
    assertEquals(2.2, saturated.gapFieldT, 1e-12)

    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(100, Double.NaN, 20.0, 2.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(100, 2.0, Double.POSITIVE_INFINITY, 2.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateElectromagnetGap(100, 2.0, 20.0, 0.05) is EmResult.Err)
  }

  @Test
  fun em54_solenoidPlunger_computesReluctanceInductanceEnergyAndSaturation() {
    val smallGap = (EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(300, 2.0, 25.0, 1.0) as EmResult.Ok).value
    val largeGap = (EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(300, 2.0, 25.0, 4.0) as EmResult.Ok).value

    assertTrue(smallGap.reluctanceAtGapAWe < largeGap.reluctanceAtGapAWe)
    assertTrue(smallGap.inductanceMh > largeGap.inductanceMh)
    assertEquals(0.5 * (smallGap.inductanceMh * 1e-3) * 4.0, smallGap.storedEnergyJ, 1e-12)
    assertTrue(smallGap.actuator.attractiveForceN > largeGap.actuator.attractiveForceN)
    assertEquals(smallGap.strokeSweepMm.size, smallGap.forceCurveN.size)
    assertEquals(smallGap.strokeSweepMm.size, smallGap.inductanceCurveMh.size)
    // Inductance strictly decreases as stroke gap increases
    assertTrue(smallGap.inductanceCurveMh.first() > smallGap.inductanceCurveMh.last())

    val sat = (EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(1000, 15.0, 25.0, 0.5) as EmResult.Ok).value
    assertEquals(2.2, sat.gapFieldT, 1e-12)

    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(0, 2.0, 25.0, 1.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(300, 2.0, 25.0, 0.05) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(300, 2.0, 25.0, 1.0, coreMuR = 0.5) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateSolenoidPlunger(300, Double.NaN, 25.0, 1.0) is EmResult.Err)
  }

  @Test
  fun em55_relay_exhibitsReluctanceScalingAndHysteresisDeadbandLatching() {
    val r1 = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(12.0, 10.0, 200, 1.0, previouslyClosed = false) as EmResult.Ok).value
    val rDoubleN = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(12.0, 10.0, 400, 1.0, previouslyClosed = false) as EmResult.Ok).value
    val rQuadF = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(12.0, 10.0, 200, 4.0, previouslyClosed = false) as EmResult.Ok).value

    assertTrue(r1.releaseCurrentA < r1.pullInCurrentA)
    assertEquals(r1.pullInCurrentA * 0.5, rDoubleN.pullInCurrentA, 1e-9)
    assertEquals(r1.releaseCurrentA * 0.5, rDoubleN.releaseCurrentA, 1e-9)
    assertEquals(r1.pullInCurrentA * 2.0, rQuadF.pullInCurrentA, 1e-9)
    assertEquals(r1.releaseCurrentA * 2.0, rQuadF.releaseCurrentA, 1e-9)

    val iMid = 0.5 * (r1.releaseCurrentA + r1.pullInCurrentA)
    val openHold = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(iMid * 10.0, 10.0, 200, 1.0, previouslyClosed = false) as EmResult.Ok).value
    val closedHold = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(iMid * 10.0, 10.0, 200, 1.0, previouslyClosed = true) as EmResult.Ok).value
    assertFalse(openHold.contactClosed)
    assertEquals("OPEN (Hysteresis)", openHold.contactState)
    assertTrue(closedHold.contactClosed)
    assertEquals("CLOSED (Held)", closedHold.contactState)

    val pullIn = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(r1.pullInCurrentA * 1.1 * 10.0, 10.0, 200, 1.0, previouslyClosed = false) as EmResult.Ok).value
    val dropOut = (EmDevicesAndMaxwellWavesFacade.evaluateRelay(r1.releaseCurrentA * 0.9 * 10.0, 10.0, 200, 1.0, previouslyClosed = true) as EmResult.Ok).value
    assertTrue(pullIn.contactClosed)
    assertEquals("CLOSED (Pull-in)", pullIn.contactState)
    assertFalse(dropOut.contactClosed)
    assertEquals("OPEN (Released)", dropOut.contactState)

    assertTrue(r1.forceHoldCurveN.size == r1.forceCurveN.size)
    assertTrue(r1.forceHoldCurveN.last() > r1.forceCurveN.last())

    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateRelay(-1.0, 10.0, 200, 1.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateRelay(12.0, 0.0, 200, 1.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateRelay(12.0, 10.0, 200, Double.NaN) is EmResult.Err)
  }

  @Test
  fun em64_dynamicActuator_preservesNegativeSpringReturnVelocityAndStrokeCap() {
    val capped = (EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 10.0, 50.0, 2.0, 0.5, 400.0, 5.0) as EmResult.Ok).value
    assertEquals(1.84, capped.effectiveStrokeMm, 1e-6) // min(5.0, 0.92 * 2.0)
    assertNotNull(capped.closureTimeMs)
    assertEquals(capped.effectiveStrokeMm, capped.finalDispMm, 1e-6)
    assertTrue(capped.velCurveMps.size == capped.dispCurveMm.size)

    // Weak current with stiff spring overshoots equilibrium and rebounds with negative velocity
    val rebound = (EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 0.8, 20.0, 6.0, 0.05, 1800.0, 4.0) as EmResult.Ok).value
    assertTrue("Expected spring return velocity < 0, got ${rebound.minVelocityMps}", rebound.minVelocityMps < -1e-4)
    assertTrue(rebound.dispCurveMm.all { it.isFinite() && it in 0.0..rebound.effectiveStrokeMm + 1e-9 })
    assertTrue(rebound.velCurveMps.all { it.isFinite() })

    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 10.0, Double.NaN, 2.0, 0.5, 400.0, 2.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 10.0, 50.0, Double.NaN, 0.5, 400.0, 2.0) is EmResult.Err)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 10.0, 50.0, 2.0, 0.0, 400.0, 2.0) is EmResult.Err)
  }

  @Test
  fun em77_polarization_classifiesStatesAndComputesExactStokesEllipse() {
    val zero = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(0.0, 0.0, 90.0)
    assertEquals("Zero / Degenerate", zero.stateLabel)
    assertEquals(0.0, zero.semiMajor, 1e-12)
    assertEquals(0.0, zero.semiMinor, 1e-12)
    assertEquals(0.0, zero.ellipticity, 1e-12)

    val tinyLinear = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(0.02, 0.0, 90.0)
    assertEquals("Linear", tinyLinear.stateLabel)
    assertEquals(0.02, tinyLinear.semiMajor, 1e-12)
    assertEquals(0.0, tinyLinear.semiMinor, 1e-12)

    val diagLinear = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(1.0, 1.0, 0.0)
    assertEquals("Linear", diagLinear.stateLabel)
    assertEquals(sqrt(2.0), diagLinear.semiMajor, 1e-9)
    assertEquals(0.0, diagLinear.semiMinor, 1e-9)
    assertEquals(45.0, diagLinear.tiltDeg, 1e-6)

    val circular = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(1.0, 1.0, 90.0)
    assertEquals("Circular", circular.stateLabel)
    assertEquals(1.0, circular.ellipticity, 1e-9)

    val ellipLh = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(1.2, 0.6, 60.0)
    val ellipRh = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(1.2, 0.6, 300.0)
    assertEquals("Elliptical (LH)", ellipLh.stateLabel)
    assertEquals("Elliptical (RH)", ellipRh.stateLabel)
    assertEquals(ellipLh.semiMajor, ellipRh.semiMajor, 1e-9)
    assertEquals(ellipLh.semiMinor, ellipRh.semiMinor, 1e-9)
    assertTrue(ellipLh.ellipticity in 0.01..0.99)

    val sanitized = EmDevicesAndMaxwellWavesFacade.evaluatePolarization(Double.NaN, -1.0, Double.POSITIVE_INFINITY)
    assertEquals("Zero / Degenerate", sanitized.stateLabel)
    assertTrue(sanitized.exCurve.all { it.isFinite() })
  }

  @Test
  fun em93_exactLorenzMie_matchesRayleighAnalyticalTermsConvergenceAndLimits() {
    // 1. Index-matched sphere m = 1 produces zero scattering
    val matched = (AdvancedEmFacade.evaluateScattering(80.0, 550.0, 1.0) as EmResult.Ok).value
    assertEquals(0.0, matched.qSca, 1e-12)
    assertEquals(0.0, matched.qExt, 1e-12)
    assertEquals(0.0, matched.gAsymmetry, 1e-12)

    // 2. Small-x Rayleigh limit: Q_sca scales as x^4 and matches analytical Rayleigh formula
    val m = 1.5
    val kRay = (m * m - 1.0) / (m * m + 2.0)
    fun rayleigh(x: Double) = (8.0 / 3.0) * x.pow(4.0) * kRay * kRay
    val r01 = (AdvancedEmFacade.computeMieSphere(0.01, m) as EmResult.Ok).value
    val r02 = (AdvancedEmFacade.computeMieSphere(0.02, m) as EmResult.Ok).value
    val r05 = (AdvancedEmFacade.computeMieSphere(0.05, m) as EmResult.Ok).value
    assertEquals(rayleigh(0.01), r01.qSca, 1e-3 * rayleigh(0.01))
    assertEquals(rayleigh(0.02), r02.qSca, 5e-3 * rayleigh(0.02))
    assertEquals(rayleigh(0.05), r05.qSca, 1e-2 * rayleigh(0.05))
    assertEquals(16.0, r02.qSca / r01.qSca, 0.05)

    // 3. Exact closed-form single-term (n = 1) analytical cross-check at x = 0.8, m = 1.5
    val xTest = 0.8
    val yTest = m * xTest
    fun psi0(z: Double) = sin(z)
    fun psi1(z: Double) = sin(z) / z - cos(z)
    fun chi0(z: Double) = cos(z)
    fun chi1(z: Double) = cos(z) / z + sin(z)
    val d1Y = (psi0(yTest) - psi1(yTest) / yTest) / psi1(yTest)
    val alpha = d1Y / m + 1.0 / xTest
    val beta = m * d1Y + 1.0 / xTest
    val ua = alpha * psi1(xTest) - psi0(xTest)
    val wa = alpha * chi1(xTest) - chi0(xTest)
    val ub = beta * psi1(xTest) - psi0(xTest)
    val wb = beta * chi1(xTest) - chi0(xTest)
    val a1Sq = (ua * ua) / (ua * ua + wa * wa)
    val b1Sq = (ub * ub) / (ub * ub + wb * wb)
    val qScaN1Exact = (2.0 / (xTest * xTest)) * 3.0 * (a1Sq + b1Sq)
    val n1Result = (AdvancedEmFacade.computeMieSphere(xTest, m, nOverride = 1) as EmResult.Ok).value
    assertEquals(qScaN1Exact, n1Result.qSca, 1e-12)
    assertEquals(qScaN1Exact, n1Result.qExt, 1e-12)

    // 4. Optical theorem (Q_ext == Q_sca for real m) and refractive-index dependence
    val mie12 = (AdvancedEmFacade.evaluateScattering(180.0, 550.0, 1.2) as EmResult.Ok).value
    val mie15 = (AdvancedEmFacade.evaluateScattering(180.0, 550.0, 1.5) as EmResult.Ok).value
    val mie20 = (AdvancedEmFacade.evaluateScattering(180.0, 550.0, 2.0) as EmResult.Ok).value
    assertEquals(mie12.qSca, mie12.qExt, 1e-12 * maxOf(mie12.qSca, 1.0))
    assertEquals(mie15.qSca, mie15.qExt, 1e-12 * maxOf(mie15.qSca, 1.0))
    assertEquals(mie20.qSca, mie20.qExt, 1e-12 * maxOf(mie20.qSca, 1.0))
    assertTrue(abs(mie15.qSca - mie12.qSca) > 0.1)
    assertTrue(abs(mie20.qSca - mie15.qSca) > 0.1)
    assertTrue(mie15.gAsymmetry in -1.0..1.0)

    // 5. Series truncation convergence at x = 2.0, m = 1.5
    val t1 = (AdvancedEmFacade.computeMieSphere(2.0, 1.5, nOverride = 1) as EmResult.Ok).value.qSca
    val t4 = (AdvancedEmFacade.computeMieSphere(2.0, 1.5, nOverride = 4) as EmResult.Ok).value.qSca
    val t8 = (AdvancedEmFacade.computeMieSphere(2.0, 1.5, nOverride = 8) as EmResult.Ok).value.qSca
    val tFull = (AdvancedEmFacade.computeMieSphere(2.0, 1.5, nOverride = null) as EmResult.Ok).value.qSca
    assertTrue(abs(t4 - tFull) < abs(t1 - tFull))
    assertEquals(tFull, t8, 1e-4)

    // 6. Large-x boundedness & extinction ripple near Q = 2, forward asymmetry g > 0.5
    for (xLarge in listOf(50.0, 100.0)) {
      val res = (AdvancedEmFacade.computeMieSphere(xLarge, 1.5) as EmResult.Ok).value
      assertTrue(res.qSca.isFinite() && res.qSca in 1.5..2.8)
      assertEquals(res.qSca, res.qExt, 1e-10 * res.qSca)
      assertTrue(res.gAsymmetry in 0.5..1.0)
    }
    // Smooth sweep x = 1..50 has zero NaN/Inf
    for (xi in 1..50) {
      val res = (AdvancedEmFacade.computeMieSphere(xi.toDouble(), 1.5) as EmResult.Ok).value
      assertTrue(res.qSca.isFinite() && res.qExt.isFinite() && res.gAsymmetry.isFinite())
    }

    // 7. Invalid inputs rejected
    assertTrue(AdvancedEmFacade.evaluateScattering(0.0, 550.0, 1.5) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateScattering(30.0, 0.0, 1.5) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateScattering(30.0, 550.0, 0.0) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateScattering(Double.NaN, 550.0, 1.5) is EmResult.Err)
    assertTrue(AdvancedEmFacade.computeMieSphere(250.0, 1.5) is EmResult.Err)
  }

  @Test
  fun em104_cherenkovAndStateIsolation_rejectInvalidAndDecoupleSharedFields() {
    val below = (AdvancedEmFacade.evaluateExoticRadiation(1e18, 100.0, 5.0, 1.33, 0.70) as EmResult.Ok).value
    val above = (AdvancedEmFacade.evaluateExoticRadiation(1e18, 100.0, 5.0, 1.33, 0.90) as EmResult.Ok).value
    assertFalse(below.cherenkovActive)
    assertEquals(0.0, below.cherenkovAngleDeg, 1e-12)
    assertTrue(above.cherenkovActive)
    assertEquals(acos(1.0 / (0.90 * 1.33)) * 180.0 / PI, above.cherenkovAngleDeg, 1e-9)

    assertTrue(AdvancedEmFacade.evaluateExoticRadiation(-1.0, 100.0, 5.0, 1.33, 0.9) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateExoticRadiation(1e18, 1.0, 5.0, 1.33, 0.9) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateExoticRadiation(1e18, 100.0, 0.0, 1.33, 0.9) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateExoticRadiation(1e18, 100.0, 5.0, 0.95, 0.9) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateExoticRadiation(1e18, 100.0, 5.0, 1.33, 1.0) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateExoticRadiation(1e18, 100.0, 5.0, 1.33, 1.2) is EmResult.Err)
    assertTrue(AdvancedEmFacade.evaluateExoticRadiation(Double.NaN, 100.0, 5.0, 1.33, 0.9) is EmResult.Err)

    // State isolation across EM97-99, EM100-101, and EM104
    val defaults = MagnetismAdvState()
    val dirty = MagnetismAdvState(
      plasmaBT = 2.7,
      relBzT = 3.4,
      betaBoost = -0.4,
      cherenkovBeta = 0.92,
      scatterRefractiveIndex = 2.1,
      relayContactClosed = true,
    )
    val reset100 = resetAdvStateForMode(MagnetismMode.RELATIVISTIC_EM, dirty)
    assertEquals(2.7, reset100.plasmaBT, 1e-9)
    assertEquals(defaults.relBzT, reset100.relBzT, 1e-9)
    assertEquals(defaults.betaBoost, reset100.betaBoost, 1e-9)
    assertEquals(0.92, reset100.cherenkovBeta, 1e-9)

    val reset104 = resetAdvStateForMode(MagnetismMode.CHERENKOV_RADIATION, dirty)
    assertEquals(-0.4, reset104.betaBoost, 1e-9)
    assertEquals(defaults.cherenkovBeta, reset104.cherenkovBeta, 1e-9)

    val reset93 = resetAdvStateForMode(MagnetismMode.EM_SCATTERING, dirty)
    assertEquals(defaults.scatterRefractiveIndex, reset93.scatterRefractiveIndex, 1e-9)

    val reset55 = resetAdvStateForMode(MagnetismMode.RELAYS, dirty)
    assertFalse(reset55.relayContactClosed)
  }
}
