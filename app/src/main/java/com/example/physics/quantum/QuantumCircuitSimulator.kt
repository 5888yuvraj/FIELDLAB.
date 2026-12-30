package com.example.physics.quantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.QuantumOperators
import com.example.physics.foundations.SeededRng
import com.example.physics.math.Complex
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Memory-safe pure-state (bit-indexed in-place) and dense mixed-state circuit simulator.
 *
 * **Qubit ordering:** Big-endian (`qubit 0` is the most-significant bit, `bit = numQubits - 1 - q`).
 * **Complexity & bounds:**
 * - State-vector simulation: `O(2^n)` memory (`MAX_STATEVECTOR_QUBITS = 16` → `65,536` complex
 *   amplitudes ≈ `1.0 MB`), **in-place gate application** without ever forming dense `2^n × 2^n` matrices.
 * - Density-matrix simulation: `O(4^n)` memory (`MAX_DENSITY_QUBITS = 6` → `64 × 64` complex
 *   matrix reusing EF-4 [ComplexMatrix]).
 */
object QuantumCircuitSimulator {
  const val MAX_STATEVECTOR_QUBITS: Int = 16
  const val MAX_DENSITY_QUBITS: Int = 6

  /** Simulates [circuit] on a pure state (defaults to `|0…0⟩`). Rejects noise channels. */
  fun simulateStateVector(
    circuit: QuantumCircuit,
    initialState: Array<Complex>? = null,
    seed: Long = 42L,
  ): CircuitResult<StateVectorResult> {
    val n = circuit.numQubits
    if (n > MAX_STATEVECTOR_QUBITS) {
      return CircuitResult.Err(
        CircuitFailure.QubitLimitExceeded("State-vector simulation capped at $MAX_STATEVECTOR_QUBITS qubits (got $n)"),
      )
    }
    val dim = 1 shl n
    val re = DoubleArray(dim)
    val im = DoubleArray(dim)
    if (initialState == null) {
      re[0] = 1.0
    } else {
      if (initialState.size != dim) {
        return CircuitResult.Err(CircuitFailure.InvalidInput("initialState length ${initialState.size} != 2^$n ($dim)"))
      }
      for (i in 0 until dim) {
        if (!initialState[i].isFinite) return CircuitResult.Err(CircuitFailure.InvalidInput("Non-finite amplitude at $i"))
        re[i] = initialState[i].re
        im[i] = initialState[i].im
      }
    }
    val rng = SeededRng(seed)
    val records = mutableListOf<QubitMeasurementRecord>()
    for (op in circuit.copyOperations()) {
      when (op) {
        is CircuitOperation.ApplyGate -> applyGateInPlace(re, im, n, op.gate, op.qubits)
        is CircuitOperation.MeasureQubit -> {
          records.add(measureQubitInPlace(re, im, n, op.qubit, op.basis, rng))
        }
        is CircuitOperation.ApplyNoise1Q -> {
          return CircuitResult.Err(
            CircuitFailure.OutOfValidityDomain("Noise channel '${op.channel.name}' requires density-matrix simulation (simulateDensityMatrix)"),
          )
        }
      }
    }
    var norm2 = 0.0
    for (i in 0 until dim) norm2 += re[i] * re[i] + im[i] * im[i]
    return CircuitResult.Ok(
      StateVectorResult(
        tier = CircuitSimulationTier.PURE_STATE_VECTOR,
        numQubits = n,
        amplitudesRe = re,
        amplitudesIm = im,
        normSquared = norm2,
        normalizationError = abs(norm2 - 1.0),
        measurementRecords = records,
      ),
    )
  }

  /** Simulates [circuit] (including Kraus noise channels) as a dense density matrix. */
  fun simulateDensityMatrix(
    circuit: QuantumCircuit,
    initialRho: ComplexMatrix? = null,
    seed: Long = 42L,
  ): CircuitResult<DensityMatrixResult> {
    val n = circuit.numQubits
    if (n > MAX_DENSITY_QUBITS) {
      return CircuitResult.Err(
        CircuitFailure.QubitLimitExceeded("Density-matrix simulation capped at $MAX_DENSITY_QUBITS qubits (got $n)"),
      )
    }
    val dim = 1 shl n
    var rho = if (initialRho == null) {
      val data = DoubleArray((dim * dim) shl 1)
      data[0] = 1.0
      ComplexMatrix.fromInterleaved(dim, dim, data)
    } else {
      if (!initialRho.isSquare || initialRho.rows != dim) {
        return CircuitResult.Err(CircuitFailure.InvalidInput("initialRho must be ${dim}x$dim"))
      }
      val chk = QuantumOperators.checkDensityMatrix(initialRho)
      if (!chk.isValid) return CircuitResult.Err(CircuitFailure.InvalidDensityMatrix(chk.reason))
      initialRho
    }
    val rng = SeededRng(seed)
    val records = mutableListOf<QubitMeasurementRecord>()
    for (op in circuit.copyOperations()) {
      when (op) {
        is CircuitOperation.ApplyGate -> {
          val fullU = embedGateFullMatrix(n, op.gate, op.qubits)
          rho = fullU * rho * fullU.adjoint()
        }
        is CircuitOperation.ApplyNoise1Q -> {
          var next = ComplexMatrix.zeros(dim, dim)
          for (k in op.channel.krausOperators) {
            val fullK = embedGateFullMatrix(n, QuantumGate("K", 1, k), intArrayOf(op.qubit))
            next = next + (fullK * rho * fullK.adjoint())
          }
          rho = next
        }
        is CircuitOperation.MeasureQubit -> {
          val rot = basisRotationToZ(op.basis)
          if (rot != null) {
            val uRot = embedGateFullMatrix(n, rot, intArrayOf(op.qubit))
            rho = uRot * rho * uRot.adjoint()
          }
          val bitMask = 1 shl (n - 1 - op.qubit)
          var p0 = 0.0
          for (i in 0 until dim) {
            if ((i and bitMask) == 0) p0 += rho[i, i].re
          }
          p0 = p0.coerceIn(0.0, 1.0)
          val p1 = (1.0 - p0).coerceIn(0.0, 1.0)
          val bit = if (rng.nextDouble01() < p0) 0 else 1
          val pOutcome = if (bit == 0) p0 else p1
          val invP = if (pOutcome > 1e-15) 1.0 / pOutcome else 0.0
          val projected = Array(dim) { r ->
            val rMatch = ((r and bitMask) != 0) == (bit == 1)
            Array(dim) { c ->
              val cMatch = ((c and bitMask) != 0) == (bit == 1)
              if (rMatch && cMatch) rho[r, c].times(invP) else Complex.ZERO
            }
          }
          rho = ComplexMatrix.fromRows(projected)
          if (rot != null) {
            val uBack = embedGateFullMatrix(n, rot.adjoint(), intArrayOf(op.qubit))
            rho = uBack * rho * uBack.adjoint()
          }
          records.add(QubitMeasurementRecord(op.qubit, op.basis, bit, p0, p1))
        }
      }
    }
    return CircuitResult.Ok(
      DensityMatrixResult(
        tier = CircuitSimulationTier.MIXED_DENSITY_MATRIX,
        numQubits = n,
        densityMatrix = rho,
        check = QuantumOperators.checkDensityMatrix(rho),
        measurementRecords = records,
      ),
    )
  }

  /** Applies an arbitrary `k`-qubit gate (`k in 1..3`) directly in place on statevector `(re, im)`. */
  internal fun applyGateInPlace(re: DoubleArray, im: DoubleArray, numQubits: Int, gate: QuantumGate, qubits: IntArray) {
    val k = gate.numQubits
    val subDim = 1 shl k
    val shifts = IntArray(k) { i -> numQubits - 1 - qubits[i] }
    val masks = IntArray(k) { i -> 1 shl shifts[i] }
    val allMask = masks.reduce { acc, m -> acc or m }
    val uRe = DoubleArray(subDim * subDim)
    val uIm = DoubleArray(subDim * subDim)
    for (r in 0 until subDim) {
      for (c in 0 until subDim) {
        val z = gate.matrix[r, c]
        uRe[r * subDim + c] = z.re
        uIm[r * subDim + c] = z.im
      }
    }
    val dim = re.size
    val tmpRe = DoubleArray(subDim)
    val tmpIm = DoubleArray(subDim)
    val idxs = IntArray(subDim)
    for (base in 0 until dim) {
      if ((base and allMask) != 0) continue
      for (s in 0 until subDim) {
        var idx = base
        for (bitPos in 0 until k) {
          if (((s ushr (k - 1 - bitPos)) and 1) != 0) idx = idx or masks[bitPos]
        }
        idxs[s] = idx
        tmpRe[s] = re[idx]
        tmpIm[s] = im[idx]
      }
      for (r in 0 until subDim) {
        var sr = 0.0
        var si = 0.0
        val rowOff = r * subDim
        for (c in 0 until subDim) {
          val ur = uRe[rowOff + c]
          val ui = uIm[rowOff + c]
          val vr = tmpRe[c]
          val vi = tmpIm[c]
          sr += ur * vr - ui * vi
          si += ur * vi + ui * vr
        }
        re[idxs[r]] = sr
        im[idxs[r]] = si
      }
    }
  }

  /** Embeds a small gate acting on arbitrary distinct `qubits` into a full `2^n × 2^n` matrix (used for `n <= 6` density sim). */
  internal fun embedGateFullMatrix(numQubits: Int, gate: QuantumGate, qubits: IntArray): ComplexMatrix {
    val dim = 1 shl numQubits
    val k = gate.numQubits
    val shifts = IntArray(k) { i -> numQubits - 1 - qubits[i] }
    val masks = IntArray(k) { i -> 1 shl shifts[i] }
    val targetMask = masks.reduce { acc, m -> acc or m }
    val rows = Array(dim) { Array(dim) { Complex.ZERO } }
    for (col in 0 until dim) {
      val spectator = col and targetMask.inv()
      var cSub = 0
      for (bitPos in 0 until k) {
        if ((col and masks[bitPos]) != 0) cSub = cSub or (1 shl (k - 1 - bitPos))
      }
      for (rSub in 0 until (1 shl k)) {
        val z = gate.matrix[rSub, cSub]
        if (z.re == 0.0 && z.im == 0.0) continue
        var row = spectator
        for (bitPos in 0 until k) {
          if (((rSub ushr (k - 1 - bitPos)) and 1) != 0) row = row or masks[bitPos]
        }
        rows[row][col] = z
      }
    }
    return ComplexMatrix.fromRows(rows)
  }

  internal fun basisRotationToZ(basis: MeasurementBasis): QuantumGate? = when (basis) {
    MeasurementBasis.Z_COMPUTATIONAL -> null
    MeasurementBasis.X_HADAMARD -> QuantumGate.H
    MeasurementBasis.Y_CIRCULAR -> QuantumGate.S.adjoint().compose(QuantumGate.H)
  }

  private fun measureQubitInPlace(
    re: DoubleArray,
    im: DoubleArray,
    numQubits: Int,
    qubit: Int,
    basis: MeasurementBasis,
    rng: SeededRng,
  ): QubitMeasurementRecord {
    val rot = basisRotationToZ(basis)
    if (rot != null) applyGateInPlace(re, im, numQubits, rot, intArrayOf(qubit))
    val dim = re.size
    val bitMask = 1 shl (numQubits - 1 - qubit)
    var p0 = 0.0
    for (i in 0 until dim) {
      if ((i and bitMask) == 0) p0 += re[i] * re[i] + im[i] * im[i]
    }
    p0 = p0.coerceIn(0.0, 1.0)
    val p1 = (1.0 - p0).coerceIn(0.0, 1.0)
    val bit = if (rng.nextDouble01() < p0) 0 else 1
    val pOutcome = if (bit == 0) p0 else p1
    val invSqrt = if (pOutcome > 1e-15) 1.0 / sqrt(pOutcome) else 0.0
    for (i in 0 until dim) {
      if ((((i and bitMask) != 0) == (bit == 1))) {
        re[i] *= invSqrt
        im[i] *= invSqrt
      } else {
        re[i] = 0.0
        im[i] = 0.0
      }
    }
    if (rot != null) applyGateInPlace(re, im, numQubits, rot.adjoint(), intArrayOf(qubit))
    return QubitMeasurementRecord(qubit, basis, bit, p0, p1)
  }

  /** Evaluates exact `⟨ψ|O|ψ⟩` for a single-qubit Hermitian observable acting on [qubit]. */
  fun singleQubitExpectation(state: StateVectorResult, qubit: Int, observable: ComplexMatrix): CircuitResult<Double> {
    if (qubit !in 0 until state.numQubits) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("Qubit $qubit out of range"))
    }
    if (observable.rows != 2 || observable.cols != 2 || !observable.isHermitian()) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Observable must be 2x2 Hermitian"))
    }
    val amps = state.copyAmplitudes()
    val dim = amps.size
    val bitMask = 1 shl (state.numQubits - 1 - qubit)
    var r00 = 0.0
    var r11 = 0.0
    var r01Re = 0.0
    var r01Im = 0.0
    for (i in 0 until dim) {
      if ((i and bitMask) != 0) continue
      val a0 = amps[i]
      val a1 = amps[i or bitMask]
      r00 += a0.re * a0.re + a0.im * a0.im
      r11 += a1.re * a1.re + a1.im * a1.im
      // rho01 = sum a0 * conj(a1)
      r01Re += a0.re * a1.re + a0.im * a1.im
      r01Im += a0.im * a1.re - a0.re * a1.im
    }
    // Tr(rho * O) = r00*o00 + r11*o11 + 2*Re(r01*o10)
    val o10 = observable[1, 0]
    val expVal = r00 * observable[0, 0].re + r11 * observable[1, 1].re + 2.0 * (r01Re * o10.re - r01Im * o10.im)
    return CircuitResult.Ok(expVal)
  }

  /** Computes single-qubit reduced density matrix and Bloch sphere vector for [qubit]. */
  fun singleQubitBlochVector(state: StateVectorResult, qubit: Int): CircuitResult<BlochVector> {
    if (qubit !in 0 until state.numQubits) {
      return CircuitResult.Err(CircuitFailure.InvalidQubitIndex("Qubit $qubit out of range"))
    }
    val amps = state.copyAmplitudes()
    val bitMask = 1 shl (state.numQubits - 1 - qubit)
    var r00 = 0.0
    var r11 = 0.0
    var r01Re = 0.0
    var r01Im = 0.0
    for (i in amps.indices) {
      if ((i and bitMask) != 0) continue
      val a0 = amps[i]
      val a1 = amps[i or bitMask]
      r00 += a0.re * a0.re + a0.im * a0.im
      r11 += a1.re * a1.re + a1.im * a1.im
      r01Re += a0.re * a1.re + a0.im * a1.im
      r01Im += a0.im * a1.re - a0.re * a1.im
    }
    val rho1 = ComplexMatrix.fromRows(
      arrayOf(arrayOf(Complex(r00, 0.0), Complex(r01Re, r01Im)), arrayOf(Complex(r01Re, -r01Im), Complex(r11, 0.0))),
    )
    return CircuitResult.Ok(blochFromDensity(rho1))
  }

  /** Computes pure-state fidelity `F = |⟨a|b⟩|²`. */
  fun pureStateFidelity(a: Array<Complex>, b: Array<Complex>): CircuitResult<Double> {
    if (a.size != b.size || a.isEmpty()) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("State vectors must be non-empty and equal length"))
    }
    var sr = 0.0
    var si = 0.0
    for (i in a.indices) {
      sr += a[i].re * b[i].re + a[i].im * b[i].im
      si += a[i].re * b[i].im - a[i].im * b[i].re
    }
    return CircuitResult.Ok((sr * sr + si * si).coerceIn(0.0, 1.0))
  }
}
