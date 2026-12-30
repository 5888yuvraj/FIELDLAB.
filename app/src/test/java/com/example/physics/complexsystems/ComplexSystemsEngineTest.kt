package com.example.physics.complexsystems

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.sqrt

class ComplexSystemsEngineTest {

  @Test
  fun fractalBoxCountingMatchesCantorAndSierpinskiDimensions() {
    val (cX, cY) = ComplexSystemsEngine.generateCantorSetPoints(depth = 10).getOrThrow()
    val cantorDim = ComplexSystemsEngine.boxCountingDimension(cX, cY, intArrayOf(9, 27, 81, 243, 729)).getOrThrow()
    val expectedCantor = ln(2.0) / ln(3.0) // ≈ 0.63093
    assertEquals(expectedCantor, cantorDim.estimatedDimension, 0.04)
    assertTrue(cantorDim.rSquared > 0.999)

    val (sX, sY) = ComplexSystemsEngine.generateSierpinskiPoints(numPoints = 20_000, seed = 42L).getOrThrow()
    val sierDim = ComplexSystemsEngine.boxCountingDimension(sX, sY, intArrayOf(8, 16, 32, 64, 128)).getOrThrow()
    val expectedSier = ln(3.0) / ln(2.0) // ≈ 1.58496
    assertEquals(expectedSier, sierDim.estimatedDimension, 0.08)
    assertTrue(sierDim.rSquared > 0.99)
  }

  @Test
  fun powerLawMleRecoversKnownExponent() {
    // Inverse-CDF exact samples from p(x) = (α-1) x_min^(α-1) x^(-α) with α = 2.5, x_min = 1.0
    val alphaTrue = 2.5
    val xMin = 1.0
    val rng = com.example.physics.foundations.SeededRng(777L)
    val samples = DoubleArray(4000) {
      val u = rng.nextDoubleOpen01()
      xMin * Math.pow(1.0 - u, -1.0 / (alphaTrue - 1.0))
    }
    val fit = ComplexSystemsEngine.fitPowerLawMle(samples, xMin).getOrThrow()
    assertEquals(4000, fit.tailSampleCount)
    assertEquals(alphaTrue, fit.alphaMle, 3.0 * fit.standardError)
  }

  @Test
  fun kuramotoSynchronizesAboveCriticalCoupling() {
    val kc = ComplexSystemsEngine.kuramotoCriticalCoupling(1.0 / PI).getOrThrow()
    assertEquals(2.0, kc, 1e-12)

    val n = 12
    val omega = DoubleArray(n) { i -> -0.5 + i.toDouble() / (n - 1).toDouble() }
    val initTheta = DoubleArray(n) { i -> -PI + (2.0 * PI * i) / n.toDouble() }

    // Weak coupling K = 0.05 stays incoherent; strong coupling K = 4.0 synchronizes (r -> ~1)
    val weak = ComplexSystemsEngine.simulateKuramoto(omega, initTheta, couplingK = 0.05, tEnd = 10.0).getOrThrow()
    val strong = ComplexSystemsEngine.simulateKuramoto(omega, initTheta, couplingK = 4.0, tEnd = 10.0).getOrThrow()
    assertTrue("Strong coupling should synchronize strongly, got r=${strong.finalOrderParameterR}", strong.finalOrderParameterR > 0.90)
    assertTrue("Strong coupling r should exceed weak coupling r", strong.finalOrderParameterR > weak.finalOrderParameterR + 0.4)
  }

  @Test
  fun graphMetricsLaplacianSpectrumAndGeneratorsVerify() {
    // Complete graph K_5: degree=4, density=1, clustering=1, diameter=1, Laplacian eigenvalues = [0, 5, 5, 5, 5]
    val k5Edges = mutableListOf<Pair<Int, Int>>()
    for (i in 0 until 5) for (j in i + 1 until 5) k5Edges.add(i to j)
    val k5 = SimpleGraph.fromEdges(5, k5Edges).getOrThrow()
    val k5M = ComplexSystemsEngine.analyzeGraph(k5).getOrThrow()
    assertEquals(4.0, k5M.averageDegree, 1e-12)
    assertEquals(1.0, k5M.density, 1e-12)
    assertEquals(1.0, k5M.averageLocalClustering, 1e-12)
    assertEquals(1, k5M.connectedComponents)
    assertEquals(1, k5M.diameter)
    assertEquals(5.0, k5M.algebraicConnectivityLambda2, 1e-9)
    assertEquals(0.0, k5M.copyLaplacianEigenvalues()[0], 1e-9)

    // Disconnected graph (two edges: 0-1, 2-3): 2 components, λ₂ = 0
    val disc = SimpleGraph.fromEdges(4, listOf(0 to 1, 2 to 3)).getOrThrow()
    val dM = ComplexSystemsEngine.analyzeGraph(disc).getOrThrow()
    assertEquals(2, dM.connectedComponents)
    assertEquals(0.0, dM.algebraicConnectivityLambda2, 1e-9)
    assertEquals(null, dM.diameter)

    // Seeded ER and BA generators produce reproducible valid graphs
    val er1 = ComplexSystemsEngine.generateErdosRenyiGraph(20, 0.3, seed = 9L).getOrThrow()
    val er2 = ComplexSystemsEngine.generateErdosRenyiGraph(20, 0.3, seed = 9L).getOrThrow()
    assertEquals(er1.edgeCount, er2.edgeCount)

    val ba = ComplexSystemsEngine.generateBarabasiAlbertGraph(30, edgesPerNewNode = 2, seed = 15L).getOrThrow()
    val baM = ComplexSystemsEngine.analyzeGraph(ba).getOrThrow()
    assertEquals(1, baM.connectedComponents)
    assertTrue(baM.algebraicConnectivityLambda2 > 0.0)
  }

  @Test
  fun limitsAndInvalidInputsRejected() {
    assertTrue(ComplexSystemsEngine.generateCantorSetPoints(15) is ComplexSystemsResult.Err)
    assertTrue(SimpleGraph.fromEdges(ComplexSystemsEngine.MAX_GRAPH_NODES + 1, emptyList()) is ComplexSystemsResult.Err)
    assertTrue(ComplexSystemsEngine.simulateKuramoto(DoubleArray(200), DoubleArray(200), 1.0, 1.0) is ComplexSystemsResult.Err)
    assertTrue(ComplexSystemsEngine.fitPowerLawMle(doubleArrayOf(1.0, 2.0), 1.0) is ComplexSystemsResult.Err)
    assertTrue(ComplexSystemsEngine.kuramotoCriticalCoupling(0.0) is ComplexSystemsResult.Err)
  }
}
