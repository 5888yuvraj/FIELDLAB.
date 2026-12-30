package com.example.physics.quantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.math.Complex

/**
 * Unified pure Kotlin/JVM engine for quantum circuits, algorithms, noise channels, and
 * small-scale quantum error correction (`QuantumCircuitEngine`).
 *
 * **Authoritative curriculum scope:** Branch Q group **`Q-I`**
 * (`Quantum information and quantum technologies`, `Q121–Q135`, `INCOMPLETE_GROUPED_DESCRIPTIONS`).
 * Per `DQI-001`, exact group wording is preserved and no individual Q concept IDs are invented.
 *
 * **Reused foundations (no duplication):**
 * - EF-3: `SeededRng` (deterministic seeded measurement & BB84 sampling)
 * - EF-4: `Complex`, `ComplexMatrix`, `QuantumOperators` (Pauli/H/S/T/CNOT, purity, density checks)
 * - EF-14: `QuantumMechanicsEngine.bipartiteEntanglementDiagnostics` and `applyQubitDecoherenceT1T2`
 *
 * **Explicit qubit ordering & limits:**
 * - Big-endian ordering (`qubit 0` is MSB, `bit = numQubits - 1 - q`).
 * - Pure state-vector simulation: `MAX_STATEVECTOR_QUBITS = 16` (in-place bit-indexed, no dense `2^n × 2^n`).
 * - Mixed density-matrix simulation: `MAX_DENSITY_QUBITS = 6` (dense `64 × 64` max).
 *
 * **Explicitly deferred:** fault-tolerant threshold proofs, scalable surface codes, LDPC/MWPM decoders,
 * general Clifford tableau simulators, hardware architectures, and variational optimizers.
 */
object QuantumCircuitEngine {
  const val MAX_STATEVECTOR_QUBITS: Int = QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS
  const val MAX_DENSITY_QUBITS: Int = QuantumCircuitSimulator.MAX_DENSITY_QUBITS

  // ---- Circuit creation & simulation ----
  fun emptyCircuit(numQubits: Int): CircuitResult<QuantumCircuit> = QuantumCircuit.empty(numQubits)

  fun simulateStateVector(
    circuit: QuantumCircuit,
    initialState: Array<Complex>? = null,
    seed: Long = 42L,
  ): CircuitResult<StateVectorResult> = QuantumCircuitSimulator.simulateStateVector(circuit, initialState, seed)

  fun simulateDensityMatrix(
    circuit: QuantumCircuit,
    initialRho: ComplexMatrix? = null,
    seed: Long = 42L,
  ): CircuitResult<DensityMatrixResult> = QuantumCircuitSimulator.simulateDensityMatrix(circuit, initialRho, seed)

  // ---- Single-qubit & entanglement diagnostics ----
  fun singleQubitExpectation(
    state: StateVectorResult,
    qubit: Int,
    observable: ComplexMatrix,
  ): CircuitResult<Double> = QuantumCircuitSimulator.singleQubitExpectation(state, qubit, observable)

  fun singleQubitBlochVector(state: StateVectorResult, qubit: Int): CircuitResult<BlochVector> =
    QuantumCircuitSimulator.singleQubitBlochVector(state, qubit)

  fun blochVectorFromDensityMatrix(rho2x2: ComplexMatrix): CircuitResult<BlochVector> {
    if (rho2x2.rows != 2 || rho2x2.cols != 2) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("rho2x2 must be 2x2"))
    }
    return CircuitResult.Ok(blochFromDensity(rho2x2))
  }

  fun pureStateFidelity(a: Array<Complex>, b: Array<Complex>): CircuitResult<Double> =
    QuantumCircuitSimulator.pureStateFidelity(a, b)

  /** Delegates bipartite entanglement diagnostics directly to EF-14 [QuantumMechanicsEngine]. */
  fun bipartiteEntanglementDiagnostics(
    rhoAB: ComplexMatrix,
    dimA: Int,
    dimB: Int,
    tol: Double = 1e-9,
  ): CircuitResult<BipartiteEntanglementResult> =
    when (val res = QuantumMechanicsEngine.bipartiteEntanglementDiagnostics(rhoAB, dimA, dimB, tol)) {
      is QuantumResult.Ok -> CircuitResult.Ok(res.value)
      is QuantumResult.Err -> CircuitResult.Err(CircuitFailure.InvalidInput(res.failure.message))
    }

  // ---- State builders & algorithms ----
  fun bellStateCircuit(bellIndex: Int = 0): CircuitResult<QuantumCircuit> =
    QuantumAlgorithmsAndQec.bellStateCircuit(bellIndex)

  fun ghzStateCircuit(numQubits: Int): CircuitResult<QuantumCircuit> =
    QuantumAlgorithmsAndQec.ghzStateCircuit(numQubits)

  fun deutschJozsaCircuit(
    nInputQubits: Int,
    isBalancedOracle: Boolean,
    balancedBitIndex: Int = 0,
  ): CircuitResult<QuantumCircuit> =
    QuantumAlgorithmsAndQec.deutschJozsaCircuit(nInputQubits, isBalancedOracle, balancedBitIndex)

  fun runDeutschJozsa(
    nInputQubits: Int,
    isBalancedOracle: Boolean,
    balancedBitIndex: Int = 0,
  ): CircuitResult<DeutschJozsaResult> =
    QuantumAlgorithmsAndQec.runDeutschJozsa(nInputQubits, isBalancedOracle, balancedBitIndex)

  fun bernsteinVaziraniCircuit(secretBits: String): CircuitResult<QuantumCircuit> =
    QuantumAlgorithmsAndQec.bernsteinVaziraniCircuit(secretBits)

  fun runBernsteinVazirani(secretBits: String): CircuitResult<BernsteinVaziraniResult> =
    QuantumAlgorithmsAndQec.runBernsteinVazirani(secretBits)

  fun optimalGroverIterations(numQubits: Int): Int =
    QuantumAlgorithmsAndQec.optimalGroverIterations(numQubits)

  fun groverSearchCircuit(
    numQubits: Int,
    targetStateIndex: Int,
    iterations: Int? = null,
  ): CircuitResult<QuantumCircuit> =
    QuantumAlgorithmsAndQec.groverSearchCircuit(numQubits, targetStateIndex, iterations)

  fun runGroverSearch(
    numQubits: Int,
    targetStateIndex: Int,
    iterations: Int? = null,
  ): CircuitResult<GroverSearchResult> =
    QuantumAlgorithmsAndQec.runGroverSearch(numQubits, targetStateIndex, iterations)

  fun qftCircuit(numQubits: Int, inverse: Boolean = false): CircuitResult<QuantumCircuit> =
    QuantumAlgorithmsAndQec.qftCircuit(numQubits, inverse)

  fun appendQft(
    circuit: QuantumCircuit,
    qubits: IntArray,
    inverse: Boolean = false,
  ): CircuitResult<QuantumCircuit> = QuantumAlgorithmsAndQec.appendQft(circuit, qubits, inverse)

  fun phaseEstimationCircuit(countingQubits: Int, targetPhaseTurns: Double): CircuitResult<QuantumCircuit> =
    QuantumAlgorithmsAndQec.phaseEstimationCircuit(countingQubits, targetPhaseTurns)

  fun runPhaseEstimation(countingQubits: Int, targetPhaseTurns: Double): CircuitResult<PhaseEstimationResult> =
    QuantumAlgorithmsAndQec.runPhaseEstimation(countingQubits, targetPhaseTurns)

  // ---- Communication protocols ----
  fun runQuantumTeleportation(alpha: Complex, beta: Complex, seed: Long = 42L): CircuitResult<TeleportationResult> =
    QuantumAlgorithmsAndQec.runQuantumTeleportation(alpha, beta, seed)

  fun runSuperdenseCoding(bit0: Int, bit1: Int): CircuitResult<SuperdenseCodingResult> =
    QuantumAlgorithmsAndQec.runSuperdenseCoding(bit0, bit1)

  fun simulateBb84(
    numPulses: Int,
    eavesdropperPresent: Boolean,
    seed: Long = 12345L,
  ): CircuitResult<Bb84SimulationResult> =
    QuantumAlgorithmsAndQec.simulateBb84(numPulses, eavesdropperPresent, seed)

  // ---- Kraus noise channels & EF-14 T1/T2 reuse ----
  fun bitFlipChannel(p: Double): CircuitResult<NoiseChannel> = QuantumAlgorithmsAndQec.bitFlipChannel(p)
  fun phaseFlipChannel(p: Double): CircuitResult<NoiseChannel> = QuantumAlgorithmsAndQec.phaseFlipChannel(p)
  fun depolarizingChannel(p: Double): CircuitResult<NoiseChannel> = QuantumAlgorithmsAndQec.depolarizingChannel(p)
  fun amplitudeDampingChannel(gamma: Double): CircuitResult<NoiseChannel> =
    QuantumAlgorithmsAndQec.amplitudeDampingChannel(gamma)
  fun verifyKrausCompleteness(channel: NoiseChannel, tol: Double = 1e-10): Boolean =
    QuantumAlgorithmsAndQec.verifyKrausCompleteness(channel, tol)
  fun applyT1T2Decoherence(
    rho2x2: ComplexMatrix,
    timeS: Double,
    t1S: Double,
    t2S: Double,
  ): CircuitResult<ComplexMatrix> = QuantumAlgorithmsAndQec.applyT1T2Decoherence(rho2x2, timeS, t1S, t2S)

  // ---- Quantum error correction & stabilizers ----
  fun checkStabilizerCommutation(pauliStrings: List<String>): CircuitResult<StabilizerCommutationResult> =
    QuantumAlgorithmsAndQec.checkStabilizerCommutation(pauliStrings)

  fun repetitionCodeLogicalErrorRate(physicalErrorProbability: Double): CircuitResult<RepetitionCodeErrorRate> =
    QuantumAlgorithmsAndQec.repetitionCodeLogicalErrorRate(physicalErrorProbability)

  fun runThreeQubitBitFlipCode(
    alpha: Complex,
    beta: Complex,
    errorQubit: Int? = null,
    secondErrorQubit: Int? = null,
  ): CircuitResult<QecRecoveryResult> =
    QuantumAlgorithmsAndQec.runThreeQubitBitFlipCode(alpha, beta, errorQubit, secondErrorQubit)

  fun runThreeQubitPhaseFlipCode(
    alpha: Complex,
    beta: Complex,
    errorQubit: Int? = null,
    secondErrorQubit: Int? = null,
  ): CircuitResult<QecRecoveryResult> =
    QuantumAlgorithmsAndQec.runThreeQubitPhaseFlipCode(alpha, beta, errorQubit, secondErrorQubit)

  fun runShorNineQubitCode(
    alpha: Complex,
    beta: Complex,
    errorQubit: Int? = null,
    errorType: QuantumGate? = null,
  ): CircuitResult<QecRecoveryResult> =
    QuantumAlgorithmsAndQec.runShorNineQubitCode(alpha, beta, errorQubit, errorType)
}
