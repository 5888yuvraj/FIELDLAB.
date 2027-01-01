package com.example.physics.circuits

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused physics and validation tests for Branch C concepts `C43–C52` (CI-21 Recovery Stage 1).
 */
class AcAndTransientsEngineTest {

  private fun <T> requireOk(result: CircuitResult<T>): T = when (result) {
    is CircuitResult.Ok -> result.value
    is CircuitResult.Err -> throw AssertionError("Expected Ok, got Err(${result.failure})")
  }

  @Test
  fun c43_c44_rcSeriesAndParallelChargeDischargeAndTimeConstant() {
    // Series RC charging from V0 = 2 V toward Vs = 12 V, probed at 1τ
    val series = requireOk(
      AcAndTransientsFacade.evaluateRcCircuit(
        isParallel = false,
        rOhm = 1000.0,
        cUf = 100.0,
        sourceValue = 12.0,
        vInitialV = 2.0,
        probeTau = 1.0,
      ),
    )
    assertEquals(0.1, series.tauS, 1e-12)
    assertEquals(2.0, series.analyticVcV.first(), 1e-12)
    val expected1Tau = 12.0 + (2.0 - 12.0) * exp(-1.0)
    assertEquals(expected1Tau, series.probeVcV, 1e-9)
    assertEquals((1.0 - exp(-1.0)) * 100.0, series.pctCompleteAtProbe, 1e-6)
    assertTrue("Series RC MNA error too large: ${series.maxMnaErrorV}", series.maxMnaErrorV < 0.05)

    // Series RC discharging from V0 = 10 V toward Vs = 0 V, probed at 5τ
    val discharge = requireOk(
      AcAndTransientsFacade.evaluateRcCircuit(
        isParallel = false,
        rOhm = 2000.0,
        cUf = 50.0,
        sourceValue = 0.0,
        vInitialV = 10.0,
        probeTau = 5.0,
      ),
    )
    assertEquals(0.1, discharge.tauS, 1e-12)
    assertEquals(10.0 * exp(-5.0), discharge.probeVcV, 1e-9)
    assertTrue("Discharging current must be negative", discharge.probeCurrentMa < 0.0)
    assertTrue("Discharge MNA error too large: ${discharge.maxMnaErrorV}", discharge.maxMnaErrorV < 0.05)

    // Parallel RC with current source Is = 10 mA across R = 1000 Ω -> V_∞ = 10 V
    val parallel = requireOk(
      AcAndTransientsFacade.evaluateRcCircuit(
        isParallel = true,
        rOhm = 1000.0,
        cUf = 100.0,
        sourceValue = 10.0,
        vInitialV = 0.0,
        probeTau = 3.0,
      ),
    )
    assertTrue(parallel.isParallel)
    assertEquals(10.0, parallel.finalVcV, 1e-12)
    assertEquals(10.0 * (1.0 - exp(-3.0)), parallel.probeVcV, 1e-9)
    assertTrue("Parallel RC MNA error too large: ${parallel.maxMnaErrorV}", parallel.maxMnaErrorV < 0.05)
  }

  @Test
  fun c45_c46_rlGrowthDecayAndTimeConstant() {
    val growth = requireOk(
      AcAndTransientsFacade.evaluateRlCircuit(
        rOhm = 10.0,
        lMh = 200.0,
        vSourceV = 12.0,
        iInitialA = 0.2,
        probeTau = 1.0,
      ),
    )
    assertEquals(0.02, growth.tauS, 1e-12)
    assertEquals(1.2, growth.finalIA, 1e-12)
    assertEquals(0.2, growth.analyticIA.first(), 1e-12)
    val expectedI = 1.2 + (0.2 - 1.2) * exp(-1.0)
    assertEquals(expectedI, growth.probeIA, 1e-9)
    assertEquals((12.0 - 0.2 * 10.0) * exp(-1.0), growth.probeVlV, 1e-9)
    assertEquals(0.5 * 0.2 * expectedI * expectedI * 1e3, growth.storedEnergyMj, 1e-9)
    assertTrue("RL growth MNA error too large: ${growth.maxMnaErrorA}", growth.maxMnaErrorA < 0.01)

    // Source-free RL decay from I0 = 1.5 A -> I(∞) = 0
    val decay = requireOk(
      AcAndTransientsFacade.evaluateRlCircuit(
        rOhm = 10.0,
        lMh = 200.0,
        vSourceV = 0.0,
        iInitialA = 1.5,
        probeTau = 2.0,
      ),
    )
    assertEquals(1.5 * exp(-2.0), decay.probeIA, 1e-9)
    assertTrue("Inductor voltage must oppose decaying current", decay.probeVlV < 0.0)
    assertTrue("RL decay MNA error too large: ${decay.maxMnaErrorA}", decay.maxMnaErrorA < 0.01)
  }

  @Test
  fun c47_lcOscillationConservesTotalEnergy() {
    val lMh = 100.0
    val cUf = 100.0
    val vc0 = 10.0
    val lc = requireOk(
      AcAndTransientsFacade.evaluateLcOscillation(
        lMh = lMh,
        cUf = cUf,
        vc0V = vc0,
        i0Ma = 0.0,
        probeFraction = 0.125, // 0.125 * (2T) = T/4 -> all magnetic energy
      ),
    )
    val expectedF0 = 1.0 / (2.0 * PI * sqrt(0.1 * 1e-4))
    assertEquals(expectedF0, lc.resonantFreqHz, 1e-9)
    assertEquals(0.5 * 1e-4 * 100.0 * 1e3, lc.totalEnergyMj, 1e-9)
    assertTrue("Ideal LC energy drift too large: ${lc.maxEnergyDriftMj}", lc.maxEnergyDriftMj < 1e-11)
    assertEquals("At T/4 capacitor voltage must cross zero", 0.0, lc.probeVcV, 1e-9)
    assertTrue("At T/4 inductor current magnitude must be nonzero", abs(lc.probeIMa) > 100.0)
  }

  @Test
  fun c48_c49_c50_c52_seriesAndParallelRlcDampingRegimesAndMnaAgreement() {
    // Series: L = 100 mH, C = 100 µF => ω0 = 100 rad/s, R_crit = 2*sqrt(L/C) = 63.2455532 Ω
    val rCritSeries = 2.0 * sqrt(0.1 / 1e-4)
    val under = requireOk(AcAndTransientsFacade.evaluateRlcTransient(false, 20.0, 100.0, 100.0, 10.0, stepMode = true))
    assertEquals(RlcDampingRegime.UNDERDAMPED, under.regime)
    assertTrue(under.zeta < 1.0)
    assertNotNull(under.dampedOmegaRadPerS)
    assertNotNull(under.logDecrement)
    assertTrue("Series underdamped MNA error: ${under.maxMnaErrorV}", under.maxMnaErrorV < 0.05)

    val crit = requireOk(AcAndTransientsFacade.evaluateRlcTransient(false, rCritSeries, 100.0, 100.0, 10.0, stepMode = true))
    assertEquals(RlcDampingRegime.CRITICALLY_DAMPED, crit.regime)
    assertEquals(1.0, crit.zeta, 1e-9)
    assertNull(crit.dampedOmegaRadPerS)
    assertNull(crit.logDecrement)
    assertTrue("Series critical MNA error: ${crit.maxMnaErrorV}", crit.maxMnaErrorV < 0.05)

    val over = requireOk(AcAndTransientsFacade.evaluateRlcTransient(false, 150.0, 100.0, 100.0, 10.0, stepMode = true))
    assertEquals(RlcDampingRegime.OVERDAMPED, over.regime)
    assertTrue(over.zeta > 1.0)
    assertNull(over.dampedOmegaRadPerS)
    assertTrue("Series overdamped MNA error: ${over.maxMnaErrorV}", over.maxMnaErrorV < 0.05)

    // Parallel natural decay: R_crit = 0.5*sqrt(L/C) = 15.8113883 Ω
    val parNatural = requireOk(AcAndTransientsFacade.evaluateRlcTransient(true, 100.0, 100.0, 100.0, 10.0, stepMode = false))
    assertTrue(parNatural.isParallel)
    assertFalse(parNatural.isStepResponse)
    assertEquals(RlcDampingRegime.UNDERDAMPED, parNatural.regime)
    assertEquals(10.0, parNatural.responseCurve.first(), 1e-9)
    assertTrue("Parallel natural MNA error: ${parNatural.maxMnaErrorV}", parNatural.maxMnaErrorV < 0.05)

    // Parallel DC current step: V(0) = 0, I_L(0) = 0, V rises then returns toward 0 as I_L -> I_s
    val parStep = requireOk(AcAndTransientsFacade.evaluateRlcTransient(true, 100.0, 100.0, 100.0, 10.0, stepMode = true))
    assertTrue(parStep.isParallel)
    assertTrue(parStep.isStepResponse)
    assertEquals(0.0, parStep.responseCurve.first(), 1e-12)
    assertEquals(0.0, parStep.complementaryCurve.first(), 1e-9)
    assertTrue("Parallel step node voltage should deflect nonzero during transient", parStep.responseCurve.maxOf { abs(it) } > 0.5)
    assertTrue("Parallel step MNA error: ${parStep.maxMnaErrorV}", parStep.maxMnaErrorV < 0.05)
  }

  @Test
  fun c51_firstOrderPulseMeasuresContinuityAcrossSwitchingEdge() {
    val rcPulse = requireOk(
      AcAndTransientsFacade.evaluateFirstOrderPulse(
        isRl = false,
        rOhm = 1000.0,
        reactiveScaled = 100.0,
        amplitude = 10.0,
        pulseWidthTau = 1.5,
      ),
    )
    assertFalse(rcPulse.isRl)
    assertTrue(rcPulse.isContinuousAcrossEdge)
    assertTrue("Edge discontinuity too large: ${rcPulse.edgeDiscontinuity}", rcPulse.edgeDiscontinuity < 1e-4)
    assertEquals(10.0 * (1.0 - exp(-1.5)), rcPulse.valueAtEdge, 1e-9)
    assertTrue("Final value should decay well below edge value", rcPulse.finalValue < rcPulse.valueAtEdge * 0.1)

    val rlPulse = requireOk(
      AcAndTransientsFacade.evaluateFirstOrderPulse(
        isRl = true,
        rOhm = 10.0,
        reactiveScaled = 200.0,
        amplitude = 12.0,
        pulseWidthTau = 2.0,
      ),
    )
    assertTrue(rlPulse.isRl)
    assertTrue(rlPulse.isContinuousAcrossEdge)
    assertTrue("RL edge discontinuity too large: ${rlPulse.edgeDiscontinuity}", rlPulse.edgeDiscontinuity < 1e-4)
    assertEquals(1.2 * (1.0 - exp(-2.0)), rlPulse.valueAtEdge, 1e-9)
    assertTrue(rlPulse.finalValue < rlPulse.valueAtEdge * 0.1)
  }

  @Test
  fun c43_to_c52_rejectsInvalidAndNonFiniteInputs() {
    assertTrue(AcAndTransientsFacade.evaluateRcCircuit(false, 0.0, 100.0, 10.0, 0.0, 1.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRcCircuit(false, 1000.0, -5.0, 10.0, 0.0, 1.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRcCircuit(false, Double.NaN, 100.0, 10.0, 0.0, 1.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRlCircuit(10.0, 0.0, 12.0, 0.0, 1.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRlCircuit(10.0, 200.0, Double.POSITIVE_INFINITY, 0.0, 1.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateLcOscillation(0.0, 100.0, 10.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateLcOscillation(100.0, 100.0, 10.0, probeFraction = 1.5) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRlcTransient(true, -10.0, 100.0, 100.0, 10.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRlcTransient(false, 20.0, Double.NaN, 100.0, 10.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateFirstOrderPulse(false, 1000.0, 0.0, 10.0, 1.5) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateFirstOrderPulse(true, 10.0, -20.0, 12.0, 1.5) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateFirstOrderPulse(false, 1000.0, 100.0, Double.NaN, 1.5) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateFirstOrderPulse(false, 1000.0, 100.0, 10.0, 0.0) is CircuitResult.Err)
  }

  // --- CI-21 Stage 2: C53–C72 AC, RLC, Resonance, Power, Transformers & Mutual Induction ---

  @Test
  fun c53_to_c56_sinusoidalPeakRmsPhaseAndDcOffsetRectifiedAverage() {
    // Pure AC sinusoid: Vp = 170 V, Ip = 5 A, f = 60 Hz, φ = +30° (V leads I)
    val ac = requireOk(
      AcAndTransientsFacade.evaluateSinusoidalAc(
        vPeakV = 170.0,
        iPeakA = 5.0,
        frequencyHz = 60.0,
        phaseDeg = 30.0,
        dcOffsetV = 0.0,
      ),
    )
    assertEquals(60.0, ac.frequencyHz, 1e-12)
    assertEquals(1000.0 / 60.0, ac.periodMs, 1e-9)
    assertEquals(2.0 * PI * 60.0, ac.omegaRadPerS, 1e-9)
    assertEquals(340.0, ac.vPeakToPeakV, 1e-12)
    assertEquals(170.0 / sqrt(2.0), ac.vAcRmsV, 1e-9)
    assertEquals(ac.vAcRmsV, ac.vRmsV, 1e-12)
    assertEquals(5.0 / sqrt(2.0), ac.iRmsA, 1e-9)
    assertEquals((30.0 / 360.0) * (1000.0 / 60.0), ac.timeShiftMs, 1e-9)
    assertEquals(2.0 * 170.0 / PI, ac.vHalfCycleRectAvgV, 0.02)

    // With DC offset larger than peak (V_dc = 50 V, V_p = 20 V), waveform never crosses zero -> |v| mean = V_dc
    val offsetFull = requireOk(
      AcAndTransientsFacade.evaluateSinusoidalAc(
        vPeakV = 20.0,
        iPeakA = 2.0,
        frequencyHz = 50.0,
        phaseDeg = 0.0,
        dcOffsetV = 50.0,
      ),
    )
    assertEquals(sqrt(50.0 * 50.0 + 0.5 * 20.0 * 20.0), offsetFull.vRmsV, 1e-9)
    assertEquals(50.0, offsetFull.vFullCycleAvgV, 1e-12)
    assertEquals("Rectified average must include DC offset", 50.0, offsetFull.vHalfCycleRectAvgV, 1e-6)

    // With partial DC offset (V_dc = 10 V, V_p = 20 V), rectified average strictly exceeds 2*Vp/pi
    val offsetPartial = requireOk(
      AcAndTransientsFacade.evaluateSinusoidalAc(
        vPeakV = 20.0,
        iPeakA = 1.0,
        frequencyHz = 60.0,
        phaseDeg = -45.0,
        dcOffsetV = 10.0,
      ),
    )
    assertTrue(offsetPartial.vHalfCycleRectAvgV > (2.0 * 20.0 / PI) + 1.0)
    assertTrue(offsetPartial.phaseRelationshipLabel.contains("I leads V"))
  }

  @Test
  fun c57_to_c61_singleComponentPhaseAndReactanceFrequencyDependence() {
    val r = requireOk(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.RESISTOR, 100.0, 60.0, 25.0, 10.0, 100.0))
    assertEquals(25.0, r.magnitudeOhm, 1e-9)
    assertEquals(0.0, r.phaseDeg, 1e-9)
    assertEquals(4.0, r.iRmsA, 1e-9)
    assertEquals(4.0 * sqrt(2.0), r.iPeakA, 1e-9)
    assertEquals(400.0, r.avgPowerW, 1e-9)

    val c1 = requireOk(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.CAPACITOR, 10.0, 100.0, 10.0, 50.0, 100.0))
    val c2 = requireOk(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.CAPACITOR, 10.0, 200.0, 10.0, 50.0, 100.0))
    assertEquals(-90.0, c1.phaseDeg, 1e-9)
    assertEquals(0.0, c1.avgPowerW, 1e-12)
    assertEquals(1.0 / (2.0 * PI * 100.0 * 50e-6), c1.magnitudeOhm, 1e-9)
    assertEquals("Doubling f must halve |X_C|", c1.magnitudeOhm * 0.5, c2.magnitudeOhm, 1e-9)

    val l1 = requireOk(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.INDUCTOR, 10.0, 100.0, 10.0, 50.0, 100.0))
    val l2 = requireOk(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.INDUCTOR, 10.0, 200.0, 10.0, 50.0, 100.0))
    assertEquals(90.0, l1.phaseDeg, 1e-9)
    assertEquals(0.0, l1.avgPowerW, 1e-12)
    assertEquals(2.0 * PI * 100.0 * 0.1, l1.magnitudeOhm, 1e-9)
    assertEquals("Doubling f must double X_L", l1.magnitudeOhm * 2.0, l2.magnitudeOhm, 1e-9)

    // Verify sweep curve is no longer artificially capped at 5000 Ω for high X_L
    val lHigh = requireOk(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.INDUCTOR, 10.0, 1000.0, 10.0, 50.0, 1000.0))
    assertTrue("High reactance sweep should exceed 5000 Ω without clipping", lHigh.zMagSweepOhm.last() > 5000.0)
  }

  @Test
  fun c62_c63_impedancePhasorsAndMnaAcAgreement() {
    val ser = requireOk(AcAndTransientsFacade.evaluateImpedanceAndPhasors(false, 120.0, 60.0, 40.0, 150.0, 80.0))
    assertTrue("Series AC MNA error too large: ${ser.mnaErrorA}", ser.mnaErrorA < 1e-9)
    // KVL phasor sum: V_R + V_L + V_C == V_tot
    val vSum = ser.phasorArrows.take(3).fold(com.example.physics.math.Complex.ZERO) { acc, p -> acc + p.second }
    assertTrue((vSum - ser.phasorArrows[3].second).abs() < 1e-9)
    assertEquals(1.0, (ser.impedance * ser.admittance).re, 1e-12)

    val par = requireOk(AcAndTransientsFacade.evaluateImpedanceAndPhasors(true, 120.0, 60.0, 40.0, 150.0, 80.0))
    assertTrue("Parallel AC MNA error too large: ${par.mnaErrorA}", par.mnaErrorA < 1e-9)
    // KCL phasor sum: I_R + I_L + I_C == I_tot
    val iSum = par.phasorArrows.take(3).fold(com.example.physics.math.Complex.ZERO) { acc, p -> acc + p.second }
    assertTrue((iSum - par.phasorArrows[3].second).abs() < 1e-9)
  }

  @Test
  fun c64_c65_c66_rlcResonanceSweepAndUnclampedOperatingFrequency() {
    val lMh = 100.0
    val cUf = 25.0
    val expectedF0 = 1.0 / (2.0 * PI * sqrt(0.1 * 25e-6))

    val serRes = requireOk(AcAndTransientsFacade.evaluateRlcResonanceSweep(false, 24.0, 20.0, lMh, cUf, expectedF0))
    assertEquals(expectedF0, serRes.resonance.resonantFreqHz, 1e-9)
    assertTrue(serRes.isAtResonance)
    assertTrue(serRes.isWithinSweepWindow)
    assertEquals(20.0, serRes.operatingZMagOhm, 1e-9)
    assertEquals(0.0, serRes.operatingPhaseDeg, 1e-9)
    assertEquals(1.2, serRes.operatingCurrentA, 1e-9)
    assertEquals(expectedF0 / serRes.resonance.qualityFactorQ, serRes.resonance.bandwidthHz, 1e-9)

    val parRes = requireOk(AcAndTransientsFacade.evaluateRlcResonanceSweep(true, 24.0, 150.0, lMh, cUf, expectedF0))
    assertEquals(expectedF0, parRes.resonance.resonantFreqHz, 1e-9)
    assertTrue(parRes.isAtResonance)
    assertEquals(150.0, parRes.operatingZMagOhm, 1e-9)
    assertEquals(0.0, parRes.operatingPhaseDeg, 1e-9)
    // Parallel source current is minimum at resonance
    assertTrue(parRes.operatingCurrentA <= parRes.sweepCurrentA.min() + 1e-3)

    // Operating frequency outside default [0.2*f0, 4*f0] must NOT be silently clamped
    val farFreq = expectedF0 * 10.0
    val unClamped = requireOk(AcAndTransientsFacade.evaluateRlcResonanceSweep(false, 24.0, 20.0, lMh, cUf, farFreq))
    assertEquals("Operating frequency must not be silently clamped", farFreq, unClamped.operatingFreqHz, 1e-9)
    assertFalse(unClamped.isWithinSweepWindow)
    assertFalse(unClamped.isAtResonance)
  }

  @Test
  fun c67_to_c70_acPowerTrianglePurelyReactiveAndPfcCorrection() {
    // Lagging inductive load: 120 V rms, 10 A rms, +60° => PF = 0.5, P = 600 W, Q > 0, S = 1200 VA
    val lag = requireOk(AcAndTransientsFacade.evaluateAcPowerAndPfc(120.0, 10.0, 60.0, 60.0, 0.95))
    assertEquals(600.0, lag.power.realPowerW, 1e-6)
    assertEquals(1200.0 * sin(PI / 3.0), lag.power.reactivePowerVar, 1e-6)
    assertEquals(1200.0, lag.power.apparentPowerVA, 1e-6)
    assertEquals(0.5, lag.power.powerFactor, 1e-9)
    val pfc = lag.pfc!!
    assertTrue("PFC must reduce source RMS current", pfc.correctedCurrentRmsA < pfc.originalCurrentRmsA)
    assertEquals(600.0 / (120.0 * 0.95), pfc.correctedCurrentRmsA, 1e-9)
    val qAfter = lag.correctedReactivePowerVar!!
    assertEquals(0.95, lag.power.realPowerW / sqrt(lag.power.realPowerW * lag.power.realPowerW + qAfter * qAfter), 1e-9)
    // Average of instantaneous power over 2 full cycles matches P
    val pAvgSample = lag.instantPowerW.dropLast(1).average()
    assertEquals(lag.power.realPowerW, pAvgSample, 1.0)

    // Leading capacitive load: negative Q and no shunt-C PFC
    val lead = requireOk(AcAndTransientsFacade.evaluateAcPowerAndPfc(120.0, 10.0, -45.0, 60.0, 0.95))
    assertTrue("Leading capacitive load must have Q < 0", lead.power.reactivePowerVar < 0.0)
    assertNull(lead.pfc)

    // Purely reactive inductive load (φ = +90°): P ≈ 0, no division by zero, no PFC crash
    val pureInd = requireOk(AcAndTransientsFacade.evaluateAcPowerAndPfc(120.0, 5.0, 90.0, 60.0, 0.95))
    assertEquals(0.0, pureInd.power.realPowerW, 1e-6)
    assertEquals(600.0, pureInd.power.reactivePowerVar, 1e-6)
    assertNull(pureInd.pfc)

    // Zero voltage/current safe handling
    val zero = requireOk(AcAndTransientsFacade.evaluateAcPowerAndPfc(0.0, 5.0, 30.0, 60.0, 0.95))
    assertEquals(0.0, zero.power.apparentPowerVA, 1e-12)
    assertNull(zero.pfc)
  }

  @Test
  fun c71_transformerIdealAndPracticalParallelExcitationBranch() {
    // Ideal step-up 1:2 transformer
    val ideal = requireOk(AcAndTransientsFacade.evaluateTransformer(false, 100.0, 200.0, 120.0, 40.0))
    assertEquals(2.0, ideal.turnsRatio, 1e-12)
    assertEquals(240.0, ideal.vSecondaryRmsV, 1e-9)
    assertEquals(6.0, ideal.iSecondaryRmsA, 1e-9)
    assertEquals(12.0, ideal.iPrimaryRmsA, 1e-9)
    assertEquals(10.0, ideal.reflectedZOhm, 1e-9)
    assertEquals(ideal.inputPowerW, ideal.outputPowerW, 1e-9)
    assertEquals(100.0, ideal.efficiencyPct, 1e-9)
    assertEquals(0.0, ideal.voltageRegulationPct, 1e-9)
    assertEquals(0.0, ideal.iMagRmsA, 1e-12)

    // Practical equivalent with R_w, X_l, and parallel excitation branch R_c || jX_m
    val prac = requireOk(
      AcAndTransientsFacade.evaluateTransformer(
        isPractical = true,
        n1 = 100.0,
        n2 = 200.0,
        vPrimaryRmsV = 120.0,
        rLoadOhm = 40.0,
        rWindingOhm = 2.0,
        xLeakOhm = 3.0,
        rCoreOhm = 1500.0,
        xMagOhm = 800.0,
      ),
    )
    assertTrue(prac.isPractical)
    assertEquals(120.0 / 1500.0, prac.iCoreRmsA, 1e-9)
    assertEquals(120.0 / 800.0, prac.iMagRmsA, 1e-9)
    assertEquals(120.0 * 120.0 / 800.0, prac.qMagVar, 1e-9)
    assertTrue("Practical secondary voltage must droop under load", prac.vSecondaryRmsV < ideal.vSecondaryRmsV)
    assertTrue("Practical efficiency must be strictly between 0 and 100%", prac.efficiencyPct > 0.0 && prac.efficiencyPct < 100.0)
    assertTrue("Practical input power must exceed output power", prac.inputPowerW > prac.outputPowerW)
    assertTrue("Voltage regulation must be positive for inductive series impedance + resistive load", prac.voltageRegulationPct > 0.0)
  }

  @Test
  fun c72_mutualInductionPolarityCouplingBoundsAndEnergyPassivity() {
    val aid = requireOk(AcAndTransientsFacade.evaluateMutualInduction(80.0, 120.0, 0.75, 60.0, 4.0, true))
    val opp = requireOk(AcAndTransientsFacade.evaluateMutualInduction(80.0, 120.0, 0.75, 60.0, 4.0, false))
    val expectedM = 0.75 * sqrt(0.08 * 0.12)
    assertEquals(expectedM, aid.coupled.mutualInductanceH, 1e-12)
    assertEquals(0.08 + 0.12 + 2.0 * expectedM, aid.effectiveSeriesH, 1e-12)
    assertEquals(0.08 + 0.12 - 2.0 * expectedM, opp.effectiveSeriesH, 1e-12)
    assertEquals(expectedM * (2.0 * PI * 60.0) * 4.0, aid.inducedEmf2PeakV, 1e-9)
    assertEquals(aid.inducedEmf2PeakV / sqrt(2.0), aid.inducedEmf2RmsV, 1e-9)
    assertEquals(aid.inducedEmf2PeakV, -opp.signedInducedEmf2PhasorV.im, 1e-9)
    assertEquals(aid.signedInducedEmf2PhasorV.im, aid.inducedEmf2PeakV, 1e-9)
    assertTrue(aid.isPassiveAndStable)
    assertTrue(opp.isPassiveAndStable)
    assertTrue("Minimum quadratic energy for I1=4 A must scale quadratically", aid.minQuadraticEnergyJ > 0.0)

    // Unity coupling k = 1 gives det(L) = 0 and minimum quadratic energy = 0
    val unity = requireOk(AcAndTransientsFacade.evaluateMutualInduction(100.0, 100.0, 1.0, 60.0, 2.0, true))
    assertTrue(unity.isPassiveAndStable)
    assertEquals(0.0, unity.minQuadraticEnergyJ, 1e-12)
  }

  @Test
  fun c53_to_c72_rejectsInvalidAndNonFiniteInputs() {
    assertTrue(AcAndTransientsFacade.evaluateSinusoidalAc(-1.0, 1.0, 60.0, 0.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateSinusoidalAc(10.0, 1.0, 0.0, 0.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateSinusoidalAc(Double.NaN, 1.0, 60.0, 0.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.CAPACITOR, 10.0, 0.0, 10.0, 10.0, 10.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateSingleComponentAc(AcAndTransientsFacade.AcComponentType.INDUCTOR, 10.0, 60.0, 10.0, 10.0, -5.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateImpedanceAndPhasors(false, 120.0, 60.0, 0.0, 100.0, 50.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateImpedanceAndPhasors(true, 120.0, Double.POSITIVE_INFINITY, 40.0, 100.0, 50.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRlcResonanceSweep(false, 24.0, 20.0, 100.0, 25.0, 0.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateRlcResonanceSweep(false, 24.0, 20.0, 100.0, 25.0, 60.0, sweepMinRatio = 1.5) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateAcPowerAndPfc(120.0, 10.0, 30.0, 0.0, 0.95) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateAcPowerAndPfc(120.0, 10.0, 120.0, 60.0, 0.95) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateTransformer(false, 0.0, 200.0, 120.0, 40.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateTransformer(false, 100.0, 200.0, 120.0, 0.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateTransformer(true, 100.0, 200.0, 120.0, 40.0, rCoreOhm = 0.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateTransformer(true, 100.0, 200.0, 120.0, 40.0, xMagOhm = -10.0) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateMutualInduction(80.0, 120.0, 1.2, 60.0, 2.0, true) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateMutualInduction(80.0, 120.0, -0.1, 60.0, 2.0, true) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateMutualInduction(80.0, 120.0, 0.5, 0.0, 2.0, true) is CircuitResult.Err)
    assertTrue(AcAndTransientsFacade.evaluateMutualInduction(80.0, 120.0, 0.5, 60.0, Double.NaN, true) is CircuitResult.Err)
  }
}
