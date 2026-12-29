package com.example.physics.circuits

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.HarmonicConvention
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.Phasors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircuitsAndMnaEngineTest {
  private fun <T> ok(res: CircuitResult<T>): T = when (res) {
    is CircuitResult.Ok -> res.value
    is CircuitResult.Err -> throw AssertionError("Unexpected CircuitFailure: ${res.failure}")
  }

  @Test
  fun dcEquivalentsTheoremsAndKirchhoff() {
    val drift = ok(CircuitAnalysisEngine.driftSummary(1.0, 1e-6, 8.5e28, PhysicalConstants.ELEMENTARY_CHARGE_E, 5.96e7))
    assertEquals(1e6, drift.currentDensityAPerM2, 1e-6)
    assertTrue(drift.driftVelocityMPerS in 1e-5..1e-3 && drift.mobilityM2PerVS!! > 0.0)

    assertEquals(10.0, ok(CircuitAnalysisEngine.seriesSum(doubleArrayOf(2.0, 3.0, 5.0))), 1e-12)
    assertEquals(2.0, ok(CircuitAnalysisEngine.parallelSum(doubleArrayOf(4.0, 4.0))), 1e-12)
    assertEquals(5.0, ok(CircuitAnalysisEngine.voltageDivider(10.0, 100.0, 100.0)), 1e-12)
    val iDiv = ok(CircuitAnalysisEngine.currentDivider(6.0, doubleArrayOf(2.0, 4.0)))
    assertEquals(4.0, iDiv[0], 1e-12)
    assertEquals(2.0, iDiv[1], 1e-12)

    // Star-Delta round trip: Δ -> Y -> Δ
    val dOrig = ThreeTerminalImpedances(30.0, 60.0, 90.0)
    val y = ok(CircuitAnalysisEngine.deltaToStar(dOrig))
    val dBack = ok(CircuitAnalysisEngine.starToDelta(y))
    assertEquals(dOrig.r1, dBack.r1, 1e-11)
    assertEquals(dOrig.r2, dBack.r2, 1e-11)
    assertEquals(dOrig.r3, dBack.r3, 1e-11)

    // Parallel unequal cells (Millman)
    val cellEq = ok(CircuitAnalysisEngine.cellsInParallel(listOf(BatteryCell(12.0, 2.0), BatteryCell(6.0, 2.0))))
    assertEquals(9.0, cellEq.emfV, 1e-12)
    assertEquals(1.0, cellEq.internalResistanceOhm, 1e-12)

    // Thévenin <-> Norton <-> Max power transfer
    val th = ok(CircuitAnalysisEngine.theveninFromOpenAndShort(12.0, 3.0))
    assertEquals(4.0, th.resistanceOhm, 1e-12)
    assertEquals(9.0, th.maxPowerLoadW, 1e-12)
    val norton = ok(CircuitAnalysisEngine.theveninToNorton(th))
    assertEquals(3.0, norton.currentA, 1e-12)
    val thBack = ok(CircuitAnalysisEngine.nortonToThevenin(norton))
    assertEquals(th.voltageV, thBack.voltageV, 1e-12)

    // Wheatstone bridge balanced vs unbalanced
    val bal = ok(CircuitAnalysisEngine.wheatstoneBridge(10.0, 100.0, 200.0, 300.0, 600.0, 50.0))
    assertTrue(bal.isBalanced)
    assertEquals(0.0, bal.detectorCurrentA, 1e-12)
    val unbal = ok(CircuitAnalysisEngine.wheatstoneBridge(10.0, 100.0, 100.0, 100.0, 200.0, 100.0))
    assertFalse(unbal.isBalanced)
    assertTrue(abs(unbal.detectorCurrentA) > 1e-3)

    // Meter extensions & nodal solve
    assertEquals(1.0, ok(CircuitAnalysisEngine.ammeterShunt(9.0, 0.1, 1.0)).resistorOhm, 1e-12)
    assertEquals(990.0, ok(CircuitAnalysisEngine.voltmeterMultiplier(10.0, 0.01, 10.0)).resistorOhm, 1e-12)
    val aMat = (DenseMatrix.fromRows(arrayOf(doubleArrayOf(2.0, -1.0), doubleArrayOf(-1.0, 3.0))) as LinearAlgebraResult.Ok).value
    val xSol = ok(CircuitAnalysisEngine.solveLinearSystem(aMat, doubleArrayOf(1.0, 2.0)))
    assertEquals(1.0, xSol[0], 1e-12)
    assertEquals(1.0, xSol[1], 1e-12)
    assertTrue(CircuitAnalysisEngine.checkKirchhoffSum(doubleArrayOf(3.0, -1.0, -2.0)).first)
  }

  @Test
  fun transientsAcPowerTwoPortFiltersAndThreePhase() {
    val rc = ok(CircuitAnalysisEngine.rcStepResponse(1000.0, 1e-6, 10.0, 0.0, 1e-3))
    assertEquals(10.0 * (1.0 - kotlin.math.exp(-1.0)), rc.capacitorVoltageOrInductorCurrent, 1e-12)

    val rl = ok(CircuitAnalysisEngine.rlStepResponse(10.0, 0.1, 20.0, 0.0, 0.01))
    assertEquals(2.0 * (1.0 - kotlin.math.exp(-1.0)), rl.capacitorVoltageOrInductorCurrent, 1e-12)

    // All 4 RLC damping regimes
    val undamped = ok(CircuitAnalysisEngine.seriesRlcStepResponse(0.0, 1.0, 1.0, 0.0, 1.0, 0.0, PI / 2.0))
    assertEquals(RlcDampingRegime.UNDAMPED, undamped.regime)
    assertEquals(0.0, undamped.capacitorVoltageAtTV, 1e-12)
    assertEquals(RlcDampingRegime.CRITICALLY_DAMPED, ok(CircuitAnalysisEngine.seriesRlcStepResponse(2.0, 1.0, 1.0, 1.0, 0.0, 0.0, 1.0)).regime)
    assertEquals(RlcDampingRegime.UNDERDAMPED, ok(CircuitAnalysisEngine.seriesRlcStepResponse(0.5, 1.0, 1.0, 1.0, 0.0, 0.0, 1.0)).regime)
    assertEquals(RlcDampingRegime.OVERDAMPED, ok(CircuitAnalysisEngine.seriesRlcStepResponse(5.0, 1.0, 1.0, 1.0, 0.0, 0.0, 1.0)).regime)

    // Resonance & complex power & PF correction
    val res = ok(CircuitAnalysisEngine.rlcResonance(10.0, 1e-3, 1e-6))
    val zAtRes = ok(CircuitAnalysisEngine.seriesRlcImpedance(10.0, 1e-3, 1e-6, res.resonantFreqRadPerS))
    assertEquals(10.0, zAtRes.re, 1e-12)
    assertEquals(0.0, zAtRes.im, 1e-9)

    val conv = HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T
    val pwr = CircuitAnalysisEngine.acPowerFromRmsPhasors(Phasors.fromPolar(120.0, 0.0, conv), Phasors.fromPolar(10.0, -PI / 3.0, conv))
    assertEquals(600.0, pwr.realPowerW, 1e-9)
    assertEquals(600.0 * sqrt(3.0), pwr.reactivePowerVar, 1e-9)
    assertEquals(0.5, pwr.powerFactor, 1e-12)
    assertTrue(pwr.isLaggingInductive)

    val pfc = ok(CircuitAnalysisEngine.powerFactorCorrection(10_000.0, 230.0, 50.0, 0.7, 0.95))
    assertTrue(pfc.capacitanceF > 0.0 && pfc.correctedCurrentRmsA < pfc.originalCurrentRmsA)

    // Ideal transformer & coupled inductors
    val tx = ok(CircuitAnalysisEngine.idealTransformer(100.0, 200.0, Complex(120.0, 0.0), Complex(40.0, 0.0)))
    assertEquals(240.0, tx.secondaryVoltageV.re, 1e-12)
    assertEquals(10.0, tx.reflectedPrimaryImpedanceOhm.re, 1e-12)
    val coup = ok(CircuitAnalysisEngine.coupledInductors(1.0, 4.0, 0.5, 100.0))
    assertEquals(1.0, coup.mutualInductanceH, 1e-12)
    assertEquals(7.0, coup.seriesAidingH, 1e-12)

    // Two-port T-network Z -> Y and Z -> ABCD cascade
    val zMat = com.example.physics.foundations.ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(30.0, 0.0), Complex(20.0, 0.0)),
        arrayOf(Complex(20.0, 0.0), Complex(40.0, 0.0)),
      ),
    )
    val zNet = TwoPortNetwork(TwoPortType.Z, zMat, 1000.0)
    val yNet = ok(CircuitAnalysisEngine.twoPortZToY(zNet))
    val prod = zNet.matrix * yNet.matrix
    assertEquals(1.0, prod[0, 0].re, 1e-12)
    assertEquals(0.0, prod[0, 1].abs(), 1e-12)
    val abcd = ok(CircuitAnalysisEngine.twoPortZToAbcd(zNet))
    val cascaded = ok(CircuitAnalysisEngine.cascadeTwoPorts(abcd, abcd))
    assertEquals(2, cascaded.matrix.rows)

    // RC low-pass filter at cutoff frequency f_c = 1 / (2π R C) -> -3.0103 dB, -45°
    val fc = 1.0 / (2.0 * PI * 1000.0 * 1e-6)
    val pt = ok(CircuitAnalysisEngine.rcFilterResponse(1000.0, 1e-6, fc, highPass = false))
    assertEquals(1.0 / sqrt(2.0), pt.magnitude, 1e-12)
    assertEquals(-PI / 4.0, pt.phaseRad, 1e-12)

    // Balanced three-phase Wye & Delta
    val wye = ok(CircuitAnalysisEngine.balancedThreePhase(ThreePhaseConnection.WYE, 400.0, Complex(10.0, 0.0)))
    val delta = ok(CircuitAnalysisEngine.balancedThreePhase(ThreePhaseConnection.DELTA, 400.0, Complex(10.0, 0.0)))
    assertEquals(16_000.0, wye.totalRealPowerW, 1e-8)
    assertEquals(3.0 * wye.totalRealPowerW, delta.totalRealPowerW, 1e-8)

    // Rectifier ripple estimate
    val rect = ok(CircuitAnalysisEngine.idealRectifierSummary(10.0, 50.0, isFullWave = true, 1000.0, 1e-3))
    assertEquals(0.1, rect.peakToPeakRippleWithCapV!!, 1e-12)
  }

  @Test
  fun mna_dcDependentSourcesTopologyAndCsrExport() {
    // 1. Unbalanced Wheatstone bridge cross-checked against CircuitAnalysisEngine
    val bridge = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, 10.0),
        MnaElement.Resistor("R1", 1, 2, 100.0),
        MnaElement.Resistor("R2", 2, 0, 100.0),
        MnaElement.Resistor("R3", 1, 3, 100.0),
        MnaElement.Resistor("R4", 3, 0, 200.0),
        MnaElement.Resistor("RD", 2, 3, 100.0),
      ),
    )
    val dc = ok(MnaCircuitSolver.solveDcOperatingPoint(bridge))
    val ref = ok(CircuitAnalysisEngine.wheatstoneBridge(10.0, 100.0, 100.0, 100.0, 200.0, 100.0))
    val iDetMna = (dc.nodeVoltage(2) - dc.nodeVoltage(3)) / 100.0
    assertEquals(ref.detectorCurrentA, iDetMna, 1e-12)
    assertTrue(dc.residualInfNorm < 1e-12)

    // Sparse CSR export sanity check
    val csr = ok(MnaCircuitSolver.exportDcMatrixCsr(bridge))
    assertEquals(4, csr.rows)
    assertTrue(csr.nnz > 0)

    // 2. Dependent VCVS gain amplifier: V_out = 4 * V_in
    val amp = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vin", 1, 0, 1.5),
        MnaElement.Resistor("Rin", 1, 0, 10_000.0),
        MnaElement.Vcvs("E1", 2, 0, 1, 0, gain = 4.0),
        MnaElement.Resistor("RL", 2, 0, 1000.0),
      ),
    )
    val ampDc = ok(MnaCircuitSolver.solveDcOperatingPoint(amp))
    assertEquals(6.0, ampDc.nodeVoltage(2), 1e-12)
    assertEquals(-0.006, ampDc.branchCurrent("E1"), 1e-12) // Passive sign convention

    // 3. Dependent VCCS transconductance stage: I_out = 2e-3 * 2.0 V = 4 mA into 1 kΩ => -4 V
    val vccsCkt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vctrl", 1, 0, 2.0),
        MnaElement.Vccs("G1", 2, 0, 1, 0, transconductanceS = 2e-3),
        MnaElement.Resistor("RL", 2, 0, 1000.0),
      ),
    )
    assertEquals(-4.0, ok(MnaCircuitSolver.solveDcOperatingPoint(vccsCkt)).nodeVoltage(2), 1e-12)

    // 4. Invalid topologies: floating node, missing ground, conflicting parallel voltage sources
    val floating = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, 5.0),
        MnaElement.Resistor("R1", 2, 3, 100.0),
      ),
    )
    assertTrue(MnaCircuitSolver.solveDcOperatingPoint(floating) is CircuitResult.Err)

    val noGround = MnaCircuit(listOf(MnaElement.Resistor("R1", 1, 2, 100.0)))
    assertTrue(MnaCircuitSolver.solveDcOperatingPoint(noGround) is CircuitResult.Err)

    val conflictV = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, 5.0),
        MnaElement.VoltageSource("V2", 1, 0, 10.0),
      ),
    )
    assertTrue(MnaCircuitSolver.solveDcOperatingPoint(conflictV) is CircuitResult.Err)
  }

  @Test
  fun mna_acFrequencySweepMatchesAnalyticalFilter() {
    val r = 1000.0
    val c = 1e-6
    val ckt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vin", 1, 0, 0.0, acPhasorV = Complex.ONE),
        MnaElement.Resistor("R1", 1, 2, r),
        MnaElement.Capacitor("C1", 2, 0, c),
      ),
    )
    val freqs = doubleArrayOf(20.0, 159.15494309, 1000.0, 5000.0)
    val sweep = ok(MnaCircuitSolver.sweepAc(ckt, freqs))
    for (ac in sweep) {
      val ref = ok(CircuitAnalysisEngine.rcFilterResponse(r, c, ac.frequencyHz, highPass = false))
      assertEquals(ref.transferFunction.re, ac.nodeVoltage(2).re, 1e-11)
      assertEquals(ref.transferFunction.im, ac.nodeVoltage(2).im, 1e-11)
      assertTrue(ac.residualInfNorm < 1e-12)
    }
  }

  @Test
  fun mna_transientsAndInitialConditionsMatchAnalytical() {
    // 1. RC charging from initialVoltageV = 2.0 V toward 10.0 V
    val rcCkt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, 10.0),
        MnaElement.Resistor("R1", 1, 2, 1000.0),
        MnaElement.Capacitor("C1", 2, 0, 1e-6, initialVoltageV = 2.0),
      ),
    )
    val rcTrap = ok(MnaCircuitSolver.solveTransient(rcCkt, tStopS = 2e-3, dtS = 1e-5, method = TransientMethod.TRAPEZOIDAL_BE_STARTUP))
    val rcBe = ok(MnaCircuitSolver.solveTransient(rcCkt, tStopS = 2e-3, dtS = 1e-5, method = TransientMethod.BACKWARD_EULER))
    val vRef = ok(CircuitAnalysisEngine.rcStepResponse(1000.0, 1e-6, 10.0, 2.0, 2e-3)).capacitorVoltageOrInductorCurrent
    assertEquals(vRef, rcTrap.copyNodeTrace(2).last(), 1e-3)
    assertEquals(vRef, rcBe.copyNodeTrace(2).last(), 2e-2)

    // Defensive copy check
    val traceCopy = rcTrap.copyNodeTrace(2)
    traceCopy[0] = -999.0
    assertEquals(2.0, rcTrap.copyNodeTrace(2)[0], 1e-12)

    // 2. RL decay from initialCurrentA = 2.0 A with V_s = 0
    val rlCkt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V0", 1, 0, 0.0),
        MnaElement.Resistor("R1", 1, 2, 10.0),
        MnaElement.Inductor("L1", 2, 0, 0.1, initialCurrentA = 2.0),
      ),
    )
    val rlRes = ok(MnaCircuitSolver.solveTransient(rlCkt, tStopS = 0.02, dtS = 1e-4, method = TransientMethod.TRAPEZOIDAL_BE_STARTUP))
    val iRef = ok(CircuitAnalysisEngine.rlStepResponse(10.0, 0.1, 0.0, 2.0, 0.02)).capacitorVoltageOrInductorCurrent
    assertEquals(iRef, rlRes.copyBranchTrace("L1").last(), 1e-3)

    // 3. Underdamped series RLC step response verified against closed-form analytical solution
    val rlcCkt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vs", 1, 0, 10.0),
        MnaElement.Resistor("R", 1, 2, 20.0),
        MnaElement.Inductor("L", 2, 3, 0.01),
        MnaElement.Capacitor("C", 3, 0, 1e-6),
      ),
    )
    val rlcTrap = ok(MnaCircuitSolver.solveTransient(rlcCkt, tStopS = 5e-4, dtS = 1e-6, method = TransientMethod.TRAPEZOIDAL_BE_STARTUP))
    val rlcRef = ok(CircuitAnalysisEngine.seriesRlcStepResponse(20.0, 0.01, 1e-6, 10.0, 0.0, 0.0, 5e-4))
    assertEquals(rlcRef.capacitorVoltageAtTV, rlcTrap.copyNodeTrace(3).last(), 5e-2)
  }

  @Test
  fun mna_nonlinearShockleyDiodeDcFailureAndRectifierTransient() {
    val diode = ShockleyDiodeDevice(saturationCurrentA = 1e-12, idealityFactorN = 1.0, temperatureK = 300.0)
    val forwardCkt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, 5.0),
        MnaElement.Resistor("R1", 1, 2, 1000.0),
        MnaElement.NonlinearBranch("D1", 2, 0, diode),
      ),
    )
    val fwd = ok(MnaCircuitSolver.solveDcOperatingPoint(forwardCkt))
    val vd = fwd.nodeVoltage(2)
    val iRes = (5.0 - vd) / 1000.0
    val iDio = diode.evaluate(vd).currentA
    assertTrue("Expected forward diode drop ~0.55–0.7 V, got $vd", vd in 0.5..0.75)
    assertEquals(iRes, iDio, 1e-10)
    assertEquals(MnaStatus.CONVERGED, fwd.status)

    // Reverse bias
    val revCkt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, -5.0),
        MnaElement.Resistor("R1", 1, 2, 1000.0),
        MnaElement.NonlinearBranch("D1", 2, 0, diode),
      ),
    )
    val rev = ok(MnaCircuitSolver.solveDcOperatingPoint(revCkt))
    assertEquals(-5.0, rev.nodeVoltage(2), 1e-6)

    // Deliberate iteration budget exhaustion returns ConvergenceFailure
    val failRes = MnaCircuitSolver.solveDcOperatingPoint(forwardCkt, MnaOptions(maxNewtonIterations = 1))
    assertTrue(failRes is CircuitResult.Err)

    // Half-wave rectifier + RC smoothing filter transient simulation (C85)
    val rectCkt = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vac", 1, 0, 0.0, waveform = { t -> 10.0 * sin(2.0 * PI * 50.0 * t) }),
        MnaElement.NonlinearBranch("D1", 1, 2, diode),
        MnaElement.Resistor("RL", 2, 0, 1000.0),
        MnaElement.Capacitor("Cf", 2, 0, 100e-6),
      ),
    )
    val rectTr = ok(MnaCircuitSolver.solveTransient(rectCkt, tStopS = 0.04, dtS = 2e-4, method = TransientMethod.BACKWARD_EULER))
    val vOut = rectTr.copyNodeTrace(2)
    val lateMin = vOut.drop(vOut.size / 2).minOrNull()!!
    val lateMax = vOut.drop(vOut.size / 2).maxOrNull()!!
    assertTrue("Expected smoothed positive DC output, got [$lateMin, $lateMax]", lateMin > 5.0 && lateMax < 9.7)
  }
}
