package com.example.physics.circuits

import com.example.physics.circuits.PowerSignalAndSpiceFacade.ConverterTopology
import com.example.physics.circuits.PowerSignalAndSpiceFacade.SpiceNetlist
import com.example.physics.circuits.PowerSignalAndSpiceFacade.SwitchLoad
import com.example.physics.circuits.PowerSignalAndSpiceFacade.TerminationMode
import com.example.physics.circuits.SystemsAndFiltersFacade.ActiveAlignment
import com.example.physics.circuits.SystemsAndFiltersFacade.FilterResponseType
import com.example.physics.circuits.SystemsAndFiltersFacade.LaplaceCircuitKind
import com.example.physics.circuits.SystemsAndFiltersFacade.TfPreset
import com.example.physics.foundations.DcGainResult
import com.example.physics.foundations.StabilityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class Ci23AdvancedCircuitsEngineTest {

  @Test
  fun c103_transferFunction_matchesFirstAndSecondOrderInvariants() {
    val fo = (SystemsAndFiltersFacade.evaluateTransferFunction(TfPreset.FIRST_ORDER, gainK = 2.5, omegaNRadPerS = 5.0) as CircuitResult.Ok).value
    val dc = (fo.dcGain as DcGainResult.Finite).gain
    assertEquals(2.5, dc, 1e-9)
    assertEquals(StabilityStatus.ASYMPTOTICALLY_STABLE, fo.poleZero.stability)
    assertEquals(1, fo.poleZero.poles.roots.size)

    val integ = (SystemsAndFiltersFacade.evaluateTransferFunction(TfPreset.INTEGRATOR_LAG, gainK = 1.0, omegaNRadPerS = 4.0) as CircuitResult.Ok).value
    assertTrue(integ.dcGain is DcGainResult.PoleAtOrigin)
    assertEquals(StabilityStatus.MARGINALLY_STABLE, integ.poleZero.stability)
  }

  @Test
  fun c104_laplaceCircuit_agreesCloselyWithAnalyticalRcRlRlc() {
    listOf(LaplaceCircuitKind.RC_LOWPASS, LaplaceCircuitKind.RL_CURRENT, LaplaceCircuitKind.SERIES_RLC).forEach { kind ->
      val r = (SystemsAndFiltersFacade.evaluateLaplaceCircuit(kind, rOhm = 80.0, lMh = 15.0, cUf = 10.0) as CircuitResult.Ok).value
      assertTrue("$kind error=${r.maxAgreementError}", r.maxAgreementError < 5e-3)
    }
  }

  @Test
  fun c105_c106_frequencyResponseAndBodeSlope() {
    val fr = (SystemsAndFiltersFacade.evaluateFrequencyResponse(f0Hz = 500.0, zeta = 0.7071, probeFreqHz = 500.0) as CircuitResult.Ok).value
    assertEquals(-3.01, fr.probePoint.magnitudeDb, 0.08)
    assertEquals(-90.0, fr.probePoint.phaseDeg, 0.5)

    val bode = (SystemsAndFiltersFacade.evaluateBodePlot(gainK = 1.0, corner1Hz = 100.0, corner2Hz = 1000.0, addZero = false) as CircuitResult.Ok).value
    assertEquals(-40.0, bode.hfSlopeDbPerDec, 1.5)
    assertEquals(2, bode.cornerFreqsHz.size)
  }

  @Test
  fun c107_c108_filtersAndActiveVsPassive() {
    val lp1 = (SystemsAndFiltersFacade.evaluateFilter(FilterResponseType.LOW_PASS, 1, 1000.0, 0.707) as CircuitResult.Ok).value
    assertEquals(-3.01, lp1.fcGainDb, 0.08)
    assertTrue((lp1.rcCrossCheckError ?: 1.0) < 1e-6)

    val bp = (SystemsAndFiltersFacade.evaluateFilter(FilterResponseType.BAND_PASS, 2, 1000.0, 5.0) as CircuitResult.Ok).value
    assertEquals(0.0, bp.fcGainDb, 0.08)
    assertEquals(200.0, bp.bandwidthHz!!, 1e-6)

    val act = (SystemsAndFiltersFacade.evaluateActiveVsPassive(ActiveAlignment.BUTTERWORTH, 2000.0, 1.0) as CircuitResult.Ok).value
    assertTrue("Active Butterworth must have less passband droop than passive RC", act.passbandDroopAtHalfFcDb > 2.0)
    assertTrue("Finite GBW degrades high-frequency active response", act.gbwDegradationAt5FcDb > 0.0)
  }

  @Test
  fun c109_c110_feedbackRouthAndPidControl() {
    val stableFb = (SystemsAndFiltersFacade.evaluateFeedback(loopGainK = 4.0, beta = 1.0, negativeFeedback = true, thirdOrderPlant = true) as CircuitResult.Ok).value
    assertEquals(0, stableFb.routh.rightHalfPlanePoles)
    assertEquals(StabilityStatus.ASYMPTOTICALLY_STABLE, stableFb.routh.status)

    val unstableFb = (SystemsAndFiltersFacade.evaluateFeedback(loopGainK = 12.0, beta = 1.0, negativeFeedback = true, thirdOrderPlant = true) as CircuitResult.Ok).value
    assertTrue(unstableFb.routh.rightHalfPlanePoles > 0)
    assertEquals(StabilityStatus.UNSTABLE, unstableFb.routh.status)

    val pid = (SystemsAndFiltersFacade.evaluateControlSystem(kp = 3.5, ki = 1.5, kd = 1.0, zeta = 0.4) as CircuitResult.Ok).value
    assertEquals(StabilityStatus.ASYMPTOTICALLY_STABLE, pid.stability)
    assertTrue("PID integral action should drive steady-state error near zero, got ${pid.steadyStateError}", pid.steadyStateError < 0.08)
  }

  @Test
  fun c111_c112_pwmAndMnaSwitching() {
    val pwm = (PowerSignalAndSpiceFacade.evaluatePwm(dutyCycle = 0.25, frequencyHz = 1000.0, vHighV = 10.0) as CircuitResult.Ok).value
    assertEquals(2.5, pwm.avgVoltageV, 1e-9)
    assertEquals(5.0, pwm.rmsVoltageV, 1e-9)

    val sw = (PowerSignalAndSpiceFacade.evaluateSwitching(SwitchLoad.RC_CAP, 12.0, 20.0, 2.0, 100.0, 0.47) as CircuitResult.Ok).value
    assertEquals(MnaStatus.CONVERGED, sw.mnaStatus)
    assertTrue(sw.efficiencyPct in 50.0..100.0)
  }

  @Test
  fun c113_powerConverters_verifyBuckBoostBuckBoostRatios() {
    val buck = (PowerSignalAndSpiceFacade.evaluateConverter(ConverterTopology.BUCK, 24.0, 0.5, 100.0, 22.0, 10.0, 100.0) as CircuitResult.Ok).value
    assertEquals(12.0, buck.idealVOutV, 1e-6)
    assertTrue(buck.isCcm)

    val boost = (PowerSignalAndSpiceFacade.evaluateConverter(ConverterTopology.BOOST, 12.0, 0.5, 100.0, 22.0, 20.0, 100.0) as CircuitResult.Ok).value
    assertEquals(24.0, boost.idealVOutV, 1e-6)

    val bb = (PowerSignalAndSpiceFacade.evaluateConverter(ConverterTopology.BUCK_BOOST, 12.0, 0.5, 100.0, 22.0, 20.0, 100.0) as CircuitResult.Ok).value
    assertEquals(12.0, bb.idealVOutV, 1e-6)
  }

  @Test
  fun c114_c115_threePhaseAndTransmissionLine() {
    val wye = (PowerSignalAndSpiceFacade.evaluateThreePhase(ThreePhaseConnection.WYE, 400.0, 20.0, 0.0) as CircuitResult.Ok).value
    assertEquals(400.0 / sqrt(3.0), wye.summary.phaseVoltageRmsV, 1e-6)
    assertEquals(1.0, wye.summary.powerFactor, 1e-6)
    assertEquals(8000.0, wye.summary.totalRealPowerW, 1e-3)

    val tx = (PowerSignalAndSpiceFacade.evaluateTransmissionLine(132.0, 40.0, 0.80, 60.0) as CircuitResult.Ok).value
    assertTrue(tx.efficiencyPct in 80.0..100.0)
    assertTrue(tx.correctedCurrentA < tx.lineCurrentA)
    assertTrue(tx.lossVsKvSweep.first() > tx.lossVsKvSweep.last())
  }

  @Test
  fun c116_c117_noiseAndSignalIntegrity() {
    val n = (PowerSignalAndSpiceFacade.evaluateCircuitNoise(1000.0, 10.0, 300.0, 1.0, 1.0) as CircuitResult.Ok).value
    // sqrt(4 * 1.380649e-23 * 300 * 1000 * 10000) ≈ 0.407 μV
    assertEquals(0.407, n.thermalVrmsUv, 0.01)
    assertTrue(n.totalInputNoiseUv > n.thermalVrmsUv)

    val matched = (PowerSignalAndSpiceFacade.evaluateSignalIntegrity(50.0, 15.0, 1000.0, 20.0, TerminationMode.SERIES_SOURCE) as CircuitResult.Ok).value
    assertEquals(0.0, matched.gammaSource, 1e-9)
    assertEquals(0.0, matched.maxOvershootPct, 1e-6)

    val open = (PowerSignalAndSpiceFacade.evaluateSignalIntegrity(50.0, 10.0, 1000.0, 20.0, TerminationMode.NONE) as CircuitResult.Ok).value
    assertTrue("Unterminated mismatched line must overshoot", open.maxOvershootPct > 20.0)
  }

  @Test
  fun c118_spiceSimulation_allFiveNetlistsConvergeViaMna() {
    SpiceNetlist.entries.forEach { nl ->
      val r = (PowerSignalAndSpiceFacade.evaluateSpice(nl, rOhm = 1000.0, cUf = 1.0, lMh = 10.0, vSourceV = 5.0) as CircuitResult.Ok).value
      assertEquals("$nl did not converge", MnaStatus.CONVERGED, r.status)
      assertTrue("$nl residual=${r.maxResidual}", r.maxResidual < 1e-5)
      assertTrue(r.xAxis.isNotEmpty() && r.primaryTrace.size == r.xAxis.size)
    }
    val div = (PowerSignalAndSpiceFacade.evaluateSpice(SpiceNetlist.DIVIDER_DC, rOhm = 1000.0, vSourceV = 6.0) as CircuitResult.Ok).value
    assertEquals(4.0, div.primaryTrace[2], 1e-9)
  }
}
