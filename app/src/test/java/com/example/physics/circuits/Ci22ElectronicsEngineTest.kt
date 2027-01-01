package com.example.physics.circuits

import com.example.physics.circuits.AnalogElectronicsFacade.AmpTopology
import com.example.physics.circuits.AnalogElectronicsFacade.BjtBiasType
import com.example.physics.circuits.AnalogElectronicsFacade.BjtPolarity
import com.example.physics.circuits.AnalogElectronicsFacade.FetType
import com.example.physics.circuits.AnalogElectronicsFacade.MosfetMode
import com.example.physics.circuits.AnalogElectronicsFacade.OpAmpTopology
import com.example.physics.circuits.AnalogElectronicsFacade.OscillatorType
import com.example.physics.circuits.DigitalAndSensorsFacade.DacTopology
import com.example.physics.circuits.DigitalAndSensorsFacade.FlipFlopType
import com.example.physics.circuits.DigitalAndSensorsFacade.GateType
import com.example.physics.circuits.DigitalAndSensorsFacade.IcCategory
import com.example.physics.circuits.DigitalAndSensorsFacade.SensorType
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.FilterTopology
import com.example.physics.circuits.GeneratorsAndRectifiersFacade.RectifierTopology
import com.example.physics.circuits.NetworkFoundationsFacade.GraphTopology
import com.example.physics.circuits.NetworkFoundationsFacade.TwoPortPreset
import com.example.physics.circuits.SemiconductorsAndDiodesFacade.LedColor
import com.example.physics.circuits.SemiconductorsAndDiodesFacade.MaterialSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class Ci22ElectronicsEngineTest {

  @Test
  fun c73_generatorEmfScalesWithSpeedTurnsAndPoles() {
    val g1 = (GeneratorsAndRectifiersFacade.evaluateGenerator(100, 0.5, 0.01, 1800.0, polePairs = 1) as CircuitResult.Ok).value
    val g2 = (GeneratorsAndRectifiersFacade.evaluateGenerator(100, 0.5, 0.01, 3600.0, polePairs = 1) as CircuitResult.Ok).value
    val g4p = (GeneratorsAndRectifiersFacade.evaluateGenerator(100, 0.5, 0.01, 1800.0, polePairs = 2) as CircuitResult.Ok).value

    assertEquals(30.0, g1.electricalFreqHz, 1e-9)
    assertEquals(60.0, g4p.electricalFreqHz, 1e-9)
    assertEquals(g1.peakEmfV * 2.0, g2.peakEmfV, 1e-6)
    assertEquals(g1.peakEmfV / kotlin.math.sqrt(2.0), g1.rmsEmfV, 1e-6)
    assertTrue(GeneratorsAndRectifiersFacade.evaluateGenerator(0, 0.5, 0.01, 1800.0) is CircuitResult.Err)
    assertTrue(GeneratorsAndRectifiersFacade.evaluateGenerator(100, Double.NaN, 0.01, 1800.0) is CircuitResult.Err)
  }

  @Test
  fun c74_c85_rectifierTopologiesIdealAndPracticalInvariants() {
    val hw = (GeneratorsAndRectifiersFacade.evaluateRectifier(RectifierTopology.HALF_WAVE, 10.0, 50.0, idealMode = true) as CircuitResult.Ok).value
    val br = (GeneratorsAndRectifiersFacade.evaluateRectifier(RectifierTopology.BRIDGE, 10.0, 50.0, idealMode = true) as CircuitResult.Ok).value
    val brPrac = (GeneratorsAndRectifiersFacade.evaluateRectifier(RectifierTopology.BRIDGE, 10.0, 50.0, diodeForwardDropV = 0.7, idealMode = false) as CircuitResult.Ok).value

    assertEquals(10.0 / PI, hw.vDcV, 0.05)
    assertEquals(20.0 / PI, br.vDcV, 0.05)
    assertEquals(100.0, br.rippleFreqHz, 1e-9)
    assertEquals(50.0, hw.rippleFreqHz, 1e-9)
    assertTrue(brPrac.vDcV < br.vDcV)
    assertEquals(8.6, brPrac.vPeakOutV, 1e-6)
    assertTrue(br.transformerUtilFactor > hw.transformerUtilFactor)
  }

  @Test
  fun c75_filterReducesRippleWithLargerCapacitanceAndLcStage() {
    val smallC = (GeneratorsAndRectifiersFacade.evaluateFilteredRectifier(RectifierTopology.BRIDGE, FilterTopology.CAPACITOR, 16.0, 60.0, 200.0, 100.0) as CircuitResult.Ok).value
    val bigC = (GeneratorsAndRectifiersFacade.evaluateFilteredRectifier(RectifierTopology.BRIDGE, FilterTopology.CAPACITOR, 16.0, 60.0, 200.0, 1000.0) as CircuitResult.Ok).value
    val piFilt = (GeneratorsAndRectifiersFacade.evaluateFilteredRectifier(RectifierTopology.BRIDGE, FilterTopology.PI_FILTER, 16.0, 60.0, 200.0, 100.0, 200.0) as CircuitResult.Ok).value

    assertTrue("Larger C must cut ripple", bigC.vRipplePpV < smallC.vRipplePpV)
    assertTrue("Pi filter must cut ripple", piFilt.vRipplePpV < smallC.vRipplePpV)
    assertTrue(smallC.vDcSteadyV > 10.0 && smallC.vDcSteadyV < 16.0)
  }

  @Test
  fun c76_to_c79_semiconductorBandsAndChargeNeutrality() {
    val band = (SemiconductorsAndDiodesFacade.evaluateBandGap(1.12, 300.0) as CircuitResult.Ok).value
    assertEquals(0.5, band.fermiOccupancy[band.fermiOccupancy.size / 2], 1e-3)

    val intrLow = (SemiconductorsAndDiodesFacade.evaluateIntrinsic(MaterialSample.SILICON, 250.0) as CircuitResult.Ok).value
    val intrHigh = (SemiconductorsAndDiodesFacade.evaluateIntrinsic(MaterialSample.SILICON, 450.0) as CircuitResult.Ok).value
    assertTrue("n_i must increase strongly with T", intrHigh.niM3 > intrLow.niM3 * 100.0)

    val nType = (SemiconductorsAndDiodesFacade.evaluateExtrinsic(MaterialSample.SILICON, 300.0, 16.0, 10.0) as CircuitResult.Ok).value
    val pType = (SemiconductorsAndDiodesFacade.evaluateExtrinsic(MaterialSample.SILICON, 300.0, 10.0, 16.0) as CircuitResult.Ok).value
    assertTrue(nType.electronNM3 > nType.holePM3 * 1e4)
    assertTrue(pType.holePM3 > pType.electronNM3 * 1e4)
    assertTrue(nType.chargeNeutralityErr < 1e-9)
    assertTrue(nType.fermiShiftFromEiEv > 0.0)
    assertTrue(pType.fermiShiftFromEiEv < 0.0)
  }

  @Test
  fun c80_to_c84_pnJunctionDiodeZenerLedPhotodiode() {
    val pnRev = (SemiconductorsAndDiodesFacade.evaluatePnJunction(16.0, 16.0, -4.0) as CircuitResult.Ok).value
    val pnFwd = (SemiconductorsAndDiodesFacade.evaluatePnJunction(16.0, 16.0, 0.4) as CircuitResult.Ok).value
    assertTrue("Reverse bias widens depletion region", pnRev.depletionWidthUm > pnFwd.depletionWidthUm)
    assertTrue("Forward bias raises junction capacitance", pnFwd.junctionCapPfPerMm2 > pnRev.junctionCapPfPerMm2)

    val diode = (SemiconductorsAndDiodesFacade.evaluateDiodeCurve(1.0, 1.5, 300.0, 0.7) as CircuitResult.Ok).value
    assertTrue(diode.probeCurrentMa > 0.0 && diode.dynamicROhm < diode.staticROhm)

    val zReg = (SemiconductorsAndDiodesFacade.evaluateZenerRegulator(12.0, 5.1, 220.0, 470.0) as CircuitResult.Ok).value
    assertTrue(zReg.isRegulating && !zReg.isOverPower)
    val zOver = (SemiconductorsAndDiodesFacade.evaluateZenerRegulator(30.0, 5.1, 100.0, 1000.0) as CircuitResult.Ok).value
    assertTrue(zOver.isOverPower)

    val led = (SemiconductorsAndDiodesFacade.evaluateLed(LedColor.RED, 5.0, 15.0) as CircuitResult.Ok).value
    assertEquals((5.0 - 1.9) / 0.015, led.seriesResistorOhm, 1.0)
    assertTrue(led.photonEnergyEv in 1.9..2.05)

    val pdDark = (SemiconductorsAndDiodesFacade.evaluatePhotodiode(0.0, 850.0, -2.0) as CircuitResult.Ok).value
    val pdLit = (SemiconductorsAndDiodesFacade.evaluatePhotodiode(50.0, 850.0, -2.0) as CircuitResult.Ok).value
    assertEquals(0.0, pdDark.photocurrentMa, 1e-12)
    assertTrue(pdLit.photocurrentMa > 0.0 && pdLit.vOpenCircuitV > 0.0)
  }

  @Test
  fun c86_to_c90_bjtBiasAmplifierFetAndMosfet() {
    val bjtActive = (AnalogElectronicsFacade.evaluateBjt(BjtPolarity.NPN, 12.0, 6.0, 30.0, 100.0) as CircuitResult.Ok).value
    val bjtCut = (AnalogElectronicsFacade.evaluateBjt(BjtPolarity.NPN, 12.0, 6.0, 0.0, 100.0) as CircuitResult.Ok).value
    assertEquals("Active", bjtActive.region)
    assertEquals("Cutoff", bjtCut.region)
    assertEquals(bjtActive.icMa + bjtActive.ibUa * 1e-3, bjtActive.ieMa, 1e-6)

    val fixed = (AnalogElectronicsFacade.evaluateBjtBias(BjtBiasType.FIXED, 12.0, 2200.0, 1000.0, 330_000.0, 10_000.0, 100.0) as CircuitResult.Ok).value
    val div = (AnalogElectronicsFacade.evaluateBjtBias(BjtBiasType.DIVIDER, 12.0, 2200.0, 1000.0, 33_000.0, 10_000.0, 100.0) as CircuitResult.Ok).value
    assertTrue("Voltage divider should be less beta-sensitive than fixed bias", div.betaSensitivityPct < fixed.betaSensitivityPct)

    val ce = (AnalogElectronicsFacade.evaluateAmplifier(AmpTopology.CE, 2.0, 100.0, 2200.0, 1000.0, 10_000.0, 10.0) as CircuitResult.Ok).value
    val cc = (AnalogElectronicsFacade.evaluateAmplifier(AmpTopology.CC, 2.0, 100.0, 2200.0, 1000.0, 10_000.0, 10.0) as CircuitResult.Ok).value
    assertTrue(ce.phaseInverting && ce.voltageGain < 0.0)
    assertFalse(cc.phaseInverting)
    assertTrue(cc.voltageGain in 0.8..1.05)

    val jfetOff = (AnalogElectronicsFacade.evaluateFet(FetType.JFET_N, -4.5, 6.0) as CircuitResult.Ok).value
    assertEquals(0.0, jfetOff.idMa, 1e-9)

    val mosOff = (AnalogElectronicsFacade.evaluateMosfet(MosfetMode.NMOS_ENH, 1.0, 5.0, 2.0) as CircuitResult.Ok).value
    val mosSat = (AnalogElectronicsFacade.evaluateMosfet(MosfetMode.NMOS_ENH, 4.0, 5.0, 2.0) as CircuitResult.Ok).value
    assertEquals("Cutoff", mosOff.region)
    assertEquals("Saturation", mosSat.region)
    assertTrue(mosSat.idMa > 0.0)
  }

  @Test
  fun c91_to_c93_opAmpMnaComparatorHysteresisAndOscillator() {
    val inv = (AnalogElectronicsFacade.evaluateOpAmp(OpAmpTopology.INVERTING, 1.0, 0.0, 10_000.0, 47_000.0, 12.0) as CircuitResult.Ok).value
    assertEquals(-4.7, inv.mnaVoutV, 0.01)
    assertFalse(inv.isSaturated)

    val sat = (AnalogElectronicsFacade.evaluateOpAmp(OpAmpTopology.INVERTING, 4.0, 0.0, 10_000.0, 47_000.0, 12.0) as CircuitResult.Ok).value
    assertTrue(sat.isSaturated)
    assertEquals(-12.0, sat.saturatedVoutV, 1e-6)

    val openLoop = (AnalogElectronicsFacade.evaluateComparator(false, false, 0.0, 0.6, 1.2) as CircuitResult.Ok).value
    val schmitt = (AnalogElectronicsFacade.evaluateComparator(false, true, 0.0, 0.6, 1.2) as CircuitResult.Ok).value
    assertTrue("Schmitt trigger reduces chatter", schmitt.chatterTransitions < openLoop.chatterTransitions)

    val oscOk = (AnalogElectronicsFacade.evaluateOscillator(OscillatorType.WIEN_BRIDGE, 10.0, 15.915, 10.0, 3.5) as CircuitResult.Ok).value
    val oscLow = (AnalogElectronicsFacade.evaluateOscillator(OscillatorType.WIEN_BRIDGE, 10.0, 15.915, 10.0, 2.0) as CircuitResult.Ok).value
    assertEquals(1000.0, oscOk.freqHz, 5.0)
    assertTrue(oscOk.barkhausenMet)
    assertFalse(oscLow.barkhausenMet)
  }

  @Test
  fun c94_to_c100_digitalLogicFlipFlopsCountersAdcDacSensors() {
    assertFalse(DigitalAndSensorsFacade.evaluateLogicGate(GateType.NAND, true, true).out)
    assertTrue(DigitalAndSensorsFacade.evaluateLogicGate(GateType.XOR, true, false).out)

    val srBad = DigitalAndSensorsFacade.evaluateFlipFlop(FlipFlopType.SR, true, true, false)
    assertTrue(srBad.invalidCondition)
    val jkToggle = DigitalAndSensorsFacade.evaluateFlipFlop(FlipFlopType.JK, true, true, false)
    assertEquals(1, jkToggle.qNext)

    val mod5 = DigitalAndSensorsFacade.evaluateCounter(true, true, 5, true, false)
    assertEquals(listOf(0, 1, 2, 3, 4, 0, 1), mod5.states.take(7))

    val adcOk = (DigitalAndSensorsFacade.evaluateAdc(4, 5.0, 10.0, 40.0, 2.5) as CircuitResult.Ok).value
    val adcAlias = (DigitalAndSensorsFacade.evaluateAdc(4, 5.0, 30.0, 40.0, 2.5) as CircuitResult.Ok).value
    assertFalse(adcOk.isAliased)
    assertTrue(adcAlias.isAliased)
    assertEquals(10.0, adcAlias.aliasFreqHz, 1e-6)
    assertEquals(6.02 * 4 + 1.76, adcOk.sqnrDb, 1e-6)

    val dac = (DigitalAndSensorsFacade.evaluateDac(DacTopology.R2R_LADDER, 4, 5.0, 10) as CircuitResult.Ok).value
    assertEquals(5.0 * 10 / 16.0, dac.idealVoutV, 1e-9)
    assertTrue("R-2R MNA voltage must match ideal exactly", dac.mnaErrorV < 1e-6)

    val ic = DigitalAndSensorsFacade.evaluateIcFundamentals(IcCategory.MIXED, 5.0, 1.8, 120.0, 35.0, 45.0)
    assertTrue(ic.junctionC > ic.ambientC)

    val sens = DigitalAndSensorsFacade.evaluateSensor(SensorType.THERMAL_K, 0.5)
    assertTrue(sens.forwardCurve.size == sens.reverseCurve.size && sens.uncertaintyValue > 0.0)
  }

  @Test
  fun c101_c102_graphOrthogonalityAndTwoPortReciprocityCascade() {
    GraphTopology.entries.forEach { topo ->
      val g = (NetworkFoundationsFacade.analyzeGraphTopology(topo) as CircuitResult.Ok).value
      assertEquals(topo.nodeCount - 1, g.treeBranches)
      assertEquals(topo.edges.size - topo.nodeCount + 1, g.independentLoops)
      assertTrue("A_r * B_f^T must be zero for $topo", g.kclKvlOrthogonalityOk)
    }

    val tp = (NetworkFoundationsFacade.evaluateTwoPort(TwoPortPreset.T_NETWORK, 50.0, 50.0, 100.0, 1.0, 1000.0, 50.0, 100.0) as CircuitResult.Ok).value
    assertTrue(tp.isReciprocal)
    assertTrue(tp.isSymmetric)
    assertTrue(tp.yMatrix != null && tp.hMatrix != null && tp.abcdMatrix != null && tp.cascadedAbcd != null)
    val det = tp.detAbcd!!
    assertTrue("Reciprocal ABCD must have det == 1", abs(det.re - 1.0) < 1e-9 && abs(det.im) < 1e-9)
  }
}
