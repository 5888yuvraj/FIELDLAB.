package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.ui.magnetism.MagnetismAdvState
import com.example.ui.magnetism.MagnetismMode
import com.example.ui.magnetism.resetAdvStateForMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmMediumRemediationTest {

  @Test
  fun em36To39_superpositionAndPotentials_respondIndependentlyToGeometryAndProbe() {
    val supA = (CurrentFieldsAndInductionFacade.evaluateSuperposition(10.0, 10.0, 8.0, 0.0, 1.0) as EmResult.Ok).value
    val supSep = (CurrentFieldsAndInductionFacade.evaluateSuperposition(10.0, 10.0, 16.0, 0.0, 1.0) as EmResult.Ok).value
    val supProbe = (CurrentFieldsAndInductionFacade.evaluateSuperposition(10.0, 10.0, 8.0, 2.0, 1.0) as EmResult.Ok).value
    // Square loop center B scales as 1/side
    assertEquals(2.0, supA.bSquareLoopCenterMt / supSep.bSquareLoopCenterMt, 1e-4)
    // Equal same-direction currents cancel at symmetry plane x = 0 and become nonzero off-center
    assertEquals(0.0, supA.bNetMt, 1e-6)
    assertTrue(abs(supProbe.bNetMt) > 0.01)
    assertEquals(supA.squareLoopCurveMt.size, supA.xSweepCm.size)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateSuperposition(10.0, 10.0, 0.2, 0.0) is EmResult.Err)

    // EM38: gauge reference radius r0 shifts A_z by (mu I / 2 pi) ln(r0_b / r0_a)
    val pot1 = (CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(10.0, 5.0, 4.0, 2.0, 1.0, rRefM = 1.0) as EmResult.Ok).value
    val pot2 = (CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(10.0, 5.0, 4.0, 2.0, 1.0, rRefM = 2.0) as EmResult.Ok).value
    val expectedShiftUtM = (PhysicalConstants.VACUUM_PERMEABILITY_MU0 * 10.0 / (2.0 * PI)) * ln(2.0) * 1e6
    assertEquals(expectedShiftUtM, pot2.vectorPotentialAzUtM - pot1.vectorPotentialAzUtM, 1e-6)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(10.0, 5.0, 4.0, 2.0, 1.0, rRefM = 0.0) is EmResult.Err)

    // EM39: scalar potential is odd in axial z and matches zSweepCm range
    val potPosZ = (CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(10.0, 5.0, 6.0, 2.0, 1.0) as EmResult.Ok).value
    val potNegZ = (CurrentFieldsAndInductionFacade.evaluateMagneticPotentials(10.0, 5.0, -6.0, 2.0, 1.0) as EmResult.Ok).value
    assertEquals(-potPosZ.scalarPotentialA, potNegZ.scalarPotentialA, 1e-9)
    assertTrue(potPosZ.zSweepCm.first() < -6.0 && potPosZ.zSweepCm.last() > 6.0)
  }

  @Test
  fun em43_45_51_motionalEmfAndEddyBraking_scaleWithDedicatedGeometryAndMaterial() {
    // EM43: ε = B L v scales linearly with velocity v and rail length L
    val m1 = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(200.0, 5.0, 20.0, 10.0, 2.0, 5.0) as EmResult.Ok).value
    val m2l = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(200.0, 5.0, 40.0, 10.0, 2.0, 5.0) as EmResult.Ok).value
    val m2v = (CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(200.0, 10.0, 20.0, 10.0, 2.0, 5.0) as EmResult.Ok).value
    assertEquals(2.0, m2l.motionalEmfV / m1.motionalEmfV, 1e-9)
    assertEquals(2.0, m2v.motionalEmfV / m1.motionalEmfV, 1e-9)
    assertEquals(0.0, m1.emfVsVCurveV.first(), 1e-12)
    assertTrue(m1.emfVsVCurveV.last() > m1.motionalEmfV)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateMotionalAndInducedE(200.0, 5.0, 0.0, 10.0, 2.0, 5.0) is EmResult.Err)

    // EM45 & EM51: F_drag = σ t A B² v scales linearly with plate thickness and conductivity
    val e1 = (CurrentFieldsAndInductionFacade.evaluateEddyBraking(300.0, 10.0, 2.0, 50.0, 1.0, 20.0) as EmResult.Ok).value
    val e2t = (CurrentFieldsAndInductionFacade.evaluateEddyBraking(300.0, 10.0, 6.0, 50.0, 1.0, 20.0) as EmResult.Ok).value
    val e2s = (CurrentFieldsAndInductionFacade.evaluateEddyBraking(300.0, 10.0, 2.0, 50.0, 1.0, 40.0) as EmResult.Ok).value
    assertEquals(3.0, e2t.brake.brakingForceN / e1.brake.brakingForceN, 1e-9)
    assertEquals(2.0, e2s.brake.brakingForceN / e1.brake.brakingForceN, 1e-9)
    assertTrue(e2t.tauS < e1.tauS)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateEddyBraking(300.0, 10.0, 0.0, 50.0, 1.0, 20.0) is EmResult.Err)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateEddyBraking(300.0, 10.0, 2.0, 50.0, 1.0, 0.0) is EmResult.Err)
  }

  @Test
  fun em46To49_inductanceMutualCouplingAndEnergyDensity_followExactLaws() {
    val i1 = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(200, 50.0, 20.0, 5.0, 0.5, 1.0, turns2 = 200) as EmResult.Ok).value
    val i2n = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(400, 50.0, 20.0, 5.0, 0.5, 1.0, turns2 = 200) as EmResult.Ok).value
    // L1 ∝ N1²
    assertEquals(4.0, i2n.lSolenoidMh / i1.lSolenoidMh, 1e-9)
    // Independent L2 stays constant when only N1 changes, so M = k√(L1 L2) doubles
    assertEquals(i1.lSecondaryMh, i2n.lSecondaryMh, 1e-9)
    assertEquals(2.0, i2n.mutualMh / i1.mutualMh, 1e-9)
    assertEquals(0.5 * sqrt(i2n.lSolenoidMh * i2n.lSecondaryMh), i2n.mutualMh, 1e-9)
    assertTrue(i2n.mutualMh <= i2n.maxMutualMh + 1e-12)
    // Turns sweep is strictly increasing for L vs N
    assertTrue(i1.lSolSweepMh.last() > i1.lSolSweepMh.first())

    // EM49: u_B = B²/(2 μ₀ μ_r) scales as B² and 1/μ_r
    val u1 = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(200, 50.0, 20.0, 5.0, 0.5, 1.0, bFieldOverrideT = 0.5) as EmResult.Ok).value
    val u2b = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(200, 50.0, 20.0, 5.0, 0.5, 1.0, bFieldOverrideT = 1.0) as EmResult.Ok).value
    val u4mu = (CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(200, 50.0, 20.0, 5.0, 0.5, 4.0, bFieldOverrideT = 0.5) as EmResult.Ok).value
    assertEquals(4.0, u2b.energyDensityJPerM3 / u1.energyDensityJPerM3, 1e-9)
    assertEquals(0.25, u4mu.energyDensityJPerM3 / u1.energyDensityJPerM3, 1e-9)
    assertEquals(0.0, u1.uDensityCurveJPerM3.first(), 1e-12)
    assertTrue(CurrentFieldsAndInductionFacade.evaluateInductanceAndEnergy(200, 50.0, 20.0, 5.0, 1.2, 1.0) is EmResult.Err)
  }

  @Test
  fun em62To64_maglevRadialAmbAndDynamicActuator_distinguishBehaviors() {
    // EM62: gainK changes effective stiffness without changing passive negative stiffness
    val mlLow = (EmDevicesAndMaxwellWavesFacade.evaluateMaglevAndBearing(0.5, 0.8, 50.0, 2.0, gainK = 10.0) as EmResult.Ok).value
    val mlHigh = (EmDevicesAndMaxwellWavesFacade.evaluateMaglevAndBearing(0.5, 0.8, 50.0, 2.0, gainK = 2000.0) as EmResult.Ok).value
    assertEquals(mlLow.kPassiveNPerMm, mlHigh.kPassiveNPerMm, 1e-9)
    assertTrue(mlLow.kPassiveNPerMm < 0.0)
    assertTrue(mlHigh.stiffnessNPerMm > mlLow.stiffnessNPerMm)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateMaglevAndBearing(0.5, 0.8, 50.0, 2.0, gainK = -5.0) is EmResult.Err)

    // EM63: radial opposing-pole AMB exhibits zero net passive force at center, unstable low K, stable high K, RPM² unbalance
    val ambCtr = (EmDevicesAndMaxwellWavesFacade.evaluateMagneticBearing(1.0, 0.4, 10.0, 2.0, 0.0, 200.0, 3000.0) as EmResult.Ok).value
    val ambFast = (EmDevicesAndMaxwellWavesFacade.evaluateMagneticBearing(1.0, 0.4, 10.0, 2.0, 0.4, 2000.0, 6000.0) as EmResult.Ok).value
    assertEquals(0.0, ambCtr.fPassiveNetN, 1e-9)
    assertEquals(4.0, ambFast.unbalanceForceN / ambCtr.unbalanceForceN, 1e-6)
    assertTrue(ambFast.isStable)
    assertFalse((EmDevicesAndMaxwellWavesFacade.evaluateMagneticBearing(1.0, 0.4, 10.0, 2.0, 0.4, 1.0, 3000.0) as EmResult.Ok).value.isStable)

    // EM64: dynamic actuator advances armature over time and responds to spring stiffness
    val actSoft = (EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 10.0, 50.0, 3.0, 0.2, 100.0, 2.5) as EmResult.Ok).value
    val actHeavy = (EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 10.0, 50.0, 3.0, 1.0, 100.0, 2.5) as EmResult.Ok).value
    assertTrue(actSoft.dispCurveMm.last() > 0.0)
    assertTrue(actSoft.initialAccelMps2 > actHeavy.initialAccelMps2)
    assertTrue(EmDevicesAndMaxwellWavesFacade.evaluateDynamicActuator(200, 10.0, 50.0, 3.0, 0.0, 100.0, 2.5) is EmResult.Err)
  }

  @Test
  fun em73To76_waveRelationshipsEnergyTransportAndPressure_areExact() {
    val pwVac = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(300.0, 1.0, 1.0, 0.0, 120.0) as EmResult.Ok).value
    val pwDiel = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(300.0, 4.0, 1.0, 0.0, 120.0) as EmResult.Ok).value
    // EM73: E/B == v_phase (no arbitrary 0.72 scaling)
    assertEquals(pwVac.lossy.phaseSpeedMps, pwVac.eOverBRatioMps, 1.0)
    assertEquals(pwDiel.lossy.phaseSpeedMps, pwDiel.eOverBRatioMps, 1.0)
    assertEquals(0.5, pwDiel.lossy.phaseSpeedMps / pwVac.lossy.phaseSpeedMps, 1e-4)
    assertEquals(pwVac.eWaveVPerM[10] / pwVac.lossy.phaseSpeedMps * 1e9, pwVac.bWaveNt[10], 1e-9)

    // EM74: equipartition in lossless medium: <u_E> == <u_B>, and <S> = <u_tot> * v_phase
    assertEquals(pwDiel.uElectricAvgNjPerM3, pwDiel.uMagneticAvgNjPerM3, pwDiel.uElectricAvgNjPerM3 * 1e-6)
    assertEquals(pwDiel.poyntingAvgWPerM2, pwDiel.uTotalAvgNjPerM3 * 1e-9 * pwDiel.lossy.phaseSpeedMps, 1e-5)

    // EM75: lossy medium attenuates Poynting envelope spatially
    val pwLossy = (EmDevicesAndMaxwellWavesFacade.evaluatePlaneWave(300.0, 2.0, 1.0, 0.02, 120.0) as EmResult.Ok).value
    assertTrue(pwLossy.sAvgEnvelopeWPerM2.last() < pwLossy.sAvgEnvelopeWPerM2.first())
    assertTrue(pwLossy.sInstantCurveWPerM2.all { it >= -1e-12 })

    // EM76: reflection pressure is exactly 2x absorption pressure
    assertEquals(2.0, pwVac.radPressureReflectPa / pwVac.radPressureAbsorbPa, 1e-12)
  }

  @Test
  fun em92_em100_em101_nearFarFieldAndBoostedTensor_areAccurate() {
    // EM92: slopes in log-log space satisfy 1/r³, 1/r², 1/r (slope -3, -2, -1)
    val nf = (AdvancedEmFacade.evaluateDipoleNearFarField(300.0, 1.0, true, 0.05) as EmResult.Ok).value
    val dx = nf.logROverLambdaSweep.last() - nf.logROverLambdaSweep.first()
    val reacSlope = (nf.logReactiveCurve.last() - nf.logReactiveCurve.first()) / dx
    val indSlope = (nf.logInductionCurve.last() - nf.logInductionCurve.first()) / dx
    val radSlope = (nf.logRadiationCurve.last() - nf.logRadiationCurve.first()) / dx
    assertEquals(-3.0, reacSlope, 0.05)
    assertEquals(-2.0, indSlope, 0.05)
    assertEquals(-1.0, radSlope, 0.05)
    assertTrue(nf.regionLabel.contains("Near-Field"))
    val nfFar = (AdvancedEmFacade.evaluateDipoleNearFarField(300.0, 1.0, true, 15.0) as EmResult.Ok).value
    assertTrue(nfFar.regionLabel.contains("Far-Field"))

    // EM100 & EM101: Boosted tensor differs from pre-boost tensor for β != 0 and preserves invariants
    val rel0 = (AdvancedEmFacade.evaluateRelativisticEm(1.2e7, 0.8, 0.0) as EmResult.Ok).value
    val relB = (AdvancedEmFacade.evaluateRelativisticEm(1.2e7, 0.8, 0.7) as EmResult.Ok).value
    assertEquals(rel0.tensorMatrix[0][2], rel0.tensorAfterMatrix[0][2], 1e-9)
    assertTrue(abs(relB.tensorAfterMatrix[0][2] - relB.tensorMatrix[0][2]) > 1e-4)
    assertEquals(relB.inv1Before, relB.inv1After, 1e-9 * abs(relB.inv1Before).coerceAtLeast(1.0))
    assertEquals(relB.inv2Before, relB.inv2After, 1e-9 * abs(relB.inv2Before).coerceAtLeast(1.0))
    assertTrue(abs(relB.boosted.ePrimeVPerM.y - 1.2e7) > 1e5)

    // Scoped reset isolation for newly added state fields
    val modified = MagnetismAdvState(wireSepCm = 17.0, railLenCm = 80.0, plateThicknessMm = 9.0, maglevGainK = 95.0, antennaRangeM = 12.0)
    val afterMotionalReset = resetAdvStateForMode(MagnetismMode.MOTIONAL_EMF, modified)
    assertEquals(MagnetismAdvState().railLenCm, afterMotionalReset.railLenCm, 1e-12)
    assertEquals(17.0, afterMotionalReset.wireSepCm, 1e-12)
    assertEquals(9.0, afterMotionalReset.plateThicknessMm, 1e-12)
    assertEquals(95.0, afterMotionalReset.maglevGainK, 1e-12)
    assertEquals(12.0, afterMotionalReset.antennaRangeM, 1e-12)
  }
}
