package com.example.physics.circuits

import com.example.physics.foundations.ComplexLaResult
import com.example.physics.foundations.ComplexLuDecomposition
import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.SparseCsrMatrix
import com.example.physics.foundations.SparseResult
import com.example.physics.foundations.SparseTriplet
import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

/**
 * Modular, pure Kotlin/JVM Modified Nodal Analysis (MNA) solver supporting:
 * - Linear DC operating points (dense partial-pivoting [LuDecomposition]).
 * - Nonlinear DC operating points via damped/step-limited Newton–Raphson ([NonlinearBranchDevice],
 *   including [ShockleyDiodeDevice] with SPICE `pnjlim` clamping).
 * - Linear AC small-signal phasor analysis & frequency sweeps (`e^{+jωt}`, [ComplexLuDecomposition]).
 * - Time-domain transient analysis with `BACKWARD_EULER`, `TRAPEZOIDAL`, and `TRAPEZOIDAL_BE_STARTUP`
 *   companion models and explicit capacitor/inductor initial conditions.
 * - Topology validation (ground reference, floating/disconnected nodes, conflicting source loops)
 *   and residual diagnostics.
 * - Optional CSR conductance-matrix export via EF-5 [SparseCsrMatrix].
 */
object MnaCircuitSolver {

  private class MnaLayout(
    val nodeToIdx: Map<Int, Int>,
    val branchIdToIdx: Map<String, Int>,
    val voltageSources: List<MnaElement.VoltageSource>,
    val inductors: List<MnaElement.Inductor>,
    val vcvsList: List<MnaElement.Vcvs>,
  ) {
    val nodeCount: Int = nodeToIdx.size
    val branchCount: Int = branchIdToIdx.size
    val totalSize: Int = nodeCount + branchCount

    fun idx(node: Int): Int = if (node == 0) -1 else nodeToIdx.getValue(node)
  }

  private fun buildLayout(circuit: MnaCircuit): CircuitResult<MnaLayout> {
    if (circuit.elements.isEmpty()) {
      return CircuitResult.Err(CircuitFailure.InvalidTopology("Circuit contains no elements"))
    }
    if (!circuit.hasGroundReference) {
      return CircuitResult.Err(CircuitFailure.InvalidTopology("Circuit lacks a connection to ground node 0"))
    }
    val ids = HashSet<String>()
    for (el in circuit.elements) {
      if (!ids.add(el.id)) {
        return CircuitResult.Err(CircuitFailure.InvalidTopology("Duplicate element id: ${el.id}"))
      }
    }
    val nodeToIdx = LinkedHashMap<Int, Int>(circuit.nonGroundNodes.size)
    circuit.nonGroundNodes.forEachIndexed { i, n -> nodeToIdx[n] = i }

    val vs = ArrayList<MnaElement.VoltageSource>()
    val ind = ArrayList<MnaElement.Inductor>()
    val vcvs = ArrayList<MnaElement.Vcvs>()
    val branchMap = LinkedHashMap<String, Int>()
    var bCursor = nodeToIdx.size

    for (el in circuit.elements) {
      when (el) {
        is MnaElement.VoltageSource -> { vs.add(el); branchMap[el.id] = bCursor++ }
        is MnaElement.Inductor -> { ind.add(el); branchMap[el.id] = bCursor++ }
        is MnaElement.Vcvs -> { vcvs.add(el); branchMap[el.id] = bCursor++ }
        else -> Unit
      }
    }
    return CircuitResult.Ok(MnaLayout(nodeToIdx, branchMap, vs, ind, vcvs))
  }

  /** BFS reachability check from ground node `0` detecting floating or disconnected subcircuits. */
  private fun findFloatingNodes(circuit: MnaCircuit, includeCapacitors: Boolean): List<Int> {
    val adj = HashMap<Int, MutableList<Int>>()
    fun connect(a: Int, b: Int) {
      adj.getOrPut(a) { ArrayList() }.add(b)
      adj.getOrPut(b) { ArrayList() }.add(a)
    }
    for (el in circuit.elements) {
      when (el) {
        is MnaElement.Resistor -> connect(el.nPlus, el.nMinus)
        is MnaElement.Capacitor -> if (includeCapacitors) connect(el.nPlus, el.nMinus)
        is MnaElement.Inductor -> connect(el.nPlus, el.nMinus)
        is MnaElement.VoltageSource -> connect(el.nPlus, el.nMinus)
        is MnaElement.CurrentSource -> connect(el.nFrom, el.nTo)
        is MnaElement.Vccs -> { connect(el.nOutPlus, el.nOutMinus); connect(el.nCtrlPlus, el.nCtrlMinus) }
        is MnaElement.Vcvs -> connect(el.nOutPlus, el.nOutMinus)
        is MnaElement.NonlinearBranch -> connect(el.nPlus, el.nMinus)
      }
    }
    val visited = HashSet<Int>()
    val q = ArrayDeque<Int>()
    visited.add(0)
    q.add(0)
    while (q.isNotEmpty()) {
      val u = q.removeFirst()
      adj[u]?.forEach { v -> if (visited.add(v)) q.add(v) }
    }
    return circuit.nonGroundNodes.filter { it !in visited }
  }

  /** Exports the static real DC conductance/MNA matrix as an EF-5 [SparseCsrMatrix]. */
  fun exportDcMatrixCsr(circuit: MnaCircuit, options: MnaOptions = MnaOptions()): CircuitResult<SparseCsrMatrix> {
    val layout = when (val r = buildLayout(circuit)) {
      is CircuitResult.Ok -> r.value
      is CircuitResult.Err -> return r
    }
    val (mat, _) = assembleLinearDcSystem(circuit, layout, options.gMinShuntS)
    val triplets = ArrayList<SparseTriplet>()
    val n = layout.totalSize
    for (r in 0 until n) {
      for (c in 0 until n) {
        val v = mat[r * n + c]
        if (v != 0.0) triplets.add(SparseTriplet(r, c, v))
      }
    }
    return when (val r = SparseCsrMatrix.fromTriplets(n, n, triplets)) {
      is SparseResult.Ok -> CircuitResult.Ok(r.value)
      is SparseResult.Err -> CircuitResult.Err(CircuitFailure.InvalidInput(r.failure.toString()))
    }
  }

  private fun assembleLinearDcSystem(
    circuit: MnaCircuit,
    layout: MnaLayout,
    gMinShuntS: Double,
  ): Pair<DoubleArray, DoubleArray> {
    val n = layout.totalSize
    val a = DoubleArray(n * n)
    val b = DoubleArray(n)
    fun addA(r: Int, c: Int, v: Double) {
      if (r >= 0 && c >= 0) a[r * n + c] += v
    }
    fun addB(r: Int, v: Double) {
      if (r >= 0) b[r] += v
    }
    if (gMinShuntS > 0.0) {
      for (i in 0 until layout.nodeCount) addA(i, i, gMinShuntS)
    }
    for (el in circuit.elements) {
      when (el) {
        is MnaElement.Resistor -> {
          val g = 1.0 / el.resistanceOhm
          val p = layout.idx(el.nPlus)
          val m = layout.idx(el.nMinus)
          addA(p, p, g); addA(m, m, g); addA(p, m, -g); addA(m, p, -g)
        }
        is MnaElement.Capacitor -> Unit // Open circuit at DC
        is MnaElement.Inductor -> {
          val k = layout.branchIdToIdx.getValue(el.id)
          val p = layout.idx(el.nPlus)
          val m = layout.idx(el.nMinus)
          addA(p, k, 1.0); addA(m, k, -1.0)
          addA(k, p, 1.0); addA(k, m, -1.0)
        }
        is MnaElement.VoltageSource -> {
          val k = layout.branchIdToIdx.getValue(el.id)
          val p = layout.idx(el.nPlus)
          val m = layout.idx(el.nMinus)
          addA(p, k, 1.0); addA(m, k, -1.0)
          addA(k, p, 1.0); addA(k, m, -1.0)
          addB(k, el.dcVoltageV)
        }
        is MnaElement.CurrentSource -> {
          val f = layout.idx(el.nFrom)
          val t = layout.idx(el.nTo)
          addB(f, -el.dcCurrentA); addB(t, el.dcCurrentA)
        }
        is MnaElement.Vccs -> {
          val op = layout.idx(el.nOutPlus); val om = layout.idx(el.nOutMinus)
          val cp = layout.idx(el.nCtrlPlus); val cm = layout.idx(el.nCtrlMinus)
          val gm = el.transconductanceS
          addA(op, cp, gm); addA(op, cm, -gm); addA(om, cp, -gm); addA(om, cm, gm)
        }
        is MnaElement.Vcvs -> {
          val k = layout.branchIdToIdx.getValue(el.id)
          val op = layout.idx(el.nOutPlus); val om = layout.idx(el.nOutMinus)
          val cp = layout.idx(el.nCtrlPlus); val cm = layout.idx(el.nCtrlMinus)
          addA(op, k, 1.0); addA(om, k, -1.0)
          addA(k, op, 1.0); addA(k, om, -1.0)
          addA(k, cp, -el.gain); addA(k, cm, el.gain)
        }
        is MnaElement.NonlinearBranch -> Unit
      }
    }
    return Pair(a, b)
  }

  private fun solveRealDense(n: Int, aData: DoubleArray, bData: DoubleArray): CircuitResult<DoubleArray> {
    val mat = when (val r = DenseMatrix.fromRowMajor(n, n, aData)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return CircuitResult.Err(CircuitFailure.InvalidInput(r.failure.toString()))
    }
    val lu = when (val r = LuDecomposition.factorize(mat)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
    return when (val r = lu.solve(bData)) {
      is LinearAlgebraResult.Ok -> CircuitResult.Ok(r.value)
      is LinearAlgebraResult.Err -> CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
  }

  private fun residualInfNorm(n: Int, aData: DoubleArray, x: DoubleArray, bData: DoubleArray): Double {
    var maxRes = 0.0
    for (r in 0 until n) {
      var s = 0.0
      val off = r * n
      for (c in 0 until n) s += aData[off + c] * x[c]
      maxRes = max(maxRes, abs(s - bData[r]))
    }
    return maxRes
  }

  private fun buildDcResult(
    status: MnaStatus,
    layout: MnaLayout,
    x: DoubleArray,
    iters: Int,
    resNorm: Double,
  ): DcOperatingPointResult {
    val vMap = LinkedHashMap<Int, Double>(layout.nodeCount)
    for ((node, i) in layout.nodeToIdx) vMap[node] = x[i]
    val iMap = LinkedHashMap<String, Double>(layout.branchCount)
    for ((id, i) in layout.branchIdToIdx) iMap[id] = x[i]
    return DcOperatingPointResult(status, vMap, iMap, iters, resNorm)
  }

  /**
   * Solves DC operating point. Uses direct [LuDecomposition] for linear circuits and step-limited
   * Newton–Raphson for circuits containing [MnaElement.NonlinearBranch] devices.
   */
  fun solveDcOperatingPoint(
    circuit: MnaCircuit,
    options: MnaOptions = MnaOptions(),
    initialGuess: Map<Int, Double> = emptyMap(),
  ): CircuitResult<DcOperatingPointResult> {
    val layout = when (val r = buildLayout(circuit)) {
      is CircuitResult.Ok -> r.value
      is CircuitResult.Err -> return r
    }
    val floating = findFloatingNodes(circuit, includeCapacitors = false)
    if (floating.isNotEmpty() && options.gMinShuntS <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidTopology("DC floating node(s) disconnected from ground: $floating"))
    }
    val (baseA, baseB) = assembleLinearDcSystem(circuit, layout, options.gMinShuntS)
    val n = layout.totalSize

    if (!circuit.hasNonlinearElements) {
      val x = when (val r = solveRealDense(n, baseA, baseB)) {
        is CircuitResult.Ok -> r.value
        is CircuitResult.Err -> return r
      }
      val res = residualInfNorm(n, baseA, x, baseB)
      return CircuitResult.Ok(buildDcResult(MnaStatus.CONVERGED, layout, x, 1, res))
    }

    val xInit = DoubleArray(n)
    for ((node, v) in initialGuess) {
      val i = layout.nodeToIdx[node]
      if (i != null && v.isFinite()) xInit[i] = v
    }
    return solveNonlinearStep(circuit, layout, baseA, baseB, xInit, options)
  }

  private fun solveNonlinearStep(
    circuit: MnaCircuit,
    layout: MnaLayout,
    baseA: DoubleArray,
    baseB: DoubleArray,
    xStart: DoubleArray,
    options: MnaOptions,
  ): CircuitResult<DcOperatingPointResult> {
    val n = layout.totalSize
    var x = xStart.copyOf()
    val nlElements = circuit.elements.filterIsInstance<MnaElement.NonlinearBranch>()
    val prevDevV = DoubleArray(nlElements.size) { k ->
      val el = nlElements[k]
      val vp = if (el.nPlus == 0) 0.0 else x[layout.idx(el.nPlus)]
      val vm = if (el.nMinus == 0) 0.0 else x[layout.idx(el.nMinus)]
      vp - vm
    }

    for (iter in 1..options.maxNewtonIterations) {
      val jMat = baseA.copyOf()
      val rhs = baseB.copyOf()
      fun addJ(r: Int, c: Int, v: Double) {
        if (r >= 0 && c >= 0) jMat[r * n + c] += v
      }
      fun addRhs(r: Int, v: Double) {
        if (r >= 0) rhs[r] += v
      }

      // Linearized companion stamp: I(V) ≈ I(V_k) + g_d (V - V_k) => g_d V = g_d V_k - I(V_k)
      for (k in nlElements.indices) {
        val el = nlElements[k]
        val vk = prevDevV[k]
        val eval = el.device.evaluate(vk)
        if (!eval.currentA.isFinite() || !eval.conductanceS.isFinite()) {
          return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Device ${el.id} returned non-finite evaluation at V=$vk"))
        }
        val iEq = eval.currentA - eval.conductanceS * vk
        val p = layout.idx(el.nPlus)
        val m = layout.idx(el.nMinus)
        addJ(p, p, eval.conductanceS); addJ(m, m, eval.conductanceS)
        addJ(p, m, -eval.conductanceS); addJ(m, p, -eval.conductanceS)
        addRhs(p, -iEq); addRhs(m, iEq)
      }

      val xNext = when (val r = solveRealDense(n, jMat, rhs)) {
        is CircuitResult.Ok -> r.value
        is CircuitResult.Err -> return r
      }
      if (xNext.any { !it.isFinite() }) {
        return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Newton iterate became non-finite at iteration $iter"))
      }

      // Compute step norm & limit nonlinear branch voltages (SPICE pnjlim)
      var maxDx = 0.0
      var scaleX = 1.0
      for (i in 0 until n) {
        maxDx = max(maxDx, abs(xNext[i] - x[i]))
        scaleX = max(scaleX, abs(xNext[i]))
      }

      var maxDevLimErr = 0.0
      for (k in nlElements.indices) {
        val el = nlElements[k]
        val vp = if (el.nPlus == 0) 0.0 else xNext[layout.idx(el.nPlus)]
        val vm = if (el.nMinus == 0) 0.0 else xNext[layout.idx(el.nMinus)]
        val vRaw = vp - vm
        val vLim = el.device.limitVoltageStep(prevDevV[k], vRaw)
        maxDevLimErr = max(maxDevLimErr, abs(vLim - vRaw))
        prevDevV[k] = vLim
      }

      x = xNext

      // Evaluate true nonlinear KCL residual norm
      val kclRes = DoubleArray(n)
      for (r in 0 until n) {
        var s = -baseB[r]
        val off = r * n
        for (c in 0 until n) s += baseA[off + c] * x[c]
        kclRes[r] = s
      }
      for (k in nlElements.indices) {
        val el = nlElements[k]
        val vp = if (el.nPlus == 0) 0.0 else x[layout.idx(el.nPlus)]
        val vm = if (el.nMinus == 0) 0.0 else x[layout.idx(el.nMinus)]
        val iDev = el.device.evaluate(vp - vm).currentA
        val p = layout.idx(el.nPlus)
        val m = layout.idx(el.nMinus)
        if (p >= 0) kclRes[p] += iDev
        if (m >= 0) kclRes[m] -= iDev
      }
      var resInf = 0.0
      for (v in kclRes) resInf = max(resInf, abs(v))

      if (maxDx <= options.absTol + options.relTol * scaleX &&
        maxDevLimErr <= options.absTol + options.relTol * 10.0 &&
        resInf <= options.absTol * 100.0 + options.relTol * max(1.0, resInf)
      ) {
        return CircuitResult.Ok(buildDcResult(MnaStatus.CONVERGED, layout, x, iter, resInf))
      }
    }
    return CircuitResult.Err(
      CircuitFailure.ConvergenceFailure("Newton–Raphson did not converge within ${options.maxNewtonIterations} iterations"),
    )
  }

  /**
   * Linear AC small-signal phasor analysis at [frequencyHz] (`e^{+jωt}` engineering convention).
   * Reuses EF-4 [ComplexMatrix] and [ComplexLuDecomposition].
   */
  fun solveAc(
    circuit: MnaCircuit,
    frequencyHz: Double,
    options: MnaOptions = MnaOptions(),
  ): CircuitResult<AcAnalysisResult> {
    if (!frequencyHz.isFinite() || frequencyHz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("AC frequencyHz must be finite and > 0"))
    }
    val layout = when (val r = buildLayout(circuit)) {
      is CircuitResult.Ok -> r.value
      is CircuitResult.Err -> return r
    }
    val floating = findFloatingNodes(circuit, includeCapacitors = true)
    if (floating.isNotEmpty() && options.gMinShuntS <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidTopology("AC floating node(s): $floating"))
    }
    val omega = 2.0 * PI * frequencyHz
    val n = layout.totalSize
    val a = Array(n) { Array(n) { Complex.ZERO } }
    val b = Array(n) { Complex.ZERO }
    fun addA(r: Int, c: Int, z: Complex) {
      if (r >= 0 && c >= 0) a[r][c] = a[r][c] + z
    }
    fun addB(r: Int, z: Complex) {
      if (r >= 0) b[r] = b[r] + z
    }
    if (options.gMinShuntS > 0.0) {
      val gm = Complex(options.gMinShuntS, 0.0)
      for (i in 0 until layout.nodeCount) addA(i, i, gm)
    }
    for (el in circuit.elements) {
      when (el) {
        is MnaElement.Resistor -> {
          val y = Complex(1.0 / el.resistanceOhm, 0.0)
          val p = layout.idx(el.nPlus); val m = layout.idx(el.nMinus)
          addA(p, p, y); addA(m, m, y); addA(p, m, -y); addA(m, p, -y)
        }
        is MnaElement.Capacitor -> {
          val y = Complex(0.0, omega * el.capacitanceF)
          val p = layout.idx(el.nPlus); val m = layout.idx(el.nMinus)
          addA(p, p, y); addA(m, m, y); addA(p, m, -y); addA(m, p, -y)
        }
        is MnaElement.Inductor -> {
          val k = layout.branchIdToIdx.getValue(el.id)
          val p = layout.idx(el.nPlus); val m = layout.idx(el.nMinus)
          addA(p, k, Complex.ONE); addA(m, k, Complex.MINUS_ONE)
          addA(k, p, Complex.ONE); addA(k, m, Complex.MINUS_ONE)
          addA(k, k, Complex(0.0, -omega * el.inductanceH))
        }
        is MnaElement.VoltageSource -> {
          val k = layout.branchIdToIdx.getValue(el.id)
          val p = layout.idx(el.nPlus); val m = layout.idx(el.nMinus)
          addA(p, k, Complex.ONE); addA(m, k, Complex.MINUS_ONE)
          addA(k, p, Complex.ONE); addA(k, m, Complex.MINUS_ONE)
          addB(k, el.acPhasorV)
        }
        is MnaElement.CurrentSource -> {
          val f = layout.idx(el.nFrom); val t = layout.idx(el.nTo)
          addB(f, -el.acPhasorA); addB(t, el.acPhasorA)
        }
        is MnaElement.Vccs -> {
          val op = layout.idx(el.nOutPlus); val om = layout.idx(el.nOutMinus)
          val cp = layout.idx(el.nCtrlPlus); val cm = layout.idx(el.nCtrlMinus)
          val gm = Complex(el.transconductanceS, 0.0)
          addA(op, cp, gm); addA(op, cm, -gm); addA(om, cp, -gm); addA(om, cm, gm)
        }
        is MnaElement.Vcvs -> {
          val k = layout.branchIdToIdx.getValue(el.id)
          val op = layout.idx(el.nOutPlus); val om = layout.idx(el.nOutMinus)
          val cp = layout.idx(el.nCtrlPlus); val cm = layout.idx(el.nCtrlMinus)
          val mu = Complex(el.gain, 0.0)
          addA(op, k, Complex.ONE); addA(om, k, Complex.MINUS_ONE)
          addA(k, op, Complex.ONE); addA(k, om, Complex.MINUS_ONE)
          addA(k, cp, -mu); addA(k, cm, mu)
        }
        is MnaElement.NonlinearBranch -> {
          return CircuitResult.Err(CircuitFailure.InvalidInput("AC small-signal requires linearized devices; remove nonlinear branch ${el.id}"))
        }
      }
    }
    val mat = ComplexMatrix.fromRows(a)
    val lu = when (val r = ComplexLuDecomposition.factorize(mat)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
    val x = when (val r = lu.solve(b)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
    var maxRes = 0.0
    for (r in 0 until n) {
      var s = Complex.ZERO
      for (c in 0 until n) s += a[r][c] * x[c]
      maxRes = max(maxRes, (s - b[r]).abs())
    }
    val vMap = LinkedHashMap<Int, Complex>(layout.nodeCount)
    for ((node, i) in layout.nodeToIdx) vMap[node] = x[i]
    val iMap = LinkedHashMap<String, Complex>(layout.branchCount)
    for ((id, i) in layout.branchIdToIdx) iMap[id] = x[i]
    return CircuitResult.Ok(AcAnalysisResult(MnaStatus.CONVERGED, frequencyHz, vMap, iMap, maxRes))
  }

  /** Frequency sweep wrapper returning [AcAnalysisResult] for each frequency in [frequenciesHz]. */
  fun sweepAc(
    circuit: MnaCircuit,
    frequenciesHz: DoubleArray,
    options: MnaOptions = MnaOptions(),
  ): CircuitResult<List<AcAnalysisResult>> {
    val out = ArrayList<AcAnalysisResult>(frequenciesHz.size)
    for (f in frequenciesHz) {
      when (val r = solveAc(circuit, f, options)) {
        is CircuitResult.Ok -> out.add(r.value)
        is CircuitResult.Err -> return r
      }
    }
    return CircuitResult.Ok(out)
  }

  /**
   * Time-domain transient simulation from `t = 0` to `tStopS` with fixed step `dtS`.
   * Respects explicit capacitor `initialVoltageV` and inductor `initialCurrentA` conditions.
   */
  fun solveTransient(
    circuit: MnaCircuit,
    tStopS: Double,
    dtS: Double,
    method: TransientMethod = TransientMethod.TRAPEZOIDAL_BE_STARTUP,
    options: MnaOptions = MnaOptions(),
  ): CircuitResult<TransientResult> {
    if (!tStopS.isFinite() || !dtS.isFinite() || tStopS <= 0.0 || dtS <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require finite tStopS > 0 and dtS > 0"))
    }
    val layout = when (val r = buildLayout(circuit)) {
      is CircuitResult.Ok -> r.value
      is CircuitResult.Err -> return r
    }
    val floating = findFloatingNodes(circuit, includeCapacitors = true)
    if (floating.isNotEmpty() && options.gMinShuntS <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidTopology("Transient floating node(s): $floating"))
    }
    val steps = kotlin.math.max(1, kotlin.math.ceil((tStopS / dtS) - 1e-12).toInt())
    if (steps > 200_000) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Step count ($steps) exceeds safety cap 200,000"))
    }
    val uniformH = tStopS / steps.toDouble()
    val n = layout.totalSize
    val times = DoubleArray(steps + 1) { i -> if (i == steps) tStopS else i * uniformH }
    val nodeTraces = LinkedHashMap<Int, DoubleArray>(layout.nodeCount)
    for (node in circuit.nonGroundNodes) nodeTraces[node] = DoubleArray(steps + 1)
    val branchTraces = LinkedHashMap<String, DoubleArray>(layout.branchCount)
    for (id in layout.branchIdToIdx.keys) branchTraces[id] = DoubleArray(steps + 1)

    val caps = circuit.elements.filterIsInstance<MnaElement.Capacitor>()
    val inds = layout.inductors
    val capVPrev = DoubleArray(caps.size) { caps[it].initialVoltageV }
    val capIPrev = DoubleArray(caps.size)
    val indVPrev = DoubleArray(inds.size)
    val indIPrev = DoubleArray(inds.size) { inds[it].initialCurrentA }

    // Record t = 0 state (initial conditions for C and L)
    for (i in caps.indices) {
      val c = caps[i]
      if (c.nPlus != 0 && c.nMinus == 0) nodeTraces[c.nPlus]!![0] = c.initialVoltageV
    }
    for (i in inds.indices) {
      branchTraces[inds[i].id]!![0] = inds[i].initialCurrentA
    }

    var maxIters = 1
    var maxRes = 0.0
    var xPrev = DoubleArray(n)
    for (node in circuit.nonGroundNodes) {
      xPrev[layout.idx(node)] = nodeTraces[node]!![0]
    }
    for (i in inds.indices) {
      xPrev[layout.branchIdToIdx.getValue(inds[i].id)] = inds[i].initialCurrentA
    }

    for (step in 1..steps) {
      val t = times[step]
      val h = t - times[step - 1]
      val useBe = (method == TransientMethod.BACKWARD_EULER) ||
        (method == TransientMethod.TRAPEZOIDAL_BE_STARTUP && step == 1)

      val a = DoubleArray(n * n)
      val b = DoubleArray(n)
      fun addA(r: Int, c: Int, v: Double) {
        if (r >= 0 && c >= 0) a[r * n + c] += v
      }
      fun addB(r: Int, v: Double) {
        if (r >= 0) b[r] += v
      }
      if (options.gMinShuntS > 0.0) {
        for (i in 0 until layout.nodeCount) addA(i, i, options.gMinShuntS)
      }

      for (el in circuit.elements) {
        when (el) {
          is MnaElement.Resistor -> {
            val g = 1.0 / el.resistanceOhm
            val p = layout.idx(el.nPlus); val m = layout.idx(el.nMinus)
            addA(p, p, g); addA(m, m, g); addA(p, m, -g); addA(m, p, -g)
          }
          is MnaElement.VoltageSource -> {
            val k = layout.branchIdToIdx.getValue(el.id)
            val p = layout.idx(el.nPlus); val m = layout.idx(el.nMinus)
            addA(p, k, 1.0); addA(m, k, -1.0)
            addA(k, p, 1.0); addA(k, m, -1.0)
            val vt = el.waveform(t)
            if (!vt.isFinite()) return CircuitResult.Err(CircuitFailure.NonFiniteInput("Source ${el.id} non-finite at t=$t"))
            addB(k, vt)
          }
          is MnaElement.CurrentSource -> {
            val f = layout.idx(el.nFrom); val to = layout.idx(el.nTo)
            val itVal = el.waveform(t)
            if (!itVal.isFinite()) return CircuitResult.Err(CircuitFailure.NonFiniteInput("Source ${el.id} non-finite at t=$t"))
            addB(f, -itVal); addB(to, itVal)
          }
          is MnaElement.Vccs -> {
            val op = layout.idx(el.nOutPlus); val om = layout.idx(el.nOutMinus)
            val cp = layout.idx(el.nCtrlPlus); val cm = layout.idx(el.nCtrlMinus)
            val gm = el.transconductanceS
            addA(op, cp, gm); addA(op, cm, -gm); addA(om, cp, -gm); addA(om, cm, gm)
          }
          is MnaElement.Vcvs -> {
            val k = layout.branchIdToIdx.getValue(el.id)
            val op = layout.idx(el.nOutPlus); val om = layout.idx(el.nOutMinus)
            val cp = layout.idx(el.nCtrlPlus); val cm = layout.idx(el.nCtrlMinus)
            addA(op, k, 1.0); addA(om, k, -1.0)
            addA(k, op, 1.0); addA(k, om, -1.0)
            addA(k, cp, -el.gain); addA(k, cm, el.gain)
          }
          is MnaElement.Capacitor, is MnaElement.Inductor, is MnaElement.NonlinearBranch -> Unit
        }
      }

      // Stamp capacitor companion models
      for (i in caps.indices) {
        val c = caps[i]
        val p = layout.idx(c.nPlus); val m = layout.idx(c.nMinus)
        val gEq = if (useBe) c.capacitanceF / h else (2.0 * c.capacitanceF) / h
        val iHist = if (useBe) gEq * capVPrev[i] else gEq * capVPrev[i] + capIPrev[i]
        addA(p, p, gEq); addA(m, m, gEq); addA(p, m, -gEq); addA(m, p, -gEq)
        addB(p, iHist); addB(m, -iHist)
      }

      // Stamp inductor branch companion models
      for (i in inds.indices) {
        val l = inds[i]
        val k = layout.branchIdToIdx.getValue(l.id)
        val p = layout.idx(l.nPlus); val m = layout.idx(l.nMinus)
        val zEq = if (useBe) l.inductanceH / h else (2.0 * l.inductanceH) / h
        val rhs = if (useBe) -zEq * indIPrev[i] else -zEq * indIPrev[i] - indVPrev[i]
        addA(p, k, 1.0); addA(m, k, -1.0)
        addA(k, p, 1.0); addA(k, m, -1.0)
        addA(k, k, -zEq)
        addB(k, rhs)
      }

      val xNext: DoubleArray
      if (!circuit.hasNonlinearElements) {
        xNext = when (val r = solveRealDense(n, a, b)) {
          is CircuitResult.Ok -> r.value
          is CircuitResult.Err -> return r
        }
        maxRes = max(maxRes, residualInfNorm(n, a, xNext, b))
      } else {
        val nlRes = when (val r = solveNonlinearStep(circuit, layout, a, b, xPrev, options)) {
          is CircuitResult.Ok -> r.value
          is CircuitResult.Err -> return r
        }
        maxIters = max(maxIters, nlRes.iterations)
        maxRes = max(maxRes, nlRes.residualInfNorm)
        xNext = DoubleArray(n)
        for ((node, idx) in layout.nodeToIdx) xNext[idx] = nlRes.nodeVoltage(node)
        for ((id, idx) in layout.branchIdToIdx) xNext[idx] = nlRes.branchCurrent(id)
      }

      // Update capacitor & inductor history states
      for (i in caps.indices) {
        val c = caps[i]
        val vp = if (c.nPlus == 0) 0.0 else xNext[layout.idx(c.nPlus)]
        val vm = if (c.nMinus == 0) 0.0 else xNext[layout.idx(c.nMinus)]
        val vNow = vp - vm
        val gEq = if (useBe) c.capacitanceF / h else (2.0 * c.capacitanceF) / h
        val iNow = if (useBe) gEq * (vNow - capVPrev[i]) else gEq * (vNow - capVPrev[i]) - capIPrev[i]
        capVPrev[i] = vNow
        capIPrev[i] = iNow
      }
      for (i in inds.indices) {
        val l = inds[i]
        val vp = if (l.nPlus == 0) 0.0 else xNext[layout.idx(l.nPlus)]
        val vm = if (l.nMinus == 0) 0.0 else xNext[layout.idx(l.nMinus)]
        indVPrev[i] = vp - vm
        indIPrev[i] = xNext[layout.branchIdToIdx.getValue(l.id)]
      }

      for ((node, idx) in layout.nodeToIdx) nodeTraces[node]!![step] = xNext[idx]
      for ((id, idx) in layout.branchIdToIdx) branchTraces[id]!![step] = xNext[idx]
      xPrev = xNext
    }

    return CircuitResult.Ok(TransientResult(MnaStatus.CONVERGED, method, times, nodeTraces, branchTraces, maxIters, maxRes))
  }
}
