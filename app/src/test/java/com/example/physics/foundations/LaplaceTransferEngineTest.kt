package com.example.physics.foundations

import com.example.physics.math.Complex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaplaceTransferEngineTest {

  private fun assertThrowsIae(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected
    }
  }

  @Test
  fun polynomialArithmeticAndRoots_matchAnalyticalCasesAndFlagClustering() {
    val p1 = RealPolynomial.fromDescending(1.0, -3.0, 2.0) // (s - 1)(s - 2)
    val p2 = RealPolynomial.fromDescending(1.0, 4.0) // s + 4
    val prod = p1 * p2
    assertEquals(3, prod.degree)
    val (q, r) = prod.divideAndRemainder(p2)
    assertEquals(0.0, r.leadingCoefficient, 1e-12)
    assertEquals(p1.evaluate(2.5), q.evaluate(2.5), 1e-12)

    // Real + complex conjugate roots via RealSchurSolver companion matrix
    val mixed = RealPolynomial.fromRoots(
      realRoots = listOf(-3.0),
      complexConjugatePairs = listOf(Complex(-1.0, 2.0)),
    )
    val rootsRes = mixed.roots()
    assertEquals(LaplaceSolverStatus.OK, rootsRes.status)
    assertEquals(3, rootsRes.roots.size)
    assertTrue(rootsRes.maxNormalizedResidual < 1e-12)
    assertEquals(-3.0, rootsRes.roots[0].re, 1e-11)
    assertEquals(0.0, rootsRes.roots[0].im, 1e-11)
    assertEquals(-1.0, rootsRes.roots[1].re, 1e-11)
    assertEquals(2.0, rootsRes.roots[1].im, 1e-11)
    assertEquals(-1.0, rootsRes.roots[2].re, 1e-11)
    assertEquals(-2.0, rootsRes.roots[2].im, 1e-11)

    // Repeated root (s + 2)^3 triggers clustered/degraded conditioning flag
    val repeated = RealPolynomial.fromRoots(realRoots = listOf(-2.0, -2.0, -2.0))
    val repRes = repeated.roots()
    assertTrue(repRes.hasClusteredRoots)
    assertEquals(LaplaceSolverStatus.DEGRADED_CONDITIONING, repRes.status)
    for (root in repRes.roots) assertEquals(-2.0, root.re, 1e-4)

    // Zero polynomial & invalid inputs
    assertEquals(LaplaceSolverStatus.FAILED, RealPolynomial.ZERO.roots().status)
    assertThrowsIae { RealPolynomial.fromDescending(1.0, Double.NaN) }
    assertThrowsIae { TransferFunction.of(doubleArrayOf(1.0), doubleArrayOf(0.0)) }
  }

  @Test
  fun transferFunctionInterconnections_andBodeResponse_matchExactValues() {
    val g1 = TransferFunction.firstOrder(gain = 2.0, tauS = 0.5) // 2 / (0.5s + 1) = 4 / (s + 2)
    val g2 = TransferFunction.firstOrder(gain = 3.0, tauS = 1.0) // 3 / (s + 1)

    // DC gains
    assertEquals(DcGainResult.Finite(2.0), g1.dcGain())
    val integrator = TransferFunction.of(doubleArrayOf(1.0), doubleArrayOf(1.0, 0.0))
    assertEquals(DcGainResult.PoleAtOrigin, integrator.dcGain())

    // Series, parallel, feedback evaluated against direct complex arithmetic
    val s = Complex(0.7, 1.3)
    val series = g1.series(g2)
    val parallel = g1.parallel(g2)
    val closedLoop = g1.feedback(g2, negativeFeedback = true)
    assertEquals(0.0, (series.evaluate(s) - g1.evaluate(s) * g2.evaluate(s)).abs(), 1e-12)
    assertEquals(0.0, (parallel.evaluate(s) - (g1.evaluate(s) + g2.evaluate(s))).abs(), 1e-12)
    val expectedFb = g1.evaluate(s) / (Complex.ONE + g1.evaluate(s) * g2.evaluate(s))
    assertEquals(0.0, (closedLoop.evaluate(s) - expectedFb).abs(), 1e-12)

    // Bode point at corner frequency ω = 1/τ = 2 rad/s of g1: |H| = 2/√2, phase = -45°
    val bode = g1.bodeSweep(doubleArrayOf(0.0, 2.0, 200.0), unwrapPhase = true)
    assertEquals(2.0, bode[0].magnitudeLinear, 1e-12)
    assertEquals(0.0, bode[0].phaseDeg, 1e-12)
    assertEquals(2.0 / sqrt(2.0), bode[1].magnitudeLinear, 1e-12)
    assertEquals(20.0 * kotlin.math.log10(2.0) - 3.010_299_956_639_812, bode[1].magnitudeDb, 1e-9)
    assertEquals(-45.0, bode[1].phaseDeg, 1e-11)
    assertEquals(-atan(100.0) * (180.0 / PI), bode[2].phaseDeg, 1e-10)
  }

  @Test
  fun poleZeroCancellation_andPartialFractions_coverDistinctRepeatedComplexAndUnsupported() {
    // Near pole-zero cancellation detected
    val nearCancel = TransferFunction.of(
      RealPolynomial.fromRoots(realRoots = listOf(-2.000_000_1)),
      RealPolynomial.fromRoots(realRoots = listOf(-2.0, -5.0)),
    )
    val pz = nearCancel.analyzePolesAndZeros(cancellationRelTol = 1e-5)
    assertEquals(StabilityStatus.ASYMPTOTICALLY_STABLE, pz.stability)
    assertEquals(1, pz.nearCancelledPairs.size)
    assertTrue(pz.warnings.isNotEmpty())

    // Distinct real poles: (5s + 7) / ((s + 1)(s + 2)) = 2/(s+1) + 3/(s+2)
    val pfReal = TransferFunction.of(doubleArrayOf(5.0, 7.0), doubleArrayOf(1.0, 3.0, 2.0)).partialFractions()
    assertEquals(LaplaceSolverStatus.OK, pfReal.status)
    assertTrue(pfReal.reconstructionMaxError < 1e-12)
    val r1 = pfReal.terms.filterIsInstance<PartialFractionTerm.RealPole>().first { abs(it.pole + 1.0) < 1e-9 }
    val r2 = pfReal.terms.filterIsInstance<PartialFractionTerm.RealPole>().first { abs(it.pole + 2.0) < 1e-9 }
    assertEquals(2.0, r1.residue, 1e-10)
    assertEquals(3.0, r2.residue, 1e-10)

    // Repeated real pole: (s + 3) / (s + 1)^2 = 1/(s+1) + 2/(s+1)^2
    val pfRep = TransferFunction.of(doubleArrayOf(1.0, 3.0), doubleArrayOf(1.0, 2.0, 1.0)).partialFractions()
    assertTrue(pfRep.reconstructionMaxError < 1e-6)
    val repOrder2 = pfRep.terms.filterIsInstance<PartialFractionTerm.RealPole>().first { it.multiplicity == 2 }
    val repOrder1 = pfRep.terms.filterIsInstance<PartialFractionTerm.RealPole>().first { it.multiplicity == 1 }
    assertEquals(2.0, repOrder2.residue, 1e-5)
    assertEquals(1.0, repOrder1.residue, 1e-5)

    // Complex conjugate pole pair: ω_n^2 / (s^2 + 2ζω_n s + ω_n^2)
    val pfComplex = TransferFunction.secondOrder(gain = 1.0, omegaNRadPerS = 2.0, dampingRatio = 0.25).partialFractions()
    assertEquals(LaplaceSolverStatus.OK, pfComplex.status)
    assertEquals(1, pfComplex.terms.size)
    assertTrue(pfComplex.terms[0] is PartialFractionTerm.ComplexConjugatePair)
    assertTrue(pfComplex.reconstructionMaxError < 1e-12)

    // Repeated complex conjugate poles explicitly reported UNSUPPORTED
    val quad = RealPolynomial.fromDescending(1.0, 2.0, 5.0) // (s+1)^2 + 4
    val repComplex = TransferFunction.of(RealPolynomial.ONE, quad * quad).partialFractions()
    assertEquals(LaplaceSolverStatus.UNSUPPORTED, repComplex.status)
  }

  @Test
  fun routhHurwitz_classifiesStableUnstableZeroRowAndZeroFirstColumn() {
    // Stable: s^3 + 3s^2 + 3s + 1 = (s+1)^3
    val stable = TransferFunction.of(doubleArrayOf(1.0), doubleArrayOf(1.0, 3.0, 3.0, 1.0)).routhHurwitzAnalysis()
    assertEquals(StabilityStatus.ASYMPTOTICALLY_STABLE, stable.status)
    assertEquals(0, stable.rightHalfPlanePoles)

    // Unstable: s^3 - 2s^2 - s + 2 = (s-1)(s-2)(s+1) -> 2 RHP poles
    val unstable = TransferFunction.of(doubleArrayOf(1.0), doubleArrayOf(1.0, -2.0, -1.0, 2.0)).routhHurwitzAnalysis()
    assertEquals(StabilityStatus.UNSTABLE, unstable.status)
    assertEquals(2, unstable.rightHalfPlanePoles)

    // Entire row of zeros: s^3 + 2s^2 + s + 2 = (s+2)(s^2+1) -> marginally stable, auxiliary poly used
    val zeroRow = TransferFunction.of(doubleArrayOf(1.0), doubleArrayOf(1.0, 2.0, 1.0, 2.0)).routhHurwitzAnalysis()
    assertTrue(zeroRow.specialCases.contains(RouthSpecialCase.ZERO_ROW_AUXILIARY_POLYNOMIAL))
    assertEquals(StabilityStatus.MARGINALLY_STABLE, zeroRow.status)
    assertEquals(0, zeroRow.rightHalfPlanePoles)

    // Zero first-column element with nonzero remainder: s^4 + s^3 + 2s^2 + 2s + 3 -> 2 RHP poles
    val zeroCol = TransferFunction.of(doubleArrayOf(1.0), doubleArrayOf(1.0, 1.0, 2.0, 2.0, 3.0)).routhHurwitzAnalysis()
    assertTrue(zeroCol.specialCases.contains(RouthSpecialCase.ZERO_FIRST_COLUMN_EPSILON))
    assertEquals(StabilityStatus.UNSTABLE, zeroCol.status)
    assertEquals(2, zeroCol.rightHalfPlanePoles)
  }

  @Test
  fun stepAndImpulseResponses_matchAnalyticalFirstAndSecondOrderAndRejectImproper() {
    // 1st-order K=2.5, τ=0.8
    val first = TransferFunction.firstOrder(2.5, 0.8)
    val step1 = (first.stepResponse(4.0, 400) as TimeResponseResult.Ok).data
    val imp1 = (first.impulseResponse(4.0, 400) as TimeResponseResult.Ok).data
    for (i in step1.timeS.indices step 25) {
      val t = step1.timeS[i]
      assertEquals(AnalyticalLaplaceResponses.firstOrderStep(t, 2.5, 0.8), step1.output[i], 1e-6)
      assertEquals(AnalyticalLaplaceResponses.firstOrderImpulse(t, 2.5, 0.8), imp1.output[i], 1e-6)
    }

    // 2nd-order underdamped, critically damped, and overdamped
    for (zeta in doubleArrayOf(0.3, 1.0, 1.6)) {
      val second = TransferFunction.secondOrder(gain = 1.5, omegaNRadPerS = 2.0, dampingRatio = zeta)
      val step2 = (second.stepResponse(6.0, 600) as TimeResponseResult.Ok).data
      for (i in step2.timeS.indices step 30) {
        val t = step2.timeS[i]
        assertEquals(
          "zeta=$zeta t=$t",
          AnalyticalLaplaceResponses.secondOrderStep(t, 1.5, 2.0, zeta),
          step2.output[i],
          1e-5,
        )
      }
    }

    // Improper system rejected cleanly
    val improper = TransferFunction.of(doubleArrayOf(1.0, 0.0, 1.0), doubleArrayOf(1.0, 1.0))
    assertEquals(Properness.IMPROPER, improper.properness)
    assertTrue(improper.stepResponse(2.0, 100) is TimeResponseResult.Err)
    assertTrue(improper.impulseResponse(2.0, 100) is TimeResponseResult.Err)
    // Biproper impulse response rejected (Dirac delta)
    val biproper = TransferFunction.of(doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0, 3.0))
    assertEquals(Properness.BIPROPER, biproper.properness)
    assertTrue(biproper.impulseResponse(2.0, 100) is TimeResponseResult.Err)
  }
}
