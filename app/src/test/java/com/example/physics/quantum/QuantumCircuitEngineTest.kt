package com.example.physics.quantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.QuantumOperators
import com.example.physics.math.Complex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class QuantumCircuitEngineTest {

  @Test
  fun gatesAreUnitaryAndTruthTablesMatch() {
    val gates1 = listOf(
      QuantumGate.I, QuantumGate.X, QuantumGate.Y, QuantumGate.Z,
      QuantumGate.H, QuantumGate.S, QuantumGate.T,
      QuantumGate.phase(0.73), QuantumGate.rx(1.1), QuantumGate.ry(0.8), QuantumGate.rz(-0.4),
      QuantumGate.u3(0.9, 0.3, -1.2), QuantumGate.sqrtX(),
    )
    for (g in gates1) {
      assertTrue("${g.name} should be unitary", g.isUnitary())
      val roundTrip = g.compose(g.adjoint()).matrix
      assertTrue((roundTrip - ComplexMatrix.identity(2)).normFrobenius() < 1e-10)
    }
    val gates23 = listOf(
      QuantumGate.CNOT, QuantumGate.CZ, QuantumGate.SWAP,
      QuantumGate.controlledPhase(PI / 4.0), QuantumGate.TOFFOLI,
    )
    for (g in gates23) {
      assertTrue("${g.name} should be unitary", g.isUnitary())
    }

    // CNOT |10⟩ = |11⟩ (big-endian: |10⟩ is index 2, |11⟩ is index 3)
    var cnotCircuit = QuantumCircuitEngine.emptyCircuit(2).getOrThrow()
    cnotCircuit = cnotCircuit.append(QuantumGate.X, 0).getOrThrow()
    cnotCircuit = cnotCircuit.append(QuantumGate.CNOT, 0, 1).getOrThrow()
    val cnotRes = QuantumCircuitEngine.simulateStateVector(cnotCircuit).getOrThrow()
    assertEquals(1.0, cnotRes.probabilityOfBasisState(3), 1e-12)

    // CZ |11⟩ = -|11⟩
    var czCircuit = QuantumCircuitEngine.emptyCircuit(2).getOrThrow()
    czCircuit = czCircuit.append(QuantumGate.X, 0).getOrThrow()
    czCircuit = czCircuit.append(QuantumGate.X, 1).getOrThrow()
    czCircuit = czCircuit.append(QuantumGate.CZ, 0, 1).getOrThrow()
    val czRes = QuantumCircuitEngine.simulateStateVector(czCircuit).getOrThrow()
    assertEquals(-1.0, czRes.copyAmplitudes()[3].re, 1e-12)

    // SWAP |10⟩ = |01⟩ (index 2 -> index 1)
    var swapCircuit = QuantumCircuitEngine.emptyCircuit(2).getOrThrow()
    swapCircuit = swapCircuit.append(QuantumGate.X, 0).getOrThrow()
    swapCircuit = swapCircuit.append(QuantumGate.SWAP, 0, 1).getOrThrow()
    val swapRes = QuantumCircuitEngine.simulateStateVector(swapCircuit).getOrThrow()
    assertEquals(1.0, swapRes.probabilityOfBasisState(1), 1e-12)

    // TOFFOLI |110⟩ = |111⟩ (index 6 -> index 7)
    var ccxCircuit = QuantumCircuitEngine.emptyCircuit(3).getOrThrow()
    ccxCircuit = ccxCircuit.append(QuantumGate.X, 0).getOrThrow()
    ccxCircuit = ccxCircuit.append(QuantumGate.X, 1).getOrThrow()
    ccxCircuit = ccxCircuit.append(QuantumGate.TOFFOLI, 0, 1, 2).getOrThrow()
    val ccxRes = QuantumCircuitEngine.simulateStateVector(ccxCircuit).getOrThrow()
    assertEquals(1.0, ccxRes.probabilityOfBasisState(7), 1e-12)
  }

  @Test
  fun bellGhzEntanglementBlochAndMeasurements() {
    val bell = QuantumCircuitEngine.bellStateCircuit(0).getOrThrow()
    val sv = QuantumCircuitEngine.simulateStateVector(bell).getOrThrow()
    assertEquals(0.5, sv.probabilityOfBasisState(0), 1e-12)
    assertEquals(0.5, sv.probabilityOfBasisState(3), 1e-12)
    assertTrue(sv.normalizationError < 1e-12)

    // Reduced single-qubit state of Bell pair is maximally mixed (r = 0)
    val blochBell = QuantumCircuitEngine.singleQubitBlochVector(sv, 0).getOrThrow()
    assertEquals(0.0, blochBell.radius, 1e-12)
    assertFalse(blochBell.isPure)

    // Delegate bipartite entanglement to EF-14
    val dm = QuantumCircuitEngine.simulateDensityMatrix(bell).getOrThrow()
    assertTrue(dm.check.isValid)
    val ent = QuantumCircuitEngine.bipartiteEntanglementDiagnostics(dm.densityMatrix, 2, 2).getOrThrow()
    assertEquals(1.0, ent.entanglementEntropyBits, 1e-6)
    assertEquals(1.0, ent.concurrenceTwoQubit ?: 0.0, 1e-6)
    assertTrue(ent.isMaximallyEntangledEstimate)

    // GHZ-4
    val ghz = QuantumCircuitEngine.ghzStateCircuit(4).getOrThrow()
    val ghzRes = QuantumCircuitEngine.simulateStateVector(ghz).getOrThrow()
    assertEquals(0.5, ghzRes.probabilityOfBasisState(0), 1e-12)
    assertEquals(0.5, ghzRes.probabilityOfBasisState(15), 1e-12)

    // Expectation values & X/Y/Z bases with seeded reproducibility
    var plus = QuantumCircuitEngine.emptyCircuit(1).getOrThrow()
    plus = plus.append(QuantumGate.H, 0).getOrThrow()
    val plusSv = QuantumCircuitEngine.simulateStateVector(plus).getOrThrow()
    assertEquals(1.0, QuantumCircuitEngine.singleQubitExpectation(plusSv, 0, QuantumOperators.PAULI_X).getOrThrow(), 1e-12)
    assertEquals(0.0, QuantumCircuitEngine.singleQubitExpectation(plusSv, 0, QuantumOperators.PAULI_Z).getOrThrow(), 1e-12)
    val plusBloch = QuantumCircuitEngine.singleQubitBlochVector(plusSv, 0).getOrThrow()
    assertEquals(1.0, plusBloch.x, 1e-12)
    assertTrue(plusBloch.isPure)

    // Deterministic X-basis measurement on |+⟩ yields 0
    val plusMeas = plus.appendMeasurement(0, MeasurementBasis.X_HADAMARD).getOrThrow()
    val mRecX = QuantumCircuitEngine.simulateStateVector(plusMeas, seed = 99L).getOrThrow().measurementRecords.single()
    assertEquals(0, mRecX.outcomeBit)
    assertEquals(1.0, mRecX.probability0, 1e-12)

    // Deterministic Y-basis measurement on S·H|0⟩ = |+i⟩ yields 0
    var plusI = QuantumCircuitEngine.emptyCircuit(1).getOrThrow()
    plusI = plusI.append(QuantumGate.H, 0).getOrThrow()
    plusI = plusI.append(QuantumGate.S, 0).getOrThrow()
    plusI = plusI.appendMeasurement(0, MeasurementBasis.Y_CIRCULAR).getOrThrow()
    val mRecY = QuantumCircuitEngine.simulateStateVector(plusI, seed = 17L).getOrThrow().measurementRecords.single()
    assertEquals(0, mRecY.outcomeBit)
    assertEquals(1.0, mRecY.probability0, 1e-12)

    // Seeded Z-basis collapse reproducibility on |+⟩
    val zMeas = plus.appendMeasurement(0, MeasurementBasis.Z_COMPUTATIONAL).getOrThrow()
    val runA = QuantumCircuitEngine.simulateStateVector(zMeas, seed = 2026L).getOrThrow()
    val runB = QuantumCircuitEngine.simulateStateVector(zMeas, seed = 2026L).getOrThrow()
    assertEquals(runA.measurementRecords[0].outcomeBit, runB.measurementRecords[0].outcomeBit)
    val collapsedBit = runA.measurementRecords[0].outcomeBit
    assertEquals(1.0, runA.probabilityOfBasisState(collapsedBit), 1e-12)
  }

  @Test
  fun algorithmsAndCommunicationProtocolsVerify() {
    // Teleportation across multiple states & seeds
    val states = listOf(
      Complex(1.0, 0.0) to Complex(0.0, 0.0),
      Complex(cos(0.6), 0.0) to Complex(sin(0.6) * cos(1.2), sin(0.6) * sin(1.2)),
      Complex(1.0 / sqrt(2.0), 0.0) to Complex(0.0, 1.0 / sqrt(2.0)),
    )
    for ((idx, pair) in states.withIndex()) {
      for (seed in listOf(1L, 7L, 42L, 123L)) {
        val tel = QuantumCircuitEngine.runQuantumTeleportation(pair.first, pair.second, seed + idx).getOrThrow()
        assertEquals(1.0, tel.fidelityWithInput, 1e-10)
      }
    }

    // Superdense coding all 4 classical bit pairs
    for (b0 in 0..1) {
      for (b1 in 0..1) {
        val sdc = QuantumCircuitEngine.runSuperdenseCoding(b0, b1).getOrThrow()
        assertTrue(sdc.success)
        assertEquals(b0, sdc.receivedBit0)
        assertEquals(b1, sdc.receivedBit1)
      }
    }

    // Deutsch–Jozsa constant vs balanced
    val djConst = QuantumCircuitEngine.runDeutschJozsa(4, isBalancedOracle = false).getOrThrow()
    assertTrue(djConst.classifiedConstant)
    assertEquals(1.0, djConst.probabilityAllZeroInput, 1e-10)
    val djBal = QuantumCircuitEngine.runDeutschJozsa(4, isBalancedOracle = true, balancedBitIndex = 2).getOrThrow()
    assertFalse(djBal.classifiedConstant)
    assertEquals(0.0, djBal.probabilityAllZeroInput, 1e-10)

    // Bernstein–Vazirani hidden bitstring recovery
    val bv = QuantumCircuitEngine.runBernsteinVazirani("101101").getOrThrow()
    assertEquals("101101", bv.recoveredBits)
    assertEquals(1.0, bv.successProbability, 1e-10)

    // Grover search: gate-composed (n=3) and exact oracle (n=6)
    val g3Circuit = QuantumCircuitEngine.groverSearchCircuit(3, targetStateIndex = 5).getOrThrow()
    val g3Sv = QuantumCircuitEngine.simulateStateVector(g3Circuit).getOrThrow()
    assertTrue("Gate-composed Grover-3 should peak above 90%", g3Sv.probabilityOfBasisState(5) > 0.90)

    val g6 = QuantumCircuitEngine.runGroverSearch(6, targetStateIndex = 41).getOrThrow()
    assertEquals(6, g6.optimalIterations)
    assertEquals(41, g6.mostLikelyIndex)
    assertTrue("Grover-6 success probability should exceed 95%", g6.targetSuccessProbability > 0.95)

    // QFT / IQFT round-trip fidelity ≈ 1
    var qftRt = QuantumCircuitEngine.qftCircuit(4, inverse = false).getOrThrow()
    qftRt = QuantumCircuitEngine.appendQft(qftRt, IntArray(4) { it }, inverse = true).getOrThrow()
    val initBasis = Array(16) { i -> if (i == 11) Complex.ONE else Complex.ZERO }
    val qftRes = QuantumCircuitEngine.simulateStateVector(qftRt, initialState = initBasis).getOrThrow()
    assertEquals(1.0, QuantumCircuitEngine.pureStateFidelity(initBasis, qftRes.copyAmplitudes()).getOrThrow(), 1e-10)

    // QPE for exact dyadic phases φ = 0.25 and φ = 0.375
    val qpe1 = QuantumCircuitEngine.runPhaseEstimation(countingQubits = 4, targetPhaseTurns = 0.25).getOrThrow()
    assertEquals(0.25, qpe1.estimatedPhaseTurns, 1e-10)
    assertEquals(1.0, qpe1.peakProbability, 1e-10)
    val qpe2 = QuantumCircuitEngine.runPhaseEstimation(countingQubits = 3, targetPhaseTurns = 0.375).getOrThrow()
    assertEquals(0.375, qpe2.estimatedPhaseTurns, 1e-10)
    assertEquals(1.0, qpe2.peakProbability, 1e-10)

    // BB84: 0% QBER without Eve, ~25% QBER with Eve
    val bb84Clean = QuantumCircuitEngine.simulateBb84(numPulses = 2000, eavesdropperPresent = false, seed = 55L).getOrThrow()
    assertEquals(0.0, bb84Clean.estimatedQber, 1e-12)
    assertFalse(bb84Clean.eavesdropperDetectedHeuristic)
    val bb84Eve = QuantumCircuitEngine.simulateBb84(numPulses = 2000, eavesdropperPresent = true, seed = 55L).getOrThrow()
    assertTrue("BB84 QBER with Eve expected near 0.25, got ${bb84Eve.estimatedQber}", abs(bb84Eve.estimatedQber - 0.25) < 0.08)
    assertTrue(bb84Eve.eavesdropperDetectedHeuristic)
  }

  @Test
  fun krausNoiseAndT1T2DelegationVerify() {
    val channels = listOf(
      QuantumCircuitEngine.bitFlipChannel(0.2).getOrThrow(),
      QuantumCircuitEngine.phaseFlipChannel(0.3).getOrThrow(),
      QuantumCircuitEngine.depolarizingChannel(0.4).getOrThrow(),
      QuantumCircuitEngine.amplitudeDampingChannel(0.25).getOrThrow(),
    )
    for (ch in channels) {
      assertTrue("${ch.name} Kraus operators must sum to I", QuantumCircuitEngine.verifyKrausCompleteness(ch))
    }

    // Zero noise preserves |+⟩ pure state; full depolarizing gives I/2
    var zeroNoise = QuantumCircuitEngine.emptyCircuit(1).getOrThrow()
    zeroNoise = zeroNoise.append(QuantumGate.H, 0).getOrThrow()
    zeroNoise = zeroNoise.appendNoise(0, QuantumCircuitEngine.depolarizingChannel(0.0).getOrThrow()).getOrThrow()
    val zeroDm = QuantumCircuitEngine.simulateDensityMatrix(zeroNoise).getOrThrow()
    assertTrue(zeroDm.check.isValid)
    assertEquals(1.0, zeroDm.check.purity, 1e-10)

    var fullAmp = QuantumCircuitEngine.emptyCircuit(1).getOrThrow()
    fullAmp = fullAmp.append(QuantumGate.X, 0).getOrThrow()
    fullAmp = fullAmp.appendNoise(0, QuantumCircuitEngine.amplitudeDampingChannel(1.0).getOrThrow()).getOrThrow()
    val ampDm = QuantumCircuitEngine.simulateDensityMatrix(fullAmp).getOrThrow()
    assertTrue(ampDm.check.isValid)
    assertEquals(1.0, ampDm.densityMatrix[0, 0].re, 1e-12)
    assertEquals(0.0, ampDm.densityMatrix[1, 1].re, 1e-12)

    // EF-14 T1/T2 delegation & T2 > 2*T1 positivity rejection
    val rhoExcited = QuantumCircuitEngine.simulateDensityMatrix(
      QuantumCircuitEngine.emptyCircuit(1).getOrThrow().append(QuantumGate.X, 0).getOrThrow(),
    ).getOrThrow().densityMatrix
    val decayed = QuantumCircuitEngine.applyT1T2Decoherence(rhoExcited, timeS = 1e-5, t1S = 1e-5, t2S = 1.5e-5).getOrThrow()
    assertEquals(Math.exp(-1.0), decayed[1, 1].re, 1e-12)
    assertTrue(QuantumCircuitEngine.applyT1T2Decoherence(rhoExcited, 1e-5, 1e-5, 3e-5) is CircuitResult.Err)
  }

  @Test
  fun qecStabilizersAndErrorLimitsVerify() {
    val commOk = QuantumCircuitEngine.checkStabilizerCommutation(listOf("ZZI", "IZZ")).getOrThrow()
    assertTrue(commOk.allCommute)
    val commBad = QuantumCircuitEngine.checkStabilizerCommutation(listOf("XXI", "IZZ")).getOrThrow()
    assertFalse(commBad.allCommute)
    assertEquals(listOf(0 to 1), commBad.anticommutingPairs)

    // Logical error rate crossover at p = 0.5
    val lowP = QuantumCircuitEngine.repetitionCodeLogicalErrorRate(0.1).getOrThrow()
    assertEquals(0.028, lowP.logicalErrorProbability, 1e-12)
    assertTrue(lowP.improvesOverPhysical)
    val highP = QuantumCircuitEngine.repetitionCodeLogicalErrorRate(0.6).getOrThrow()
    assertFalse(highP.improvesOverPhysical)
    assertTrue(highP.logicalErrorProbability > 0.6)

    val a = Complex(cos(0.45), 0.0)
    val b = Complex(sin(0.45) * cos(0.9), sin(0.45) * sin(0.9))

    // 3-qubit bit-flip code: 0 or 1 error corrects to F=1; 2 errors fail
    val bf0 = QuantumCircuitEngine.runThreeQubitBitFlipCode(a, b, errorQubit = null).getOrThrow()
    assertTrue(bf0.corrected)
    assertEquals(1.0, bf0.fidelityWithLogicalState, 1e-10)
    for (q in 0..2) {
      val bf1 = QuantumCircuitEngine.runThreeQubitBitFlipCode(a, b, errorQubit = q).getOrThrow()
      assertTrue("Bit-flip error on q=$q should be corrected", bf1.corrected)
      assertEquals(1.0, bf1.fidelityWithLogicalState, 1e-10)
    }
    val bf2 = QuantumCircuitEngine.runThreeQubitBitFlipCode(a, b, errorQubit = 0, secondErrorQubit = 1).getOrThrow()
    assertFalse("Distance-3 code must fail on 2-qubit error", bf2.corrected)
    assertTrue(bf2.fidelityWithLogicalState < 0.99)

    // 3-qubit phase-flip code: single Z errors corrected to F=1
    for (q in 0..2) {
      val pf1 = QuantumCircuitEngine.runThreeQubitPhaseFlipCode(a, b, errorQubit = q).getOrThrow()
      assertTrue("Phase-flip error on q=$q should be corrected", pf1.corrected)
      assertEquals(1.0, pf1.fidelityWithLogicalState, 1e-10)
    }

    // Shor [[9,1,3]] code: arbitrary X, Y, Z single-qubit errors corrected to F=1
    for (q in listOf(0, 4, 8)) {
      for (errGate in listOf(QuantumGate.X, QuantumGate.Y, QuantumGate.Z)) {
        val shor = QuantumCircuitEngine.runShorNineQubitCode(a, b, errorQubit = q, errorType = errGate).getOrThrow()
        assertTrue("Shor code must correct ${errGate.name} on q=$q", shor.corrected)
        assertEquals(1.0, shor.fidelityWithLogicalState, 1e-10)
      }
    }
  }

  @Test
  fun guardrailsAndLimitRejectionsVerify() {
    val overSv = QuantumCircuitEngine.emptyCircuit(QuantumCircuitEngine.MAX_STATEVECTOR_QUBITS + 1).getOrThrow()
    assertTrue(QuantumCircuitEngine.simulateStateVector(overSv) is CircuitResult.Err)

    val overDm = QuantumCircuitEngine.emptyCircuit(QuantumCircuitEngine.MAX_DENSITY_QUBITS + 1).getOrThrow()
    assertTrue(QuantumCircuitEngine.simulateDensityMatrix(overDm) is CircuitResult.Err)

    val noisy = QuantumCircuitEngine.emptyCircuit(1).getOrThrow()
      .appendNoise(0, QuantumCircuitEngine.bitFlipChannel(0.1).getOrThrow()).getOrThrow()
    assertTrue(QuantumCircuitEngine.simulateStateVector(noisy) is CircuitResult.Err)

    val c1 = QuantumCircuitEngine.emptyCircuit(2).getOrThrow()
    assertTrue(c1.append(QuantumGate.X, 2) is CircuitResult.Err)
    assertTrue(c1.append(QuantumGate.CNOT, 0, 0) is CircuitResult.Err)
    assertTrue(QuantumCircuitEngine.bellStateCircuit(9) is CircuitResult.Err)
    assertTrue(QuantumCircuitEngine.runBernsteinVazirani("102") is CircuitResult.Err)
    assertTrue(QuantumCircuitEngine.groverSearchCircuit(4, 0) is CircuitResult.Err)
  }
}
