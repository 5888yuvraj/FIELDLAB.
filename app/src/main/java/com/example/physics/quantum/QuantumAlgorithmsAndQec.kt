package com.example.physics.quantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.QuantumOperators
import com.example.physics.foundations.SeededRng
import com.example.physics.math.Complex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/** Pairwise commutation diagnostics for a list of multi-qubit Pauli stabilizer strings. */
data class StabilizerCommutationResult(
  val numQubits: Int,
  val generators: List<String>,
  val allCommute: Boolean,
  val anticommutingPairs: List<Pair<Int, Int>>,
)

/** Distance-3 repetition code analytical logical error rate summary. */
data class RepetitionCodeErrorRate(
  val physicalErrorProbability: Double,
  val logicalErrorProbability: Double,
  val improvesOverPhysical: Boolean,
  val crossoverThreshold: Double = 0.5,
)

/** Grover search simulation result with explicit oracle scope metadata. */
data class GroverSearchResult(
  val tier: CircuitSimulationTier,
  val numQubits: Int,
  val targetStateIndex: Int,
  val iterations: Int,
  val optimalIterations: Int,
  val targetSuccessProbability: Double,
  val mostLikelyIndex: Int,
  val stateVector: StateVectorResult,
  val scopeNote: String,
)

/** Deutsch–Jozsa algorithm execution summary. */
data class DeutschJozsaResult(
  val nInputQubits: Int,
  val isBalancedOracle: Boolean,
  val probabilityAllZeroInput: Double,
  val classifiedConstant: Boolean,
  val stateVector: StateVectorResult,
)

/** Bernstein–Vazirani algorithm execution summary. */
data class BernsteinVaziraniResult(
  val secretBits: String,
  val recoveredBits: String,
  val successProbability: Double,
  val stateVector: StateVectorResult,
)

/** Quantum Phase Estimation (QPE) execution summary for `U = Phase(2π φ)`. */
data class PhaseEstimationResult(
  val countingQubits: Int,
  val targetPhaseTurns: Double,
  val measuredRegisterValue: Int,
  val estimatedPhaseTurns: Double,
  val peakProbability: Double,
  val stateVector: StateVectorResult,
)

/**
 * Pure Kotlin/JVM implementations of introductory quantum algorithms, communication protocols,
 * Kraus noise channels, and small-scale quantum error-correcting codes.
 *
 * Grounded in authoritative Branch Q group **`Q-I`** (`Q121–Q135`, grouped outline per `DQI-001`).
 * Explicitly defers fault-tolerant threshold proofs, scalable surface codes, LDPC/MWPM decoders,
 * general Clifford tableau simulators, hardware architectures, and variational optimizers.
 */
object QuantumAlgorithmsAndQec {

  // ---- Entangled state circuit builders ----

  /** Builds a 2-qubit Bell state circuit (`0=|Φ+⟩`, `1=|Φ-⟩`, `2=|Ψ+⟩`, `3=|Ψ-⟩`). */
  fun bellStateCircuit(bellIndex: Int = 0): CircuitResult<QuantumCircuit> {
    if (bellIndex !in 0..3) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("bellIndex must be in 0..3, got $bellIndex"))
    }
    var c = QuantumCircuit.empty(2).getOrThrow()
    if (bellIndex == 1 || bellIndex == 3) c = c.append(QuantumGate.X, 0).getOrThrow()
    c = c.append(QuantumGate.H, 0).getOrThrow()
    if (bellIndex == 2 || bellIndex == 3) c = c.append(QuantumGate.X, 1).getOrThrow()
    c = c.append(QuantumGate.CNOT, 0, 1).getOrThrow()
    return CircuitResult.Ok(c)
  }

  /** Builds an `n`-qubit GHZ state circuit `(|0…0⟩ + |1…1⟩)/√2`. */
  fun ghzStateCircuit(numQubits: Int): CircuitResult<QuantumCircuit> {
    if (numQubits < 2 || numQubits > QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS) {
      return CircuitResult.Err(
        CircuitFailure.InvalidInput("GHZ requires 2..${QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS} qubits, got $numQubits"),
      )
    }
    var c = QuantumCircuit.empty(numQubits).getOrThrow()
    c = c.append(QuantumGate.H, 0).getOrThrow()
    for (q in 1 until numQubits) c = c.append(QuantumGate.CNOT, 0, q).getOrThrow()
    return CircuitResult.Ok(c)
  }

  // ---- Circuit-composed algorithms ----

  /** Builds the Deutsch–Jozsa circuit for constant `f(x)=0` or balanced `f(x)=x_k`. */
  fun deutschJozsaCircuit(
    nInputQubits: Int,
    isBalancedOracle: Boolean,
    balancedBitIndex: Int = 0,
  ): CircuitResult<QuantumCircuit> {
    val total = nInputQubits + 1
    if (nInputQubits < 1 || total > QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS) {
      return CircuitResult.Err(
        CircuitFailure.InvalidInput("nInputQubits must be in 1..${QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS - 1}"),
      )
    }
    if (isBalancedOracle && balancedBitIndex !in 0 until nInputQubits) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("balancedBitIndex $balancedBitIndex out of range 0..${nInputQubits - 1}"))
    }
    val ancilla = nInputQubits
    var c = QuantumCircuit.empty(total).getOrThrow()
    c = c.append(QuantumGate.X, ancilla).getOrThrow()
    for (q in 0 until total) c = c.append(QuantumGate.H, q).getOrThrow()
    if (isBalancedOracle) c = c.append(QuantumGate.CNOT, balancedBitIndex, ancilla).getOrThrow()
    for (q in 0 until nInputQubits) c = c.append(QuantumGate.H, q).getOrThrow()
    return CircuitResult.Ok(c)
  }

  /** Runs Deutsch–Jozsa and returns the probability mass on `|0…0⟩` of the input register. */
  fun runDeutschJozsa(
    nInputQubits: Int,
    isBalancedOracle: Boolean,
    balancedBitIndex: Int = 0,
  ): CircuitResult<DeutschJozsaResult> {
    val circuitRes = deutschJozsaCircuit(nInputQubits, isBalancedOracle, balancedBitIndex)
    if (circuitRes is CircuitResult.Err) return circuitRes
    val svRes = QuantumCircuitSimulator.simulateStateVector((circuitRes as CircuitResult.Ok).value)
    if (svRes is CircuitResult.Err) return svRes
    val sv = (svRes as CircuitResult.Ok).value
    // Big-endian: ancilla is LSB (bit 0). Input all-zero corresponds to indices 0 and 1.
    val pZeroInput = sv.probabilityOfBasisState(0) + sv.probabilityOfBasisState(1)
    return CircuitResult.Ok(
      DeutschJozsaResult(
        nInputQubits = nInputQubits,
        isBalancedOracle = isBalancedOracle,
        probabilityAllZeroInput = pZeroInput,
        classifiedConstant = pZeroInput > 0.5,
        stateVector = sv,
      ),
    )
  }

  /** Builds the Bernstein–Vazirani circuit for a hidden bitstring `secretBits` (`'0'`/`'1'`). */
  fun bernsteinVaziraniCircuit(secretBits: String): CircuitResult<QuantumCircuit> {
    if (secretBits.isEmpty() || secretBits.any { it != '0' && it != '1' }) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("secretBits must be a non-empty binary string"))
    }
    val n = secretBits.length
    val total = n + 1
    if (total > QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS) {
      return CircuitResult.Err(
        CircuitFailure.QubitLimitExceeded("Bernstein–Vazirani capped at ${QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS - 1} input qubits"),
      )
    }
    val ancilla = n
    var c = QuantumCircuit.empty(total).getOrThrow()
    c = c.append(QuantumGate.X, ancilla).getOrThrow()
    for (q in 0 until total) c = c.append(QuantumGate.H, q).getOrThrow()
    for (i in 0 until n) {
      if (secretBits[i] == '1') c = c.append(QuantumGate.CNOT, i, ancilla).getOrThrow()
    }
    for (q in 0 until n) c = c.append(QuantumGate.H, q).getOrThrow()
    return CircuitResult.Ok(c)
  }

  /** Runs Bernstein–Vazirani and recovers the hidden bitstring in a single oracle query. */
  fun runBernsteinVazirani(secretBits: String): CircuitResult<BernsteinVaziraniResult> {
    val circuitRes = bernsteinVaziraniCircuit(secretBits)
    if (circuitRes is CircuitResult.Err) return circuitRes
    val svRes = QuantumCircuitSimulator.simulateStateVector((circuitRes as CircuitResult.Ok).value)
    if (svRes is CircuitResult.Err) return svRes
    val sv = (svRes as CircuitResult.Ok).value
    val n = secretBits.length
    val probs = sv.copyProbabilities()
    val inputProbs = DoubleArray(1 shl n)
    for (i in probs.indices) inputProbs[i ushr 1] += probs[i]
    var bestIdx = 0
    for (i in 1 until inputProbs.size) if (inputProbs[i] > inputProbs[bestIdx]) bestIdx = i
    val recovered = bestIdx.toString(2).padStart(n, '0')
    return CircuitResult.Ok(
      BernsteinVaziraniResult(
        secretBits = secretBits,
        recoveredBits = recovered,
        successProbability = inputProbs[bestIdx],
        stateVector = sv,
      ),
    )
  }

  /** Computes the optimal Grover iteration count `max(1, floor(π/4 · √N))`. */
  fun optimalGroverIterations(numQubits: Int): Int {
    val nStates = (1 shl numQubits).toDouble()
    return max(1, floor(0.25 * PI * sqrt(nStates)).toInt())
  }

  /**
   * Builds a pure gate-composed Grover circuit for `numQubits in 2..3` using `X`, `H`, `CZ`, and `CCZ`.
   * For larger `n` (up to `MAX_STATEVECTOR_QUBITS`), use [runGroverSearch] which applies the exact
   * diagonal phase oracle without unrolled multi-controlled decompositions.
   */
  fun groverSearchCircuit(
    numQubits: Int,
    targetStateIndex: Int,
    iterations: Int? = null,
  ): CircuitResult<QuantumCircuit> {
    if (numQubits !in 2..3) {
      return CircuitResult.Err(
        CircuitFailure.OutOfValidityDomain("Gate-composed groverSearchCircuit supports numQubits in 2..3; use runGroverSearch for up to 16 qubits"),
      )
    }
    val dim = 1 shl numQubits
    if (targetStateIndex !in 0 until dim) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("targetStateIndex $targetStateIndex out of range 0..${dim - 1}"))
    }
    val iters = iterations ?: optimalGroverIterations(numQubits)
    if (iters < 1) return CircuitResult.Err(CircuitFailure.InvalidInput("iterations must be >= 1"))
    var c = QuantumCircuit.empty(numQubits).getOrThrow()
    for (q in 0 until numQubits) c = c.append(QuantumGate.H, q).getOrThrow()
    repeat(iters) {
      // Phase oracle: flip targetStateIndex via X-conjugation around C^n Z
      for (q in 0 until numQubits) {
        if (((targetStateIndex ushr (numQubits - 1 - q)) and 1) == 0) c = c.append(QuantumGate.X, q).getOrThrow()
      }
      c = appendMultiControlledZ(c, numQubits)
      for (q in 0 until numQubits) {
        if (((targetStateIndex ushr (numQubits - 1 - q)) and 1) == 0) c = c.append(QuantumGate.X, q).getOrThrow()
      }
      // Diffusion operator: H^⊗n X^⊗n (C^n Z) X^⊗n H^⊗n
      for (q in 0 until numQubits) c = c.append(QuantumGate.H, q).getOrThrow()
      for (q in 0 until numQubits) c = c.append(QuantumGate.X, q).getOrThrow()
      c = appendMultiControlledZ(c, numQubits)
      for (q in 0 until numQubits) c = c.append(QuantumGate.X, q).getOrThrow()
      for (q in 0 until numQubits) c = c.append(QuantumGate.H, q).getOrThrow()
    }
    return CircuitResult.Ok(c)
  }

  private fun appendMultiControlledZ(circuit: QuantumCircuit, numQubits: Int): QuantumCircuit {
    var c = circuit
    if (numQubits == 2) {
      c = c.append(QuantumGate.CZ, 0, 1).getOrThrow()
    } else {
      c = c.append(QuantumGate.H, 2).getOrThrow()
      c = c.append(QuantumGate.TOFFOLI, 0, 1, 2).getOrThrow()
      c = c.append(QuantumGate.H, 2).getOrThrow()
    }
    return c
  }

  /**
   * Runs Grover's unstructured search using in-place Hadamards and exact diagonal phase reflections
   * (supports `numQubits in 2..MAX_STATEVECTOR_QUBITS`).
   */
  fun runGroverSearch(
    numQubits: Int,
    targetStateIndex: Int,
    iterations: Int? = null,
  ): CircuitResult<GroverSearchResult> {
    if (numQubits < 2 || numQubits > QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS) {
      return CircuitResult.Err(
        CircuitFailure.QubitLimitExceeded("Grover search requires 2..${QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS} qubits, got $numQubits"),
      )
    }
    val dim = 1 shl numQubits
    if (targetStateIndex !in 0 until dim) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("targetStateIndex $targetStateIndex out of range 0..${dim - 1}"))
    }
    val opt = optimalGroverIterations(numQubits)
    val iters = iterations ?: opt
    if (iters < 1) return CircuitResult.Err(CircuitFailure.InvalidInput("iterations must be >= 1"))
    val re = DoubleArray(dim)
    val im = DoubleArray(dim)
    val invSqrtN = 1.0 / sqrt(dim.toDouble())
    for (i in 0 until dim) re[i] = invSqrtN
    repeat(iters) {
      // Exact phase oracle O|t⟩ = -|t⟩
      re[targetStateIndex] = -re[targetStateIndex]
      im[targetStateIndex] = -im[targetStateIndex]
      // Exact Grover diffusion: reflect about mean amplitude
      var meanRe = 0.0
      var meanIm = 0.0
      for (i in 0 until dim) {
        meanRe += re[i]
        meanIm += im[i]
      }
      meanRe /= dim
      meanIm /= dim
      for (i in 0 until dim) {
        re[i] = 2.0 * meanRe - re[i]
        im[i] = 2.0 * meanIm - im[i]
      }
    }
    var norm2 = 0.0
    var bestIdx = 0
    var bestP = -1.0
    for (i in 0 until dim) {
      val p = re[i] * re[i] + im[i] * im[i]
      norm2 += p
      if (p > bestP) {
        bestP = p
        bestIdx = i
      }
    }
    val sv = StateVectorResult(
      tier = CircuitSimulationTier.PURE_STATE_VECTOR,
      numQubits = numQubits,
      amplitudesRe = re,
      amplitudesIm = im,
      normSquared = norm2,
      normalizationError = abs(norm2 - 1.0),
      measurementRecords = emptyList(),
    )
    return CircuitResult.Ok(
      GroverSearchResult(
        tier = CircuitSimulationTier.PURE_STATE_VECTOR,
        numQubits = numQubits,
        targetStateIndex = targetStateIndex,
        iterations = iters,
        optimalIterations = opt,
        targetSuccessProbability = sv.probabilityOfBasisState(targetStateIndex),
        mostLikelyIndex = bestIdx,
        stateVector = sv,
        scopeNote = "Exact diagonal phase oracle + inversion-about-mean diffusion (use groverSearchCircuit for gate-composed n=2..3)",
      ),
    )
  }

  /** Appends QFT (or IQFT when [inverse] is true) onto [qubits] (MSB-first ordering). */
  fun appendQft(circuit: QuantumCircuit, qubits: IntArray, inverse: Boolean = false): CircuitResult<QuantumCircuit> {
    if (qubits.isEmpty()) return CircuitResult.Err(CircuitFailure.InvalidInput("QFT requires at least 1 qubit"))
    if (qubits.any { it !in 0 until circuit.numQubits } || qubits.toSet().size != qubits.size) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("QFT qubits must be distinct and within 0..${circuit.numQubits - 1}"))
    }
    var c = circuit
    val m = qubits.size
    if (!inverse) {
      for (i in 0 until m) {
        c = c.append(QuantumGate.H, qubits[i]).getOrThrow()
        for (j in i + 1 until m) {
          val phi = PI / (1 shl (j - i)).toDouble()
          c = c.append(QuantumGate.controlledPhase(phi), qubits[j], qubits[i]).getOrThrow()
        }
      }
      for (i in 0 until m / 2) {
        c = c.append(QuantumGate.SWAP, qubits[i], qubits[m - 1 - i]).getOrThrow()
      }
    } else {
      for (i in 0 until m / 2) {
        c = c.append(QuantumGate.SWAP, qubits[i], qubits[m - 1 - i]).getOrThrow()
      }
      for (i in m - 1 downTo 0) {
        for (j in m - 1 downTo i + 1) {
          val phi = -PI / (1 shl (j - i)).toDouble()
          c = c.append(QuantumGate.controlledPhase(phi), qubits[j], qubits[i]).getOrThrow()
        }
        c = c.append(QuantumGate.H, qubits[i]).getOrThrow()
      }
    }
    return CircuitResult.Ok(c)
  }

  /** Builds a standalone QFT or IQFT circuit on `numQubits` qubits. */
  fun qftCircuit(numQubits: Int, inverse: Boolean = false): CircuitResult<QuantumCircuit> {
    val empty = QuantumCircuit.empty(numQubits)
    if (empty is CircuitResult.Err) return empty
    return appendQft((empty as CircuitResult.Ok).value, IntArray(numQubits) { it }, inverse)
  }

  /** Builds an introductory single-target-qubit QPE circuit for `U = Phase(2π φ)`. */
  fun phaseEstimationCircuit(countingQubits: Int, targetPhaseTurns: Double): CircuitResult<QuantumCircuit> {
    val total = countingQubits + 1
    if (countingQubits < 1 || total > QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS) {
      return CircuitResult.Err(
        CircuitFailure.InvalidInput("countingQubits must be in 1..${QuantumCircuitSimulator.MAX_STATEVECTOR_QUBITS - 1}"),
      )
    }
    if (!targetPhaseTurns.isFinite()) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("targetPhaseTurns must be finite"))
    }
    val target = countingQubits
    var c = QuantumCircuit.empty(total).getOrThrow()
    // Prepare eigenstate |1⟩ of Phase(2π φ)
    c = c.append(QuantumGate.X, target).getOrThrow()
    for (q in 0 until countingQubits) c = c.append(QuantumGate.H, q).getOrThrow()
    // Big-endian counting register: qubit j represents weight 2^(m - 1 - j)
    for (j in 0 until countingQubits) {
      val power = 1 shl (countingQubits - 1 - j)
      val angle = 2.0 * PI * targetPhaseTurns * power
      c = c.append(QuantumGate.controlledPhase(angle), j, target).getOrThrow()
    }
    return appendQft(c, IntArray(countingQubits) { it }, inverse = true)
  }

  /** Runs introductory QPE for `U = Phase(2π φ)` and reports the highest-probability phase estimate. */
  fun runPhaseEstimation(countingQubits: Int, targetPhaseTurns: Double): CircuitResult<PhaseEstimationResult> {
    val circuitRes = phaseEstimationCircuit(countingQubits, targetPhaseTurns)
    if (circuitRes is CircuitResult.Err) return circuitRes
    val svRes = QuantumCircuitSimulator.simulateStateVector((circuitRes as CircuitResult.Ok).value)
    if (svRes is CircuitResult.Err) return svRes
    val sv = (svRes as CircuitResult.Ok).value
    val probs = sv.copyProbabilities()
    val regProbs = DoubleArray(1 shl countingQubits)
    for (i in probs.indices) regProbs[i ushr 1] += probs[i]
    var bestVal = 0
    for (i in 1 until regProbs.size) if (regProbs[i] > regProbs[bestVal]) bestVal = i
    val normTarget = ((targetPhaseTurns % 1.0) + 1.0) % 1.0
    return CircuitResult.Ok(
      PhaseEstimationResult(
        countingQubits = countingQubits,
        targetPhaseTurns = normTarget,
        measuredRegisterValue = bestVal,
        estimatedPhaseTurns = bestVal.toDouble() / (1 shl countingQubits).toDouble(),
        peakProbability = regProbs[bestVal],
        stateVector = sv,
      ),
    )
  }

  // ---- Quantum communication protocols ----

  /** Executes the 3-qubit quantum teleportation protocol with classically controlled Pauli corrections. */
  fun runQuantumTeleportation(alpha: Complex, beta: Complex, seed: Long = 42L): CircuitResult<TeleportationResult> {
    val norm2 = alpha.absSquared() + beta.absSquared()
    if (!alpha.isFinite || !beta.isFinite || abs(norm2 - 1.0) > 1e-9) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Input amplitudes (alpha, beta) must be finite and normalized"))
    }
    val init = Array(8) { Complex.ZERO }
    init[0] = alpha // |000⟩
    init[4] = beta  // |100⟩ (qubit 0 is MSB)
    var c = QuantumCircuit.empty(3).getOrThrow()
    c = c.append(QuantumGate.H, 1).getOrThrow()
    c = c.append(QuantumGate.CNOT, 1, 2).getOrThrow()
    c = c.append(QuantumGate.CNOT, 0, 1).getOrThrow()
    c = c.append(QuantumGate.H, 0).getOrThrow()
    c = c.appendMeasurement(0).getOrThrow()
    c = c.appendMeasurement(1).getOrThrow()
    val svRes = QuantumCircuitSimulator.simulateStateVector(c, init, seed)
    if (svRes is CircuitResult.Err) return svRes
    val sv = (svRes as CircuitResult.Ok).value
    val m0 = sv.measurementRecords[0].outcomeBit
    val m1 = sv.measurementRecords[1].outcomeBit
    val amps = sv.copyAmplitudes()
    val prefix = (m0 shl 2) or (m1 shl 1)
    var bob0 = amps[prefix]
    var bob1 = amps[prefix or 1]
    // Classical feedforward corrections on Bob's qubit
    if (m1 == 1) {
      val tmp = bob0
      bob0 = bob1
      bob1 = tmp
    }
    if (m0 == 1) {
      bob1 = Complex(-bob1.re, -bob1.im)
    }
    val bobState = arrayOf(bob0, bob1)
    val fid = QuantumCircuitSimulator.pureStateFidelity(arrayOf(alpha, beta), bobState).getOrThrow()
    return CircuitResult.Ok(TeleportationResult(m0, m1, bobState, fid))
  }

  /** Executes the 2-qubit superdense coding protocol for classical bits `(bit0, bit1)`. */
  fun runSuperdenseCoding(bit0: Int, bit1: Int): CircuitResult<SuperdenseCodingResult> {
    if (bit0 !in 0..1 || bit1 !in 0..1) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Bits must be 0 or 1"))
    }
    var c = bellStateCircuit(0).getOrThrow()
    if (bit1 == 1) c = c.append(QuantumGate.X, 0).getOrThrow()
    if (bit0 == 1) c = c.append(QuantumGate.Z, 0).getOrThrow()
    c = c.append(QuantumGate.CNOT, 0, 1).getOrThrow()
    c = c.append(QuantumGate.H, 0).getOrThrow()
    val sv = QuantumCircuitSimulator.simulateStateVector(c).getOrThrow()
    val probs = sv.copyProbabilities()
    var bestIdx = 0
    for (i in 1 until probs.size) if (probs[i] > probs[bestIdx]) bestIdx = i
    val r0 = (bestIdx ushr 1) and 1
    val r1 = bestIdx and 1
    return CircuitResult.Ok(SuperdenseCodingResult(bit0, bit1, r0, r1, r0 == bit0 && r1 == bit1))
  }

  /** Seeded BB84 quantum key distribution simulation with optional intercept-resend eavesdropper. */
  fun simulateBb84(
    numPulses: Int,
    eavesdropperPresent: Boolean,
    seed: Long = 12345L,
  ): CircuitResult<Bb84SimulationResult> {
    if (numPulses < 16) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("numPulses must be >= 16, got $numPulses"))
    }
    val rng = SeededRng(seed)
    val siftedAlice = mutableListOf<Int>()
    val siftedBob = mutableListOf<Int>()
    repeat(numPulses) {
      val aBit = if (rng.nextDouble01() < 0.5) 0 else 1
      val aBasis = if (rng.nextDouble01() < 0.5) 0 else 1 // 0=Z, 1=X
      var sentBit = aBit
      var sentBasis = aBasis
      if (eavesdropperPresent) {
        val eBasis = if (rng.nextDouble01() < 0.5) 0 else 1
        val eBit = if (eBasis == sentBasis) sentBit else if (rng.nextDouble01() < 0.5) 0 else 1
        sentBit = eBit
        sentBasis = eBasis
      }
      val bBasis = if (rng.nextDouble01() < 0.5) 0 else 1
      val bBit = if (bBasis == sentBasis) sentBit else if (rng.nextDouble01() < 0.5) 0 else 1
      if (bBasis == aBasis) {
        siftedAlice.add(aBit)
        siftedBob.add(bBit)
      }
    }
    val sampleCount = max(1, siftedAlice.size / 2)
    var mismatches = 0
    for (i in 0 until sampleCount) {
      if (siftedAlice[i] != siftedBob[i]) mismatches++
    }
    val qber = if (siftedAlice.isEmpty()) 0.0 else mismatches.toDouble() / sampleCount.toDouble()
    return CircuitResult.Ok(
      Bb84SimulationResult(
        tier = CircuitSimulationTier.PROTOCOL_SIMULATION,
        totalPulses = numPulses,
        siftedKeyLength = siftedAlice.size,
        sampleCheckedCount = sampleCount,
        estimatedQber = qber,
        eavesdropperDetectedHeuristic = qber > 0.11,
        scopeNote = "Idealized intercept-resend BB84 without channel loss, dark counts, privacy amplification, or finite-key proofs",
      ),
    )
  }

  // ---- CPTP Kraus noise channels ----

  fun bitFlipChannel(p: Double): CircuitResult<NoiseChannel> {
    if (!p.isFinite() || p !in 0.0..1.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Bit-flip probability p must be in [0, 1]"))
    }
    val k0 = QuantumOperators.PAULI_I.scale(sqrt(1.0 - p))
    val k1 = QuantumOperators.PAULI_X.scale(sqrt(p))
    return CircuitResult.Ok(NoiseChannel("BitFlip(p=${"%.3f".format(p)})", listOf(k0, k1), "Single-qubit CPTP bit-flip channel"))
  }

  fun phaseFlipChannel(p: Double): CircuitResult<NoiseChannel> {
    if (!p.isFinite() || p !in 0.0..1.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Phase-flip probability p must be in [0, 1]"))
    }
    val k0 = QuantumOperators.PAULI_I.scale(sqrt(1.0 - p))
    val k1 = QuantumOperators.PAULI_Z.scale(sqrt(p))
    return CircuitResult.Ok(NoiseChannel("PhaseFlip(p=${"%.3f".format(p)})", listOf(k0, k1), "Single-qubit CPTP phase-flip channel"))
  }

  fun depolarizingChannel(p: Double): CircuitResult<NoiseChannel> {
    if (!p.isFinite() || p !in 0.0..1.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Depolarizing probability p must be in [0, 1]"))
    }
    val s0 = sqrt(1.0 - p)
    val s1 = sqrt(p / 3.0)
    return CircuitResult.Ok(
      NoiseChannel(
        "Depolarizing(p=${"%.3f".format(p)})",
        listOf(
          QuantumOperators.PAULI_I.scale(s0),
          QuantumOperators.PAULI_X.scale(s1),
          QuantumOperators.PAULI_Y.scale(s1),
          QuantumOperators.PAULI_Z.scale(s1),
        ),
        "Single-qubit isotropic Pauli depolarizing channel",
      ),
    )
  }

  fun amplitudeDampingChannel(gamma: Double): CircuitResult<NoiseChannel> {
    if (!gamma.isFinite() || gamma !in 0.0..1.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Amplitude damping gamma must be in [0, 1]"))
    }
    val k0 = ComplexMatrix.fromRows(arrayOf(arrayOf(Complex.ONE, Complex.ZERO), arrayOf(Complex.ZERO, Complex(sqrt(1.0 - gamma), 0.0))))
    val k1 = ComplexMatrix.fromRows(arrayOf(arrayOf(Complex.ZERO, Complex(sqrt(gamma), 0.0)), arrayOf(Complex.ZERO, Complex.ZERO)))
    return CircuitResult.Ok(NoiseChannel("AmplitudeDamping(γ=${"%.3f".format(gamma)})", listOf(k0, k1), "Single-qubit energy relaxation channel"))
  }

  /** Verifies CPTP Kraus completeness `‖Σ K_i† K_i - I‖_F <= tol`. */
  fun verifyKrausCompleteness(channel: NoiseChannel, tol: Double = 1e-10): Boolean {
    if (channel.krausOperators.isEmpty()) return false
    val dim = channel.krausOperators.first().rows
    var sum = ComplexMatrix.zeros(dim, dim)
    for (k in channel.krausOperators) {
      if (!k.isSquare || k.rows != dim) return false
      sum = sum + (k.adjoint() * k)
    }
    return (sum - ComplexMatrix.identity(dim)).normFrobenius() <= tol
  }

  /** Delegates Markovian `T1/T2` relaxation directly to EF-14 [QuantumMechanicsEngine.applyQubitDecoherenceT1T2]. */
  fun applyT1T2Decoherence(
    rho2x2: ComplexMatrix,
    timeS: Double,
    t1S: Double,
    t2S: Double,
  ): CircuitResult<ComplexMatrix> = when (val res = QuantumMechanicsEngine.applyQubitDecoherenceT1T2(rho2x2, timeS, t1S, t2S)) {
    is QuantumResult.Ok -> CircuitResult.Ok(res.value)
    is QuantumResult.Err -> when (val f = res.failure) {
      is QuantumFailure.OutOfValidityDomain -> CircuitResult.Err(CircuitFailure.OutOfValidityDomain(f.message))
      else -> CircuitResult.Err(CircuitFailure.InvalidInput(f.message))
    }
  }

  // ---- Quantum error correction & stabilizers ----

  /** Checks pairwise commutation of equal-length multi-qubit Pauli strings (chars in `I, X, Y, Z`). */
  fun checkStabilizerCommutation(pauliStrings: List<String>): CircuitResult<StabilizerCommutationResult> {
    if (pauliStrings.isEmpty()) return CircuitResult.Err(CircuitFailure.InvalidInput("pauliStrings cannot be empty"))
    val n = pauliStrings.first().length
    if (n == 0 || pauliStrings.any { it.length != n || it.any { ch -> ch !in "IXYZ" } }) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("All stabilizer strings must have equal non-zero length using only I, X, Y, Z"))
    }
    val anticomm = mutableListOf<Pair<Int, Int>>()
    for (i in pauliStrings.indices) {
      for (j in i + 1 until pauliStrings.size) {
        var antiSites = 0
        for (k in 0 until n) {
          val a = pauliStrings[i][k]
          val b = pauliStrings[j][k]
          if (a != 'I' && b != 'I' && a != b) antiSites++
        }
        if ((antiSites and 1) == 1) anticomm.add(i to j)
      }
    }
    return CircuitResult.Ok(StabilizerCommutationResult(n, pauliStrings.toList(), anticomm.isEmpty(), anticomm))
  }

  /** Analytical logical error rate `3p² - 2p³` for the distance-3 3-qubit repetition code. */
  fun repetitionCodeLogicalErrorRate(physicalErrorProbability: Double): CircuitResult<RepetitionCodeErrorRate> {
    val p = physicalErrorProbability
    if (!p.isFinite() || p !in 0.0..1.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("physicalErrorProbability must be in [0, 1]"))
    }
    val pL = (3.0 * p * p - 2.0 * p * p * p).coerceIn(0.0, 1.0)
    return CircuitResult.Ok(RepetitionCodeErrorRate(p, pL, p < 0.5))
  }

  /**
   * 3-qubit bit-flip code using a 5-qubit syndrome-extraction circuit (data `0,1,2`, ancillas `3,4`).
   * Corrects any single `X` error to `F = 1.0`; passing [secondErrorQubit] demonstrates distance-3 failure.
   */
  fun runThreeQubitBitFlipCode(
    alpha: Complex,
    beta: Complex,
    errorQubit: Int? = null,
    secondErrorQubit: Int? = null,
  ): CircuitResult<QecRecoveryResult> = runThreeQubitRepetition(
    alpha, beta, phaseFlipMode = false, errorQubit = errorQubit, secondErrorQubit = secondErrorQubit,
  )

  /**
   * 3-qubit phase-flip code (Hadamard-conjugated bit-flip code on 5 qubits).
   * Corrects any single `Z` error to `F = 1.0`.
   */
  fun runThreeQubitPhaseFlipCode(
    alpha: Complex,
    beta: Complex,
    errorQubit: Int? = null,
    secondErrorQubit: Int? = null,
  ): CircuitResult<QecRecoveryResult> = runThreeQubitRepetition(
    alpha, beta, phaseFlipMode = true, errorQubit = errorQubit, secondErrorQubit = secondErrorQubit,
  )

  private fun runThreeQubitRepetition(
    alpha: Complex,
    beta: Complex,
    phaseFlipMode: Boolean,
    errorQubit: Int?,
    secondErrorQubit: Int?,
  ): CircuitResult<QecRecoveryResult> {
    if (!alpha.isFinite || !beta.isFinite || abs(alpha.absSquared() + beta.absSquared() - 1.0) > 1e-9) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Logical amplitudes must be finite and normalized"))
    }
    if (errorQubit != null && errorQubit !in 0..2) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("errorQubit must be in 0..2"))
    }
    if (secondErrorQubit != null && (secondErrorQubit !in 0..2 || secondErrorQubit == errorQubit)) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("secondErrorQubit must be a distinct qubit in 0..2"))
    }
    val init = Array(32) { Complex.ZERO }
    init[0] = alpha  // |00000⟩
    init[16] = beta  // |10000⟩ (qubit 0 is MSB)
    var c = QuantumCircuit.empty(5).getOrThrow()
    // Encode
    c = c.append(QuantumGate.CNOT, 0, 1).getOrThrow()
    c = c.append(QuantumGate.CNOT, 0, 2).getOrThrow()
    if (phaseFlipMode) {
      for (q in 0..2) c = c.append(QuantumGate.H, q).getOrThrow()
    }
    // Inject error(s)
    val errGate = if (phaseFlipMode) QuantumGate.Z else QuantumGate.X
    if (errorQubit != null) c = c.append(errGate, errorQubit).getOrThrow()
    if (secondErrorQubit != null) c = c.append(errGate, secondErrorQubit).getOrThrow()
    // Undo Hadamard basis for syndrome extraction in X-basis checks
    if (phaseFlipMode) {
      for (q in 0..2) c = c.append(QuantumGate.H, q).getOrThrow()
    }
    // Measure Z0Z1 on ancilla 3, Z1Z2 on ancilla 4
    c = c.append(QuantumGate.CNOT, 0, 3).getOrThrow()
    c = c.append(QuantumGate.CNOT, 1, 3).getOrThrow()
    c = c.append(QuantumGate.CNOT, 1, 4).getOrThrow()
    c = c.append(QuantumGate.CNOT, 2, 4).getOrThrow()
    c = c.appendMeasurement(3).getOrThrow()
    c = c.appendMeasurement(4).getOrThrow()
    val sv = QuantumCircuitSimulator.simulateStateVector(c, init, seed = 7L).getOrThrow()
    val s0 = sv.measurementRecords[0].outcomeBit
    val s1 = sv.measurementRecords[1].outcomeBit
    val recoveryQubit = when {
      s0 == 1 && s1 == 0 -> 0
      s0 == 1 && s1 == 1 -> 1
      s0 == 0 && s1 == 1 -> 2
      else -> null
    }
    val amps = sv.copyAmplitudes()
    val re = DoubleArray(amps.size) { amps[it].re }
    val im = DoubleArray(amps.size) { amps[it].im }
    if (recoveryQubit != null) {
      QuantumCircuitSimulator.applyGateInPlace(re, im, 5, QuantumGate.X, intArrayOf(recoveryQubit))
    }
    // Decode back to qubit 0
    QuantumCircuitSimulator.applyGateInPlace(re, im, 5, QuantumGate.CNOT, intArrayOf(0, 2))
    QuantumCircuitSimulator.applyGateInPlace(re, im, 5, QuantumGate.CNOT, intArrayOf(0, 1))
    val synIdx = (s0 shl 1) or s1
    val recovered0 = Complex(re[synIdx], im[synIdx])
    val recovered1 = Complex(re[16 or synIdx], im[16 or synIdx])
    val fid = QuantumCircuitSimulator.pureStateFidelity(arrayOf(alpha, beta), arrayOf(recovered0, recovered1)).getOrThrow()
    val label = if (phaseFlipMode) "3-qubit phase-flip code" else "3-qubit bit-flip code"
    val errDesc = if (recoveryQubit == null) "No error detected" else "${if (phaseFlipMode) "Z" else "X"} on qubit $recoveryQubit"
    return CircuitResult.Ok(
      QecRecoveryResult(
        tier = CircuitSimulationTier.STABILIZER_QEC_SMALL,
        codeName = label,
        codeDistance = 3,
        syndromeBits = listOf(s0, s1),
        inferredErrorDescription = errDesc,
        corrected = fid > 1.0 - 1e-9,
        fidelityWithLogicalState = fid,
        scopeNote = "Distance-3 repetition code corrects any single ${if (phaseFlipMode) "Z" else "X"} error; fails on 2-qubit errors",
      ),
    )
  }

  /**
   * 9-qubit Shor `[[9,1,3]]` code simulated in pure 9-qubit (`512`-amplitude) state-vector space.
   * Corrects any arbitrary single-qubit `X`, `Y`, or `Z` error to `F = 1.0`.
   *
   * Uses exact projective parity checks in-place to avoid allocating 8 ancilla qubits.
   */
  fun runShorNineQubitCode(
    alpha: Complex,
    beta: Complex,
    errorQubit: Int? = null,
    errorType: QuantumGate? = null,
  ): CircuitResult<QecRecoveryResult> {
    if (!alpha.isFinite || !beta.isFinite || abs(alpha.absSquared() + beta.absSquared() - 1.0) > 1e-9) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Logical amplitudes must be finite and normalized"))
    }
    if (errorQubit != null && errorQubit !in 0..8) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("errorQubit must be in 0..8"))
    }
    if (errorType != null && (errorType.numQubits != 1 || !errorType.isUnitary())) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("errorType must be a unitary 1-qubit gate"))
    }
    val n = 9
    val dim = 1 shl n
    val re = DoubleArray(dim)
    val im = DoubleArray(dim)
    re[0] = alpha.re; im[0] = alpha.im
    re[1 shl (n - 1)] = beta.re; im[1 shl (n - 1)] = beta.im

    // Encode outer phase-flip code: (0 -> 3, 6) then H
    QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(0, 3))
    QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(0, 6))
    for (r in intArrayOf(0, 3, 6)) QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.H, intArrayOf(r))
    // Encode inner bit-flip blocks
    for (b in 0..2) {
      val root = b * 3
      QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(root, root + 1))
      QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(root, root + 2))
    }

    // Inject optional single-qubit error
    if (errorQubit != null && errorType != null) {
      QuantumCircuitSimulator.applyGateInPlace(re, im, n, errorType, intArrayOf(errorQubit))
    }

    // Inner bit-flip parity syndromes + recovery per block
    val syndromes = mutableListOf<Int>()
    val recoveredBits = mutableListOf<Int>()
    for (b in 0..2) {
      val r0 = b * 3
      val p01 = measureZParity(re, im, n, r0, r0 + 1)
      val p12 = measureZParity(re, im, n, r0 + 1, r0 + 2)
      syndromes.add(p01); syndromes.add(p12)
      val fix = when {
        p01 == 1 && p12 == 0 -> r0
        p01 == 1 && p12 == 1 -> r0 + 1
        p01 == 0 && p12 == 1 -> r0 + 2
        else -> null
      }
      if (fix != null) {
        QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.X, intArrayOf(fix))
        recoveredBits.add(fix)
      }
    }

    // Decode inner blocks + Hadamard layer (turns Z errors into X errors on representatives 0,3,6)
    for (b in 0..2) {
      val root = b * 3
      QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(root, root + 1))
      QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(root, root + 2))
    }
    for (r in intArrayOf(0, 3, 6)) QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.H, intArrayOf(r))

    // Outer phase-flip parity syndromes (now X-errors in Z basis on 0,3,6)
    val q03 = measureZParity(re, im, n, 0, 3)
    val q36 = measureZParity(re, im, n, 3, 6)
    syndromes.add(q03); syndromes.add(q36)
    val phaseFix = when {
      q03 == 1 && q36 == 0 -> 0
      q03 == 1 && q36 == 1 -> 3
      q03 == 0 && q36 == 1 -> 6
      else -> null
    }
    if (phaseFix != null) QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.X, intArrayOf(phaseFix))

    // Decode outer repetition back to qubit 0
    QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(0, 3))
    QuantumCircuitSimulator.applyGateInPlace(re, im, n, QuantumGate.CNOT, intArrayOf(0, 6))

    val out0 = Complex(re[0], im[0])
    val out1 = Complex(re[1 shl (n - 1)], im[1 shl (n - 1)])
    val fid = QuantumCircuitSimulator.pureStateFidelity(arrayOf(alpha, beta), arrayOf(out0, out1)).getOrThrow()
    val desc = buildString {
      if (recoveredBits.isEmpty() && phaseFix == null) append("No error detected")
      else {
        if (recoveredBits.isNotEmpty()) append("X fix on qubit(s) $recoveredBits")
        if (phaseFix != null) {
          if (isNotEmpty()) append("; ")
          append("Z fix on block representative qubit $phaseFix")
        }
      }
    }
    return CircuitResult.Ok(
      QecRecoveryResult(
        tier = CircuitSimulationTier.STABILIZER_QEC_SMALL,
        codeName = "Shor [[9,1,3]] code",
        codeDistance = 3,
        syndromeBits = syndromes,
        inferredErrorDescription = desc,
        corrected = fid > 1.0 - 1e-9,
        fidelityWithLogicalState = fid,
        scopeNote = "Educational 9-qubit state-vector [[9,1,3]] code demo; NOT scalable fault-tolerant decoding or surface-code threshold proof",
      ),
    )
  }

  /** Measures deterministic Z_a Z_b parity on a pure state-vector and collapses into the outcome eigenspace. */
  private fun measureZParity(re: DoubleArray, im: DoubleArray, n: Int, qa: Int, qb: Int): Int {
    val ma = 1 shl (n - 1 - qa)
    val mb = 1 shl (n - 1 - qb)
    var pEven = 0.0
    var pOdd = 0.0
    for (i in re.indices) {
      val parity = (if ((i and ma) != 0) 1 else 0) xor (if ((i and mb) != 0) 1 else 0)
      val prob = re[i] * re[i] + im[i] * im[i]
      if (parity == 0) pEven += prob else pOdd += prob
    }
    val outcome = if (pEven >= pOdd) 0 else 1
    val norm = sqrt(if (outcome == 0) pEven else pOdd)
    val inv = if (norm > 1e-15) 1.0 / norm else 0.0
    for (i in re.indices) {
      val parity = (if ((i and ma) != 0) 1 else 0) xor (if ((i and mb) != 0) 1 else 0)
      if (parity == outcome) {
        re[i] *= inv
        im[i] *= inv
      } else {
        re[i] = 0.0
        im[i] = 0.0
      }
    }
    return outcome
  }
}
