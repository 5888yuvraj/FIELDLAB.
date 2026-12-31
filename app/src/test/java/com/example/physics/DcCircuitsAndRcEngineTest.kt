package com.example.physics

import com.example.physics.circuits.DcCircuitsAndRcFacade
import com.example.physics.circuits.DcCircuitsAndRcFacade.SuperconductorMaterial
import com.example.physics.circuits.DcCircuitsAndRcFacade.TempMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DcCircuitsAndRcEngineTest {

  @Test
  fun c13_c14_c15_nonlinearTempAndSuperconductivityTransitions() {
    val lin = DcCircuitsAndRcFacade.evaluateLinearVsNonlinear(20.0, 6.0)
    assertEquals(20.0, lin.ohmicStaticROhm, 1e-12)
    assertTrue("Filament dynamic resistance should exceed static under heating", lin.filamentDynamicROhm > lin.filamentStaticROhm)
    assertTrue("Diode dynamic resistance should be finite and positive in forward bias", lin.diodeDynamicROhm.isFinite() && lin.diodeDynamicROhm > 0.0)

    val cuHot = DcCircuitsAndRcFacade.evaluateTempResistance(TempMaterial.COPPER, 100.0, 120.0)
    val ntcHot = DcCircuitsAndRcFacade.evaluateTempResistance(TempMaterial.NTC_THERMISTOR, 100.0, 120.0)
    assertTrue("PTC metal resistance increases with T", cuHot.currentResistanceOhm > 100.0)
    assertTrue("NTC thermistor resistance decreases with T", ntcHot.currentResistanceOhm < 100.0)

    val pbSc = DcCircuitsAndRcFacade.evaluateSuperconductivity(SuperconductorMaterial.LEAD, 4.2, 0.02, 0.3)
    assertTrue(pbSc.isSuperconducting)
    assertEquals(0.0, pbSc.effectiveResistanceOhm, 1e-15)

    val pbHot = DcCircuitsAndRcFacade.evaluateSuperconductivity(SuperconductorMaterial.LEAD, 10.0, 0.02, 0.3)
    assertFalse(pbHot.isSuperconducting)
    assertTrue(pbHot.effectiveResistanceOhm > 0.0)

    val nbVortex = DcCircuitsAndRcFacade.evaluateSuperconductivity(SuperconductorMaterial.NIOBIUM, 4.2, 0.22, 0.3)
    assertTrue(nbVortex.isSuperconducting)
    assertTrue(nbVortex.isVortexMixedState)

    val overCurrent = DcCircuitsAndRcFacade.evaluateSuperconductivity(SuperconductorMaterial.LEAD, 4.2, 0.01, 1.1)
    assertFalse(overCurrent.isSuperconducting)
  }

  @Test
  fun c16_to_c23_sourcesCellsAndResistorNetworks() {
    val src = DcCircuitsAndRcFacade.evaluateRealSource(12.0, 2.0, 10.0)
    assertEquals(1.0, src.currentA, 1e-12)
    assertEquals(10.0, src.terminalVoltageV, 1e-12)
    assertTrue(src.powerResidualW < 1e-12)

    val short = DcCircuitsAndRcFacade.evaluateRealSource(12.0, 2.0, 0.0)
    assertTrue(short.isShortCircuit)
    assertEquals(0.0, short.terminalVoltageV, 1e-12)
    assertEquals(6.0, short.currentA, 1e-12)

    val aid = DcCircuitsAndRcFacade.evaluateCellsInSeries(6.0, 1.0, 4.0, 1.0, false, 8.0)
    val opp = DcCircuitsAndRcFacade.evaluateCellsInSeries(6.0, 1.0, 4.0, 1.0, true, 8.0)
    assertEquals(10.0, aid.equivalentEmfV, 1e-12)
    assertEquals(2.0, opp.equivalentEmfV, 1e-12)
    assertEquals(2.0, opp.equivalentROhm, 1e-12)

    val badPar = DcCircuitsAndRcFacade.evaluateCellsInParallel(6.0, 0.0, 5.0, 0.0, 10.0)
    assertFalse("Conflicting ideal r=0 parallel cells must be rejected", badPar.isValid)

    val goodPar = DcCircuitsAndRcFacade.evaluateCellsInParallel(6.0, 1.0, 6.0, 1.0, 5.5)
    assertTrue(goodPar.isValid)
    assertEquals(6.0, goodPar.equivalentEmfV, 1e-12)
    assertEquals(0.5, goodPar.equivalentROhm, 1e-12)
    assertTrue(goodPar.kclResidualA < 1e-12)

    val ser = DcCircuitsAndRcFacade.evaluateSeriesResistors(12.0, 10.0, 20.0, 30.0)
    assertEquals(60.0, ser.rEqOhm, 1e-12)
    assertTrue(ser.kvlResidualV < 1e-12)

    val par = DcCircuitsAndRcFacade.evaluateParallelResistors(6.0, 6.0, 12.0, 12.0)
    assertEquals(3.0, par.rEqOhm, 1e-12)
    assertTrue(par.kclResidualA < 1e-12)

    val bridge = DcCircuitsAndRcFacade.evaluateMixedNetwork(12.0, 10.0, 20.0, 30.0, 40.0, 15.0, true)
    assertTrue(bridge.isIrreducibleBridge)
    assertTrue("MNA and Δ→Y must agree to machine precision", bridge.residualOhm < 1e-9)
  }

  @Test
  fun c24_to_c33_kirchhoffMeshNodalBridgesAndMeters() {
    val kcl = DcCircuitsAndRcFacade.evaluateKclJunction(12.0, 10.0, 20.0, 30.0)
    assertTrue(kcl.isSatisfied)
    assertTrue(kotlin.math.abs(kcl.signedSumA) < 1e-10)

    val loops = DcCircuitsAndRcFacade.evaluateTwoLoopAnalysis(12.0, 6.0, 10.0, 15.0, 20.0)
    assertTrue(loops.isSatisfied)
    assertTrue("LU mesh vs MNA nodal mismatch", loops.meshVsMnaErrorV < 1e-10)
    assertTrue(loops.kvlLoop1ResidualV < 1e-10)
    assertTrue(loops.kvlLoop2ResidualV < 1e-10)

    val bal = DcCircuitsAndRcFacade.evaluateWheatstone(10.0, 100.0, 200.0, 50.0, 100.0)
    assertTrue(bal.bridge.isBalanced)
    assertTrue(bal.crossCheckErrorA < 1e-10)

    val unbal = DcCircuitsAndRcFacade.evaluateWheatstone(10.0, 100.0, 100.0, 100.0, 150.0)
    assertFalse(unbal.bridge.isBalanced)
    assertTrue(unbal.crossCheckErrorA < 1e-10)

    val mb = DcCircuitsAndRcFacade.evaluateMeterBridge(10.0, 50.0, 0.0, 0.0)
    assertEquals(10.0, mb.unknownROhm, 1e-12)
    assertEquals(1.0, mb.sensitivityFactor, 1e-12)

    val badPot = DcCircuitsAndRcFacade.evaluatePotentiometer(2.0, 3.0, 1.5, 10.0, 1.0)
    assertFalse(badPot.isValid)

    val okPot = DcCircuitsAndRcFacade.evaluatePotentiometer(6.0, 3.0, 1.5, 10.0, 2.0)
    assertTrue(okPot.isValid)
    assertEquals(2.0, okPot.emfRatio, 1e-12)
    assertEquals(2.0, okPot.internalROhm, 1e-10)

    val galvOver = DcCircuitsAndRcFacade.evaluateGalvanometer(100.0, 1.0, 1.5)
    assertTrue(galvOver.isOverRange)

    val loading = DcCircuitsAndRcFacade.evaluateMeterLoading(12.0, 20.0, 100.0, 2.0, 1000.0)
    assertTrue("Ammeter loading error must be negative", loading.ammeterErrorPct < 0.0)
    assertTrue("Voltmeter loading error must be negative", loading.voltmeterErrorPct < 0.0)
  }

  @Test
  fun c34_to_c42_powerTheoremsAndRcTransientMnaCrossCheck() {
    val pwr = DcCircuitsAndRcFacade.evaluatePowerJouleEnergy(120.0, 24.0, 2.0, 0.15, false)
    assertEquals(600.0, pwr.powerW, 1e-10)
    assertEquals(1.2, pwr.energyKwh, 1e-10)
    assertEquals(-600.0, pwr.sourcePowerW, 1e-10)

    val mpt = DcCircuitsAndRcFacade.evaluateMaxPowerTransfer(12.0, 20.0, 20.0)
    assertEquals(mpt.maxPowerW, mpt.loadPowerW, 1e-12)
    assertEquals(50.0, mpt.efficiencyPct, 1e-12)

    val thn = DcCircuitsAndRcFacade.evaluateTheveninNorton(18.0, 12.0, 24.0, 10.0, 18.0)
    assertEquals(12.0, thn.thevenin.voltageV, 1e-6)
    assertEquals(18.0, thn.thevenin.resistanceOhm, 1e-6)
    assertTrue("Thevenin/Norton must match loaded MNA circuit", thn.equivalenceErrorA < 1e-6)

    val sup = DcCircuitsAndRcFacade.evaluateSuperposition(12.0, 0.5, 10.0, 20.0, 0.02)
    assertTrue(sup.hasActiveDependentSource)
    assertTrue("Superposition with active VCCS must hold linearly", sup.residualV < 1e-10)

    // C41: Charging — analytic vs MNA Trap-BE and 50/50 energy split at 5*tau
    val chg = DcCircuitsAndRcFacade.evaluateRcTransient(true, 10.0, 1000.0, 100.0, 5.0, true)
    assertTrue("Max MNA Trap-BE error should stay tiny: ${chg.maxMnaErrorV}", chg.maxMnaErrorV < 0.08)
    assertTrue(chg.energyBalanceResidualMj < 1e-9)
    assertEquals(chg.storedEnergyMj, chg.resistorHeatMj, 0.15)
    assertTrue(chg.probeCurrentMa > 0.0)

    // C42: Discharging — signed negative current, energy conservation, Backward Euler check
    val dcg = DcCircuitsAndRcFacade.evaluateRcTransient(false, 10.0, 1000.0, 100.0, 1.0, false)
    assertTrue("Max MNA BE error bounded: ${dcg.maxMnaErrorV}", dcg.maxMnaErrorV < 0.15)
    assertTrue(dcg.energyBalanceResidualMj < 1e-9)
    assertTrue("Discharge current must be negative", dcg.probeCurrentMa < 0.0)
  }
}
