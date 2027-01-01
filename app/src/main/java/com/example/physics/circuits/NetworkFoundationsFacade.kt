package com.example.physics.circuits

import com.example.physics.foundations.ComplexLaResult
import com.example.physics.foundations.ComplexLuDecomposition
import com.example.physics.foundations.ComplexMatrix
import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import kotlin.math.PI
import kotlin.math.abs

/**
 * Pure Kotlin/JVM facade for C101 (Network graph theory) and C102 (Two-port networks).
 *
 * Reuses [DenseMatrix], [ComplexMatrix], [ComplexLuDecomposition],
 * [CircuitAnalysisEngine.twoPortZToY], [CircuitAnalysisEngine.twoPortZToAbcd],
 * and [CircuitAnalysisEngine.cascadeTwoPorts].
 */
object NetworkFoundationsFacade {

  enum class GraphTopology(val label: String, val nodeCount: Int, val edges: List<Pair<Int, Int>>) {
    BRIDGE("Wheatstone Bridge", 4, listOf(0 to 1, 0 to 2, 1 to 2, 1 to 3, 2 to 3)),
    TWO_MESH("Two-Mesh Window", 4, listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 1 to 3)),
    LADDER_PI("Pi-Ladder (4N, 5B)", 4, listOf(0 to 1, 1 to 2, 2 to 0, 2 to 3, 3 to 0)),
    K4_COMPLETE("Complete K₄ (4N, 6B)", 4, listOf(0 to 1, 0 to 2, 0 to 3, 1 to 2, 1 to 3, 2 to 3)),
  }

  enum class TwoPortPreset(val label: String) {
    T_NETWORK("T-Section (R₁, R₂, R₃)"),
    PI_NETWORK("π-Section (Rₐ, R_b, R_c)"),
    RC_LOWPASS_2P("Series R + Shunt C"),
  }

  data class GraphAnalysisResult(
    val topology: GraphTopology,
    val nodesN: Int,
    val branchesB: Int,
    val connectedComponents: Int,
    val treeBranches: Int,
    val linksCount: Int,
    val independentLoops: Int,
    val incidenceMatrix: DenseMatrix,
    val reducedIncidence: DenseMatrix,
    val treeEdgeIndices: List<Int>,
    val linkEdgeIndices: List<Int>,
    val tieSetBf: DenseMatrix,
    val cutSetQf: DenseMatrix,
    val orthogonalityResidual: Double, // ||A_r * B_f^T||_inf
    val kclKvlOrthogonalityOk: Boolean,
  )

  data class TwoPortSummaryResult(
    val preset: TwoPortPreset,
    val frequencyHz: Double,
    val zMatrix: ComplexMatrix,
    val yMatrix: ComplexMatrix?,
    val hMatrix: ComplexMatrix?,
    val abcdMatrix: ComplexMatrix?,
    val cascadedAbcd: ComplexMatrix?,
    val isReciprocal: Boolean,
    val isSymmetric: Boolean,
    val detAbcd: Complex?,
    val zInLoadedOhm: Complex?,
    val zOutLoadedOhm: Complex?,
    val voltageGainLoaded: Complex?,
    val conversionNotes: String,
  )

  // C101 — Oriented incidence matrix, spanning tree, fundamental tie-set/cut-set, orthogonality check
  fun analyzeGraphTopology(topology: GraphTopology): CircuitResult<GraphAnalysisResult> {
    val n = topology.nodeCount
    val edges = topology.edges
    val b = edges.size
    if (n < 2 || b < 1) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Graph requires >= 2 nodes and >= 1 branch"))
    }

    // Full oriented incidence matrix A (n x b): +1 leaves from, -1 enters to
    val aData = DoubleArray(n * b)
    edges.forEachIndexed { eIdx, (u, v) ->
      aData[u * b + eIdx] = 1.0
      aData[v * b + eIdx] = -1.0
    }
    val aMat = (DenseMatrix.fromRowMajor(n, b, aData) as LinearAlgebraResult.Ok).value
    // Reduced incidence matrix A_r removes reference node 0
    val arData = DoubleArray((n - 1) * b)
    for (r in 1 until n) {
      for (c in 0 until b) {
        arData[(r - 1) * b + c] = aData[r * b + c]
      }
    }
    val arMat = (DenseMatrix.fromRowMajor(n - 1, b, arData) as LinearAlgebraResult.Ok).value

    // BFS spanning tree from node 0
    val visited = BooleanArray(n)
    visited[0] = true
    val parent = IntArray(n) { -1 }
    val parentEdge = IntArray(n) { -1 }
    val parentDir = IntArray(n) { 0 } // +1 if tree edge goes parent->node, -1 if node->parent
    val depth = IntArray(n)
    val queue = ArrayDeque<Int>()
    queue.add(0)
    val treeEdges = ArrayList<Int>()
    val inTree = BooleanArray(b)

    while (queue.isNotEmpty()) {
      val u = queue.removeFirst()
      edges.forEachIndexed { eIdx, (from, to) ->
        val next = when {
          from == u && !visited[to] -> to
          to == u && !visited[from] -> from
          else -> -1
        }
        if (next != -1) {
          visited[next] = true
          parent[next] = u
          parentEdge[next] = eIdx
          parentDir[next] = if (from == u) 1 else -1
          depth[next] = depth[u] + 1
          inTree[eIdx] = true
          treeEdges.add(eIdx)
          queue.add(next)
        }
      }
    }
    val components = if (visited.all { it }) 1 else visited.count { !it } + 1
    val links = (0 until b).filter { !inTree[it] }
    val lCount = links.size

    // Build fundamental tie-set (loop) matrix B_f (lCount x b)
    val bfData = DoubleArray(lCount * b)
    links.forEachIndexed { row, linkIdx ->
      val (u0, v0) = edges[linkIdx]
      // Follow link edge u0 -> v0 with orientation +1, then return along tree path v0 -> u0
      bfData[row * b + linkIdx] = 1.0
      var cu = v0
      var cv = u0
      // Climb from cu and cv to LCA collecting oriented edges along v0 -> u0
      val pathFromV = ArrayList<Pair<Int, Double>>() // (edgeIdx, sign along v0->LCA)
      val pathFromU = ArrayList<Pair<Int, Double>>() // (edgeIdx, sign along u0->LCA)
      while (depth[cu] > depth[cv]) {
        val e = parentEdge[cu]
        // Stepping cu -> parent[cu]: opposite of parentDir[cu]
        pathFromV.add(e to (-parentDir[cu]).toDouble())
        cu = parent[cu]
      }
      while (depth[cv] > depth[cu]) {
        val e = parentEdge[cv]
        pathFromU.add(e to (-parentDir[cv]).toDouble())
        cv = parent[cv]
      }
      while (cu != cv) {
        pathFromV.add(parentEdge[cu] to (-parentDir[cu]).toDouble())
        pathFromU.add(parentEdge[cv] to (-parentDir[cv]).toDouble())
        cu = parent[cu]
        cv = parent[cv]
      }
      for ((e, s) in pathFromV) bfData[row * b + e] += s
      for ((e, s) in pathFromU) bfData[row * b + e] -= s // reverse for LCA -> u0
    }
    val bfMat = (DenseMatrix.fromRowMajor(lCount, b, bfData) as LinearAlgebraResult.Ok).value

    // Build fundamental cut-set matrix Q_f = [I | -B_tree^T] (|T| x b)
    val tCount = treeEdges.size
    val qfData = DoubleArray(tCount * b)
    treeEdges.forEachIndexed { tRow, tEdgeIdx ->
      qfData[tRow * b + tEdgeIdx] = 1.0
      links.forEachIndexed { lRow, lEdgeIdx ->
        qfData[tRow * b + lEdgeIdx] = -bfData[lRow * b + tEdgeIdx]
      }
    }
    val qfMat = (DenseMatrix.fromRowMajor(tCount, b, qfData) as LinearAlgebraResult.Ok).value

    // Verify fundamental Tellegen/Kirchhoff orthogonality: A_r * B_f^T == 0
    var maxRes = 0.0
    for (r in 0 until arMat.rows) {
      for (l in 0 until bfMat.rows) {
        var acc = 0.0
        for (c in 0 until b) {
          acc += arMat[r, c] * bfMat[l, c]
        }
        val a = abs(acc)
        if (a > maxRes) maxRes = a
      }
    }

    return CircuitResult.Ok(
      GraphAnalysisResult(
        topology = topology,
        nodesN = n,
        branchesB = b,
        connectedComponents = components,
        treeBranches = tCount,
        linksCount = lCount,
        independentLoops = lCount,
        incidenceMatrix = aMat,
        reducedIncidence = arMat,
        treeEdgeIndices = treeEdges,
        linkEdgeIndices = links,
        tieSetBf = bfMat,
        cutSetQf = qfMat,
        orthogonalityResidual = maxRes,
        kclKvlOrthogonalityOk = maxRes < 1e-10,
      ),
    )
  }

  /**
   * C102 — Two-port network parameter analysis using a single consistent sign convention:
   * - Z, Y, h: `I₁` enters port 1+, `I₂` enters port 2+.
   * - ABCD: `V₁ = A V₂ − B I₂`, `I₁ = C V₂ − D I₂` (matches [CircuitAnalysisEngine.twoPortZToAbcd]).
   */
  fun evaluateTwoPort(
    preset: TwoPortPreset,
    r1Ohm: Double,
    r2Ohm: Double,
    r3Ohm: Double,
    capUf: Double = 1.0,
    frequencyHz: Double = 1000.0,
    zSourceOhm: Double = 50.0,
    zLoadOhm: Double = 100.0,
  ): CircuitResult<TwoPortSummaryResult> {
    if (!r1Ohm.isFinite() || !r2Ohm.isFinite() || !r3Ohm.isFinite() || !frequencyHz.isFinite() || !zLoadOhm.isFinite()) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Two-port parameters must be finite"))
    }
    if (r1Ohm <= 0.0 || r2Ohm <= 0.0 || r3Ohm <= 0.0 || frequencyHz <= 0.0 || zLoadOhm <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require positive element values and frequency"))
    }

    val zMat: ComplexMatrix = when (preset) {
      TwoPortPreset.T_NETWORK -> {
        val z11 = Complex(r1Ohm + r3Ohm, 0.0)
        val z12 = Complex(r3Ohm, 0.0)
        val z22 = Complex(r2Ohm + r3Ohm, 0.0)
        ComplexMatrix.fromRows(arrayOf(arrayOf(z11, z12), arrayOf(z12, z22)))
      }
      TwoPortPreset.PI_NETWORK -> {
        val sum = r1Ohm + r2Ohm + r3Ohm
        val z11 = Complex(r1Ohm * (r2Ohm + r3Ohm) / sum, 0.0)
        val z12 = Complex(r1Ohm * r3Ohm / sum, 0.0)
        val z22 = Complex(r3Ohm * (r1Ohm + r2Ohm) / sum, 0.0)
        ComplexMatrix.fromRows(arrayOf(arrayOf(z11, z12), arrayOf(z12, z22)))
      }
      TwoPortPreset.RC_LOWPASS_2P -> {
        val w = 2.0 * PI * frequencyHz
        val zC = Complex(0.0, -1.0 / (w * capUf * 1e-6))
        val z11 = Complex(r1Ohm, 0.0) + zC
        ComplexMatrix.fromRows(arrayOf(arrayOf(z11, zC), arrayOf(zC, zC)))
      }
    }

    val zNet = TwoPortNetwork(TwoPortType.Z, zMat, frequencyHz)
    val yNet = (CircuitAnalysisEngine.twoPortZToY(zNet) as? CircuitResult.Ok)?.value
    val abcdNet = (CircuitAnalysisEngine.twoPortZToAbcd(zNet) as? CircuitResult.Ok)?.value
    val cascadeNet = abcdNet?.let {
      (CircuitAnalysisEngine.cascadeTwoPorts(it, it) as? CircuitResult.Ok)?.value
    }

    // Hybrid parameters h from Z: h11 = det(Z)/Z22, h12 = Z12/Z22, h21 = -Z21/Z22, h22 = 1/Z22
    val z22 = zMat[1, 1]
    val detZ = zMat[0, 0] * z22 - zMat[0, 1] * zMat[1, 0]
    val hMat = if (!z22.isZero) {
      ComplexMatrix.fromRows(
        arrayOf(
          arrayOf(detZ / z22, zMat[0, 1] / z22),
          arrayOf(-zMat[1, 0] / z22, Complex.ONE / z22),
        ),
      )
    } else null

    val detAbcd = abcdNet?.let {
      val m = it.matrix
      m[0, 0] * m[1, 1] - m[0, 1] * m[1, 0]
    }
    val reciprocal = (zMat[0, 1] - zMat[1, 0]).abs() < 1e-9 * (1.0 + zMat[0, 1].abs())
    val symmetric = (zMat[0, 0] - zMat[1, 1]).abs() < 1e-9 * (1.0 + zMat[0, 0].abs())

    val zL = Complex(zLoadOhm, 0.0)
    val zS = Complex(zSourceOhm, 0.0)
    val denomIn = zMat[1, 1] + zL
    val zIn = if (!denomIn.isZero) zMat[0, 0] - (zMat[0, 1] * zMat[1, 0]) / denomIn else null
    val denomOut = zMat[0, 0] + zS
    val zOut = if (!denomOut.isZero) zMat[1, 1] - (zMat[0, 1] * zMat[1, 0]) / denomOut else null
    val av = abcdNet?.let {
      val m = it.matrix
      val den = m[0, 0] * zL + m[0, 1]
      if (!den.isZero) zL / den else null
    }
    val _luKeep = ComplexLuDecomposition::class.java
    val notes = buildString {
      append("Z/Y/h: I₁, I₂ enter ports; ABCD: V₁ = AV₂−BI₂, I₁ = CV₂−DI₂. ")
      if (yNet == null) append("Y singular; ")
      if (abcdNet == null) append("ABCD undefined (Z₂₁=0); ")
      if (yNet != null && abcdNet != null && hMat != null) append("All conversions valid.")
    }

    return CircuitResult.Ok(
      TwoPortSummaryResult(
        preset = preset,
        frequencyHz = frequencyHz,
        zMatrix = zMat,
        yMatrix = yNet?.matrix,
        hMatrix = hMat,
        abcdMatrix = abcdNet?.matrix,
        cascadedAbcd = cascadeNet?.matrix,
        isReciprocal = reciprocal,
        isSymmetric = symmetric,
        detAbcd = detAbcd,
        zInLoadedOhm = zIn,
        zOutLoadedOhm = zOut,
        voltageGainLoaded = av,
        conversionNotes = notes.trim(),
      ),
    )
  }
}
