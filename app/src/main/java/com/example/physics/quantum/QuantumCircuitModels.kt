package com.example.physics.quantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.DensityMatrixCheck
import com.example.physics.foundations.QuantumOperators
import com.example.physics.math.Complex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Simulation mode and explicit realism tier for [QuantumCircuitEngine].
 *
 * Grounded strictly in authoritative Branch Q group **`Q-I`**
 * (`Quantum information and quantum technologies`, `Q121–Q135`, grouped outline per `DQI-001` —
 * no fabricated individual Q concept IDs).
 */
enum class CircuitSimulationTier(val label: String) {
  PURE_STATE_VECTOR("Pure-state amplitude simulation (bit-indexed in-place, up to 16 qubits)"),
  MIXED_DENSITY_MATRIX("Mixed-state dense density-matrix simulation (up to 6 qubits)"),
  KRAUS_NOISE_CHANNEL("CPTP Kraus noise channel evolution on density matrices"),
  STABILIZER_QEC_SMALL("Small-scale state-vector/Pauli QEC code (not scalable fault-tolerant decoding)"),
  PROTOCOL_SIMULATION("Seeded introductory quantum communication protocol simulation"),
}

/** Measurement basis for single-qubit measurements. */
enum class MeasurementBasis {
  Z_COMPUTATIONAL,
  X_HADAMARD,
  Y_CIRCULAR,
}

/** Typed failure reasons for [QuantumCircuitEngine]. */
sealed class CircuitFailure(val message: String) {
  class InvalidInput(message: String) : CircuitFailure(message)
  class InvalidQubitIndex(message: String) : CircuitFailure(message)
  class QubitLimitExceeded(message: String) : CircuitFailure(message)
  class NonUnitaryGate(message: String) : CircuitFailure(message)
  class InvalidDensityMatrix(message: String) : CircuitFailure(message)
  class OutOfValidityDomain(message: String) : CircuitFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-15 engine conventions. */
sealed class CircuitResult<out T> {
  data class Ok<T>(val value: T) : CircuitResult<T>()
  data class Err(val failure: CircuitFailure) : CircuitResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("CircuitResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Single-qubit Bloch sphere coordinates `(x, y, z)`, norm `r`, polar `θ`, azimuthal `φ`. */
data class BlochVector(
  val x: Double,
  val y: Double,
  val z: Double,
  val radius: Double,
  val thetaRad: Double,
  val phiRad: Double,
  val isPure: Boolean,
)

/** Standard quantum gate representation storing its unitary matrix (reusing EF-4 [QuantumOperators]). */
data class QuantumGate(
  val name: String,
  val numQubits: Int,
  val matrix: ComplexMatrix,
) {
  init {
    require(numQubits in 1..3) { "Supported gate arity is 1..3 qubits, got $numQubits" }
    val expectedDim = 1 shl numQubits
    require(matrix.isSquare && matrix.rows == expectedDim) {
      "Gate '$name' for $numQubits qubits must be ${expectedDim}x$expectedDim, got ${matrix.rows}x${matrix.cols}"
    }
  }

  /** Returns the conjugate-transpose (inverse for unitary gates). */
  fun adjoint(): QuantumGate = QuantumGate("${name}†", numQubits, matrix.adjoint())

  /** Checks unitarity `‖U† U - I‖_F <= tol`. */
  fun isUnitary(absTol: Double = 1e-10, relTol: Double = 1e-10): Boolean =
    matrix.isUnitary(absTol, relTol)

  /** Composes `this` followed by [after] on the same arity (`after.matrix * this.matrix`). */
  fun compose(after: QuantumGate): QuantumGate {
    require(numQubits == after.numQubits) { "Cannot compose ${numQubits}q gate with ${after.numQubits}q gate" }
    return QuantumGate("${after.name}·$name", numQubits, after.matrix * matrix)
  }

  companion object {
    val I = QuantumGate("I", 1, QuantumOperators.PAULI_I)
    val X = QuantumGate("X", 1, QuantumOperators.PAULI_X)
    val Y = QuantumGate("Y", 1, QuantumOperators.PAULI_Y)
    val Z = QuantumGate("Z", 1, QuantumOperators.PAULI_Z)
    val H = QuantumGate("H", 1, QuantumOperators.HADAMARD)
    val S = QuantumGate("S", 1, QuantumOperators.PHASE_S)
    val T = QuantumGate("T", 1, QuantumOperators.T_GATE)

    fun phase(phiRad: Double): QuantumGate = QuantumGate(
      "P(${"%.3f".format(phiRad)})",
      1,
      ComplexMatrix.diagonal(arrayOf(Complex.ONE, Complex.fromPolar(1.0, phiRad))),
    )

    fun rx(thetaRad: Double): QuantumGate {
      val c = cos(0.5 * thetaRad)
      val s = sin(0.5 * thetaRad)
      return QuantumGate(
        "Rx(${"%.3f".format(thetaRad)})",
        1,
        ComplexMatrix.fromRows(arrayOf(arrayOf(Complex(c, 0.0), Complex(0.0, -s)), arrayOf(Complex(0.0, -s), Complex(c, 0.0)))),
      )
    }

    fun ry(thetaRad: Double): QuantumGate {
      val c = cos(0.5 * thetaRad)
      val s = sin(0.5 * thetaRad)
      return QuantumGate(
        "Ry(${"%.3f".format(thetaRad)})",
        1,
        ComplexMatrix.fromRows(arrayOf(arrayOf(Complex(c, 0.0), Complex(-s, 0.0)), arrayOf(Complex(s, 0.0), Complex(c, 0.0)))),
      )
    }

    fun rz(thetaRad: Double): QuantumGate {
      val h = 0.5 * thetaRad
      return QuantumGate(
        "Rz(${"%.3f".format(thetaRad)})",
        1,
        ComplexMatrix.diagonal(arrayOf(Complex.fromPolar(1.0, -h), Complex.fromPolar(1.0, h))),
      )
    }

    /** Controlled version of a single-qubit gate (`control` is index 0, `target` is index 1). */
    fun controlled(singleQubitGate: QuantumGate): QuantumGate {
      require(singleQubitGate.numQubits == 1) { "controlled() expects a 1-qubit gate" }
      val u = singleQubitGate.matrix
      val rows = arrayOf(
        arrayOf(Complex.ONE, Complex.ZERO, Complex.ZERO, Complex.ZERO),
        arrayOf(Complex.ZERO, Complex.ONE, Complex.ZERO, Complex.ZERO),
        arrayOf(Complex.ZERO, Complex.ZERO, u[0, 0], u[0, 1]),
        arrayOf(Complex.ZERO, Complex.ZERO, u[1, 0], u[1, 1]),
      )
      return QuantumGate("C-${singleQubitGate.name}", 2, ComplexMatrix.fromRows(rows))
    }

    val CNOT = QuantumGate("CNOT", 2, QuantumOperators.CNOT)
    val CZ = controlled(Z).copy(name = "CZ")
    val SWAP = QuantumGate(
      "SWAP",
      2,
      ComplexMatrix.fromRows(
        arrayOf(
          arrayOf(Complex.ONE, Complex.ZERO, Complex.ZERO, Complex.ZERO),
          arrayOf(Complex.ZERO, Complex.ZERO, Complex.ONE, Complex.ZERO),
          arrayOf(Complex.ZERO, Complex.ONE, Complex.ZERO, Complex.ZERO),
          arrayOf(Complex.ZERO, Complex.ZERO, Complex.ZERO, Complex.ONE),
        ),
      ),
    )

    fun controlledPhase(phiRad: Double): QuantumGate = controlled(phase(phiRad)).copy(name = "CP(${"%.3f".format(phiRad)})")

    /** Three-qubit Toffoli (`CCX`): controls at indices 0, 1; target at index 2. */
    val TOFFOLI = QuantumGate(
      "CCX",
      3,
      ComplexMatrix.fromRows(
        Array(8) { r ->
          Array(8) { c ->
            val targetC = when (r) {
              6 -> 7
              7 -> 6
              else -> r
            }
            if (c == targetC) Complex.ONE else Complex.ZERO
          }
        },
      ),
    )

    /** Arbitrary single-qubit `U(θ, φ, λ)` gate in standard Nielsen–Chuang / OpenQASM convention. */
    fun u3(thetaRad: Double, phiRad: Double, lambdaRad: Double): QuantumGate {
      val c = cos(0.5 * thetaRad)
      val s = sin(0.5 * thetaRad)
      return QuantumGate(
        "U3",
        1,
        ComplexMatrix.fromRows(
          arrayOf(
            arrayOf(Complex(c, 0.0), Complex(-s * cos(lambdaRad), -s * sin(lambdaRad))),
            arrayOf(
              Complex(s * cos(phiRad), s * sin(phiRad)),
              Complex(c * cos(phiRad + lambdaRad), c * sin(phiRad + lambdaRad)),
            ),
          ),
        ),
      )
    }

    /** Convenience `√X` / `SX` gate check & phase-free alias. */
    fun sqrtX(): QuantumGate {
      val p = Complex(0.5, 0.5)
      val m = Complex(0.5, -0.5)
      return QuantumGate("SX", 1, ComplexMatrix.fromRows(arrayOf(arrayOf(p, m), arrayOf(m, p))))
    }
  }
}

/** Single validated operation in a [QuantumCircuit]. */
sealed interface CircuitOperation {
  data class ApplyGate(val gate: QuantumGate, val qubits: IntArray) : CircuitOperation {
    override fun equals(other: Any?): Boolean =
      other is ApplyGate && gate == other.gate && qubits.contentEquals(other.qubits)
    override fun hashCode(): Int = 31 * gate.hashCode() + qubits.contentHashCode()
  }

  data class MeasureQubit(val qubit: Int, val basis: MeasurementBasis = MeasurementBasis.Z_COMPUTATIONAL) : CircuitOperation

  data class ApplyNoise1Q(val qubit: Int, val channel: NoiseChannel) : CircuitOperation
}

/** Immutable validated quantum circuit descriptor (big-endian: qubit `0` is MSB). */
class QuantumCircuit private constructor(
  val numQubits: Int,
  private val ops: List<CircuitOperation>,
) {
  val operationCount: Int get() = ops.size
  fun copyOperations(): List<CircuitOperation> = ops.toList()

  /** Returns a new circuit with an appended gate operation after validation. */
  fun append(gate: QuantumGate, vararg qubits: Int): CircuitResult<QuantumCircuit> {
    if (qubits.size != gate.numQubits) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Gate '${gate.name}' requires ${gate.numQubits} qubits, got ${qubits.size}"))
    }
    if (qubits.any { it !in 0 until numQubits }) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("Qubit index out of range 0..${numQubits - 1}"))
    }
    if (qubits.toSet().size != qubits.size) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("Gate qubits must be distinct, got ${qubits.toList()}"))
    }
    if (!gate.isUnitary()) {
      return CircuitResult.Err(CircuitFailure.NonUnitaryGate("Gate '${gate.name}' is not unitary within tolerance"))
    }
    return CircuitResult.Ok(QuantumCircuit(numQubits, ops + CircuitOperation.ApplyGate(gate, qubits.copyOf())))
  }

  /** Appends a single-qubit Kraus noise channel (supported in density-matrix execution). */
  fun appendNoise(qubit: Int, channel: NoiseChannel): CircuitResult<QuantumCircuit> {
    if (qubit !in 0 until numQubits) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("Noise qubit $qubit out of range 0..${numQubits - 1}"))
    }
    return CircuitResult.Ok(QuantumCircuit(numQubits, ops + CircuitOperation.ApplyNoise1Q(qubit, channel)))
  }

  /** Appends a projective single-qubit measurement operation. */
  fun appendMeasurement(qubit: Int, basis: MeasurementBasis = MeasurementBasis.Z_COMPUTATIONAL): CircuitResult<QuantumCircuit> {
    if (qubit !in 0 until numQubits) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("Measurement qubit $qubit out of range 0..${numQubits - 1}"))
    }
    return CircuitResult.Ok(QuantumCircuit(numQubits, ops + CircuitOperation.MeasureQubit(qubit, basis)))
  }

  companion object {
    fun empty(numQubits: Int): CircuitResult<QuantumCircuit> {
      if (numQubits < 1) {
        return CircuitResult.Err(CircuitFailure.InvalidInput("numQubits must be >= 1, got $numQubits"))
      }
      return CircuitResult.Ok(QuantumCircuit(numQubits, emptyList()))
    }
  }
}

/** Single-qubit Kraus operator channel definition. */
data class NoiseChannel(
  val name: String,
  val krausOperators: List<ComplexMatrix>,
  val scopeNote: String,
)

/** Single-qubit measurement outcome record. */
data class QubitMeasurementRecord(
  val qubit: Int,
  val basis: MeasurementBasis,
  val outcomeBit: Int,
  val probability0: Double,
  val probability1: Double,
)

/** Pure state-vector execution result with defensive copies and normalization diagnostics. */
class StateVectorResult internal constructor(
  val tier: CircuitSimulationTier,
  val numQubits: Int,
  private val amplitudesRe: DoubleArray,
  private val amplitudesIm: DoubleArray,
  val normSquared: Double,
  val normalizationError: Double,
  val measurementRecords: List<QubitMeasurementRecord>,
  val endiannessNote: String = "Big-endian bit ordering: qubit 0 is most-significant bit (MSB)",
) {
  val dimension: Int get() = amplitudesRe.size
  fun copyAmplitudes(): Array<Complex> = Array(amplitudesRe.size) { i -> Complex(amplitudesRe[i], amplitudesIm[i]) }
  fun copyProbabilities(): DoubleArray = DoubleArray(amplitudesRe.size) { i -> amplitudesRe[i] * amplitudesRe[i] + amplitudesIm[i] * amplitudesIm[i] }
  fun probabilityOfBasisState(index: Int): Double = amplitudesRe[index] * amplitudesRe[index] + amplitudesIm[index] * amplitudesIm[index]
}

/** Mixed density-matrix execution result with physicality validation diagnostics. */
data class DensityMatrixResult(
  val tier: CircuitSimulationTier,
  val numQubits: Int,
  val densityMatrix: ComplexMatrix,
  val check: DensityMatrixCheck,
  val measurementRecords: List<QubitMeasurementRecord>,
  val endiannessNote: String = "Big-endian bit ordering: qubit 0 is most-significant bit (MSB)",
)

/** Quantum teleportation protocol verification result. */
data class TeleportationResult(
  val aliceMeasurementBit0: Int,
  val aliceMeasurementBit1: Int,
  val bobState: Array<Complex>,
  val fidelityWithInput: Double,
)

/** Superdense coding protocol verification result. */
data class SuperdenseCodingResult(
  val sentBit0: Int,
  val sentBit1: Int,
  val receivedBit0: Int,
  val receivedBit1: Int,
  val success: Boolean,
)

/** BB84 quantum key distribution simulation summary. */
data class Bb84SimulationResult(
  val tier: CircuitSimulationTier,
  val totalPulses: Int,
  val siftedKeyLength: Int,
  val sampleCheckedCount: Int,
  val estimatedQber: Double,
  val eavesdropperDetectedHeuristic: Boolean,
  val scopeNote: String,
)

/** Quantum error-correction syndrome & recovery result. */
data class QecRecoveryResult(
  val tier: CircuitSimulationTier,
  val codeName: String,
  val codeDistance: Int,
  val syndromeBits: List<Int>,
  val inferredErrorDescription: String,
  val corrected: Boolean,
  val fidelityWithLogicalState: Double,
  val scopeNote: String,
)

internal fun blochFromDensity(rho: ComplexMatrix, tol: Double = 1e-8): BlochVector {
  val x = 2.0 * rho[0, 1].re
  val y = -2.0 * rho[0, 1].im
  val z = rho[0, 0].re - rho[1, 1].re
  val r = sqrt(x * x + y * y + z * z)
  val theta = if (r < 1e-15) 0.0 else kotlin.math.acos((z / r).coerceIn(-1.0, 1.0))
  val phi = if (abs(x) < 1e-15 && abs(y) < 1e-15) 0.0 else kotlin.math.atan2(y, x).let { if (it < 0.0) it + 2.0 * PI else it }
  return BlochVector(x, y, z, r, theta, phi, abs(r - 1.0) <= tol)
}
