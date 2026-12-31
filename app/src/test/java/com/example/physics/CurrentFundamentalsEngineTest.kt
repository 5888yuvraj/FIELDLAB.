package com.example.physics

import com.example.physics.circuits.CurrentFundamentalsFacade
import com.example.physics.circuits.CurrentFundamentalsFacade.CurrentProfile
import com.example.physics.circuits.CurrentFundamentalsFacade.MaterialPreset
import com.example.physics.circuits.CurrentFundamentalsFacade.ViDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class CurrentFundamentalsEngineTest {

  @Test
  fun currentConventionalDriftMobilityAndChargeIntegral() {
    // C1: I = Q / t
    val cur = CurrentFundamentalsFacade.evaluateCurrent(12.0, 4.0)
    assertEquals(3.0, cur.currentA, 1e-12)
    assertTrue(cur.electronsPerSecond > 1e19)

    // C2: Conventional vs electron direction
    val pos = CurrentFundamentalsFacade.evaluateConventionalVsElectron(2.0, 2.0)
    assertTrue(pos.conventionalDirection.startsWith("Right"))
    assertTrue(pos.electronFlowDirection.startsWith("Left"))
    val neg = CurrentFundamentalsFacade.evaluateConventionalVsElectron(-2.0, 2.0)
    assertTrue(neg.conventionalDirection.startsWith("Left"))
    assertTrue(neg.electronFlowDirection.startsWith("Right"))

    // C3, C4, C5: J, v_d, mobility
    val drift = CurrentFundamentalsFacade.evaluateDrift(5.0, 2.0, MaterialPreset.COPPER)
    assertEquals(2.5e6, drift.summary.currentDensityAPerM2, 1e-3)
    assertTrue(drift.summary.driftVelocityMPerS > 0.0 && drift.summary.driftVelocityMPerS < 1e-2)
    assertTrue((drift.summary.mobilityM2PerVS ?: 0.0) > 0.0)

    // C6: Trapezoidal integration Q(t)
    val cConst = CurrentFundamentalsFacade.evaluateChargeIntegral(CurrentProfile.CONSTANT, 3.0, 4.0)
    assertEquals(12.0, cConst.totalChargeC, 1e-9)

    val cRamp = CurrentFundamentalsFacade.evaluateChargeIntegral(CurrentProfile.LINEAR_RAMP, 4.0, 5.0)
    assertEquals(10.0, cRamp.totalChargeC, 1e-9)

    val cSine = CurrentFundamentalsFacade.evaluateChargeIntegral(CurrentProfile.SINUSOIDAL, 2.0, PI)
    assertEquals(4.0, cSine.totalChargeC, 1e-2)
  }

  @Test
  fun materialsConductivityResistivityResistanceOhmsLawAndViCurves() {
    // C7, C8, C9: Materials span >20 decades, sigma * rho = 1
    val cu = CurrentFundamentalsFacade.evaluateMaterialProperty(MaterialPreset.COPPER)
    val si = CurrentFundamentalsFacade.evaluateMaterialProperty(MaterialPreset.SILICON_INTRINSIC)
    val ptfe = CurrentFundamentalsFacade.evaluateMaterialProperty(MaterialPreset.PTFE)
    assertTrue(cu.conductivitySPerM > si.conductivitySPerM)
    assertTrue(si.conductivitySPerM > ptfe.conductivitySPerM)
    assertTrue(cu.reciprocalResidual < 1e-12)

    // C10: R = rho * L / A scaling
    val res = CurrentFundamentalsFacade.evaluateResistance(MaterialPreset.NICHROME, 10.0, 1.0)
    assertEquals(11.0, res.resistanceOhm, 1e-9)
    assertEquals(2.0 * res.resistanceOhm, res.doubleLengthResistanceOhm, 1e-9)
    assertEquals(0.5 * res.resistanceOhm, res.doubleAreaResistanceOhm, 1e-9)

    // C11: Ohm's law
    val ohm = CurrentFundamentalsFacade.evaluateOhmsLaw(24.0, 12.0)
    assertEquals(2.0, ohm.currentA, 1e-12)
    assertEquals(48.0, ohm.powerW, 1e-12)

    // C12: V-I curves
    val ohmic = CurrentFundamentalsFacade.evaluateViCurve(ViDevice.OHMIC, 20.0, 5.0)
    assertTrue(ohmic.isLinear)
    assertEquals(ohmic.staticResistanceOhm, ohmic.dynamicResistanceOhm, 1e-3)

    val filament = CurrentFundamentalsFacade.evaluateViCurve(ViDevice.FILAMENT, 20.0, 6.0)
    assertFalse(filament.isLinear)
    assertTrue(filament.dynamicResistanceOhm > filament.staticResistanceOhm)

    val diode = CurrentFundamentalsFacade.evaluateViCurve(ViDevice.DIODE, 20.0, 0.7)
    assertFalse(diode.isLinear)
    assertTrue(diode.operatingCurrentA.isFinite() && diode.operatingCurrentA > 0.0)
  }
}
